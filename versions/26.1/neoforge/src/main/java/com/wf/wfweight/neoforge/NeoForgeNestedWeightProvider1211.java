package com.wf.wfweight.neoforge;

import com.wf.wfweight.api.CompatPlugin;
import com.wf.wfweight.api.IWeightCompatProvider;
import com.wf.wfweight.core.WeightResolutionContext;
import com.wf.wfweight.v1211.WeightViews1211;
import com.wf.wfweight.v1211.compat.ItemNbtBridge1211;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.item.ItemResource;

import java.util.OptionalDouble;

/**
 * NeoForge nested-container weight. Reads, in order: the standard item-handler capability (live
 * stacks - covers backpacks and most mod containers), the modern {@code minecraft:container}
 * component (vanilla shulker boxes), then the legacy {@code BlockEntityTag.Items} NBT list. The
 * latter two are surfaced through {@link ItemNbtBridge1211}; only the legacy NBT path needs registry
 * access for deserialization.
 */
@CompatPlugin
@SuppressWarnings("unused")
public final class NeoForgeNestedWeightProvider1211 implements IWeightCompatProvider {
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

        double total = 0.0D;

        ResourceHandler<ItemResource> handler = stack.getCapability(Capabilities.Item.ITEM, ItemAccess.forStack(stack));
        if (handler != null) {
            for (int slot = 0; slot < handler.size(); slot++) {
                ItemStack nested = handler.getResource(slot).toStack(handler.getAmountAsInt(slot));
                if (!nested.isEmpty() && nested != stack) {
                    total += WeightViews1211.stackWeight(nested, depth + 1);
                }
            }
            if (total > EPSILON) {
                return OptionalDouble.of(WeightViews1211.configuredWeightOf(stack, depth) + total);
            }
        }

        for (ItemStack nested : ItemNbtBridge1211.containerContents(stack)) {
            if (!nested.isEmpty() && nested != stack) {
                total += WeightViews1211.stackWeight(nested, depth + 1);
            }
        }

        CompoundTag blockEntityTag = ItemNbtBridge1211.blockEntityData(stack);
        {
            ListTag items = blockEntityTag.getListOrEmpty("Items");
            for (int index = 0; index < items.size(); index++) {
                ItemStack nested = ItemNbtBridge1211.loadStack(items.getCompoundOrEmpty(index));
                if (!nested.isEmpty()) {
                    total += WeightViews1211.stackWeight(nested, depth + 1);
                }
            }
        }

        return total > EPSILON
            ? OptionalDouble.of(WeightViews1211.configuredWeightOf(stack, depth) + total)
            : OptionalDouble.empty();
    }

    @Override
    public int getPriority() {
        return 100;
    }
}
