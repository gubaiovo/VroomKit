package VroomKit.ride;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static VroomKit.control.DriveInput.*;
import static VroomKit.ride.RidePose.State.*;
import static org.junit.jupiter.api.Assertions.*;

class PaperPlaneTest {
    private static final RideMotion.Terrain FIELD = new RideMotion.Terrain() {
        public boolean supports(Vec3 p, double r) { return p.y == 0; }
        public boolean free(AABB box) { return box.minY >= 0; }
    };

    @Test void aBankedCircuitCanGlideDownAndStopOnTheWheelLine() {
        for (int yaw : new int[]{90, 0, -90, 180}) {
            var plane = new PaperPlane(Vec3.ZERO, yaw, FIELD);
            assertTrue(PaperPlane.runway(Vec3.ZERO, yaw, FIELD));
            for (int t = 0; t < 12; t++) plane.tick(FORWARD | BRAKE);
            assertEquals(TAXI, plane.pose().state());
            for (int t = 0; t < 42; t++) plane.tick(FORWARD | BRAKE);
            assertTrue(plane.pose().at().y > 3);
            for (int t = 0; t < 45; t++) plane.tick(FORWARD | LEFT);
            assertTrue(plane.pose().yaw() < yaw - 150 && plane.pose().bank() < 0);
            for (int t = 0; t < 120; t++) plane.tick(REVERSE);
            assertEquals(LANDED, plane.pose().state(), plane.pose().toString());
            assertEquals(0, plane.pose().at().y);
            assertEquals(0, plane.pose().speed());
        }
    }

    @Test void warnsBeforeTheBoundaryAndNeverTestsRemoteTerrain() {
        var plane = new PaperPlane(Vec3.ZERO, 0, new RideMotion.Terrain() {
            public boolean supports(Vec3 p, double radius) { return p.y == 0; }
            public boolean free(AABB b) { assertTrue(b.maxZ <= PaperPlane.RANGE + .79); return true; }
        });
        boolean warned = false;
        for (int i = 0; i < 200; i++) {
            plane.tick(FORWARD | BRAKE);
            if (plane.pose().state() == LIMIT) warned = true;
        }
        assertTrue(warned);
        assertEquals(EDGE, plane.pose().state());
        assertTrue(plane.pose().at().z <= PaperPlane.RANGE);
        assertEquals(0, plane.pose().speed());
    }

    @Test void aLowBeamPreventsLaunchAndAnObstacleStopsTheWings() {
        var wall = new RideMotion.Terrain() {
            public boolean supports(Vec3 p, double radius) { return p.y == 0; }
            public boolean free(AABB box) { return box.maxZ <= 2.5; }
        };
        assertFalse(PaperPlane.runway(Vec3.ZERO, 0, wall));
        var plane = new PaperPlane(Vec3.ZERO, 0, wall);
        for (int i = 0; i < 60; i++) plane.tick(FORWARD | BRAKE);
        assertEquals(BLOCKED, plane.pose().state());
        assertTrue(plane.pose().at().z <= 1.72);
    }
}
