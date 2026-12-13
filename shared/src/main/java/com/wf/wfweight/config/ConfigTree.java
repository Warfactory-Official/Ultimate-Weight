package com.wf.wfweight.config;

import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link WeightConfig} <-> plain {@code Map}/{@code List} tree. Text adapters (TOML, YAML) only parse/print the tree.
 * Invariant: {@code read(write(c, d), d)} equals {@code c}.
 */
public final class ConfigTree {
    private static final double EPSILON = 0.000001D;

    public enum Dialect {
        /** 1.20+: tag rules under {@code tags}; exact keys without metadata; rule tables replace defaults. */
        MODERN("tags", false),
        /** 1.12.2: oredict rules; exact keys {@code id@meta}, {@code id@*} = wildcard; rule tables merge into defaults. */
        LEGACY("oredict", true);

        private final String matchKey;
        private final boolean legacy;

        Dialect(String matchKey, boolean legacy) {
            this.matchKey = matchKey;
            this.legacy = legacy;
        }

        public WeightConfig defaults() {
            return legacy ? legacyDefaults() : WeightConfig.defaults();
        }
    }

    private interface ExactSink {
        void exact(String itemId, int metadata);

        void wildcard(String itemId);
    }

    private ConfigTree() {
    }

    public static WeightConfig read(Map<String, Object> root, Dialect dialect) {
        WeightConfig defaults = dialect.defaults();
        WeightConfig.Builder builder = new WeightConfig.Builder(defaults);
        for (ConfigSchema.Scalar scalar : ConfigSchema.scalars()) {
            scalar.set(builder, mapValue(root.get(scalar.section())).get(scalar.key()));
        }

        Map<String, Object> movement = mapValue(root.get("movement"));
        Map<String, Object> stamina = mapValue(root.get(ConfigSchema.STAMINA));
        builder.resolverRules = resolverRules(mapValue(root.get("rules")), dialect, defaults.resolverRules());
        builder.inventoryGroupRules = inventoryGroups(mapValue(root.get("groupLimits")), dialect, defaults.inventoryGroupRules());
        builder.equipmentBonusRules = equipmentBonuses(mapValue(root.get("equipmentBonuses")), dialect, defaults.equipmentBonusRules());
        builder.thresholds = thresholdRules(movement.get("thresholds"), dialect, defaults.thresholds());
        builder.staminaPenalties = penaltyRules(stamina.get("penalties"), dialect, defaults.stamina().penalties());
        return builder.build();
    }

    public static Map<String, Object> write(WeightConfig config, Dialect dialect) {
        LinkedHashMap<String, Object> root = new LinkedHashMap<String, Object>();
        for (String section : new String[] {
            ConfigSchema.PRECISION, ConfigSchema.LIMITS, "rules", "groupLimits", "equipmentBonuses", "movement",
            ConfigSchema.FALL_DAMAGE, ConfigSchema.OVERWEIGHT_DAMAGE, ConfigSchema.STAMINA
        }) {
            root.put(section, new LinkedHashMap<String, Object>());
        }
        for (ConfigSchema.Scalar scalar : ConfigSchema.scalars()) {
            section(root, scalar.section()).put(scalar.key(), scalar.get(config));
        }

        Map<String, Object> rules = section(root, "rules");
        rules.put("exact", doubleTable(config.resolverRules().exactWeights(), dialect, true));
        rules.put("wildcards", doubleTable(config.resolverRules().wildcardWeights(), dialect, false));
        rules.put(dialect.matchKey, doubleTable(config.resolverRules().matchWeights(), dialect, false));

        Map<String, Object> groups = section(root, "groupLimits");
        InventoryGroupRules groupRules = config.inventoryGroupRules();
        for (InventoryGroupRules.GroupDefinition definition : groupRules.definitions()) {
            LinkedHashMap<String, Object> group = new LinkedHashMap<String, Object>();
            group.put("label", definition.label());
            group.put("limit", Integer.valueOf(definition.limit()));
            group.put("exact", entriesForGroup(groupRules.exactMatches(), definition.id(), dialect, true));
            group.put("wildcards", entriesForGroup(groupRules.wildcardMatches(), definition.id(), dialect, false));
            group.put(dialect.matchKey, entriesForGroup(groupRules.dictionaryMatches(), definition.id(), dialect, false));
            groups.put(definition.id(), group);
        }

        Map<String, Object> bonuses = section(root, "equipmentBonuses");
        bonuses.put("exact", bonusTable(config.equipmentBonusRules().exactBonuses(), dialect, true));
        bonuses.put("wildcards", bonusTable(config.equipmentBonusRules().wildcardBonuses(), dialect, false));

        ArrayList<Map<String, Object>> thresholds = new ArrayList<Map<String, Object>>();
        for (WeightConfig.ThresholdRule threshold : config.thresholds()) {
            LinkedHashMap<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("percent", Double.valueOf(threshold.percent()));
            row.put("speedMultiplier", Double.valueOf(threshold.speedMultiplier()));
            row.put("jumpMultiplier", Double.valueOf(threshold.jumpMultiplier()));
            thresholds.add(row);
        }
        section(root, "movement").put("thresholds", thresholds);

        ArrayList<Map<String, Object>> penalties = new ArrayList<Map<String, Object>>();
        for (WeightConfig.UsagePenaltyRule penalty : config.stamina().penalties()) {
            LinkedHashMap<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("percent", Double.valueOf(penalty.percent()));
            row.put("useMultiplier", Double.valueOf(penalty.useMultiplier()));
            penalties.add(row);
        }
        section(root, ConfigSchema.STAMINA).put("penalties", penalties);
        return root;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> root, String name) {
        return (Map<String, Object>) root.get(name);
    }

    private static WeightResolverRules resolverRules(Map<String, Object> rules, Dialect dialect, WeightResolverRules fallback) {
        final WeightResolverRules.Builder builder = new WeightResolverRules.Builder();
        if (dialect.legacy) {
            Object2DoubleOpenHashMap<String> exact = fallback.exactWeights();
            for (String key : exact.keySet()) {
                builder.putExactKey(key, exact.getDouble(key));
            }
            Object2DoubleOpenHashMap<String> wildcards = fallback.wildcardWeights();
            for (String key : wildcards.keySet()) {
                builder.putWildcardKey(key, wildcards.getDouble(key));
            }
            Object2DoubleOpenHashMap<String> matches = fallback.matchWeights();
            for (String key : matches.keySet()) {
                builder.putMatchKey(key, matches.getDouble(key));
            }
        }
        for (Map.Entry<String, Object> entry : mapValue(rules.get("exact")).entrySet()) {
            final Double value = numberValue(entry.getValue());
            if (value != null) {
                decodeExact(entry.getKey(), dialect, new ExactSink() {
                    @Override
                    public void exact(String itemId, int metadata) {
                        builder.putExact(itemId, metadata, value.doubleValue());
                    }

                    @Override
                    public void wildcard(String itemId) {
                        builder.putWildcard(itemId, value.doubleValue());
                    }
                });
            }
        }
        for (Map.Entry<String, Object> entry : mapValue(rules.get("wildcards")).entrySet()) {
            Double value = numberValue(entry.getValue());
            if (value != null) {
                builder.putWildcard(entry.getKey(), value.doubleValue());
            }
        }
        for (Map.Entry<String, Object> entry : mapValue(rules.get(dialect.matchKey)).entrySet()) {
            Double value = numberValue(entry.getValue());
            if (value != null) {
                builder.putMatch(entry.getKey(), value.doubleValue());
            }
        }
        return builder.build();
    }

    private static InventoryGroupRules inventoryGroups(Map<String, Object> groups, final Dialect dialect, InventoryGroupRules fallback) {
        final InventoryGroupRules.Builder builder = new InventoryGroupRules.Builder();
        if (dialect.legacy) {
            for (InventoryGroupRules.GroupDefinition definition : fallback.definitions()) {
                builder.define(definition.id(), definition.label(), definition.limit());
            }
            for (Map.Entry<String, List<String>> entry : fallback.exactMatches().entrySet()) {
                for (String groupId : entry.getValue()) {
                    addGroupExact(builder, groupId, entry.getKey(), dialect);
                }
            }
            for (Map.Entry<String, List<String>> entry : fallback.wildcardMatches().entrySet()) {
                for (String groupId : entry.getValue()) {
                    builder.addWildcard(groupId, entry.getKey());
                }
            }
            for (Map.Entry<String, List<String>> entry : fallback.dictionaryMatches().entrySet()) {
                for (String groupId : entry.getValue()) {
                    builder.addMatch(groupId, entry.getKey());
                }
            }
        }
        for (Map.Entry<String, Object> entry : groups.entrySet()) {
            String groupId = entry.getKey();
            if (groupId == null || groupId.trim().isEmpty()) {
                continue;
            }
            Map<String, Object> group = mapValue(entry.getValue());
            Object label = group.get("label");
            Double limit = numberValue(group.get("limit"));
            builder.define(groupId, label instanceof String ? (String) label : groupId, limit == null ? 0 : limit.intValue());
            for (String exact : stringList(group.get("exact"))) {
                addGroupExact(builder, groupId, exact, dialect);
            }
            for (String wildcard : stringList(group.get("wildcards"))) {
                builder.addWildcard(groupId, wildcard);
            }
            for (String match : stringList(group.get(dialect.matchKey))) {
                builder.addMatch(groupId, match);
            }
        }
        return builder.build();
    }

    private static void addGroupExact(final InventoryGroupRules.Builder builder, final String groupId, String key, Dialect dialect) {
        decodeExact(key, dialect, new ExactSink() {
            @Override
            public void exact(String itemId, int metadata) {
                builder.addExact(groupId, itemId, metadata);
            }

            @Override
            public void wildcard(String itemId) {
                builder.addWildcard(groupId, itemId);
            }
        });
    }

    private static EquipmentBonusRules equipmentBonuses(Map<String, Object> bonuses, Dialect dialect, EquipmentBonusRules fallback) {
        EquipmentBonusRules.Builder builder = new EquipmentBonusRules.Builder();
        if (dialect.legacy) {
            for (Map.Entry<String, EquipmentBonusRules.EquipmentBonus> entry : fallback.exactBonuses().entrySet()) {
                putExactBonus(builder, entry.getKey(), entry.getValue(), dialect);
            }
            for (Map.Entry<String, EquipmentBonusRules.EquipmentBonus> entry : fallback.wildcardBonuses().entrySet()) {
                builder.putWildcardKey(entry.getKey(), entry.getValue());
            }
        }
        for (Map.Entry<String, Object> entry : mapValue(bonuses.get("exact")).entrySet()) {
            EquipmentBonusRules.EquipmentBonus bonus = equipmentBonus(mapValue(entry.getValue()));
            if (!bonus.isEmpty()) {
                putExactBonus(builder, entry.getKey(), bonus, dialect);
            }
        }
        for (Map.Entry<String, Object> entry : mapValue(bonuses.get("wildcards")).entrySet()) {
            EquipmentBonusRules.EquipmentBonus bonus = equipmentBonus(mapValue(entry.getValue()));
            if (!bonus.isEmpty()) {
                builder.putWildcard(entry.getKey(), bonus);
            }
        }
        return builder.build();
    }

    private static void putExactBonus(
        final EquipmentBonusRules.Builder builder,
        String key,
        final EquipmentBonusRules.EquipmentBonus bonus,
        Dialect dialect
    ) {
        decodeExact(key, dialect, new ExactSink() {
            @Override
            public void exact(String itemId, int metadata) {
                builder.putExact(itemId, metadata, bonus);
            }

            @Override
            public void wildcard(String itemId) {
                builder.putWildcard(itemId, bonus);
            }
        });
    }

    private static EquipmentBonusRules.EquipmentBonus equipmentBonus(Map<String, Object> source) {
        LinkedHashMap<String, Integer> groupBonuses = new LinkedHashMap<String, Integer>();
        for (Map.Entry<String, Object> entry : mapValue(source.get("groupLimits")).entrySet()) {
            Double value = numberValue(entry.getValue());
            if (value != null && Math.abs(value.doubleValue()) > EPSILON) {
                groupBonuses.put(entry.getKey(), Integer.valueOf(value.intValue()));
            }
        }
        Double carry = numberValue(source.get("carryCapacityKg"));
        Double stamina = numberValue(source.get("stamina"));
        return new EquipmentBonusRules.EquipmentBonus(
            carry == null ? 0.0D : carry.doubleValue(),
            stamina == null ? 0.0D : stamina.doubleValue(),
            groupBonuses
        );
    }

    /** MODERN: key is the item id, metadata 0. LEGACY: {@code id}, {@code id@meta}, {@code id@*}; unparsable meta dropped. */
    private static void decodeExact(String key, Dialect dialect, ExactSink sink) {
        if (key == null) {
            return;
        }
        if (!dialect.legacy) {
            sink.exact(key, 0);
            return;
        }
        String trimmed = key.trim();
        int separator = trimmed.lastIndexOf('@');
        if (separator < 0) {
            sink.exact(trimmed, 0);
            return;
        }
        String itemId = trimmed.substring(0, separator).trim();
        String metaToken = trimmed.substring(separator + 1).trim();
        if ("*".equals(metaToken)) {
            sink.wildcard(itemId);
            return;
        }
        try {
            sink.exact(itemId, Integer.parseInt(metaToken));
        } catch (NumberFormatException ignored) {
        }
    }

    /** Stored exact keys are {@code id@meta}; MODERN prints {@code id} for meta 0. */
    private static String encodeExact(String key, Dialect dialect) {
        return !dialect.legacy && key != null && key.endsWith("@0") ? key.substring(0, key.length() - 2) : key;
    }

    private static Map<String, Object> doubleTable(Object2DoubleOpenHashMap<String> source, Dialect dialect, boolean exact) {
        LinkedHashMap<String, Object> table = new LinkedHashMap<String, Object>();
        for (String key : source.keySet()) {
            table.put(exact ? encodeExact(key, dialect) : key, Double.valueOf(source.getDouble(key)));
        }
        return table;
    }

    private static Map<String, Object> bonusTable(
        Map<String, EquipmentBonusRules.EquipmentBonus> source,
        Dialect dialect,
        boolean exact
    ) {
        LinkedHashMap<String, Object> table = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, EquipmentBonusRules.EquipmentBonus> entry : source.entrySet()) {
            EquipmentBonusRules.EquipmentBonus bonus = entry.getValue();
            LinkedHashMap<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("carryCapacityKg", Double.valueOf(bonus.carryCapacityKg()));
            row.put("stamina", Double.valueOf(bonus.stamina()));
            row.put("groupLimits", new LinkedHashMap<String, Integer>(bonus.groupLimitBonuses()));
            table.put(exact ? encodeExact(entry.getKey(), dialect) : entry.getKey(), row);
        }
        return table;
    }

    private static List<String> entriesForGroup(Map<String, List<String>> entries, String groupId, Dialect dialect, boolean exact) {
        ArrayList<String> values = new ArrayList<String>();
        for (Map.Entry<String, List<String>> entry : entries.entrySet()) {
            if (entry.getValue().contains(groupId)) {
                values.add(exact ? encodeExact(entry.getKey(), dialect) : entry.getKey());
            }
        }
        return values;
    }

    /** Absent => fallback. Present but empty: MODERN keeps empty, LEGACY falls back. */
    private static List<WeightConfig.ThresholdRule> thresholdRules(Object raw, Dialect dialect, List<WeightConfig.ThresholdRule> fallback) {
        if (!(raw instanceof Iterable)) {
            return fallback;
        }
        ArrayList<WeightConfig.ThresholdRule> thresholds = new ArrayList<WeightConfig.ThresholdRule>();
        for (Object element : (Iterable<?>) raw) {
            Map<String, Object> row = mapValue(element);
            if (!row.isEmpty()) {
                thresholds.add(new WeightConfig.ThresholdRule(
                    doubleOr(row.get("percent"), 0.0D),
                    doubleOr(row.get("speedMultiplier"), 1.0D),
                    doubleOr(row.get("jumpMultiplier"), 1.0D)
                ));
            }
        }
        return thresholds.isEmpty() && dialect.legacy ? fallback : thresholds;
    }

    private static List<WeightConfig.UsagePenaltyRule> penaltyRules(Object raw, Dialect dialect, List<WeightConfig.UsagePenaltyRule> fallback) {
        if (!(raw instanceof Iterable)) {
            return fallback;
        }
        ArrayList<WeightConfig.UsagePenaltyRule> penalties = new ArrayList<WeightConfig.UsagePenaltyRule>();
        for (Object element : (Iterable<?>) raw) {
            Map<String, Object> row = mapValue(element);
            if (!row.isEmpty()) {
                penalties.add(new WeightConfig.UsagePenaltyRule(
                    doubleOr(row.get("percent"), 0.0D),
                    doubleOr(row.get("useMultiplier"), 1.0D)
                ));
            }
        }
        return penalties.isEmpty() && dialect.legacy ? fallback : penalties;
    }

    private static Map<String, Object> mapValue(Object value) {
        if (!(value instanceof Map)) {
            return Collections.emptyMap();
        }
        LinkedHashMap<String, Object> result = new LinkedHashMap<String, Object>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
            if (entry.getKey() != null) {
                result.put(entry.getKey().toString(), entry.getValue());
            }
        }
        return result;
    }

    private static Double numberValue(Object value) {
        return value instanceof Number ? Double.valueOf(((Number) value).doubleValue()) : null;
    }

    private static double doubleOr(Object value, double fallback) {
        Double number = numberValue(value);
        return number == null ? fallback : number.doubleValue();
    }

    private static List<String> stringList(Object value) {
        if (!(value instanceof Iterable)) {
            return Collections.emptyList();
        }
        ArrayList<String> result = new ArrayList<String>();
        for (Object next : (Iterable<?>) value) {
            if (next != null) {
                result.add(next.toString());
            }
        }
        return result;
    }

    private static WeightConfig legacyDefaults() {
        WeightResolverRules.Builder builder = new WeightResolverRules.Builder();
        builder.putExact("minecraft:water_bucket", 0, 4.5D);
        builder.putExact("minecraft:lava_bucket", 0, 4.8D);
        builder.putExact("minecraft:shield", 0, 5.0D);
        builder.putExact("minecraft:elytra", 0, 6.0D);
        builder.putWildcard("minecraft:shulker_box", 8.0D);
        builder.putMatch("cobblestone", 1.4D);
        builder.putMatch("stone", 1.5D);
        builder.putMatch("logWood", 2.4D);
        builder.putMatch("plankWood", 0.45D);
        builder.putMatch("stickWood", 0.08D);
        builder.putMatch("oreIron", 3.8D);
        builder.putMatch("ingotIron", 0.9D);
        builder.putMatch("ingotCopper", 0.85D);
        builder.putMatch("ingotGold", 1.3D);
        builder.putMatch("ingotSilver", 1.1D);
        builder.putMatch("gemEmerald", 0.32D);
        builder.putMatch("gemDiamond", 0.35D);
        builder.putMatch("dustRedstone", 0.05D);
        builder.putMatch("dustGlowstone", 0.07D);
        builder.putMatch("coal", 0.25D);
        builder.putMatch("paper", 0.03D);
        builder.putMatch("string", 0.02D);
        return WeightConfig.defaults(builder.build());
    }
}
