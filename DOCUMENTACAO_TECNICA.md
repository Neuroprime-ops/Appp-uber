# Documentação Técnica — Copiloto Detector v2.0

## 1. Visão Arquitetural

O **Copiloto Detector** segue uma arquitetura em camadas desacopladas (`accessibility` → `extraction` → `detection` → `ocr` → `data/repository` → `monitoring/diagnostics` → `ui`), permitindo que a lógica de negócio e interpretação de ofertas seja testada em JVM sem depender de interface ou chamadas de rede, e mantendo a base pronta para a futura incorporação de um motor de análise financeira sem acoplamento.

### Decisão de `applicationId` vs `namespace`
- **`applicationId`:** `com.copiloto.detector`, atendendo ao identificador de pacote solicitado para instalação isolada no dispositivo.
- **`namespace`:** mantido como `com.example` para preservar a classe `R`, `BuildConfig` e a `MainActivity` de entrada esperados pela infraestrutura do ambiente de build. Todos os componentes de domínio, serviço, persistência e UI residem no pacote `com.copiloto.detector.*`.

---

## 2. Fluxo Completo de Eventos

```text
Android AccessibilityManagerService
        │  onAccessibilityEvent(event) [T0]
        ▼
UberAccessibilityService (validação imediata de pacote alvo)
        │  leitura síncrona limitada da árvore [T1 → T2]
        ▼
TreeSnapshot (objeto imutável, sem referências a AccessibilityNodeInfo)
        │  Channel.CONFLATED (fora da Main Thread)
        ▼
AccessibilityEventProcessor
   ├── OfferExtractor [T3 → T4]
   ├── OfferDetector + EventDeduplicator [T5]
   ├── (Se oferta provável/identificada E faltam campos E OCR autorizado)
   │     └── ScreenCaptureManager (1 quadro) → OcrProcessor (ML Kit) → OcrResultMapper [T7]
   ├── OfferRepository / Room (OfferEntity + EventEntity) [T6]
   ├── MonitoringManager (StateFlow reativo para a UI)
   └── DiagnosticLogger (logs sanitizados + taxonomia de falhas)
```

---

## 3. Responsabilidade de Cada Camada

### 3.1 `accessibility/`
- **`AccessibilityConfig.kt`:** Centraliza o pacote padrão (`com.ubercab.driver`), tipos de eventos monitorados (`TYPE_WINDOW_STATE_CHANGED`, `TYPE_WINDOW_CONTENT_CHANGED`, `TYPE_VIEW_TEXT_CHANGED`, `TYPE_VIEW_SCROLLED`, `TYPE_WINDOWS_CHANGED`), profundidade máxima (`MAX_TREE_DEPTH = 14`), limite de nós (`MAX_NODES_EXAMINED = 160`) e intervalo mínimo de conflação (`100ms`).
- **`UberAccessibilityService.kt`:** Implementa `android.accessibilityservice.AccessibilityService` com `onServiceConnected()`, `onAccessibilityEvent()`, `onInterrupt()`, `onUnbind()` e `onDestroy()`.
  - Ao receber `TYPE_WINDOW_STATE_CHANGED`, atualiza se o app em primeiro plano é o pacote monitorado.
  - Se o evento pertence a outro aplicativo, retorna imediatamente **sem ler** `rootInActiveWindow` nem textos do aplicativo alheio.
  - Extrai o `TreeSnapshot` ainda na janela segura de vida do `AccessibilityNodeInfo` e despacha ao `AccessibilityEventProcessor`.
- **`AccessibilityTreeReader.kt`:** Percorre a árvore via BFS iterativo (`ArrayDeque`), preservando ordem de leitura, profundidade, `viewIdResourceName`, `className`, `contentDescription`, visibilidade e `groupId` estrutural. Recicla nós filhos obtidos manualmente em APIs `< 34` em blocos `finally` para evitar vazamentos.
- **`AccessibilityEventProcessor.kt`:** Executa em `Dispatchers.Default` usando `Channel(Channel.CONFLATED)` para descartar quadros obsoletos em rajadas de `WINDOW_CONTENT_CHANGED`.

### 3.2 `extraction/`
- **`TextNormalizer.kt`:** Normaliza espaços (`\u00A0`, `\u202F`), caracteres invisíveis e quebras de linha mantendo o texto bruto original.
- **`MoneyParser.kt`:** Interpreta `R$ 12,50`, `R$ 12.50`, `12,50`, `12.5` (quando validado por contexto), filtrando notas de passageiro (`4.95 ★`) e valores de bônus (`+R$ 4,00`) para evitar sobrescrever a tarifa principal. Armazena valores financeiros exclusivamente em **centavos (`Long`)** via `BigDecimal`, nunca `Float` ou `Double`.
- **`DistanceParser.kt`:** Normaliza `km` e `m` para **metros (`Int`)**, separando distância até embarque da distância da viagem por marcadores contextuais explícitos ou ordenação estrutural pareada; se houver apenas uma distância sem rótulo, marca como `INCONCLUSIVE`.
- **`DurationParser.kt`:** Normaliza `min`, `minutos`, `1 h 20 min` e `mm:ss` para **segundos (`Int`)**, separando tempo até embarque de tempo da viagem sem suposições.
- **`OfferExtractor.kt`:** Consolida os 8 campos obrigatórios com `FieldStatus` (`IDENTIFIED`, `NOT_AVAILABLE`, `NOT_RECOGNIZED`, `INCONCLUSIVE`), texto original, fonte (`DataSource`), horário e critério objetivo de confiança.

### 3.3 `detection/`
- **`OfferClassifier.kt`:** Define as 8 classificações de evento (`PROBABLE_OFFER`, `OFFER_IDENTIFIED`, `OFFER_UPDATED`, `DUPLICATE_EVENT`, `OFFER_DISMISSED`, `NON_OFFER_UI_CHANGE`, `INSUFFICIENT_DATA`, `INCONCLUSIVE_EVENT`) e os 5 estados da máquina de vida (`IDLE`, `POSSIBLE_OFFER`, `OFFER_IDENTIFIED`, `OFFER_UPDATED`, `OFFER_DISMISSED`).
- **`OfferFingerprint.kt`:** Gera hash SHA-256 determinístico combinando valor, distâncias, durações, origem/destino, assinatura estrutural e texto normalizado (excluindo ticks de cronômetro `mm:ss`). Nunca usa o valor monetário isolado como identidade única.
- **`EventDeduplicator.kt`:** Janela de rajada (`8s`) e janela de oferta ativa (`45s`). Distingue evento repetido, enriquecimento/atualização da mesma oferta, nova oferta com mesmo valor monetário (conflito de rota ou distância) e colisão sem identidade suficiente (`UncertainSeparateRecord`).
- **`OfferDetector.kt`:** Pontua múltiplos sinais (valor monetário, distância, tempo, rota e palavras-chave) e conduz transições da máquina de estados. Ao desaparecer a oferta ou trocar de janela, transita para `OFFER_DISMISSED` **sem presumir** aceitação ou recusa pelo motorista.

### 3.4 `ocr/`
- **`ScreenCaptureManager.kt` + `ScreenCaptureService.kt`:** Captura pontual sob demanda via `MediaProjection` + `ImageReader`, executando `ScreenCaptureService` com `FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION` e registrando `MediaProjection.Callback.onStop()` (exigência do Android 14+). Não realiza gravação contínua e recicla cada `Bitmap` em bloco `finally` sem gravar arquivos em disco.
- **`OcrProcessor.kt` + `OcrResultMapper.kt`:** Executa Google ML Kit Text Recognition (`TextRecognizerOptions.DEFAULT_OPTIONS`) preservando ordenação espacial dos blocos e complementa **apenas** campos ausentes/inconclusivos da acessibilidade (`DataSource.OCR` / `DataSource.MERGED`).

### 3.5 `data/` e `repository/`
- **`AppDatabase.kt`, `OfferEntity.kt`, `EventEntity.kt`, `OfferDao.kt`, `EventDao.kt`:** Banco Room local com índices em `fingerprint`, `createdAtEpochMs`, `receivedAtEpochMs` e `associatedOfferId`.
- **`OfferRepository.kt`:** Isola registros simulados (`isSimulatedDiagnostic = true`) das métricas e do cartão principal de ofertas reais (`observeLatestRealOffer()`), e implementa exclusão efetiva individual e total.

### 3.6 `diagnostics/` e `monitoring/`
- **`LatencyMetrics.kt`:** Mede marcos `T0` a `T7` com relógio monotônico (`System.nanoTime()`), calculando leitura de árvore, extração, classificação/deduplicação, OCR, persistência e latência interna total. Documenta explicitamente que a latência mede o processamento interno após a entrega do evento pelo Android, e não o tempo de despacho nos servidores do Uber.
- **`DiagnosticLogger.kt`:** Buffer circular limitado (150 entradas) com taxonomia explícita de falhas (`FailureCode`).
- **`MonitoringManager.kt`:** Sincroniza estado real via `AccessibilityManager`, `PackageManager` (usando `<queries>` em vez de `QUERY_ALL_PACKAGES`), estado do serviço conectado e preferências persistidas em DataStore.

---

## 4. Classificação das Limitações

1. **Limitações impostas pelo Android:**
   - Ativação manual obrigatória nas Configurações de Acessibilidade do sistema.
   - Consentimento explícito de `MediaProjection` a cada sessão e notificação persistente obrigatória para Foreground Service.
   - Encerramento possível do processo por gerenciamento de energia OEM.
2. **Limitações da interface do Uber Driver:**
   - Elementos visuais desenhados em mapas/Canvas ou protegidos por `FLAG_SECURE` podem limitar a árvore de acessibilidade ou bloquear a captura pontual para OCR.
   - Alterações de layout entre versões do Uber Driver podem exigir ajuste das regras configuráveis em `OfferExtractor` e `DetectionCriteriaConfig`.
3. **Limitações desta versão / ambiente:**
   - Não implementa cálculo de rentabilidade (R$/km, R$/h) nem ações automáticas (escopo estritamente de detecção).
   - Validação com eventos reais do `com.ubercab.driver` pendente de execução em aparelho físico.
