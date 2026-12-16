package VroomKit.motion;

import java.util.HashSet;
import java.util.List;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static VroomKit.motion.Chassis.*;
import static VroomKit.motion.Tuning.*;
import static org.junit.jupiter.api.Assertions.*;

class TuningTest {
    private static final List<AABB> FLOOR = List.of(new AABB(-50, -1, -50, 50, 0, 50));
    private static final Input FULL = new Input(1, 0, false);

    @Test
    void exactlyTwentyFourSpecificationsSurviveControlAndRecovery() {
        var codes = new HashSet<Integer>();
        for (var board : Board.values()) for (var gear : Drive.values()) {
            for (var rubber : Tires.values()) for (var suspension : Spring.values()) {
                var tuning = new Tuning(board, gear, rubber, suspension);
                assertTrue(codes.add(tuning.code()));
                assertEquals(tuning, decode(tuning.code()));
                assertEquals(tuning, new Tuning(Board.fromId(board.id()), Drive.fromId(gear.id()),
                        Tires.fromId(rubber.id()), Spring.fromId(suspension.id())));
                var start = State.parked(0, 0, 0, 35, tuning);
                var state = advance(start, FULL, FLOOR).state();
                assertEquals(tuning, RecoveryTrail.stopped(state).tuning());
                assertTrue(stable(state, FLOOR));
            }
        }
        assertEquals(24, codes.size());
        assertEquals(STOCK, decode(0));
        assertEquals(STOCK.withTires(Tires.TREAD), decode(1));
        for (int code : new int[]{-1, 12, 15, 28, 31, 32, 256}) {
            assertThrows(IllegalArgumentException.class, () -> decode(code));
        }
    }

    @Test
    void gearingTradesEarlyPullForTopSpeed() {
        double first = 100, top = 0;
        for (var gear : Drive.values()) {
            var state = State.parked(0, 0, 0, 0, STOCK.withDrive(gear));
            for (int tick = 0; tick < 5; tick++) state = advance(state, FULL, FLOOR).state();
            assertTrue(state.speed() < first);
            first = state.speed();
            for (int tick = 0; tick < 30; tick++) state = advance(state, FULL, FLOOR).state();
            assertTrue(state.speed() > top);
            assertEquals(gear.speed, state.speed(), 1e-9);
            top = state.speed();
        }
    }

    @Test
    void longBoardTradesTightSteeringForAxleSupportAcrossAGap() {
        var shortCar = State.parked(0, 0, 0, 0);
        var longCar = State.parked(0, 0, 0, 0, STOCK.withBoard(Board.LONG));
        var gap = List.of(new AABB(-2, -1, -2, -.18, 0, 2), new AABB(.18, -1, -2, 2, 0, 2));
        assertFalse(stable(shortCar, gap));
        assertTrue(stable(longCar, gap));
        var wall = List.of(new AABB(.28, 0, -1, 1, 2, 1));
        assertTrue(fits(shortCar, wall));
        assertFalse(fits(longCar, wall));
        var turn = new Input(1, 1, false);
        assertTrue(advance(shortCar, turn, FLOOR).state().yaw() > advance(longCar, turn, FLOOR).state().yaw());
    }

    @Test
    void anAscendingRampIsNotACrestWhenTheBumperHasReachedTheNextStep() {
        var ramp = List.of(FLOOR.getFirst(), new AABB(-.12, 0, -1, .10, .125, 1),
                new AABB(.10, 0, -1, .2, .1875, 1), new AABB(.2, 0, -1, .4, .25, 1));
        var state = State.parked(0, .25, 0, 0);
        assertEquals(STOCK.clearance(), support(state, ramp).clearance());
        assertFalse(advance(state, FULL, ramp).contacts().contains(Contact.BOTTOM));
        var lip = List.of(FLOOR.getFirst(), new AABB(-.3, 0, -1, -.125, .4375, 1),
                new AABB(-.125, 0, -1, 0, .5, 1));
        assertEquals(STOCK.clearance(), support(State.parked(-.01, .5, 0, 0), lip).clearance());
    }

    @Test
    void aCrestBetweenTwoServerSamplesStillContactsTheSkidPlate() {
        var narrow = List.of(FLOOR.getFirst(), new AABB(-.172, 0, -1, .172, .0625, 1));
        var setup = STOCK.withBoard(Board.LONG).withDrive(Drive.DASH);
        var before = new State(-.12, .0625, 0, 0, FASTEST, 0, true, setup);
        var frame = advance(before, FULL, narrow);
        assertTrue(support(before, narrow).clearance() > 0);
        assertTrue(support(frame.state(), narrow).clearance() > 0);
        assertTrue(frame.contacts().contains(Contact.BOTTOM));
        assertEquals(.036 - .0625, frame.minClearance(), 1e-9);
        assertEquals(4, frame.maxLiftedWheels());
        assertTrue(frame.state().speed() < FASTEST);
    }

    @Test
    void highTravelClearsTheCrestButTipsEarlier() {
        var crest = List.of(FLOOR.getFirst(), new AABB(-.18, 0, -1, .18, .0625, 1));
        var low = STOCK.withBoard(Board.LONG);
        var high = low.withSpring(Spring.HIGH);
        var a = State.parked(0, .0625, 0, 0, low);
        var b = State.parked(0, .0625, 0, 0, high);
        assertTrue(advance(a, FULL, crest).contacts().contains(Contact.BOTTOM));
        assertFalse(advance(b, FULL, crest).contacts().contains(Contact.BOTTOM));
        assertEquals(4, support(a, crest).liftedWheels());
        assertEquals(0, support(b, crest).liftedWheels());
        assertFalse(stable(b, crest));
        assertTrue(stable(State.parked(0, .0625, 0, 0), crest));
        for (var setup : List.of(low, high)) {
            var turn = new Input(1, 1, false);
            var car = new State(0, 0, 0, 0, 3.8, 0, true, setup);
            var roll = new Rollover();
            for (int i = 0; i < 3; i++) assertFalse(roll.sharpTurn(car, turn));
            assertEquals(setup == high, roll.sharpTurn(car, turn));
        }
    }
}
