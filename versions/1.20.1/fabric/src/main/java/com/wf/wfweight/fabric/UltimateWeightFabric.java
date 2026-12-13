package com.wf.wfweight.fabric;

import com.wf.wfweight.UltimateWeightCommon;
import com.wf.wfweight.compat.ModPresenceChecker;
import com.wf.wfweight.compat.WeightCompatBootstrap;
import com.wf.wfweight.v1201.UltimateWeight1201;
import com.wf.wfweight.config.TomlConfigLoader;
import com.wf.wfweight.config.WeightConfigFile;
import com.wf.wfweight.v1201.WeightSyncTransport1201;
import com.wf.wfweight.v1201.compat.CompatContext1201;
import com.wf.wfweight.v1201.network.ConfigFragmentPacket1201;
import com.wf.wfweight.v1201.network.StaminaUpdatePacket1201;
import com.wf.wfweight.v1201.network.WeightUpdatePacket1201;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class UltimateWeightFabric implements ModInitializer {
    private static final Logger LOGGER = LogManager.getLogger(UltimateWeightCommon.MOD_ID);

    @Override
    public void onInitialize() {
        WeightConfigFile.configure(FabricLoader.getInstance().getConfigDir(), new TomlConfigLoader());
        com.wf.wfweight.v1201.WeightViews1201.install();
        // Auto-discover @CompatPlugin classes (the shared common providers). Fabric previously had
        // to register these by hand; the bootstrap now does it, so new common plugins light up here
        // for free. Curios/Traveler's worn-slot plugins are Forge-only and simply absent here.
        ModPresenceChecker mods = modId -> FabricLoader.getInstance().isModLoaded(modId);
        WeightCompatBootstrap.run(getClass().getClassLoader(), mods, new CompatContext1201(mods));
        UltimateWeight1201.setTransport(new FabricTransport());

        ServerTickEvents.START_SERVER_TICK.register(server -> UltimateWeight1201.onServerTickStart());
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(UltimateWeight1201::onPlayerTick));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> UltimateWeight1201.onPlayerJoin(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> UltimateWeight1201.onPlayerLeave(handler.player));

        LOGGER.info("{} 1.20.1 Fabric integration initialized.", UltimateWeightCommon.MOD_NAME);
    }

    private static final class FabricTransport implements WeightSyncTransport1201 {
        @Override
        public void sendConfigFragment(ServerPlayer player, ConfigFragmentPacket1201 packet) {
            FriendlyByteBuf buffer = PacketByteBufs.create();
            packet.encode(buffer);
            ServerPlayNetworking.send(player, UltimateWeight1201.CONFIG_FRAGMENT_ID, buffer);
        }

        @Override
        public void sendWeightUpdate(ServerPlayer player, WeightUpdatePacket1201 packet) {
            FriendlyByteBuf buffer = PacketByteBufs.create();
            packet.encode(buffer);
            ServerPlayNetworking.send(player, UltimateWeight1201.WEIGHT_UPDATE_ID, buffer);
        }

        @Override
        public void sendStaminaUpdate(ServerPlayer player, StaminaUpdatePacket1201 packet) {
            FriendlyByteBuf buffer = PacketByteBufs.create();
            packet.encode(buffer);
            ServerPlayNetworking.send(player, UltimateWeight1201.STAMINA_UPDATE_ID, buffer);
        }
    }
}
