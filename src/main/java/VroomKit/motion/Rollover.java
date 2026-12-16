package VroomKit.motion;

import static VroomKit.motion.Chassis.*;

/** A half turn around the long axis. A sharp sustained turn at boost speed can also tip the car. */
public final class Rollover {
    private static final int DURATION = 9;
    private static final int TURN_TICKS = 4;
    private int steeringTicks;
    private int progress;
    private int direction;

    public boolean sharpTurn(State state, Input input) {
        int steer = (int) Math.signum(input.steering());
        if (!state.grounded() || Math.abs(state.speed()) < state.tuning().spring().tipSpeed || steer == 0 || input.brake()) {
            steeringTicks = 0;
        } else {
            if (steeringTicks * steer < 0) steeringTicks = 0;
            steeringTicks += steer;
        }
        return Math.abs(steeringTicks) >= TURN_TICKS;
    }

    public void start(boolean left) {
        direction = left ? -1 : 1;
        progress = 0;
    }

    public boolean active() {
        return direction != 0;
    }

    public boolean flipped() {
        return progress == DURATION;
    }

    public float step() {
        if (!active()) return 0;
        if (progress < DURATION) progress++;
        double t = (double) progress / DURATION;
        return (float) (direction * 180 * t * t * (3 - 2 * t));
    }

    public void reset() {
        progress = direction = steeringTicks = 0;
    }

    public static double height(float roll) {
        return height(roll, Tuning.STOCK);
    }

    public static double height(float roll, Tuning tuning) {
        double angle = Math.toRadians(roll);
        return Math.abs(Math.cos(angle)) * tuning.height() + Math.abs(Math.sin(angle)) * WIDTH;
    }
}
