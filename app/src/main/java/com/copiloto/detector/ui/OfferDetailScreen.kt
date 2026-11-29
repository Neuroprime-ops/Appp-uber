package com.copiloto.detector.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.unit.dp
import com.copiloto.detector.data.OfferEntity
import com.copiloto.detector.detection.EventClassification
import com.copiloto.detector.detection.OfferLifecycleState
import com.copiloto.detector.diagnostics.LatencyMetrics
import com.copiloto.detector.extraction.DistanceParser
import com.copiloto.detector.extraction.DurationParser
import com.copiloto.detector.extraction.ExtractedField
import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.extraction.MoneyParser
import com.copiloto.detector.extraction.OfferExtractionResult
import com.copiloto.detector.ui.components.DataSourceBadge
import com.copiloto.detector.ui.components.FieldStatusBadge
import com.copiloto.detector.ui.components.MetricCell
import com.copiloto.detector.ui.components.StatusPill
import com.copiloto.detector.ui.components.TelemetryCard
import com.copiloto.detector.ui.components.formatEpochMs
import com.copiloto.detector.ui.components.formatLatencyMs
import com.copiloto.detector.ui.theme.AmberContainer
import com.copiloto.detector.ui.theme.AmberWarning
import com.copiloto.detector.ui.theme.CrimsonError
import com.copiloto.detector.ui.theme.ElectricCyan
import com.copiloto.detector.ui.theme.EmeraldActive
import com.copiloto.detector.ui.theme.MonoFontFamily
import com.copiloto.detector.ui.theme.NavyBorder
import com.copiloto.detector.ui.theme.NavySurfaceVariant
import com.copiloto.detector.ui.theme.SlateSecondary

@Composable
fun OfferDetailScreen(
    offer: OfferEntity?,
    extraction: OfferExtractionResult?,
    latencyMetrics: LatencyMetrics?,
    onBack: () -> Unit,
    onDelete: (Long) -> Unit,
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("detail_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Voltar"
                            )
                        }
                        Text(
                            text = "AUDITORIA DA OFERTA",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    if (offer != null) {
                        OutlinedButton(
                            onClick = {
                                onDelete(offer.id)
                                onBack()
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                            border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("detail_delete_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Excluir")
                        }
                    }
                }

                if (offer == null) {
                    TelemetryCard {
                        Text(
                            text = "Registro não encontrado ou já excluído.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = SlateSecondary
                        )
                    }
                } else {
                    if (offer.isSimulatedDiagnostic) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AmberContainer,
                            border = BorderStroke(1.dp, AmberWarning)
                        ) {
                            Text(
                                text = "REGISTRO DE SIMULAÇÃO DE DIAGNÓSTICO — Não representa uma oferta real recebida do Uber Driver.",
                                style = MaterialTheme.typography.labelLarge,
                                color = AmberWarning,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    val classificationLabel = runCatching {
                        EventClassification.valueOf(offer.classification).displayNamePt
                    }.getOrDefault(offer.classification)
                    val lifecycleLabel = runCatching {
                        OfferLifecycleState.valueOf(offer.lifecycleState).displayNamePt
                    }.getOrDefault(offer.lifecycleState)

                    TelemetryCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = offer.amountCents?.let { MoneyParser.formatCentsToBrl(it) }
                                    ?: "Valor não identificado",
                                style = MaterialTheme.typography.displaySmall.copy(fontFamily = MonoFontFamily),
                                color = if (offer.amountCents != null) EmeraldActive else AmberWarning
                            )
                            DataSourceBadge(
                                sourceName = offer.extractionMethod,
                                isSimulated = offer.isSimulatedDiagnostic
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                label = classificationLabel,
                                color = ElectricCyan,
                                backgroundColor = NavySurfaceVariant,
                                showDot = false
                            )
                            StatusPill(
                                label = lifecycleLabel,
                                color = SlateSecondary,
                                backgroundColor = NavySurfaceVariant,
                                showDot = false
                            )
                        }

                        Text(
                            text = "Criado em: ${formatEpochMs(offer.createdAtEpochMs)}\nÚltima atualização: ${formatEpochMs(offer.updatedAtEpochMs)}\nFingerprint: ${offer.fingerprint}",
                            style = MaterialTheme.typography.labelMedium,
                            color = SlateSecondary
                        )
                    }

                    // Field-by-field audit
                    TelemetryCard {
                        Text(
                            text = "CAMPOS INVESTIGADOS",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan
                        )

                        if (extraction != null) {
                            AuditFieldItem(
                                label = "Valor da oferta",
                                formattedValue = extraction.amountCents.normalizedValue?.let { MoneyParser.formatCentsToBrl(it) },
                                field = extraction.amountCents
                            )
                            AuditFieldItem(
                                label = "Distância até embarque",
                                formattedValue = extraction.pickupDistanceMeters.normalizedValue?.let { DistanceParser.formatMeters(it) },
                                field = extraction.pickupDistanceMeters
                            )
                            AuditFieldItem(
                                label = "Tempo até embarque",
                                formattedValue = extraction.pickupDurationSeconds.normalizedValue?.let { DurationParser.formatSeconds(it) },
                                field = extraction.pickupDurationSeconds
                            )
                            AuditFieldItem(
                                label = "Distância da viagem",
                                formattedValue = extraction.tripDistanceMeters.normalizedValue?.let { DistanceParser.formatMeters(it) },
                                field = extraction.tripDistanceMeters
                            )
                            AuditFieldItem(
                                label = "Tempo da viagem",
                                formattedValue = extraction.tripDurationSeconds.normalizedValue?.let { DurationParser.formatSeconds(it) },
                                field = extraction.tripDurationSeconds
                            )
                            AuditFieldItem(
                                label = "Origem",
                                formattedValue = extraction.origin.normalizedValue,
                                field = extraction.origin
                            )
                            AuditFieldItem(
                                label = "Destino",
                                formattedValue = extraction.destination.normalizedValue,
                                field = extraction.destination
                            )
                            AuditFieldItem(
                                label = "Informações adicionais",
                                formattedValue = extraction.additionalInfo.normalizedValue,
                                field = extraction.additionalInfo
                            )
                        } else {
                            Text(
                                text = "Detalhes estruturados indisponíveis para este registro.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateSecondary
                            )
                        }
                    }

                    // Latency breakdown
                    TelemetryCard {
                        Text(
                            text = "MÉTRICAS DE LATÊNCIA INTERNA (T0 → T7)",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan
                        )

                        if (latencyMetrics != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricCell(
                                    label = "Leitura árvore",
                                    value = formatLatencyMs(latencyMetrics.treeReadMs),
                                    modifier = Modifier.weight(1f)
                                )
                                MetricCell(
                                    label = "Extração",
                                    value = formatLatencyMs(latencyMetrics.extractionMs),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricCell(
                                    label = "Classif./Dedup",
                                    value = formatLatencyMs(latencyMetrics.classificationMs),
                                    modifier = Modifier.weight(1f)
                                )
                                MetricCell(
                                    label = "Persistência",
                                    value = formatLatencyMs(latencyMetrics.persistenceMs),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricCell(
                                    label = "OCR secundário",
                                    value = if (latencyMetrics.ocrWasExecuted) formatLatencyMs(latencyMetrics.ocrMs) else "Não usado",
                                    modifier = Modifier.weight(1f)
                                )
                                MetricCell(
                                    label = "Total interno",
                                    value = formatLatencyMs(latencyMetrics.totalInternalMs),
                                    accentColor = ElectricCyan,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            MetricCell(
                                label = "Total interno",
                                value = formatLatencyMs(offer.totalLatencyMs),
                                accentColor = ElectricCyan,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Original raw text
                    TelemetryCard {
                        Text(
                            text = "TEXTOS ORIGINAIS CAPTURADOS",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = NavySurfaceVariant,
                            border = BorderStroke(1.dp, NavyBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = offer.rawOriginalText.ifBlank { "(vazio)" },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> AuditFieldItem(
    label: String,
    formattedValue: String?,
    field: ExtractedField<T>
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            FieldStatusBadge(status = field.status)
        }
        Text(
            text = formattedValue ?: when (field.status) {
                FieldStatus.INCONCLUSIVE -> "Inconclusivo (${field.originalText ?: "ambíguo"})"
                FieldStatus.NOT_RECOGNIZED -> "Não reconhecido (${field.originalText ?: "—"})"
                else -> "Não disponível"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (field.status == FieldStatus.IDENTIFIED) EmeraldActive else SlateSecondary
        )
        Text(
            text = "Fonte: ${field.source.name} • Critério: ${field.confidenceReason.ifBlank { "—" }}",
            style = MaterialTheme.typography.labelSmall,
            color = SlateSecondary
        )
        HorizontalDivider(
            color = NavyBorder.copy(alpha = 0.5f),
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}
