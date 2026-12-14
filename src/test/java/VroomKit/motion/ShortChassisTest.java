package VroomKit.motion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static VroomKit.motion.ShortChassis.*;
import static VroomKit.motion.ShortChassis.Contact.*;
import static org.junit.jupiter.api.Assertions.*;

class ShortChassisTest {
    private static final Input FORWARD = new Input(CRUISE / MAX_SPEED, 0, false);
    private static final Input FAST = new Input(1, 0, false);
    private static final Input BRAKE = new Input(1, 0, true);
    private static final Input REVERSE = new Input(-1, 0, false);
    private static final Input RIGHT = new Input(CRUISE / MAX_SPEED, 1, false);
    private static final Input COASTING = new Input(0, 0, false);
    private static final State ORIGIN = State.parked(0, 0, 0, 0);
    private static final AABB FLOOR = new AABB(-80, -1, -80, 80, 0, 80);
    private static final List<AABB> FLAT = List.of(FLOOR);

    private static State run(State s, Input input, int ticks, List<AABB> boxes) {
        for (int i = 0; i < ticks; i++) {
            s = advance(s, input, boxes).state();
            assertTrue(fits(s, boxes), "penetration at tick " + i + " " + s);
        }
        return s;
    }

    @Test
    void throttleBrakeCoastAndReverseHaveSeparateResponses() {
        assertThrows(IllegalArgumentException.class, () -> new Input(1.01, 0, false));
        assertThrows(IllegalArgumentException.class, () -> new Input(0, Double.NaN, false));
        var moving = run(ORIGIN, FORWARD, 10, FLAT);
        assertEquals(3, moving.speed(), 1e-8);
        assertEquals(3, run(moving, FORWARD, 20, FLAT).x() - moving.x(), 1e-8);
        var stopped = run(moving, BRAKE, 6, FLAT);
        assertEquals(0, stopped.speed(), 1e-8);
        assertTrue(stopped.x() - moving.x() < 0.46);
        assertTrue(run(moving, COASTING, 6, FLAT).speed() > 2);
        assertEquals(0, run(moving, COASTING, 40, FLAT).speed(), 1e-8);
        assertEquals(-2.25, run(moving, REVERSE, 16, FLAT).speed(), 1e-8);
        assertEquals(0, run(stopped, new Input(0, 1, false), 8, FLAT).yaw(), 1e-8);
        assertTrue(run(stopped, new Input(-1, 1, false), 8, FLAT).yaw() < 0);
    }

    @Test
    void steeringFollowsAnArcWithRotatingFootprint() {
        var moving = run(ORIGIN, FORWARD, 15, FLAT);
        var turn = run(moving, RIGHT, 8, FLAT);
        assertEquals(Math.PI / 2, turn.yaw(), 1e-8);
        assertEquals(3 / Math.toRadians(225), turn.z(), 0.0001);
        assertEquals(turn.z(), turn.x() - moving.x(), 1e-8);
        assertEquals(WIDTH / 2, turn.halfX(), 1e-8);
        assertEquals(LENGTH / 2, turn.halfZ(), 1e-8);
        assertEquals(turn, run(moving, RIGHT, 8, FLAT));
    }

    @Test
    void sweepFindsAnIntermediateCornerEvenWhenBothEndpointsAreClear() {
        var car = Footprint.at(Math.PI / 4);
        var post = new AABB(0.01, 0, 0.01, 0.02, 1, 0.02);
        assertFalse(car.overlaps(-1, 0, post));
        assertFalse(car.overlaps(1, 0, post));
        var impact = car.sweep(-1, 0, 2, 0, post);
        assertNotNull(impact);
        assertTrue(impact.fraction() > 0.35 && impact.fraction() < 0.45);
        assertFalse(car.overlaps(-1 + 2 * impact.fraction(), 0, post));
        assertTrue(car.overlaps(-1 + 2 * impact.fraction() + 1e-5, 0, post));
    }

    @Test
    void carpetsAndHalfStepsClimbButAWallStopsAndReleasesInReverse() {
        var boxes = List.of(FLOOR, new AABB(1, 0, -1, 2, 0.0625, 1),
                new AABB(3, 0, -1, 4, 0.5, 1), new AABB(4, 0, -1, 6, 1, 1),
                new AABB(6, 1, -1, 7, 2, 1));
        var approach = run(ORIGIN, FAST, 9, boxes);
        assertTrue(approach.x() + LENGTH / 2 < 1);
        assertEquals(0, approach.y());
        var atCarpet = run(approach, FAST, 1, boxes);
        assertTrue(atCarpet.x() + LENGTH / 2 > 1);
        assertEquals(0.0625, atCarpet.y());
        var atSlab = run(atCarpet, FAST, 12, boxes);
        assertEquals(0.5, atSlab.y());
        var stopped = run(atSlab, FAST, 15, boxes);
        assertEquals(5.75, stopped.x(), 1e-7);
        assertEquals(1, stopped.y());
        assertEquals(0, stopped.speed(), 1e-7);
        assertTrue(advance(stopped, FAST, boxes).contacts().contains(WALL));
        assertTrue(run(stopped, REVERSE, 6, boxes).x() < 5.55);
    }

    @Test
    void halfStepCannotPushTheRoofIntoALowOverhangOrThroughASplitWall() {
        var step = new AABB(1, 0, -2, 2, 0.5, 2);
        for (var roof : List.of(new AABB(0, 0.30, -1, 2, 0.4, 1),
                new AABB(1, 0.5, -2, 2, 1, 2), new AABB(1, 0.375, -2, 2, 0.65, 2))) {
            var boxes = List.of(FLOOR, step, roof);
            var s = run(ORIGIN, FORWARD, 36, boxes);
            assertEquals(0.75, s.x(), 1e-7);
            assertEquals(0, s.y());
        }
    }

    @Test
    void droppingKeepsMomentumInAirAndStopsAtTheFirstSupport() {
        var platform = List.of(FLOOR, new AABB(-1, 0, -2, 1, 1, 2));
        var s = run(State.parked(0, 1, 0, 0), FORWARD, 14, platform);
        assertFalse(s.grounded());
        var airborne = advance(s, new Input(-1, 1, true), platform).state();
        assertEquals(s.speed(), airborne.speed());
        assertEquals(0, airborne.yaw());
        assertTrue(airborne.y() < s.y() && airborne.y() > 0);
        int landings = 0;
        for (int i = 0; i < 20; i++) {
            var next = advance(s, FORWARD, platform);
            if (next.contacts().contains(LAND)) landings++;
            s = next.state();
            assertTrue(s.y() >= 0);
        }
        assertEquals(1, landings);
        assertTrue(s.grounded());
        assertEquals(0, s.y());
        assertEquals(0, s.verticalSpeed());
    }

    @Test
    void diagonalContactSlidesThenReversesOutOfTwoWalls() {
        var boxes = List.of(FLOOR, new AABB(0, 0, 0, 1, 2, 12), new AABB(1, 0, 0, 12, 2, 1));
        var start = State.parked(2.2, 0, 4, -135);
        var side = run(start, FORWARD, 18, boxes);
        var scrape = advance(side, FORWARD, boxes);
        assertTrue(scrape.contacts().contains(SLIDE));
        assertTrue(scrape.lateralSlip() > 0.03);
        assertEquals(side.x(), scrape.state().x(), 1e-7);
        assertTrue(scrape.state().z() < side.z());
        var corner = run(side, FORWARD, 30, boxes);
        assertEquals(1 + corner.halfX(), corner.x(), 1e-7);
        assertEquals(1 + corner.halfZ(), corner.z(), 1e-7);
        var stalled = advance(corner, FORWARD, boxes);
        assertTrue(stalled.contacts().contains(WALL));
        assertFalse(stalled.contacts().contains(SLIDE));
        assertEquals(0, stalled.lateralSlip());
        var free = run(corner, REVERSE, 15, boxes);
        assertTrue(free.x() > 2 && free.z() > 2);
        assertEquals(corner, run(start, FORWARD, 48, boxes.reversed()));
    }

    @Test
    void crossingAThinPanelDiagonallyStepsOnceAndLandsOnce() {
        var panel = List.of(FLOOR, new AABB(1, 0, -1, 2, 3.0 / 16, 1));
        var s = State.parked(0, 0, -0.75, 25);
        int steps = 0, landings = 0;
        for (int t = 0; t < 34; t++) {
            var frame = advance(s, FAST, panel);
            if (frame.contacts().contains(STEP)) {
                steps++;
                assertEquals(3.0 / 16, frame.rise());
            }
            if (frame.contacts().contains(LAND)) landings++;
            assertFalse(frame.contacts().contains(WALL));
            s = frame.state();
            assertTrue(fits(s, panel));
        }
        assertEquals(1, steps);
        assertEquals(1, landings);
        assertEquals(0, s.y());
    }

    @Test
    void fullSpeedOverAdjacentTilesDoesNotSkipOrBounce() {
        var tiles = new ArrayList<AABB>();
        for (int x = -2; x < 25; x++) tiles.add(new AABB(x, -1, -1, x + 1, 0, 1));
        var s = ORIGIN;
        for (int i = 0; i < 90; i++) {
            var frame = advance(s, FAST, tiles);
            assertTrue(frame.contacts().isEmpty());
            assertTrue(frame.state().grounded());
            s = frame.state();
        }
        assertEquals(MAX_SPEED, s.speed());
        assertTrue(s.x() > 18);
    }

    @Test
    void mixedSteeringAgainstPostsNeverLeavesTheEnclosure() {
        var blocks = new ArrayList<>(List.of(FLOOR,
                new AABB(-3, 0, -3, 3, 1, -2), new AABB(-3, 0, 2, 3, 1, 3),
                new AABB(-3, 0, -2, -2, 1, 2), new AABB(2, 0, -2, 3, 1, 2),
                new AABB(-0.5, 0, 0.6, 0.5, 1, 0.7), new AABB(1.45, 0, -1.45, 1.5, 1, -1.4)));
        var random = new Random(403);
        var s = ORIGIN;
        for (int i = 0; i < 300; i++) {
            Collections.shuffle(blocks, random);
            s = run(s, new Input(random.nextBoolean() ? 1 : -1, random.nextDouble(-1, 1), false), 15, blocks);
            assertTrue(Math.abs(s.x()) + s.halfX() <= 2 + 1e-7);
            assertTrue(Math.abs(s.z()) + s.halfZ() <= 2 + 1e-7);
            assertTrue(s.grounded());
        }
    }
}
