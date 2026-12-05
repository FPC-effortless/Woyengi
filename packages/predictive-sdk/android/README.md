# Woyengi Android ME111 integration candidate

This module contains three Woyengi-owned Android SDK surfaces:

- `Me111FrozenModelAsset`: bounded SHA-256 verification of the app-packaged ONNX asset.
- `Me111OriginalSourceProjector`: local original-row preprocessing using the immutable TAC-OSM FIT-only statistics and source encoder.
- `Me111AndroidPredictor`: typed local ONNX Runtime Android CPU inference with app-private recurrent-state persistence.

## Minimal host flow

Package the lawfully distributable exact ONNX model at
`app/src/main/assets/tac_me111.onnx`. The library never downloads it.

```java
try (Me111AndroidPredictor predictor = Me111AndroidPredictor.open(context)) {
    Me111OriginalSourceProjector projector =
        Me111OriginalSourceProjector.forStation("Aotizhongxin");

    // On first install, begin at 2013-03-01 00:00.
    // After process restart, use predictor.persistedCursor() and replay the
    // same authorized local source rows through the projector up to lastHour.
    Me111Contract.Event event = projector.encode(timestamp, numericColumns, windTag);
    Me111AndroidPredictor.Prediction prediction = predictor.predict(event);

    float[] location = prediction.logLocation();
    float[] leftScale = prediction.leftScale();
    float[] rightScale = prediction.rightScale();
}
```

The source projector requires complete, contiguous hourly original rows from
the archive origin. Rebuild its in-memory age history after process restart by
replaying the same local archive through the committed cursor. The recurrent
model state is persisted separately. One app-private state file supports one
station/owner; changing owners fails closed.

## Frozen identity and runtime

- Model: original TAC-OSM ME111, 104,663 learned parameters (within 95k–105k).
- ONNX opset: 18.
- ONNX SHA-256: `dd65519a9e4f3388966538af53119b56e9292b46a9209d63ad4927b87f0a176b`.
- Original checkpoint SHA-256: `337b882e9a10631dc85700846ef2b15ca8908699499668186ad3a248dc108449`.
- Runtime: ONNX Runtime Android CPU 1.23.2, source-pinned TAC-OSM Java implementation at `eda076507f5762fa4413848cd3f0fd87a55c3681`.
- First target: Samsung Galaxy A07 SM-A075F / Android 16.
- Outputs: six standardized log1p location values and six left/right positive scales; not raw pollutant units.
- Authority: advisory only; no action authority.

The library manifest adds no Internet permission and the implementation has no
HTTP client, hosted inference, remote embeddings, remote state or fallback. The
pre-session Woyengi asset check streams SHA-256 through an 8 KiB buffer (4 MB
maximum) without retaining a second model-sized byte array; the pinned TAC
engine then loads the asset once for ONNX Runtime and independently verifies it.
The consuming application's merged manifest and airplane-mode/network trace
still require independent verification.

## Build and verification

See [RUNTIME_INTEGRATION.md](RUNTIME_INTEGRATION.md) for the source-pinned
Gradle build, CI command, state recovery and qualification contract.

Gradle's `testDebugUnitTest` discovers 18 JUnit asset-gate tests, 15
predictor tests and four source-projector tests. The asset tests cover both
buffered loading and the streaming preflight path. Predictor lifecycle tests also
verify that a native shutdown failure remains observable, prevents later inference,
and is not silently converted into successful cleanup. Constructed JVM tests do
not include the model asset or execute ONNX. Physical
A07 operator support, numerical parity, p50/p95 latency, peak RAM, energy,
airplane-mode/network trace and physical restart/replay are NOT RUN. iPhone 13
and Raspberry Pi 5 are NOT RUN. Original ME111 scientific status remains
FAILED/MIXED; no customer capability or product-readiness claim is made.

Upstream reference: [TAC-OSM draft PR #544](https://github.com/FPC-effortless/TAC-OSM/pull/544).
