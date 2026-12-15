package VroomKit.challenge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

import static VroomKit.challenge.Track.Part.*;
import static org.junit.jupiter.api.Assertions.*;

class OfficialTest {
    @Test
    void c01KeepsTheSameGridDirectionsAndGateIndicesAfterFourTurns() {
        var stage = Official.C01;
        var plan = stage.manifest();
        assertEquals("vroomkit:c01", plan.id());
        assertEquals(1, plan.version());
        assertEquals(List.of(4, 6), plan.checkpoints());
        assertEquals(Map.of(LAUNCH, 1, STRAIGHT, 5, CORNER, 2, TRAY, 1), plan.parts());
        assertEquals("vroomkit:sprout", plan.car());
        assertEquals("vroomkit:starbridge_case", plan.series());
        assertEquals(1, plan.cases());
        int[][] starts = {{1, 3}, {1, 1}, {6, 1}, {3, 6}};
        int[][] goals = {{3, 1}, {3, 3}, {4, 3}, {1, 4}};
        for (int i = 0; i < 4; i++) {
            var layout = stage.layout(i);
            assertEquals(i % 2 == 0 ? 8 : 5, layout.width());
            assertEquals(i % 2 == 0 ? 5 : 8, layout.depth());
            assertEquals(3, layout.height());
            var tiles = layout.tiles();
            assertEquals(new Track.Tile(starts[i][0], starts[i][1], LAUNCH), tiles.getFirst());
            assertEquals(new Track.Tile(goals[i][0], goals[i][1], TRAY), tiles.getLast());
            assertEquals(plan.parts(), layout.track().bill());
            assertEquals(stage.layout((i + 1) % 4), layout.clockwise());
        }
        assertThrows(IndexOutOfBoundsException.class, () -> stage.layout(4));
    }

    @Test
    void rejectsInvalidGeometryAndCheckpointsBeforePlacement() {
        reject(t -> t.getAsJsonArray("track").remove(3));
        reject(t -> tile(t, 2).addProperty("x", 1));
        reject(t -> tile(t, 2).addProperty("x", 7));
        reject(t -> tile(t, 4).addProperty("item", STRAIGHT.id));
        reject(t -> tile(t, 1).addProperty("toHalf", 1));
        reject(t -> t.add("checkpoints", JsonParser.parseString("[6,4]")));
        reject(t -> t.add("checkpoints", JsonParser.parseString("[4,4]")));
        reject(t -> t.add("sizeXYZ", JsonParser.parseString("[4,3,5]")));
        reject(t -> t.add("props", JsonParser.parseString("[{}]")));
    }

    @Test
    void recomputesTheBillAndAllowsOnlyTheSupportedWholeCarAndSeries() {
        reject(t -> t.getAsJsonObject("car").addProperty("whole", false));
        reject(t -> t.getAsJsonObject("car").getAsJsonObject("tuning").addProperty("drive", "fast"));
        reject(t -> t.getAsJsonObject("reward").addProperty("cases", 2));
        reject(t -> t.getAsJsonObject("reward").addProperty("wholeCar", "vroomkit:other"));
        reject(t -> t.getAsJsonObject("reward").addProperty("case", "vroomkit:anything"));
        reject(t -> t.getAsJsonObject("reward").getAsJsonObject("parts").addProperty(STRAIGHT.id, 6));
        reject(t -> t.getAsJsonObject("reward").getAsJsonObject("parts").remove(CORNER.id));
        reject(t -> t.addProperty("version", 2));
        reject(t -> t.addProperty("id", "vroomkit:c02"));
        reject(t -> t.addProperty("script", "unsupported"));
    }

    @Test
    void copyingAnOfficialRouteProducesOnlyAReadOnlyDesign() {
        var design = copyRoute();
        var preview = RoutePreview.read(design.toString());
        assertEquals(Official.C01.manifest().parts(), preview.track().bill());
        assertEquals(1, Official.values().length);
        for (String key : List.of("official", "script", "reward", "world", "car", "account", "cases", "id")) {
            var extra = design.deepCopy();
            extra.addProperty(key, "vroomkit:c01");
            assertThrows(IllegalArgumentException.class, () -> RoutePreview.read(extra.toString()));
        }
        var part = design.getAsJsonArray("parts").get(1).getAsJsonObject();
        part.addProperty("reward", 1);
        assertThrows(IllegalArgumentException.class, () -> RoutePreview.read(design.toString()));
        part.remove("reward");
        part.addProperty("part", "vroomkit:series_key");
        assertThrows(IllegalArgumentException.class, () -> RoutePreview.read(design.toString()));
        assertThrows(IllegalArgumentException.class, () -> Official.validate(copyRoute().toString()));
        assertThrows(IllegalArgumentException.class, () -> RoutePreview.read(source().toString()));
        assertEquals(1, Official.values().length);
    }

    @Test
    void boundsAndStrictTypesApplyToEveryDocument() {
        for (String bad : List.of("{\"a\":1,\"a\":2}", "{\"a\":1.0}", "{\"a\":1e2}", "{} {}",
                "{\"a\":" + "[".repeat(30) + "]".repeat(30) + "}", " ".repeat(65536) + "{}")) {
            assertThrows(IllegalArgumentException.class, () -> RouteJson.parse(bad));
        }
        var design = copyRoute();
        design.addProperty("schema", "1");
        assertThrows(IllegalArgumentException.class, () -> RoutePreview.read(design.toString()));
        design.addProperty("schema", 1);
        design.addProperty("title", "§4hidden");
        assertThrows(IllegalArgumentException.class, () -> RoutePreview.read(design.toString()));
    }

    private static JsonObject copyRoute() {
        var input = JsonParser.parseString("""
                {"schema":1,"kind":"flat_route","workId":"sample","revision":1,"title":"C01","credit":"",
                 "parent":null,"requires":["vroomkit:flat_route_v1"]}
                """).getAsJsonObject();
        var parts = new JsonArray();
        var tiles = Official.C01.layout(0).tiles();
        for (var tile : tiles) {
            var part = new JsonObject();
            var offset = new JsonArray();
            offset.add(tile.dx(tiles.getFirst()));
            offset.add(0);
            offset.add(tile.dz(tiles.getFirst()));
            part.add("offset", offset);
            part.addProperty("part", tile.part().id);
            parts.add(part);
        }
        input.add("parts", parts);
        return input;
    }

    private static JsonObject source() {
        try (var stream = Official.class.getResourceAsStream("/vroomkit/challenges/c01.json")) {
            assertNotNull(stream);
            return JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static JsonObject tile(JsonObject root, int index) {
        return root.getAsJsonArray("track").get(index).getAsJsonObject();
    }

    private static void reject(Consumer<JsonObject> edit) {
        var root = source();
        edit.accept(root);
        assertThrows(IllegalArgumentException.class, () -> Official.validate(root.toString()));
    }
}
