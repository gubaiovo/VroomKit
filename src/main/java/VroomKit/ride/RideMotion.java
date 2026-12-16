package VroomKit.ride;

/** One fixed server tick per sample, regardless of packet rate or frame rate. */
public interface RideMotion {
    RidePose pose();
    void tick(int keys);

    static double approach(double from, double to, double amount) {
        return from + Math.clamp(to - from, -amount, amount);
    }

    static int axis(int keys, int positive, int negative) {
        return ((keys & positive) != 0 ? 1 : 0) - ((keys & negative) != 0 ? 1 : 0);
    }
}
