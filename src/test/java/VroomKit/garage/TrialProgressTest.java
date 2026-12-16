package VroomKit.garage;

import VroomKit.challenge.TrialStatus;
import VroomKit.challenge.TrialStatus.Hint;
import VroomKit.motion.Chassis;
import VroomKit.motion.Chassis.Input;
import VroomKit.motion.Chassis.State;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TrialProgressTest {
    private static final CourseSite SITE = new CourseSite(BlockPos.ZERO, 0);
    private static final Input GO = new Input(2.0 / 3, 0, false);
    private static final Input LEFT = new Input(2.0 / 3, -1, false);
    private static final Input BRAKE = new Input(0, 0, true);
    private final TrialProgress trial = new TrialProgress(SITE);

    private static State car(double x, double z) { return State.parked(x, StopLight.TOP, z, 0); }

    private void first() { trial.step(car(4.91, 3.5), car(5.05, 3.5), true); }
    private void second() { trial.step(car(5.5, 2.08), car(5.5, 1.93), true); }

    private void waitAt(State pose, int ticks) {
        for (int i = 0; i < ticks; i++) trial.step(pose, pose, true);
    }

    @Test
    void aRealChassisCanFinishAtCruiseInEveryOrientation() {
        for (int turn = 0; turn < 4; turn++) {
            var site = new CourseSite(new BlockPos(-127, 82, 32), turn);
            var run = new TrialProgress(site);
            var road = site.road();
            assertEquals(9, road.size());
            State state = site.launch();
            assertTrue(Chassis.stable(state, road));
            for (int tick = 0; tick < 82; tick++) {
                var keys = tick < 26 ? GO : tick < 34 ? LEFT : tick < 37 ? GO :
                        tick < 45 ? LEFT : tick < 50 ? GO : BRAKE;
                var next = Chassis.advance(state, keys, road).state();
                assertTrue(site.contains(next));
                assertTrue(next.grounded());
                run.step(state, next, true);
                state = next;
            }
            assertTrue(StopLight.contains(site.finish(), state), state.toString());
            assertEquals(new TrialStatus(2, 20, Hint.DRIVE), run.status());
        }
    }

    @Test
    void neitherTheSecondBendNorTheTrayCanStandInForTheFirstBend() {
        second();
        assertEquals(new TrialStatus(0, 0, Hint.ORDER), trial.status());
        waitAt(car(3.5, 1.5), 30);
        assertFalse(trial.finished());
        first();
        first();
        assertEquals(1, trial.status().passed());
        waitAt(car(3.5, 1.5), 30);
        assertEquals(new TrialStatus(1, 0, Hint.ORDER), trial.status());
        second();
        assertEquals(2, trial.status().passed());
    }

    @Test
    void reverseMotionDiscontinuitiesAndWrongHeightsDoNotAdvance() {
        trial.step(car(5.1, 3.5), car(4.9, 3.5), true);
        assertEquals(new TrialStatus(0, 0, Hint.REVERSE), trial.status());
        trial.step(new State(4.95, StopLight.TOP, 3.5, Math.PI, -2, 0, true),
                new State(5.05, StopLight.TOP, 3.5, Math.PI, -2, 0, true), true);
        trial.step(car(4.95, 3.5), car(5.05, 3.5), false);
        trial.step(car(4, 3.5), car(5.5, 3.5), true);
        trial.step(car(4.95, 3.5), State.parked(5.05, .2, 3.5, 0), true);
        trial.step(car(4.95, 3.5), new State(5.05, StopLight.TOP, 3.5, 0, 2, -.1, false), true);
        assertEquals(0, trial.status().passed());
    }

    @Test
    void theFiniteGateUsesInterpolatedCrossingNotJustTheEndpoint() {
        trial.step(car(4.98, 2.96), car(5.14, 3.04), true);
        assertEquals(0, trial.status().passed());
        trial.step(car(4.94, 3.05), car(5.12, 2.95), true);
        assertEquals(1, trial.status().passed());
    }

    @Test
    void theFullCarMustRemainUprightAndStoppedForTwentyConsecutiveWorldTicks() {
        first();
        second();
        var tray = car(3.5, 1.5);
        waitAt(tray, 19);
        assertEquals(19, trial.status().held());
        trial.step(tray, tray, false);
        assertEquals(0, trial.status().held());
        waitAt(tray, 7);
        waitAt(car(3.76, 1.5), 1);
        assertEquals(0, trial.status().held());
        waitAt(tray, 18);
        waitAt(new State(3.5, StopLight.TOP, 1.5, 0, .05, 0, true), 1);
        waitAt(tray, 19);
        assertFalse(trial.finished());
        waitAt(tray, 1);
        assertTrue(trial.finished());
        trial.interrupt(Hint.RESET);
        waitAt(car(1.5, 3.5), 30);
        assertEquals(new TrialStatus(2, 20, Hint.DRIVE), trial.status());
    }

    @Test
    void bridgeApproachOnlyCountsAtDeckHeightAndInTheRightDirection() {
        var stage = VroomKit.challenge.Official.find("vroomkit:c02", 1);
        for (int turn = 0; turn < 4; turn++) {
            var site = new CourseSite(BlockPos.ZERO, turn, stage);
            var run = new TrialProgress(site);
            var dir = site.heading();
            int dx = dir.getStepX(), dz = dir.getStepZ();
            var tile = site.layout().tiles().get(4);
            double x = tile.x() + .5 - .5 * dx, z = tile.z() + .5 - .5 * dz;
            var tuning = site.car().tuning();
            for (double y : new double[]{StopLight.TOP, .25, 1.0625}) {
                var before = State.parked(x - .05 * dx, y, z - .05 * dz, 0, tuning);
                var after = State.parked(x + .05 * dx, y, z + .05 * dz, 0, tuning);
                run.step(after, before, true);
                assertEquals(0, run.status().passed());
                run.step(before, after, true);
                assertEquals(y == 1.0625 ? 1 : 0, run.status().passed());
            }
        }
    }

    @Test
    void theBoundaryUsesTheRotatedFootprintIncludingTheNose() {
        assertFalse(SITE.contains(car(7.8, .5)));
        assertTrue(SITE.contains(car(7.75, .5)));
        assertFalse(SITE.contains(State.parked(.5, StopLight.TOP, 4.8, 90)));
        assertFalse(SITE.contains(State.parked(.26, StopLight.TOP, 1.5, 45)));
        assertTrue(SITE.contains(car(.26, 1.5)));
    }
}
