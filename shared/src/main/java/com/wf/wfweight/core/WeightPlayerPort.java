package com.wf.wfweight.core;

import com.wf.wfweight.api.WeightPlayerView;

/** One server player, as {@link PlayerWeightSession} needs it. Implemented once per Minecraft version. */
public interface WeightPlayerPort {
    WeightPlayerView view();

    /** Creative or spectator. */
    boolean effectImmune();

    /** Changes whenever anything feeding weight may have changed; equal stamps => no rescan. */
    long inventoryStamp();

    boolean sprinting();

    void stopSprinting();

    /** Speed multiplier <= 0: hold horizontal motion at zero. */
    void stopHorizontalMotion();

    /** Replaces the mod's movement speed modifier; 1.0 => none. */
    void applySpeedMultiplier(double multiplier);

    boolean alive();

    double health();

    void hurtOverweight(double damage);

    /** {@link com.wf.wfweight.api.StaminaModifiers#recoveryPerTick} for this player. */
    double staminaRecoveryPerTick();

    /** Persisted stamina from a previous session; null => none. */
    StaminaState loadStamina();

    /** Persist/mirror; called on every weight change, before {@link #sendWeight}. */
    void onSnapshot(WeightSnapshot snapshot, boolean effectImmune);

    /** Persist/mirror; called on every stamina change, before {@link #sendStamina}. */
    void onStamina(StaminaState stamina);

    void sendWeight(WeightSnapshot snapshot);

    void sendStamina(StaminaState stamina);
}
