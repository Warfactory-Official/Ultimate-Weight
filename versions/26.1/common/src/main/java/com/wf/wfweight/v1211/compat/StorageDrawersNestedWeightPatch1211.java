package com.wf.wfweight.v1211.compat;

import com.wf.wfweight.api.CompatPlugin;
import com.wf.wfweight.api.IWeightCompatProvider;
import com.wf.wfweight.core.WeightResolutionContext;
import com.wf.wfweight.v1211.WeightViews1211;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.OptionalDouble;

/**
 * Storage Drawers nested weight. 26.x detached drawers carry {@code storagedrawers:detached_drawer_content}.
 * A drawer item keeps each slot's stored item plus a flat
 * count under a {@code tile/Drawers} structure. On 1.21.1 that root NBT lives in the
 * {@code minecraft:custom_data} component (block-entity contents fall back to
 * {@code minecraft:block_entity_data}); both are surfaced through {@link ItemNbtBridge1211}, and the
 * per-drawer {@code Item} compound is registry-deserialized the same way.
 */
@CompatPlugin(requiredMods = "storagedrawers")
@SuppressWarnings("unused")
public final class StorageDrawersNestedWeightPatch1211 implements IWeightCompatProvider {
    private static final String MOD_ID = "storagedrawers";
    private static final String TILE = "tile";
    private static final String DRAWERS = "Drawers";
    private static final String ITEM = "Item";
    private static final String COUNT = "Count";
    private static final Identifier DETACHED_CONTENTS = Identifier.fromNamespaceAndPath(MOD_ID, "detached_drawer_content");
    private static final String DETACHED_ITEM = "item";
    private static final String DETACHED_COUNT = "itemCount";
    private static final double EPSILON = 0.000001D;

    @Override
    public OptionalDouble getUnitWeight(Object rawStack) {
        if (!(rawStack instanceof ItemStack stack) || stack.isEmpty()) {
            return OptionalDouble.empty();
        }

        int depth = WeightResolutionContext.currentDepth();
        if (depth >= WeightViews1211.maxNestedDepth()) {
            return OptionalDouble.empty();
        }

        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemId == null || !itemId.toString().startsWith(MOD_ID + ":")) {
            return OptionalDouble.empty();
        }

        OptionalDouble detached = detachedDrawerWeight(stack, depth);
        if (detached.isPresent()) {
            return detached;
        }

        CompoundTag tile = tileTag(stack);
        if (tile == null || !tile.contains(DRAWERS)) {
            return OptionalDouble.empty();
        }

        double total = 0.0D;
        ListTag drawers = tile.getListOrEmpty(DRAWERS);
        for (int index = 0; index < drawers.size(); index++) {
            CompoundTag drawer = drawers.getCompoundOrEmpty(index);
            if (!drawer.contains(ITEM)) {
                continue;
            }

            int storedCount = drawer.getIntOr(COUNT, 0);
            if (storedCount <= 0) {
                continue;
            }

            ItemStack nested = ItemNbtBridge1211.loadStack(drawer.getCompoundOrEmpty(ITEM));
            if (nested.isEmpty()) {
                continue;
            }

            int nestedCount = Math.max(1, nested.getCount());
            double perStackWeight = WeightViews1211.stackWeight(nested, depth + 1);
            double perItemWeight = perStackWeight / nestedCount;
            if (perItemWeight > EPSILON) {
                total += perItemWeight * storedCount;
            }
        }

        return total > EPSILON
            ? OptionalDouble.of(WeightViews1211.configuredWeightOf(stack, depth) + total)
            : OptionalDouble.empty();
    }

    private static OptionalDouble detachedDrawerWeight(ItemStack stack, int depth) {
        CompoundTag contents = ItemNbtBridge1211.componentTag(stack, DETACHED_CONTENTS);
        if (contents == null) {
            return OptionalDouble.empty();
        }
        int storedCount = contents.getIntOr(DETACHED_COUNT, 0);
        ItemStack nested = ItemNbtBridge1211.loadStack(contents.getCompoundOrEmpty(DETACHED_ITEM));
        if (storedCount <= 0 || nested.isEmpty()) {
            return OptionalDouble.empty();
        }
        double perItemWeight = WeightViews1211.stackWeight(nested, depth + 1) / Math.max(1, nested.getCount());
        double total = perItemWeight * storedCount;
        return total > EPSILON
            ? OptionalDouble.of(WeightViews1211.configuredWeightOf(stack, depth) + total)
            : OptionalDouble.empty();
    }

    private static CompoundTag tileTag(ItemStack stack) {
        CompoundTag custom = ItemNbtBridge1211.customData(stack);
        if (custom.contains(TILE)) {
            return custom.getCompoundOrEmpty(TILE);
        }
        CompoundTag blockEntity = ItemNbtBridge1211.blockEntityData(stack);
        if (blockEntity.contains(TILE)) {
            return blockEntity.getCompoundOrEmpty(TILE);
        }
        // Some block items store the drawer slots directly under block_entity_data.
        return blockEntity.contains(DRAWERS) ? blockEntity : null;
    }

    @Override
    public int getPriority() {
        return 250;
    }
}
