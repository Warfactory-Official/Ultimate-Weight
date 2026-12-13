package com.wf.wfweight.core;

import com.wf.wfweight.UltimateWeightCommon;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Server-side {@link PlayerWeightSession}s plus the tick clock they share. Empty on a remote client. */
public final class WeightSessions {
    private final Map<String, PlayerWeightSession> sessions = new ConcurrentHashMap<String, PlayerWeightSession>();
    private volatile long ticks;

    /** Main thread, once per server tick, before any player tick; sole writer of the clock. */
    public void tickStart() {
        ticks++;
    }

    public long ticks() {
        return ticks;
    }

    public PlayerWeightSession session(String playerId) {
        PlayerWeightSession session = sessions.get(playerId);
        return session != null ? session : sessions.computeIfAbsent(playerId, id -> new PlayerWeightSession(this, id));
    }

    /** Null => player has no session (not joined, or client side). */
    public PlayerWeightSession find(String playerId) {
        return sessions.get(playerId);
    }

    public void remove(String playerId) {
        sessions.remove(playerId);
        UltimateWeightCommon.bootstrap().playerWeightTracker().clear(playerId);
    }

    /** Any thread. Next tick rescans every player. */
    public void markAllDirty() {
        PlayerWeightTracker tracker = UltimateWeightCommon.bootstrap().playerWeightTracker();
        for (String playerId : sessions.keySet()) {
            tracker.markDirty(playerId);
        }
    }
}
