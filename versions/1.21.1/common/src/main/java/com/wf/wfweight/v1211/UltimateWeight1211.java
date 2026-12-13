package com.wf.wfweight.v1211;

import com.wf.wfweight.api.StaminaModifiers;
import com.wf.wfweight.api.WeightPlayerView;
import com.wf.wfweight.UltimateWeightCommon;
import com.wf.wfweight.config.EquipmentBonusRules;
import com.wf.wfweight.config.InventoryGroupRules;
import com.wf.wfweight.config.WeightConfig;
import com.wf.wfweight.core.*;
import com.wf.wfweight.network.ConfigFragment;
import com.wf.wfweight.runtime.UltimateWeightServices;
import com.wf.wfweight.v1211.client.UltimateWeightClientState1211;
import com.wf.wfweight.v1211.network.ConfigFragmentPacket1211;
import com.wf.wfweight.v1211.network.StaminaUpdatePacket1211;
import com.wf.wfweight.v1211.network.WeightUpdatePacket1211;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.*;

public final class UltimateWeight1211 {
    private static final ResourceLocation SPEED_MODIFIER_ID =
        ResourceLocation.fromNamespaceAndPath(UltimateWeightCommon.MOD_ID, "move_speed");
    private static final double EPSILON = 0.000001D;

    public static final ResourceLocation CONFIG_FRAGMENT_ID = ResourceLocation.fromNamespaceAndPath(
        UltimateWeightCommon.MOD_ID,
        "config_fragment"
    );
    public static final ResourceLocation WEIGHT_UPDATE_ID = ResourceLocation.fromNamespaceAndPath(
        UltimateWeightCommon.MOD_ID,
        "weight_update"
    );
    public static final ResourceLocation STAMINA_UPDATE_ID = ResourceLocation.fromNamespaceAndPath(
        UltimateWeightCommon.MOD_ID,
        "stamina_update"
    );

    public static final ResourceKey<DamageType> OVERWEIGHT_DAMAGE_TYPE = ResourceKey.create(
        Registries.DAMAGE_TYPE,
        ResourceLocation.fromNamespaceAndPath(UltimateWeightCommon.MOD_ID, "overweight")
    );

    private static final WeightSessions SESSIONS = new WeightSessions();
    private static volatile WeightSyncTransport1211 transport = WeightSyncTransport1211.NOOP;
    private static volatile PlayerStateListener stateListener = PlayerStateListener.NOOP;

    private UltimateWeight1211() {
    }

    public static synchronized void setTransport(WeightSyncTransport1211 value) {
        transport = value == null ? WeightSyncTransport1211.NOOP : value;
    }

    public static synchronized void setStateListener(PlayerStateListener listener) {
        stateListener = listener == null ? PlayerStateListener.NOOP : listener;
    }

    /** Main thread, start of every server tick, before any {@link #onPlayerTick}. */
    public static void onServerTickStart() {
        SESSIONS.tickStart();
    }

    /** Owner thread of {@code player}, once per tick. */
    public static void onPlayerTick(ServerPlayer player) {
        session(player).tick(new Port(player));
    }

    /** Login, respawn, dimension change. */
    public static void onPlayerJoin(ServerPlayer player) {
        sendConfig(player);
        session(player).join(new Port(player));
    }

    public static void onPlayerLeave(ServerPlayer player) {
        SESSIONS.remove(player.getStringUUID());
        stateListener.onPlayerLeave(player);
    }

    public static void onPlayerClone(Player original, Player clone) {
        stateListener.onClone(original, clone);
    }

    /** Backpack contents changed outside a slot edit (e.g. upgrade auto-insert, GUI closed). Next tick rescans; never polls. */
    public static void onBackpackContentsChanged() {
        SESSIONS.markAllDirty();
    }

    public static Component pickupBlockMessage(ServerPlayer player, ItemStack stack) {
        if (isEffectImmune(player)) {
            return null;
        }
        InventoryConstraintEvaluator.GroupLimitViolation violation = UltimateWeightCommon.bootstrap().constraintEvaluator().findAddedStackViolation(
            WeightViews1211.player(player),
            WeightViews1211.stack(stack)
        );
        if (violation != null) {
            return Component.translatable(
                "message.wfweight.group_limit_pickup_blocked",
                violation.label(),
                Integer.valueOf(violation.limit())
            );
        }
        return session(player).canAccept(new Port(player), WeightViews1211.weightOf(stack))
            ? null
            : Component.translatable("message.wfweight.pickup_blocked");
    }

    public static boolean shouldRejectPickup(ServerPlayer player, ItemStack stack) {
        Component message = pickupBlockMessage(player, stack);
        return message != null;
    }

    public static boolean isTransferAllowedClient(Player player, int slotId, ClickType clickType, int dragType) {
        if (player == null || slotId < 0 || player.containerMenu == null) {
            return true;
        }
        if (slotId >= player.containerMenu.slots.size()) {
            return true;
        }

        return isTransferAllowed(player, player.containerMenu.slots.get(slotId), clickType, dragType);
    }

    public static boolean isTransferAllowed(Player player, Slot slot, ClickType clickType, int dragType) {
        if (player == null || isEffectImmune(player) || slot == null) {
            return true;
        }

        // Sophisticated Backpacks "click to stash" routes an item INTO the backpack via
        // overrideStackedOnOther/overrideOtherStackedOnMe instead of a normal slot move, so the
        // predictive swap model below cannot describe it (and would wrongly block or mis-price it).
        // Allow the click and let the authoritative post-click rescan account for the new weight.
        if (WeightViews1211.isDynamicContainer(slot.getItem())
            || WeightViews1211.isDynamicContainer(carriedStack(player))) {
            return true;
        }

        ItemStack removedStack = removedStack(player, slot, clickType, dragType);
        ItemStack addedStack = addedStack(player, slot, clickType, dragType);
        InventoryConstraintEvaluator.GroupLimitViolation violation =
            UltimateWeightCommon.bootstrap().constraintEvaluator().findDeltaViolation(
                WeightViews1211.player(player),
                removedStack.isEmpty() ? null : WeightViews1211.stack(removedStack),
                addedStack.isEmpty() ? null : WeightViews1211.stack(addedStack)
            );
        if (violation != null) {
            player.displayClientMessage(
                Component.translatable(
                    "message.wfweight.group_limit_transfer_blocked",
                    violation.label(),
                    Integer.valueOf(violation.limit())
                ),
                true
            );
            return false;
        }

        boolean allowed = UltimateWeightCommon.bootstrap().playerWeightTracker().canAccept(
            currentWeightKg(player),
            additionalWeightKg(player, slot, clickType, dragType)
        );
        if (!allowed) {
            player.displayClientMessage(Component.translatable("message.wfweight.transfer_blocked"), true);
        }
        return allowed;
    }

    public static synchronized void onClientInventoryDelta(
        Player player,
        int slotIndex,
        ItemStack oldStack,
        ItemStack newStack
    ) {
        if (player == null || !player.level().isClientSide() || !player.isLocalPlayer() || sameStack(oldStack, newStack)) {
            return;
        }

        // A backpack moving in/out of the inventory only shows half of the move here (its worn
        // counterpart lives in a capability/Curios slot), and its weight is dynamic - so do not
        // predict client-side; let the authoritative server weight update drive it. Likewise, while a
        // non-inventory container (e.g. a backpack GUI) is open, an item leaving a player slot may be
        // moving into storage the client cannot see: predicting it would drop the HUD weight, and the
        // server's net-zero result sends no correction packet to undo it - so skip prediction here too.
        if (player.containerMenu != player.inventoryMenu
            || WeightViews1211.isDynamicContainer(oldStack)
            || WeightViews1211.isDynamicContainer(newStack)) {
            return;
        }

        WeightUpdatePacket1211 latest = UltimateWeightClientState1211.latest();
        if (latest.carryCapacityKg() <= EPSILON) {
            return;
        }

        double totalWeightKg = Math.max(
            0.0D,
            WeightViews1211.totalWeight(player)
                - WeightViews1211.weightOf(oldStack)
                + WeightViews1211.weightOf(newStack)
        );
        PlayerWeightTracker tracker = UltimateWeightCommon.bootstrap().playerWeightTracker();
        ThresholdEffect thresholdEffect = tracker.threshold(totalWeightKg, latest.carryCapacityKg());
        UltimateWeightClientState1211.apply(
            new WeightUpdatePacket1211(
                totalWeightKg,
                latest.carryCapacityKg(),
                thresholdEffect.speedMultiplier(),
                thresholdEffect.jumpMultiplier(),
                tracker.isHardLocked(totalWeightKg)
            )
        );
    }

    public static void onServerInventoryDelta(
        ServerPlayer player,
        int slotIndex,
        ItemStack oldStack,
        ItemStack newStack
    ) {
        if (player == null || sameStack(oldStack, newStack)) {
            return;
        }

        Port port = new Port(player);
        // Backpack: dynamic weight, worn half invisible as a slot delta. Non-inventory menu open: an item leaving a
        // player slot may be entering storage this delta cannot see => deducting it lets the container swallow weight.
        // Both => authoritative rescan; never rely on the backpack mod's own contents event.
        if (player.containerMenu != player.inventoryMenu
            || WeightViews1211.isDynamicContainer(oldStack)
            || WeightViews1211.isDynamicContainer(newStack)) {
            session(player).markDirty(port);
            return;
        }
        session(player).inventoryDelta(port, WeightViews1211.weightOf(oldStack), WeightViews1211.weightOf(newStack));
    }

    public static MenuClickSnapshot snapshotMenuClick(
        AbstractContainerMenu menu,
        Player player,
        int clickedSlot
    ) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return null;
        }

        ArrayList<ItemStack> slotItems = new ArrayList<ItemStack>(menu.slots.size());
        for (int index = 0; index < menu.slots.size(); index++) {
            slotItems.add(menu.getSlot(index).getItem().copy());
        }
        return new MenuClickSnapshot(
            slotItems,
            menu.getCarried().copy(),
            WeightViews1211.totalWeight(serverPlayer),
            clickedSlot,
            UltimateWeightCommon.bootstrap().constraintEvaluator().resolveGroupLimitState(WeightViews1211.player(serverPlayer))
        );
    }

    public static void finishMenuClick(
        AbstractContainerMenu menu,
        Player player,
        MenuClickSnapshot snapshot
    ) {
        if (snapshot == null || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (isEffectImmune(serverPlayer)) {
            return;
        }

        double afterWeightKg = WeightViews1211.totalWeight(serverPlayer);
        InventoryConstraintEvaluator.GroupLimitState afterGroups =
            UltimateWeightCommon.bootstrap().constraintEvaluator().resolveGroupLimitState(WeightViews1211.player(serverPlayer));
        InventoryConstraintEvaluator.GroupLimitViolation violation =
            UltimateWeightCommon.bootstrap().constraintEvaluator().findWorsenedViolation(snapshot.beforeGroups(), afterGroups);
        boolean overweight = UltimateWeightCommon.bootstrap().playerWeightTracker().isHardLocked(afterWeightKg)
            && afterWeightKg > snapshot.beforeWeightKg() + EPSILON;
        if (!overweight && violation == null) {
            return;
        }

        // If the click stashed into / pulled from a backpack, the changed contents live in a
        // capability/SavedData, not in a restorable menu slot - rolling back the slots would dupe or
        // lose the stashed item. Accept the change and let the weight reflect reality, matching how
        // the mod treats other backpack-internal changes; the hard lock still blocks world pickups.
        if (involvesDynamicContainer(menu, snapshot)) {
            resync(serverPlayer);
            return;
        }

        restoreMenu(serverPlayer, menu, snapshot);
        if (violation != null) {
            serverPlayer.displayClientMessage(
                Component.translatable(
                    "message.wfweight.group_limit_transfer_blocked",
                    violation.label(),
                    Integer.valueOf(violation.limit())
                ),
                true
            );
        } else {
            serverPlayer.displayClientMessage(Component.translatable("message.wfweight.transfer_blocked"), true);
        }
        resync(serverPlayer);
    }

    public static void resyncMenu(ServerPlayer player, AbstractContainerMenu menu, int clickedSlot) {
        menu.broadcastFullState();
        if (clickedSlot >= 0 && clickedSlot < menu.slots.size()) {
            player.connection.send(
                new ClientboundContainerSetSlotPacket(
                    menu.containerId,
                    menu.incrementStateId(),
                    clickedSlot,
                    menu.getSlot(clickedSlot).getItem()
                )
            );
        }
        player.connection.send(
            new ClientboundContainerSetSlotPacket(-1, menu.incrementStateId(), -1, menu.getCarried())
        );
    }

    public static synchronized void receiveConfigFragment(ConfigFragmentPacket1211 packet) {
        UltimateWeightServices services = UltimateWeightCommon.bootstrap();
        String yaml = services.configReassembler().accept(packet.toFragment());
        if (yaml != null) {
            UltimateWeightCommon.applySyncedConfig(yaml);
        }
    }

    public static void receiveWeightUpdate(WeightUpdatePacket1211 packet) {
        UltimateWeightClientState1211.apply(packet);
    }

    public static void receiveStaminaUpdate(StaminaUpdatePacket1211 packet) {
        UltimateWeightClientState1211.applyStamina(packet);
    }

    public static void resetClientState() {
        UltimateWeightClientState1211.reset();
    }

    public static double jumpMultiplier(Player player) {
        if (player.level().isClientSide && player.isLocalPlayer()) {
            if (isEffectImmune(player)) {
                return 1.0D;
            }
            WeightConfig.Stamina stamina = UltimateWeightCommon.bootstrap().config().stamina();
            StaminaUpdatePacket1211 staminaUpdate = UltimateWeightClientState1211.latestStamina();
            if (stamina.drainOnJump()
                && staminaUpdate.staminaEnabled()
                && staminaUpdate.currentStamina() <= EPSILON) {
                return 0.0D;
            }
            return UltimateWeightClientState1211.latest().jumpMultiplier();
        }
        if (player instanceof ServerPlayer serverPlayer) {
            PlayerWeightSession session = SESSIONS.find(serverPlayer.getStringUUID());
            return session == null ? 1.0D : session.jump(new Port(serverPlayer));
        }
        return 1.0D;
    }

    public static float adjustFallDamageMultiplier(Player player, float currentMultiplier) {
        return player instanceof ServerPlayer serverPlayer
            ? session(serverPlayer).fallDamageMultiplier(new Port(serverPlayer), currentMultiplier)
            : currentMultiplier;
    }

    private static DamageSource overweightDamageSource(ServerPlayer player) {
        return new DamageSource(
            player.level()
                .registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(OVERWEIGHT_DAMAGE_TYPE)
        );
    }

    public static void appendTooltip(ItemStack stack, List<Component> lines) {
        appendTooltip(stack, lines, null);
    }

    public static void appendTooltip(ItemStack stack, List<Component> lines, Player player) {
        if (stack.isEmpty()) {
            return;
        }

        double singleWeightKg = UltimateWeightCommon.bootstrap().resolver().resolve(WeightViews1211.stack(stack)).singleItemWeightKg();
        if (singleWeightKg <= EPSILON) {
        } else {
            lines.add(
                Component.translatable(
                    "tooltip.wfweight.weight",
                    UltimateWeightCommon.bootstrap().formatter().formatTooltipWeight(singleWeightKg)
                ).withStyle(ChatFormatting.GRAY)
            );
            if (stack.getCount() > 1) {
                lines.add(
                    Component.translatable(
                        "tooltip.wfweight.stack_weight",
                        UltimateWeightCommon.bootstrap().formatter().formatStackWeight(singleWeightKg * stack.getCount())
                    ).withStyle(ChatFormatting.DARK_GRAY)
                );
            }
        }

        InventoryConstraintEvaluator evaluator = UltimateWeightCommon.bootstrap().constraintEvaluator();
        for (InventoryConstraintEvaluator.GroupLimitDescription group : evaluator.describeStackGroups(
            player == null ? null : WeightViews1211.player(player),
            WeightViews1211.stack(stack)
        )) {
            lines.add(
                Component.translatable(
                    "tooltip.wfweight.group_limit",
                    group.label(),
                    Integer.valueOf(group.limit())
                ).withStyle(ChatFormatting.DARK_AQUA)
            );
        }

        EquipmentBonusRules.EquipmentBonus bonus = evaluator.equipmentBonus(WeightViews1211.stack(stack));
        if (bonus.carryCapacityKg() > EPSILON) {
            lines.add(
                Component.translatable(
                    "tooltip.wfweight.attr_carry_capacity",
                    UltimateWeightCommon.bootstrap().formatter().formatTooltipWeight(bonus.carryCapacityKg())
                ).withStyle(ChatFormatting.BLUE)
            );
        }
        if (bonus.stamina() > EPSILON) {
            lines.add(
                Component.translatable(
                    "tooltip.wfweight.attr_stamina",
                    UltimateWeightCommon.bootstrap().formatter().formatStaminaValue(bonus.stamina())
                ).withStyle(ChatFormatting.BLUE)
            );
        }
        for (Map.Entry<String, Integer> entry : bonus.groupLimitBonuses().entrySet()) {
            InventoryGroupRules.GroupDefinition definition = UltimateWeightCommon.bootstrap().config().inventoryGroupRules().definition(entry.getKey());
            lines.add(
                Component.translatable(
                    "tooltip.wfweight.attr_group_limit",
                    definition == null ? entry.getKey() : definition.label(),
                    Integer.valueOf(entry.getValue().intValue())
                ).withStyle(ChatFormatting.BLUE)
            );
        }
    }

    private static double additionalWeightKg(Player player, Slot slot, ClickType clickType, int dragType) {
        return positiveDelta(weightOf(addedStack(player, slot, clickType, dragType)) - weightOf(removedStack(player, slot, clickType, dragType)));
    }

    private static ItemStack addedStack(Player player, Slot slot, ClickType clickType, int dragType) {
        return switch (clickType) {
            case PICKUP -> pickupAddedStack(player, slot, dragType);
            case QUICK_MOVE -> quickMoveAddedStack(player, slot);
            case SWAP -> swapAddedStack(player, slot, dragType);
            default -> ItemStack.EMPTY;
        };
    }

    private static ItemStack removedStack(Player player, Slot slot, ClickType clickType, int dragType) {
        return switch (clickType) {
            case PICKUP -> pickupRemovedStack(player, slot, dragType);
            case SWAP -> swapRemovedStack(player, slot, dragType);
            default -> ItemStack.EMPTY;
        };
    }

    private static ItemStack pickupAddedStack(Player player, Slot slot, int dragType) {
        if (!isPlayerInventorySlot(player, slot)) {
            return ItemStack.EMPTY;
        }

        ItemStack carried = carriedStack(player);
        if (carried.isEmpty() || !slot.mayPlace(carried)) {
            return ItemStack.EMPTY;
        }

        ItemStack existing = slot.getItem();
        if (existing.isEmpty()) {
            return placedStack(slot, carried, dragType);
        }

        if (ItemStack.isSameItemSameComponents(existing, carried)) {
            return mergedStack(slot, existing, carried, dragType);
        }

        ItemStack placed = placedStack(slot, carried, -1);
        return placed.isEmpty() ? ItemStack.EMPTY : placed;
    }

    private static ItemStack pickupRemovedStack(Player player, Slot slot, int dragType) {
        if (!isPlayerInventorySlot(player, slot)) {
            return ItemStack.EMPTY;
        }

        ItemStack carried = carriedStack(player);
        if (carried.isEmpty() || !slot.mayPlace(carried)) {
            return ItemStack.EMPTY;
        }

        ItemStack existing = slot.getItem();
        if (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, carried)) {
            return ItemStack.EMPTY;
        }
        return existing;
    }

    private static ItemStack quickMoveAddedStack(Player player, Slot slot) {
        if (isPlayerInventorySlot(player, slot) || !slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        return slot.getItem();
    }

    private static ItemStack swapAddedStack(Player player, Slot slot, int dragType) {
        if (isPlayerInventorySlot(player, slot)
            || dragType < 0
            || dragType >= 9
            || !slot.hasItem()
            || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }

        ItemStack outgoing = player.getInventory().getItem(dragType);
        if (!outgoing.isEmpty() && !slot.mayPlace(outgoing)) {
            return ItemStack.EMPTY;
        }
        return slot.getItem();
    }

    private static ItemStack swapRemovedStack(Player player, Slot slot, int dragType) {
        if (isPlayerInventorySlot(player, slot)
            || dragType < 0
            || dragType >= 9
            || !slot.hasItem()
            || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        return player.getInventory().getItem(dragType);
    }

    private static ItemStack placedStack(Slot slot, ItemStack carried, int dragType) {
        if (carried.isEmpty()) {
            return ItemStack.EMPTY;
        }

        int limit = Math.min(slot.getMaxStackSize(carried), carried.getMaxStackSize());
        if (limit <= 0) {
            return ItemStack.EMPTY;
        }

        int count = Math.min(carried.getCount(), limit);
        if (dragType == 1) {
            count = 1;
        }
        return copyWithCount(carried, count);
    }

    private static ItemStack mergedStack(Slot slot, ItemStack existing, ItemStack carried, int dragType) {
        int limit = Math.min(slot.getMaxStackSize(carried), carried.getMaxStackSize());
        int space = limit - existing.getCount();
        if (space <= 0) {
            return ItemStack.EMPTY;
        }

        int count = dragType == 1 ? 1 : Math.min(space, carried.getCount());
        return copyWithCount(carried, count);
    }

    private static ItemStack copyWithCount(ItemStack stack, int count) {
        if (stack.isEmpty() || count <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = stack.copy();
        copy.setCount(count);
        return copy;
    }

    private static ItemStack carriedStack(Player player) {
        return player.containerMenu == null ? ItemStack.EMPTY : player.containerMenu.getCarried();
    }

    private static double currentWeightKg(Player player) {
        if (player.level().isClientSide() && player.isLocalPlayer()) {
            return UltimateWeightClientState1211.latest().totalWeightKg();
        }
        PlayerWeightSession session = player instanceof ServerPlayer ? SESSIONS.find(player.getStringUUID()) : null;
        WeightSnapshot snapshot = session == null ? null : session.snapshot();
        return snapshot != null ? snapshot.totalWeightKg() : WeightViews1211.totalWeight(player);
    }

    private static double weightOf(ItemStack stack) {
        return stack == null || stack.isEmpty() ? 0.0D : WeightViews1211.weightOf(stack);
    }

    private static boolean isPlayerInventorySlot(Player player, Slot slot) {
        return slot.container == player.getInventory();
    }

    private static double positiveDelta(double delta) {
        return delta > EPSILON ? delta : 0.0D;
    }

    private static boolean sameStack(ItemStack first, ItemStack second) {
        if (first == second) {
            return true;
        }
        if (first == null || first.isEmpty()) {
            return second == null || second.isEmpty();
        }
        if (second == null || second.isEmpty()) {
            return false;
        }
        return first.getCount() == second.getCount() && ItemStack.isSameItemSameComponents(first, second);
    }

    private static void sendConfig(ServerPlayer player) {
        String yaml = UltimateWeightCommon.serializeActiveConfig();
        for (ConfigFragment fragment : UltimateWeightCommon.bootstrap().configFragmenter().fragment(yaml)) {
            transport.sendConfigFragment(player, ConfigFragmentPacket1211.fromFragment(fragment));
        }
    }

    private static void resync(ServerPlayer player) {
        Port port = new Port(player);
        PlayerWeightSession session = session(player);
        session.markDirty(port);
        session.sync(port, true);
    }

    /**
     * Whether sprinting must be blocked for this player because stamina is exhausted. Mirrors the
     * 1.12.2 behaviour: the client uses the authoritative exhausted flag synced from the server, and
     * the server enforces its own runtime state (so a stray START_SPRINTING packet cannot re-enable
     * sprinting while exhausted).
     */
    public static boolean isSprintBlocked(Player player) {
        if (player == null) {
            return false;
        }
        if (player.level().isClientSide()) {
            return player.isLocalPlayer() && UltimateWeightClientState1211.isExhausted();
        }
        PlayerWeightSession session = player instanceof ServerPlayer ? SESSIONS.find(player.getStringUUID()) : null;
        return session != null && session.sprintBlocked();
    }

    private static boolean isEffectImmune(Player player) {
        return player.getAbilities().instabuild || player.isSpectator();
    }

    private static void restoreMenu(ServerPlayer player, AbstractContainerMenu menu, MenuClickSnapshot snapshot) {
        for (int index = 0; index < snapshot.slotItems().size(); index++) {
            menu.getSlot(index).set(snapshot.slotItems().get(index).copy());
        }
        menu.setCarried(snapshot.carried().copy());
        menu.broadcastFullState();

        if (snapshot.clickedSlot() >= 0 && snapshot.clickedSlot() < menu.slots.size()) {
            player.connection.send(
                new ClientboundContainerSetSlotPacket(
                    menu.containerId,
                    menu.incrementStateId(),
                    snapshot.clickedSlot(),
                    menu.getSlot(snapshot.clickedSlot()).getItem()
                )
            );
        }
        player.connection.send(
            new ClientboundContainerSetSlotPacket(-1, menu.incrementStateId(), -1, menu.getCarried())
        );
    }

    private static boolean involvesDynamicContainer(AbstractContainerMenu menu, MenuClickSnapshot snapshot) {
        if (WeightViews1211.isDynamicContainer(menu.getCarried())
            || WeightViews1211.isDynamicContainer(snapshot.carried())) {
            return true;
        }
        int clickedSlot = snapshot.clickedSlot();
        if (clickedSlot >= 0
            && clickedSlot < menu.slots.size()
            && WeightViews1211.isDynamicContainer(menu.getSlot(clickedSlot).getItem())) {
            return true;
        }
        return clickedSlot >= 0
            && clickedSlot < snapshot.slotItems().size()
            && WeightViews1211.isDynamicContainer(snapshot.slotItems().get(clickedSlot));
    }

    private static PlayerWeightSession session(ServerPlayer player) {
        return SESSIONS.session(player.getStringUUID());
    }

    public static final class MenuClickSnapshot {
        private final List<ItemStack> slotItems;
        private final ItemStack carried;
        private final double beforeWeightKg;
        private final int clickedSlot;
        private final InventoryConstraintEvaluator.GroupLimitState beforeGroups;

        private MenuClickSnapshot(
            List<ItemStack> slotItems,
            ItemStack carried,
            double beforeWeightKg,
            int clickedSlot,
            InventoryConstraintEvaluator.GroupLimitState beforeGroups
        ) {
            this.slotItems = slotItems;
            this.carried = carried;
            this.beforeWeightKg = beforeWeightKg;
            this.clickedSlot = clickedSlot;
            this.beforeGroups = beforeGroups;
        }

        public List<ItemStack> slotItems() {
            return slotItems;
        }

        public ItemStack carried() {
            return carried;
        }

        public double beforeWeightKg() {
            return beforeWeightKg;
        }

        public int clickedSlot() {
            return clickedSlot;
        }

        public InventoryConstraintEvaluator.GroupLimitState beforeGroups() {
            return beforeGroups;
        }
    }

    public interface PlayerStateListener {
        PlayerStateListener NOOP = new PlayerStateListener() {
            @Override
            public void onSnapshot(ServerPlayer player, WeightSnapshot snapshot, boolean effectImmune) {
            }

            @Override
            public void onClone(Player original, Player clone) {
            }

            @Override
            public void onPlayerLeave(ServerPlayer player) {
            }

            @Override
            public void onStamina(ServerPlayer player, StaminaState stamina) {
            }

            @Override
            public StaminaState loadStamina(Player player) {
                return null;
            }
        };

        void onSnapshot(ServerPlayer player, WeightSnapshot snapshot, boolean effectImmune);

        void onClone(Player original, Player clone);

        void onPlayerLeave(ServerPlayer player);

        void onStamina(ServerPlayer player, StaminaState stamina);

        StaminaState loadStamina(Player player);
    }

    private static final class Port implements WeightPlayerPort {
        private final ServerPlayer player;

        private Port(ServerPlayer player) {
            this.player = player;
        }

        @Override
        public WeightPlayerView view() {
            return WeightViews1211.player(player);
        }

        @Override
        public boolean effectImmune() {
            return isEffectImmune(player);
        }

        @Override
        public long inventoryStamp() {
            return ((long) player.getInventory().getTimesChanged() << 32) | (player.containerMenu.getStateId() & 0xFFFFFFFFL);
        }

        @Override
        public boolean sprinting() {
            return player.isSprinting();
        }

        @Override
        public void stopSprinting() {
            player.setSprinting(false);
        }

        @Override
        public void stopHorizontalMotion() {
            player.setDeltaMovement(0.0D, player.getDeltaMovement().y, 0.0D);
            player.setSprinting(false);
        }

        @Override
        public void applySpeedMultiplier(double multiplier) {
            AttributeInstance movementSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
            if (movementSpeed == null) {
                return;
            }
            movementSpeed.removeModifier(SPEED_MODIFIER_ID);
            double amount = multiplier - 1.0D;
            if (Math.abs(amount) > EPSILON) {
                movementSpeed.addTransientModifier(
                    new AttributeModifier(SPEED_MODIFIER_ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
                );
            }
        }

        @Override
        public boolean alive() {
            return player.isAlive();
        }

        @Override
        public double health() {
            return player.getHealth();
        }

        @Override
        public void hurtOverweight(double damage) {
            player.hurt(overweightDamageSource(player), (float) damage);
        }

        @Override
        public double staminaRecoveryPerTick() {
            return StaminaModifiers.recoveryPerTick(player);
        }

        @Override
        public StaminaState loadStamina() {
            return stateListener.loadStamina(player);
        }

        @Override
        public void onSnapshot(WeightSnapshot snapshot, boolean effectImmune) {
            stateListener.onSnapshot(player, snapshot, effectImmune);
        }

        @Override
        public void onStamina(StaminaState stamina) {
            stateListener.onStamina(player, stamina);
        }

        @Override
        public void sendWeight(WeightSnapshot snapshot) {
            transport.sendWeightUpdate(player, WeightUpdatePacket1211.fromSnapshot(snapshot));
        }

        @Override
        public void sendStamina(StaminaState stamina) {
            transport.sendStaminaUpdate(
                player,
                new StaminaUpdatePacket1211(stamina.currentStamina(), stamina.maxStamina(), stamina.staminaEnabled(), stamina.exhausted())
            );
        }
    }
}
