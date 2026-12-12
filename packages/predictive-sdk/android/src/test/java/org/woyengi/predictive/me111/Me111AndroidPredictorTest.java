package org.woyengi.predictive.me111;

import org.junit.Test;
import org.tacosm.mobile.me111.Me111Contract;

import java.io.IOException;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

public final class Me111AndroidPredictorTest {
    @Test
    public void firstOriginalHourRunsAndPersistsBeforeReturningForecast() throws Exception {
        FakeEngine engine = new FakeEngine();
        FakeStore store = new FakeStore();
        Me111AndroidPredictor predictor = predictor(engine, store);

        Me111AndroidPredictor.Prediction prediction = predictor.predict(event(0, 0, true));

        assertEquals(1, engine.calls);
        assertEquals(1, store.saves);
        assertEquals(0L, store.state.lastHour);
        assertEquals(1L, store.state.count);
        assertEquals(0L, prediction.lastHour());
        assertEquals(1L, prediction.eventCount());
        assertEquals("FAILED_MIXED_ME111", prediction.scientificQualification());
        assertEquals("NOT_RUN", prediction.deviceQualification());
        assertEquals("NOT_GRANTED", prediction.actionAuthority());
        assertEquals("STANDARDIZED_LOG1P_POLLUTANT", prediction.units());

        float[] changed = prediction.logLocation();
        changed[0] = 999f;
        assertEquals(1f, prediction.logLocation()[0], 0f);
    }

    @Test
    public void freshStateRejectsPartialHistoryBeforeInference() throws Exception {
        FakeEngine engine = new FakeEngine();
        FakeStore store = new FakeStore();
        Me111AndroidPredictor predictor = predictor(engine, store);

        expect(IllegalStateException.class, () -> predictor.predict(event(1, 0, true)));

        assertEquals(0, engine.calls);
        assertEquals(0, store.saves);
    }

    @Test
    public void persistedStateRequiresTheNextConsecutiveHour() throws Exception {
        FakeEngine engine = new FakeEngine();
        FakeStore store = new FakeStore();
        store.state = state(0, 4, 3);
        Me111AndroidPredictor predictor = predictor(engine, store);

        expect(IllegalArgumentException.class, () -> predictor.predict(event(4, 0, true)));

        assertEquals(0, engine.calls);
        assertEquals(0, store.saves);
    }

    @Test
    public void unreadableStateNeverFallsBackToFreshState() throws Exception {
        FakeEngine engine = new FakeEngine();
        FakeStore store = new FakeStore();
        store.failLoad = true;
        Me111AndroidPredictor predictor = predictor(engine, store);

        expect(IOException.class, () -> predictor.predict(event(0, 0, true)));

        assertEquals(0, engine.calls);
        assertEquals(0, store.saves);
    }

    @Test
    public void engineFailureDoesNotCommitOrReturnState() throws Exception {
        FakeEngine engine = new FakeEngine();
        engine.fail = true;
        FakeStore store = new FakeStore();
        Me111AndroidPredictor predictor = predictor(engine, store);

        expect(IOException.class, () -> predictor.predict(event(0, 0, true)));

        assertEquals(1, engine.calls);
        assertEquals(0, store.saves);
        assertNull(store.state);
    }

    @Test
    public void failedStateCommitDoesNotReturnForecast() throws Exception {
        FakeEngine engine = new FakeEngine();
        FakeStore store = new FakeStore();
        store.failSave = true;
        Me111AndroidPredictor predictor = predictor(engine, store);

        expect(IOException.class, () -> predictor.predict(event(0, 0, true)));

        assertEquals(1, engine.calls);
        assertEquals(1, store.saves);
        assertEquals(null, store.state);
    }

    @Test
    public void malformedNextStateIsRejectedBeforePersistence() throws Exception {
        FakeEngine engine = new FakeEngine();
        engine.wrongNextHour = true;
        FakeStore store = new FakeStore();
        Me111AndroidPredictor predictor = predictor(engine, store);

        expect(IllegalStateException.class, () -> predictor.predict(event(0, 0, true)));

        assertEquals(1, engine.calls);
        assertEquals(0, store.saves);
    }

    @Test
    public void persistedOwnerCannotBeSilentlyChanged() throws Exception {
        FakeEngine engine = new FakeEngine();
        FakeStore store = new FakeStore();
        store.state = state(0, 0, 1);
        Me111AndroidPredictor predictor = predictor(engine, store);

        expect(IllegalArgumentException.class, () -> predictor.predict(event(1, 1, true)));

        assertEquals(0, engine.calls);
        assertEquals(0, store.saves);
    }

    @Test
    public void consecutiveRowsAdvanceStateAndUnobservedRowsDoNotIncrementCount()
        throws Exception {
        FakeEngine engine = new FakeEngine();
        FakeStore store = new FakeStore();
        Me111AndroidPredictor predictor = predictor(engine, store);

        Me111AndroidPredictor.Prediction first = predictor.predict(event(0, 0, true));
        Me111AndroidPredictor.Prediction second = predictor.predict(event(1, 0, false));

        assertEquals(2, engine.calls);
        assertEquals(2, store.saves);
        assertEquals(0L, first.lastHour());
        assertEquals(1L, second.lastHour());
        assertEquals(1L, second.eventCount());
    }

    @Test
    public void persistedCursorReportsAnUninitializedStoreWithoutInventingHistory()
        throws Exception {
        Me111AndroidPredictor predictor = predictor(new FakeEngine(), new FakeStore());

        Me111AndroidPredictor.SourceCursor cursor = predictor.persistedCursor();

        assertEquals(-1, cursor.owner());
        assertEquals(-1L, cursor.lastHour());
        assertEquals(0L, cursor.eventCount());
        assertTrue(!cursor.initialized());
    }

    @Test
    public void persistedCursorReturnsTheExactOwnerAndReplayPosition() throws Exception {
        FakeStore store = new FakeStore();
        store.state = state(2, 10, 9);
        Me111AndroidPredictor predictor = predictor(new FakeEngine(), store);

        Me111AndroidPredictor.SourceCursor cursor = predictor.persistedCursor();

        assertEquals(2, cursor.owner());
        assertEquals(10L, cursor.lastHour());
        assertEquals(9L, cursor.eventCount());
        assertTrue(cursor.initialized());
    }

    @Test
    public void persistedCursorPropagatesCorruptOrUnreadableState() throws Exception {
        FakeStore store = new FakeStore();
        store.failLoad = true;
        Me111AndroidPredictor predictor = predictor(new FakeEngine(), store);

        expect(IOException.class, () -> predictor.persistedCursor());
    }

    @Test
    public void closePreventsFurtherInferenceAndClosesEngine() throws Exception {
        FakeEngine engine = new FakeEngine();
        Me111AndroidPredictor predictor = predictor(engine, new FakeStore());

        predictor.close();

        assertTrue(engine.closed);
        expect(IllegalStateException.class, () -> predictor.predict(event(0, 0, true)));
    }

    @Test
    public void closeFailureRemainsObservableAndPreventsFurtherInference() throws Exception {
        FakeEngine engine = new FakeEngine();
        engine.failClose = true;
        Me111AndroidPredictor predictor = predictor(engine, new FakeStore());

        IOException firstFailure = null;
        try {
            predictor.close();
            fail("close failure must be propagated");
        } catch (IOException actual) {
            firstFailure = actual;
        }

        assertTrue(firstFailure == engine.closeFailure);
        expect(IllegalStateException.class, () -> predictor.predict(event(0, 0, true)));

        IOException repeatedFailure = null;
        try {
            predictor.close();
            fail("a repeated close must not silently report success after failed cleanup");
        } catch (IOException actual) {
            repeatedFailure = actual;
        }

        assertTrue(repeatedFailure == firstFailure);
        assertEquals(1, engine.closeCalls);
        assertTrue(!engine.closed);
    }

    @Test
    public void engineOutputsAreDetachedFromItsMutableBuffers() throws Exception {
        FakeEngine engine = new FakeEngine();
        FakeStore store = new FakeStore();
        Me111AndroidPredictor predictor = predictor(engine, store);

        Me111AndroidPredictor.Prediction prediction = predictor.predict(event(0, 0, true));
        engine.lastLocation[0] = -500f;

        assertArrayEquals(new float[] {1, 2, 3, 4, 5, 6}, prediction.logLocation(), 0f);
        assertEquals("NOT_GRANTED", prediction.actionAuthority());
    }

    private static Me111AndroidPredictor predictor(FakeEngine engine, FakeStore store) {
        return new Me111AndroidPredictor(engine, store);
    }

    private static Me111Contract.Event event(long hour, int owner, boolean anyObserved) {
        float[] values = new float[13];
        boolean[] observed = new boolean[13];
        float[] ages = new float[13];
        float[] clock = new float[6];
        if (anyObserved) {
            values[0] = 0.25f;
            observed[0] = true;
        }
        return new Me111Contract.Event(owner, hour, values, observed, ages, clock);
    }

    private static Me111Contract.State state(int owner, long lastHour, long count) {
        return new Me111Contract.State(
            owner, lastHour, count,
            new float[13], new float[13], new float[62], new float[8][8]
        );
    }

    private static void expect(Class<? extends Throwable> type, ThrowingRunnable action)
        throws Exception {
        try {
            action.run();
        } catch (Throwable actual) {
            if (type.isInstance(actual)) return;
            throw new AssertionError("expected " + type.getSimpleName() + " but got " + actual, actual);
        }
        fail("expected " + type.getSimpleName());
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static final class FakeEngine implements Me111AndroidPredictor.EnginePort {
        int calls;
        boolean fail;
        boolean wrongNextHour;
        boolean failClose;
        boolean closed;
        int closeCalls;
        final IOException closeFailure = new IOException("constructed engine close failure");
        float[] lastLocation = new float[] {1, 2, 3, 4, 5, 6};

        @Override
        public Me111AndroidPredictor.EngineOutput predict(
            Me111Contract.Event event, Me111Contract.State previous
        ) throws Exception {
            calls++;
            if (fail) throw new IOException("constructed engine failure");
            Me111Contract.validateStep(event, previous);
            long count = previous.count;
            for (boolean bit : event.observed) if (bit) { count++; break; }
            Me111Contract.State next = state(
                event.owner, wrongNextHour ? event.hour - 1 : event.hour, count
            );
            return new Me111AndroidPredictor.EngineOutput(
                lastLocation, new float[] {1, 1, 1, 1, 1, 1},
                new float[] {2, 2, 2, 2, 2, 2}, next
            );
        }

        @Override
        public void close() throws IOException {
            closeCalls++;
            if (failClose) throw closeFailure;
            closed = true;
        }
    }

    private static final class FakeStore implements Me111AndroidPredictor.StateStorePort {
        Me111Contract.State state;
        int saves;
        boolean failLoad;
        boolean failSave;

        @Override
        public Me111Contract.State load() throws IOException {
            if (failLoad) throw new IOException("constructed state read failure");
            return state == null ? null : new Me111Contract.State(
                state.owner, state.lastHour, state.count,
                state.sourceSum, state.sourceMass, state.evidenceSum, state.memory
            );
        }

        @Override
        public void save(Me111Contract.State next) throws IOException {
            saves++;
            if (failSave) throw new IOException("constructed atomic state write failure");
            state = new Me111Contract.State(
                next.owner, next.lastHour, next.count,
                next.sourceSum, next.sourceMass, next.evidenceSum, next.memory
            );
        }
    }
}
