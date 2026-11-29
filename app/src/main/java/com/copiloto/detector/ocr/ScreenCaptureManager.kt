package com.copiloto.detector.ocr

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import com.copiloto.detector.diagnostics.DiagnosticLogger
import com.copiloto.detector.diagnostics.FailureCode
import com.copiloto.detector.diagnostics.LogSeverity
import com.copiloto.detector.monitoring.MonitoringManager
import com.copiloto.detector.monitoring.OcrAuthorizationState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed class ScreenCaptureOutcome {
    data class Captured(val bitmap: Bitmap) : ScreenCaptureOutcome()
    data class BlockedOrUnavailable(val reason: String, val failureCode: FailureCode) : ScreenCaptureOutcome()
}

class ScreenCaptureManager(
    private val context: Context,
    private val monitoringManager: MonitoringManager,
    private val diagnosticLogger: DiagnosticLogger
) {
    private val captureMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var mediaProjection: MediaProjection? = null

    fun createConsentIntent(): Intent {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return manager.createScreenCaptureIntent()
    }

    fun isAuthorized(): Boolean = mediaProjection != null

    fun onPermissionResult(resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK || data == null) {
            monitoringManager.updateOcrState(OcrAuthorizationState.NOT_AUTHORIZED)
            diagnosticLogger.log(
                severity = LogSeverity.WARNING,
                category = "OCR/Captura",
                message = "Permissão de captura sob demanda recusada pelo usuário.",
                failureCode = FailureCode.CAPTURE_UNAUTHORIZED
            )
            return
        }

        // Start foreground service first as required on Android 10+/14+ before obtaining MediaProjection
        ScreenCaptureService.start(context, resultCode, data)
    }

    internal fun attachProjectionFromService(resultCode: Int, data: Intent) {
        try {
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, data)
            if (projection == null) {
                monitoringManager.updateOcrState(OcrAuthorizationState.NOT_AUTHORIZED)
                return
            }

            projection.registerCallback(
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        mediaProjection = null
                        monitoringManager.updateOcrState(OcrAuthorizationState.NOT_AUTHORIZED)
                        diagnosticLogger.log(
                            severity = LogSeverity.INFO,
                            category = "OCR/Captura",
                            message = "Sessão MediaProjection encerrada pelo sistema ou usuário."
                        )
                        ScreenCaptureService.stop(context)
                    }
                },
                mainHandler
            )

            mediaProjection = projection
            diagnosticLogger.clearFailure(FailureCode.CAPTURE_UNAUTHORIZED)
            diagnosticLogger.clearFailure(FailureCode.SECURE_SCREEN_BLOCKED)
            monitoringManager.updateOcrState(OcrAuthorizationState.READY)
            diagnosticLogger.log(
                severity = LogSeverity.INFO,
                category = "OCR/Captura",
                message = "Captura sob demanda autorizada para OCR secundário."
            )
        } catch (e: SecurityException) {
            mediaProjection = null
            monitoringManager.updateOcrState(OcrAuthorizationState.NOT_AUTHORIZED)
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "OCR/Captura",
                message = "SecurityException ao iniciar MediaProjection: ${e.message}",
                failureCode = FailureCode.CAPTURE_UNAUTHORIZED
            )
        }
    }

    fun revokeProjection() {
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        } finally {
            mediaProjection = null
            monitoringManager.updateOcrState(OcrAuthorizationState.NOT_AUTHORIZED)
            ScreenCaptureService.stop(context)
        }
    }

    /**
     * Captures a single on-demand frame only when accessibility data is incomplete.
     * Caller MUST recycle the returned Bitmap immediately after OCR finishes.
     */
    suspend fun captureSingleFrameOnDemand(): ScreenCaptureOutcome = captureMutex.withLock {
        val projection = mediaProjection ?: return@withLock ScreenCaptureOutcome.BlockedOrUnavailable(
            reason = "MediaProjection não autorizada pelo usuário.",
            failureCode = FailureCode.CAPTURE_UNAUTHORIZED
        )

        return@withLock withContext(Dispatchers.Default) {
            var virtualDisplay: VirtualDisplay? = null
            var imageReader: ImageReader? = null
            try {
                val (width, height, densityDpi) = resolveDisplayMetrics()
                imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
                virtualDisplay = projection.createVirtualDisplay(
                    "CopilotoOcrFrame",
                    width,
                    height,
                    densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.surface,
                    null,
                    mainHandler
                )

                // Wait briefly for compositor to push one frame
                var image = imageReader.acquireLatestImage()
                var attempts = 0
                while (image == null && attempts < 8) {
                    delay(35L)
                    image = imageReader.acquireLatestImage()
                    attempts++
                }

                if (image == null) {
                    return@withContext ScreenCaptureOutcome.BlockedOrUnavailable(
                        reason = "Nenhum quadro disponível na captura (possível tela protegida ou janela transitória).",
                        failureCode = FailureCode.SECURE_SCREEN_BLOCKED
                    )
                }

                image.use { img ->
                    val plane = img.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val rawBitmap = Bitmap.createBitmap(
                        width + rowPadding / pixelStride,
                        height,
                        Bitmap.Config.ARGB_8888
                    )
                    rawBitmap.copyPixelsFromBuffer(buffer)
                    val cropped = if (rowPadding == 0) {
                        rawBitmap
                    } else {
                        Bitmap.createBitmap(rawBitmap, 0, 0, width, height).also {
                            rawBitmap.recycle()
                        }
                    }

                    if (isBitmapCompletelyBlack(cropped)) {
                        cropped.recycle()
                        monitoringManager.updateOcrState(OcrAuthorizationState.BLOCKED_SECURE_SCREEN)
                        diagnosticLogger.log(
                            severity = LogSeverity.WARNING,
                            category = "OCR/Captura",
                            message = "Quadro vazio/preto detectado — possível proteção FLAG_SECURE na interface.",
                            failureCode = FailureCode.SECURE_SCREEN_BLOCKED
                        )
                        ScreenCaptureOutcome.BlockedOrUnavailable(
                            reason = "Conteúdo protegido por FLAG_SECURE ou bloqueado pelo sistema.",
                            failureCode = FailureCode.SECURE_SCREEN_BLOCKED
                        )
                    } else {
                        ScreenCaptureOutcome.Captured(cropped)
                    }
                }
            } catch (sec: SecurityException) {
                monitoringManager.updateOcrState(OcrAuthorizationState.BLOCKED_SECURE_SCREEN)
                diagnosticLogger.log(
                    severity = LogSeverity.WARNING,
                    category = "OCR/Captura",
                    message = "Captura bloqueada por segurança do Android: ${sec.message}",
                    failureCode = FailureCode.SECURE_SCREEN_BLOCKED
                )
                ScreenCaptureOutcome.BlockedOrUnavailable(
                    reason = "Bloqueio de segurança: ${sec.message}",
                    failureCode = FailureCode.SECURE_SCREEN_BLOCKED
                )
            } catch (e: Exception) {
                diagnosticLogger.log(
                    severity = LogSeverity.ERROR,
                    category = "OCR/Captura",
                    message = "Erro na captura pontual de tela: ${e.message}",
                    failureCode = FailureCode.OCR_UNAVAILABLE
                )
                ScreenCaptureOutcome.BlockedOrUnavailable(
                    reason = "Erro técnico na captura: ${e.message}",
                    failureCode = FailureCode.OCR_UNAVAILABLE
                )
            } finally {
                try {
                    virtualDisplay?.release()
                } catch (_: Exception) {
                }
                try {
                    imageReader?.close()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun resolveDisplayMetrics(): Triple<Int, Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val densityDpi = context.resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            // Downscale slightly only if huge to keep OCR fast & memory light while preserving text sharpness
            Triple(bounds.width().coerceAtLeast(1), bounds.height().coerceAtLeast(1), densityDpi)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getMetrics(metrics)
            Triple(metrics.widthPixels.coerceAtLeast(1), metrics.heightPixels.coerceAtLeast(1), metrics.densityDpi)
        }
    }

    private fun isBitmapCompletelyBlack(bitmap: Bitmap): Boolean {
        val sampleCoords = listOf(
            bitmap.width / 4 to bitmap.height / 4,
            bitmap.width / 2 to bitmap.height / 2,
            (bitmap.width * 3) / 4 to (bitmap.height * 3) / 4,
            bitmap.width / 2 to bitmap.height / 4,
            bitmap.width / 2 to (bitmap.height * 3) / 4
        )
        return sampleCoords.all { (x, y) ->
            val safeX = x.coerceIn(0, bitmap.width - 1)
            val safeY = y.coerceIn(0, bitmap.height - 1)
            val pixel = bitmap.getPixel(safeX, safeY)
            (pixel and 0x00FFFFFF) == 0
        }
    }
}
