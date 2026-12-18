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
