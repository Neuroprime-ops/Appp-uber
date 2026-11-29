package com.copiloto.detector.ui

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schedule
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.copiloto.detector.data.OfferEntity
import com.copiloto.detector.detection.EventClassification
import com.copiloto.detector.extraction.DistanceParser
import com.copiloto.detector.extraction.DurationParser
import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.extraction.MoneyParser
import com.copiloto.detector.extraction.OfferExtractionResult
import com.copiloto.detector.monitoring.MonitoringState
import com.copiloto.detector.repository.PerformanceSummary
import com.copiloto.detector.ui.components.DataSourceBadge
import com.copiloto.detector.ui.components.FieldStatusBadge
import com.copiloto.detector.ui.components.LastEventTelemetryCard
import com.copiloto.detector.ui.components.MetricCell
import com.copiloto.detector.ui.components.StatusIndicatorRow
import com.copiloto.detector.ui.components.StatusPill
import com.copiloto.detector.ui.components.TelemetryCard
import com.copiloto.detector.ui.components.formatEpochMs
import com.copiloto.detector.ui.components.formatLatencyMs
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
import com.copiloto.detector.ui.theme.NavySurfaceVariant
import com.copiloto.detector.ui.theme.SlateSecondary
import com.example.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    monitoringState: MonitoringState,
    latestOffer: OfferEntity?,
    decodedExtraction: OfferExtractionResult?,
    performance: PerformanceSummary,
    onOpenAccessibilitySettings: () -> Unit,
    onRefreshStatus: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToDiagnostics: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onOpenOfferDetail: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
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
                                contentDescription = "Radar de telemetria",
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
                                text = "Detector de ofertas • Leitura local",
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

                // 1. Service Status Card
                TelemetryCard(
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
                            text = "STATUS DO SERVIÇO",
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
                        label = "Acessibilidade",
                        valueText = if (monitoringState.isAccessibilityEnabledInSystem) {
                            if (monitoringState.isServiceConnected) "Habilitada e conectada" else "Habilitada (aguardando vínculo)"
                        } else {
                            stringResource(R.string.status_accessibility_disabled)
                        },
                        isPositive = monitoringState.isAccessibilityEnabledInSystem && monitoringState.isServiceConnected
                    )

                    StatusIndicatorRow(
                        label = "Uber Driver (${monitoringState.configuredTargetPackage})",
                        valueText = if (monitoringState.isUberDriverInstalled) {
                            val ver = monitoringState.installedUberVersionName?.let { " v$it" } ?: ""
                            "Instalado$ver"
                        } else {
                            stringResource(R.string.status_uber_not_installed)
                        },
                        isPositive = monitoringState.isUberDriverInstalled
                    )

                    StatusIndicatorRow(
                        label = "Janela ativa",
                        valueText = if (monitoringState.isUberInForeground) {
                            stringResource(R.string.status_uber_in_use)
                        } else {
                            "Fora de foco (${monitoringState.activeForegroundPackage ?: "nenhum evento"})"
                        },
                        isPositive = if (monitoringState.isUberInForeground) true else null
                    )

                    StatusIndicatorRow(
                        label = "Máquina de estado",
                        valueText = monitoringState.lifecycleState.displayNamePt,
                        isPositive = null
                    )

                    StatusIndicatorRow(
                        label = "Último evento recebido",
                        valueText = if (monitoringState.lastEventTimestampMs != null) {
                            "${formatEpochMs(monitoringState.lastEventTimestampMs)} (${monitoringState.lastEventTypeName ?: "—"})"
                        } else {
                            "Nenhum evento recebido"
                        },
                        isPositive = null
                    )

                    if (!monitoringState.isAccessibilityEnabledInSystem || !monitoringState.isServiceConnected) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AmberContainer,
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = AmberWarning,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "A habilitação do serviço de acessibilidade deve ser feita manualmente nas configurações oficiais do Android.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }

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
                            Icon(
                                imageVector = Icons.Filled.AccessibilityNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_open_accessibility))
                        }

                        OutlinedButton(
                            onClick = onRefreshStatus,
                            border = BorderStroke(1.dp, NavyBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("refresh_service_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_refresh_status))
                        }
                    }
                }

                // 2. Last Event & Extracted Texts Card
                LastEventTelemetryCard(monitoringState = monitoringState)

                // 3. Latest Real Offer Card
                TelemetryCard(
                    modifier = Modifier.testTag("latest_offer_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ÚLTIMA OFERTA REAL DETECTADA",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan
                        )
                        if (latestOffer != null) {
                            DataSourceBadge(
                                sourceName = latestOffer.extractionMethod,
                                isSimulated = false
                            )
                        }
                    }

                    if (latestOffer == null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = NavySurfaceVariant,
                            border = BorderStroke(1.dp, NavyBorder.copy(alpha = 0.6f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DirectionsCar,
                                    contentDescription = null,
                                    tint = SlateSecondary,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "Nenhuma oferta real do Uber Driver registrada até o momento.",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Este painel exibe exclusivamente detecções originadas por eventos reais de acessibilidade do Uber Driver. Para testar o motor de extração sem uma corrida real, utilize o Modo Simulado na tela de Diagnóstico.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateSecondary
                                )
                            }
                        }
                    } else {
                        val classificationLabel = runCatching {
                            EventClassification.valueOf(latestOffer.classification).displayNamePt
                        }.getOrDefault(latestOffer.classification)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    text = latestOffer.amountCents?.let { MoneyParser.formatCentsToBrl(it) }
                                        ?: "Valor inconclusivo",
                                    style = MaterialTheme.typography.displaySmall,
                                    color = if (latestOffer.amountCents != null) EmeraldActive else AmberWarning
                                )
                                Text(
                                    text = "$classificationLabel • ${formatEpochMs(latestOffer.updatedAtEpochMs)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateSecondary
                                )
                            }

                            StatusPill(
                                label = if (latestOffer.isCompleteRead) "Leitura completa" else "Leitura parcial",
                                color = if (latestOffer.isCompleteRead) EmeraldActive else AmberWarning,
                                backgroundColor = if (latestOffer.isCompleteRead) EmeraldContainer else AmberContainer,
                                showDot = false
                            )
                        }

                        HorizontalDivider(color = NavyBorder.copy(alpha = 0.7f))

                        OfferFieldDetailRow(
                            label = "Valor da oferta",
                            valueText = latestOffer.amountCents?.let { MoneyParser.formatCentsToBrl(it) } ?: "—",
                            status = decodedExtraction?.amountCents?.status
                                ?: if (latestOffer.amountCents != null) FieldStatus.IDENTIFIED else FieldStatus.NOT_AVAILABLE
                        )
                        OfferFieldDetailRow(
                            label = "Distância até embarque",
                            valueText = latestOffer.pickupDistanceMeters?.let { DistanceParser.formatMeters(it) } ?: "—",
                            status = decodedExtraction?.pickupDistanceMeters?.status
                                ?: if (latestOffer.pickupDistanceMeters != null) FieldStatus.IDENTIFIED else FieldStatus.NOT_AVAILABLE
                        )
                        OfferFieldDetailRow(
                            label = "Tempo até embarque",
                            valueText = latestOffer.pickupDurationSeconds?.let { DurationParser.formatSeconds(it) } ?: "—",
                            status = decodedExtraction?.pickupDurationSeconds?.status
                                ?: if (latestOffer.pickupDurationSeconds != null) FieldStatus.IDENTIFIED else FieldStatus.NOT_AVAILABLE
                        )
                        OfferFieldDetailRow(
                            label = "Distância da viagem",
                            valueText = latestOffer.tripDistanceMeters?.let { DistanceParser.formatMeters(it) } ?: "—",
                            status = decodedExtraction?.tripDistanceMeters?.status
                                ?: if (latestOffer.tripDistanceMeters != null) FieldStatus.IDENTIFIED else FieldStatus.NOT_AVAILABLE
                        )
                        OfferFieldDetailRow(
                            label = "Tempo da viagem",
                            valueText = latestOffer.tripDurationSeconds?.let { DurationParser.formatSeconds(it) } ?: "—",
                            status = decodedExtraction?.tripDurationSeconds?.status
                                ?: if (latestOffer.tripDurationSeconds != null) FieldStatus.IDENTIFIED else FieldStatus.NOT_AVAILABLE
                        )
                        OfferFieldDetailRow(
                            label = "Origem",
                            valueText = latestOffer.originText ?: "—",
                            status = decodedExtraction?.origin?.status
                                ?: if (latestOffer.originText != null) FieldStatus.IDENTIFIED else FieldStatus.NOT_AVAILABLE
                        )
                        OfferFieldDetailRow(
                            label = "Destino",
                            valueText = latestOffer.destinationText ?: "—",
                            status = decodedExtraction?.destination?.status
                                ?: if (latestOffer.destinationText != null) FieldStatus.IDENTIFIED else FieldStatus.NOT_AVAILABLE
                        )

                        if (!latestOffer.additionalInfo.isNullOrBlank()) {
                            OfferFieldDetailRow(
                                label = "Informações adicionais",
                                valueText = latestOffer.additionalInfo,
                                status = FieldStatus.IDENTIFIED
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Schedule,
                                    contentDescription = null,
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Latência interna: ${formatLatencyMs(latestOffer.totalLatencyMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricCyan
                                )
                            }

                            OutlinedButton(
                                onClick = { onOpenOfferDetail(latestOffer.id) },
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("open_latest_offer_detail_button")
                            ) {
                                Text("Auditar campos")
                            }
                        }
                    }
                }

                // 3. Performance Metrics Card
                TelemetryCard {
                    Text(
                        text = "DESEMPENHO INTERNO (EVENTOS REAIS)",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricCyan
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricCell(
                            label = "Eventos recebidos",
                            value = performance.totalEventsReceived.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Possíveis ofertas",
                            value = performance.probableOffersCount.toString(),
                            accentColor = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricCell(
                            label = "Leituras completas",
                            value = performance.completeReadsCount.toString(),
                            accentColor = EmeraldActive,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Leituras parciais",
                            value = performance.incompleteReadsCount.toString(),
                            accentColor = AmberWarning,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricCell(
                            label = "Descartados",
                            value = performance.discardedEventsCount.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Latência média",
                            value = formatLatencyMs(performance.averageLatencyMs),
                            accentColor = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    MetricCell(
                        label = "Último tempo de processamento interno (T0 → T6)",
                        value = formatLatencyMs(performance.lastProcessingLatencyMs),
                        accentColor = ElectricCyan,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Nota técnica: a latência exibida mede exclusivamente o processamento interno após o Android entregar o evento ao serviço (T0→T6), não o tempo desde o despacho no servidor do Uber.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateSecondary
                    )
                }

                // 4. Quick Action Bar
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onNavigateToHistory,
                        border = BorderStroke(1.dp, NavyBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_history_button")
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Histórico")
                    }

                    OutlinedButton(
                        onClick = onNavigateToDiagnostics,
                        border = BorderStroke(1.dp, NavyBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_diagnostics_button")
                    ) {
                        Icon(Icons.Filled.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Diagnóstico e Simulação")
                    }

                    OutlinedButton(
                        onClick = onNavigateToSettings,
                        border = BorderStroke(1.dp, NavyBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_settings_button")
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Configurações")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun OfferFieldDetailRow(
    label: String,
    valueText: String,
    status: FieldStatus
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
                text = valueText,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = if (valueText.startsWith("R$") || valueText.contains("km") || valueText.contains("min")) {
                        MonoFontFamily
                    } else {
                        MaterialTheme.typography.bodyLarge.fontFamily
                    },
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        FieldStatusBadge(status = status)
    }
}
