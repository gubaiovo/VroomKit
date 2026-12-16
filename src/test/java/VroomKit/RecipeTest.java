package VroomKit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RecipeTest {
    private record Recipe(String name, int count, String... materials) {}

    private static final List<Recipe> RECIPES = List.of(
            new Recipe("loop_racer", 1, "minecraft:rail", "minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:redstone"),
            new Recipe("yard_kart", 1, "minecraft:minecart", "minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:redstone"),
            new Recipe("guide", 1, "minecraft:paper", "#minecraft:planks", "minecraft:redstone"),
            new Recipe("launch", 1, "#minecraft:planks", "minecraft:stick", "minecraft:redstone"),
            new Recipe("straight", 8, "#minecraft:planks", "#minecraft:planks", "minecraft:stick"),
            new Recipe("corner", 4, "#minecraft:planks", "minecraft:stick", "minecraft:stick"),
            new Recipe("series_key", 1, "minecraft:stick", "minecraft:iron_nugget", "minecraft:redstone"),
            new Recipe("track_slope", 4, "#minecraft:planks", "minecraft:cobblestone", "minecraft:stick"),
            new Recipe("bridge", 4, "#minecraft:planks", "minecraft:string", "minecraft:stick"),
            new Recipe("span", 1, "minecraft:string", "minecraft:string", "minecraft:stick", "minecraft:iron_ingot"),
            new Recipe("starter_box", 1, "#minecraft:planks", "minecraft:iron_ingot", "minecraft:redstone"),
            new Recipe("tire_tread", 1, "minecraft:cobblestone", "minecraft:string", "minecraft:iron_nugget"),
            new Recipe("tire_road", 1, "#minecraft:planks", "minecraft:string", "minecraft:iron_nugget"),
            new Recipe("brick", 8, "#minecraft:planks", "minecraft:stick"),
            new Recipe("tile", 8, "#minecraft:planks", "minecraft:paper"),
            new Recipe("slope", 4, "#minecraft:planks", "minecraft:cobblestone"),
            new Recipe("curve_shell", 4, "#minecraft:planks", "minecraft:clay_ball"),
            new Recipe("window", 4, "minecraft:glass", "minecraft:iron_nugget"),
            new Recipe("light", 2, "minecraft:glass", "minecraft:redstone", "minecraft:iron_nugget"),
            new Recipe("sticker", 4, "minecraft:paper", "minecraft:string"),
            new Recipe("pocket_ramp", 2, "#minecraft:planks", "#minecraft:planks", "minecraft:stick", "minecraft:iron_nugget"),
            new Recipe("long_box", 1, "#minecraft:planks", "#minecraft:planks", "minecraft:iron_ingot", "minecraft:redstone"),
            new Recipe("board_short", 1, "#minecraft:planks", "minecraft:iron_ingot", "minecraft:stick"),
            new Recipe("board_long", 1, "#minecraft:planks", "#minecraft:planks", "minecraft:iron_ingot", "minecraft:stick"),
            new Recipe("drive_climb", 1, "minecraft:iron_nugget", "minecraft:cobblestone", "minecraft:redstone"),
            new Recipe("drive_even", 1, "minecraft:iron_nugget", "minecraft:stick", "minecraft:copper_ingot"),
            new Recipe("drive_dash", 1, "minecraft:iron_nugget", "minecraft:copper_ingot", "minecraft:redstone"),
            new Recipe("spring_low", 1, "minecraft:iron_nugget", "minecraft:iron_nugget", "minecraft:cobblestone"),
            new Recipe("spring_high", 1, "minecraft:iron_nugget", "minecraft:iron_nugget", "minecraft:string"),
            new Recipe("meadow", 4, "minecraft:dirt", "minecraft:wheat_seeds"),
            new Recipe("ridge", 8, "minecraft:dirt", "minecraft:cobblestone"),
            new Recipe("planter", 2, "minecraft:dirt", "#minecraft:planks", "minecraft:wheat_seeds"),
            new Recipe("wall", 4, "#minecraft:planks", "#minecraft:planks", "minecraft:paper"),
            new Recipe("roof", 4, "#minecraft:planks", "minecraft:cobblestone", "minecraft:paper"),
            new Recipe("lamp", 2, "minecraft:stick", "minecraft:glass", "minecraft:redstone"),
            new Recipe("light_tray", 1, "#minecraft:planks", "minecraft:redstone", "minecraft:iron_nugget"));

    @Test
    void handbookListsEveryCraftableItemOnce() {
        var products = new HashSet<String>();
        for (var section : Handbook.Section.values()) {
            for (var item : section.items) assertTrue(products.add(item), item);
        }
        assertEquals(new HashSet<>(RECIPES.stream().map(Recipe::name).toList()), products);
    }

    @Test
    void inventoryRecipesAreDistinctAndMatchThePartsList() throws IOException {
        var sets = new HashSet<List<String>>();
        try (var jar = new JarFile(System.getProperty("vroomkit.jar"))) {
            for (var item : RECIPES) {
                var doc = read(jar, "data/vroomkit/recipe/" + item.name());
                assertEquals("minecraft:crafting_shapeless", doc.get("type").getAsString());
                var result = doc.getAsJsonObject("result");
                assertEquals("vroomkit:" + item.name(), result.get("id").getAsString());
                assertEquals(item.count(), result.get("count").getAsInt());
                var actual = new ArrayList<String>();
                doc.getAsJsonArray("ingredients").forEach(s -> actual.add(s.getAsString()));
                assertEquals(List.of(item.materials()), actual);
                assertTrue(actual.size() <= 4);
                Collections.sort(actual);
                assertTrue(sets.add(actual), item.name());
            }
        }
    }

    @Test
    void allModelTexturesResolveInTheTargetGame() throws IOException {
        try (var jar = new JarFile(System.getProperty("vroomkit.jar"))) {
            for (var entry : jar.stream().map(java.util.jar.JarEntry::getName)
                    .filter(path -> path.startsWith("assets/vroomkit/models/") && path.endsWith(".json")).toList()) {
                var model = read(jar, entry.substring(0, entry.length() - 5));
                if (!model.has("textures")) continue;
                for (var value : model.getAsJsonObject("textures").entrySet()) {
                    String ref = value.getValue().getAsString();
                    if (ref.startsWith("#")) continue;
                    String[] id = ref.split(":", 2);
                    String path = "/assets/" + id[0] + "/textures/" + id[1] + ".png";
                    assertNotNull(RecipeTest.class.getResource(path), entry + " -> " + ref);
                }
            }
        }
    }

    @Test
    void recipeBookGuideAndItemModelsReferToTheSameProducts() throws IOException {
        try (var jar = new JarFile(System.getProperty("vroomkit.jar"))) {
            for (var item : RECIPES) {
                var unlock = read(jar, "data/vroomkit/advancement/recipes/" + item.name());
                String id = "vroomkit:" + item.name();
                assertEquals(id, unlock.getAsJsonObject("rewards").getAsJsonArray("recipes").get(0).getAsString());
                var material = unlock.getAsJsonObject("criteria").getAsJsonObject("material");
                assertEquals("minecraft:inventory_changed", material.get("trigger").getAsString());
                assertEquals(item.materials()[0], material.getAsJsonObject("conditions").getAsJsonArray("items")
                        .get(0).getAsJsonObject().get("items").getAsString());
                String path = "assets/vroomkit/";
                var model = read(jar, path + "items/" + item.name()).getAsJsonObject("model");
                var ref = model.get("model").getAsString();
                assertTrue(ref.startsWith("vroomkit:item/"));
                assertNotNull(jar.getEntry(path + "models/" + ref.substring("vroomkit:".length()) + ".json"));
                for (String lang : List.of("zh_cn", "en_us")) {
                    var keys = read(jar, path + "lang/" + lang);
                    assertTrue(keys.has("item.vroomkit." + item.name()));
                    assertTrue(keys.get("vroomkit.guide.recipe." + item.name()).getAsString()
                            .contains("× " + item.count() + "\n"));
                }
            }
        }
    }

    private static JsonObject read(JarFile jar, String name) throws IOException {
        var entry = jar.getEntry(name + ".json");
        assertNotNull(entry, name);
        try (var stream = jar.getInputStream(entry)) {
            return JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
