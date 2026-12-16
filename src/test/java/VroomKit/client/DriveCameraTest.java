package VroomKit.client;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DriveCameraTest {
    private static final Vec3 PIVOT = new Vec3(.5, .25, .5);
    private static final Vec3 CHASE = new Vec3(-.86, .94, .5);
    private static final AABB AREA = new AABB(PIVOT, CHASE).inflate(.075);

    @Test void clipsTheBoomBeforeAPanelAndLetsItPassUnderARoof() {
        var wall = new AABB(-1, 0, 0, 0, 2, 1);
        var roof = new AABB(-1, 2, 0, 1, 3, 1);
        double max = PIVOT.distanceTo(CHASE);
        assertEquals(max, DriveCamera.beforeObstacles(PIVOT, CHASE, AREA, List.of(roof), max));
        double stop = DriveCamera.beforeObstacles(PIVOT, CHASE, AREA, List.of(wall, roof), max);
        assertTrue(stop > .3 && stop < .5);
        assertEquals(.2, DriveCamera.beforeObstacles(PIVOT, CHASE, AREA, List.of(wall), .2));
        var near = new AABB(-1, 0, .55, .02, 2, 1);
        assertTrue(DriveCamera.beforeObstacles(PIVOT, CHASE, AREA, List.of(near), max) < .5);
    }
}
