package com.copiloto.detector.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedDeque

enum class FailureCode(val labelPt: String) {
    SERVICE_DISABLED("Serviço de acessibilidade desabilitado"),
    UBER_NOT_INSTALLED("Uber Driver não instalado"),
    PACKAGE_UNCONFIRMED("Pacote monitorado não confirmado"),
    NO_ACCESSIBLE_ROOT("Evento sem raiz acessível"),
    EMPTY_TREE("Árvore de acessibilidade vazia"),
    TEXT_UNAVAILABLE("Texto indisponível na árvore"),
    READ_INTERRUPTED("Leitura interrompida"),
    INCONCLUSIVE_OFFER("Oferta inconclusiva"),
    OCR_UNAVAILABLE("OCR indisponível"),
    CAPTURE_UNAUTHORIZED("Captura de tela não autorizada"),
    SECURE_SCREEN_BLOCKED("Tela protegida (FLAG_SECURE)"),
    DATABASE_ERROR("Falha no banco de dados local"),
    PROCESSING_ERROR("Falha interna de processamento")
}

enum class LogSeverity {
    INFO,
    WARNING,
    ERROR
}

data class DiagnosticLogEntry(
    val id: Long,
    val timestampEpochMs: Long,
    val severity: LogSeverity,
    val category: String,
    val message: String,
    val failureCode: FailureCode? = null,
    val isSimulated: Boolean = false
)

class DiagnosticLogger(
    private val maxEntries: Int = 150
) {
    private val entries = ConcurrentLinkedDeque<DiagnosticLogEntry>()
    private var sequence = 0L

    private val _logsFlow = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val logsFlow: StateFlow<List<DiagnosticLogEntry>> = _logsFlow.asStateFlow()

    private val _activeFailures = MutableStateFlow<Map<FailureCode, String>>(emptyMap())
    val activeFailures: StateFlow<Map<FailureCode, String>> = _activeFailures.asStateFlow()

    @Synchronized
    fun log(
        severity: LogSeverity,
        category: String,
        message: String,
        failureCode: FailureCode? = null,
        isSimulated: Boolean = false
    ) {
        val entry = DiagnosticLogEntry(
            id = ++sequence,
            timestampEpochMs = System.currentTimeMillis(),
            severity = severity,
            category = category,
            message = message.take(280),
            failureCode = failureCode,
            isSimulated = isSimulated
        )
        entries.addFirst(entry)
        while (entries.size > maxEntries) {
            entries.removeLast()
        }
        _logsFlow.value = entries.toList()

        if (failureCode != null && severity != LogSeverity.INFO) {
            _activeFailures.value = _activeFailures.value + (failureCode to message)
        }
    }

    @Synchronized
    fun clearFailure(code: FailureCode) {
        if (_activeFailures.value.containsKey(code)) {
            _activeFailures.value = _activeFailures.value - code
        }
    }

    @Synchronized
    fun clearLogs() {
        entries.clear()
        _logsFlow.value = emptyList()
    }
}
