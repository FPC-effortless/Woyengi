# Woyengi Android ME111 runtime integration (review candidate)

This Android library compiles the Woyengi-owned facade against the **exact**
TAC-OSM Java runtime source revision
`eda076507f5762fa4413848cd3f0fd87a55c3681`. It does not copy the TAC model
engine, preprocessor, contract or state codec into Woyengi. Gradle includes
only the six reviewed source files from a separately checked-out TAC-OSM
repository at that immutable commit. The Gradle build independently verifies `git rev-parse` and rejects a different `HEAD` or any modified/untracked file under the six-source directory, so a developer cannot accidentally compile a similarly named, changed or unreviewed source tree.

## Build the library from a fresh checkout

Requirements: JDK 17, Android SDK platform 35/build-tools 35.0.0, Gradle 8.11.1,
and network access for build-time source/dependency retrieval. Customer
inference itself does not need network access.

From the Woyengi repository root:

```bash
git clone https://github.com/FPC-effortless/TAC-OSM.git tac-osm
git -C tac-osm checkout --detach eda076507f5762fa4413848cd3f0fd87a55c3681
gradle -p packages/predictive-sdk/android \
  -PtacOsmSourceDir="$PWD/tac-osm" \
  testDebugUnitTest compileDebugJavaWithJavac
```

The GitHub Actions workflow performs the same source-pinned checkout and
build. Gradle's `testDebugUnitTest` discovers the 18 JUnit asset-gate tests,
15 predictor tests and four source-projector tests; the asset test suite is
not a standalone `main` that can silently be skipped by Gradle. No TAC
credentials are persisted by the checkout step. The library
does not contain the ONNX model asset; a consuming app must package the
lawfully distributable exact model at
`app/src/main/assets/tac_me111.onnx`. Missing or changed bytes fail closed.
The model is not downloaded by this library. The Woyengi pre-session integrity check
uses a bounded 8 KiB streaming SHA-256 pass and does not allocate a second
model-sized byte array; the pinned engine then loads the model bytes once for
ONNX Runtime and independently verifies the same digest.

## Application integration

The app must include this Android library, package the approved frozen asset,
and call:

```java
try (Me111AndroidPredictor predictor = Me111AndroidPredictor.open(context)) {
    // Build an original-source Me111Contract.Event locally.
    // The first event for a new state must be archive hour 0.
    Me111AndroidPredictor.Prediction forecast = predictor.predict(event);
    float[] location = forecast.logLocation();
    float[] leftScale = forecast.leftScale();
    float[] rightScale = forecast.rightScale();
}
```

The facade:
- verifies the app-packaged ONNX bytes with the Woyengi SHA-256 gate before
  opening the TAC local ONNX Runtime session (the TAC engine checks the digest
  again);
- uses ONNX Runtime Android CPU 1.23.2, with one intra-op and one inter-op
  thread as set by the pinned upstream engine;
- calls the source-pinned TAC engine in-process;
- loads recurrent state from app-private atomic storage;
- requires strictly consecutive hourly events and refuses a fresh state
  unless the first event is archive hour 0;
- commits the next state before returning a typed forecast;
- fails closed on missing/corrupt/unreadable state, model errors, invalid
  chronology, state-owner changes and failed state writes;
- disables inference as soon as native shutdown is attempted; if shutdown throws,
  preserves and rethrows the original close failure on later close calls rather
  than silently reporting successful cleanup (it does not retry a potentially
  partial native shutdown);
- returns defensive copies of the six location and six positive left/right
  scale values; and
- exposes no action authority, remote fallback, HTTP client or hosted
  inference integration.

The library manifest adds no Internet permission. A consuming application's
merged manifest and all other app components must still be inspected; this
library alone cannot prove that the whole application has no network path.

## Local preprocessing and state reconstruction

The Gradle source set includes the pinned upstream
`Me111FrozenFitStats` and `Me111SourceFeatures` classes. Use
`Me111FrozenFitStats.newEncoder()` and
`Me111SourceFeatures.beginningAtOriginalArchiveStart(owner)` on-device to
convert authorized original PRSA rows into the exact 13-value/mask/age and
six-clock event. FIT moments are frozen source constants; do not refit them
on customer, validation or test data.

The preprocessor requires complete, contiguous hourly source history beginning
at 2013-03-01 00:00 for each station. Its age-tracking History is in memory and
is not serialized by the upstream state store. After an app-process restart,
the app must rebuild that History by replaying the same authorized local source
archive from hour 0 through the persisted model state's last hour before
submitting the next event. The recurrent model state is stored separately in
one app-private file for one station/owner. This candidate is not a multi-site
state manager; changing owner against an existing state fails closed.

The caller must ensure the source archive is lawfully obtained, complete,
chronological, correctly mapped to one original site and available locally.
The frozen FIT statistics and preprocessing implementation establish
transformation identity, not publisher-rights approval or authenticity of
arbitrary caller-provided rows.

## Model and qualification ledger

| Property | Current evidence |
|---|---|
| Model | Original TAC-OSM ME111, seed 111001 |
| Learned parameters | 104,663 (within the 95k–105k research rule) |
| Original checkpoint SHA-256 | `337b882e9a10631dc85700846ef2b15ca8908699499668186ad3a248dc108449` |
| ONNX SHA-256 | `dd65519a9e4f3388966538af53119b56e9292b46a9209d63ad4927b87f0a176b` |
| Export | ONNX opset 18 |
| Runtime dependency | ONNX Runtime Android CPU 1.23.2 |
| Target device | Samsung Galaxy A07 SM-A075F, Android 16 |
| Input | 13 standardized values, 13 masks, 13 ages, six clocks, one owner and hour |
| State | Local 13-channel source sums/mass, 62-D evidence, 8×8 associative memory, count and last hour |
| Output | Six log-location values and six left/right positive scales |
| Units | Standardized log1p pollutant units, not raw pollutant concentrations |
| Authority | Advisory only; no action/effect authority |
| Historical science | FAILED/MIXED; do not promote |

### Consuming-app offline permission audit

The library manifest intentionally declares no `android.permission.INTERNET`, but
Android merges permissions from every app dependency. Therefore this library
manifest alone is not an offline-app guarantee. Before accepting a consuming
APK, inspect the **final packaged APK**, not just this library:

```bash
python3 packages/predictive-sdk/android/tools/audit_apk_permissions.py \
  --apk app/build/outputs/apk/debug/app-debug.apk \
  --aapt "${ANDROID_HOME}/build-tools/35.0.0/aapt"
```

The auditor emits a JSON receipt containing the exact APK SHA-256, captured
permission inventory and an explicit `PARTIAL_PERMISSION_CHECK_ONLY` scope.
It exits nonzero if the APK or executable `aapt` is missing, inspection fails,
or the final APK declares `android.permission.INTERNET`. Run its regression
tests with:

```bash
python3 -m unittest discover \
  -s packages/predictive-sdk/android/tools/tests -v
```

The tests use constructed APK bytes and a fake `aapt`; they verify the audit
logic, not a real Android package or physical device.

Run this against the exact APK whose SHA-256 is recorded in the qualification
receipt. If the build uses a different output path, set `APK` accordingly.
A PASS establishes only that the inspected APK does not request Android's
general Internet permission; it does **not** prove absence of all local
network interfaces, exported components, IPC bridges, VPN/privileged paths,
or runtime network attempts. The physical airplane-mode/socket trace and
independent application review below remain mandatory. Never infer this result
from the Android library manifest or a JVM test.

### Device evidence — not inferred from CI

| Qualification | Status |
|---|---|
| Android library source compilation against pinned TAC source | CI check in this PR |
| Constructed adapter/state tests | CI check in this PR |
| Actual app APK packaging with lawfully supplied ONNX asset | NOT RUN |
| Galaxy A07 ABI and operator support | NOT RUN |
| Physical A07 numerical parity | NOT RUN |
| Physical p50/p95 latency | NOT RUN |
| Peak process RAM/PSS | NOT RUN |
| Energy measurement | NOT RUN |
| Airplane-mode plus socket/network trace | NOT RUN |
| Physical process death/restart and state replay | NOT RUN |
| iPhone 13 / iOS | NOT RUN |
| Raspberry Pi 5 / embedded | NOT RUN |

Historical host ONNX/PyTorch and Android emulator evidence in TAC-OSM PR #544
is not physical Galaxy A07 evidence. ME111's original real-world scientific
gate remains FAILED/MIXED, including undercoverage on PM2.5 and NO2. A
successful runtime integration cannot justify a safety-critical or customer
forecast claim.

## Commercial boundary

This is an open local-model + offline SDK integration candidate. Sustainable
paid work may later include device integration, optimization, deployment and
independent evidence support. No per-inference hosted service, hidden remote
embedding, remote state, speech service or fallback is permitted. No customer
pilot, certification, source-rights approval or commercial release is claimed.


## Woyengi-owned source projection entry point

The library exposes `Me111OriginalSourceProjector` so the consuming Android
app can perform the original row transformation locally without implementing
the 13-channel preprocessing itself:

```java
Me111OriginalSourceProjector projector =
    Me111OriginalSourceProjector.forStation("Aotizhongxin");

// Feed authorized original rows in order, starting at 2013-03-01 00:00.
Me111Contract.Event event = projector.encode(
    timestamp,
    originalElevenNumericColumns,
    originalWindDirection
);
Me111AndroidPredictor.Prediction prediction = predictor.predict(event);
```

The projector uses the pinned original FIT-only moments and source encoder.
It rejects unknown sites, malformed rows, non-hourly timestamps and gaps;
invalid rows do not advance its age-history cursor. Its constructed tests
verify the first 13/6 event shape and chronology behavior, not authentic
publisher acquisition, rights, source completeness or model accuracy.

On process restart, rebuild a new projector by replaying the same complete
authorized local source archive from the origin through the last committed
hour. The app must not resume with an empty projector History against a
non-empty persisted recurrent state.


### Process-restart cursor

Before rebuilding source-feature History, inspect the committed local model
cursor:

```java
Me111AndroidPredictor.SourceCursor cursor = predictor.persistedCursor();
if (cursor.initialized()) {
    // Require the same station/owner and replay original local rows from hour
    // zero through cursor.lastHour() into a new Me111OriginalSourceProjector.
} else {
    // No recurrent state exists: begin the full model replay at hour zero.
}
```

The cursor reports owner, last committed source hour and observed-event count.
An unreadable/corrupt state throws; it is not represented as an uninitialized
cursor and cannot trigger automatic reset.
