package VroomKit.control;

import VroomKit.motion.Chassis;
import VroomKit.motion.Tuning;
import java.util.List;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static VroomKit.control.DrivingRange.Signal.*;
import static VroomKit.motion.Chassis.*;
import static org.junit.jupiter.api.Assertions.*;

class DrivingRangeTest {
    private static final List<AABB> GROUND = List.of(new AABB(-50, -1, -50, 50, 0, 50));

    @Test
    void allRangesWarnThenStopBeforeTheLimitAtFullSpeedInBothDirections() {
        for (int limit : new int[]{16, 24, 32}) {
            var range = new DrivingRange(limit);
            for (int direction : new int[]{1, -1}) {
                var state = State.parked(0, 0, 0, 0, Tuning.STOCK.withDrive(Tuning.Drive.DASH));
                boolean warned = false;
                boolean braking = false;
                for (int tick = 0; tick < 420; tick++) {
                    var signal = range.signal(Math.abs(state.x()), state.speed(), true, true);
                    if (signal == WEAK) warned = true;
                    if (signal.braking()) {
                        assertTrue(warned);
                        braking = true;
                    }
                    state = Chassis.advance(state, new Input(direction, 0, braking), GROUND).state();
                    assertTrue(Math.abs(state.x()) < limit);
                }
                assertTrue(braking);
                assertEquals(0, state.speed());
                assertTrue(Math.abs(state.x()) > limit - 1);
                assertFalse(range.reconnect(Math.abs(state.x())));
                assertTrue(range.reconnect(limit - 3));
            }
        }
    }

    @Test
    void aMissingChunkOrMissingTrackingOverridesDistance() {
        var range = DrivingRange.DEFAULT;
        assertEquals(CLEAR, range.signal(3, MAX_SPEED, true, true));
        assertEquals(WEAK, range.signal(3, MAX_SPEED, true, false));
        assertEquals(UNAVAILABLE, range.signal(3, MAX_SPEED, false, false));
        assertEquals(UNAVAILABLE, range.signal(3, MAX_SPEED, false, true));
        assertThrows(IllegalArgumentException.class, () -> new DrivingRange(48));
    }
}
