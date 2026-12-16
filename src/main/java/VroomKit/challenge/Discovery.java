package VroomKit.challenge;

import VroomKit.ride.RideKind;
import com.google.gson.JsonElement;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static VroomKit.challenge.RouteJson.*;

/** Optional discoveries belong to official stages, never to a player's copy of the geometry. */
public enum Discovery {
    RIPPLE("c02", RideKind.BOAT, 5, "#minecraft:planks", "minecraft:copper_ingot"),
    VANE("c03", RideKind.PLANE, 47, "minecraft:paper", "minecraft:feather");

    public final String stage;
    public final RideKind ride;
    public final int tile;
    public final List<String> ingredients;

    Discovery(String stage, RideKind ride, int tile, String first, String second) {
        this.stage = "vroomkit:" + stage;
        this.ride = ride;
        this.tile = tile;
        this.ingredients = List.of(first, second, "minecraft:iron_nugget", "minecraft:redstone");
    }

    public String source() { return "vroomkit:" + ride.id; }

    public UUID receipt(UUID course) {
        return UUID.nameUUIDFromBytes((source() + "/" + course).getBytes(StandardCharsets.UTF_8));
    }

    public static Discovery forStage(String id) {
        for (var prize : values()) if (prize.stage.equals(id)) return prize;
        return null;
    }

    public static Discovery forSource(String source) {
        for (var prize : values()) if (prize.source().equals(source)) return prize;
        return null;
    }

    static void verify(String stage, JsonElement data, Track track) {
        var prize = forStage(stage);
        if (prize == null) {
            require(data.isJsonNull());
            return;
        }
        var obj = fields(data, "item", "atXZ", "remakeAfterDiscovery");
        var location = array(obj, "atXZ", 2);
        require(text(obj.get("item")).equals(prize.source()) && track.tiles().size() > prize.tile);
        var mark = track.tiles().get(prize.tile);
        require(mark.x() == number(location.get(0)) && mark.z() == number(location.get(1)));
        require(array(obj, "remakeAfterDiscovery", 4).asList().stream().map(RouteJson::text).toList().equals(prize.ingredients));
        if (prize == RIPPLE) require(mark.part() == Track.Part.BRIDGE && mark.low() == 1);
        if (prize == VANE) require(mark.part() == Track.Part.STRAIGHT && mark.low() == 0
                && track.props().contains(new Track.Prop(mark.x(), 2, mark.z(), Track.Part.ROOF)));
    }
}
