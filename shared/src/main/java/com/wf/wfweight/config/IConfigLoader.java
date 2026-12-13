package com.wf.wfweight.config;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Config text codec. Also the server -> client sync format: {@code load(write(c))} must equal {@code c}. */
public interface IConfigLoader {
    /** Classpath resource holding the bundled default config, copied verbatim on first run. */
    String bundledResource();

    WeightConfig load(String text);

    String write(WeightConfig config);

    default InputStream openBundled() {
        return Objects.requireNonNull(
            getClass().getClassLoader().getResourceAsStream(bundledResource()),
            bundledResource()
        );
    }

    default WeightConfig loadBundled() {
        try (InputStream stream = openBundled()) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
            }
            return load(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load bundled config " + bundledResource(), exception);
        }
    }
}
