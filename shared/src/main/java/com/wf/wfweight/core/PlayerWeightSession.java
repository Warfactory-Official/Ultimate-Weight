package com.wf.wfweight.core;

import com.wf.wfweight.UltimateWeightCommon;
import com.wf.wfweight.config.WeightConfig;
import com.wf.wfweight.runtime.UltimateWeightServices;

/**
 * One server player's weight effects and stamina. Owner thread of the player only.
 * Each public method reads {@link UltimateWeightCommon#bootstrap()} once, so a config reload never splits a call.
 */
public final class PlayerWeightSession {
    private static final double EPSILON = 0.000001D;
    private static final long NO_STAMP = Long.MIN_VALUE;

    private final WeightSessions sessions;
    private final String playerId;

    private long lastStamp = NO_STAMP;
    private int lastThresholdIndex = Integer.MIN_VALUE;
    private boolean lastEffectImmune;
    private WeightSnapshot snapshot;

    private double currentStamina;
    private double maxStamina;
    private boolean staminaEnabled;
    private boolean exhausted;
    private long lastStaminaJumpTick = Long.MIN_VALUE;
    private long lastOverweightDamageTick = Long.MIN_VALUE;
    private StaminaState lastSentStamina;

    PlayerWeightSession(WeightSessions sessions, String playerId) {
        this.sessions = sessions;
        this.playerId = playerId;
    }

    /** Login, respawn, dimension change. Overweight damage gets a full interval of grace. */
    public void join(WeightPlayerPort port) {
        UltimateWeightServices services = UltimateWeightCommon.bootstrap();
        lastStamp = NO_STAMP;
        lastEffectImmune = port.effectImmune();
        lastOverweightDamageTick = sessions.ticks();
        services.playerWeightTracker().markDirty(playerId);

        WeightConfig.Stamina stamina = services.config().stamina();
        StaminaState persisted = port.loadStamina();
        maxStamina = services.constraintEvaluator().resolveMaxStamina(port.view());
        staminaEnabled = StaminaMath.isEnabled(stamina, maxStamina) && !port.effectImmune();
        currentStamina = persisted != null && persisted.maxStamina() > EPSILON
            ? StaminaMath.clamp(persisted.currentStamina(), maxStamina)
            : maxStamina;
        exhausted = StaminaMath.resolveExhausted(
            stamina, currentStamina, maxStamina, staminaEnabled, persisted != null && persisted.exhausted()
        );
        port.onStamina(stamina());

        sync(services, port, true);
        tickStamina(services, port, true);
    }

    public void tick(WeightPlayerPort port) {
        UltimateWeightServices services = UltimateWeightCommon.bootstrap();
        sync(services, port, false);
        tickStamina(services, port, false);
        applyOverweightDamage(services, port);
    }

    /** Rescan if dirty, apply effects, send if changed ({@code force} => always send). */
    public WeightSnapshot sync(WeightPlayerPort port, boolean force) {
        return sync(UltimateWeightCommon.bootstrap(), port, force);
    }

    /** Next sync rescans. */
    public void markDirty(WeightPlayerPort port) {
        lastStamp = port.inventoryStamp();
        UltimateWeightCommon.bootstrap().playerWeightTracker().markDirty(playerId);
    }

    /** One slot changed {@code oldKg -> newKg}. Null => untrackable; next sync rescans. */
    public WeightSnapshot inventoryDelta(WeightPlayerPort port, double oldKg, double newKg) {
        UltimateWeightServices services = UltimateWeightCommon.bootstrap();
        lastStamp = port.inventoryStamp();
        WeightUpdate update = services.playerWeightTracker().applyDelta(port.view(), oldKg, newKg, sessions.ticks());
        if (!update.updated()) {
            services.playerWeightTracker().markDirty(playerId);
            return null;
        }
        boolean immune = port.effectImmune();
        boolean immunityChanged = lastEffectImmune != immune;
        lastEffectImmune = immune;
        return apply(port, update, immune, immunityChanged, false);
    }

    /** Never null: syncs first when nothing was computed yet. */
    public WeightSnapshot snapshot(WeightPlayerPort port) {
        if (snapshot == null) {
            UltimateWeightServices services = UltimateWeightCommon.bootstrap();
            services.playerWeightTracker().markDirty(playerId);
            sync(services, port, true);
        }
        return snapshot;
    }

    /** Null before the first sync. */
    public WeightSnapshot snapshot() {
        return snapshot;
    }

    public boolean canAccept(WeightPlayerPort port, double additionalKg) {
        return UltimateWeightCommon.bootstrap().playerWeightTracker().canAccept(snapshot(port).totalWeightKg(), additionalKg);
    }

    public boolean sprintBlocked() {
        return exhausted;
    }

    /** Jump multiplier for this jump; drains jump stamina at most once a tick. 0 => out of stamina. */
    public double jump(WeightPlayerPort port) {
        if (port.effectImmune() || snapshot == null) {
            return 1.0D;
        }
        WeightConfig.Stamina stamina = UltimateWeightCommon.bootstrap().config().stamina();
        if (stamina.drainOnJump() && staminaEnabled) {
            if (currentStamina <= EPSILON) {
                port.stopSprinting();
                return 0.0D;
            }
            if (lastStaminaJumpTick != sessions.ticks()) {
                lastStaminaJumpTick = sessions.ticks();
                currentStamina = drained(stamina, stamina.jumpStaminaLoss());
                settleExhaustion(stamina, port);
                publishStamina(port, false);
            }
        }
        return snapshot.thresholdEffect().jumpMultiplier();
    }

    public float fallDamageMultiplier(WeightPlayerPort port, float currentMultiplier) {
        WeightConfig.FallDamage fallDamage = UltimateWeightCommon.bootstrap().config().fallDamage();
        if (port.effectImmune() || !fallDamage.enabled()) {
            return currentMultiplier;
        }
        WeightSnapshot current = snapshot(port);
        if (current.carryCapacityKg() <= EPSILON) {
            return currentMultiplier;
        }
        double loadPercent = current.totalWeightKg() / current.carryCapacityKg();
        if (loadPercent <= fallDamage.startLoadPercent()) {
            return currentMultiplier;
        }
        double extraMultiplier = (loadPercent - fallDamage.startLoadPercent()) * fallDamage.extraDamageMultiplierPerLoadPercent();
        if (current.hardLocked()) {
            extraMultiplier += fallDamage.hardLockMultiplierBonus();
        }
        if (extraMultiplier <= EPSILON) {
            return currentMultiplier;
        }
        return (float) Math.min(fallDamage.maxDamageMultiplier(), currentMultiplier + extraMultiplier);
    }

    private WeightSnapshot sync(UltimateWeightServices services, WeightPlayerPort port, boolean force) {
        boolean immune = port.effectImmune();
        boolean immunityChanged = lastEffectImmune != immune;
        lastEffectImmune = immune;
        long stamp = port.inventoryStamp();
        if (stamp != lastStamp) {
            services.playerWeightTracker().markDirty(playerId);
            lastStamp = stamp;
        }

        WeightUpdate update = services.playerWeightTracker().refresh(port.view(), sessions.ticks());
        if (!update.updated() && !force && !immunityChanged) {
            if (snapshot != null) {
                holdMovementLock(port, snapshot);
            }
            return snapshot;
        }
        return apply(port, update, immune, immunityChanged, force);
    }

    private WeightSnapshot apply(WeightPlayerPort port, WeightUpdate update, boolean immune, boolean immunityChanged, boolean force) {
        WeightSnapshot next = immune ? update.snapshot().withoutEffects() : update.snapshot();
        int thresholdIndex = next.thresholdEffect().thresholdIndex();
        if (thresholdIndex != lastThresholdIndex || immunityChanged) {
            port.applySpeedMultiplier(next.thresholdEffect().speedMultiplier());
            lastThresholdIndex = thresholdIndex;
        }
        snapshot = next;
        holdMovementLock(port, next);
        port.onSnapshot(next, immune);
        if (force || update.weightChanged() || update.thresholdChanged() || immunityChanged) {
            port.sendWeight(next);
        }
        return next;
    }

    private static void holdMovementLock(WeightPlayerPort port, WeightSnapshot current) {
        if (current.thresholdEffect().speedMultiplier() <= EPSILON) {
            port.stopHorizontalMotion();
        }
    }

    private void tickStamina(UltimateWeightServices services, WeightPlayerPort port, boolean force) {
        WeightConfig.Stamina stamina = services.config().stamina();
        maxStamina = services.constraintEvaluator().resolveMaxStamina(port.view());
        staminaEnabled = StaminaMath.isEnabled(stamina, maxStamina) && !port.effectImmune();
        if (!staminaEnabled) {
            currentStamina = maxStamina;
        } else {
            boolean sprintDrained = stamina.drainWhileRunning() && port.sprinting();
            if (sprintDrained) {
                currentStamina = drained(stamina, stamina.sprintStaminaLossRate());
            } else if (lastStaminaJumpTick != sessions.ticks()) {
                currentStamina = StaminaMath.clamp(currentStamina + stamina.staminaGainRate(), maxStamina);
            }
            currentStamina = StaminaMath.clamp(currentStamina + port.staminaRecoveryPerTick() * maxStamina, maxStamina);
        }
        currentStamina = StaminaMath.clamp(currentStamina, maxStamina);
        settleExhaustion(stamina, port);
        publishStamina(port, force);
    }

    private double drained(WeightConfig.Stamina stamina, double baseLoss) {
        return snapshot == null
            ? StaminaMath.clamp(currentStamina - baseLoss, maxStamina)
            : StaminaMath.drained(stamina, currentStamina, maxStamina, baseLoss, snapshot.totalWeightKg(), snapshot.carryCapacityKg());
    }

    private void settleExhaustion(WeightConfig.Stamina stamina, WeightPlayerPort port) {
        exhausted = StaminaMath.resolveExhausted(stamina, currentStamina, maxStamina, staminaEnabled, exhausted);
        if (exhausted) {
            port.stopSprinting();
        }
    }

    private void publishStamina(WeightPlayerPort port, boolean force) {
        StaminaState current = stamina();
        StaminaState sent = lastSentStamina;
        boolean changed = force
            || sent == null
            || Math.abs(current.currentStamina() - sent.currentStamina()) > EPSILON
            || Math.abs(current.maxStamina() - sent.maxStamina()) > EPSILON
            || current.staminaEnabled() != sent.staminaEnabled()
            || current.exhausted() != sent.exhausted();
        if (!changed) {
            return;
        }
        lastSentStamina = current;
        port.onStamina(current);
        port.sendStamina(current);
    }

    /** Held at "now" while not damaging => re-crossing the threshold buys a full interval of grace. */
    private void applyOverweightDamage(UltimateWeightServices services, WeightPlayerPort port) {
        WeightConfig.OverweightDamage overweightDamage = services.config().overweightDamage();
        long now = sessions.ticks();
        if (!overweightDamage.enabled()
            || snapshot == null
            || port.effectImmune()
            || !port.alive()
            || !OverweightDamageMath.isOverweight(overweightDamage, snapshot.totalWeightKg(), snapshot.carryCapacityKg())) {
            lastOverweightDamageTick = now;
            return;
        }
        if (!OverweightDamageMath.isDue(overweightDamage, now, lastOverweightDamageTick)) {
            return;
        }
        lastOverweightDamageTick = now;
        double damage = OverweightDamageMath.clampToMinHealth(
            overweightDamage,
            OverweightDamageMath.resolveDamage(
                overweightDamage, snapshot.totalWeightKg(), snapshot.carryCapacityKg(), snapshot.hardLocked()
            ),
            port.health()
        );
        if (damage > EPSILON) {
            port.hurtOverweight(damage);
        }
    }

    private StaminaState stamina() {
        return new StaminaState(currentStamina, maxStamina, staminaEnabled, exhausted);
    }
}
