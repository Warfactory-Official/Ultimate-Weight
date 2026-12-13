package com.wf.wfweight.config;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class TomlConfigLoader implements IConfigLoader {
    @Override
    public String bundledResource() {
        return "weight_config_modern.toml";
    }

    @Override
    @SuppressWarnings("unchecked")
    public WeightConfig load(String text) {
        return ConfigTree.read((Map<String, Object>) plain(new TomlParser().parse(text)), ConfigTree.Dialect.MODERN);
    }

    @Override
    public String write(WeightConfig config) {
        return new TomlWriter().writeToString((Config) toml(ConfigTree.write(config, ConfigTree.Dialect.MODERN)));
    }

    private static Object plain(Object value) {
        if (value instanceof UnmodifiableConfig) {
            LinkedHashMap<String, Object> result = new LinkedHashMap<String, Object>();
            for (UnmodifiableConfig.Entry entry : ((UnmodifiableConfig) value).entrySet()) {
                result.put(entry.getKey(), plain(entry.getRawValue()));
            }
            return result;
        }
        if (value instanceof List) {
            ArrayList<Object> result = new ArrayList<Object>();
            for (Object element : (List<?>) value) {
                result.add(plain(element));
            }
            return result;
        }
        return value;
    }

    private static Object toml(Object value) {
        if (value instanceof Map) {
            Config config = Config.of(LinkedHashMap::new, TomlFormat.instance());
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                config.set(Collections.singletonList(entry.getKey().toString()), toml(entry.getValue()));
            }
            return config;
        }
        if (value instanceof List) {
            ArrayList<Object> result = new ArrayList<Object>();
            for (Object element : (List<?>) value) {
                result.add(toml(element));
            }
            return result;
        }
        return value;
    }
}
