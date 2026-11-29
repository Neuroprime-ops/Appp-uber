# Relatório de Validação — Copiloto Detector (Bancada Experimental)

**Versão:** 2.0 (Bancada Experimental Simplificada)  
**Pacote (`applicationId`):** `com.copiloto.detector` (`namespace`: `com.example`)  
**Data da verificação automatizada:** 29/11/2026

---

## 1. Inspeção de Capacidades do Ambiente

| Capacidade | Situação | Observação |
|---|---|---|
| Compilar projeto Android | Confirmada | `compile_applet` e `:app:assembleDebug` concluídos sem erros |
| Configurar AccessibilityService | Confirmada | `UberAccessibilityService` declarado no `AndroidManifest.xml` e `accessibility_service_config.xml` |
| Executar testes automatizados | Confirmada | `:app:testDebugUnitTest` (20 testes via JUnit 4 + Robolectric SDK 36) aprovado com 0 falhas |
| Gerar APK instalável | Confirmada | `app/build/outputs/apk/debug/app-debug.apk` (61 MB) gerado |
| Testar em dispositivo físico | Não confirmada | Ambiente cloud Linux sem ADB, sem dispositivo físico e sem `com.ubercab.driver` instalado |

---

## 2. O Que Foi Auditado, Corrigido e Simplificado

1. **Correção de ciclo de vida ao sair do Uber Driver (`UberAccessibilityService` + `MonitoringManager`):**
   - Corrigida falha em que trocar do Uber Driver para outro aplicativo acionava `notifyServiceInterrupted`, marcando falsamente `isServiceConnected = false`. Agora usa `onForegroundLeftTarget(...)` e `onTargetWindowLeft(...)`.
2. **Sondagem segura de `TYPE_WINDOWS_CHANGED` com pacote nulo (`UberAccessibilityService`):**
   - Permite sondar janelas interativas do pacote alvo quando `event.packageName == null`, abortando sem leitura se nenhuma janela corresponder ao `com.ubercab.driver`.
3. **Separação explícita de dados brutos da árvore (`AccessibilityTreeReader` + `MonitoringState`):**
   - `TreeSnapshot` e `MonitoringState` agora expõem separadamente `rawTexts` (`node.text`), `rawContentDescriptions` (`contentDescription`) e `availableIdentifiers` (`viewIdResourceName`, classe, profundidade e visibilidade), além do `OfferExtractionResult` completo mesmo em eventos não reconhecidos como oferta.
4. **Módulos pausados no fluxo principal (arquivos preservados sem exclusão):**
   - **OCR / MediaProjection / ML Kit (`ocr/*`):** `PipelineExecutionFlags.enableSecondaryOcr = false`; permissões `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `POST_NOTIFICATIONS` e `ScreenCaptureService` comentados no `AndroidManifest.xml`.
   - **Persistência Room (`data/*`, `repository/*`):** `PipelineExecutionFlags.persistToRoom = false` e abas de histórico removidas da navegação ativa.
   - **Deduplicação e máquina de estados (`OfferDetector`):** `PipelineExecutionFlags.useOfferDetectorAndDedup = false`, substituído por `buildDirectExperimentalOutcome(...)` para exibir toda leitura real na interface sem supressão.
   - **Simulação e telas comerciais (`DashboardScreen`, `HistoryScreen`, `OfferDetailScreen`, `DiagnosticManager`):** removidos da navegação ativa (`CopilotoDetectorRoot` exibe apenas `Bancada` e `Ajustes`).

---

## 3. Resultados dos Testes Executados

Comando executado: `gradle :app:testDebugUnitTest :app:assembleDebug`

- **`ExampleUnitTest` (1 teste):** Passou.
- **`ExampleRobolectricTest` (1 teste):** Passou (`app_name = "Copiloto Detector"`).
- **`OfferExtractorTest` (5 testes):** Todos passaram (valores em BRL, exclusão de notas, distâncias de embarque/viagem, durações e tratamento de ausência/ambiguidade).
- **`OfferDetectorTest` (4 testes):** Todos passaram.
- **`EventDeduplicatorTest` (4 testes):** Todos passaram.
- **`OfferRepositoryAndProcessorTest` (4 testes Robolectric + Room):** Todos passaram, incluindo o novo teste do modo experimental padrão (`persistToRoom = false`, atualização imediata de `MonitoringState` com textos, `contentDescription`, identificadores e `droppedEventsCount` em rajada).
- **`CopilotoDetectorUiTest` (1 teste Robolectric + Compose UI):** Passou (renderização dos 6 blocos da bancada experimental na tela `Bancada` e navegação para `Ajustes`).
- **Total:** **20/20 testes executados passaram** (`0` falhas, `0` ignorados, `BUILD SUCCESSFUL`).

---

## 4. Artefato Gerado e Classificação Final

- **APK Debug:** `app/build/outputs/apk/debug/app-debug.apk` (61 MB, pronto para instalação via `adb install` ou transferência direta para o aparelho).
- **Status final:** **PREPARADO PARA TESTE FÍSICO** (a validação com eventos reais do `com.ubercab.driver` depende exclusivamente da instalação e execução em celular físico Android).

---

## 5. Roteiro para Teste em Dispositivo Físico

1. Instalar `app/build/outputs/apk/debug/app-debug.apk` em um aparelho Android com o aplicativo **Uber Driver** (`com.ubercab.driver`) instalado.
2. Abrir o **Copiloto Detector**, tocar em **Abrir Acessibilidade**, localizar **Copiloto Detector (Leitura de Ofertas)** e ativar manualmente o serviço.
3. Retornar ao app e confirmar **Monitoramento ativo**, **Autorização no Android: Ativa no sistema** e **Vínculo do serviço: Conectado**.
4. Abrir o **Uber Driver**, entrar online e observar na tela **Bancada** (seções **A** a **F**) os eventos recebidos, textos brutos (`node.text`), `contentDescription`, `viewId`s, interpretação dos parsers, campos não identificados, latências (`T1→T2`, `T3→T4`, `T0→UI`) e logs copiáveis pelo botão **Copiar**.

