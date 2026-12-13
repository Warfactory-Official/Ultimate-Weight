package com.wf.wfweight.config;

import com.wf.wfweight.UltimateWeightCommon;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** The on-disk config: {@code <configRoot>/wfweight/<bundled resource name>}; missing => re-seeded from the bundled copy. */
public final class WeightConfigFile {
    private static Path configFile;
    private static IConfigLoader loader;

    private WeightConfigFile() {
    }

    public static synchronized void configure(Path configRoot, IConfigLoader configLoader) {
        UltimateWeightCommon.installConfigLoader(configLoader);
        loader = configLoader;
        configFile = configRoot.resolve(UltimateWeightCommon.MOD_ID).resolve(configLoader.bundledResource());
        reloadFromDisk();
    }

    /** Before {@link #configure} => bundled defaults. */
    public static synchronized void reloadFromDisk() {
        if (configFile == null) {
            UltimateWeightCommon.resetToBundledConfig();
            return;
        }
        try {
            Files.createDirectories(configFile.getParent());
            if (!Files.exists(configFile)) {
                try (InputStream bundled = loader.openBundled()) {
                    Files.copy(bundled, configFile);
                }
            }
            UltimateWeightCommon.applyLocalConfig(new String(Files.readAllBytes(configFile), StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load config file " + configFile, exception);
        }
    }
}
