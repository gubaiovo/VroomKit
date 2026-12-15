package VroomKit.challenge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static VroomKit.challenge.RouteJson.*;

/** IDs and quantities are versioned. An unavailable catalog cannot start another draw. */
public enum Starbridge {
    STAR_CORNER(4), STAR_STRAIGHT(4), STAR_LAMP(1), COMET(1), PAPER_MOON(1);

    public static final String POOL = "vroomkit:starbridge_v1";
    public static final String KEY = "series_key";
    public static final List<Starbridge> ALL = List.of(values());
    public final String item;
    public final int count;

    Starbridge(int count) {
        this.item = name().toLowerCase(Locale.ROOT);
        this.count = count;
    }

    public boolean car() { return this == COMET || this == PAPER_MOON; }

    public static Starbridge from(String item) {
        return Arrays.stream(values()).filter(s -> s.item.equals(item)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown series item"));
    }

    public static boolean available() {
        return valid(Starbridge.class.getResourceAsStream("/vroomkit/series/starbridge_v1.json"));
    }

    static boolean valid(InputStream stream) {
        if (stream == null) return false;
        try (stream) {
            var data = stream.readNBytes(LIMIT + 1);
            if (data.length > LIMIT) return false;
            var obj = fields(parse(new String(data, StandardCharsets.UTF_8)),
                    "pool", "version", "key", "box", "method", "options");
            require(POOL.equals(text(obj.get("pool"))) && number(obj.get("version")) == 1);
            require(("vroomkit:" + KEY).equals(text(obj.get("key"))));
            require("vroomkit:starbridge_case".equals(text(obj.get("box"))));
            require("uniform_without_replacement_cycle".equals(text(obj.get("method"))));
            var options = array(obj, "options", ALL.size());
            for (var item : ALL) {
                var option = fields(options.get(item.ordinal()), "item", "count");
                require(("vroomkit:" + item.item).equals(text(option.get("item"))));
                require(number(option.get("count")) == item.count);
            }
            return true;
        } catch (IOException | IllegalArgumentException error) {
            return false;
        }
    }
}
