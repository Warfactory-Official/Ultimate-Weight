package com.wf.wfweight.v1211.compat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.entity.LivingEntity;

/**
 * Backpack integration for every 1.21.1 loader, fully decoupled from the backpack mods: Sophisticated Backpacks is
 * detected by registry id; Traveler's Backpack, Curios and the loader's item handler ({@code getSlots}/
 * {@code getStackInSlot}, same names on NeoForge and Forge) are reached through reflection. Absent mod => inert.
 *
 * <p>Two things are contributed to the shared {@code WeightViews1211}:
 * <ul>
 *   <li>{@link #collectWorn(Player, List)} - a worn-item source so backpacks worn in Curios slots
 *       and a Traveler's Backpack worn in its native handler are counted (the vanilla
 *       items/armor/offhand inventory does not include them).</li>
 *   <li>{@link #isBackpack(ItemStack)} - marks backpacks as dynamic containers so their weight is
 *       not frozen by the component cache and an inventory-slot delta is not trusted for them.</li>
 * </ul>
 *
 * <p>Stored contents: resolved by the loader's nested weight provider through the item-handler capability.
 */
public final class BackpackSupport1211 {
    private static final String SOPHISTICATED_NAMESPACE = "sophisticatedbackpacks";
    private static final String CURIOS_API_CLASS = "top.theillusivec4.curios.api.CuriosApi";
    private static final String TB_CAPABILITY_UTILS_CLASS = "com.tiviacz.travelersbackpack.capability.CapabilityUtils";
    private static final String[] ITEM_HANDLER_CLASSES = {
        "net.neoforged.neoforge.items.IItemHandler",
        "net.minecraftforge.items.IItemHandler"
    };
    private static final String TB_ITEM_CLASS = "com.tiviacz.travelersbackpack.items.TravelersBackpackItem";

    private static volatile boolean curiosResolved;
    private static Method curiosGetInventory;
    private static Method curiosGetEquipped;

    private static volatile boolean itemHandlerResolved;
    private static Class<?> itemHandlerClass;
    private static Method itemHandlerGetSlots;
    private static Method itemHandlerGetStackInSlot;

    private static volatile boolean tbWornResolved;
    private static Method tbGetWearingBackpack;

    private static volatile boolean tbItemResolved;
    private static Class<?> tbItemClass;

    private BackpackSupport1211() {
    }

    public static boolean isBackpack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return isSophisticatedBackpack(stack) || isTravelersBackpack(stack);
    }

    private static boolean isSophisticatedBackpack(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null
            && SOPHISTICATED_NAMESPACE.equals(id.getNamespace())
            && id.getPath().endsWith("backpack");
    }

    private static boolean isTravelersBackpack(ItemStack stack) {
        Class<?> itemClass = travelersBackpackItemClass();
        return itemClass != null && itemClass.isInstance(stack.getItem());
    }

    /** Worn-item source: every equipped curio plus a natively-worn Traveler's Backpack. */
    public static void collectWorn(Player player, List<ItemStack> out) {
        if (player == null) {
            return;
        }
        collectCurios(player, out);
        collectTravelersBackpack(player, out);
    }

    private static void collectCurios(Player player, List<ItemStack> out) {
        Method getInventory = curiosGetInventory();
        if (getInventory == null) {
            return;
        }
        try {
            Object handlerHolder = unwrap(getInventory.invoke(null, player));
            if (handlerHolder == null) {
                return;
            }
            Method getEquipped = curiosGetEquipped(handlerHolder);
            if (getEquipped == null) {
                return;
            }
            Object equipped = getEquipped.invoke(handlerHolder);
            Class<?> itemHandler = itemHandlerClass();
            if (itemHandler == null || !itemHandler.isInstance(equipped)) {
                return;
            }
            int slots = ((Integer) itemHandlerGetSlots.invoke(equipped)).intValue();
            for (int slot = 0; slot < slots; slot++) {
                Object stack = itemHandlerGetStackInSlot.invoke(equipped, Integer.valueOf(slot));
                if (stack instanceof ItemStack itemStack && !itemStack.isEmpty()) {
                    out.add(itemStack);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void collectTravelersBackpack(Player player, List<ItemStack> out) {
        Method getWorn = travelersGetWearingBackpack();
        if (getWorn == null) {
            return;
        }
        try {
            Object raw = getWorn.invoke(null, player);
            if (!(raw instanceof ItemStack worn) || worn.isEmpty()) {
                return;
            }
            // In Curios mode the worn backpack is already enumerated above; avoid double-counting.
            for (ItemStack existing : out) {
                if (existing == worn) {
                    return;
                }
            }
            out.add(worn);
        } catch (Throwable ignored) {
        }
    }

    /** Curios: NeoForge => {@link Optional}, Forge => LazyOptional. */
    private static Object unwrap(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Optional<?> optional) {
            return optional.orElse(null);
        }
        try {
            Method resolve = value.getClass().getMethod("resolve");
            Object resolved = resolve.invoke(value);
            return resolved instanceof Optional<?> optional ? optional.orElse(null) : resolved;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method curiosGetInventory() {
        if (curiosResolved) {
            return curiosGetInventory;
        }
        synchronized (BackpackSupport1211.class) {
            if (!curiosResolved) {
                try {
                    Class<?> api = Class.forName(CURIOS_API_CLASS);
                    curiosGetInventory = api.getMethod("getCuriosInventory", LivingEntity.class);
                } catch (Throwable ignored) {
                    curiosGetInventory = null;
                }
                curiosResolved = true;
            }
        }
        return curiosGetInventory;
    }

    private static Method curiosGetEquipped(Object handler) {
        Method cached = curiosGetEquipped;
        if (cached != null) {
            return cached;
        }
        try {
            cached = handler.getClass().getMethod("getEquippedCurios");
            curiosGetEquipped = cached;
        } catch (Throwable ignored) {
            return null;
        }
        return cached;
    }

    /** The present loader's {@code IItemHandler}; interface methods => no access check on private implementations. */
    private static Class<?> itemHandlerClass() {
        if (itemHandlerResolved) {
            return itemHandlerClass;
        }
        synchronized (BackpackSupport1211.class) {
            if (!itemHandlerResolved) {
                for (String name : ITEM_HANDLER_CLASSES) {
                    try {
                        Class<?> candidate = Class.forName(name);
                        itemHandlerGetSlots = candidate.getMethod("getSlots");
                        itemHandlerGetStackInSlot = candidate.getMethod("getStackInSlot", int.class);
                        itemHandlerClass = candidate;
                        break;
                    } catch (Throwable ignored) {
                    }
                }
                itemHandlerResolved = true;
            }
        }
        return itemHandlerClass;
    }

    private static Method travelersGetWearingBackpack() {
        if (tbWornResolved) {
            return tbGetWearingBackpack;
        }
        synchronized (BackpackSupport1211.class) {
            if (!tbWornResolved) {
                try {
                    Class<?> utils = Class.forName(TB_CAPABILITY_UTILS_CLASS);
                    tbGetWearingBackpack = utils.getMethod("getWearingBackpack", Player.class);
                } catch (Throwable ignored) {
                    tbGetWearingBackpack = null;
                }
                tbWornResolved = true;
            }
        }
        return tbGetWearingBackpack;
    }

    private static Class<?> travelersBackpackItemClass() {
        if (tbItemResolved) {
            return tbItemClass;
        }
        synchronized (BackpackSupport1211.class) {
            if (!tbItemResolved) {
                try {
                    tbItemClass = Class.forName(TB_ITEM_CLASS);
                } catch (Throwable ignored) {
                    tbItemClass = null;
                }
                tbItemResolved = true;
            }
        }
        return tbItemClass;
    }
}
