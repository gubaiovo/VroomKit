package VroomKit.garage;

import VroomKit.challenge.LocalWork;
import VroomKit.challenge.LocalWork.*;
import VroomKit.challenge.Span;
import VroomKit.challenge.Track;
import VroomKit.garage.InventoryCommit.Slot;
import VroomKit.garage.Projects.Build;
import VroomKit.garage.Projects.Order;
import VroomKit.motion.Tires;
import VroomKit.workshop.Shell;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ProjectsTest {
    private final UUID owner = UUID.randomUUID();
    private final Projects initial = Projects.empty(owner);
    private final BlockPos origin = new BlockPos(112, 32, -99);
    private final String dimension = "minecraft:overworld";
    @TempDir Path folder;

    private InventoryCommit batch(Slot... changes) {
        return new InventoryCommit(UUID.randomUUID(), List.of(changes));
    }

    @Test void theLastEmptySlotCanBecomeTheNewCarWithoutDuplicatingTheOriginal() {
        var body = new Body(Shell.STOCK, "cyan", Tires.TREAD);
        var design = new LocalWork(Key.fresh(), "City", "Snow", null, body);
        var book = initial.save(initial.shelf().accept(design));
        var build = Build.make(design, dimension, origin, 0);
        var other = Build.make(design, dimension, origin, 0);
        assertNotEquals(build.car(), other.car());
        assertNull(build.anchor());
        var cost = batch(new Slot(12, "planks@minecraft:birch_planks", 1, 1, Projects.KIT),
                new Slot(13, "iron_ingot", 1, 0), new Slot(14, "redstone", 1, 0),
                new Slot(15, "tire_tread", 1, 1, "tire_road"));
        assertEquals(build.bill(book.shelf(), false), new Order(build, false, cost).charged());
        assertEquals(1, cost.bill().get("planks@minecraft:birch_planks"));
        var pending = book.prepare(new Order(build, false, cost));
        var file = new WorldFile<>(folder.resolve("orders.vk"), Projects.class);
        file.put(null, pending);
        var reload = file.read();
        assertEquals(pending, reload);
        assertThrows(WorldFile.Fault.class, () -> reload.finish(""));
        var result = reload.finish(cost.id().toString());
        var vehicle = result.builds().getFirst().replica(result.shelf());
        assertEquals(build.car(), vehicle.id());
        assertEquals(Vehicle.Origin.REBUILT, vehicle.origin());
        assertEquals(Vehicle.Plate.EMPTY, vehicle.plate());
        assertEquals(Tires.TREAD, vehicle.spec().tires());
        assertEquals(Vehicle.Paint.CYAN, vehicle.spec().paint());
        assertThrows(IllegalArgumentException.class, () -> build.bill(result.shelf(), true));
        assertThrows(WorldFile.Fault.class, () -> result.prepare(new Order(build, false, cost)));
        assertThrows(WorldFile.Fault.class, () -> book.prepare(new Order(build, false, null)));
    }

    @Test void onlyTheUnchangedOwnedPlacementCanBeWithdrawnOnce() {
        var original = new LocalWork(Key.fresh(), "Line", "", null, new Road(new Track(List.of(
                new Track.Tile(0, 0, Track.Part.LAUNCH), new Track.Tile(1, 0, Track.Part.TRAY)))));
        var state = initial.save(initial.shelf().create(original));
        var build = Build.make(original, dimension, origin, 1);
        var copy = Build.make(original, dimension, origin, 1);
        var take = batch(new Slot(0, "launch", 3, 2), new Slot(3, "light_tray", 1, 0));
        var refund = batch(new Slot(0, "launch", 2, 3), new Slot(3, "light_tray", 0, 1));
        assertThrows(WorldFile.Fault.class, () -> state.prepare(new Order(build, false, refund)));
        var placed = state.prepare(new Order(build, false, take)).finish(take.id().toString());
        assertEquals(new Track.Tile(0, 1, Track.Part.TRAY), ((Road) build.rotated(state.shelf())).track().tiles().getLast());
        assertThrows(WorldFile.Fault.class, () -> placed.prepare(new Order(copy, true, refund)));
        var out = placed.prepare(new Order(build, true, refund)).finish(refund.id().toString());
        assertTrue(out.builds().isEmpty());
        assertThrows(WorldFile.Fault.class, () -> out.prepare(new Order(build, true, refund)));
        assertEquals(1, out.shelf().entries().size());
    }

    @Test void markersHaveNoYieldAndARealBridgeAlwaysCostsOnePiece() {
        var markers = new LocalWork(Key.fresh(), "Stops", "", null,
                new Pins(List.of(new Pin(0, 0, 0), new Pin(7, 1, 0)), true));
        var marked = initial.save(initial.shelf().accept(markers));
        var points = Build.make(markers, dimension, origin, 0);
        var set = marked.prepare(new Order(points, false, null)).finish("");
        assertEquals(marked, set.prepare(new Order(points, true, null)).finish(""));
        var row = Build.bridge(dimension, new Span(origin, origin.offset(7, 1, 0)));
        assertEquals(Map.of("span", 1), row.bill(initial.shelf(), false));
        assertEquals(Map.of("span", -1), row.bill(initial.shelf(), true));
        assertThrows(WorldFile.Fault.class, () -> initial.prepare(new Order(row, false, null)));
    }

    @Test void movingEitherSupportKeepsTheOriginalPaymentAndRejectsStaleActions() {
        var old = Build.bridge(dimension, new Span(origin, origin.east(4)));
        var payment = batch(new Slot(0, "span", 1, 0));
        var placed = initial.prepare(new Order(old, false, payment)).finish(payment.id().toString());
        var shape = new Span(origin.above(), origin.east(4));
        var moved = placed.relocate(old, shape);
        assertEquals(placed.receipt(), moved.receipt());
        var next = moved.builds().getFirst();
        assertEquals(old.id(), next.id());
        assertEquals(shape, next.span());
        assertThrows(WorldFile.Fault.class, () -> moved.relocate(old, shape));
        var refund = batch(new Slot(0, "span", 0, 1));
        assertThrows(WorldFile.Fault.class, () -> moved.prepare(new Order(old, true, refund)));
        assertTrue(moved.prepare(new Order(next, true, refund)).finish(refund.id().toString()).builds().isEmpty());
    }

    @Test void bridgeSamplesFollowBothSupportsAndRejectUnsafeLengthsAndGrades() {
        for (int gap = 1; gap <= 6; gap++) {
            var span = new Span(origin, origin.offset(gap + 1, gap > 1 ? 1 : 0, 0));
            assertEquals(Span.Problem.NONE, span.problem());
            var boxes = span.deck();
            assertEquals(origin.getY() + Span.THICKNESS, boxes.getFirst().maxY);
            assertEquals(span.to().getY() + Span.THICKNESS, boxes.getLast().maxY);
            for (var end : List.of(origin, span.to())) {
                var parked = VroomKit.motion.ShortChassis.State.parked(end.getX() + .5,
                        end.getY() + Span.THICKNESS, end.getZ() + .5, 0);
                assertTrue(VroomKit.motion.ShortChassis.stable(parked, boxes));
            }
            assertTrue(span.clearance().containsAll(List.of(span.from(), span.to())));
            assertFalse(span.clearance().contains(span.to().below()));
            for (int i = 1; i < boxes.size(); i++) {
                assertTrue(Math.abs(boxes.get(i).maxY - boxes.get(i - 1).maxY) <= .0626);
            }
        }
        assertEquals(Span.Problem.LENGTH, new Span(origin, origin.east()).problem());
        assertEquals(Span.Problem.LENGTH, new Span(origin, origin.west(8)).problem());
        assertEquals(Span.Problem.SLOPE, new Span(origin, origin.offset(2, -1, 0)).problem());
        assertEquals(Span.Problem.SLOPE, new Span(origin, origin.offset(6, 2, 0)).problem());
        var diagonal = new Span(origin, origin.offset(-3, -1, 4));
        assertEquals(4, diagonal.gap(), 1e-7);
        assertTrue(diagonal.clearance().contains(origin.offset(-2, -1, 2)));
    }
}
