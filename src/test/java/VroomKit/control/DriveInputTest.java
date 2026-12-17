package VroomKit.control;

import VroomKit.motion.Chassis;
import VroomKit.motion.Tuning;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static VroomKit.control.DriveInput.*;
import static org.junit.jupiter.api.Assertions.*;

class DriveInputTest {
    private final UUID token = UUID.randomUUID();

    @Test
    void ordinaryTurnsStayAtCruiseEvenWithFastGearing() {
        for (var drive : Tuning.Drive.values()) {
            var plain = new DriveInput(token, 1, FORWARD | RIGHT);
            assertEquals(Chassis.CRUISE, plain.motion(drive).throttle() * drive.speed, 1e-9);
            assertEquals(1, new DriveInput(token, 2, FORWARD | FAST).motion(drive).throttle());
        }
    }

    @Test
    void onlyOneCurrentOrderedCommandOrDrivingSampleIsAccepted() {
        for (int action : new int[]{CONFIRM, EXIT, PACK, SUSPEND, TIP, RECOVER, HORN}) {
            var packet = new DriveInput(token, 4, action);
            assertTrue(packet.validAfter(token, 3));
            assertFalse(packet.isMotion());
            assertFalse(new DriveInput(token, 4, action | FORWARD).validAfter(token, 3));
        }
        for (int keys : new int[]{-1, 1 << 16, VIEW_EDGE | NO_VIEW, TIP | RECOVER, CONFIRM | PACK}) {
            var bad = new DriveInput(token, 4, keys);
            assertFalse(bad.validAfter(token, 3));
            assertThrows(IllegalStateException.class, bad::motion);
        }
        var move = new DriveInput(token, 4, FORWARD | LEFT);
        assertTrue(move.validAfter(token, 3));
        assertFalse(move.validAfter(token, 4));
        assertFalse(move.validAfter(token, 5));
        assertFalse(move.validAfter(UUID.randomUUID(), 3));
    }

    @Test
    void cruiseAndDescentAreOrderedPlaneSamplesOnly() {
        for (int keys : new int[]{AUTO_CRUISE, AUTO_CRUISE | FLY_DOWN | LEFT, AUTO_CRUISE | REVERSE,
                AUTO_CRUISE | BRAKE | FORWARD | RIGHT}) {
            var input = new DriveInput(token, 8, keys);
            assertTrue(input.validFlightAfter(token, 7));
            assertFalse(input.validFlightAfter(token, 8));
            assertFalse(input.validFlightAfter(UUID.randomUUID(), 7));
            assertFalse(input.validAfter(token, 7));
            assertThrows(IllegalStateException.class, input::motion);
        }
        for (int bad : new int[]{FLY_DOWN, AUTO_CRUISE | RECOVER, AUTO_CRUISE | EXIT, AUTO_CRUISE | HORN,
                AUTO_CRUISE | PACK, AUTO_CRUISE | NO_VIEW, AUTO_CRUISE | FAST, -1}) {
            assertFalse(new DriveInput(token, 8, bad).validFlightAfter(token, 7));
        }
    }

    @Test
    void viewReportsNeverChangeThrottleOrSteering() {
        var normal = new DriveInput(token, 1, FORWARD | LEFT);
        for (int flag : new int[]{NO_VIEW, VIEW_EDGE}) {
            var sample = new DriveInput(token, 1, FORWARD | LEFT | flag);
            assertTrue(sample.isMotion());
            assertEquals(normal.motion(), sample.motion());
        }
    }

    @Test
    void opposingDirectionsCancelAndNormalThrottleIsCruiseSpeed() {
        assertEquals(new Chassis.Input(0, 0, false),
                new DriveInput(token, 1, FORWARD | REVERSE | LEFT | RIGHT).motion());
        assertEquals(new Chassis.Input(-1, -1, false), new DriveInput(token, 2, REVERSE | LEFT).motion());
        assertEquals(new Chassis.Input(1, 1, true),
                new DriveInput(token, 3, FORWARD | FAST | BRAKE | RIGHT).motion());
        assertEquals(Chassis.CRUISE, new DriveInput(token, 4, FORWARD).motion().throttle() * Chassis.MAX_SPEED);
    }
}
