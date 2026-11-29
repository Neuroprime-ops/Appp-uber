package com.copiloto.detector.monitoring

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.copiloto.detector.accessibility.AccessibilityConfig
import com.copiloto.detector.accessibility.UberAccessibilityService
import com.copiloto.detector.detection.EventClassification
import com.copiloto.detector.detection.OfferLifecycleState
import com.copiloto.detector.diagnostics.DiagnosticLogger
import com.copiloto.detector.diagnostics.FailureCode
import com.copiloto.detector.diagnostics.LatencyMetrics
import com.copiloto.detector.diagnostics.LogSeverity
import com.copiloto.detector.extraction.OfferExtractionResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val Context.detectorSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "copiloto_detector_settings"
)

class MonitoringManager(
    private val context: Context,
    private val diagnosticLogger: DiagnosticLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(MonitoringState())
    val state: StateFlow<MonitoringState> = _state.asStateFlow()

    private object PrefKeys {
        val TARGET_PACKAGE = stringPreferencesKey("target_package")
        val VERBOSE_DIAGNOSTICS = booleanPreferencesKey("verbose_diagnostics")
        val AUTO_OCR_FALLBACK = booleanPreferencesKey("auto_ocr_fallback")
    }

    init {
        scope.launch {
            loadPersistedPreferences()
            refreshEnvironmentStatus()
        }
    }

    private suspend fun loadPersistedPreferences() {
        try {
            val prefs = context.detectorSettingsDataStore.data.first()
            val targetPkg = prefs[PrefKeys.TARGET_PACKAGE]?.takeIf { it.isNotBlank() }
                ?: AccessibilityConfig.DEFAULT_UBER_DRIVER_PACKAGE
            val verbose = prefs[PrefKeys.VERBOSE_DIAGNOSTICS] ?: true
            val autoOcr = prefs[PrefKeys.AUTO_OCR_FALLBACK] ?: false
            _state.update {
                it.copy(
                    configuredTargetPackage = targetPkg,
                    verboseDiagnosticsEnabled = verbose,
                    autoOcrFallbackEnabled = autoOcr
                )
            }
        } catch (_: Exception) {
            // Keep defaults if DataStore fails
        }
    }

    fun refreshEnvironmentStatus() {
        val targetPackage = _state.value.configuredTargetPackage
        val systemEnabled = isAccessibilityServiceEnabledInSystem()
        val (installed, versionName) = checkPackageInstalled(targetPackage)

        if (!systemEnabled && !_state.value.isServiceConnected) {
            diagnosticLogger.log(
                severity = LogSeverity.WARNING,
                category = "Accessibility",
                message = "Serviço de acessibilidade desabilitado nas configurações do sistema.",
                failureCode = FailureCode.SERVICE_DISABLED
            )
        } else {
            diagnosticLogger.clearFailure(FailureCode.SERVICE_DISABLED)
        }

        if (!installed) {
            diagnosticLogger.log(
                severity = LogSeverity.WARNING,
                category = "Pacote",
                message = "Pacote alvo ($targetPackage) não encontrado no dispositivo.",
                failureCode = FailureCode.UBER_NOT_INSTALLED
            )
        } else {
            diagnosticLogger.clearFailure(FailureCode.UBER_NOT_INSTALLED)
        }

        _state.update { current ->
            val connected = current.isServiceConnected || UberAccessibilityService.isServiceBound
            val monitoringActive = connected && systemEnabled
            current.copy(
                isAccessibilityEnabledInSystem = systemEnabled,
                isServiceConnected = connected,
                isUberDriverInstalled = installed,
                installedUberVersionName = versionName,
                isMonitoringActive = monitoringActive
            )
        }
    }

    fun onHostAppResumed() {
        _state.update { current ->
            current.copy(
                activeForegroundPackage = context.packageName,
                isUberInForeground = false
            )
        }
        refreshEnvironmentStatus()
    }

    fun onServiceConnected() {
        diagnosticLogger.clearFailure(FailureCode.SERVICE_DISABLED)
        diagnosticLogger.log(
            severity = LogSeverity.INFO,
            category = "AccessibilityService",
            message = "UberAccessibilityService conectado pelo sistema Android."
        )
        _state.update {
            it.copy(
                isServiceConnected = true,
                isAccessibilityEnabledInSystem = true,
                isMonitoringActive = true
            )
        }
        refreshEnvironmentStatus()
    }

    fun onServiceDisconnectedOrInterrupted(reason: String) {
        diagnosticLogger.log(
            severity = LogSeverity.WARNING,
            category = "AccessibilityService",
            message = reason,
            failureCode = FailureCode.SERVICE_DISABLED
        )
        _state.update {
            it.copy(
                isServiceConnected = false,
                isMonitoringActive = false,
                isUberInForeground = false,
                lifecycleState = OfferLifecycleState.IDLE
            )
        }
        refreshEnvironmentStatus()
    }

    fun onForegroundPackageChanged(packageName: String) {
        val target = _state.value.configuredTargetPackage
        val isTarget = AccessibilityConfig.matchesMonitoredPackage(packageName, target)
        _state.update {
            it.copy(
                activeForegroundPackage = packageName,
                isUberInForeground = isTarget
            )
        }
    }

    fun onForegroundLeftTarget(newPackage: String?) {
        _state.update {
            it.copy(
                activeForegroundPackage = newPackage,
                isUberInForeground = false
            )
        }
    }

    fun recordDroppedEvent() {
        _state.update { it.copy(droppedEventsCount = it.droppedEventsCount + 1) }
    }

    fun recordProcessedEvent(
        eventTypeName: String,
        classification: EventClassification,
        nodesExamined: Int,
        extractedTexts: List<String>,
        lifecycleState: OfferLifecycleState,
        metrics: LatencyMetrics,
        uiPresentationLatencyMs: Double,
        timestampMs: Long,
        hadReadError: Boolean = false,
        readErrorMessage: String? = null,
        sourcePackage: String? = null,
        processingStatus: String = "Processado",
        extractedDescriptions: List<String> = emptyList(),
        availableIdentifiers: List<String> = emptyList(),
        nodeRecordsCount: Int = 0,
        truncatedByLimit: Boolean = false,
        hadRootWindow: Boolean = true,
        extractionResult: OfferExtractionResult? = null
    ) {
        _state.update { current ->
            val updatedCounts = current.eventTypeCounts.toMutableMap()
            updatedCounts[eventTypeName] = (updatedCounts[eventTypeName] ?: 0) + 1
            current.copy(
                lastEventTimestampMs = timestampMs,
                lastSourcePackage = sourcePackage ?: current.configuredTargetPackage,
                lastEventTypeName = eventTypeName,
                lastProcessingStatus = processingStatus,
                lastEventClassification = classification,
                lastNodesExamined = nodesExamined,
                lastNodeRecordsCount = nodeRecordsCount,
                lastTruncatedByLimit = truncatedByLimit,
                lastHadRootWindow = hadRootWindow,
                lastTextsFound = extractedTexts.size,
                lastExtractedTexts = extractedTexts,
                lastExtractedDescriptions = extractedDescriptions,
                lastAvailableIdentifiers = availableIdentifiers,
                lastExtractionResult = extractionResult,
                lastReadErrorMessage = readErrorMessage,
                readErrorCount = if (hadReadError) current.readErrorCount + 1 else current.readErrorCount,
                totalRealEventsReceived = current.totalRealEventsReceived + 1,
                lifecycleState = lifecycleState,
                eventTypeCounts = updatedCounts,
                lastLatencyMetrics = metrics,
                lastUiPresentationLatencyMs = uiPresentationLatencyMs
            )
        }
    }

    fun recordReadError() {
        _state.update { it.copy(readErrorCount = it.readErrorCount + 1) }
    }

    fun updateOcrState(newState: OcrAuthorizationState) {
        _state.update { it.copy(ocrState = newState) }
    }

    fun incrementOcrComplementCount() {
        _state.update { it.copy(ocrComplementCount = it.ocrComplementCount + 1) }
    }

    fun setTargetPackage(packageName: String) {
        val sanitized = packageName.trim().ifBlank { AccessibilityConfig.DEFAULT_UBER_DRIVER_PACKAGE }
        _state.update { it.copy(configuredTargetPackage = sanitized) }
        UberAccessibilityService.syncTargetPackage(sanitized)
        scope.launch {
            context.detectorSettingsDataStore.edit { it[PrefKeys.TARGET_PACKAGE] = sanitized }
            refreshEnvironmentStatus()
        }
    }

    fun setVerboseDiagnostics(enabled: Boolean) {
        _state.update { it.copy(verboseDiagnosticsEnabled = enabled) }
        scope.launch {
            context.detectorSettingsDataStore.edit { it[PrefKeys.VERBOSE_DIAGNOSTICS] = enabled }
        }
    }

    fun setAutoOcrFallback(enabled: Boolean) {
        _state.update { it.copy(autoOcrFallbackEnabled = enabled) }
        scope.launch {
            context.detectorSettingsDataStore.edit { it[PrefKeys.AUTO_OCR_FALLBACK] = enabled }
        }
    }

    private fun isAccessibilityServiceEnabledInSystem(): Boolean {
        return try {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return false
            val expectedComponent = ComponentName(context, UberAccessibilityService::class.java)
            val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            enabledServices.any { serviceInfo ->
                val resolveInfo = serviceInfo.resolveInfo?.serviceInfo ?: return@any false
                resolveInfo.packageName == expectedComponent.packageName &&
                    resolveInfo.name == expectedComponent.className
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun checkPackageInstalled(packageName: String): Pair<Boolean, String?> {
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true to info.versionName
        } catch (_: PackageManager.NameNotFoundException) {
            false to null
        } catch (_: Exception) {
            false to null
        }
    }
}
