# ME111 physical qualification record

This document is an acceptance protocol and blank evidence ledger. It is not a qualification result. A software build, JVM test, constructed APK, permission inventory, or CI receipt must never be promoted into physical-device evidence.

## Candidate identity

| Field | Required value |
|---|---|
| Model | Original TAC-OSM ME111 |
| Learned parameters | 104,663 (95,000–105,000 research budget) |
| Scientific status | FAILED/MIXED; unchanged by SDK integration |
| Export | ONNX opset 18 |
| Android runtime | ONNX Runtime CPU 1.23.2 |
| First target | Samsung Galaxy A07 SM-A075F |
| Target OS | Android 16 |
| Source implementation | TAC-OSM commit `eda076507f5762fa4413848cd3f0fd87a55c3681` |
| Model artifact | Must be supplied by the consuming app from an authorized, locally packaged asset; no runtime download |

## Local execution boundary

The consuming application must perform all of the following on the user-controlled device:

1. Validate and preprocess authorized original observations using the pinned PRSA projector and frozen FIT statistics.
2. Execute the complete ONNX graph and all embeddings locally.
3. Read, update, and persist recurrent state in app-private storage.
4. Produce the six location forecasts and six positive left/right scales locally.
5. Perform any optional speech locally, if speech is ever added.

There is no hosted inference, hosted embedding, remote state service, inference-time download, network fallback, or cloud speech fallback. Missing assets, unsupported operators, corrupt state, invalid chronology, numerical errors, or unavailable local execution must fail closed.

The Android library's lack of an Internet permission is not proof that the consuming application is offline. Inspect the final merged manifest and measure installed-app network behavior separately.

## Evidence capture protocol

Every physical run must preserve the exact APK, model asset identity, source revision, device build fingerprint, test inputs, expected reference outputs, raw measurements, and SHA-256 digests. Record the operator and run date. Do not overwrite failed runs.

| Gate | Required evidence | Status |
|---|---|---|
| Consuming APK | Freshly built APK SHA-256, package ID, version, merged manifest | NOT RUN |
| Model asset | Packaged ONNX SHA-256 and provenance/redistribution authorization | NOT RUN |
| Operator support | Actual session creation and full inference on named device; unsupported-op report | NOT RUN |
| Numerical parity | Paired original-source vs device outputs on identical inputs; max absolute/relative error and tolerances declared before run | NOT RUN |
| p50/p95 latency | Warm-up policy, sample count, end-to-end preprocessing + inference + state update timing; raw samples retained | NOT RUN |
| Peak RAM | Process-level peak and measurement method, including model/session allocation | NOT RUN |
| Energy | Device-side measurement method, baseline subtraction, duration and raw trace | NOT RUN |
| Airplane mode | Enable airplane mode before launch; demonstrate preprocessing, inference, state update and output without connectivity | NOT RUN |
| Network trace | Capture DNS/socket/traffic evidence during install, launch, repeated inference and restart; investigate any attempted connection | NOT RUN |
| State replay | Persist state, terminate process, relaunch offline, verify deterministic reconstruction and next-step parity | NOT RUN |
| Failure behavior | Missing/corrupt model, corrupt state, invalid timestamps, unsupported operator and write failure all reject without remote fallback | NOT RUN |

A physical result is valid only for the exact APK, model, device and OS identified in that record. Do not extrapolate Galaxy A07 measurements to iOS or embedded targets.

## Raw run record template

Copy this section for each run. Keep failed and inconclusive runs.

- Run ID:
- Date/time and timezone:
- Operator:
- Device model / SKU:
- Android build fingerprint:
- APK SHA-256:
- Model SHA-256:
- Woyengi commit:
- TAC-OSM source commit:
- ONNX Runtime version / ABI:
- Test corpus identity and SHA-256:
- Reference implementation and output identity:
- Numerical parity method / declared tolerances:
- p50 latency (ms):
- p95 latency (ms):
- Peak RAM (MiB):
- Energy (method, units, value):
- Airplane-mode procedure and result:
- Network trace artifact and SHA-256:
- Restart/state replay artifact and SHA-256:
- Failures / unsupported operators:
- Overall result: NOT RUN / BLOCKED / PASS / FAIL
- Independent reviewer and review evidence:

## Interpretation rules

- **PASS** applies only to the named gate and exact recorded artifacts.
- **NOT RUN** means no execution evidence exists.
- **BLOCKED** means a named prerequisite prevented execution; record the missing prerequisite.
- **FAIL** must be retained and investigated; do not relabel it as a skipped test.
- CI and JVM tests establish software-contract behavior, not ONNX execution on a phone.
- A permission audit is a partial static inspection, not a network-isolation proof.
- A successful airplane-mode test is not sufficient without a retained network trace and confirmation that no hidden fallback exists.
- Hardware qualification does not change ME111's scientific FAILED/MIXED status or authorize consequential actions.

## Release boundary

No pilot or device-ready claim is permitted until all required physical gates have exact-artifact evidence and independent review. iOS and embedded targets require separate device-specific records. No model is to be merged, deployed, or represented as certified by this document.


## Measurement procedure (required for comparable device runs)

The following procedure makes the raw measurements interpretable. It does not set a performance pass threshold; product owners must approve numerical acceptance limits before a confirmatory run, not after seeing results.

### Run controls

Record Android build fingerprint, ABI, battery state, charging status, battery temperature, thermal status, ambient conditions if available, screen state/brightness, power profile, and whether other applications were active. Reboot or document why not. Record whether the run is cold-start or warm-start; never combine the two populations.

Use the same hashed input sequence and identical state-reset policy for reference and device runs. Separate session construction, first inference, warm-up, and steady-state measurements. Retain every raw sample and any failed invocation. Do not remove outliers unless a predeclared exclusion rule identifies a measurement fault; report excluded samples and reasons.

### Latency

Measure end-to-end time for the product boundary: input validation and preprocessing, local inference, state update/persistence, and output materialization. Also record inference-only timing as a diagnostic, never as a substitute for end-to-end latency. Use a monotonic clock. Record warm-up count and at least 100 steady-state samples per condition; publish the raw ordered samples and calculate p50/p95 using the nearest-rank method. Report cold-start/session-construction latency separately. Run at least three independent repetitions and retain each repetition rather than pooling away run-to-run variation.

### Memory

Measure the consuming process, not just the ONNX tensor buffers. Record baseline before model/session creation, peak during session creation and inference, and post-run resident memory. State the Android measurement source/tool, sampling interval and units. Include model asset loading and recurrent-state allocations in the observation window.

### Energy and thermal effects

Do not infer energy from battery percentage alone. Prefer a calibrated external power measurement; otherwise identify the exact device telemetry source and label the result as an estimate with its limitations. Record idle baseline and workload duration under the same screen, radio and thermal conditions. Report raw readings, integration method, units and uncertainty. Stop and repeat a run if Android thermal throttling or a material thermal-state transition occurs; preserve the original run and its status.

### Airplane mode and network observation

Enable airplane mode before force-stopping and launching the app. Record the state of Wi-Fi and Bluetooth separately because airplane mode behavior can vary by device and user settings. Capture network observations from before launch through repeated inference, process termination and offline restart. Record attempted connections as well as successful traffic; any unexplained attempt is a failure requiring investigation, not something to hide by disabling connectivity after launch.

### Numerical parity

Freeze the reference outputs, test input order, preprocessing version, model digest, runtime version and tolerances before the device run. Compare all six location and twelve scale outputs at every tested step, plus recurrent state where the interface exposes it. Report max absolute error, max relative error, per-output error distribution and the first divergent step. NaN, infinity, missing output, or state divergence is a failure. Do not choose tolerances after inspecting device results.


## Reproducible latency summary helper

After collecting the ordered end-to-end samples described above, retain the original CSV unchanged with a single `sample_ms` column. Run the standard-library helper:

```bash
python packages/predictive-sdk/android/tools/latency_summary.py /path/to/retained-samples.csv
python -m unittest discover -s packages/predictive-sdk/android/tools/tests -p 'test_latency_summary.py' -v
```

The helper requires at least 100 finite, positive samples and reports min/max plus nearest-rank p50/p95. It never trims outliers or changes the input file. It is a calculation utility only: it does not collect device timings, define pass thresholds, verify device identity, or qualify the APK. Keep cold-start, warm-up, and each independent repetition in separate CSV files; do not combine populations.
