package org.woyengi.predictive.me111;

import org.junit.Test;
import org.tacosm.mobile.me111.Me111Contract;

import java.time.LocalDateTime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public final class Me111OriginalSourceProjectorTest {
    private static final LocalDateTime ORIGIN = LocalDateTime.of(2013, 3, 1, 0, 0);

    @Test
    public void frozenFitEncoderProducesOriginalThirteenChannelEventLocally() {
        Me111OriginalSourceProjector projector =
            Me111OriginalSourceProjector.forStation("Aotizhongxin");

        Me111Contract.Event event = projector.encode(ORIGIN, row(), "N");

        assertEquals(0, projector.owner());
        assertEquals("Aotizhongxin", projector.station());
        assertEquals(0L, event.hour);
        assertEquals(13, event.values.length);
        assertEquals(13, event.observed.length);
        assertEquals(13, event.ages.length);
        assertEquals(6, event.clock.length);
        assertTrue(event.observed[0]);
        assertTrue(Float.isFinite(event.values[0]));
        assertEquals(0L, projector.lastHour());
    }

    @Test
    public void projectorRejectsGapsWithoutAdvancingItsHistory() {
        Me111OriginalSourceProjector projector =
            Me111OriginalSourceProjector.forStation("Aotizhongxin");
        projector.encode(ORIGIN, row(), "N");

        expect(IllegalArgumentException.class, () -> projector.encode(
            ORIGIN.plusHours(2), row(), "N"
        ));
        assertEquals(0L, projector.lastHour());

        Me111Contract.Event next = projector.encode(ORIGIN.plusHours(1), row(), "N");
        assertEquals(1L, next.hour);
        assertEquals(1L, projector.lastHour());
    }

    @Test
    public void malformedOriginalRowDoesNotConsumeTheSourceHour() {
        Me111OriginalSourceProjector projector =
            Me111OriginalSourceProjector.forStation("Aotizhongxin");
        String[] invalid = row();
        invalid[0] = "not-a-number";

        expect(IllegalArgumentException.class, () -> projector.encode(ORIGIN, invalid, "N"));
        assertEquals(-1L, projector.lastHour());

        Me111Contract.Event valid = projector.encode(ORIGIN, row(), "N");
        assertEquals(0L, valid.hour);
    }

    @Test
    public void unknownPublisherStationIsRejected() throws Exception {
        expect(IllegalArgumentException.class,
            () -> Me111OriginalSourceProjector.forStation("constructed-unknown-site"));
    }

    private static String[] row() {
        return new String[] {
            "12.0", "20.0", "2.0", "10.0", "0.3", "30.0",
            "15.0", "1010.0", "2.0", "0.0", "1.5"
        };
    }

    private static void expect(Class<? extends Throwable> type, ThrowingRunnable action) {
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
}
