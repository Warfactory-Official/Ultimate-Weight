package com.wf.wfweight.neoforge;

import com.wf.wfweight.UltimateWeightCommon;
import com.wf.wfweight.compat.ModPresenceChecker;
import com.wf.wfweight.compat.WeightCompatBootstrap;
import com.wf.wfweight.neoforge.attachment.WeightAttachments;
import com.wf.wfweight.neoforge.client.UltimateWeightNeoForgeClientEvents;
import com.wf.wfweight.runtime.UltimateWeightServices;
import com.wf.wfweight.v1211.UltimateWeight1211;
import com.wf.wfweight.config.TomlConfigLoader;
import com.wf.wfweight.config.WeightConfigFile;
import com.wf.wfweight.v1211.compat.CompatContext1211;
import com.wf.wfweight.v1211.compat.ItemNbtBridge1211;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(UltimateWeightCommon.MOD_ID)
public final class UltimateWeightNeoForge {
    private static final Logger LOGGER = LogManager.getLogger(UltimateWeightCommon.MOD_ID);

    public UltimateWeightNeoForge(IEventBus modEventBus) {
        WeightConfigFile.configure(FMLPaths.CONFIGDIR.get(), new TomlConfigLoader());
        com.wf.wfweight.v1211.WeightViews1211.install();

        // Discover every @CompatPlugin on the classpath (common + neoforge), gated by mod presence -
        // the nested-weight provider, the backpack worn/dynamic hooks and the storage-drawers patch
        // are all auto-discovered plugins.
        ModPresenceChecker mods = modId -> ModList.get().isLoaded(modId);
        WeightCompatBootstrap.run(getClass().getClassLoader(), mods, new CompatContext1211(mods));

        UltimateWeight1211.setStateListener(new UltimateWeightNeoForgeStateHooks());
        // 1.21.1 deserializes nested stacks from NBT via the registries; supply them from the running
        // server (covers dedicated + integrated). Without them, NBT-backed nested weight is skipped.
        ItemNbtBridge1211.setRegistryAccess(UltimateWeightNeoForge::activeRegistries);

        WeightAttachments.ATTACHMENT_TYPES.register(modEventBus);
        modEventBus.addListener(UltimateWeightNeoForgeNetworking::register);
        UltimateWeightNeoForgeNetworking.installTransport();

        UltimateWeightNeoForgeEvents.register(NeoForge.EVENT_BUS);
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            UltimateWeightNeoForgeClientEvents.register();
        }

        UltimateWeightServices services = UltimateWeightCommon.bootstrap();
        LOGGER.info(
            "{} 1.21.1 NeoForge integration initialized with {} exact rules, {} wildcard rules, {} dictionary rules.",
            UltimateWeightCommon.MOD_NAME,
            Integer.valueOf(services.config().resolverRules().exactCount()),
            Integer.valueOf(services.config().resolverRules().wildcardCount()),
            Integer.valueOf(services.config().resolverRules().matchCount())
        );
    }

    private static HolderLookup.Provider activeRegistries() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.registryAccess();
    }
}
