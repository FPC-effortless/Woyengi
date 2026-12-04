package org.woyengi.predictive.me111;

import android.content.Context;

import org.tacosm.mobile.me111.Me111Contract;
import org.tacosm.mobile.me111.Me111LocalEngine;
import org.tacosm.mobile.me111.Me111StateStore;

import java.io.IOException;
import java.io.InputStream;

/**
 * Woyengi-owned Android facade over the source-pinned TAC-OSM ME111 runtime.
 *
 * All model work is in-process and uses ONNX Runtime's Android CPU provider.
 * This class has no HTTP client, remote inference path, or fallback.
 *
 * The caller must supply source-faithful, locally preprocessed ME111 events.
 * Limitations: one station per installation with full source-history replay;
 * upgrade trigger: reviewed per-owner atomic state storage and a versioned,
 * provenance-bound preprocessor checkpoint with restart/parity tests.
 * Use the pinned Me111FrozenFitStats/Me111SourceFeatures source classes for
 * original PRSA rows; they are compiled from the exact TAC source revision.
 */
public final class Me111AndroidPredictor implements AutoCloseable {
    public static final int LEARNED_PARAMETERS = 104663;
    public static final String MODEL_SHA256 =
        "dd65519a9e4f3388966538af53119b56e9292b46a9209d63ad4927b87f0a176b";
    public static final String CHECKPOINT_SHA256 =
        "337b882e9a10631dc85700846ef2b15ca8908699499668186ad3a248dc108449";
    public static final String UNITS = "STANDARDIZED_LOG1P_POLLUTANT";
    private static final Object PROCESS_STATE_LOCK = new Object();

    private final EnginePort engine;
    private final StateStorePort stateStore;
    private boolean closeAttempted;
    private boolean closed;
    private Exception closeFailure;

    Me111AndroidPredictor(EnginePort engine, StateStorePort stateStore) {
        if (engine == null || stateStore == null) {
            throw new IllegalArgumentException("local engine and state store are required");
        }
        this.engine = engine;
        this.stateStore = stateStore;
    }

    /**
     * Open the exact frozen model from the application's packaged assets.
     * Missing, changed, or oversized assets fail closed; there is no download.
     */
    public static Me111AndroidPredictor open(Context context) throws Exception {
        if (context == null) {
            throw new IllegalArgumentException("Android application context is required");
        }
        Context appContext = context.getApplicationContext();
        if (appContext == null) {
            appContext = context;
        }

        // Woyengi's asset gate runs before the TAC engine creates its ONNX session.
        // The upstream engine independently verifies the same digest on load.
        try (InputStream asset = appContext.getAssets().open(Me111LocalEngine.ASSET_NAME)) {
            // Stream the Woyengi preflight digest; the pinned engine loads the
            // bytes once for ONNX Runtime and independently checks the digest.
            Me111FrozenModelAsset.verifyFrozen(asset);
        }

        Me111LocalEngine localEngine = new Me111LocalEngine(appContext);
        Me111StateStore localState = new Me111StateStore(appContext);
        return new Me111AndroidPredictor(
            new TacEnginePort(localEngine),
            new TacStateStorePort(localState)
        );
    }

    /**
     * Read the committed local replay cursor so the app can rebuild the
     * source-feature History after process restart without guessing.
     * A cursor with owner -1 and lastHour -1 means no recurrent state exists.
     * Corrupt or unreadable state propagates as IOException; it is never reset.
     */
    public SourceCursor persistedCursor() throws IOException {
        synchronized (PROCESS_STATE_LOCK) {
            ensureOpen();
            Me111Contract.State state = stateStore.load();
            if (state == null) {
                return new SourceCursor(-1, -1L, 0L);
            }
            return new SourceCursor(state.owner, state.lastHour, state.count);
        }
    }

    /**
     * Execute one strictly consecutive source hour and atomically persist the
     * returned recurrent state before exposing the forecast to the caller.
     *
     * A new installation must replay from original archive hour 0. A missing,
     * corrupt, stale, foreign-owner, or unreadable persisted state never resets
     * automatically. After process restart, rebuild the source-feature History
     * from the same authorized local archive through the persisted last hour
     * before supplying the next event.
     */
    public Prediction predict(Me111Contract.Event event) throws Exception {
        if (event == null) {
            throw new IllegalArgumentException("preprocessed local ME111 event is required");
        }
        synchronized (PROCESS_STATE_LOCK) {
            ensureOpen();

            Me111Contract.State previous = stateStore.load();
            if (previous == null) {
                if (event.hour != 0L) {
                    throw new IllegalStateException(
                        "fresh ME111 state requires complete source replay beginning at hour 0"
                    );
                }
                previous = Me111Contract.initial(event.owner, event.hour);
            }

            Me111Contract.validateStep(event, previous);
            if (event.hour != previous.lastHour + 1L) {
                throw new IllegalArgumentException(
                    "ME111 source history must be complete and strictly hourly"
                );
            }

            EngineOutput output = engine.predict(event, previous);
            validateNextState(event, previous, output);

            // Do not return a forecast if durable local state could not be committed.
            stateStore.save(output.nextState);
            return new Prediction(output);
        }
    }

    private static void validateNextState(
        Me111Contract.Event event,
        Me111Contract.State previous,
        EngineOutput output
    ) {
        if (output == null) {
            throw new IllegalStateException("local ME111 engine returned no result");
        }
        Me111Contract.validatePrediction(
            output.logLocation, output.leftScale, output.rightScale
        );
        Me111Contract.State next = output.nextState;
        if (next == null || next.owner != event.owner || next.lastHour != event.hour) {
            throw new IllegalStateException("local ME111 engine returned foreign or stale state");
        }
        long expectedCount = previous.count + (hasObservation(event.observed) ? 1L : 0L);
        if (next.count != expectedCount) {
            throw new IllegalStateException("local ME111 engine returned an unexpected event count");
        }
        // Reconstructing the state revalidates every numeric field and detaches
        // the arrays from any engine-owned mutable buffers.
        output.nextState = copyState(next);
    }

    private static boolean hasObservation(boolean[] observed) {
        for (boolean value : observed) {
            if (value) return true;
        }
        return false;
    }

    private static Me111Contract.State copyState(Me111Contract.State state) {
        return new Me111Contract.State(
            state.owner,
            state.lastHour,
            state.count,
            state.sourceSum,
            state.sourceMass,
            state.evidenceSum,
            state.memory
        );
    }

    private void ensureOpen() {
        if (closeAttempted) {
            throw new IllegalStateException("ME111 local predictor is closed or close failed");
        }
    }

    @Override
    public void close() throws Exception {
        synchronized (PROCESS_STATE_LOCK) {
            if (closed) return;
            if (closeFailure != null) throw closeFailure;

            // Once native shutdown starts, inference is permanently disabled.
            // Do not retry a possibly partial native close; preserve its failure
            // so a repeated close cannot falsely report successful cleanup.
            closeAttempted = true;
            try {
                engine.close();
                closed = true;
            } catch (Exception failure) {
                closeFailure = failure;
                throw failure;
            }
        }
    }

    /** Immutable app-private recurrent-state cursor for source-history replay. */
    public static final class SourceCursor {
        private final int owner;
        private final long lastHour;
        private final long eventCount;

        private SourceCursor(int owner, long lastHour, long eventCount) {
            this.owner = owner;
            this.lastHour = lastHour;
            this.eventCount = eventCount;
        }

        public int owner() { return owner; }
        public long lastHour() { return lastHour; }
        public long eventCount() { return eventCount; }
        public boolean initialized() { return owner >= 0 && lastHour >= 0; }
    }

    /** Immutable typed advisory snapshot; array accessors always return copies. */
    public static final class Prediction {
        private final float[] logLocation;
        private final float[] leftScale;
        private final float[] rightScale;
        private final long lastHour;
        private final long eventCount;

        private Prediction(EngineOutput output) {
            this.logLocation = output.logLocation.clone();
            this.leftScale = output.leftScale.clone();
            this.rightScale = output.rightScale.clone();
            this.lastHour = output.nextState.lastHour;
            this.eventCount = output.nextState.count;
        }

        public float[] logLocation() { return logLocation.clone(); }
        public float[] leftScale() { return leftScale.clone(); }
        public float[] rightScale() { return rightScale.clone(); }
        public long lastHour() { return lastHour; }
        public long eventCount() { return eventCount; }
        public String modelSha256() { return MODEL_SHA256; }
        public String checkpointSha256() { return CHECKPOINT_SHA256; }
        public String units() { return UNITS; }
        public String scientificQualification() { return "FAILED_MIXED_ME111"; }
        public String sourceQualification() { return "CALLER_SUPPLIED_LOCAL_EVENT_NOT_INDEPENDENTLY_VERIFIED"; }
        public String deviceQualification() { return "NOT_RUN"; }
        public String actionAuthority() { return "NOT_GRANTED"; }
    }

    interface EnginePort {
        EngineOutput predict(Me111Contract.Event event, Me111Contract.State state)
            throws Exception;
        void close() throws Exception;
    }

    interface StateStorePort {
        Me111Contract.State load() throws IOException;
        void save(Me111Contract.State state) throws IOException;
    }

    static final class EngineOutput {
        final float[] logLocation;
        final float[] leftScale;
        final float[] rightScale;
        Me111Contract.State nextState;

        EngineOutput(
            float[] logLocation,
            float[] leftScale,
            float[] rightScale,
            Me111Contract.State nextState
        ) {
            Me111Contract.validatePrediction(logLocation, leftScale, rightScale);
            if (nextState == null) {
                throw new IllegalArgumentException("next recurrent state is required");
            }
            this.logLocation = logLocation.clone();
            this.leftScale = leftScale.clone();
            this.rightScale = rightScale.clone();
            this.nextState = copyState(nextState);
        }
    }

    private static final class TacEnginePort implements EnginePort {
        private final Me111LocalEngine engine;

        TacEnginePort(Me111LocalEngine engine) {
            this.engine = engine;
        }

        @Override
        public EngineOutput predict(Me111Contract.Event event, Me111Contract.State state)
            throws Exception {
            Me111LocalEngine.Result result = engine.predict(event, state);
            return new EngineOutput(
                result.logLocation, result.leftScale, result.rightScale, result.nextState
            );
        }

        @Override
        public void close() throws Exception {
            engine.close();
        }
    }

    private static final class TacStateStorePort implements StateStorePort {
        private final Me111StateStore store;

        TacStateStorePort(Me111StateStore store) {
            this.store = store;
        }

        @Override
        public Me111Contract.State load() throws IOException {
            return store.load();
        }

        @Override
        public void save(Me111Contract.State state) throws IOException {
            store.save(state);
        }
    }
}
