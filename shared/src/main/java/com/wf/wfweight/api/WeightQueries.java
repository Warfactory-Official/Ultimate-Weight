package com.wf.wfweight.api;

/** Read-only weight queries. Stacks and players are the loader's own types. All return 0 before the mod initialises. */
public final class WeightQueries {
    /** Implemented once per Minecraft version. */
    public interface Backend {
        /** Whole-stack weight, count included, kg. */
        double weightOf(Object stack);

        /** Total carried weight, worn slots and nested contents included, kg. */
        double totalWeightKg(Object player);

        double carryCapacityKg(Object player);
    }

    private static volatile Backend backend;

    private WeightQueries() {
    }

    public static void install(Backend impl) {
        backend = impl;
    }

    public static double weightOf(Object stack) {
        Backend b = backend;
        return b == null || stack == null ? 0.0D : b.weightOf(stack);
    }

    public static double totalWeightKg(Object player) {
        Backend b = backend;
        return b == null || player == null ? 0.0D : b.totalWeightKg(player);
    }

    public static double carryCapacityKg(Object player) {
        Backend b = backend;
        return b == null || player == null ? 0.0D : b.carryCapacityKg(player);
    }

    /** True when {@code player} carries more than their capacity. */
    public static boolean isOverEncumbered(Object player) {
        return totalWeightKg(player) > carryCapacityKg(player);
    }
}
