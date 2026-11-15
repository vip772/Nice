package com.nice.mm.runtime.host.sidepanel;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Private build resource, loaded once on the weather worker; absent inputs use public fallback. */
final class PanelWeatherCredentials {
    private static final int MAX_BYTES = 4096;
    private static final PanelWeatherCredentials EMPTY = new PanelWeatherCredentials("", "");
    private final String host;
    private final String apiKey;

    private PanelWeatherCredentials(String host, String apiKey) {
        this.host = host;
        this.apiKey = apiKey;
    }
    String host() { return host; }
    String apiKey() { return apiKey; }
    boolean available() { return !host.isEmpty() && !apiKey.isEmpty(); }

    static PanelWeatherCredentials load() {
        try (InputStream input = PanelWeatherCredentials.class.getResourceAsStream("/nice-weather.properties")) {
            return read(input);
        } catch (IOException | IllegalArgumentException ignored) {
            return EMPTY;
        }
    }
    static PanelWeatherCredentials read(InputStream input) throws IOException {
        if (input == null) return EMPTY;
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[512];
        for (int count; (count = input.read(buffer)) != -1; ) {
            if (bytes.size() + count > MAX_BYTES) return EMPTY;
            bytes.write(buffer, 0, count);
        }
        Properties properties = new Properties();
        properties.load(new ByteArrayInputStream(bytes.toByteArray()));
        if (properties.size() != 2) return EMPTY;
        String host = properties.getProperty("host", "").trim();
        String key = properties.getProperty("apiKey", "").trim();
        if (!host.matches("[A-Za-z0-9.-]{1,253}") || !key.matches("[A-Za-z0-9_-]{1,512}")) return EMPTY;
        return new PanelWeatherCredentials(host, key);
    }
}
