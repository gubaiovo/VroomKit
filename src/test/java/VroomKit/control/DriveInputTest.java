package VroomKit.control;

import VroomKit.motion.ShortChassis;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static VroomKit.control.DriveInput.*;
import static org.junit.jupiter.api.Assertions.*;

class DriveInputTest {
    private final UUID token = UUID.randomUUID();

    @Test
    void onlyOneCurrentOrderedCommandOrDrivingSampleIsAccepted() {
        assertTrue(new DriveInput(token, 4, CONFIRM).validAfter(token, 3));
        assertTrue(new DriveInput(token, 4, EXIT).validAfter(token, 3));
        assertTrue(new DriveInput(token, 4, PACK).validAfter(token, 3));
        for (int keys : new int[]{-1, 1 << 16, EXIT | FORWARD, CONFIRM | PACK}) {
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
    void opposingDirectionsCancelAndNormalThrottleIsCruiseSpeed() {
        assertEquals(new ShortChassis.Input(0, 0, false),
                new DriveInput(token, 1, FORWARD | REVERSE | LEFT | RIGHT).motion());
        assertEquals(new ShortChassis.Input(-1, -1, false), new DriveInput(token, 2, REVERSE | LEFT).motion());
        assertEquals(new ShortChassis.Input(1, 1, true),
                new DriveInput(token, 3, FORWARD | FAST | BRAKE | RIGHT).motion());
        assertEquals(ShortChassis.CRUISE, new DriveInput(token, 4, FORWARD).motion().throttle() * ShortChassis.MAX_SPEED);
    }
}
