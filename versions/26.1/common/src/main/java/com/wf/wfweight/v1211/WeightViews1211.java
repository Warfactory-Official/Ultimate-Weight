package com.wf.wfweight.v1211;

import com.wf.wfweight.UltimateWeightCommon;
import com.wf.wfweight.api.WeightDataView;
import com.wf.wfweight.api.WeightItemView;
import com.wf.wfweight.api.WeightPlayerView;
import com.wf.wfweight.api.WeightQueries;
import com.wf.wfweight.api.WeightStackView;
import com.wf.wfweight.v1211.compat.ItemNbtBridge1211;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

public final class WeightViews1211 {
    private static final int MAX_NESTED_DEPTH = 4;
    private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    /**
     * Extra worn-item sources contributed by the loader layer (e.g. Curios slots and a Traveler's
     * Backpack worn in its own capability) - things that are not part of the vanilla
     * items/armor/offhand inventory but still need their weight counted. Registered once at startup.
     */
    private static final List<InventorySource> INVENTORY_SOURCES = new CopyOnWriteArrayList<>();

    /**
     * Identifies stacks whose contents are dynamic / capability- or savedata-backed (backpacks), so
     * their weight cannot be cached by the item component hash and a single-slot delta cannot be
     * trusted. Set once by the loader layer; defaults to "never".
     */
    private static volatile Predicate<ItemStack> dynamicContainer = stack -> false;

    private WeightViews1211() {
    }

    public static void registerInventorySource(InventorySource source) {
        if (source != null) {
            INVENTORY_SOURCES.add(source);
        }
    }

    public static void setDynamicContainerPredicate(Predicate<ItemStack> predicate) {
        dynamicContainer = predicate == null ? stack -> false : predicate;
    }

    public static boolean isDynamicContainer(ItemStack stack) {
        return stack != null && !stack.isEmpty() && dynamicContainer.test(stack);
    }

    @FunctionalInterface
    public interface InventorySource {
        void collect(Player player, List<ItemStack> out);
    }

    private static void collectExtraWorn(Player player, List<ItemStack> out) {
        if (INVENTORY_SOURCES.isEmpty()) {
            return;
        }
        for (InventorySource source : INVENTORY_SOURCES) {
            try {
                source.collect(player, out);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void install() {
        WeightQueries.install(new WeightQueries.Backend() {
            @Override
            public double weightOf(Object stack) {
                return WeightViews1211.weightOf((ItemStack) stack);
            }

            @Override
            public double totalWeightKg(Object player) {
                return totalWeight((Player) player);
            }

            @Override
            public double carryCapacityKg(Object player) {
                return player((Player) player).carryCapacityKg();
            }
        });
    }

    public static WeightPlayerView player(Player player) {
        return new PlayerView(player);
    }

    public static WeightStackView stack(ItemStack stack) {
        return new StackView(stack, 0);
    }

    public static double totalWeight(Player player) {
        return UltimateWeightCommon.bootstrap().inventoryCalculator().calculateTotalWeightKg(player(player).inventory());
    }

    public static double weightOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0.0D;
        }
        return stackWeight(stack, 0);
    }

    public static double stackWeight(ItemStack stack, int depth) {
        if (stack == null || stack.isEmpty()) {
            return 0.0D;
        }
        return effectiveSingleWeight(stack, depth) * stack.getCount();
    }

    public static double configuredWeightOf(ItemStack stack, int depth) {
        if (stack == null || stack.isEmpty()) {
            return 0.0D;
        }
        return UltimateWeightCommon.bootstrap().resolver().resolveConfigured(new BaseStackView(stack, depth)).singleItemWeightKg();
    }

    public static int maxNestedDepth() {
        return MAX_NESTED_DEPTH;
    }

    static double effectiveSingleWeight(ItemStack stack, int depth) {
        if (stack == null || stack.isEmpty()) {
            return 0.0D;
        }
        return UltimateWeightCommon.bootstrap().resolver().resolve(new StackView(stack, depth)).singleItemWeightKg();
    }

    private record PlayerView(Player player) implements WeightPlayerView {

        @Override
        public Object handle() {
            return player;
        }

        @Override
            public String playerId() {
                return player.getStringUUID();
            }

            @Override
            public Iterable<? extends WeightStackView> inventory() {
                Inventory inventory = player.getInventory();
                ArrayList<WeightStackView> views = new ArrayList<>(
                        inventory.getNonEquipmentItems().size() + ARMOR_SLOTS.length + 1
                );
                addStacks(views, inventory.getNonEquipmentItems());
                addStacks(views, armorStacks(player));
                addStacks(views, List.of(player.getItemBySlot(EquipmentSlot.OFFHAND)));
                addExtraWorn(views);
                return views;
            }

            @Override
            public Iterable<? extends WeightStackView> equipped() {
                ArrayList<WeightStackView> equipped = new ArrayList<>(ARMOR_SLOTS.length);
                addStacks(equipped, armorStacks(player));
                addExtraWorn(equipped);
                return equipped;
            }

            private void addExtraWorn(List<WeightStackView> target) {
                if (INVENTORY_SOURCES.isEmpty()) {
                    return;
                }
                ArrayList<ItemStack> extras = new ArrayList<>();
                collectExtraWorn(player, extras);
                addStacks(target, extras);
            }

            @Override
            public double carryCapacityKg() {
                return UltimateWeightCommon.bootstrap().constraintEvaluator().resolveCarryCapacityKg(this, player);
            }

            private static List<ItemStack> armorStacks(Player player) {
                ArrayList<ItemStack> armor = new ArrayList<>(ARMOR_SLOTS.length);
                for (EquipmentSlot slot : ARMOR_SLOTS) {
                    armor.add(player.getItemBySlot(slot));
                }
                return armor;
            }

            private static void addStacks(List<WeightStackView> target, List<ItemStack> source) {
                for (ItemStack stack : source) {
                    if (!stack.isEmpty()) {
                        target.add(new StackView(stack, 0));
                    }
                }
            }
        }

    private static final class StackView implements WeightStackView {
        private final ItemStack stack;
        private final ItemView item;
        private final DataView data;
        private final int depth;

        private StackView(ItemStack stack, int depth) {
            this.stack = stack;
            this.item = new ItemView(stack);
            this.data = new DataView(stack);
            this.depth = depth;
        }

        @Override
        public WeightItemView item() {
            return item;
        }

        @Override
        public int count() {
            return stack.getCount();
        }

        @Override
        public int resolutionDepth() {
            return depth;
        }

        @Override
        public String complexCacheKey() {
            // Backpack contents live in a capability / world SavedData, not in the item components, so
            // the component-hash cache key would never change when the contents do and the cached
            // weight would freeze. Returning null bypasses the cache so live contents are re-read.
            if (isDynamicContainer(stack)) {
                return null;
            }
            return complexKey(stack, depth);
        }

        @Override
        public Object unwrap() {
            return stack;
        }

        @Override
        public WeightDataView data() {
            return data;
        }
    }

    private static final class ItemView implements WeightItemView {
        private final String itemId;
        private final Collection<String> matchKeys;

        private ItemView(ItemStack stack) {
            this.itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            this.matchKeys = buildMatchKeys(stack);
        }

        @Override
        public String itemId() {
            return itemId;
        }

        @Override
        public Collection<String> matchKeys() {
            return matchKeys;
        }

        private static Collection<String> buildMatchKeys(ItemStack stack) {
            Set<String> keys = new LinkedHashSet<>();
            stack.typeHolder().tags().map(TagKey::location).forEach((location) -> keys.add(location.toString()));
            return keys;
        }
    }

    private record DataView(ItemStack stack) implements WeightDataView {

        @Override
            public Double getDouble(String key) {
                CompoundTag tag = ItemNbtBridge1211.customData(stack);
                Tag value = tag.get(key);
                return value == null ? null : value.asDouble().orElse(null);
            }
        }

    private static final class BaseStackView implements WeightStackView {
        private final ItemView item;
        private final int depth;

        private BaseStackView(ItemStack stack, int depth) {
            this.item = new ItemView(stack);
            this.depth = depth;
        }

        @Override
        public WeightItemView item() {
            return item;
        }

        @Override
        public int count() {
            return 1;
        }

        @Override
        public int resolutionDepth() {
            return depth;
        }
    }

    private static String complexKey(ItemStack stack, int depth) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()) + "|" + depth + "|" + ItemNbtBridge1211.signature(stack);
    }
}
