package com.wf.wfweight.forge;

import com.wf.wfweight.UltimateWeightCommon;
import com.wf.wfweight.compat.ModPresenceChecker;
import com.wf.wfweight.compat.WeightCompatBootstrap;
import com.wf.wfweight.v1201.UltimateWeight1201;
import com.wf.wfweight.config.TomlConfigLoader;
import com.wf.wfweight.config.WeightConfigFile;
import com.wf.wfweight.v1201.compat.CompatContext1201;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(UltimateWeightCommon.MOD_ID)
public final class UltimateWeightForge {
    private static final Logger LOGGER = LogManager.getLogger(UltimateWeightCommon.MOD_ID);

    public UltimateWeightForge() {
        WeightConfigFile.configure(FMLPaths.CONFIGDIR.get(), new TomlConfigLoader());
        com.wf.wfweight.v1201.WeightViews1201.install();
        // Discover every @CompatPlugin on the classpath (common + forge), gated by mod presence.
        // This replaces the old hand-maintained provider list and the imperative backpack wiring -
        // ForgeNestedWeightProvider1201, the nested-weight patches, and the worn/dynamic backpack
        // hooks are now all auto-discovered plugins.
        ModPresenceChecker mods = modId -> ModList.get().isLoaded(modId);
        WeightCompatBootstrap.run(getClass().getClassLoader(), mods, new CompatContext1201(mods));
        UltimateWeight1201.setStateListener(new UltimateWeightForgeStateHooks());
        UltimateWeightForgeNetworking.bootstrap();
        LOGGER.info("{} 1.20.1 Forge integration initialized.", UltimateWeightCommon.MOD_NAME);
    }
}
