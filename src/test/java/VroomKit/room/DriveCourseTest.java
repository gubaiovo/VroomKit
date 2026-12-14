package VroomKit.room;

import VroomKit.motion.ShortChassis;
import VroomKit.motion.ShortChassis.Contact;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DriveCourseTest {
    private static final List<AABB> ROOM = collisionFixture();

    // Independently assemble the shape fixture from the same drawing used for manual builds.
    // In-game runs read the live VoxelShapes, never this table.
    private static List<AABB> collisionFixture() {
        var boxes = new ArrayList<AABB>();
        for (var cell : RoomPlan.CELLS) {
            int x = cell.x(), y = cell.y(), z = cell.z();
            double height = switch (cell.piece()) {
                case AIR, POPPY, DANDELION -> 0;
                case CARPET -> 0.0625;
                case STEP, TABLE, STAIRS_EAST -> 0.5;
                default -> 1;
            };
            if (height > 0) boxes.add(new AABB(x, y, z, x + 1, y + height, z + 1));
            if (cell.piece() == RoomPlan.Piece.STAIRS_EAST) {
                boxes.add(new AABB(x + 0.5, y + 0.5, z, x + 1, y + 1, z + 1));
            }
        }
        return List.copyOf(boxes);
    }

    private static DriveRun replay(String name, Consumer<DriveRun.Reading> check) {
        var course = DriveCourse.PRESETS.stream().filter(c -> c.id().equals(name)).findFirst().orElseThrow();
        var run = new DriveRun(course);
        while (!run.finished()) {
            var reading = run.advance(ROOM);
            assertTrue(ShortChassis.fits(run.state(), ROOM), () -> name + " overlap " + reading);
            if (!name.equals("corner")) assertFalse(reading.frame().contacts().contains(Contact.WALL), reading::toString);
            check.accept(reading);
        }
        assertTrue(run.state().grounded());
        assertEquals(0, run.state().speed(), 1e-8);
        assertThrows(IllegalStateException.class, () -> run.advance(ROOM));
        return run;
    }

    @Test
    void followsTheMarkedPathThroughTheDoorAndStopsOnYellow() {
        var rises = new ArrayList<Double>();
        var run = replay("garden", reading -> {
            var state = reading.frame().state();
            if (state.x() > 3.5 && state.x() < 10.5) assertEquals(6.5, state.z(), 0.1);
            if (reading.frame().contacts().contains(Contact.STEP)) rises.add(reading.frame().rise());
        });
        assertEquals(List.of(0.0625, 0.5, 0.5), rises);
        assertEquals(14.5, run.state().x(), 0.1);
        assertEquals(6.5, run.state().z(), 0.1);
        assertEquals(2, run.state().y());
        assertEquals(0, run.summary().slip(), 1e-8);
        assertEquals(3, run.summary().maxSpeed());
    }

    @Test
    void diagonalApproachAndStaircaseKeepSupport() {
        for (String id : List.of("slant", "stairs")) {
            var run = replay(id, reading -> assertTrue(reading.frame().state().grounded(), reading::toString));
            assertEquals(id.equals("slant") ? 3 : 2, run.summary().steps());
            assertEquals(2, run.state().y());
            assertEquals(14.5, run.state().x(), 0.1, run.state()::toString);
        }
    }

    @Test
    void reversingOffALedgeIncludesOneBallisticLanding() {
        var run = replay("drop", reading -> assertTrue(reading.frame().state().speed() <= 0));
        assertEquals(1, run.summary().landings());
        assertEquals(1, run.state().y());
        assertTrue(run.state().x() < 11 && run.state().x() > 9.25);
    }

    @Test
    void cornerScrapeReleasesAndFullSpeedSeamsDoNotDropContact() {
        var corner = replay("corner", reading -> {
            var state = reading.frame().state();
            assertTrue(state.x() - state.halfX() >= 1 - 1e-7);
            assertTrue(state.z() - state.halfZ() >= 1 - 1e-7);
        });
        assertTrue(corner.summary().wallTicks() > 0 && corner.summary().slip() > 0);
        assertTrue(corner.state().x() > 2.5 && corner.state().z() > 2.5);
        var seam = replay("seam", reading -> assertTrue(reading.frame().contacts().isEmpty()));
        assertEquals(ShortChassis.MAX_SPEED, seam.summary().maxSpeed());
        assertTrue(seam.summary().distance() > 12);
    }

    @Test
    void recordsFullLockTurningWidthIncludingBodyCorners() {
        var turn = replay("turn", reading -> assertTrue(reading.frame().state().grounded()));
        double outerDiameter = 2 * Math.hypot(ShortChassis.MIN_RADIUS + ShortChassis.WIDTH / 2, ShortChassis.LENGTH / 2);
        assertEquals(outerDiameter, turn.summary().spanZ(), 0.003);
        assertEquals(Math.PI, Math.abs(turn.state().yaw()), 1e-6);
    }

    @Test
    void customInputsReproduceTheSameFramesAndRejectUnboundedTapes() {
        var custom = new DriveRun(DriveCourse.custom("forward:27 right:8 forward:72 brake:10"));
        var garden = replay("garden", r -> assertEquals(r, custom.advance(ROOM)));
        assertEquals(garden.summary(), custom.summary());
        for (var bad : List.of("", "warp:1", "left:0", "coast:-5", "brake:400 right:1", "forward:999999999")) {
            assertThrows(IllegalArgumentException.class, () -> DriveCourse.custom(bad), bad);
        }
        assertEquals(400, DriveCourse.custom("brake:400").inputs().size());
    }

    @Test
    void aNewObstacleChangesTheOutcomeWithoutChangingTheInputs() {
        var obstructed = new ArrayList<>(ROOM);
        obstructed.add(new AABB(4, 1, 6, 5, 2, 7));
        var run = new DriveRun(DriveCourse.GARDEN);
        while (!run.finished()) run.advance(obstructed);
        assertEquals(3.75, run.state().x(), 1e-6);
        assertTrue(run.summary().wallTicks() > 0);
    }
}
