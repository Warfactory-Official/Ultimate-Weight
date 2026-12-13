package com.wf.wfweight.v1122;

import com.wf.wfweight.api.StaminaModifiers;
import com.wf.wfweight.api.WeightPlayerView;
import com.wf.wfweight.UltimateWeightCommon;
import com.wf.wfweight.api.WeightItemView;
import com.wf.wfweight.api.WeightStackView;
import com.wf.wfweight.config.WeightConfig;
import com.wf.wfweight.core.*;
import com.wf.wfweight.network.ConfigFragment;
import com.wf.wfweight.runtime.UltimateWeightServices;
import com.wf.wfweight.v1122.capability.IPlayerWeightData1122;
import com.wf.wfweight.v1122.capability.UltimateWeightCapabilities1122;
import com.wf.wfweight.v1122.event.WeightInventoryChangeEvent;
import com.wf.wfweight.v1122.network.PacketConfigFragment1122;
import com.wf.wfweight.v1122.network.PacketStaminaUpdate1122;
import com.wf.wfweight.v1122.network.PacketWeightUpdate1122;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraft.util.DamageSource;
import net.minecraft.util.text.TextComponentTranslation;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import net.minecraftforge.event.entity.living.LivingFallEvent;

public final class UltimateWeightState1122 {
    private static final UUID SPEED_MODIFIER_ID = UUID.fromString("8f13a597-e735-4a4f-90b3-6eea0430e255");
    private static final String SPEED_MODIFIER_NAME = UltimateWeightCommon.MOD_ID + "_move_speed";
    private static final double EPSILON = 0.000001D;
    private static final int EXHAUSTED_HUD_COLOR = 11184810;
    private static final WeightSessions SESSIONS = new WeightSessions();
    private static final Map<UUID, ServerPlayerState> SERVER_STATES = new Object2ObjectOpenHashMap<UUID, ServerPlayerState>();
    private static final DamageSource OVERWEIGHT_DAMAGE = new OverweightDamageSource();
    private static volatile PacketWeightUpdate1122 latestClientUpdate = PacketWeightUpdate1122.empty();
    private static volatile PacketStaminaUpdate1122 latestClientStaminaUpdate = PacketStaminaUpdate1122.empty();

    private UltimateWeightState1122() {
    }

    /** Main thread, start of every server tick. */
    public static void onServerTickStart() {
        SESSIONS.tickStart();
    }

    /** Login, respawn, dimension change. */
    public static void onPlayerJoin(EntityPlayerMP player) {
        ServerPlayerState state = getState(player);
        state.lastPlayerInventoryFingerprint = playerInventoryFingerprint(player);
        state.acceptedSnapshot = InventorySnapshot.capture(player);
        state.acceptedWeightKg = WeightViews1122.totalWeight(player);
        sendConfig(player);
        session(player).join(new Port(player));
    }

    public static void onPlayerLeave(EntityPlayer player) {
        SERVER_STATES.remove(player.getUniqueID());
        SESSIONS.remove(player.getUniqueID().toString());
    }

    public static void onPlayerClone(EntityPlayer original, EntityPlayer clone) {
        IPlayerWeightData1122 oldData = UltimateWeightCapabilities1122.get(original);
        IPlayerWeightData1122 newData = UltimateWeightCapabilities1122.get(clone);
        if (oldData != null && newData != null) {
            newData.setCurrentWeightKg(oldData.getCurrentWeightKg());
            newData.setCarryCapacityKg(oldData.getCarryCapacityKg());
            newData.setSpeedMultiplier(oldData.getSpeedMultiplier());
            newData.setJumpMultiplier(oldData.getJumpMultiplier());
            newData.setHardLocked(oldData.isHardLocked());
            newData.setCurrentStamina(oldData.getCurrentStamina());
            newData.setMaxStamina(oldData.getMaxStamina());
            newData.setStaminaEnabled(oldData.isStaminaEnabled());
            newData.setExhausted(oldData.isExhausted());
        }
    }

    public static void markDirty(EntityPlayer player) {
        UltimateWeightCommon.bootstrap().playerWeightTracker().markDirty(player.getUniqueID().toString());
    }

    public static void onTravelersBackpackStateChange(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP serverPlayer = (EntityPlayerMP) player;
        Port port = new Port(serverPlayer);
        PlayerWeightSession session = session(serverPlayer);
        session.markDirty(port);
        session.sync(port, true);
    }

    public static void onNestedBackpackContentsChanged() {
        SESSIONS.markAllDirty();
    }

    public static void onServerPlayerTick(EntityPlayerMP player) {
        ServerPlayerState state = getState(player);
        long playerFingerprint = playerInventoryFingerprint(player);
        boolean playerInventoryChanged = playerFingerprint != state.lastPlayerInventoryFingerprint;
        state.lastPlayerInventoryFingerprint = playerFingerprint;
        PlayerWeightSession session = session(player);
        session.tick(new Port(player));
        guardHardLock(player, state, session.snapshot(), playerInventoryChanged);
    }

    public static void onInventoryDelta(EntityPlayerMP player, WeightInventoryChangeEvent event) {
        if (player == null || event == null || !event.isDelta()) {
            return;
        }

        ServerPlayerState state = getState(player);
        state.lastPlayerInventoryFingerprint = playerInventoryFingerprint(player);
        Port port = new Port(player);
        // Nested container (e.g. Traveler's Backpack) can move to an invisible worn capability slot: a delta sees
        // half the move => double-counts or deducts its contents. Authoritative rescan instead.
        if (WeightViews1122.isNestedContainer(event.getOldStack())
            || WeightViews1122.isNestedContainer(event.getNewStack())) {
            session(player).markDirty(port);
            return;
        }
        WeightSnapshot snapshot = session(player).inventoryDelta(
            port,
            WeightViews1122.weightOf(event.getOldStack()),
            WeightViews1122.weightOf(event.getNewStack())
        );
        if (snapshot != null) {
            guardHardLock(player, state, snapshot, true);
        }
    }

    public static TextComponentTranslation pickupBlockMessage(EntityPlayer player, ItemStack stack) {
        if (isEffectImmune(player)) {
            return null;
        }
        InventoryConstraintEvaluator.GroupLimitViolation violation = UltimateWeightCommon.bootstrap().constraintEvaluator().findAddedStackViolation(
            WeightViews1122.player(player),
            WeightViews1122.stack(stack)
        );
        if (violation != null) {
            return new TextComponentTranslation(
                "message.wfweight.group_limit_pickup_blocked",
                violation.label(),
                Integer.valueOf(violation.limit())
            );
        }
        return UltimateWeightCommon.bootstrap().playerWeightTracker().canAccept(
            WeightViews1122.totalWeight(player),
            WeightViews1122.weightOf(stack)
        ) ? null : new TextComponentTranslation("message.wfweight.pickup_blocked");
    }

    public static void onPlayerJump(EntityPlayer player) {
        if (isEffectImmune(player)) {
            return;
        }
        WeightConfig.Stamina stamina = UltimateWeightCommon.bootstrap().config().stamina();
        if (player.world.isRemote) {
            if (stamina.drainOnJump()
                && latestClientStaminaUpdate.isStaminaEnabled()
                && latestClientStaminaUpdate.getCurrentStamina() <= EPSILON) {
                player.motionY = 0.0D;
                return;
            }

            player.motionY *= latestClientUpdate.getJumpMultiplier();

            return;
        }

        if (!(player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP serverPlayer = (EntityPlayerMP) player;
        PlayerWeightSession session = SESSIONS.find(serverPlayer.getUniqueID().toString());
        if (session == null || session.snapshot() == null) {
            return;
        }
        double jumpMultiplier = session.jump(new Port(serverPlayer));
        double speedMultiplier = session.snapshot().thresholdEffect().speedMultiplier();
        player.motionY *= jumpMultiplier;
        player.motionX *= speedMultiplier;
        player.motionZ *= speedMultiplier;
    }

    public static void onLivingFall(EntityPlayer player, LivingFallEvent event) {
        if (player instanceof EntityPlayerMP) {
            EntityPlayerMP serverPlayer = (EntityPlayerMP) player;
            event.setDamageMultiplier(session(serverPlayer).fallDamageMultiplier(new Port(serverPlayer), event.getDamageMultiplier()));
        }
    }

    public static void receiveConfigFragment(PacketConfigFragment1122 message) {
        UltimateWeightServices services = UltimateWeightCommon.bootstrap();
        String yaml = services.configReassembler().accept(message.toFragment());
        if (yaml != null) {
            UltimateWeightCommon.applySyncedConfig(yaml);
        }
    }

    public static void receiveWeightUpdate(PacketWeightUpdate1122 message) {
        latestClientUpdate = message;
    }

    public static void receiveStaminaUpdate(PacketStaminaUpdate1122 message) {
        latestClientStaminaUpdate = message;
    }

    public static void resetClientState() {
        latestClientUpdate = PacketWeightUpdate1122.empty();
        latestClientStaminaUpdate = PacketStaminaUpdate1122.empty();
    }

    public static double hudWeightKg(EntityPlayer player) {
        PacketWeightUpdate1122 update = latestClientUpdate;
        return update.getCarryCapacityKg() > EPSILON
            ? update.getTotalWeightKg()
            : WeightViews1122.totalWeight(player);
    }

    public static double hudCarryCapacityKg(EntityPlayer player) {
        PacketWeightUpdate1122 update = latestClientUpdate;
        return update.getCarryCapacityKg() > EPSILON
            ? update.getCarryCapacityKg()
            : UltimateWeightCommon.bootstrap().config().defaultCarryCapacityKg();
    }

    public static int hudColor(EntityPlayer player) {
        if (isEffectImmune(player)) {
            return 10919845;
        }
        if (hudExhausted(player)) {
            return EXHAUSTED_HUD_COLOR;
        }
        PacketWeightUpdate1122 update = latestClientUpdate;
        double totalWeightKg = update.getCarryCapacityKg() > EPSILON
            ? update.getTotalWeightKg()
            : WeightViews1122.totalWeight(player);
        double carryCapacityKg = update.getCarryCapacityKg() > EPSILON
            ? update.getCarryCapacityKg()
            : UltimateWeightCommon.bootstrap().config().defaultCarryCapacityKg();

        if (update.isHardLocked() || totalWeightKg >= UltimateWeightCommon.bootstrap().config().hardLockWeightKg()) {
            return 14556416;
        }

        double percent = carryCapacityKg <= EPSILON ? 0.0D : totalWeightKg / carryCapacityKg;
        if (percent >= 1.0D) {
            return 14575104;
        }
        if (percent >= 0.75D) {
            return 16759808;
        }
        return 10919845;
    }

    public static boolean hudStaminaEnabled(EntityPlayer player) {
        if (player == null) {
            return false;
        }
        if (player.world.isRemote) {
            IPlayerWeightData1122 data = resolveStaminaData(player);
            return data != null ? data.isStaminaEnabled() : latestClientStaminaUpdate.isStaminaEnabled();
        }
        IPlayerWeightData1122 data = UltimateWeightCapabilities1122.get(player);
        return data != null && data.isStaminaEnabled();
    }

    public static double hudStamina(EntityPlayer player) {
        if (player == null) {
            return 0.0D;
        }
        if (player.world.isRemote) {
            IPlayerWeightData1122 data = resolveStaminaData(player);
            return data != null ? data.getCurrentStamina() : latestClientStaminaUpdate.getCurrentStamina();
        }
        IPlayerWeightData1122 data = UltimateWeightCapabilities1122.get(player);
        return data == null ? 0.0D : data.getCurrentStamina();
    }

    public static double hudMaxStamina(EntityPlayer player) {
        if (player == null) {
            return 0.0D;
        }
        if (player.world.isRemote) {
            IPlayerWeightData1122 data = resolveStaminaData(player);
            return data != null ? data.getMaxStamina() : latestClientStaminaUpdate.getMaxStamina();
        }
        IPlayerWeightData1122 data = UltimateWeightCapabilities1122.get(player);
        return data == null ? 0.0D : data.getMaxStamina();
    }

    public static IPlayerWeightData1122 resolveWeightData(EntityPlayer player) {
        if (player == null) {
            return null;
        }

        IPlayerWeightData1122 data = UltimateWeightCapabilities1122.get(player);
        if (data == null || !player.world.isRemote) {
            return data;
        }

        data.setCurrentWeightKg(latestClientUpdate.getTotalWeightKg());
        data.setCarryCapacityKg(latestClientUpdate.getCarryCapacityKg());
        data.setSpeedMultiplier(latestClientUpdate.getSpeedMultiplier());
        data.setJumpMultiplier(latestClientUpdate.getJumpMultiplier());
        data.setHardLocked(latestClientUpdate.isHardLocked());
        data.setCurrentStamina(latestClientStaminaUpdate.getCurrentStamina());
        data.setMaxStamina(latestClientStaminaUpdate.getMaxStamina());
        data.setStaminaEnabled(latestClientStaminaUpdate.isStaminaEnabled());
        data.setExhausted(
            resolveExhaustedState(
                data.getCurrentStamina(),
                data.getMaxStamina(),
                data.isStaminaEnabled(),
                data.isExhausted()
            )
        );
        return data;
    }

    public static IPlayerWeightData1122 resolveStaminaData(EntityPlayer player) {
        return resolveWeightData(player);
    }

    public static double effectiveSpeedMultiplier(EntityPlayer player) {
        IPlayerWeightData1122 data = resolveWeightData(player);
        return data == null ? 1.0D : data.getSpeedMultiplier();
    }

    public static double effectiveJumpMultiplier(EntityPlayer player) {
        IPlayerWeightData1122 data = resolveWeightData(player);
        return data == null ? 1.0D : data.getJumpMultiplier();
    }

    public static int hudStaminaColor(EntityPlayer player) {
        if (hudExhausted(player)) {
            return EXHAUSTED_HUD_COLOR;
        }

        double current = hudStamina(player);
        double max = hudMaxStamina(player);
        if (max <= EPSILON) {
            return 10919845;
        }
        double percent = current / max;
        if (percent <= 0.10D) {
            return 14556416;
        }
        if (percent <= 0.35D) {
            return 16759808;
        }
        return 5635925;
    }

    public static boolean hudExhausted(EntityPlayer player) {
        IPlayerWeightData1122 data = resolveStaminaData(player);
        return data != null && data.isExhausted();
    }

    /**
     * 1.12.2 has no menu-click rollback: a player-driven slot change that crosses the hard lock is undone by restoring
     * the last accepted inventory. Worn-backpack capability is not restorable => only player-inventory changes revert;
     * any other crossing becomes the new baseline (holding a stale one would trap the player).
     */
    private static void guardHardLock(EntityPlayerMP player, ServerPlayerState state, WeightSnapshot snapshot, boolean playerInventoryChanged) {
        if (snapshot == null) {
            return;
        }
        PlayerWeightTracker tracker = UltimateWeightCommon.bootstrap().playerWeightTracker();
        boolean immune = isEffectImmune(player);
        if (!immune
            && playerInventoryChanged
            && state.acceptedSnapshot != null
            && !tracker.isHardLocked(state.acceptedWeightKg)
            && tracker.isHardLocked(snapshot.totalWeightKg())) {
            state.acceptedSnapshot.restore(player);
            player.sendStatusMessage(new TextComponentTranslation("message.wfweight.transfer_blocked"), true);
            player.inventory.markDirty();
            state.lastPlayerInventoryFingerprint = playerInventoryFingerprint(player);
            Port port = new Port(player);
            PlayerWeightSession session = session(player);
            session.markDirty(port);
            state.acceptedWeightKg = session.sync(port, true).totalWeightKg();
            syncInventory(player);
            return;
        }
        if (state.acceptedSnapshot == null
            || immune
            || !tracker.isHardLocked(snapshot.totalWeightKg())
            || tracker.isHardLocked(state.acceptedWeightKg)
            || !playerInventoryChanged) {
            state.acceptedSnapshot = InventorySnapshot.capture(player);
            state.acceptedWeightKg = snapshot.totalWeightKg();
        }
    }

    private static void updateCapability(EntityPlayer player, WeightSnapshot snapshot) {
        IPlayerWeightData1122 data = UltimateWeightCapabilities1122.get(player);
        if (data == null) {
            return;
        }

        data.setCurrentWeightKg(snapshot.totalWeightKg());
        data.setCarryCapacityKg(snapshot.carryCapacityKg());
        data.setSpeedMultiplier(snapshot.thresholdEffect().speedMultiplier());
        data.setJumpMultiplier(snapshot.thresholdEffect().jumpMultiplier());
        data.setHardLocked(snapshot.hardLocked());
    }

    private static boolean resolveExhaustedState(
        double currentStamina,
        double maxStamina,
        boolean staminaEnabled,
        boolean currentlyExhausted
    ) {
        return StaminaMath.resolveExhausted(
            UltimateWeightCommon.bootstrap().config().stamina(),
            currentStamina,
            maxStamina,
            staminaEnabled,
            currentlyExhausted
        );
    }

    private static void applySpeedModifier(EntityPlayer player, double speedMultiplier) {
        IAttributeInstance movement = player.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED);
        if (movement == null) {
            return;
        }

        AttributeModifier existing = movement.getModifier(SPEED_MODIFIER_ID);
        if (existing != null) {
            movement.removeModifier(existing);
        }

        double amount = speedMultiplier - 1.0D;
        if (Math.abs(amount) > EPSILON) {
            movement.applyModifier(
                new AttributeModifier(SPEED_MODIFIER_ID, SPEED_MODIFIER_NAME, amount, 2).setSaved(false)
            );
        }
    }

    private static void sendConfig(EntityPlayerMP player) {
        String yaml = UltimateWeightCommon.serializeActiveConfig();
        for (ConfigFragment fragment : UltimateWeightCommon.bootstrap().configFragmenter().fragment(yaml)) {
            UltimateWeightNetwork1122.channel().sendTo(PacketConfigFragment1122.fromFragment(fragment), player);
        }
    }

    private static void syncInventory(EntityPlayerMP player) {
        Container openContainer = player.openContainer;
        openContainer.detectAndSendChanges();
        player.sendContainerToPlayer(openContainer);
        player.connection.sendPacket(new SPacketSetSlot(-1, -1, player.inventory.getItemStack()));
    }

    private static long fingerprint(EntityPlayer player) {
        long hash = 1125899906842597L;
        for (WeightStackView stack : WeightViews1122.player(player).inventory()) {
            hash = 31L * hash + stackFingerprint(stack);
        }
        InventoryPlayer inventory = player.inventory;
        hash = 31L * hash + inventory.currentItem;
        hash = 31L * hash + stackFingerprint(inventory.getItemStack());
        return hash;
    }

    /**
     * Fingerprint of only the player's own inventory (main, armor, offhand, carried stack and
     * selected slot) - i.e. exactly the state {@link InventorySnapshot} can capture and restore.
     * Deliberately excludes the worn Traveler's Backpack capability so that backpack-internal
     * changes do not masquerade as player-driven transfers in the hard-lock revert logic.
     */
    private static long playerInventoryFingerprint(EntityPlayer player) {
        InventoryPlayer inventory = player.inventory;
        long hash = 1125899906842597L;
        for (int index = 0; index < inventory.getSizeInventory(); index++) {
            hash = 31L * hash + stackFingerprint(inventory.getStackInSlot(index));
        }
        hash = 31L * hash + inventory.currentItem;
        hash = 31L * hash + stackFingerprint(inventory.getItemStack());
        return hash;
    }

    private static int stackFingerprint(WeightStackView stack) {
        if (stack == null || stack.count() <= 0) {
            return 0;
        }

        WeightItemView item = stack.item();
        int hash = item == null || item.itemId() == null ? 0 : item.itemId().hashCode();
        hash = 31 * hash + stack.metadata();
        hash = 31 * hash + stack.count();

        Object raw = stack.unwrap();
        if (raw instanceof ItemStack) {
            NBTTagCompound tag = ((ItemStack) raw).getTagCompound();
            hash = 31 * hash + (tag == null ? 0 : tag.hashCode());
            return hash;
        }

        String complexKey = stack.complexCacheKey();
        hash = 31 * hash + (complexKey == null ? 0 : complexKey.hashCode());
        return hash;
    }

    private static int stackFingerprint(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }

        int hash = stack.getItem().getRegistryName() == null ? 0 : stack.getItem().getRegistryName().hashCode();
        hash = 31 * hash + stack.getMetadata();
        hash = 31 * hash + stack.getCount();
        NBTTagCompound tag = stack.getTagCompound();
        hash = 31 * hash + (tag == null ? 0 : tag.hashCode());
        return hash;
    }

    private static ServerPlayerState getState(EntityPlayer player) {
        ServerPlayerState state = SERVER_STATES.get(player.getUniqueID());
        if (state == null) {
            state = new ServerPlayerState();
            SERVER_STATES.put(player.getUniqueID(), state);
        }
        return state;
    }

    private static boolean isEffectImmune(EntityPlayer player) {
        return player.capabilities.isCreativeMode || player.isSpectator();
    }

    private static PlayerWeightSession session(EntityPlayerMP player) {
        return SESSIONS.session(player.getUniqueID().toString());
    }

    /** 1.12.2-only hard lock revert baseline. */
    private static final class ServerPlayerState {
        private long lastPlayerInventoryFingerprint;
        private InventorySnapshot acceptedSnapshot;
        private double acceptedWeightKg;
    }

    private static final class Port implements WeightPlayerPort {
        private final EntityPlayerMP player;

        private Port(EntityPlayerMP player) {
            this.player = player;
        }

        @Override
        public WeightPlayerView view() {
            return WeightViews1122.player(player);
        }

        @Override
        public boolean effectImmune() {
            return isEffectImmune(player);
        }

        @Override
        public long inventoryStamp() {
            return fingerprint(player);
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
            player.motionX = 0.0D;
            player.motionZ = 0.0D;
            player.setSprinting(false);
        }

        @Override
        public void applySpeedMultiplier(double multiplier) {
            applySpeedModifier(player, multiplier);
        }

        @Override
        public boolean alive() {
            return player.isEntityAlive();
        }

        @Override
        public double health() {
            return player.getHealth();
        }

        @Override
        public void hurtOverweight(double damage) {
            player.attackEntityFrom(OVERWEIGHT_DAMAGE, (float) damage);
        }

        @Override
        public double staminaRecoveryPerTick() {
            return StaminaModifiers.recoveryPerTick(player);
        }

        @Override
        public StaminaState loadStamina() {
            IPlayerWeightData1122 data = UltimateWeightCapabilities1122.get(player);
            return data == null || data.getMaxStamina() <= EPSILON
                ? null
                : new StaminaState(data.getCurrentStamina(), data.getMaxStamina(), data.isStaminaEnabled(), data.isExhausted());
        }

        @Override
        public void onSnapshot(WeightSnapshot snapshot, boolean effectImmune) {
            updateCapability(player, snapshot);
        }

        @Override
        public void onStamina(StaminaState stamina) {
            IPlayerWeightData1122 data = UltimateWeightCapabilities1122.get(player);
            if (data != null) {
                data.setCurrentStamina(stamina.currentStamina());
                data.setMaxStamina(stamina.maxStamina());
                data.setStaminaEnabled(stamina.staminaEnabled());
                data.setExhausted(stamina.exhausted());
            }
        }

        @Override
        public void sendWeight(WeightSnapshot snapshot) {
            UltimateWeightNetwork1122.channel().sendTo(PacketWeightUpdate1122.fromSnapshot(snapshot), player);
        }

        @Override
        public void sendStamina(StaminaState stamina) {
            UltimateWeightNetwork1122.channel().sendTo(
                new PacketStaminaUpdate1122(stamina.currentStamina(), stamina.maxStamina(), stamina.staminaEnabled()),
                player
            );
        }
    }

    private static final class OverweightDamageSource extends DamageSource {
        private OverweightDamageSource() {
            super("wfweight.overweight");
            setDamageBypassesArmor();
        }
    }

    private static final class InventorySnapshot {
        private final int windowId;
        private final ArrayList<ItemStack> containerStacks;
        private final NBTTagList inventoryData;
        private final NBTTagCompound carriedData;
        private final int currentItem;

        private InventorySnapshot(
            int windowId,
            ArrayList<ItemStack> containerStacks,
            NBTTagList inventoryData,
            NBTTagCompound carriedData,
            int currentItem
        ) {
            this.windowId = windowId;
            this.containerStacks = containerStacks;
            this.inventoryData = inventoryData;
            this.carriedData = carriedData;
            this.currentItem = currentItem;
        }

        private static InventorySnapshot capture(EntityPlayer player) {
            ArrayList<ItemStack> slotStacks = new ArrayList<ItemStack>(player.openContainer.inventorySlots.size());
            for (Slot slot : player.openContainer.inventorySlots) {
                slotStacks.add(slot.getStack().copy());
            }
            return new InventorySnapshot(
                player.openContainer.windowId,
                slotStacks,
                player.inventory.writeToNBT(new NBTTagList()),
                serializeStack(player.inventory.getItemStack()),
                player.inventory.currentItem
            );
        }

        private void restore(EntityPlayerMP player) {
            if (player.openContainer.windowId == windowId
                && player.openContainer.inventorySlots.size() == containerStacks.size()) {
                for (int index = 0; index < containerStacks.size(); index++) {
                    player.openContainer.getSlot(index).putStack(containerStacks.get(index).copy());
                }
            }
            player.inventory.readFromNBT((NBTTagList) inventoryData.copy());
            player.inventory.setItemStack(deserializeStack(carriedData));
            player.inventory.currentItem = currentItem;
        }

        private static NBTTagCompound serializeStack(ItemStack stack) {
            if (stack.isEmpty()) {
                return new NBTTagCompound();
            }
            return stack.writeToNBT(new NBTTagCompound());
        }

        private static ItemStack deserializeStack(NBTTagCompound tag) {
            return tag.isEmpty() ? ItemStack.EMPTY : new ItemStack(tag);
        }
    }
}
