package dev.sablesafe;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class PackagingTest {
    private static String resource(String name) throws IOException {
        try (InputStream in = PackagingTest.class.getResourceAsStream(name)) {
            assertNotNull(in, name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test void processedMetadataMatchesVersionPropertyAndTestedNeoForgeFloor() throws IOException {
        var properties = new Properties();
        try (var in = Files.newInputStream(Path.of("gradle.properties"))) {
            properties.load(in);
        }
        String toml = resource("/META-INF/neoforge.mods.toml");
        assertTrue(toml.contains("version=\"" + properties.getProperty("mod_version") + "\""));
        assertTrue(toml.contains("versionRange=\"[21.1.248,21.2)\""));
        assertFalse(toml.contains("${version}"));
        assertNotNull(PackagingTest.class.getResource("/META-INF/LICENSE"));
    }
}
