package VroomKit.garage;

import VroomKit.control.DriveStatus.Notice;
import VroomKit.motion.Chassis;
import VroomKit.motion.Tires;
import java.util.List;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ContactTest {
    @Test void aBlockedPathTakesPriorityOverSurfaceAdvice() {
        var straight = new Chassis.Input(1, 0, false);
        var brake = new Chassis.Input(0, 0, true);
        var road = new AABB(-4, -1, -2, 4, 0, 2);
        var sand = Tires.Grip.ROAD_LOOSE;
        var start = Chassis.State.parked(0, 0, 0, 0);
        var flat = Chassis.advance(start, straight, List.of(road), sand);
        assertEquals(Notice.SOFT, CarRecovery.explain(flat, sand, straight));
        assertEquals(Notice.NONE, CarRecovery.explain(flat, sand, brake));
        assertEquals(Notice.NONE, CarRecovery.explain(flat, Tires.Grip.TREAD_LOOSE, straight));
        var wall = new AABB(.25, 0, -2, 3, 1, 2);
        var hit = Chassis.advance(start, straight, List.of(road, wall), sand);
        assertEquals(Notice.WALL, CarRecovery.explain(hit, sand, straight));
    }
}
