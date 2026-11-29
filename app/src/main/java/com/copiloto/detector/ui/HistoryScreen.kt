package com.copiloto.detector.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.copiloto.detector.extraction.DistanceParser
import com.copiloto.detector.extraction.DurationParser
import com.copiloto.detector.extraction.MoneyParser
import com.copiloto.detector.ui.components.DataSourceBadge
import com.copiloto.detector.ui.components.StatusPill
import com.copiloto.detector.ui.components.TelemetryCard
import com.copiloto.detector.ui.components.formatEpochMs
import com.copiloto.detector.ui.components.formatLatencyMs
import com.copiloto.detector.ui.theme.AmberContainer
import com.copiloto.detector.ui.theme.AmberWarning
import com.copiloto.detector.ui.theme.CrimsonError
import com.copiloto.detector.ui.theme.CyanContainer
import com.copiloto.detector.ui.theme.ElectricCyan
import com.copiloto.detector.ui.theme.EmeraldActive
import com.copiloto.detector.ui.theme.EmeraldContainer
import com.copiloto.detector.ui.theme.MonoFontFamily
import com.copiloto.detector.ui.theme.NavyBorder
import com.copiloto.detector.ui.theme.NavySurface
import com.copiloto.detector.ui.theme.NavySurfaceVariant
import com.copiloto.detector.ui.theme.SlateSecondary
import com.copiloto.detector.ui.viewmodel.HistoryFilter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    offers: List<OfferEntity>,
    currentFilter: HistoryFilter,
    onFilterChange: (HistoryFilter) -> Unit,
    onOpenDetail: (Long) -> Unit,
    onDeleteOffer: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val filteredOffers = when (currentFilter) {
        HistoryFilter.ALL -> offers
        HistoryFilter.REAL_ONLY -> offers.filter { !it.isSimulatedDiagnostic }
        HistoryFilter.SIMULATED_ONLY -> offers.filter { it.isSimulatedDiagnostic }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "HISTÓRICO LOCAL DE OFERTAS",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HistoryFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = currentFilter == filter,
                            onClick = { onFilterChange(filter) },
                            label = { Text(filter.labelPt) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanContainer,
                                selectedLabelColor = ElectricCyan
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("history_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }
        }

        if (filteredOffers.isEmpty()) {
            item {
                TelemetryCard(modifier = Modifier.widthIn(max = 860.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = SlateSecondary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Nenhum registro encontrado",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Quando ofertas forem detectadas pelo AccessibilityService (ou testadas no Modo Simulado), elas aparecerão aqui.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateSecondary
                        )
                    }
                }
            }
        } else {
            items(filteredOffers, key = { it.id }) { offer ->
                HistoryOfferCard(
                    offer = offer,
                    onClick = { onOpenDetail(offer.id) },
                    onDelete = { onDeleteOffer(offer.id) },
                    modifier = Modifier.widthIn(max = 860.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryOfferCard(
    offer: OfferEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val classificationLabel = runCatching {
        EventClassification.valueOf(offer.classification).displayNamePt
    }.getOrDefault(offer.classification)
    val lifecycleLabel = runCatching {
        OfferLifecycleState.valueOf(offer.lifecycleState).displayNamePt
    }.getOrDefault(offer.lifecycleState)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("history_item_${offer.id}"),
        shape = RoundedCornerShape(14.dp),
        color = NavySurface,
        border = BorderStroke(
            1.dp,
            if (offer.isSimulatedDiagnostic) AmberWarning.copy(alpha = 0.5f) else NavyBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = offer.amountCents?.let { MoneyParser.formatCentsToBrl(it) }
                            ?: "Valor inconclusivo",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                        color = if (offer.amountCents != null) EmeraldActive else AmberWarning
                    )
                    Text(
                        text = formatEpochMs(offer.updatedAtEpochMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateSecondary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    DataSourceBadge(
                        sourceName = offer.extractionMethod,
                        isSimulated = offer.isSimulatedDiagnostic
                    )
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_offer_${offer.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Excluir oferta",
                            tint = CrimsonError
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    label = classificationLabel,
                    color = ElectricCyan,
                    backgroundColor = CyanContainer,
                    showDot = false
                )
                StatusPill(
                    label = lifecycleLabel,
                    color = SlateSecondary,
                    backgroundColor = NavySurfaceVariant,
                    showDot = false
                )
                StatusPill(
                    label = if (offer.isCompleteRead) "Completa" else "Incompleta",
                    color = if (offer.isCompleteRead) EmeraldActive else AmberWarning,
                    backgroundColor = if (offer.isCompleteRead) EmeraldContainer else AmberContainer,
                    showDot = false
                )
                StatusPill(
                    label = formatLatencyMs(offer.totalLatencyMs),
                    color = ElectricCyan,
                    backgroundColor = NavySurfaceVariant,
                    showDot = false
                )
            }

            val summaryMetrics = listOfNotNull(
                offer.pickupDistanceMeters?.let { "Emb: ${DistanceParser.formatMeters(it)}" },
                offer.pickupDurationSeconds?.let { DurationParser.formatSeconds(it) },
                offer.tripDistanceMeters?.let { "Viag: ${DistanceParser.formatMeters(it)}" },
                offer.tripDurationSeconds?.let { DurationParser.formatSeconds(it) }
            ).joinToString(" • ")

            if (summaryMetrics.isNotBlank()) {
                Text(
                    text = summaryMetrics,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (!offer.originText.isNullOrBlank() || !offer.destinationText.isNullOrBlank()) {
                Text(
                    text = "${offer.originText ?: "Origem n/d"} → ${offer.destinationText ?: "Destino n/d"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateSecondary
                )
            }
        }
    }
}
