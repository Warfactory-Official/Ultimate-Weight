package com.wf.wfweight.config;

import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A mutable accumulator of config edits gathered from scripting (GroovyScript on 1.12.2, KubeJS on
 * 1.20.1). It mirrors everything the file config can express and is applied as an overlay on top of
 * the on-disk config via {@link #applyTo(WeightConfig)}, so scripts can do anything the config does
 * <em>and</em> take precedence over it.
 *
 * <p>Every mutator returns {@code this} for fluent/Groovy-friendly chaining and notifies an optional
 * change listener so the active config can be rebuilt eagerly. Fields left untouched fall through to
 * the base config's value, so a script only needs to set what it wants to change.</p>
 */
public final class ScriptConfigOverrides {
    private Runnable changeListener;

    private final Map<ConfigSchema.Scalar, Object> scalars = new LinkedHashMap<ConfigSchema.Scalar, Object>();
    private List<WeightConfig.UsagePenaltyRule> staminaPenalties;

    private List<WeightConfig.ThresholdRule> movementThresholds;

    private final Map<String, Double> exactWeights = new LinkedHashMap<String, Double>();
    private final Map<String, Double> wildcardWeights = new LinkedHashMap<String, Double>();
    private final Map<String, Double> tagWeights = new LinkedHashMap<String, Double>();

    private final Map<String, GroupOverride> groups = new LinkedHashMap<String, GroupOverride>();
    private final Map<String, EquipmentBonusOverride> equipmentExact =
        new LinkedHashMap<String, EquipmentBonusOverride>();
    private final Map<String, EquipmentBonusOverride> equipmentWildcard =
        new LinkedHashMap<String, EquipmentBonusOverride>();

    public ScriptConfigOverrides() {
    }

    public void setChangeListener(Runnable listener) {
        this.changeListener = listener;
    }

    private ScriptConfigOverrides changed() {
        if (changeListener != null) {
            changeListener.run();
        }
        return this;
    }

    public boolean isEmpty() {
        return scalars.isEmpty() && staminaPenalties == null
            && movementThresholds == null
            && exactWeights.isEmpty() && wildcardWeights.isEmpty() && tagWeights.isEmpty()
            && groups.isEmpty() && equipmentExact.isEmpty() && equipmentWildcard.isEmpty();
    }

    public void clear() {
        scalars.clear();
        staminaPenalties = null;
        movementThresholds = null;
        exactWeights.clear();
        wildcardWeights.clear();
        tagWeights.clear();
        groups.clear();
        equipmentExact.clear();
        equipmentWildcard.clear();
    }

    // --- item weights -------------------------------------------------------------------------

    public ScriptConfigOverrides setItemWeight(String itemId, double weightKg) {
        return setItemWeight(itemId, 0, weightKg);
    }

    public ScriptConfigOverrides setItemWeight(String itemId, int metadata, double weightKg) {
        if (notBlank(itemId)) {
            exactWeights.put(WeightResolverRules.exactKey(itemId, metadata), Double.valueOf(weightKg));
        }
        return changed();
    }

    public ScriptConfigOverrides setWildcardWeight(String itemId, double weightKg) {
        if (notBlank(itemId)) {
            wildcardWeights.put(WeightResolverRules.wildcardKey(itemId), Double.valueOf(weightKg));
        }
        return changed();
    }

    /** Tag (1.20.1) / ore dictionary (1.12.2) weight. */
    public ScriptConfigOverrides setTagWeight(String tag, double weightKg) {
        if (notBlank(tag)) {
            tagWeights.put(WeightResolverRules.matchKey(tag), Double.valueOf(weightKg));
        }
        return changed();
    }

    // --- limits / precision -------------------------------------------------------------------

    public ScriptConfigOverrides setDefaultCarryCapacity(double kilograms) {
        return set(ConfigSchema.DEFAULT_CARRY_CAPACITY, kilograms);
    }

    public ScriptConfigOverrides setHardLockWeight(double kilograms) {
        return set(ConfigSchema.HARD_LOCK_WEIGHT, kilograms);
    }

    public ScriptConfigOverrides setFailsafeFullScan(boolean enabled) {
        return set(ConfigSchema.FAILSAFE_FULL_SCAN, enabled);
    }

    public ScriptConfigOverrides setFullScanInterval(long ticks) {
        return set(ConfigSchema.FULL_SCAN_INTERVAL, ticks);
    }

    public ScriptConfigOverrides setHudDecimals(int decimals) {
        return set(ConfigSchema.HUD_DECIMALS, decimals);
    }

    public ScriptConfigOverrides setTooltipDecimals(int decimals) {
        return set(ConfigSchema.TOOLTIP_DECIMALS, decimals);
    }

    public ScriptConfigOverrides setStackDecimals(int decimals) {
        return set(ConfigSchema.STACK_DECIMALS, decimals);
    }

    // --- fall damage --------------------------------------------------------------------------

    public ScriptConfigOverrides setFallDamageEnabled(boolean enabled) {
        return set(ConfigSchema.FALL_ENABLED, enabled);
    }

    public ScriptConfigOverrides setFallDamageStartLoadPercent(double percent) {
        return set(ConfigSchema.FALL_START_LOAD, percent);
    }

    public ScriptConfigOverrides setFallDamageExtraPerLoadPercent(double multiplier) {
        return set(ConfigSchema.FALL_EXTRA_PER_LOAD, multiplier);
    }

    public ScriptConfigOverrides setFallDamageHardLockBonus(double bonus) {
        return set(ConfigSchema.FALL_HARD_LOCK_BONUS, bonus);
    }

    public ScriptConfigOverrides setFallDamageMaxMultiplier(double multiplier) {
        return set(ConfigSchema.FALL_MAX_MULTIPLIER, multiplier);
    }

    //overweight damage

    public ScriptConfigOverrides setOverweightDamageEnabled(boolean enabled) {
        return set(ConfigSchema.OVERWEIGHT_ENABLED, enabled);
    }

    public ScriptConfigOverrides enableOverweightDamage() {
        return setOverweightDamageEnabled(true);
    }

    public ScriptConfigOverrides disableOverweightDamage() {
        return setOverweightDamageEnabled(false);
    }

    public ScriptConfigOverrides setOverweightDamageStartLoadPercent(double percent) {
        return set(ConfigSchema.OVERWEIGHT_START_LOAD, percent);
    }

    public ScriptConfigOverrides setOverweightDamagePerInterval(double damage) {
        return set(ConfigSchema.OVERWEIGHT_PER_INTERVAL, damage);
    }

    public ScriptConfigOverrides setOverweightDamageExtraPerLoadPercent(double damage) {
        return set(ConfigSchema.OVERWEIGHT_EXTRA_PER_LOAD, damage);
    }

    public ScriptConfigOverrides setOverweightDamageHardLockBonus(double bonus) {
        return set(ConfigSchema.OVERWEIGHT_HARD_LOCK_BONUS, bonus);
    }

    public ScriptConfigOverrides setOverweightDamageMaxPerInterval(double damage) {
        return set(ConfigSchema.OVERWEIGHT_MAX_PER_INTERVAL, damage);
    }

    public ScriptConfigOverrides setOverweightDamageIntervalTicks(long ticks) {
        return set(ConfigSchema.OVERWEIGHT_INTERVAL, ticks);
    }

    public ScriptConfigOverrides setOverweightDamageMinHealth(double health) {
        return set(ConfigSchema.OVERWEIGHT_MIN_HEALTH, health);
    }

    // stamina

    public ScriptConfigOverrides setStaminaEnabled(boolean enabled) {
        return set(ConfigSchema.STAMINA_ENABLED, enabled);
    }

    public ScriptConfigOverrides disableStamina() {
        return setStaminaEnabled(false);
    }

    public ScriptConfigOverrides enableStamina() {
        return setStaminaEnabled(true);
    }

    public ScriptConfigOverrides setStaminaTotal(double total) {
        return set(ConfigSchema.STAMINA_TOTAL, total);
    }

    public ScriptConfigOverrides setSprintStaminaLossRate(double rate) {
        return set(ConfigSchema.STAMINA_SPRINT_LOSS, rate);
    }

    public ScriptConfigOverrides setJumpStaminaLoss(double loss) {
        return set(ConfigSchema.STAMINA_JUMP_LOSS, loss);
    }

    public ScriptConfigOverrides setStaminaGainRate(double rate) {
        return set(ConfigSchema.STAMINA_GAIN, rate);
    }

    public ScriptConfigOverrides setStaminaExhaustionThreshold(double threshold) {
        return set(ConfigSchema.STAMINA_EXHAUSTION, threshold);
    }

    public ScriptConfigOverrides setStaminaRecoveryPercent(double percent) {
        return set(ConfigSchema.STAMINA_RECOVERY, percent);
    }

    public ScriptConfigOverrides setStaminaDrainWhileRunning(boolean drain) {
        return set(ConfigSchema.STAMINA_DRAIN_RUNNING, drain);
    }

    public ScriptConfigOverrides setStaminaDrainOnJump(boolean drain) {
        return set(ConfigSchema.STAMINA_DRAIN_JUMP, drain);
    }

    public ScriptConfigOverrides clearStaminaPenalties() {
        staminaPenalties = new ArrayList<WeightConfig.UsagePenaltyRule>();
        return changed();
    }

    public ScriptConfigOverrides addStaminaPenalty(double loadPercent, double useMultiplier) {
        if (staminaPenalties == null) {
            staminaPenalties = new ArrayList<WeightConfig.UsagePenaltyRule>();
        }
        staminaPenalties.add(new WeightConfig.UsagePenaltyRule(loadPercent, useMultiplier));
        return changed();
    }

    // --- movement thresholds ------------------------------------------------------------------

    public ScriptConfigOverrides clearMovementThresholds() {
        movementThresholds = new ArrayList<WeightConfig.ThresholdRule>();
        return changed();
    }

    public ScriptConfigOverrides addMovementThreshold(double loadPercent, double speedMultiplier, double jumpMultiplier) {
        if (movementThresholds == null) {
            movementThresholds = new ArrayList<WeightConfig.ThresholdRule>();
        }
        movementThresholds.add(new WeightConfig.ThresholdRule(loadPercent, speedMultiplier, jumpMultiplier));
        return changed();
    }

    // --- group limits -------------------------------------------------------------------------

    public ScriptConfigOverrides defineGroup(String groupId, String label, int limit) {
        if (notBlank(groupId)) {
            group(groupId).define(label, limit);
        }
        return changed();
    }

    public ScriptConfigOverrides addGroupItem(String groupId, String itemId) {
        return addGroupItem(groupId, itemId, 0);
    }

    public ScriptConfigOverrides addGroupItem(String groupId, String itemId, int metadata) {
        if (notBlank(groupId) && notBlank(itemId)) {
            group(groupId).exact.add(WeightResolverRules.exactKey(itemId, metadata));
        }
        return changed();
    }

    public ScriptConfigOverrides addGroupWildcard(String groupId, String itemId) {
        if (notBlank(groupId) && notBlank(itemId)) {
            group(groupId).wildcard.add(WeightResolverRules.wildcardKey(itemId));
        }
        return changed();
    }

    public ScriptConfigOverrides addGroupTag(String groupId, String tag) {
        if (notBlank(groupId) && notBlank(tag)) {
            group(groupId).tag.add(WeightResolverRules.matchKey(tag));
        }
        return changed();
    }

    // --- equipment bonuses --------------------------------------------------------------------

    public ScriptConfigOverrides setEquipmentBonus(String itemId, double carryCapacityKg, double staminaBonus) {
        if (notBlank(itemId)) {
            EquipmentBonusOverride bonus = equipmentExact(itemId);
            bonus.carryCapacityKg = carryCapacityKg;
            bonus.stamina = staminaBonus;
        }
        return changed();
    }

    public ScriptConfigOverrides setEquipmentCarryBonus(String itemId, double carryCapacityKg) {
        if (notBlank(itemId)) {
            equipmentExact(itemId).carryCapacityKg = carryCapacityKg;
        }
        return changed();
    }

    public ScriptConfigOverrides setEquipmentStaminaBonus(String itemId, double staminaBonus) {
        if (notBlank(itemId)) {
            equipmentExact(itemId).stamina = staminaBonus;
        }
        return changed();
    }

    public ScriptConfigOverrides addEquipmentGroupLimitBonus(String itemId, String groupId, int amount) {
        if (notBlank(itemId) && notBlank(groupId)) {
            equipmentExact(itemId).groupLimits.put(groupId.trim(), Integer.valueOf(amount));
        }
        return changed();
    }

    // --- overlay ------------------------------------------------------------------------------

    public WeightConfig applyTo(WeightConfig base) {
        if (base == null || isEmpty()) {
            return base;
        }

        WeightConfig.Builder builder = new WeightConfig.Builder(base);
        for (Map.Entry<ConfigSchema.Scalar, Object> entry : scalars.entrySet()) {
            entry.getKey().set(builder, entry.getValue());
        }
        if (staminaPenalties != null) {
            builder.staminaPenalties = staminaPenalties;
        }
        if (movementThresholds != null) {
            builder.thresholds = movementThresholds;
        }
        builder.resolverRules = buildResolverRules(base.resolverRules());
        builder.inventoryGroupRules = buildGroupRules(base.inventoryGroupRules());
        builder.equipmentBonusRules = buildEquipmentRules(base.equipmentBonusRules());
        return builder.build();
    }

    public ScriptConfigOverrides set(ConfigSchema.Scalar scalar, Object value) {
        scalars.put(scalar, value);
        return changed();
    }

    private WeightResolverRules buildResolverRules(WeightResolverRules base) {
        WeightResolverRules.Builder builder = new WeightResolverRules.Builder();
        copyDoubleMap(base.exactWeights(), builder, RuleTarget.EXACT);
        copyDoubleMap(base.wildcardWeights(), builder, RuleTarget.WILDCARD);
        copyDoubleMap(base.matchWeights(), builder, RuleTarget.MATCH);
        for (Map.Entry<String, Double> entry : exactWeights.entrySet()) {
            builder.putExactKey(entry.getKey(), entry.getValue().doubleValue());
        }
        for (Map.Entry<String, Double> entry : wildcardWeights.entrySet()) {
            builder.putWildcardKey(entry.getKey(), entry.getValue().doubleValue());
        }
        for (Map.Entry<String, Double> entry : tagWeights.entrySet()) {
            builder.putMatchKey(entry.getKey(), entry.getValue().doubleValue());
        }
        return builder.build();
    }

    private InventoryGroupRules buildGroupRules(InventoryGroupRules base) {
        InventoryGroupRules.Builder builder = new InventoryGroupRules.Builder();
        for (InventoryGroupRules.GroupDefinition definition : base.definitions()) {
            builder.define(definition.id(), definition.label(), definition.limit());
        }
        copyGroupMembership(base.exactMatches(), builder, RuleTarget.EXACT);
        copyGroupMembership(base.wildcardMatches(), builder, RuleTarget.WILDCARD);
        copyGroupMembership(base.dictionaryMatches(), builder, RuleTarget.MATCH);

        for (GroupOverride group : groups.values()) {
            if (group.defined) {
                builder.define(group.id, group.label, group.limit);
            }
            for (String exactKey : group.exact) {
                String[] parts = splitExactKey(exactKey);
                builder.addExact(group.id, parts[0], parseMeta(parts[1]));
            }
            for (String wildcard : group.wildcard) {
                builder.addWildcard(group.id, wildcard);
            }
            for (String tag : group.tag) {
                builder.addMatch(group.id, tag);
            }
        }
        return builder.build();
    }

    private EquipmentBonusRules buildEquipmentRules(EquipmentBonusRules base) {
        EquipmentBonusRules.Builder builder = new EquipmentBonusRules.Builder();
        for (Map.Entry<String, EquipmentBonusRules.EquipmentBonus> entry : base.exactBonuses().entrySet()) {
            builder.putExactKey(entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, EquipmentBonusRules.EquipmentBonus> entry : base.wildcardBonuses().entrySet()) {
            builder.putWildcardKey(entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, EquipmentBonusOverride> entry : equipmentExact.entrySet()) {
            builder.putExactKey(WeightResolverRules.exactKey(entry.getKey(), 0), entry.getValue().toBonus());
        }
        for (Map.Entry<String, EquipmentBonusOverride> entry : equipmentWildcard.entrySet()) {
            builder.putWildcardKey(WeightResolverRules.wildcardKey(entry.getKey()), entry.getValue().toBonus());
        }
        return builder.build();
    }

    private static void copyDoubleMap(Object2DoubleOpenHashMap<String> source, WeightResolverRules.Builder builder, RuleTarget target) {
        for (String key : source.keySet()) {
            double value = source.getDouble(key);
            switch (target) {
                case EXACT:
                    builder.putExactKey(key, value);
                    break;
                case WILDCARD:
                    builder.putWildcardKey(key, value);
                    break;
                default:
                    builder.putMatchKey(key, value);
                    break;
            }
        }
    }

    private static void copyGroupMembership(Map<String, List<String>> source, InventoryGroupRules.Builder builder, RuleTarget target) {
        for (Map.Entry<String, List<String>> entry : source.entrySet()) {
            for (String groupId : entry.getValue()) {
                switch (target) {
                    case EXACT:
                        String[] parts = splitExactKey(entry.getKey());
                        builder.addExact(groupId, parts[0], parseMeta(parts[1]));
                        break;
                    case WILDCARD:
                        builder.addWildcard(groupId, entry.getKey());
                        break;
                    default:
                        builder.addMatch(groupId, entry.getKey());
                        break;
                }
            }
        }
    }

    private GroupOverride group(String groupId) {
        String id = groupId.trim();
        GroupOverride override = groups.get(id);
        if (override == null) {
            override = new GroupOverride(id);
            groups.put(id, override);
        }
        return override;
    }

    private EquipmentBonusOverride equipmentExact(String itemId) {
        String id = itemId.trim();
        EquipmentBonusOverride override = equipmentExact.get(id);
        if (override == null) {
            override = new EquipmentBonusOverride();
            equipmentExact.put(id, override);
        }
        return override;
    }

    private static String[] splitExactKey(String exactKey) {
        int separator = exactKey.lastIndexOf('@');
        if (separator < 0) {
            return new String[] {exactKey, "0"};
        }
        return new String[] {exactKey.substring(0, separator), exactKey.substring(separator + 1)};
    }

    private static int parseMeta(String token) {
        try {
            return Integer.parseInt(token.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private enum RuleTarget {
        EXACT,
        WILDCARD,
        MATCH
    }

    private static final class GroupOverride {
        private final String id;
        private boolean defined;
        private String label;
        private int limit;
        private final List<String> exact = new ArrayList<String>();
        private final List<String> wildcard = new ArrayList<String>();
        private final List<String> tag = new ArrayList<String>();

        private GroupOverride(String id) {
            this.id = id;
            this.label = id;
        }

        private void define(String label, int limit) {
            this.defined = true;
            this.label = label == null || label.trim().isEmpty() ? id : label.trim();
            this.limit = limit;
        }
    }

    private static final class EquipmentBonusOverride {
        private double carryCapacityKg;
        private double stamina;
        private final Map<String, Integer> groupLimits = new LinkedHashMap<String, Integer>();

        private EquipmentBonusRules.EquipmentBonus toBonus() {
            return new EquipmentBonusRules.EquipmentBonus(carryCapacityKg, stamina, groupLimits);
        }
    }
}
