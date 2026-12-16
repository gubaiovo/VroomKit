package VroomKit;

import VroomKit.challenge.Starbridge;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;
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
                assertTrue(lang.has("vroomkit.guide.room"));
                assertEquals(13, lang.keySet().stream().filter(key -> key.startsWith("vroomkit.probe.")).count());
                assertTrue(lang.get("vroomkit.room.built").getAsString().contains("/vroomkit room check %s"));
                assertTrue(lang.get("neoforge.screen.mods.info.description.vroomkit")
                        .getAsString().contains("/vroomkit"));
                lang.entrySet().forEach(e -> assertFalse(e.getValue().getAsString().isBlank(), e.getKey()));
            }
        }
    }

    @Test
    void workshopHelpCoversControlsAndPlacementConflicts() throws IOException {
        try (var jar = new JarFile(artifact.toFile())) {
            for (String locale : List.of("en_us", "zh_cn")) {
                var lang = language(jar, locale);
                for (String control : List.of("board_short", "board_long", "spring_low", "spring_high",
                        "drive_climb", "drive_even", "drive_dash", "previous", "tire_road", "tire_tread", "undo", "redo", "reset", "align",
                        "auto", "rotate", "build", "remove", "setup", "close", "save")) {
                    String key = "vroomkit.workshop." + control;
                    assertTrue(lang.has(key), key);
                    assertTrue(lang.has(key + "_hint"), key);
                }
                for (var conflict : VroomKit.workshop.Shell.Conflict.values()) {
                    String key = "vroomkit.workshop." + conflict.name().toLowerCase(java.util.Locale.ROOT);
                    assertTrue(lang.has(key), key);
                }
            }
        }
    }

    @Test
    void garageDialogsAndPaintVariantsShipInTheSameJar() throws IOException {
        try (var jar = new JarFile(artifact.toFile())) {
            var zh = language(jar, "zh_cn");
            var en = language(jar, "en_us");
            var arg = Pattern.compile("%(?:[0-9]+\\$)?s");
            for (var key : zh.keySet()) {
                assertEquals(arg.matcher(zh.get(key).getAsString()).results().map(m -> m.group()).sorted().toList(),
                        arg.matcher(en.get(key).getAsString()).results().map(m -> m.group()).sorted().toList(), key);
            }
            for (String key : List.of("title", "blueprint", "error.unsupported", "error.damaged",
                    "color.amber", "color.cyan", "color.red")) {
                assertTrue(zh.has("vroomkit.garage." + key));
            }
            for (String color : List.of("cyan", "red")) {
                String id = "short_" + color;
                String root = "assets/vroomkit/";
                var item = JsonParser.parseString(read(jar, root + "items/" + id + ".json")).getAsJsonObject();
                assertEquals("vroomkit:item/" + id, item.getAsJsonObject("model").get("model").getAsString());
                var model = JsonParser.parseString(read(jar, root + "models/item/" + id + ".json")).getAsJsonObject();
                assertEquals("vroomkit:item/scale_sample", model.get("parent").getAsString());
                assertEquals("minecraft:block/" + (color.equals("cyan") ? "light_blue" : "red") + "_concrete",
                        model.getAsJsonObject("textures").get("amber").getAsString());
            }
        }
    }

    @Test
    void everyCourseAndSeriesPrizeHasABoxedCarOrAnItemWithANameAndModel() throws IOException {
        try (var jar = new JarFile(artifact.toFile())) {
            var reward = JsonParser.parseString(read(jar, "vroomkit/challenges/c01.json")).getAsJsonObject()
                    .getAsJsonObject("reward");
            var pool = JsonParser.parseString(read(jar, "vroomkit/series/starbridge_v1.json")).getAsJsonObject();
            assertEquals(reward.get("case"), pool.get("box"));
            var items = new HashSet<>(reward.getAsJsonObject("parts").keySet());
            items.add(pool.get("key").getAsString());
            items.add(pool.get("box").getAsString());
            items.add("vroomkit:car_kit");
            var cars = new HashSet<String>();
            cars.add(reward.get("wholeCar").getAsString());
            for (var entry : pool.getAsJsonArray("options")) {
                var id = entry.getAsJsonObject().get("item").getAsString();
                assertTrue(id.startsWith("vroomkit:"), id);
                var prize = Starbridge.from(id.substring("vroomkit:".length()));
                assertTrue((prize.car() ? cars : items).add(id), id);
            }
            for (String id : items) {
                assertTrue(id.startsWith("vroomkit:"), id);
                var name = id.substring("vroomkit:".length());
                var model = JsonParser.parseString(read(jar, "assets/vroomkit/items/" + name + ".json"))
                        .getAsJsonObject().getAsJsonObject("model");
                if (model.has("model")) {
                    var path = model.get("model").getAsString().replace("vroomkit:", "assets/vroomkit/models/");
                    assertNotNull(jar.getEntry(path + ".json"), id);
                }
            }
            for (var locale : List.of("en_us", "zh_cn")) {
                var keys = language(jar, locale);
                for (String id : cars) {
                    assertTrue(id.startsWith("vroomkit:"), id);
                    String name = id.substring("vroomkit:".length());
                    assertTrue(keys.has("vroomkit.rewards." + name), id);
                    assertTrue(keys.has("vroomkit.garage.series." + name), id);
                }
                for (String id : items) {
                    assertTrue(keys.has("item." + id.replace(':', '.')), id);
                }
                for (int count = 1; count <= pool.getAsJsonArray("options").size(); count++) {
                    String rate = "vroomkit.series.odds." + count;
                    assertTrue(keys.has(rate), rate);
                }
            }
        }
    }

    @Test
    void distributionContainsOnlyRuntimeFiles() throws IOException {
        try (var jar = new JarFile(artifact.toFile())) {
            var metadata = List.of("META-INF/MANIFEST.MF", "META-INF/neoforge.mods.toml", "vroomkit.mixins.json");
            var resources = List.of("assets/vroomkit/", "data/vroomkit/", "vroomkit/challenges/", "vroomkit/series/");
            for (var entry : jar.stream().filter(e -> !e.isDirectory()).toList()) {
                var path = entry.getName();
                if (metadata.contains(path)) continue;
                if (path.startsWith("VroomKit/") && path.endsWith(".class")) continue;
                assertTrue(resources.stream().anyMatch(path::startsWith), path);
                assertTrue(path.endsWith(".json") || path.endsWith(".png") || path.endsWith(".ogg")
                        || path.endsWith(".mcmeta"), path);
            }
        }
    }

    @Test
    void scaleSampleUsesLocalTexturesAndHasTheMeasuredDimensions() throws IOException {
        verifyDimensions("scale_sample");
    }

    @Test
    void testChassisMatchesTheCollisionBoundsAndShipsWithTheRouteMenu() throws IOException {
        verifyDimensions("test_chassis");
        try (var jar = new JarFile(artifact.toFile())) {
            for (String locale : List.of("zh_cn", "en_us")) {
                var lang = language(jar, locale);
                for (String key : List.of("garden", "slant", "stairs", "drop", "corner", "seam", "turn",
                        "custom", "choose", "help", "stop", "end", "contacts")) {
                    assertTrue(lang.has("vroomkit.trial." + key), key);
                }
            }
        }
    }

    @Test
    void controllerAndCameraShipTogetherWithoutLinkingCommonClassesToTheClient() throws IOException {
        try (var jar = new JarFile(artifact.toFile())) {
            String root = "assets/vroomkit/";
            var item = JsonParser.parseString(read(jar, root + "items/car_kit.json")).getAsJsonObject();
            assertEquals("vroomkit:item/car_kit", item.getAsJsonObject("model").get("model").getAsString());
            var model = JsonParser.parseString(read(jar, root + "models/item/car_kit.json")).getAsJsonObject();
            assertFalse(model.getAsJsonArray("elements").isEmpty());
            for (var locale : List.of("zh_cn", "en_us")) {
                var lang = language(jar, locale);
                for (String id : List.of("eyes", "chase", "onboard", "placement", "pack", "resume", "stale")) {
                    assertTrue(lang.has("vroomkit.drive." + id) || lang.has("key.vroomkit." + id), id);
                }
            }
            assertTrue(read(jar, "META-INF/neoforge.mods.toml").contains("vroomkit.mixins.json"));
            var mixins = JsonParser.parseString(read(jar, "vroomkit.mixins.json")).getAsJsonObject();
            assertEquals("CameraHook", mixins.getAsJsonArray("client").get(0).getAsString());
            assertFalse(mixins.has("mixins"));
            assertNotNull(jar.getEntry("VroomKit/client/mixin/CameraHook.class"));
            for (var entry : jar.stream().filter(e -> e.getName().endsWith(".class")).toList()) {
                var path = entry.getName();
                try (var in = jar.getInputStream(entry)) {
                    var pool = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
                    assertFalse(pool.contains("org/lwjgl/"), path);
                    if (path.startsWith("VroomKit/client/")) continue;
                    for (var ref : List.of("net/minecraft/client/", "net/neoforged/neoforge/client/", "VroomKit/client/")) {
                        assertFalse(pool.contains(ref), path + " links to " + ref);
                    }
                }
            }
        }
    }

    private void verifyDimensions(String id) throws IOException {
        try (var jar = new JarFile(artifact.toFile())) {
            String root = "assets/vroomkit/";
            var item = JsonParser.parseString(read(jar, root + "items/" + id + ".json"))
                    .getAsJsonObject().getAsJsonObject("model");
            assertEquals("minecraft:model", item.get("type").getAsString());
            assertEquals("vroomkit:item/" + id, item.get("model").getAsString());
            var model = JsonParser.parseString(read(jar, root + "models/item/" + id + ".json")).getAsJsonObject();
            var textures = model.getAsJsonObject("textures");
            var min = new double[]{16, 16, 16};
            var max = new double[]{0, 0, 0};
            for (var element : model.getAsJsonArray("elements")) {
                var box = element.getAsJsonObject();
                for (int i = 0; i < 3; i++) {
                    double from = box.getAsJsonArray("from").get(i).getAsDouble();
                    double to = box.getAsJsonArray("to").get(i).getAsDouble();
                    assertTrue(from < to);
                    min[i] = Math.min(min[i], from);
                    max[i] = Math.max(max[i], to);
                }
                for (String face : List.of("down", "up", "north", "south", "west", "east")) {
                    var ref = box.getAsJsonObject("faces").getAsJsonObject(face).get("texture").getAsString();
                    assertTrue(ref.startsWith("#") && textures.has(ref.substring(1)), ref);
                    assertTrue(textures.get(ref.substring(1)).getAsString().startsWith("minecraft:block/"));
                }
            }
            assertArrayEquals(new double[]{4, 6, 5.6}, min, 1.0e-6);
            assertArrayEquals(new double[]{12, 10, 10.4}, max, 1.0e-6);
        }
    }

    @Test
    void allSceneOrientationsAndBothLightStatesResolveToPackagedModels() throws IOException {
        try (var jar = new JarFile(artifact.toFile())) {
            String dir = "assets/vroomkit/";
            var assembly = JsonParser.parseString(read(jar, dir + "items/assembled.json")).getAsJsonObject();
            assertEquals("vroomkit:assembled", assembly.getAsJsonObject("model").get("type").getAsString());
            for (String id : List.of("pocket_ramp", "display_case", "light_tray")) {
                var file = read(jar, dir + "blockstates/" + id + ".json");
                var states = JsonParser.parseString(file).getAsJsonObject().getAsJsonObject("variants");
                for (var facing : List.of("north", "east", "south", "west")) {
                    boolean tray = id.equals("light_tray");
                    for (var suffix : tray ? List.of(",lit=false", ",lit=true") : List.of("")) {
                        var state = states.getAsJsonObject("facing=" + facing + suffix);
                        var model = id + (suffix.endsWith("true") ? "_on" : "");
                        assertEquals("vroomkit:block/" + model, state.get("model").getAsString());
                        var body = JsonParser.parseString(read(jar, dir + "models/block/" + model + ".json")).getAsJsonObject();
                        var textures = body.getAsJsonObject("textures");
                        assertFalse(body.getAsJsonArray("elements").isEmpty());
                        for (var box : body.getAsJsonArray("elements")) {
                            var faces = box.getAsJsonObject().getAsJsonObject("faces");
                            for (var face : faces.entrySet()) {
                                var ref = face.getValue().getAsJsonObject().get("texture").getAsString();
                                assertTrue(ref.startsWith("#") && textures.has(ref.substring(1)), ref);
                            }
                        }
                    }
                }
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
