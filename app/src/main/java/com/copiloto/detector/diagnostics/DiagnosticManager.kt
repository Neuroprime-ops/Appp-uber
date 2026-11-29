package com.copiloto.detector.diagnostics

import com.copiloto.detector.accessibility.AccessibilityEventProcessor
import com.copiloto.detector.accessibility.TreeSnapshot
import com.copiloto.detector.detection.DetectionOutcome

data class SimulatedOfferPreset(
    val id: String,
    val title: String,
    val description: String,
    val lines: List<String>
)

class DiagnosticManager(
    private val eventProcessor: AccessibilityEventProcessor,
    private val diagnosticLogger: DiagnosticLogger
) {
    val presets: List<SimulatedOfferPreset> = listOf(
        SimulatedOfferPreset(
            id = "complete_offer",
            title = "Oferta completa UberX",
            description = "Simula cartão com valor, embarque, viagem, origem e destino.",
            lines = listOf(
                "UberX",
                "R$ 24,80",
                "4 min (1,2 km) até o embarque",
                "19 min (9,6 km) viagem",
                "Embarque: Av. Paulista, 1578 - Bela Vista",
                "Destino: Rua Vergueiro, 3185 - Vila Mariana",
                "Aceitar"
            )
        ),
        SimulatedOfferPreset(
            id = "partial_offer",
            title = "Oferta parcial / incompleta",
            description = "Simula ausência de distância total e destino não informado.",
            lines = listOf(
                "Comfort",
                "R$ 16,50",
                "6 min (2,1 km) até o embarque",
                "Rua Augusta, 900 - Consolação",
                "Aceitar"
            )
        ),
        SimulatedOfferPreset(
            id = "ambiguous_event",
            title = "Evento ambíguo / inconclusivo",
            description = "Simula texto numérico sem contexto suficiente para confirmar oferta.",
            lines = listOf(
                "R$ 15,00",
                "R$ 19,50",
                "Resumo semanal"
            )
        )
    )

    suspend fun runSimulatedDiagnostic(
        customLines: List<String>,
        presetLabel: String = "Diagnóstico manual"
    ): DetectionOutcome {
        val t0 = System.nanoTime()
        val nowMs = System.currentTimeMillis()
        val cleanLines = customLines.map { it.trim() }.filter { it.isNotBlank() }

        diagnosticLogger.log(
            severity = LogSeverity.INFO,
            category = "Simulação",
            message = "Executando teste simulado ($presetLabel) com ${cleanLines.size} linhas. Dados marcados como SIMULAÇÃO.",
            isSimulated = true
        )

        val snapshot = TreeSnapshot(
            packageName = "com.ubercab.driver [SIMULADO]",
            eventType = 2048,
            eventTypeName = "SIMULATED_DIAGNOSTIC_TEST",
            receivedAtEpochMs = nowMs,
            t0ReceivedNanos = t0,
            t1ReadStartNanos = t0 + 150_000L,
            t2ReadEndNanos = t0 + 450_000L,
            nodesExamined = cleanLines.size,
            truncatedByLimit = false,
            hadRootWindow = true,
            hadReadError = false,
            readErrorMessage = null,
            nodeRecords = emptyList(),
            orderedTexts = cleanLines,
            structureSignature = "sim:${cleanLines.size}:${cleanLines.firstOrNull()?.take(12) ?: ""}"
        )

        return eventProcessor.processSnapshot(snapshot, isSimulatedDiagnostic = true)
    }
}
