package VroomKit.garage;

import VroomKit.motion.Chassis.State;
import net.minecraft.core.BlockPos;

/** Require continuous support for half a second. A pass, jump or overturned car cannot light the tray. */
final class StopLight {
    static final double TOP = VroomKit.challenge.TrackShape.THICKNESS;
    private int held;

    boolean update(boolean parked) {
        held = parked ? Math.min(held + 1, 10) : 0;
        return held == 10;
    }

    static boolean supported(BlockPos tray, State state) {
        return state.grounded() && Math.abs(state.y() - tray.getY() - TOP) < 1e-6;
    }

    static boolean fits(double offset, double halfSize) {
        return Math.abs(offset) + halfSize <= .5 + 1e-6;
    }

    static boolean contains(BlockPos tray, State state) {
        return supported(tray, state) && Math.abs(state.speed()) < .01
                && fits(state.x() - tray.getX() - .5, state.halfX())
                && fits(state.z() - tray.getZ() - .5, state.halfZ());
    }
}
