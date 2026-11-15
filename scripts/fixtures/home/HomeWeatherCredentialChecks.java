package com.nice.mm.runtime.host.home;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.net.URLClassLoader;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/** Real packaged Java-resource loading with synthetic credentials only; no service requests. */
public final class HomeWeatherCredentialChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static HomeWeatherCredentials read(String value) throws Exception {
        return HomeWeatherCredentials.read(new ByteArrayInputStream(value.getBytes(StandardCharsets.ISO_8859_1)));
    }
    public static void run() throws Exception {
        check(!HomeWeatherCredentials.read(null).available(), "Missing private resource supports public fallback");
        var valid = read("host=weather.example\napiKey=fixture-token\n");
        check(valid.available() && valid.host().equals("weather.example") && valid.apiKey().equals("fixture-token"), "Complete private configuration");
        check(!read("host=weather.example\n").available(), "Partial configuration refused");
        check(!read("host=weather.example/path\napiKey=fixture-token\n").available(), "Host cannot contain a path");
        check(!read("host=weather.example\napiKey=fixture-token\nextra=value\n").available(), "Unknown fields refused");
        check(!read("x".repeat(4097)).available(), "Resource size bounded before parse");
        String binary = HomeWeatherCredentials.class.getName();
        String entry = binary.replace('.', '/') + ".class";
        byte[] bytecode;
        try (var input = HomeWeatherCredentials.class.getResourceAsStream("/" + entry)) {
            bytecode = input.readAllBytes();
        }
        for (boolean present : new boolean[]{false, true}) {
            var jar = Files.createTempFile("nice-weather-resource-", ".jar");
            try {
                try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
                    output.putNextEntry(new JarEntry(entry)); output.write(bytecode); output.closeEntry();
                    if (present) {
                        output.putNextEntry(new JarEntry("nice-weather.properties"));
                        output.write("host=weather.example\napiKey=fixture-token\n".getBytes(StandardCharsets.ISO_8859_1));
                        output.closeEntry();
                    }
                }
                try (var loader = new URLClassLoader(new java.net.URL[]{jar.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
                    var type = loader.loadClass(binary);
                    var load = type.getDeclaredMethod("load"); load.setAccessible(true);
                    var available = type.getDeclaredMethod("available"); available.setAccessible(true);
                    check((Boolean) available.invoke(load.invoke(null)) == present, "Packaged private resource present/absent paths");
                }
            } finally { Files.deleteIfExists(jar); }
        }
        System.out.println("PASS private weather resource: real isolated JAR loading, missing-input fallback, complete/partial/invalid/oversize rejection; synthetic credentials only");
    }
}