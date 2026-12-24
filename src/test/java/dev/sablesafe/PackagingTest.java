package dev.sablesafe;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class PackagingTest {
    private static byte[] entry(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        assertNotNull(entry, () -> zip.getName() + " is missing " + name);
        try (InputStream in = zip.getInputStream(entry)) {
            return in.readAllBytes();
        }
    }

    private static String text(ZipFile zip, String name) throws IOException {
        return new String(entry(zip, name), StandardCharsets.UTF_8);
    }

    @Test void builtArtifactsContainVersionedMetadataAndProjectLicense() throws IOException {
        String expectedVersion = System.getProperty("sableSafe.expectedVersion");
        assertNotNull(expectedVersion, "Gradle must pass the effective project version to tests");
        Path projectDir = Path.of(System.getProperty("sableSafe.projectDir"));
        byte[] license = Files.readAllBytes(projectDir.resolve("LICENSE"));

        try (var jar = new ZipFile(System.getProperty("sableSafe.jarFile"))) {
            String toml = text(jar, "META-INF/neoforge.mods.toml");
            assertTrue(toml.contains("version=\"" + expectedVersion + "\""), toml);
            assertTrue(toml.contains("versionRange=\"[21.1.248,21.2)\""));
            assertTrue(toml.contains("versionRange=\"[1.0.1,1.0.3]\""));
            assertFalse(toml.contains("${version}"));
            assertArrayEquals(license, entry(jar, "META-INF/LICENSE"));
        }

        try (var source = new ZipFile(System.getProperty("sableSafe.sourceBundle"))) {
            assertArrayEquals(license, entry(source, "LICENSE"));
            var properties = new Properties();
            try (var in = new ByteArrayInputStream(entry(source, "gradle.properties"))) {
                properties.load(in);
            }
            assertEquals(expectedVersion, properties.getProperty("mod_version"));
            assertNotNull(source.getEntry("prepare-libs.ps1"));
            assertNotNull(source.getEntry("src/test/java/dev/sablesafe/PackagingTest.java"));
        }
    }
}
