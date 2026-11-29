package com.copiloto.detector.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.copiloto.detector.extraction.DataSource
import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.monitoring.MonitoringState
import com.copiloto.detector.ui.theme.AmberContainer
import com.copiloto.detector.ui.theme.AmberWarning
import com.copiloto.detector.ui.theme.CrimsonContainer
import com.copiloto.detector.ui.theme.CrimsonError
import com.copiloto.detector.ui.theme.CyanContainer
import com.copiloto.detector.ui.theme.ElectricCyan
import com.copiloto.detector.ui.theme.EmeraldActive
import com.copiloto.detector.ui.theme.EmeraldContainer
import com.copiloto.detector.ui.theme.MonoFontFamily
import com.copiloto.detector.ui.theme.NavyBorder
import com.copiloto.detector.ui.theme.NavySurface
import com.copiloto.detector.ui.theme.NavySurfaceVariant
import com.copiloto.detector.ui.theme.SlateMuted
import com.copiloto.detector.ui.theme.SlateSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TelemetryCard(
    modifier: Modifier = Modifier,
    accentBorderColor: Color = NavyBorder,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        border = BorderStroke(1.dp, accentBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    showDot: Boolean = true
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun FieldStatusBadge(status: FieldStatus, modifier: Modifier = Modifier) {
    val (label, fg, bg) = when (status) {
        FieldStatus.IDENTIFIED -> Triple("IDENTIFICADO", EmeraldActive, EmeraldContainer)
        FieldStatus.NOT_AVAILABLE -> Triple("NÃO DISPONÍVEL", SlateSecondary, NavySurfaceVariant)
        FieldStatus.NOT_RECOGNIZED -> Triple("NÃO RECONHECIDO", AmberWarning, AmberContainer)
        FieldStatus.INCONCLUSIVE -> Triple("INCONCLUSIVO", CrimsonError, CrimsonContainer)
    }
    StatusPill(label = label, color = fg, backgroundColor = bg, modifier = modifier, showDot = false)
}

@Composable
fun DataSourceBadge(sourceName: String, isSimulated: Boolean, modifier: Modifier = Modifier) {
    val (label, fg, bg) = when {
        isSimulated -> Triple("SIMULAÇÃO", AmberWarning, AmberContainer)
        sourceName == DataSource.OCR.name -> Triple("OCR ML KIT", ElectricCyan, CyanContainer)
        sourceName == DataSource.MERGED.name -> Triple("ACESS. + OCR", ElectricCyan, CyanContainer)
        else -> Triple("ACESSIBILIDADE", EmeraldActive, EmeraldContainer)
    }
    StatusPill(label = label, color = fg, backgroundColor = bg, modifier = modifier, showDot = false)
}

@Composable
fun MetricCell(
    label: String,
    value: String,
    accentColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = NavySurfaceVariant,
        border = BorderStroke(1.dp, NavyBorder.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = SlateSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun StatusIndicatorRow(
    label: String,
    valueText: String,
    isPositive: Boolean?,
    modifier: Modifier = Modifier
) {
    val dotColor = when (isPositive) {
        true -> EmeraldActive
        false -> CrimsonError
        null -> SlateMuted
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = SlateSecondary
            )
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelLarge,
            color = if (isPositive == true) EmeraldActive else if (isPositive == false) CrimsonError else MaterialTheme.colorScheme.onSurface
        )
    }
}

fun formatEpochMs(epochMs: Long?): String {
    if (epochMs == null || epochMs <= 0L) return "—"
    val formatter = SimpleDateFormat("dd/MM HH:mm:ss", Locale("pt", "BR"))
    return formatter.format(Date(epochMs))
}

fun formatTimeOnlyMs(epochMs: Long?): String {
    if (epochMs == null || epochMs <= 0L) return "—"
    val formatter = SimpleDateFormat("HH:mm:ss", Locale("pt", "BR"))
    return formatter.format(Date(epochMs))
}

fun formatLatencyMs(ms: Double?): String {
    if (ms == null || ms <= 0.0) return "—"
    return String.format(Locale("pt", "BR"), "%.2f ms", ms)
}

@Composable
fun LastEventTelemetryCard(
    monitoringState: MonitoringState,
    modifier: Modifier = Modifier
) {
    TelemetryCard(
        modifier = modifier.testTag("last_event_telemetry_card"),
        accentBorderColor = if (!monitoringState.lastReadErrorMessage.isNullOrBlank()) {
            CrimsonError.copy(alpha = 0.55f)
        } else {
            NavyBorder
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ÚLTIMO EVENTO REAL E TEXTOS EXTRAÍDOS",
                style = MaterialTheme.typography.labelLarge,
                color = ElectricCyan
            )
            monitoringState.lastEventClassification?.let { classification ->
                StatusPill(
                    label = classification.displayNamePt,
                    color = ElectricCyan,
                    backgroundColor = CyanContainer,
                    showDot = false
                )
            }
        }

        if (monitoringState.lastEventTimestampMs == null) {
            Text(
                text = "Nenhum evento real de acessibilidade recebido de ${monitoringState.configuredTargetPackage} nesta sessão.",
                style = MaterialTheme.typography.bodyMedium,
                color = SlateSecondary
            )
        } else {
            StatusIndicatorRow(
                label = "Tipo e horário",
                valueText = "${monitoringState.lastEventTypeName ?: "—"} • ${formatTimeOnlyMs(monitoringState.lastEventTimestampMs)}",
                isPositive = null
            )
            StatusIndicatorRow(
                label = "Nós / Textos lidos",
                valueText = "${monitoringState.lastNodesExamined} nós • ${monitoringState.lastTextsFound} textos",
                isPositive = if (monitoringState.lastTextsFound > 0) true else null
            )
            StatusIndicatorRow(
                label = "Latência até entrega na UI",
                valueText = formatLatencyMs(
                    monitoringState.lastUiPresentationLatencyMs
                        ?: monitoringState.lastLatencyMetrics?.totalInternalMs
                ),
                isPositive = null
            )

            if (!monitoringState.lastReadErrorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CrimsonContainer,
                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Erro de leitura: ${monitoringState.lastReadErrorMessage}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrimsonError,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            HorizontalDivider(color = NavyBorder.copy(alpha = 0.6f))

            Text(
                text = "Textos extraídos da árvore (${monitoringState.lastExtractedTexts.size}):",
                style = MaterialTheme.typography.bodyMedium,
                color = SlateSecondary
            )

            if (monitoringState.lastExtractedTexts.isEmpty()) {
                Text(
                    text = "Nenhum texto visível ou contentDescription disponível neste evento.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AmberWarning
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
                        monitoringState.lastExtractedTexts.take(15).forEachIndexed { idx, line ->
                            Text(
                                text = "${idx + 1}. $line",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (monitoringState.lastExtractedTexts.size > 15) {
                            Text(
                                text = "... +${monitoringState.lastExtractedTexts.size - 15} texto(s) adicional(is)",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
