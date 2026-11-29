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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.copiloto.detector.accessibility.AccessibilityConfig
import com.copiloto.detector.monitoring.MonitoringState
import com.copiloto.detector.ui.components.StatusIndicatorRow
import com.copiloto.detector.ui.components.TelemetryCard
import com.copiloto.detector.ui.theme.ElectricCyan
import com.copiloto.detector.ui.theme.EmeraldActive
import com.copiloto.detector.ui.theme.SlateSecondary
import com.example.BuildConfig
import com.example.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    monitoringState: MonitoringState,
    onOpenAccessibilitySettings: () -> Unit,
    onSaveTargetPackage: (String) -> Unit,
    onToggleVerboseDiagnostics: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var targetPackageInput by rememberSaveable(monitoringState.configuredTargetPackage) {
        mutableStateOf(monitoringState.configuredTargetPackage)
    }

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
                Text(
                    text = "AJUSTES DA BANCADA",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )

                // 1. Accessibility Setup Instructions
                TelemetryCard {
                    Text(
                        text = "SERVIÇO DE ACESSIBILIDADE",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricCyan
                    )

                    StatusIndicatorRow(
                        label = "Estado atual",
                        valueText = if (monitoringState.isAccessibilityEnabledInSystem && monitoringState.isServiceConnected) {
                            "Habilitado e conectado"
                        } else if (monitoringState.isAccessibilityEnabledInSystem) {
                            "Habilitado no sistema (aguardando vínculo)"
                        } else {
                            "Desabilitado"
                        },
                        isPositive = monitoringState.isAccessibilityEnabledInSystem && monitoringState.isServiceConnected
                    )

                    Text(
                        text = "Instruções de habilitação manual:\n1. Toque em 'Abrir Acessibilidade' abaixo.\n2. Acesse 'Apps instalados' ou 'Serviços transferidos por download'.\n3. Selecione 'Copiloto Detector (Leitura de Ofertas)'.\n4. Ative a chave e confirme a permissão de leitura.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateSecondary
                    )

                    Button(
                        onClick = onOpenAccessibilitySettings,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_open_accessibility_button")
                    ) {
                        Icon(Icons.Filled.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_open_accessibility))
                    }
                }

                // 2. Target Package & Diagnostics Settings
                TelemetryCard {
                    Text(
                        text = "PACOTE MONITORADO E LOGS",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricCyan
                    )

                    OutlinedTextField(
                        value = targetPackageInput,
                        onValueChange = { targetPackageInput = it },
                        label = { Text("Pacote do Uber Driver") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("target_package_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSaveTargetPackage(targetPackageInput) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("save_target_package_button")
                        ) {
                            Text("Aplicar pacote")
                        }
                        OutlinedButton(
                            onClick = {
                                targetPackageInput = AccessibilityConfig.DEFAULT_UBER_DRIVER_PACKAGE
                                onSaveTargetPackage(AccessibilityConfig.DEFAULT_UBER_DRIVER_PACKAGE)
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Restaurar padrão")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Registrar logs técnicos detalhados",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = monitoringState.verboseDiagnosticsEnabled,
                            onCheckedChange = onToggleVerboseDiagnostics,
                            modifier = Modifier.testTag("verbose_diagnostics_switch")
                        )
                    }
                }

                // 3. Experimental Scope & Privacy
                TelemetryCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = EmeraldActive,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "ESCOPO EXPERIMENTAL E SEGURANÇA",
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldActive
                        )
                    }
                    Text(
                        text = "• Modo estritamente somente leitura (sem gestos ou cliques automáticos).\n• Sem permissão INTERNET e sem envio de dados externos.\n• OCR/MediaProjection, persistência Room e simulação estão pausados no fluxo principal para isolar a validação direta do AccessibilityService.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateSecondary
                    )
                }

                // 4. Version Info
                TelemetryCard {
                    Text(
                        text = "INFORMAÇÕES DO APK",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricCyan
                    )
                    Text(
                        text = "Versão: ${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE})\nApplication ID: ${BuildConfig.APPLICATION_ID}\nModo: Bancada Experimental AccessibilityService",
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateSecondary
                    )
                }
            }
        }
    }
}
