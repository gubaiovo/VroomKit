package VroomKit.motion;

/** Both compounds use the same diameter. Surface grip is sampled at the actual wheel centres. */
public enum Tires {
    ROAD(0, "tire_road", Grip.ROAD_FIRM, Grip.ROAD_LOOSE),
    TREAD(1, "tire_tread", Grip.TREAD_FIRM, Grip.TREAD_LOOSE);

    public static final int RULES = 1;
    public static final float RADIUS = .055f;

    public enum Grip {
        ROAD_FIRM(1, 1, 1),
        ROAD_LOOSE(.52, .62, .76),
        TREAD_FIRM(.90, .96, .76),
        TREAD_LOOSE(.96, .95, .94);

        final double acceleration, speed, steering;

        Grip(double acceleration, double speed, double steering) {
            this.acceleration = acceleration;
            this.speed = speed;
            this.steering = steering;
        }
    }

    public final int code;
    public final String item;
    private final Grip firm, loose;

    Tires(int code, String item, Grip firm, Grip loose) {
        this.code = code;
        this.item = item;
        this.firm = firm;
        this.loose = loose;
    }

    public Grip grip(boolean onLooseSurface) {
        return onLooseSurface ? loose : firm;
    }

    public String id() {
        return "vroomkit:" + item;
    }

    public static Tires fromId(String id) {
        for (var tire : values()) if (tire.id().equals(id)) return tire;
        throw new IllegalArgumentException("Unknown tire ID");
    }

    public static Tires decode(int code) {
        for (var tire : values()) if (tire.code == code) return tire;
        throw new IllegalArgumentException("Unknown tire code");
    }
}
