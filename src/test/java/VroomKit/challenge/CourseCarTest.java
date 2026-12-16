package VroomKit.challenge;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Shell;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CourseCarTest {
    @Test
    void everyLoanCanBeEditedAndRebuiltFromOrdinaryParts() {
        for (var car : CourseCar.values()) {
            var model = car.model;
            var body = new LocalWork.Body(model.body(), model.paint(), model.tuning());
            var file = new LocalWork(LocalWork.Key.fresh(), car.name, "", null, body);
            assertEquals(file, LocalWork.read(file.json()));
            assertFalse(model.body().sameLayout(Shell.stock(model.tuning().board())));
            assertFalse(body.bill().containsKey(car.item));
            assertSame(car, CourseCar.from("vroomkit:" + car.item));
        }
        assertThrows(IllegalArgumentException.class, () -> CourseCar.from("vroomkit:custom"));
    }

    @Test
    void honeyBusRetainsLongBodyAndHillSetup() {
        var bee = CourseCar.BEE.model;
        assertEquals(new Tuning(Tuning.Board.LONG, Tuning.Drive.CLIMB, Tires.TREAD, Tuning.Spring.HIGH), bee.tuning());
        assertEquals(Tuning.Board.LONG, bee.body().board());
        assertTrue(bee.body().pieces().stream().anyMatch(piece -> piece.z() >= 14));
    }
}
