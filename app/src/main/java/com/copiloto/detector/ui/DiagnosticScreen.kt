package com.copiloto.detector.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.copiloto.detector.diagnostics.DiagnosticLogEntry
import com.copiloto.detector.diagnostics.FailureCode
import com.copiloto.detector.diagnostics.LogSeverity
import com.copiloto.detector.extraction.DistanceParser
import com.copiloto.detector.extraction.DurationParser
import com.copiloto.detector.extraction.ExtractedField
import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.extraction.MoneyParser
import com.copiloto.detector.extraction.OfferExtractionResult
import com.copiloto.detector.monitoring.MonitoringState
import com.copiloto.detector.ui.components.FieldStatusBadge
import com.copiloto.detector.ui.components.MetricCell
import com.copiloto.detector.ui.components.StatusIndicatorRow
import com.copiloto.detector.ui.components.StatusPill
import com.copiloto.detector.ui.components.TelemetryCard
import com.copiloto.detector.ui.components.formatEpochMs
import com.copiloto.detector.ui.components.formatLatencyMs
import com.copiloto.detector.ui.components.formatTimeOnlyMs
import com.copiloto.detector.ui.theme.AmberWarning
import com.copiloto.detector.ui.theme.CrimsonContainer
import com.copiloto.detector.ui.theme.CrimsonError
import com.copiloto.detector.ui.theme.CyanContainer
import com.copiloto.detector.ui.theme.ElectricCyan
import com.copiloto.detector.ui.theme.EmeraldActive
import com.copiloto.detector.ui.theme.EmeraldContainer
import com.copiloto.detector.ui.theme.MonoFontFamily
import com.copiloto.detector.ui.theme.NavyBorder
import com.copiloto.detector.ui.theme.NavySurfaceVariant
import com.copiloto.detector.ui.theme.SlateSecondary
import com.example.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticScreen(
    monitoringState: MonitoringState,
    logs: List<DiagnosticLogEntry>,
    activeFailures: Map<FailureCode, String>,
    onOpenAccessibilitySettings: () -> Unit,
    onRefreshStatus: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (monitoringState.isMonitoringActive) EmeraldContainer else CyanContainer,
                            border = BorderStroke(
                                1.dp,
                                if (monitoringState.isMonitoringActive) EmeraldActive.copy(alpha = 0.5f) else ElectricCyan.copy(alpha = 0.4f)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Radar,
                                contentDescription = "Bancada Experimental",
                                tint = if (monitoringState.isMonitoringActive) EmeraldActive else ElectricCyan,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(24.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "COPILOTO DETECTOR",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Bancada Experimental • Somente Leitura",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateSecondary
                            )
                        }
                    }

                    IconButton(
                        onClick = onRefreshStatus,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("refresh_status_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_refresh_status),
                            tint = ElectricCyan
                        )
                    }
                }

                // A. Estado do Serviço
                TelemetryCard(
                    modifier = Modifier.testTag("service_status_card"),
                    accentBorderColor = if (monitoringState.isMonitoringActive) {
                        EmeraldActive.copy(alpha = 0.55f)
                    } else {
                        AmberWarning.copy(alpha = 0.5f)
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "A. ESTADO DO SERVIÇO",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan
                        )
                        StatusPill(
                            label = if (monitoringState.isMonitoringActive) {
                                stringResource(R.string.status_monitoring_active)
                            } else {
                                stringResource(R.string.status_monitoring_inactive)
                            },
                            color = if (monitoringState.isMonitoringActive) EmeraldActive else CrimsonError,
                            backgroundColor = if (monitoringState.isMonitoringActive) EmeraldContainer else CrimsonContainer
                        )
                    }

                    StatusIndicatorRow(
                        label = "Autorização no Android",
                        valueText = if (monitoringState.isAccessibilityEnabledInSystem) "Ativa no sistema" else "Inativa no sistema",
                        isPositive = monitoringState.isAccessibilityEnabledInSystem
                    )
                    StatusIndicatorRow(
                        label = "Vínculo do serviço",
                        valueText = if (monitoringState.isServiceConnected) "Conectado (onServiceConnected)" else "Desconectado",
                        isPositive = monitoringState.isServiceConnected
                    )
                    StatusIndicatorRow(
                        label = "Alvo (${monitoringState.configuredTargetPackage})",
                        valueText = if (monitoringState.isUberDriverInstalled) {
                            val ver = monitoringState.installedUberVersionName?.let { " v$it" } ?: ""
                            "Instalado$ver"
                        } else {
                            stringResource(R.string.status_uber_not_installed)
                        },
                        isPositive = monitoringState.isUberDriverInstalled
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onOpenAccessibilitySettings,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_accessibility_button")
                        ) {
                            Icon(Icons.Filled.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.action_open_accessibility))
                        }

                        OutlinedButton(
                            onClick = onRefreshStatus,
                            border = BorderStroke(1.dp, NavyBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("refresh_service_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_refresh_status))
                        }
                    }
                }

                // B. Último Evento Recebido
                TelemetryCard(modifier = Modifier.testTag("last_event_card")) {
                    Text(
                        text = "B. ÚLTIMO EVENTO REAL",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricCyan
                    )

                    if (monitoringState.lastEventTimestampMs == null) {
                        Text(
                            text = "Nenhum evento real recebido de ${monitoringState.configuredTargetPackage} até o momento.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateSecondary
                        )
                    } else {
                        StatusIndicatorRow(
                            label = "Horário",
                            valueText = formatEpochMs(monitoringState.lastEventTimestampMs),
                            isPositive = null
                        )
                        StatusIndicatorRow(
                            label = "Pacote de origem",
                            valueText = monitoringState.lastSourcePackage ?: "—",
                            isPositive = true
                        )
                        StatusIndicatorRow(
                            label = "Tipo do evento",
                            valueText = monitoringState.lastEventTypeName ?: "—",
                            isPositive = null
                        )
                        StatusIndicatorRow(
                            label = "Estado de processamento",
                            valueText = monitoringState.lastProcessingStatus,
                            isPositive = null
                        )
                    }
                }

                // C. Leitura da Árvore de Acessibilidade (textos brutos, descrições e IDs)
                TelemetryCard(modifier = Modifier.testTag("tree_read_card")) {
                    Text(
                        text = "C. LEITURA DA ÁRVORE (DADOS BRUTOS)",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricCyan
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricCell(
                            label = "Nós lidos",
                            value = monitoringState.lastNodesExamined.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Textos",
                            value = monitoringState.lastExtractedTexts.size.toString(),
                            accentColor = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Descrições",
                            value = monitoringState.lastExtractedDescriptions.size.toString(),
                            accentColor = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (monitoringState.lastTruncatedByLimit) {
                        Text(
                            text = "Aviso: árvore atingiu o limite máximo de nós configurados (${monitoringState.lastNodesExamined}).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AmberWarning
                        )
                    }

                    RawItemListBlock(
                        title = "Textos extraídos (node.text)",
                        items = monitoringState.lastExtractedTexts,
                        emptyMessage = "Nenhum text bruto extraído neste evento."
                    )

                    RawItemListBlock(
                        title = "Descrições extraídas (contentDescription)",
                        items = monitoringState.lastExtractedDescriptions,
                        emptyMessage = "Nenhuma contentDescription extraída neste evento."
                    )

                    RawItemListBlock(
                        title = "Identificadores disponíveis (viewId / classe / prof. / vis.)",
                        items = monitoringState.lastAvailableIdentifiers,
                        emptyMessage = "Nenhum viewIdResourceName exposto neste evento.",
                        maxItems = 15
                    )
                }

                // D. Interpretação dos Parsers + E. Campos Não Reconhecidos
                val extraction = monitoringState.lastExtractionResult
                TelemetryCard(modifier = Modifier.testTag("parser_result_card")) {
                    Text(
                        text = "D. INTERPRETAÇÃO DOS DADOS (PARSERS)",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricCyan
                    )

                    if (extraction == null) {
                        Text(
                            text = "Aguardando primeiro evento real do Uber Driver para executar os parsers sobre os textos da árvore.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateSecondary
                        )
                    } else {
                        ParsedFieldRow(
                            label = "Valor da oferta",
                            formattedValue = extraction.amountCents.normalizedValue?.let { MoneyParser.formatCentsToBrl(it) },
                            field = extraction.amountCents
                        )
                        ParsedFieldRow(
                            label = "Distância até embarque",
                            formattedValue = extraction.pickupDistanceMeters.normalizedValue?.let { DistanceParser.formatMeters(it) },
                            field = extraction.pickupDistanceMeters
                        )
                        ParsedFieldRow(
                            label = "Distância da viagem",
                            formattedValue = extraction.tripDistanceMeters.normalizedValue?.let { DistanceParser.formatMeters(it) },
                            field = extraction.tripDistanceMeters
                        )
                        ParsedFieldRow(
                            label = "Tempo até embarque",
                            formattedValue = extraction.pickupDurationSeconds.normalizedValue?.let { DurationParser.formatSeconds(it) },
                            field = extraction.pickupDurationSeconds
                        )
                        ParsedFieldRow(
                            label = "Tempo da viagem",
                            formattedValue = extraction.tripDurationSeconds.normalizedValue?.let { DurationParser.formatSeconds(it) },
                            field = extraction.tripDurationSeconds
                        )
                        ParsedFieldRow(
                            label = "Origem",
                            formattedValue = extraction.origin.normalizedValue,
                            field = extraction.origin
                        )
                        ParsedFieldRow(
                            label = "Destino",
                            formattedValue = extraction.destination.normalizedValue,
                            field = extraction.destination
                        )

                        HorizontalDivider(color = NavyBorder.copy(alpha = 0.6f))

                        Text(
                            text = "E. CAMPOS NÃO IDENTIFICADOS / MOTIVOS",
                            style = MaterialTheme.typography.labelLarge,
                            color = AmberWarning
                        )

                        val nonIdentified = buildUnrecognizedFieldsSummary(extraction)
                        if (nonIdentified.isEmpty()) {
                            Text(
                                text = "Todos os campos principais foram identificados neste evento.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = EmeraldActive
                            )
                        } else {
                            nonIdentified.forEach { (fieldName, statusLabel, reason) ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "$fieldName — $statusLabel",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AmberWarning
                                    )
                                    Text(
                                        text = reason,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SlateSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // F. Diagnóstico, Erros, Latência e Logs Técnicos
                TelemetryCard(
                    modifier = Modifier.testTag("diagnostics_telemetry_card"),
                    accentBorderColor = if (activeFailures.isNotEmpty() || !monitoringState.lastReadErrorMessage.isNullOrBlank()) {
                        AmberWarning.copy(alpha = 0.7f)
                    } else {
                        NavyBorder
                    }
                ) {
                    Text(
                        text = "F. DIAGNÓSTICO E LATÊNCIA INTERNA",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricCyan
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricCell(
                            label = "Leitura (T1→T2)",
                            value = formatLatencyMs(monitoringState.lastLatencyMetrics?.treeReadMs),
                            accentColor = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Parser (T3→T4)",
                            value = formatLatencyMs(monitoringState.lastLatencyMetrics?.extractionMs),
                            accentColor = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Total UI (T0→UI)",
                            value = formatLatencyMs(monitoringState.lastUiPresentationLatencyMs),
                            accentColor = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricCell(
                            label = "Eventos reais",
                            value = monitoringState.totalRealEventsReceived.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Erros leitura",
                            value = monitoringState.readErrorCount.toString(),
                            accentColor = if (monitoringState.readErrorCount > 0) CrimsonError else EmeraldActive,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Descartados",
                            value = monitoringState.droppedEventsCount.toString(),
                            accentColor = if (monitoringState.droppedEventsCount > 0) AmberWarning else SlateSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (!monitoringState.lastReadErrorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CrimsonContainer,
                            border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Último erro de leitura: ${monitoringState.lastReadErrorMessage}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrimsonError,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (monitoringState.eventTypeCounts.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            monitoringState.eventTypeCounts.forEach { (type, count) ->
                                StatusPill(
                                    label = "$type: $count",
                                    color = ElectricCyan,
                                    backgroundColor = NavySurfaceVariant,
                                    showDot = false
                                )
                            }
                        }
                    }

                    if (activeFailures.isNotEmpty()) {
                        activeFailures.forEach { (code, detail) ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CrimsonContainer,
                                border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = CrimsonError,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = code.labelPt,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = CrimsonError
                                        )
                                        Text(
                                            text = detail,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = NavyBorder.copy(alpha = 0.6f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LOGS TÉCNICOS (${logs.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val report = buildCopyableTechnicalReport(monitoringState, activeFailures, logs)
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Copiloto Detector Logs", report))
                                    Toast.makeText(context, "Registros copiados", Toast.LENGTH_SHORT).show()
                                },
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("copy_logs_button")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copiar")
                            }

                            OutlinedButton(
                                onClick = onClearLogs,
                                border = BorderStroke(1.dp, NavyBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("clear_logs_button")
                            ) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Limpar")
                            }
                        }
                    }

                    if (logs.isEmpty()) {
                        Text(
                            text = "Nenhum log técnico registrado ainda.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateSecondary
                        )
                    } else {
                        logs.take(30).forEach { entry ->
                            val color = when (entry.severity) {
                                LogSeverity.ERROR -> CrimsonError
                                LogSeverity.WARNING -> AmberWarning
                                LogSeverity.INFO -> ElectricCyan
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${formatTimeOnlyMs(entry.timestampEpochMs)} [${entry.category}]",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = color
                                )
                                Text(
                                    text = entry.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                HorizontalDivider(
                                    color = NavyBorder.copy(alpha = 0.4f),
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RawItemListBlock(
    title: String,
    items: List<String>,
    emptyMessage: String,
    maxItems: Int = 25
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "$title (${items.size}):",
            style = MaterialTheme.typography.bodyMedium,
            color = SlateSecondary
        )
        if (items.isEmpty()) {
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = SlateSecondary
            )
        } else {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = NavySurfaceVariant,
                border = BorderStroke(1.dp, NavyBorder.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items.take(maxItems).forEachIndexed { idx, line ->
                        Text(
                            text = "${idx + 1}. $line",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (items.size > maxItems) {
                        Text(
                            text = "... +${items.size - maxItems} item(ns) adicional(is)",
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ParsedFieldRow(
    label: String,
    formattedValue: String?,
    field: ExtractedField<T>
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = SlateSecondary
            )
            Text(
                text = formattedValue ?: field.originalText ?: "—",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (formattedValue != null && !field.originalText.isNullOrBlank() && field.originalText != formattedValue) {
                Text(
                    text = "Original: \"${field.originalText}\"",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = SlateSecondary
                )
            }
        }
        FieldStatusBadge(status = field.status)
    }
}

private fun buildUnrecognizedFieldsSummary(
    extraction: OfferExtractionResult
): List<Triple<String, String, String>> {
    val entries = listOf(
        "Valor da oferta" to extraction.amountCents,
        "Distância até embarque" to extraction.pickupDistanceMeters,
        "Distância da viagem" to extraction.tripDistanceMeters,
        "Tempo até embarque" to extraction.pickupDurationSeconds,
        "Tempo da viagem" to extraction.tripDurationSeconds,
        "Origem" to extraction.origin,
        "Destino" to extraction.destination
    )
    return entries.mapNotNull { (name, field) ->
        if (field.status == FieldStatus.IDENTIFIED) return@mapNotNull null
        val statusLabel = when (field.status) {
            FieldStatus.NOT_AVAILABLE -> "Não disponível"
            FieldStatus.NOT_RECOGNIZED -> "Não reconhecido"
            FieldStatus.INCONCLUSIVE -> "Inconclusivo"
            FieldStatus.IDENTIFIED -> "Identificado"
        }
        val orig = field.originalText?.let { " | bruto=\"$it\"" } ?: ""
        Triple(name, statusLabel, "${field.confidenceReason}$orig")
    }
}

private fun buildCopyableTechnicalReport(
    state: MonitoringState,
    failures: Map<FailureCode, String>,
    logs: List<DiagnosticLogEntry>
): String = buildString {
    appendLine("=== COPILOTO DETECTOR — LOG EXPERIMENTAL ===")
    appendLine("Acessibilidade sistema: ${state.isAccessibilityEnabledInSystem} | Conectado: ${state.isServiceConnected}")
    appendLine("Pacote alvo: ${state.configuredTargetPackage} (instalado=${state.isUberDriverInstalled}, v=${state.installedUberVersionName ?: "-"})")
    appendLine("Ultimo evento: ${state.lastEventTypeName ?: "-"} | pacote=${state.lastSourcePackage ?: "-"} | status=${state.lastProcessingStatus}")
    appendLine("Nos lidos: ${state.lastNodesExamined} | Textos: ${state.lastExtractedTexts.size} | Descricoes: ${state.lastExtractedDescriptions.size} | IDs: ${state.lastAvailableIdentifiers.size}")
    appendLine("Descartados: ${state.droppedEventsCount} | Erros leitura: ${state.readErrorCount}")
    state.lastLatencyMetrics?.let { m ->
        appendLine("Latencia: leitura=${"%.2f".format(m.treeReadMs)}ms, parser=${"%.2f".format(m.extractionMs)}ms, UI=${"%.2f".format(state.lastUiPresentationLatencyMs ?: 0.0)}ms")
    }
    if (!state.lastReadErrorMessage.isNullOrBlank()) {
        appendLine("Erro leitura: ${state.lastReadErrorMessage}")
    }
    if (state.lastExtractedTexts.isNotEmpty()) {
        appendLine("-- TEXTOS BRUTOS --")
        state.lastExtractedTexts.forEachIndexed { i, t -> appendLine("[$i] $t") }
    }
    if (state.lastExtractedDescriptions.isNotEmpty()) {
        appendLine("-- CONTENT DESCRIPTIONS --")
        state.lastExtractedDescriptions.forEachIndexed { i, d -> appendLine("[$i] $d") }
    }
    if (state.lastAvailableIdentifiers.isNotEmpty()) {
        appendLine("-- IDENTIFICADORES --")
        state.lastAvailableIdentifiers.take(20).forEach { appendLine(it) }
    }
    if (failures.isNotEmpty()) {
        appendLine("-- FALHAS ATIVAS --")
        failures.forEach { (k, v) -> appendLine("${k.name}: $v") }
    }
    appendLine("-- LOGS RECENTES (${logs.size}) --")
    logs.take(30).forEach {
        appendLine("${formatTimeOnlyMs(it.timestampEpochMs)} [${it.severity}] [${it.category}] ${it.message}")
    }
}
