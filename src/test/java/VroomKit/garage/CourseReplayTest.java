package VroomKit.garage;

import VroomKit.challenge.Official;
import VroomKit.challenge.TrackShape;
import VroomKit.motion.Chassis;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Ordinary cruise input. Positive intervals drive straight, negative intervals steer left. */
class CourseReplayTest {
    @Test void driveHoneybeeFromLaunchToTray() {
        drive("c02", 56, -15, 8, -16, 36);
    }

    @Test void drivePostcatThroughTheGatehouseToTheCourtyard() {
        drive("c03", 120, -8, 56, -8, 97, -8, 30, -8, 59);
    }

    private static void drive(String key, int... intervals) {
        var stage = Official.find("vroomkit:" + key, 1);
        for (int turn = 0; turn < 4; turn++) {
            var origin = new BlockPos(-47, 83, 121);
            var site = new CourseSite(origin, turn, stage);
            var route = site.layout();
            var run = new TrialProgress(site);
            var terrain = new ArrayList<>(site.road());
            terrain.add(new AABB(0, -1, 0, route.width(), 0, route.depth()).move(origin));
            var car = site.launch();
            var settings = car.tuning();
            double peak = car.y();
            for (int segment = 0; segment <= intervals.length; segment++) {
                int interval = segment < intervals.length ? intervals[segment] : 0;
                var input = new Chassis.Input(interval == 0 ? 0 : Chassis.CRUISE / settings.drive().speed,
                        interval < 0 ? -1 : 0, interval == 0);
                for (int i = 0; i < (interval == 0 ? 30 : Math.abs(interval)); i++) {
                    var frame = Chassis.advance(car, input, terrain);
                    assertTrue(site.contains(frame.state()), frame::toString);
                    assertFalse(frame.contacts().contains(Chassis.Contact.WALL), frame::toString);
                    run.step(car, frame.state(), true);
                    car = frame.state();
                    peak = Math.max(peak, car.y());
                }
            }
            assertEquals(origin.getY() + 1 + TrackShape.THICKNESS, peak);
            assertEquals(stage.manifest().checkpoints().size(), run.status().passed(), run.status().toString());
            assertTrue(run.finished(), car.toString());
            if (key.equals("c02")) assertEquals(VroomKit.challenge.Discovery.RIPPLE, run.found());
            else assertNull(run.found());
            assertTrue(StopLight.contains(site.finish(), car));
        }
    }
}
