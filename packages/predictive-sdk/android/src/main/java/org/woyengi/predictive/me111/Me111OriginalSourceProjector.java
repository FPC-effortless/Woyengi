package org.woyengi.predictive.me111;

import org.tacosm.mobile.me111.Me111Contract;
import org.tacosm.mobile.me111.Me111FrozenFitStats;
import org.tacosm.mobile.me111.Me111SourceFeatures;

import java.time.LocalDateTime;

/**
 * Woyengi-owned local adapter for the original ME111 PRSA row preprocessor.
 *
 * The encoder and FIT-only moments are compiled from the immutable TAC-OSM
 * source revision. This class does not fetch, authenticate, license, or repair
 * source rows; callers must supply authorized original rows in exact order.
 * ponytail: source History is reconstructed by replay after process restart;
 * upgrade trigger: versioned per-owner preprocessor-state codec with replay
 * parity and migration tests.
 */
public final class Me111OriginalSourceProjector {
    private final String station;
    private final int owner;
    private final Me111SourceFeatures encoder;
    private final Me111SourceFeatures.History history;

    private Me111OriginalSourceProjector(String station) {
        if (station == null) {
            throw new IllegalArgumentException("original PRSA station is required");
        }
        this.owner = Me111SourceFeatures.stationId(station);
        this.station = station;
        this.encoder = Me111FrozenFitStats.newEncoder();
        this.history = Me111SourceFeatures.beginningAtOriginalArchiveStart(owner);
    }

    public static Me111OriginalSourceProjector forStation(String station) {
        return new Me111OriginalSourceProjector(station);
    }

    /**
     * Convert one authorized original PRSA row into the exact 13/6 model event.
     * The first row must be 2013-03-01 00:00 and every following row exactly
     * one hour later. Invalid rows do not advance the source-history cursor.
     */
    public Me111Contract.Event encode(
        LocalDateTime timestamp,
        String[] numeric,
        String windTag
    ) {
        return encoder.encode(history, station, timestamp, numeric, windTag);
    }

    public String station() { return station; }
    public int owner() { return owner; }
    public long lastHour() { return history.lastHour(); }
}
