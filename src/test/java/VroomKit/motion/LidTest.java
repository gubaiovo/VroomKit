package VroomKit.motion;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static VroomKit.motion.ShortChassis.*;
import static org.junit.jupiter.api.Assertions.*;

class LidTest {
    private final Lip east = new Lip(6, 0, 4, 1, 0);
    private final Input fast = new Input(1, 0, false);
    private final Input brake = new Input(0, 0, true);

    private static List<AABB> track(int tray) {
        var boxes = new ArrayList<AABB>();
        boxes.add(new AABB(0, -1, 0, 16, 0, 9));
        for (int i = 0; i < 8; i++) {
            boxes.add(new AABB(6 + i / 8.0, 0, 4, 6 + (i + 1) / 8.0, (i + 1) / 16.0, 5));
        }
        boxes.add(new AABB(tray, 0, 4, tray + 1, 1.0 / 16, 5));
        return boxes;
    }

    @Test
    void regularStopAndFastJumpFinishOnTwoDifferentTrays() {
        for (boolean jumping : List.of(false, true)) {
            int goal = jumping ? 9 : 8;
            var boxes = track(goal);
            var state = State.parked(3.5, 0, 4.5, 0);
            int launches = 0;
            boolean landed = false;
            double peak = 0;
            for (int tick = 1; tick <= 55; tick++) {
                var throttle = jumping ? fast : new Input(CRUISE / MAX_SPEED, 0, false);
                var input = tick <= (jumping ? 25 : 35) ? throttle : brake;
                var frame = advance(state, input, boxes, Tires.Grip.ROAD_FIRM, east);
                state = frame.state();
                peak = Math.max(peak, state.y());
                if (frame.contacts().contains(Contact.TAKEOFF)) launches++;
                if (frame.contacts().contains(Contact.LAND)) landed = true;
                assertFalse(frame.contacts().contains(Contact.WALL), "blocked at " + tick + " " + state);
                assertTrue(fits(state, boxes));
            }
            assertEquals(jumping ? 1 : 0, launches);
            assertEquals(jumping, peak > .6);
            assertTrue(landed && state.grounded());
            assertEquals(0, state.speed());
            assertEquals(goal + .5, state.x(), .24);
            assertEquals(1.0 / 16, state.y());
        }
    }

    @Test
    void brakingAnywhereInFlightStillParksOnTheSelectedTray() {
        for (int goal : List.of(8, 9)) {
            var boxes = track(goal);
            boolean jump = goal == 9;
            var gas = jump ? fast : new Input(CRUISE / MAX_SPEED, 0, false);
            for (int lift = jump ? 25 : 30; lift <= (jump ? 32 : 35); lift++) {
                var state = State.parked(3.5, 0, 4.5, 0);
                for (int tick = 1; tick <= 55; tick++) {
                    state = advance(state, tick <= lift ? gas : brake, boxes, Tires.Grip.ROAD_FIRM, east).state();
                }
                assertTrue(state.grounded() && state.speed() == 0);
                assertTrue(Math.abs(goal + .5 - state.x()) + state.halfX() <= .5, "braked after " + lift);
                assertEquals(1.0 / 16, state.y());
            }
        }
    }

    @Test
    void allFourHighEdgesWorkAwayFromTheWorldOrigin() {
        var boxes = List.of(new AABB(-21, 3, -43, -20, 3.5, -42));
        for (int angle = 0; angle < 360; angle += 90) {
            double yaw = Math.toRadians(angle);
            int dx = (int) Math.round(Math.cos(yaw)), dz = (int) Math.round(Math.sin(yaw));
            var marker = new Lip(-21, 3, -43, dx, dz);
            double x = -20.5 + .6 * dx, z = -42.5 + .6 * dz;
            var start = new State(x, 3.5, z, yaw, MAX_SPEED, 0, true);
            assertTrue(advance(start, fast, boxes, Tires.Grip.ROAD_FIRM, marker).contacts().contains(Contact.TAKEOFF));
            var offCenter = new State(x + .42 * dz, 3.5, z + .42 * dx, yaw, MAX_SPEED, 0, true);
            assertFalse(advance(offCenter, fast, boxes, Tires.Grip.ROAD_FIRM, marker).contacts().contains(Contact.TAKEOFF));
        }
    }

    @Test
    void releaseOnlyOccursOnTheHighEdgeInTheForwardDirection() {
        var start = new State(7.1, .5, 4.5, 0, MAX_SPEED, 0, true);
        var boxes = track(9);
        var frame = advance(start, fast, boxes, Tires.Grip.ROAD_FIRM, east);
        assertTrue(frame.contacts().contains(Contact.TAKEOFF));
        var state = frame.state();
        assertTrue(state.verticalSpeed() > 0 && !state.grounded());
        assertTrue(Math.hypot(state.speed(), state.verticalSpeed()) <= MAX_SPEED);
        for (var lip : List.of(new Lip(6, 0, 4, -1, 0), new Lip(6, 0, 4, 0, 1), new Lip(6, 1, 4, 1, 0))) {
            assertEquals(advance(start, fast, boxes), advance(start, fast, boxes, Tires.Grip.ROAD_FIRM, lip));
        }
        assertFalse(advance(start, brake, boxes, Tires.Grip.ROAD_FIRM, east).contacts().contains(Contact.TAKEOFF));
        assertThrows(IllegalArgumentException.class, () -> new Lip(0, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new State(0, 0, 0, 0, 0, 3, false));
    }

    @Test
    void upwardMotionStopsAtTheUndersideOfAnOverhangAndFallsBack() {
        var boxes = track(9);
        boxes.add(new AABB(7, .805, 4, 11, 1, 5));
        var state = new State(7.1, .5, 4.5, 0, MAX_SPEED, 0, true);
        boolean ceiling = false;
        for (int i = 0; i < 20; i++) {
            var frame = advance(state, i == 0 ? fast : brake, boxes, Tires.Grip.ROAD_FIRM, east);
            state = frame.state();
            ceiling |= frame.contacts().contains(Contact.LOW_CEILING);
            assertTrue(fits(state, boxes));
            assertTrue(state.y() <= .555 + 1e-9);
        }
        assertTrue(ceiling);
        assertTrue(state.grounded());
    }
}
