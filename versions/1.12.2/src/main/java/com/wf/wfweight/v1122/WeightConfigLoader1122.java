package com.wf.wfweight.v1122;

import com.wf.wfweight.config.ConfigTree;
import com.wf.wfweight.config.IConfigLoader;
import com.wf.wfweight.config.WeightConfig;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

import java.util.Collections;
import java.util.Map;

public final class WeightConfigLoader1122 implements IConfigLoader {
    @Override
    public String bundledResource() {
        return "weight_config_1_12.yaml";
    }

    @Override
    @SuppressWarnings("unchecked")
    public WeightConfig load(String text) {
        Object root = text == null || text.trim().isEmpty() ? null : new Yaml().load(text);
        return ConfigTree.read(
            root instanceof Map ? (Map<String, Object>) root : Collections.<String, Object>emptyMap(),
            ConfigTree.Dialect.LEGACY
        );
    }

    @Override
    public String write(WeightConfig config) {
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        options.setIndent(2);
        return new Yaml(options).dump(ConfigTree.write(config, ConfigTree.Dialect.LEGACY));
    }
}
