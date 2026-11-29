# Copiloto Detector (Android Nativo)

Primeiro módulo tecnológico do projeto **Copiloto Uber**. O **Copiloto Detector** é um aplicativo Android nativo desenvolvido em Kotlin e Jetpack Compose para observar localmente a interface do **Uber Driver** via `AccessibilityService`, identificar possíveis ofertas de viagem, extrair e normalizar dados estruturados, deduplicar eventos repetidos, medir a latência interna de processamento e persistir o histórico localmente em SQLite (Room).

> **Escopo desta versão:** Detector e leitor exclusivamente passivo (somente leitura). Não realiza cliques automáticos, não aceita nem recusa corridas, não executa comandos de voz, não realiza análise financeira e não envia dados para servidores externos.

---

## Tecnologias Utilizadas

| Camada / Recurso | Tecnologia |
|---|---|
| Linguagem | Kotlin (`2.4.21`) |
| Interface | Jetpack Compose + Material Design 3 |
| Navegação | Navigation Compose com rotas `@Serializable` |
| Monitoramento | Android `AccessibilityService` (`UberAccessibilityService`) |
| Leitura da Árvore | `AccessibilityNodeInfo` (busca em largura iterativa e limitada) |
| Processamento Assíncrono | Kotlin Coroutines + `StateFlow` + `Channel.CONFLATED` |
| Persistência Local | Room (`2.7.0`) com KSP (`2.3.5`) |
| Preferências | Jetpack DataStore Preferences |
| OCR Secundário | Google ML Kit Text Recognition (`16.0.1`, modelo offline) |
| Captura Sob Demanda | `MediaProjection` + `ScreenCaptureService` (`foregroundServiceType="mediaProjection"`) |
| Testes | JUnit 4 + Robolectric (`4.16.1`) + Compose UI Test |
| Build | Gradle Kotlin DSL (AGP `9.1.1`, `compileSdk 36`, `targetSdk 36`, `minSdk 24`) |

---

## Requisitos e Justificativa de SDK

- **`applicationId`:** `com.copiloto.detector` (`namespace = "com.example"` mantido para compatibilidade estrutural com o template de compilação).
- **`minSdk = 24` (Android 7.0 Nougat):** Justifica-se por oferecer compatibilidade nativa com `AccessibilityService`, `Room`, `ML Kit Text Recognition`, `MediaProjection` (API 21+) e `Constraint/Compose` modernos, mantendo suporte amplo a smartphones utilizados por motoristas de aplicativo enquanto aplica verificações explícitas de `Build.VERSION.SDK_INT` para recursos das APIs 26+, 29+, 30+, 33+ e 34+.
- **`targetSdk = 36` / `compileSdk = 36.1`:** Alinhado às exigências atuais da plataforma Android e políticas de segurança (ex.: `android:exported` explícito, `foregroundServiceType="mediaProjection"`, `<queries>` em vez de `QUERY_ALL_PACKAGES` e `POST_NOTIFICATIONS` em tempo de execução).
- **Conexão com a internet:** Não necessária. O aplicativo não declara `android.permission.INTERNET` no `AndroidManifest.xml`.

---

## Estrutura do Projeto

```text
app/src/
 ├── main/
 │   ├── AndroidManifest.xml
 │   ├── java/
 │   │   ├── com/example/MainActivity.kt
 │   │   └── com/copiloto/detector/
 │   │       ├── CopilotoApp.kt
 │   │       ├── accessibility/
 │   │       │   ├── AccessibilityConfig.kt
 │   │       │   ├── AccessibilityTreeReader.kt
 │   │       │   ├── AccessibilityEventProcessor.kt
 │   │       │   └── UberAccessibilityService.kt
 │   │       ├── detection/
 │   │       │   ├── OfferClassifier.kt
 │   │       │   ├── OfferFingerprint.kt
 │   │       │   ├── EventDeduplicator.kt
 │   │       │   └── OfferDetector.kt
 │   │       ├── extraction/
 │   │       │   ├── ExtractionResult.kt
 │   │       │   ├── TextNormalizer.kt
 │   │       │   ├── MoneyParser.kt
 │   │       │   ├── DistanceParser.kt
 │   │       │   ├── DurationParser.kt
 │   │       │   └── OfferExtractor.kt
 │   │       ├── ocr/
 │   │       │   ├── OcrResultMapper.kt
 │   │       │   ├── OcrProcessor.kt
 │   │       │   ├── ScreenCaptureManager.kt
 │   │       │   └── ScreenCaptureService.kt
 │   │       ├── data/
 │   │       │   ├── AppDatabase.kt
 │   │       │   ├── OfferDao.kt
 │   │       │   ├── EventDao.kt
 │   │       │   ├── OfferEntity.kt
 │   │       │   └── EventEntity.kt
 │   │       ├── repository/
 │   │       │   └── OfferRepository.kt
 │   │       ├── monitoring/
 │   │       │   ├── MonitoringState.kt
 │   │       │   └── MonitoringManager.kt
 │   │       ├── diagnostics/
 │   │       │   ├── LatencyMetrics.kt
 │   │       │   ├── DiagnosticLogger.kt
 │   │       │   └── DiagnosticManager.kt
 │   │       └── ui/
 │   │           ├── CopilotoDetectorRoot.kt
 │   │           ├── DashboardScreen.kt
 │   │           ├── HistoryScreen.kt
 │   │           ├── OfferDetailScreen.kt
 │   │           ├── DiagnosticScreen.kt
 │   │           ├── SettingsScreen.kt
 │   │           ├── components/StatusComponents.kt
 │   │           ├── viewmodel/DetectorViewModel.kt
 │   │           └── theme/{Color,Type,Theme}.kt
 │   └── res/
 │       ├── values/strings.xml
 │       └── xml/accessibility_service_config.xml
 └── test/java/com/copiloto/detector/
     ├── extraction/OfferExtractorTest.kt
     ├── detection/OfferDetectorTest.kt
     ├── detection/EventDeduplicatorTest.kt
     ├── data/OfferRepositoryAndProcessorTest.kt
     └── ui/CopilotoDetectorUiTest.kt
```

---

## Como Abrir, Compilar, Testar e Gerar o APK

1. **Abrir o projeto:** Abra a pasta raiz no Android Studio (AGP 9.x+) ou utilize o Gradle instalado no ambiente.
2. **Compilar o módulo de aplicativo:**
   ```bash
   gradle :app:compileDebugKotlin
   ```
3. **Executar os testes automatizados (JUnit + Robolectric + Compose UI):**
   ```bash
   gradle :app:testDebugUnitTest
   ```
4. **Gerar o APK instalável de depuração:**
   ```bash
   gradle :app:assembleDebug
   ```
   O APK gerado estará em:
   `app/build/outputs/apk/debug/app-debug.apk`
5. **Instalar em dispositivo físico via ADB:**
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

---

## Como Habilitar o Serviço de Acessibilidade

Por política de segurança do Android, nenhum aplicativo pode ativar seu próprio `AccessibilityService` automaticamente:

1. Abra o **Copiloto Detector**.
2. No **Painel** ou em **Ajustes**, toque em **Abrir Acessibilidade**.
3. Nas configurações do Android, acesse **Apps instalados** (ou **Serviços transferidos por download**).
4. Selecione **Copiloto Detector (Leitura de Ofertas)**.
5. Ative a permissão e confirme o aviso de leitura do sistema.
6. Retorne ao aplicativo para confirmar `Acessibilidade habilitada` e `Monitoramento ativo`.

---

## Como Executar o Diagnóstico Simulado

1. Acesse a aba **Diagnóstico**.
2. Em **Modo de Diagnóstico Simulado**, escolha um cenário pronto (`Oferta completa UberX`, `Oferta parcial / incompleta` ou `Evento ambíguo / inconclusivo`) ou edite o texto linha a linha.
3. Toque em **Executar teste simulado**.
4. Os registros produzidos são salvos com a flag `isSimulatedDiagnostic = true` e exibem o selo **SIMULAÇÃO** no Histórico — nunca sendo exibidos como ofertas reais do Uber no Painel principal.

---

## Limitações Conhecidas

- **Dependência da árvore de acessibilidade do Uber Driver:** Elementos renderizados em `Canvas`, mapas, `SurfaceView` ou componentes sem texto/descrição acessível podem não aparecer na árvore (`AccessibilityNodeInfo`).
- **Telas protegidas (`FLAG_SECURE`):** Caso o sistema ou o aplicativo alvo aplique `FLAG_SECURE`, o `MediaProjection` retornará quadro bloqueado/vazio e o detector registrará a limitação `SECURE_SCREEN_BLOCKED` sem tentar contornar a proteção.
- **Restrições de ciclo de vida do Android:** Fabricantes com gerenciamento agressivo de bateria podem encerrar processos em segundo plano.
- **Validação física:** A captura de eventos reais do `com.ubercab.driver` depende de instalação e execução em celular Android físico com o aplicativo Uber Driver instalado.
