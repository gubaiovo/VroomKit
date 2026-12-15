package VroomKit.challenge;

import VroomKit.motion.Tires;
import VroomKit.workshop.Shell;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SproutTest {
    @Test
    void sproutFitsTheWorkshopAndUsesThePromisedTires() {
        var car = Sprout.CAR;
        assertNotEquals(Shell.STOCK, car.body());
        assertEquals(car.body(), Shell.unpack(car.body().packed()).checked());
        assertEquals("mint", car.paint());
        assertEquals(Tires.ROAD, car.tires());
        assertEquals("vroomkit:sprout", Official.C01.manifest().car());
    }
}
