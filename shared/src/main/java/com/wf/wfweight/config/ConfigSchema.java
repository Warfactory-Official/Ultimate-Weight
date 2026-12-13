package com.wf.wfweight.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Every scalar config key, declared once: file sections, script overrides and builder all read this table. */
public final class ConfigSchema {
    public enum Kind {
        INT,
        LONG,
        DOUBLE,
        BOOLEAN;

        Object coerce(Object raw) {
            if (this == BOOLEAN) {
                return raw instanceof Boolean ? raw : null;
            }
            if (!(raw instanceof Number)) {
                return null;
            }
            Number number = (Number) raw;
            switch (this) {
                case INT:
                    return Integer.valueOf(number.intValue());
                case LONG:
                    return Long.valueOf(number.longValue());
                default:
                    return Double.valueOf(number.doubleValue());
            }
        }
    }

    public static final class Scalar {
        private final String section;
        private final String key;
        private final Kind kind;
        private final Function<WeightConfig, Object> getter;
        private final BiConsumer<WeightConfig.Builder, Object> setter;

        private Scalar(
            String section,
            String key,
            Kind kind,
            Function<WeightConfig, Object> getter,
            BiConsumer<WeightConfig.Builder, Object> setter
        ) {
            this.section = section;
            this.key = key;
            this.kind = kind;
            this.getter = getter;
            this.setter = setter;
        }

        public String section() {
            return section;
        }

        public String key() {
            return key;
        }

        public Kind kind() {
            return kind;
        }

        Object get(WeightConfig config) {
            return getter.apply(config);
        }

        /** {@code raw} of the wrong kind => ignored. */
        void set(WeightConfig.Builder builder, Object raw) {
            Object value = kind.coerce(raw);
            if (value != null) {
                setter.accept(builder, value);
            }
        }
    }

    public static final String PRECISION = "precision";
    public static final String LIMITS = "limits";
    public static final String FALL_DAMAGE = "fallDamage";
    public static final String OVERWEIGHT_DAMAGE = "overweightDamage";
    public static final String STAMINA = "stamina";

    private static final List<Scalar> SCALARS = new ArrayList<Scalar>();

    public static final Scalar HUD_DECIMALS = scalar(PRECISION, "hudDecimals", Kind.INT,
        c -> c.precision().hudDecimals(), (b, v) -> b.hudDecimals = (Integer) v);
    public static final Scalar TOOLTIP_DECIMALS = scalar(PRECISION, "tooltipDecimals", Kind.INT,
        c -> c.precision().tooltipDecimals(), (b, v) -> b.tooltipDecimals = (Integer) v);
    public static final Scalar STACK_DECIMALS = scalar(PRECISION, "stackDecimals", Kind.INT,
        c -> c.precision().stackDecimals(), (b, v) -> b.stackDecimals = (Integer) v);

    public static final Scalar DEFAULT_CARRY_CAPACITY = scalar(LIMITS, "defaultCarryCapacityKg", Kind.DOUBLE,
        c -> c.defaultCarryCapacityKg(), (b, v) -> b.defaultCarryCapacityKg = (Double) v);
    public static final Scalar HARD_LOCK_WEIGHT = scalar(LIMITS, "hardLockWeightKg", Kind.DOUBLE,
        c -> c.hardLockWeightKg(), (b, v) -> b.hardLockWeightKg = (Double) v);
    public static final Scalar FAILSAFE_FULL_SCAN = scalar(LIMITS, "enableFailsafeFullScan", Kind.BOOLEAN,
        c -> c.enableFailsafeFullScan(), (b, v) -> b.enableFailsafeFullScan = (Boolean) v);
    public static final Scalar FULL_SCAN_INTERVAL = scalar(LIMITS, "fullScanIntervalTicks", Kind.LONG,
        c -> c.fullScanIntervalTicks(), (b, v) -> b.fullScanIntervalTicks = (Long) v);

    public static final Scalar FALL_ENABLED = scalar(FALL_DAMAGE, "enabled", Kind.BOOLEAN,
        c -> c.fallDamage().enabled(), (b, v) -> b.fallEnabled = (Boolean) v);
    public static final Scalar FALL_START_LOAD = scalar(FALL_DAMAGE, "startLoadPercent", Kind.DOUBLE,
        c -> c.fallDamage().startLoadPercent(), (b, v) -> b.fallStartLoadPercent = (Double) v);
    public static final Scalar FALL_EXTRA_PER_LOAD = scalar(FALL_DAMAGE, "extraDamageMultiplierPerLoadPercent", Kind.DOUBLE,
        c -> c.fallDamage().extraDamageMultiplierPerLoadPercent(), (b, v) -> b.fallExtraMultiplierPerLoadPercent = (Double) v);
    public static final Scalar FALL_HARD_LOCK_BONUS = scalar(FALL_DAMAGE, "hardLockMultiplierBonus", Kind.DOUBLE,
        c -> c.fallDamage().hardLockMultiplierBonus(), (b, v) -> b.fallHardLockMultiplierBonus = (Double) v);
    public static final Scalar FALL_MAX_MULTIPLIER = scalar(FALL_DAMAGE, "maxDamageMultiplier", Kind.DOUBLE,
        c -> c.fallDamage().maxDamageMultiplier(), (b, v) -> b.fallMaxDamageMultiplier = (Double) v);

    public static final Scalar OVERWEIGHT_ENABLED = scalar(OVERWEIGHT_DAMAGE, "enabled", Kind.BOOLEAN,
        c -> c.overweightDamage().enabled(), (b, v) -> b.overweightEnabled = (Boolean) v);
    public static final Scalar OVERWEIGHT_START_LOAD = scalar(OVERWEIGHT_DAMAGE, "startLoadPercent", Kind.DOUBLE,
        c -> c.overweightDamage().startLoadPercent(), (b, v) -> b.overweightStartLoadPercent = (Double) v);
    public static final Scalar OVERWEIGHT_PER_INTERVAL = scalar(OVERWEIGHT_DAMAGE, "damagePerInterval", Kind.DOUBLE,
        c -> c.overweightDamage().damagePerInterval(), (b, v) -> b.overweightDamagePerInterval = (Double) v);
    public static final Scalar OVERWEIGHT_EXTRA_PER_LOAD = scalar(OVERWEIGHT_DAMAGE, "extraDamagePerLoadPercent", Kind.DOUBLE,
        c -> c.overweightDamage().extraDamagePerLoadPercent(), (b, v) -> b.overweightExtraDamagePerLoadPercent = (Double) v);
    public static final Scalar OVERWEIGHT_HARD_LOCK_BONUS = scalar(OVERWEIGHT_DAMAGE, "hardLockDamageBonus", Kind.DOUBLE,
        c -> c.overweightDamage().hardLockDamageBonus(), (b, v) -> b.overweightHardLockDamageBonus = (Double) v);
    public static final Scalar OVERWEIGHT_MAX_PER_INTERVAL = scalar(OVERWEIGHT_DAMAGE, "maxDamagePerInterval", Kind.DOUBLE,
        c -> c.overweightDamage().maxDamagePerInterval(), (b, v) -> b.overweightMaxDamagePerInterval = (Double) v);
    public static final Scalar OVERWEIGHT_INTERVAL = scalar(OVERWEIGHT_DAMAGE, "intervalTicks", Kind.LONG,
        c -> c.overweightDamage().intervalTicks(), (b, v) -> b.overweightIntervalTicks = (Long) v);
    public static final Scalar OVERWEIGHT_MIN_HEALTH = scalar(OVERWEIGHT_DAMAGE, "minHealth", Kind.DOUBLE,
        c -> c.overweightDamage().minHealth(), (b, v) -> b.overweightMinHealth = (Double) v);

    public static final Scalar STAMINA_ENABLED = scalar(STAMINA, "enabled", Kind.BOOLEAN,
        c -> c.stamina().enabled(), (b, v) -> b.staminaEnabled = (Boolean) v);
    public static final Scalar STAMINA_TOTAL = scalar(STAMINA, "totalStamina", Kind.DOUBLE,
        c -> c.stamina().totalStamina(), (b, v) -> b.staminaTotal = (Double) v);
    public static final Scalar STAMINA_SPRINT_LOSS = scalar(STAMINA, "sprintStaminaLossRate", Kind.DOUBLE,
        c -> c.stamina().sprintStaminaLossRate(), (b, v) -> b.staminaSprintLossRate = (Double) v);
    public static final Scalar STAMINA_JUMP_LOSS = scalar(STAMINA, "jumpStaminaLoss", Kind.DOUBLE,
        c -> c.stamina().jumpStaminaLoss(), (b, v) -> b.staminaJumpLoss = (Double) v);
    public static final Scalar STAMINA_GAIN = scalar(STAMINA, "staminaGainRate", Kind.DOUBLE,
        c -> c.stamina().staminaGainRate(), (b, v) -> b.staminaGainRate = (Double) v);
    public static final Scalar STAMINA_EXHAUSTION = scalar(STAMINA, "exhaustionThreshold", Kind.DOUBLE,
        c -> c.stamina().exhaustionThreshold(), (b, v) -> b.staminaExhaustionThreshold = (Double) v);
    public static final Scalar STAMINA_RECOVERY = scalar(STAMINA, "recoveryPercent", Kind.DOUBLE,
        c -> c.stamina().recoveryPercent(), (b, v) -> b.staminaRecoveryPercent = (Double) v);
    public static final Scalar STAMINA_DRAIN_RUNNING = scalar(STAMINA, "drainWhileRunning", Kind.BOOLEAN,
        c -> c.stamina().drainWhileRunning(), (b, v) -> b.staminaDrainWhileRunning = (Boolean) v);
    public static final Scalar STAMINA_DRAIN_JUMP = scalar(STAMINA, "drainOnJump", Kind.BOOLEAN,
        c -> c.stamina().drainOnJump(), (b, v) -> b.staminaDrainOnJump = (Boolean) v);

    private ConfigSchema() {
    }

    public static List<Scalar> scalars() {
        return Collections.unmodifiableList(SCALARS);
    }

    private static Scalar scalar(
        String section,
        String key,
        Kind kind,
        Function<WeightConfig, Object> getter,
        BiConsumer<WeightConfig.Builder, Object> setter
    ) {
        Scalar scalar = new Scalar(section, key, kind, getter, setter);
        SCALARS.add(scalar);
        return scalar;
    }
}
