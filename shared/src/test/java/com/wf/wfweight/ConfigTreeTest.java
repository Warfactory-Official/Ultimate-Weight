package com.wf.wfweight;

import com.wf.wfweight.config.ConfigSchema;
import com.wf.wfweight.config.ConfigTree;
import com.wf.wfweight.config.EquipmentBonusRules;
import com.wf.wfweight.config.InventoryGroupRules;
import com.wf.wfweight.config.ScriptConfigOverrides;
import com.wf.wfweight.config.TomlConfigLoader;
import com.wf.wfweight.config.WeightConfig;
import com.wf.wfweight.config.WeightResolverRules;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigTreeTest {
    private final TomlConfigLoader toml = new TomlConfigLoader();

    @Test
    void bundledTomlSurvivesServerToClientSync() {
        WeightConfig bundled = toml.loadBundled();
        WeightConfig synced = toml.load(toml.write(bundled));
        assertEquals(tree(bundled, ConfigTree.Dialect.MODERN), tree(synced, ConfigTree.Dialect.MODERN));
        assertFalse(bundled.resolverRules().exactWeights().isEmpty() && bundled.resolverRules().matchWeights().isEmpty());
    }

    @Test
    void modernRulesRoundTripThroughToml() {
        WeightConfig config = withRules(
            WeightConfig.defaults(),
            new WeightResolverRules.Builder()
                .putExact("minecraft:shield", 0, 5.0D)
                .putWildcard("minecraft:shulker_box", 8.0D)
                .putMatch("c:ingots", 0.9D)
                .build(),
            new InventoryGroupRules.Builder()
                .define("launchers", "Launchers", 1)
                .addExact("launchers", "mod:rpg", 0)
                .addWildcard("launchers", "mod:at4")
                .addMatch("launchers", "mod:launchers")
                .build(),
            new EquipmentBonusRules.Builder()
                .putExact("mod:vest", 0, new EquipmentBonusRules.EquipmentBonus(15.0D, 10.0D, Collections.singletonMap("launchers", 1)))
                .putWildcard("mod:pack", new EquipmentBonusRules.EquipmentBonus(30.0D, 0.0D, Collections.<String, Integer>emptyMap()))
                .build()
        );
        WeightConfig synced = toml.load(toml.write(config));
        assertEquals(tree(config, ConfigTree.Dialect.MODERN), tree(synced, ConfigTree.Dialect.MODERN));
        assertEquals(5.0D, synced.resolverRules().exactWeights().getDouble("minecraft:shield@0"));
        assertEquals(1, synced.equipmentBonusRules().exactBonuses().get("mod:vest@0").groupLimitBonuses().get("launchers").intValue());
    }

    @Test
    void legacyMetadataKeysRoundTrip() {
        Map<String, Object> rules = new LinkedHashMap<String, Object>();
        Map<String, Object> exact = new LinkedHashMap<String, Object>();
        exact.put("minecraft:wool@3", Double.valueOf(0.2D));
        exact.put("minecraft:log@*", Double.valueOf(2.0D));
        rules.put("exact", exact);
        rules.put("oredict", Collections.singletonMap("ingotTin", Double.valueOf(0.7D)));
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("rules", rules);

        WeightConfig config = ConfigTree.read(root, ConfigTree.Dialect.LEGACY);
        assertEquals(0.2D, config.resolverRules().exactWeights().getDouble("minecraft:wool@3"));
        assertEquals(2.0D, config.resolverRules().wildcardWeights().getDouble("minecraft:log"));
        assertEquals(0.7D, config.resolverRules().matchWeights().getDouble("ingottin"));
        assertTrue(config.resolverRules().matchWeights().containsKey("cobblestone"), "legacy merges into defaults");

        Map<String, Object> written = tree(config, ConfigTree.Dialect.LEGACY);
        assertEquals(written, tree(ConfigTree.read(written, ConfigTree.Dialect.LEGACY), ConfigTree.Dialect.LEGACY));
    }

    @Test
    void emptyThresholdListKeepsModernButFallsBackLegacy() {
        Map<String, Object> root = Collections.<String, Object>singletonMap(
            "movement",
            Collections.singletonMap("thresholds", Collections.emptyList())
        );
        assertTrue(ConfigTree.read(root, ConfigTree.Dialect.MODERN).thresholds().isEmpty());
        assertFalse(ConfigTree.read(root, ConfigTree.Dialect.LEGACY).thresholds().isEmpty());
    }

    @Test
    void everySchemaScalarReadsBackWhatWasWritten() {
        for (ConfigSchema.Scalar scalar : ConfigSchema.scalars()) {
            Map<String, Object> root = tree(WeightConfig.defaults(), ConfigTree.Dialect.MODERN);
            Object changed = changedValue(scalar, section(root, scalar.section()).get(scalar.key()));
            section(root, scalar.section()).put(scalar.key(), changed);
            Map<String, Object> read = tree(ConfigTree.read(root, ConfigTree.Dialect.MODERN), ConfigTree.Dialect.MODERN);
            assertEquals(changed, section(read, scalar.section()).get(scalar.key()), scalar.section() + "." + scalar.key());
        }
    }

    @Test
    void everySchemaScalarIsScriptable() {
        for (ConfigSchema.Scalar scalar : ConfigSchema.scalars()) {
            Object base = section(tree(WeightConfig.defaults(), ConfigTree.Dialect.MODERN), scalar.section()).get(scalar.key());
            Object changed = changedValue(scalar, base);
            ScriptConfigOverrides overrides = new ScriptConfigOverrides();
            overrides.set(scalar, changed);
            Map<String, Object> applied = tree(overrides.applyTo(WeightConfig.defaults()), ConfigTree.Dialect.MODERN);
            assertEquals(changed, section(applied, scalar.section()).get(scalar.key()), scalar.section() + "." + scalar.key());
        }
    }

    private static Object changedValue(ConfigSchema.Scalar scalar, Object current) {
        switch (scalar.kind()) {
            case BOOLEAN:
                return Boolean.valueOf(!((Boolean) current).booleanValue());
            case INT:
                return Integer.valueOf(((Integer) current).intValue() + 3);
            case LONG:
                return Long.valueOf(((Long) current).longValue() + 7L);
            default:
                return Double.valueOf(((Double) current).doubleValue() + 0.125D);
        }
    }

    private static WeightConfig withRules(
        WeightConfig base,
        WeightResolverRules resolverRules,
        InventoryGroupRules groups,
        EquipmentBonusRules bonuses
    ) {
        return new WeightConfig(
            base.precision(), base.enableFailsafeFullScan(), base.fullScanIntervalTicks(), base.defaultCarryCapacityKg(),
            base.hardLockWeightKg(), resolverRules, groups, bonuses, Collections.<WeightConfig.ThresholdRule>emptyList(),
            base.fallDamage(), base.overweightDamage(), base.stamina()
        );
    }

    private static Map<String, Object> tree(WeightConfig config, ConfigTree.Dialect dialect) {
        return ConfigTree.write(config, dialect);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> root, String name) {
        return (Map<String, Object>) root.get(name);
    }
}
