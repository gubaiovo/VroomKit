package VroomKit.control;

import VroomKit.motion.ShortChassis;

/** Distances from the driver's feet to the model centre, in blocks. No chunk loading is implied. */
public record DrivingRange(int blocks) {
    public static final DrivingRange DEFAULT = new DrivingRange(24);
    public static final double WARNING = 4;
    private static final double MARGIN = ShortChassis.MAX_SPEED / ShortChassis.TICKS_PER_SECOND + 0.12;

    public enum Signal {
        CLEAR, WEAK, LIMIT, UNAVAILABLE;

        public boolean braking() {
            return this == LIMIT || this == UNAVAILABLE;
        }
    }

    public DrivingRange {
        if (blocks != 16 && blocks != 24 && blocks != 32) throw new IllegalArgumentException("Unsupported range");
    }

    public static double brakeAhead(double speed) {
        return ShortChassis.stoppingDistance(speed) + MARGIN;
    }

    public Signal signal(double distance, double speed, boolean canStop, boolean canSeeAhead) {
        if (!canStop) return Signal.UNAVAILABLE;
        double remaining = blocks - distance;
        if (remaining <= brakeAhead(speed)) return Signal.LIMIT;
        if (remaining <= WARNING || !canSeeAhead) return Signal.WEAK;
        return Signal.CLEAR;
    }

    public boolean reconnect(double distance) {
        return distance <= blocks - 2;
    }
}
