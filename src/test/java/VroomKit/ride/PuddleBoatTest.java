package VroomKit.ride;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static VroomKit.control.DriveInput.*;
import static VroomKit.ride.RidePose.State.*;
import static org.junit.jupiter.api.Assertions.*;

class PuddleBoatTest {
    @Test void aBankSlowsTheBoatAndReverseFloatsItOff() {
        var boat = new PuddleBoat(Vec3.ZERO, 0, p -> p.z < 4);
        boolean slow = false;
        for (int i = 0; i < 80; i++) {
            boat.tick(FORWARD);
            var p = boat.pose();
            assertTrue(p.at().z < 4 && Math.abs(p.at().y + .111) <= .014);
            if (p.state() == BANK) {
                slow = true;
                assertTrue(p.speed() <= .055);
            }
        }
        assertTrue(slow);
        assertEquals(BEACHED, boat.pose().state());
        for (int i = 0; i < 30; i++) boat.tick(REVERSE);
        assertTrue(boat.pose().speed() < 0 && boat.pose().at().z < 2);
        for (int i = 0; i < 25; i++) boat.tick(FORWARD | LEFT);
        assertTrue(boat.pose().yaw() < -20 && boat.pose().at().x > 0);
    }

    @Test void aLostWaterSourceAndTheLocalLimitBothStopTravel() {
        var boat = new PuddleBoat(Vec3.ZERO, 90, p -> true);
        for (int i = 0; i < 250; i++) boat.tick(FORWARD | FAST);
        assertEquals(LIMIT, boat.pose().state());
        assertTrue(boat.pose().at().x >= -24 && boat.pose().at().x < -23);
        var dry = new PuddleBoat(Vec3.ZERO, 0, p -> false);
        dry.tick(FORWARD);
        assertEquals(BEACHED, dry.pose().state());
        assertEquals(0, dry.pose().speed());
    }
}
