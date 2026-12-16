package VroomKit.motion;

import java.util.Objects;

/** The complete driving specification. A shell, paint and ownership never enter the solver. */
public record Tuning(Board board, Drive drive, Tires tires, Spring spring) {
    public static final int RULES = 2;
    public static final Tuning STOCK = standard(Board.SHORT, Tires.ROAD);

    public enum Board {
        SHORT("short", 14, .50, 4.70 / 16),
        LONG("long", 18, .625, 6.70 / 16);

        public final String key;
        public final int studs;
        public final double length, wheelbase, radius;

        Board(String key, int studs, double length, double wheelbase) {
            this.key = key;
            this.studs = studs;
            this.length = length;
            this.wheelbase = wheelbase;
            this.radius = wheelbase / Math.tan(Math.toRadians(22.5));
        }

        public String id() { return "vroomkit:" + key; }
        public String item() { return "board_" + key; }
        public static Board fromId(String id) {
            for (var part : values()) if (part.id().equals(id)) return part;
            throw new IllegalArgumentException("Unknown board");
        }
    }

    public enum Drive {
        CLIMB("drive_climb", 3.6, 9.2),
        EVEN("drive_even", 4.5, 6),
        DASH("drive_dash", 5.4, 4.1);

        public final String item;
        public final double speed, acceleration;

        Drive(String item, double speed, double acceleration) {
            this.item = item;
            this.speed = speed;
            this.acceleration = acceleration;
        }

        public String id() { return "vroomkit:" + item; }
        public static Drive fromId(String id) {
            for (var part : values()) if (part.id().equals(id)) return part;
            throw new IllegalArgumentException("Unknown transmission");
        }
    }

    public enum Spring {
        LOW("spring_low", 0, 1, 4.05),
        HIGH("spring_high", .036, .935, 3.52);

        public final String item;
        public final double lift, steering, tipSpeed;

        Spring(String item, double lift, double steering, double tipSpeed) {
            this.item = item;
            this.lift = lift;
            this.steering = steering;
            this.tipSpeed = tipSpeed;
        }

        public String id() { return "vroomkit:" + item; }
        public static Spring fromId(String id) {
            for (var part : values()) if (part.id().equals(id)) return part;
            throw new IllegalArgumentException("Unknown suspension");
        }
    }

    public Tuning {
        Objects.requireNonNull(board);
        Objects.requireNonNull(drive);
        Objects.requireNonNull(tires);
        Objects.requireNonNull(spring);
    }

    public static Tuning standard(Board board, Tires tires) {
        return new Tuning(board, Drive.EVEN, tires, Spring.LOW);
    }

    public double height() { return Chassis.HEIGHT + spring.lift; }
    public double clearance() { return .036 + spring.lift; }
    public double stepHeight() { return Chassis.MAX_STEP + spring.lift; }

    public Tuning withBoard(Board b) { return new Tuning(b, drive, tires, spring); }
    public Tuning withDrive(Drive d) { return new Tuning(board, d, tires, spring); }
    public Tuning withTires(Tires t) { return new Tuning(board, drive, t, spring); }
    public Tuning withSpring(Spring s) { return new Tuning(board, drive, tires, s); }

    /** Wire values retain the two old tire codes. Persistent records use item names. */
    public int code() {
        int gear = switch (drive) { case EVEN -> 0; case CLIMB -> 1; case DASH -> 2; };
        return tires.code | (spring == Spring.HIGH ? 2 : 0) | gear << 2 | (board == Board.LONG ? 16 : 0);
    }

    public static Tuning decode(int code) {
        if ((code & ~31) != 0) throw new IllegalArgumentException("Unknown chassis options");
        var gear = switch (code >> 2 & 3) {
            case 0 -> Drive.EVEN;
            case 1 -> Drive.CLIMB;
            case 2 -> Drive.DASH;
            default -> throw new IllegalArgumentException("Unknown transmission");
        };
        return new Tuning((code & 16) == 0 ? Board.SHORT : Board.LONG, gear,
                Tires.decode(code & 1), (code & 2) == 0 ? Spring.LOW : Spring.HIGH);
    }
}
