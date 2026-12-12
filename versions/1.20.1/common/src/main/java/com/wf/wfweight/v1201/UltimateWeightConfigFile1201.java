package com.wf.wfweight.v1201;

import com.wf.wfweight.UltimateWeightCommon;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class UltimateWeightConfigFile1201 {
    private static Path configFile;
    private static final WeightConfigLoader1201 CONFIG_LOADER = new WeightConfigLoader1201();

    private UltimateWeightConfigFile1201() {
    }

    public static synchronized void configure(Path configRoot) {
        UltimateWeightCommon.installConfigLoader(CONFIG_LOADER);
        configFile = configRoot.resolve(UltimateWeightCommon.MOD_ID).resolve(WeightConfigLoader1201.FILE_NAME);
        ensureExists();
        reloadFromDisk();
    }

    public static synchronized void reloadFromDisk() {
        if (configFile == null) {
            UltimateWeightCommon.resetToBundledConfig();
            return;
        }

        ensureExists();
        try {
            UltimateWeightCommon.applyLocalConfig(Files.readString(configFile, StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load config file " + configFile, exception);
        }
    }

    private static void ensureExists() {
        if (configFile == null) {
            return;
        }

        try {
            Files.createDirectories(configFile.getParent());
            if (!Files.exists(configFile)) {
                try (InputStream bundled = WeightConfigLoader1201.openBundled()) {
                    Files.copy(bundled, configFile);
                }
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to prepare config file " + configFile, exception);
        }
    }
}
