package VroomKit.motion;

import java.util.List;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static VroomKit.motion.ShortChassis.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryTest {
    private final RecoveryTrail trail = new RecoveryTrail();
    private final State start = State.parked(0, 1, 0, 0);
    private final State middle = State.parked(1, 1, 0, 0);
    private final State end = State.parked(2, 1, 0, 0);

    @Test
    void allWheelCentersNeedSupportEvenWhenTheBodyFits() {
        var ground = new AABB(-1, 0, -1, 1, 1, 1);
        var ledge = new AABB(-0.14, 0, -1, 1, 1, 1);
        assertTrue(stable(start, List.of(ground)));
        assertTrue(fits(start, List.of(ledge)));
        assertFalse(stable(start, List.of(ledge)));
        assertTrue(stable(State.parked(0, 1, 0, 90), List.of(ledge)));
        assertFalse(stable(start, List.of(ground, new AABB(-1, 1.1, -1, 1, 2, 1))));
        var airborne = new State(0, 1, 0, 0, 1, -1, false);
        assertFalse(stable(airborne, List.of(ground)));
        assertThrows(IllegalArgumentException.class, () -> trail.remember(airborne));
    }

    @Test
    void rightsInPlaceOrBacktracksOnlyToRevalidatedPoints() {
        trail.remember(start);
        trail.remember(middle);
        trail.remember(end);
        assertEquals(end, trail.recover(end, true, s -> true).orElseThrow());
        assertEquals(middle, trail.recover(end, true, s -> !s.equals(end)).orElseThrow());
        assertEquals(middle, trail.latest().orElseThrow());
        assertTrue(trail.recover(middle, true, s -> false).isEmpty());
        assertEquals(middle, trail.latest().orElseThrow());
        assertEquals(start, trail.recover(middle, false, s -> true).orElseThrow());
        assertTrue(trail.recover(start, false, s -> s.x() > 0).isEmpty());
    }

    @Test
    void recoveryDoesNotRestoreThrottleOrInAirVelocity() {
        var moving = new State(1, 1, 0, 0, 4, 0, true);
        trail.remember(moving);
        var drop = new State(2, 0.2, 0, 0, 4, -3, false);
        assertEquals(middle, trail.recover(drop, false, s -> true).orElseThrow());
        assertEquals(middle, trail.recover(moving, true, s -> true).orElseThrow());
    }

    @Test
    void aNormalTurnIsStableAndOnlySustainedFastSteeringTipsTheCar() {
        var roll = new Rollover();
        var right = new Input(1, 1, false);
        var fast = new State(0, 1, 0, 0, MAX_SPEED, 0, true);
        for (int i = 0; i < 20; i++) {
            assertFalse(roll.sharpTurn(new State(0, 1, 0, 0, CRUISE, 0, true), right));
        }
        for (int i = 0; i < 3; i++) assertFalse(roll.sharpTurn(fast, right));
        assertFalse(roll.sharpTurn(fast, new Input(1, -1, false)));
        for (int i = 0; i < 3; i++) assertFalse(roll.sharpTurn(fast, right));
        assertTrue(roll.sharpTurn(fast, right));
        roll.start(false);
        assertTrue(roll.active());
        float angle = 0;
        for (int i = 0; i < 9; i++) {
            float next = roll.step();
            assertTrue(next > angle);
            assertTrue(Rollover.height(next) <= Math.hypot(WIDTH, HEIGHT) + 1e-9);
            angle = next;
        }
        assertTrue(roll.flipped());
        assertEquals(180, roll.step());
        assertEquals(HEIGHT, Rollover.height(angle), 1e-9);
        roll.reset();
        assertFalse(roll.active());
        assertEquals(0, roll.step());
    }
}
