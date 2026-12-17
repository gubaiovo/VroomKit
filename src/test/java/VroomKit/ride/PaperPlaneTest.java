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
            assertTrue(RideMotion.bay(Vec3.ZERO, yaw, FIELD));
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

    private static void hold(PaperPlane plane, int keys, int ticks) {
        for (int i = 0; i < ticks; i++) plane.tick(keys);
    }

    private static PaperPlane level(int mode) {
        var plane = new PaperPlane(Vec3.ZERO, 0, FIELD);
        hold(plane, mode | FORWARD | BRAKE, 26);
        hold(plane, mode | FORWARD, 8);
        assertEquals(FLY, plane.pose().state());
        assertEquals(0, plane.pose().pitch());
        return plane;
    }

    @Test void manualControlsKeepTheirPitchAndGlideWhenSwitchingBack() {
        int[] keys = {FORWARD | BRAKE, FORWARD, 0, BRAKE, REVERSE, FORWARD | BRAKE | REVERSE};
        int[] pitch = {26, 0, -11, -11, -20, -20};
        for (int i = 0; i < keys.length; i++) {
            var plane = level(0);
            hold(plane, keys[i], 8);
            assertEquals(pitch[i], plane.pose().pitch());
        }
        var plane = level(AUTO_CRUISE);
        hold(plane, 0, 8);
        assertEquals(-11, plane.pose().pitch());
    }

    @Test void cruiseClimbsAndDescendsWithoutThrottleAndBrakesOnlyAfterLanding() {
        var p = new PaperPlane(Vec3.ZERO, 0, FIELD);
        hold(p, AUTO_CRUISE | BRAKE, 25);
        assertEquals(TAXI, p.pose().state());
        assertEquals(0, p.pose().speed());
        p = level(AUTO_CRUISE);
        double altitude = p.pose().at().y;
        hold(p, AUTO_CRUISE | REVERSE, 8);
        assertEquals(altitude, p.pose().at().y);
        assertEquals(0, p.pose().pitch());
        hold(p, AUTO_CRUISE | BRAKE, 8);
        assertEquals(26, p.pose().pitch());
        assertTrue(p.pose().at().y > altitude);
        hold(p, AUTO_CRUISE, 8);
        assertEquals(0, p.pose().pitch());
        hold(p, AUTO_CRUISE | FLY_DOWN, 8);
        assertEquals(-20, p.pose().pitch());
        for (int t = 0; t < 100 && p.pose().state() != LANDED; t++) p.tick(AUTO_CRUISE | FLY_DOWN);
        assertEquals(LANDED, p.pose().state());
        assertTrue(p.pose().speed() > 0);
        hold(p, AUTO_CRUISE | REVERSE, 8);
        assertEquals(0, p.pose().speed());
        assertEquals(0, p.pose().at().y);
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
        assertFalse(RideMotion.bay(Vec3.ZERO, 0, wall));
        var plane = new PaperPlane(Vec3.ZERO, 0, wall);
        for (int i = 0; i < 60; i++) plane.tick(FORWARD | BRAKE);
        assertEquals(BLOCKED, plane.pose().state());
        assertTrue(plane.pose().at().z <= 1.72);
    }
}
