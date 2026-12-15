package VroomKit.motion;

import java.util.List;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static VroomKit.motion.ShortChassis.*;
import static org.junit.jupiter.api.Assertions.*;

class TiresTest {
    private final List<AABB> flat = List.of(new AABB(-20, -1, -20, 20, 0, 20));
    private final Input forward = new Input(CRUISE / MAX_SPEED, 0, false);
    private final State start = State.parked(0, 0, 0, 0);

    @Test
    void stockOnFirmMatchesTheOriginalStepAndTurnsTighter() {
        var road = start;
        var tread = start;
        for (int tick = 0; tick < 26; tick++) {
            var input = tick < 18 ? forward : new Input(forward.throttle(), 1, false);
            var step = advance(road, input, flat, Tires.ROAD.grip(false));
            assertEquals(advance(road, input, flat), step);
            road = step.state();
            tread = advance(tread, input, flat, Tires.TREAD.grip(false)).state();
            assertEquals(road.y(), tread.y());
            assertTrue(road.grounded() && tread.grounded());
        }
        assertEquals(Math.PI / 2, road.yaw(), 1e-7);
        assertTrue(tread.yaw() < road.yaw() - .3);
    }

    @Test
    void looseUphillCrossesTheSameStepSoonerWithTread() {
        var slope = List.of(flat.getFirst(), new AABB(1, 0, -1, 2, .5, 1),
                new AABB(2, 0, -1, 8, 1, 1));
        var road = start;
        var tread = start;
        for (int tick = 0; tick < 21; tick++) {
            road = advance(road, forward, slope, Tires.ROAD.grip(true)).state();
            tread = advance(tread, forward, slope, Tires.TREAD.grip(true)).state();
        }
        assertEquals(.5, road.y());
        assertEquals(1, tread.y());
        assertTrue(tread.x() - road.x() > .8);
    }

    @Test
    void everyGripUsesTheSameBrakeAndCannotAffectAnAirborneCar() {
        var moving = new State(0, 0, 0, .2, MAX_SPEED, 0, true);
        var stop = new Input(0, 0, true);
        var falling = new State(0, 1, 0, .2, 2, -.5, false);
        for (var grip : Tires.Grip.values()) {
            assertEquals(advance(moving, stop, flat), advance(moving, stop, flat, grip));
            assertEquals(advance(falling, forward, flat), advance(falling, forward, flat, grip));
        }
    }

    @Test
    void onlyTheTwoCataloguedSetsCanBeDecoded() {
        assertEquals(2, Tires.values().length);
        for (var set : Tires.values()) {
            assertSame(set, Tires.fromId(set.id()));
            assertSame(set, Tires.decode(set.code));
        }
        assertThrows(IllegalArgumentException.class, () -> Tires.decode(256));
        assertThrows(IllegalArgumentException.class, () -> Tires.fromId("tire_road"));
    }
}
