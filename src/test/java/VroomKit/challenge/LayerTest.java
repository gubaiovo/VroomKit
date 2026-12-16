package VroomKit.challenge;

import VroomKit.challenge.Track.Prop;
import VroomKit.challenge.Track.Tile;
import VroomKit.motion.Chassis;
import VroomKit.motion.Tuning;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static VroomKit.challenge.Track.Part.*;
import static org.junit.jupiter.api.Assertions.*;

class LayerTest {
    static final List<Tile> ROAD = List.of(new Tile(0, 1, LAUNCH), new Tile(1, 1, SLOPE, 0, 1),
            new Tile(2, 1, SLOPE, 1, 2), new Tile(3, 1, BRIDGE, 2, 2), new Tile(4, 1, SLOPE, 2, 1),
            new Tile(5, 1, SLOPE, 1, 0), new Tile(6, 1, TRAY));
    static final Prop GRASS = new Prop(3, 0, 1, MEADOW);

    @Test
    void keepsRoadAndSceneryIndependentThroughRotation() {
        var track = new Track(ROAD, List.of(GRASS));
        assertEquals(1, track.bill().get(MEADOW));
        assertEquals(1, track.bill().get(BRIDGE));
        assertEquals(new Track(ROAD), track.roadOnly());
        var original = new Track.Layout(7, 4, 3, track);
        var turn = original.clockwise();
        assertEquals(new Prop(1, 0, 3, MEADOW), turn.track().props().getFirst());
        assertEquals(original, turn.clockwise().clockwise().clockwise());
        assertThrows(IllegalArgumentException.class, () -> new Track.Layout(7, 1, 3, track));
        assertThrows(IllegalArgumentException.class, () -> new Track(ROAD, List.of(GRASS, GRASS)));
        assertThrows(IllegalArgumentException.class, () -> new Track(ROAD, List.of(new Prop(1, 0, 1, MEADOW))));
        assertThrows(IllegalArgumentException.class, () -> new Track(ROAD, List.of(new Prop(3, 0, 1, LAMP))));
    }

    @Test
    void everyWheelbaseClimbsAndDescendsAcrossTheBridge() {
        for (var board : Tuning.Board.values()) for (var spring : Tuning.Spring.values()) {
            var tuning = Tuning.STOCK.withBoard(board).withSpring(spring);
            var track = new Track(ROAD, List.of(GRASS));
            var boxes = TrackShape.boxes(BlockPos.ZERO, track);
            var s = Chassis.State.parked(.5, TrackShape.THICKNESS, 1.5, 0, tuning);
            double peak = 0;
            for (int i = 0; i < 45; i++) {
                var frame = Chassis.advance(s, new Chassis.Input(2.0 / 3, 0, false), boxes);
                assertFalse(frame.contacts().contains(Chassis.Contact.WALL));
                s = frame.state();
                assertTrue(s.grounded());
                peak = Math.max(peak, s.y());
            }
            assertEquals(1 + TrackShape.THICKNESS, peak);
            assertEquals(TrackShape.THICKNESS, s.y());
            assertTrue(s.x() > 6 && s.x() < 7);
        }
    }

    @Test
    void requiresConnectedRampsAndSupportedRoofsEvenOverDoors() {
        assertThrows(IllegalArgumentException.class, () -> new Tile(0, 0, SLOPE, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> new Tile(0, 0, STRAIGHT, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new Prop(0, 0, 0, LAUNCH));
        assertThrows(IllegalArgumentException.class, () -> new Track(List.of(ROAD.getFirst(), ROAD.get(1),
                new Tile(2, 1, TRAY))));
        var wall = new Prop(0, 0, 0, WALL);
        var roof = new Prop(0, 2, 0, ROOF);
        var gate = new Prop(0, 2, 1, ROOF);
        assertDoesNotThrow(() -> new Track(ROAD, List.of(gate, roof, wall)));
        assertThrows(IllegalArgumentException.class, () -> new Track(ROAD, List.of(gate, roof)));
        assertThrows(IllegalArgumentException.class, () -> new Track(ROAD, List.of(gate, wall)));
    }
}
