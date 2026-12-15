package VroomKit.challenge;

import VroomKit.challenge.LocalWork.*;
import VroomKit.motion.Tires;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

import static VroomKit.challenge.RouteJson.*;

/** Closed schemas, exact types and local coordinates. Never interpret paths, commands or registry names. */
public final class WorkCodec {
    private WorkCodec() {}

    public enum Issue { FORMAT, VERSION, FIELD, DEPENDENCY, PART, BOUNDS, PATH, IDENTITY, SHELL }

    public static final class Invalid extends IllegalArgumentException {
        public final Issue issue;

        Invalid(Issue issue) {
            super("Invalid local design: " + issue);
            this.issue = issue;
        }
    }

    static LocalWork read(String json) {
        try {
            var root = parse(json);
            if (!root.has("schema") || number(root.get("schema")) != 1) throw new Invalid(Issue.VERSION);
            var kind = text(root.get("kind"));
            switch (kind) {
                case "flat_route" -> checkFields(root, "parts");
                case "route_markers" -> checkFields(root, "points", "goal");
                case "car_shell" -> checkFields(root, "board", "paint", "tires", "pieces");
                default -> throw new Invalid(Issue.VERSION);
            }
            var requirements = array(root, "requires", -1);
            if (requirements.size() != 1 || !text(requirements.get(0)).equals("vroomkit:" + kind + "_v1")) {
                throw new Invalid(Issue.DEPENDENCY);
            }
            var design = switch (kind) {
                case "flat_route" -> road(root);
                case "route_markers" -> pins(root);
                case "car_shell" -> body(root);
                default -> throw new Invalid(Issue.VERSION);
            };
            Parent parent = null;
            if (!root.get("parent").isJsonNull()) {
                var entry = fields(root.get("parent"), "workId", "revision", "credit");
                parent = new Parent(key(entry), text(entry.get("credit")));
            }
            try {
                return new LocalWork(key(root), text(root.get("title")), text(root.get("credit")), parent, design);
            } catch (IllegalArgumentException bad) {
                throw new Invalid(Issue.IDENTITY);
            }
        } catch (Invalid rejected) {
            throw rejected;
        } catch (IllegalArgumentException | IllegalStateException bad) {
            throw new Invalid(Issue.FORMAT);
        }
    }

    private static void checkFields(JsonObject root, String... extra) {
        var keys = new ArrayList<>(List.of("schema", "kind", "requires", "workId", "revision", "title", "credit", "parent"));
        keys.addAll(List.of(extra));
        if (root.size() != keys.size() || !root.keySet().containsAll(keys)) throw new Invalid(Issue.FIELD);
    }

    private static Key key(JsonObject obj) {
        return new Key(text(obj.get("workId")), number(obj.get("revision")));
    }

    private static Road road(JsonObject root) {
        var tiles = new ArrayList<Track.Tile>();
        for (var entry : array(root, "parts", -1)) {
            var obj = fields(entry, "offset", "part");
            var offset = array(obj, "offset", 3);
            var part = text(obj.get("part"));
            Track.Part type;
            try {
                type = Track.Part.fromId(part);
            } catch (IllegalArgumentException bad) {
                throw new Invalid(Issue.PART);
            }
            try {
                require(number(offset.get(1)) == 0);
                tiles.add(new Track.Tile(number(offset.get(0)), number(offset.get(2)), type));
            } catch (IllegalArgumentException bad) {
                throw new Invalid(Issue.BOUNDS);
            }
        }
        try {
            return new Road(new Track(tiles));
        } catch (IllegalArgumentException bad) {
            throw new Invalid(Issue.PATH);
        }
    }

    private static Pins pins(JsonObject root) {
        var points = new ArrayList<Pin>();
        for (var entry : array(root, "points", -1)) {
            var xyz = array(fields(entry, "offset"), "offset", 3);
            points.add(new Pin(number(xyz.get(0)), number(xyz.get(1)), number(xyz.get(2))));
        }
        return new Pins(points, switch (text(root.get("goal"))) {
            case "stop" -> true;
            case "pass" -> false;
            default -> throw new Invalid(Issue.PATH);
        });
    }

    private static Body body(JsonObject root) {
        if (!text(root.get("board")).equals("vroomkit:short")) throw new Invalid(Issue.DEPENDENCY);
        var tires = switch (text(root.get("tires"))) {
            case "vroomkit:tire_road" -> Tires.ROAD;
            case "vroomkit:tire_tread" -> Tires.TREAD;
            default -> throw new Invalid(Issue.PART);
        };
        var pieces = new ArrayList<Piece>();
        for (var entry : array(root, "pieces", -1)) {
            var obj = fields(entry, "part", "stud", "turn");
            var xyz = array(obj, "stud", 3);
            String id = text(obj.get("part"));
            var part = java.util.Arrays.stream(Part.values()).filter(p -> ("vroomkit:" + p.key()).equals(id))
                    .findFirst().orElseThrow(() -> new Invalid(Issue.PART));
            pieces.add(new Piece(part, number(xyz.get(0)), number(xyz.get(2)), number(xyz.get(1)), number(obj.get("turn"))));
        }
        try {
            return new Body(new Shell(pieces), text(root.get("paint")), tires);
        } catch (IllegalArgumentException bad) {
            throw new Invalid(Issue.SHELL);
        }
    }

    private static JsonObject identity(Key key, String credit) {
        var obj = new JsonObject();
        obj.addProperty("workId", key.workId());
        obj.addProperty("revision", key.revision());
        obj.addProperty("credit", credit);
        return obj;
    }

    private static JsonObject xyz(String name, int x, int y, int z) {
        var obj = new JsonObject();
        var xyz = new JsonArray();
        xyz.add(x);
        xyz.add(y);
        xyz.add(z);
        obj.add(name, xyz);
        return obj;
    }

    static String write(LocalWork work) {
        var root = identity(work.key(), work.credit());
        root.addProperty("schema", 1);
        root.addProperty("kind", work.design().kind());
        root.addProperty("title", work.title());
        var parent = work.parent();
        root.add("parent", parent == null ? JsonNull.INSTANCE : identity(parent.key(), parent.credit()));
        var dependencies = new JsonArray();
        dependencies.add("vroomkit:" + work.design().kind() + "_v1");
        root.add("requires", dependencies);
        var pieces = new JsonArray();
        switch (work.design()) {
            case Road road -> {
                for (var tile : road.track().tiles()) {
                    var part = xyz("offset", tile.x(), 0, tile.z());
                    part.addProperty("part", tile.part().id);
                    pieces.add(part);
                }
                root.add("parts", pieces);
            }
            case Pins pins -> {
                for (var pin : pins.points()) pieces.add(xyz("offset", pin.x(), pin.y(), pin.z()));
                root.add("points", pieces);
                root.addProperty("goal", pins.stop() ? "stop" : "pass");
            }
            case Body body -> {
                root.addProperty("board", "vroomkit:short");
                root.addProperty("paint", body.paint());
                root.addProperty("tires", "vroomkit:" + body.tires().item);
                for (var piece : body.shell().pieces()) {
                    var part = xyz("stud", piece.x(), piece.y(), piece.z());
                    part.addProperty("part", "vroomkit:" + piece.part().key());
                    part.addProperty("turn", piece.turn());
                    pieces.add(part);
                }
                root.add("pieces", pieces);
            }
        }
        return root.toString();
    }
}
