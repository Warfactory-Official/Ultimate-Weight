package com.wf.wfweight.v1211.compat;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Per-version facade isolating the handful of item-data operations that diverge between the 1.20.1
 * NBT model and the 1.21.1 DataComponents model.
 *
 * <p>A future refactor could give the 1.20.1 module an interface of the same shape; for now this
 * keeps the DataComponents specifics in one place without touching the working 1.20.1 build.
 */
public final class ItemNbtBridge1211 {
    private static volatile Supplier<HolderLookup.Provider> registries = () -> null;

    private ItemNbtBridge1211() {
    }

    /**
     * Installed by the loader so nested-stack deserialization (1.21.1 needs the registries to parse
     * an {@link ItemStack} from NBT). Until set, {@link #loadStack(CompoundTag)} returns empty and
     * NBT-backed nested containers simply contribute no extra weight (graceful degradation).
     */
    public static void setRegistryAccess(Supplier<HolderLookup.Provider> supplier) {
        registries = supplier == null ? () -> null : supplier;
    }

    /** Custom NBT attached to the stack - the 1.20.1 {@code stack.getTag()} analogue. Never null. */
    public static CompoundTag customData(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return new CompoundTag();
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? new CompoundTag() : data.copyTag();
    }

    /** Block-entity NBT stored on the stack - the 1.20.1 {@code BlockEntityTag} analogue. Never null. */
    public static CompoundTag blockEntityData(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return new CompoundTag();
        }
        TypedEntityData<BlockEntityType<?>> data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return data == null ? new CompoundTag() : data.copyTagWithoutId();
    }

    /**
     * Live contents stored in the modern {@code minecraft:container} component (vanilla shulker
     * boxes and anything else using {@link ItemContainerContents}). These are already deserialized
     * {@link ItemStack}s, so no registry access or NBT parsing is needed.
     */
    public static List<ItemStack> containerContents(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return List.of();
        }
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents == null) {
            return List.of();
        }
        List<ItemStack> out = new ArrayList<>();
        contents.nonEmptyItemCopyStream().forEach(out::add);
        return out;
    }

    /** Deserialize a nested stack compound - the 1.20.1 {@code ItemStack.of(tag)} analogue. */
    public static ItemStack loadStack(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return ItemStack.EMPTY;
        }
        HolderLookup.Provider provider = registries.get();
        if (provider == null) {
            return ItemStack.EMPTY;
        }
        return ItemStack.CODEC.parse(provider.createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(ItemStack.EMPTY);
    }

    /** Cache signature reflecting the stack's data components - the 1.20.1 tag-hash analogue. */
    public static int signature(ItemStack stack) {
        return stack == null || stack.isEmpty() ? 0 : stack.getComponents().hashCode();
    }

    /** A mod's data component encoded to NBT through its own codec; null when absent or unencodable. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static CompoundTag componentTag(ItemStack stack, Identifier componentId) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        DataComponentType type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(componentId);
        HolderLookup.Provider provider = registries.get();
        if (type == null || provider == null || type.codec() == null) {
            return null;
        }
        Object value = stack.get(type);
        if (value == null) {
            return null;
        }
        Object encoded = type.codec().encodeStart(provider.createSerializationContext(NbtOps.INSTANCE), value)
            .result()
            .orElse(null);
        return encoded instanceof CompoundTag tag ? tag : null;
    }
}
