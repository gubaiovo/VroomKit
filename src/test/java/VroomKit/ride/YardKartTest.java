package VroomKit.ride;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static VroomKit.control.DriveInput.*;
import static VroomKit.ride.RidePose.State.*;
import static org.junit.jupiter.api.Assertions.*;

class YardKartTest {
    private static final Vec3 START = new Vec3(.5, 0, .5);
    private record Yard(double height, double floorEnds, double wall) implements RideMotion.Terrain {
        public boolean supports(Vec3 p, double r) { return p.y == 0 && p.z + r <= floorEnds; }
        public boolean free(AABB box) { return box.minY >= 0 && box.maxY <= height && box.maxZ <= wall; }
    }

    private static final Yard OPEN = new Yard(2, 50, 50);

    @Test void checksTheWholeBayInEveryHeadingAndUsesAnUnscaledSeat() {
        assertEquals(1, RideKind.KART.scale);
        for (int angle : new int[]{0, 90, 180, -90}) {
            assertTrue(RideMotion.bay(START, angle, OPEN));
            assertFalse(RideMotion.bay(START, angle, new Yard(1.8, 50, 50)));
        }
        assertTrue(RideMotion.bay(START, 0, new Yard(2, 4, 4)));
        assertFalse(RideMotion.bay(START, 0, new Yard(2, 3, 4)));
        assertFalse(RideMotion.bay(START, 0, new Yard(2, 4, 3)));
    }

    @Test void steersAtWalkingSpeedButCannotSpinOnTheSpot() {
        var car = new YardKart(START, 0, OPEN);
        for (int i = 0; i < 12; i++) car.tick(LEFT);
        assertEquals(0, car.pose().yaw());
        for (int i = 0; i < 4; i++) car.tick(LEFT | FORWARD);
        assertTrue(car.pose().yaw() < -2 && car.pose().speed() < .05);
        for (int i = 0; i < 5; i++) car.tick(BRAKE | FORWARD);
        assertEquals(0, car.pose().speed());
        double heading = car.pose().yaw();
        for (int i = 0; i < 10; i++) car.tick(LEFT | REVERSE);
        assertTrue(car.pose().yaw() > heading);
        assertTrue(car.pose().speed() < 0);
    }

    @Test void aLightDriftHasBoundedSlipAndRegainsGripOnRelease() {
        var car = new YardKart(START, 0, OPEN);
        for (int i = 0; i < 14; i++) car.tick(FORWARD);
        for (int i = 0; i < 31; i++) car.tick(FORWARD | RIGHT | FAST);
        assertEquals(DRIFT, car.pose().state());
        assertTrue(car.pose().yaw() > 170 && car.pose().yaw() < 200);
        double slip = slip(car, FORWARD | RIGHT | FAST);
        assertTrue(slip > 10 && slip < 20);
        for (int i = 0; i < 6; i++) car.tick(FORWARD);
        assertEquals(KART, car.pose().state());
        assertEquals(0, slip(car, FORWARD), 1e-6);
    }

    private static double slip(YardKart car, int keys) {
        var before = car.pose().at();
        car.tick(keys);
        var delta = car.pose().at().subtract(before);
        return Math.IEEEremainder(car.pose().yaw() - Math.toDegrees(Math.atan2(-delta.x, delta.z)), 360);
    }

    @Test void stopsBeforeAWallOrDropAndReversesOutWithoutMovingTheObstacle() {
        for (var yard : new Yard[]{new Yard(2, 50, 6), new Yard(2, 6, 50)}) {
            var car = new YardKart(START, 0, yard);
            for (int i = 0; i < 60; i++) car.tick(FORWARD);
            var blocked = car.pose();
            assertEquals(IMPACT, blocked.state());
            assertEquals(0, blocked.speed());
            assertTrue(blocked.at().z + .57 <= 6);
            car.tick(0);
            assertEquals(blocked, car.pose());
            for (int i = 0; i < 10; i++) car.tick(REVERSE);
            assertTrue(car.pose().at().z < blocked.at().z - .4);
            assertEquals(KART, car.pose().state());
        }
    }

    @Test void theEmptyCornerOfTheTurningEnvelopeCanPassATree() {
        var trunk = new AABB(2, 0, 6, 3, 4, 7);
        var car = new YardKart(START, 0, new RideMotion.Terrain() {
            public boolean supports(Vec3 p, double radius) { return true; }
            public boolean free(AABB box) { return !box.intersects(trunk); }
        });
        for (int i = 0; i < 34; i++) car.tick(FORWARD);
        for (int i = 0; i < 39; i++) car.tick(FORWARD | LEFT);
        assertEquals(KART, car.pose().state());
        assertTrue(car.pose().yaw() < -175 && car.pose().at().x > 4);
    }

    @Test void warnsAndStopsInsideTheYard() {
        var car = new YardKart(START, 0, OPEN);
        boolean warning = false;
        for (int i = 0; i < 200; i++) {
            car.tick(FORWARD);
            warning |= car.pose().state() == LIMIT;
        }
        assertTrue(warning);
        assertEquals(EDGE, car.pose().state());
        assertTrue(car.pose().at().z <= 25);
    }
}
