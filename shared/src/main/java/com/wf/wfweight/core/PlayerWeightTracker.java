package com.wf.wfweight.core;

import com.wf.wfweight.api.WeightPlayerView;
import com.wf.wfweight.config.WeightConfig;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerWeightTracker {
    private static final double EPSILON = 0.000001D;

    private final WeightConfig config;
    private final WeightInventoryCalculator inventoryCalculator;
    private final Map<String, TrackedState> states = new ConcurrentHashMap<String, TrackedState>();

    public PlayerWeightTracker(WeightConfig config, WeightInventoryCalculator inventoryCalculator) {
        this.config = config;
        this.inventoryCalculator = inventoryCalculator;
    }

    public void markDirty(String playerId) {
        TrackedState state = states.computeIfAbsent(playerId, id -> new TrackedState(null, true, Long.MIN_VALUE));
        synchronized (state) {
            state.dirty = true;
        }
    }

    public void clear(String playerId) {
        states.remove(playerId);
    }

    public WeightUpdate refresh(WeightPlayerView player, long gameTick) {
        TrackedState state = states.computeIfAbsent(player.playerId(), id -> new TrackedState(null, true, Long.MIN_VALUE));
        synchronized (state) {
            return refresh(state, player, gameTick);
        }
    }

    private WeightUpdate refresh(TrackedState state, WeightPlayerView player, long gameTick) {
        boolean fullScanDue = config.enableFailsafeFullScan()
            && (state.lastFullScanTick == Long.MIN_VALUE
            || gameTick - state.lastFullScanTick >= config.fullScanIntervalTicks());
        if (!state.dirty && !fullScanDue && state.snapshot != null) {
            return new WeightUpdate(state.snapshot, false, false, false);
        }

        double carryCapacityKg = player.carryCapacityKg() > 0.0D
            ? player.carryCapacityKg()
            : config.defaultCarryCapacityKg();
        double totalWeightKg = inventoryCalculator.calculateTotalWeightKg(player.inventory());
        ThresholdEffect thresholdEffect = threshold(totalWeightKg, carryCapacityKg);
        WeightSnapshot snapshot = new WeightSnapshot(
            totalWeightKg,
            carryCapacityKg,
            thresholdEffect,
            isHardLocked(totalWeightKg)
        );

        WeightSnapshot previous = state.snapshot;
        state.snapshot = snapshot;
        state.dirty = false;
        state.lastFullScanTick = gameTick;

        return new WeightUpdate(
            snapshot,
            WeightUpdate.ScanType.FULL,
            true,
            previous == null || changed(previous.totalWeightKg(), snapshot.totalWeightKg())
                || changed(previous.carryCapacityKg(), snapshot.carryCapacityKg())
                || previous.hardLocked() != snapshot.hardLocked(),
            previous == null || !previous.thresholdEffect().equals(snapshot.thresholdEffect())
        );
    }

    public WeightUpdate applyDelta(
        WeightPlayerView player,
        double previousStackWeightKg,
        double newStackWeightKg,
        long gameTick
    ) {
        TrackedState state = states.get(player.playerId());
        if (state == null) {
            return new WeightUpdate(null, false, false, false);
        }
        synchronized (state) {
            return applyDelta(state, player, previousStackWeightKg, newStackWeightKg);
        }
    }

    private WeightUpdate applyDelta(
        TrackedState state,
        WeightPlayerView player,
        double previousStackWeightKg,
        double newStackWeightKg
    ) {
        if (state.snapshot == null || state.dirty) {
            return new WeightUpdate(state.snapshot, false, false, false);
        }

        double carryCapacityKg = player.carryCapacityKg() > 0.0D
            ? player.carryCapacityKg()
            : config.defaultCarryCapacityKg();
        double totalWeightKg = Math.max(
            0.0D,
            state.snapshot.totalWeightKg() + (newStackWeightKg - previousStackWeightKg)
        );
        ThresholdEffect thresholdEffect = threshold(totalWeightKg, carryCapacityKg);
        WeightSnapshot snapshot = new WeightSnapshot(
            totalWeightKg,
            carryCapacityKg,
            thresholdEffect,
            isHardLocked(totalWeightKg)
        );

        WeightSnapshot previous = state.snapshot;
        state.snapshot = snapshot;

        return new WeightUpdate(
            snapshot,
            WeightUpdate.ScanType.DELTA,
            false,
            previous == null || changed(previous.totalWeightKg(), snapshot.totalWeightKg())
                || changed(previous.carryCapacityKg(), snapshot.carryCapacityKg())
                || previous.hardLocked() != snapshot.hardLocked(),
            previous == null || !previous.thresholdEffect().equals(snapshot.thresholdEffect())
        );
    }

    /** The one hard lock predicate; pickup/transfer gates, click rollback and {@link WeightSnapshot#hardLocked} all use it. */
    public boolean isHardLocked(double weightKg) {
        return weightKg >= config.hardLockWeightKg() - EPSILON;
    }

    public boolean canAccept(double currentWeightKg, double additionalWeightKg) {
        return additionalWeightKg <= EPSILON || !isHardLocked(currentWeightKg + additionalWeightKg);
    }

    public ThresholdEffect threshold(double totalWeightKg, double carryCapacityKg) {
        double loadPercent = carryCapacityKg <= 0.0D ? 0.0D : totalWeightKg / carryCapacityKg;
        ThresholdEffect effect = ThresholdEffect.defaults(loadPercent);

        for (int index = 0; index < config.thresholds().size(); index++) {
            WeightConfig.ThresholdRule rule = config.thresholds().get(index);
            if (loadPercent >= rule.percent()) {
                effect = new ThresholdEffect(
                    index,
                    loadPercent,
                    rule.speedMultiplier(),
                    rule.jumpMultiplier()
                );
            }
        }
        return effect;
    }

    private static boolean changed(double previous, double current) {
        return Math.abs(previous - current) > EPSILON;
    }

    private static final class TrackedState {
        private WeightSnapshot snapshot;
        private boolean dirty;
        private long lastFullScanTick;

        private TrackedState(WeightSnapshot snapshot, boolean dirty, long lastFullScanTick) {
            this.snapshot = snapshot;
            this.dirty = dirty;
            this.lastFullScanTick = lastFullScanTick;
        }
    }
}
