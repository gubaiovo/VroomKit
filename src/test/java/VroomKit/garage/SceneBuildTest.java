package VroomKit.garage;

import VroomKit.challenge.LocalWork;
import VroomKit.challenge.LocalWork.Road;
import VroomKit.challenge.Official;
import VroomKit.challenge.RouteDraft;
import VroomKit.challenge.SiteParts;
import VroomKit.challenge.SiteParts.Group;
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

    @Test void startingWithOnePieceFillingReplacingAndUndoingConservesStock() {
        var world = empty.save(empty.shelf().accept(original));
        var shelf = world.shelf();
        var site = at(original);
        var plan = scene.track();
        var one = SiteParts.EMPTY.set(plan, 1, Part.STRAIGHT);
        var road = one.fill(plan, Group.ROAD, 0);
        var all = road.fill(plan, Group.SCENERY, 0);
        var less = all.set(plan, 115, null);
        var swap = all.set(plan, 120, Part.LAMP);
        assertEquals(site.switchLayer(shelf), site.withPieces(shelf, road));
        assertEquals(site, site.withPieces(shelf, all));
        assertEquals(61, count(road.bill()));
        assertEquals(137, count(all.bill()));
        var balance = new java.util.HashMap<String, Integer>();
        for (var next : List.of(one, road, all, less, all, swap, all, one, SiteParts.EMPTY)) {
            boolean remove = next.empty();
            var build = remove ? world.builds().getFirst() : site.withPieces(shelf, next);
            var change = order(world, build, remove);
            if (next == one) {
                assertNull(build.switchLayer(shelf));
                assertEquals(1, ToySites.layout(build, shelf).deck().size());
            }
            if (next == less) assertEquals(Map.of("meadow", -1), change.charged());
            if (next == swap) {
                assertEquals(Map.of("planter", -1, "lamp", 1), change.charged());
                assertEquals(Part.LAMP, ToySites.layout(build, shelf).track().part(120));
            }
            change.charged().forEach((part, n) -> balance.merge(part, n, Integer::sum));
            balance.values().removeIf(n -> n == 0);
            world = apply(world, change);
            assertEquals(next.bill(), balance);
            assertEquals(remove ? List.of() : List.of(build), world.builds());
        }
        assertTrue(balance.isEmpty());
    }

    @Test void bridgeAndMeadowOccupyIndependentHeightsAcrossAllRotations() {
        var shelf = empty.shelf().accept(original);
        var plan = scene.track();
        for (int turn = 0; turn < 4; turn++) for (int i = 0; i < 5; i++) {
            assertEquals(Part.MEADOW, plan.part(115 + i));
            assertEquals(Part.BRIDGE, plan.part(6 + i));
            var seed = Build.make(original, "minecraft:overworld", origin, turn);
            var both = SiteParts.EMPTY.set(plan, 6 + i, Part.BRIDGE).set(plan, 115 + i, Part.MEADOW);
            var pair = ToySites.layout(seed.withPieces(shelf, both), shelf);
            var tile = pair.track().tiles().get(6 + i);
            var at = origin.offset(tile.x(), 0, tile.z());
            assertEquals(2, pair.deck().size());
            assertTrue(pair.clearance().containsAll(List.of(at, at.above())));
            var bridge = ToySites.layout(seed.withPieces(shelf, both.set(plan, 115 + i, null)), shelf);
            assertEquals(List.of(at.above()), bridge.clearance());
            assertTrue(bridge.supports().isEmpty());
            assertEquals(1, bridge.deck().size());
            var grass = ToySites.layout(seed.withPieces(shelf, both.set(plan, 6 + i, null)), shelf);
            assertEquals(List.of(at), grass.clearance());
            assertEquals(List.of(at), grass.supports());
        }
    }

    @Test void groundAndUpperLayersAndForkPreserveTheSourcePlan() {
        var shelf = empty.shelf().accept(original);
        var plan = scene.track();
        var ground = SiteParts.EMPTY.fill(plan, Group.LEVEL, 0);
        assertTrue(ground.has(115));
        assertFalse(ground.has(6));
        assertTrue(ground.fill(plan, Group.LEVEL, 1).has(6));
        var edit = at(original).installed(shelf).set(plan, 115, null).set(plan, 120, Part.LAMP);
        var copy = original.fork("Copy", "", new Road(edit.blueprint(plan)));
        var stored = shelf.create(copy);
        assertNotEquals(original.key(), copy.key());
        assertEquals(original.key(), copy.parent().key());
        assertEquals(original, stored.find(original.key()).work());
        assertEquals(edit.bill(), copy.design().bill());
        assertEquals(Part.PLANTER, plan.part(120));
        assertEquals(137, plan.size());
    }

    @Test void incompatibleSlotsFloatingRoofsAndRedirectedEditsAreRejected() {
        var world = empty.save(empty.shelf().accept(original));
        var site = at(original);
        var plan = scene.track();
        var full = site.installed(world.shelf());
        assertThrows(IllegalArgumentException.class, () -> full.set(plan, 0, Part.STRAIGHT));
        assertThrows(IllegalArgumentException.class, () -> full.set(plan, 6, Part.STRAIGHT));
        assertThrows(IllegalArgumentException.class, () -> full.set(plan, 115, Part.WALL));
        assertThrows(IllegalArgumentException.class, () -> full.set(plan, plan.size(), Part.WALL));
        assertThrows(IllegalArgumentException.class, () -> SiteParts.EMPTY.set(plan, 62, Part.ROOF));
        assertThrows(IllegalArgumentException.class, () -> site.withPieces(world.shelf(), SiteParts.EMPTY));
        var complete = apply(world, order(world, site, false));
        var less = full.set(plan, 115, null);
        var moved = new Build(site.id(), site.key(), null, site.dimension(), new Projects.Point(BlockPos.ZERO),
                site.turns(), null, false, less);
        assertThrows(WorldFile.Fault.class, () -> complete.charge(moved, false));
        assertThrows(WorldFile.Fault.class, () -> complete.charge(site.withPieces(world.shelf(), less), true));
        assertThrows(IllegalArgumentException.class, () -> new SiteParts(Map.of(449, Part.MEADOW)));
    }

    @Test void theLatestCompletedRouteDoesNotHideAnUnbuiltStreetOrRecommendItsOldVersion() {
        var small = LocalWork.example(Official.C01);
        var world = empty.save(empty.shelf().accept(original).accept(small));
        var route = at(small);
        assertEquals(small, world.suggest(route.dimension()).work());
        var built = apply(world, order(world, route, false));
        assertEquals(new Projects.Suggestion(1, original, null), built.suggest(route.dimension()));
        var street = at(original);
        var roads = street.switchLayer(built.shelf());
        var started = apply(built, order(built, roads, false));
        assertEquals(new Projects.Suggestion(1, original, roads), started.suggest(route.dimension()));
        var complete = apply(started, order(started, street, false));
        assertNull(complete.suggest(route.dimension()));
        assertEquals(small, complete.suggest("minecraft:the_end").work());
    }

    @Test void resumeOnlyOneUnfinishedBuildOfThisRevisionInTheSameDimension() {
        var world = empty.save(empty.shelf().accept(original));
        var first = at(original);
        var started = SiteParts.EMPTY.set(scene.track(), 1, Part.STRAIGHT);
        var single = first.withPieces(world.shelf(), started);
        var one = apply(world, order(world, single, false));
        assertEquals(single, one.trackFor(original, first.dimension()));
        assertNull(one.trackFor(original, "minecraft:the_nether"));
        assertNull(one.trackFor(original.revise("Copy", "", scene), first.dimension()));
        var another = Build.make(original, first.dimension(), origin.west(44), 0);
        var pair = apply(one, order(one, another.withPieces(one.shelf(), started), false));
        assertNull(pair.trackFor(original, first.dimension()));
        assertNull(pair.suggest(first.dimension()));
        assertEquals(single, one.suggest(first.dimension()).ongoing());
        var withRoad = apply(one, order(one, another.switchLayer(one.shelf()), false));
        assertNull(withRoad.trackFor(original, first.dimension()));
        var complete = first.installed(world.shelf()).set(scene.track(), 120, Part.LAMP);
        var variant = apply(one, order(one, first.withPieces(one.shelf(), complete), false));
        assertNull(variant.trackFor(original, first.dimension()));
    }

    @Test void theRemainingBillIgnoresOccupiedSlotsAfterASwap() {
        var track = scene.track();
        var pieces = SiteParts.EMPTY.set(track, 1, Part.STRAIGHT).set(track, 120, Part.LAMP);
        var all = pieces.remaining(track, Group.ALL, 0);
        assertEquals(135, all.values().stream().mapToInt(Integer::intValue).sum());
        assertEquals(4, all.get(Part.LAMP));
        assertEquals(4, all.get(Part.PLANTER));
        assertEquals(45, all.get(Part.STRAIGHT));
        assertEquals(60, pieces.remaining(track, Group.ROAD, 0).values().stream().mapToInt(Integer::intValue).sum());
        assertEquals(75, pieces.remaining(track, Group.SCENERY, 0).values().stream().mapToInt(Integer::intValue).sum());
        assertTrue(pieces.fill(track, Group.ALL, 0).remaining(track, Group.ALL, 0).isEmpty());
    }

    @Test void aPartialReceiptSurvivesRestartAndRejectsReapplication() {
        var world = empty.save(empty.shelf().accept(original));
        var site = at(original);
        var complete = apply(world, order(world, site, false));
        var less = site.withPieces(world.shelf(), site.installed(world.shelf()).set(scene.track(), 115, null));
        var edit = order(complete, less, false);
        var file = new WorldFile<>(folder.resolve("pieces.vk"), Projects.class);
        file.put(null, complete.prepare(edit));
        var pending = file.read();
        assertEquals(edit, pending.pending());
        assertThrows(WorldFile.Fault.class, () -> pending.finish(complete.receipt()));
        var committed = pending.finish(edit.batch().id().toString());
        file.put(pending, committed);
        assertEquals(committed, file.read());
        assertEquals(-136, count(committed.charge(less, true)));
        assertThrows(WorldFile.Fault.class, () -> committed.prepare(edit));
    }

    @Test void legacyJournalWithoutASlotListKeepsFullAndRoadOnlyCosts() {
        var shelf = empty.shelf().accept(original);
        var site = at(original);
        var gson = new com.google.gson.Gson();
        for (var old : List.of(site, site.switchLayer(shelf))) {
            var json = gson.toJson(old);
            assertFalse(json.contains("fitted"));
            var restored = gson.fromJson(json, Build.class);
            assertEquals(old, restored);
            assertEquals(old.bill(shelf, false), restored.installed(shelf).bill());
        }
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
