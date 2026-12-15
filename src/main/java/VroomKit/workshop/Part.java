package VroomKit.workshop;

import java.util.Arrays;
import java.util.Locale;

/** Dimensions in short-chassis studs and plate layers. Codes are stable on disk. */
public enum Part {
    BRICK(1, 2, 2, 2),
    TILE(2, 2, 2, 1),
    SLOPE(3, 2, 2, 2),
    CURVE_SHELL(4, 4, 3, 2),
    WINDOW(5, 4, 1, 1),
    LIGHT(6, 1, 1, 1),
    STICKER(7, 2, 1, 1);

    final int code;
    public final int width;
    public final int length;
    public final int height;

    Part(int code, int width, int length, int height) {
        this.code = code;
        this.width = width;
        this.length = length;
        this.height = height;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    static Part decode(int code) {
        return Arrays.stream(values()).filter(p -> p.code == code).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown part"));
    }
}
