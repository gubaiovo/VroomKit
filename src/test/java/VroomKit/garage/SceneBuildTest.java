package VroomKit.garage;

import VroomKit.challenge.LocalWork;
import VroomKit.challenge.LocalWork.Road;
import VroomKit.challenge.Official;
import VroomKit.challenge.RouteDraft;
import VroomKit.challenge.Track.Part;
import VroomKit.garage.Projects.Build;
import VroomKit.garage.Projects.Order;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class SceneBuildTest {
    private final LocalWork original = LocalWork.example(Official.find("vroomkit:c03", 1));
    private final Road scene = (Road) original.design();
    private final Projects empty = Projects.empty(UUID.randomUUID());
    private final BlockPos origin = new BlockPos(-10, 18, 20);
    @TempDir Path folder;

    private Build at(LocalWork work) { return Build.make(work, "minecraft:overworld", origin, 3); }

    private int count(Map<String, Integer> parts) {
        return parts.values().stream().mapToInt(Integer::intValue).sum();
    }

    private Order order(Projects world, Build build, boolean removing) {
        var slots = new ArrayList<InventoryCommit.Slot>();
        world.charge(build, removing).forEach((name, n) -> slots.add(
                new InventoryCommit.Slot(slots.size(), name, Math.max(0, n), Math.max(0, -n))));
        return new Order(build, removing, new InventoryCommit(UUID.randomUUID(), slots));
    }

    private Projects apply(Projects world, Order order) {
        return world.prepare(order).finish(order.batch().id().toString());
    }

    @Test void layerChangesCostOnlyTheirOwnPartsAndAreRecoverableAfterRestart() {
        var world = empty.save(empty.shelf().accept(original));
        var full = at(original);
        var track = full.switchLayer(world.shelf());
        assertTrue(track.roadOnly());
        assertEquals(61, count(world.charge(track, false)));
        assertEquals(137, count(world.charge(full, false)));
        var installed = apply(world, order(world, track, false));
        assertTrue(ToySites.layout(track, world.shelf()).track().props().isEmpty());
        assertEquals(full, track.switchLayer(world.shelf()));
        var update = order(installed, full, false);
        assertEquals(76, count(update.charged()));
        assertFalse(update.charged().containsKey("straight"));
        var pending = installed.prepare(update);
        var file = new WorldFile<>(folder.resolve("scene.vk"), Projects.class);
        file.put(null, pending);
        var complete = file.read().finish(update.batch().id().toString());
        assertEquals(List.of(full), complete.builds());
        assertEquals(76, ToySites.layout(full, world.shelf()).track().props().size());
        assertThrows(WorldFile.Fault.class, () -> complete.prepare(update));
        assertThrows(WorldFile.Fault.class, () -> complete.charge(track, true));
        assertEquals(-137, count(complete.charge(full, true)));
        assertEquals(-76, count(complete.charge(track, false)));
        var road = apply(complete, order(complete, track, false));
        assertEquals(-61, count(road.charge(track, true)));
        assertTrue(apply(road, order(road, track, true)).builds().isEmpty());
    }

    @Test void aLaterImportCanOnlyExtendTheMatchingProjectionAtTheSamePosition() {
        var copy = empty.shelf().copyOf(original, scene.roadOnly());
        var world = empty.save(empty.shelf().create(copy));
        assertEquals(copy, world.shelf().copyOf(original, scene.roadOnly()));
        assertNotEquals(original.key(), copy.key());
        assertEquals(original.credit(), copy.parent().credit());
        var build = at(copy);
        var installed = apply(world, order(world, build, false));
        assertNull(build.switchLayer(installed.shelf()));
        var next = installed.save(installed.shelf().accept(original));
        assertEquals(WorkShelf.Source.LINKED, next.shelf().source(copy));
        assertEquals(build, next.trackFor(original, build.dimension()));
        assertNull(next.trackFor(copy, build.dimension()));
        var expanded = build.switchLayer(next.shelf());
        assertEquals(build.id(), expanded.id());
        assertEquals(original.key(), expanded.key());
        assertEquals(76, count(next.charge(expanded, false)));
        var moved = new Build(expanded.id(), expanded.key(), null, expanded.dimension(), new Projects.Point(origin.east()), 3, null);
        assertThrows(WorldFile.Fault.class, () -> next.charge(moved, false));
        var wrong = new LocalWork(original.key(), "Other", original.credit(), null, scene.clockwise());
        assertNull(build.switchLayer(installed.shelf().accept(wrong)));
        var recredited = new LocalWork(original.key(), original.title(), "Other", null, scene);
        assertNull(build.switchLayer(installed.shelf().accept(recredited)));
    }

    @Test void offerAnInPlaceUpgradeOnlyForOneMatchingRouteInThisWorldAndDimension() {
        var first = at(original);
        var saved = empty.save(empty.shelf().accept(original));
        var bare = first.switchLayer(saved.shelf());
        var installed = apply(saved, order(saved, bare, false));
        assertEquals(bare, installed.trackFor(original, first.dimension()));
        assertNull(installed.trackFor(original, "minecraft:the_end"));
        var another = Build.make(original, first.dimension(), origin.south(100), 1).switchLayer(saved.shelf());
        var both = apply(installed, order(installed, another, false));
        assertNull(both.trackFor(original, first.dimension()));
        var decorated = apply(both, order(both, first, false));
        assertEquals(another, decorated.trackFor(original, first.dimension()));
        var full = apply(decorated, order(decorated, another.switchLayer(saved.shelf()), false));
        assertNull(full.trackFor(original, first.dimension()));
    }

    @Test void aChosenSubstituteIsAnIndependentCopyAndAmbiguousCopiesAreNeverGuessed() {
        var projection = empty.shelf().copyOf(original, scene.roadOnly());
        var shelf = empty.shelf().create(projection);
        var first = shelf.copyOf(original, scene);
        var both = shelf.create(first);
        assertEquals(first, both.sceneFor(projection));
        var more = (Road) RouteDraft.of(scene).decorate(-4, -4, Part.LAMP, false).design();
        var another = both.copyOf(original, more);
        assertNull(both.create(another).sceneFor(projection));
        assertEquals(WorkShelf.Match.NEW, both.match(original));
    }

    @Test void revisingAFlatRouteIntoASceneDoesNotRetroactivelyRaiseItsMaterialCost() {
        var old = LocalWork.example(Official.C01);
        var shelf = empty.shelf().create(old);
        var revised = old.revise("Flowers", "", RouteDraft.of(old.design()).decorate(1, 1, Part.PLANTER, false).design());
        var updated = shelf.revise(old, revised);
        assertEquals(9, count(at(old).bill(updated, false)));
        assertEquals(10, count(at(revised).bill(updated, false)));
        assertThrows(IllegalArgumentException.class, () -> shelf.revise(old,
                old.revise("Pins", "", RouteDraft.start(true).click(1, 1, false).design())));
    }
}
