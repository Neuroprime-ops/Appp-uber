package com.copiloto.detector.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.copiloto.detector.CopilotoApp
import com.copiloto.detector.diagnostics.FailureCode
import com.copiloto.detector.diagnostics.LogSeverity

class UberAccessibilityService : AccessibilityService() {

    private val treeReader = AccessibilityTreeReader()

    private val container
        get() = (applicationContext as? CopilotoApp)?.container

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceBound = true
        activeServiceRef = this
        val configuredTarget = container?.monitoringManager?.state?.value?.configuredTargetPackage
            ?: AccessibilityConfig.DEFAULT_UBER_DRIVER_PACKAGE
        applyTargetPackageToServiceInfo(configuredTarget)
        container?.monitoringManager?.onServiceConnected()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val appContainer = container ?: return

        val t0Nanos = System.nanoTime()
        val receivedEpochMs = System.currentTimeMillis()
        val eventPackage = event.packageName?.toString()

        // Track foreground app change when window state changes, without collecting content of other apps
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !eventPackage.isNullOrBlank()) {
            appContainer.monitoringManager.onForegroundPackageChanged(eventPackage)
        }

        val configuredTarget = appContainer.monitoringManager.state.value.configuredTargetPackage
        val packageMatches = AccessibilityConfig.matchesMonitoredPackage(eventPackage, configuredTarget)
        val allowWindowsChangedProbe = event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED && eventPackage.isNullOrBlank()

        if (!packageMatches && !allowWindowsChangedProbe) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                appContainer.monitoringManager.state.value.isUberInForeground
            ) {
                appContainer.monitoringManager.onForegroundLeftTarget(eventPackage)
                appContainer.eventProcessor.onTargetWindowLeft("Janela alterada para $eventPackage")
            }
            return
        }

        if (event.eventType !in AccessibilityConfig.MONITORED_EVENT_TYPES) {
            return
        }

        val fallbackTexts = event.text
            .mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } }

        // Extract immutable snapshot immediately during the valid AccessibilityNodeInfo lifecycle window.
        // Include matching interactive overlay windows because ride offer cards may live outside rootInActiveWindow.
        val collectedRoots = collectMatchingRoots(event, configuredTarget)
        if (allowWindowsChangedProbe && collectedRoots.isEmpty()) {
            return
        }

        // Verify installed status dynamically if package wasn't previously confirmed
        if (!appContainer.monitoringManager.state.value.isUberDriverInstalled) {
            appContainer.diagnosticLogger.log(
                severity = LogSeverity.INFO,
                category = "Pacote",
                message = "Eventos recebidos de ${eventPackage ?: configuredTarget}; atualizando verificação de pacote."
            )
            appContainer.monitoringManager.refreshEnvironmentStatus()
        }

        val resolvedPackage = eventPackage?.takeIf { it.isNotBlank() }
            ?: collectedRoots.firstOrNull()?.packageName?.toString()
            ?: configuredTarget

        val snapshot = treeReader.readSnapshotFromRoots(
            roots = collectedRoots,
            recycleRoots = true,
            fallbackEventTexts = fallbackTexts,
            packageName = resolvedPackage,
            eventType = event.eventType,
            receivedAtEpochMs = receivedEpochMs,
            t0ReceivedNanos = t0Nanos,
            nanoClock = { System.nanoTime() }
        )

        appContainer.eventProcessor.submitSnapshot(snapshot)
    }

    override fun onInterrupt() {
        container?.eventProcessor?.notifyServiceInterrupted("Serviço de acessibilidade interrompido pelo sistema")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isServiceBound = false
        activeServiceRef = null
        container?.eventProcessor?.notifyServiceInterrupted("Serviço de acessibilidade desvinculado")
        container?.diagnosticLogger?.log(
            severity = LogSeverity.WARNING,
            category = "AccessibilityService",
            message = "Serviço desvinculado pelo usuário ou sistema.",
            failureCode = FailureCode.SERVICE_DISABLED
        )
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isServiceBound = false
        activeServiceRef = null
        container?.monitoringManager?.onServiceDisconnectedOrInterrupted("Serviço encerrado (onDestroy)")
        super.onDestroy()
    }

    private fun applyTargetPackageToServiceInfo(targetPackage: String) {
        val sanitized = targetPackage.trim().ifBlank { AccessibilityConfig.DEFAULT_UBER_DRIVER_PACKAGE }
        runCatching {
            val info = serviceInfo ?: return
            val desiredPackages = (AccessibilityConfig.KNOWN_UBER_PACKAGES + sanitized)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .toTypedArray()
            if (info.packageNames?.toSet() != desiredPackages.toSet()) {
                info.packageNames = desiredPackages
                serviceInfo = info
            }
        }
    }

    private fun collectMatchingRoots(
        event: AccessibilityEvent,
        configuredTarget: String
    ): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()

        fun tryAddRoot(candidate: AccessibilityNodeInfo?) {
            if (candidate == null) return
            val pkg = candidate.packageName?.toString()
            val matchesTarget = pkg.isNullOrBlank() ||
                AccessibilityConfig.matchesMonitoredPackage(pkg, configuredTarget)
            if (!matchesTarget) {
                safeRecycleNode(candidate)
                return
            }
            if (roots.any { existing -> existing == candidate }) {
                safeRecycleNode(candidate)
                return
            }
            roots.add(candidate)
        }

        try {
            tryAddRoot(rootInActiveWindow)
        } catch (_: Exception) {
        }

        try {
            val interactiveWindows = windows
            if (interactiveWindows != null) {
                for (window in interactiveWindows) {
                    val windowRoot = try {
                        window.root
                    } catch (_: Exception) {
                        null
                    }
                    tryAddRoot(windowRoot)
                }
            }
        } catch (_: Exception) {
        }

        if (roots.isEmpty()) {
            try {
                tryAddRoot(event.source)
            } catch (_: Exception) {
            }
        }

        return roots
    }

    private fun safeRecycleNode(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                @Suppress("DEPRECATION")
                node.recycle()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        @Volatile
        var isServiceBound: Boolean = false
            private set

        @Volatile
        private var activeServiceRef: UberAccessibilityService? = null

        fun syncTargetPackage(targetPackage: String) {
            activeServiceRef?.applyTargetPackageToServiceInfo(targetPackage)
        }
    }
}
