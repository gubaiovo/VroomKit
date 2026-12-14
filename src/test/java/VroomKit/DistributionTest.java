package VroomKit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DistributionTest {
    private final Path artifact = Path.of(System.getProperty("vroomkit.jar"));

    @Test
    void metadataAndFilenameIdentifyTheSameBuild() throws IOException {
        var version = System.getProperty("vroomkit.version");
        assertEquals("VroomKit-" + version + ".jar", artifact.getFileName().toString());
        try (var jar = new JarFile(artifact.toFile())) {
            assertNotNull(jar.getEntry("VroomKit/VroomKitMod.class"));
            var metadata = read(jar, "META-INF/neoforge.mods.toml");
            assertTrue(metadata.contains("modId=\"vroomkit\""));
            assertTrue(metadata.contains("displayName=\"VroomKit\""));
            assertTrue(metadata.contains("version=\"" + version + "\""));
            assertTrue(metadata.contains("versionRange=\"[26.4]\""));
            assertTrue(metadata.contains("versionRange=\"[26.4.0.31-beta]\""));
            assertFalse(metadata.contains("${"));
            assertFalse(metadata.contains("updateJSONURL"));
        }
    }

    @Test
    void guideShipsInBothLanguages() throws IOException {
        try (var jar = new JarFile(artifact.toFile())) {
            var en = language(jar, "en_us");
            var zh = language(jar, "zh_cn");
            assertEquals(en.keySet(), zh.keySet());
            for (var lang : new JsonObject[]{en, zh}) {
                assertTrue(lang.has("vroomkit.guide.notes"));
                assertTrue(lang.get("neoforge.screen.mods.info.description.vroomkit")
                        .getAsString().contains("/vroomkit"));
                lang.entrySet().forEach(e -> assertFalse(e.getValue().getAsString().isBlank(), e.getKey()));
            }
        }
    }

    private static JsonObject language(JarFile jar, String code) throws IOException {
        return JsonParser.parseString(read(jar, "assets/vroomkit/lang/" + code + ".json")).getAsJsonObject();
    }

    private static String read(JarFile jar, String path) throws IOException {
        var entry = jar.getJarEntry(path);
        assertNotNull(entry, path);
        try (var stream = jar.getInputStream(entry)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
