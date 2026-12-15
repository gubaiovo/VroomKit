package VroomKit.challenge;

import VroomKit.challenge.Track.Layout;
import VroomKit.challenge.Track.Part;
import VroomKit.challenge.Track.Tile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static VroomKit.challenge.RouteJson.*;

/** Only this fixed catalog can open a challenge. It does not enumerate data packs or player files. */
public enum Official {
    C01("/vroomkit/challenges/c01.json");

    public record Manifest(String id, int version, Layout layout, List<Integer> checkpoints,
                           String car, String series, int cases, Map<Part, Integer> parts) {
        public Manifest {
            checkpoints = List.copyOf(checkpoints);
            parts = Map.copyOf(parts);
        }
    }

    private final Manifest manifest;
    private final List<Layout> orientations;

    Official(String path) {
        try (var stream = Official.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing built-in course " + path);
            var raw = stream.readNBytes(LIMIT + 1);
            require(raw.length <= LIMIT);
            manifest = validate(new String(raw, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var turns = new ArrayList<Layout>();
        var layout = manifest.layout();
        for (int i = 0; i < 4; i++) {
            turns.add(layout);
            layout = layout.clockwise();
        }
        orientations = List.copyOf(turns);
    }

    public Manifest manifest() { return manifest; }

    public Layout layout(int turns) { return orientations.get(turns); }

    /** C01 v1 supports only flat road modules, two signed corners and the short Sprout build. */
    static Manifest validate(String input) {
        var root = fields(parse(input), "format", "id", "title", "version", "sizeXYZ", "car",
                "track", "checkpoints", "props", "reward", "easterEgg");
        require(text(root.get("format")).equals("vroomkit.design.stage.v1"));
        String id = text(root.get("id"));
        int version = number(root.get("version"));
        require(id.equals("vroomkit:c01") && version == 1 && !text(root.get("title")).isBlank());
        array(root, "props", 0);
        require(root.get("easterEgg").isJsonNull());
        var size = array(root, "sizeXYZ", 3);
        var tiles = new ArrayList<Tile>();
        for (var element : array(root, "track", 9)) {
            var t = fields(element, "x", "z", "fromHalf", "toHalf", "item");
            require(number(t.get("fromHalf")) == 0 && number(t.get("toHalf")) == 0);
            tiles.add(new Tile(number(t.get("x")), number(t.get("z")), Part.fromId(text(t.get("item")))));
        }
        var layout = new Layout(number(size.get(0)), number(size.get(1)), number(size.get(2)), new Track(tiles));
        require(layout.width() == 8 && layout.height() == 3 && layout.depth() == 5);
        var gates = array(root, "checkpoints", 2).asList().stream().map(RouteJson::number).toList();
        require(gates.equals(IntStream.range(0, tiles.size()).filter(i -> tiles.get(i).part() == Part.CORNER)
                .boxed().toList()));

        var car = fields(root.get("car"), "id", "name", "board", "body", "tuning", "whole");
        String model = text(car.get("id"));
        require(model.equals("vroomkit:sprout") && !text(car.get("name")).isBlank()
                && text(car.get("board")).equals("short") && text(car.get("body")).equals("vroomkit:mint_bug"));
        require(car.get("whole").isJsonPrimitive() && car.getAsJsonPrimitive("whole").isBoolean()
                && car.get("whole").getAsBoolean());
        var tune = fields(car.get("tuning"), "tire", "drive", "spring");
        require(text(tune.get("tire")).equals("road") && text(tune.get("drive")).equals("even")
                && text(tune.get("spring")).equals("low"));

        var reward = fields(root.get("reward"), "case", "cases", "wholeCar", "parts");
        var series = text(reward.get("case"));
        int cases = number(reward.get("cases"));
        require(series.equals("vroomkit:starbridge_case") && cases == 1 && text(reward.get("wholeCar")).equals(model));
        require(reward.get("parts").isJsonObject());
        var expected = new EnumMap<Part, Integer>(Part.class);
        reward.getAsJsonObject("parts").entrySet().forEach(entry ->
                expected.put(Part.fromId(entry.getKey()), number(entry.getValue())));
        var bill = layout.track().bill();
        require(bill.equals(expected));
        return new Manifest(id, version, layout, gates, model, series, cases, bill);
    }
}
