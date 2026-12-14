package VroomKit.garage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GarageTest {
    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final AtomicInteger writes = new AtomicInteger();
    private final Garage garage = new Garage(writes::incrementAndGet);

    @Test
    void identicalCarsKeepIndependentIdentitiesAfterReload() {
        var a = garage.create(owner, "S-01");
        var b = garage.create(owner, "S-01");
        assertNotEquals(a.id(), b.id());
        assertEquals(a.spec(), b.spec());
        assertEquals(1, a.holderVersion());
        assertEquals(Vehicle.State.BOXED, a.state());
        var repaint = garage.paint(owner, a.id(), Vehicle.Paint.CYAN);
        assertEquals(a.id(), repaint.id());
        var reloaded = new Garage(garage.snapshot(), writes::incrementAndGet);
        assertEquals(List.of(repaint, b), reloaded.ownedBy(owner));
        assertTrue(reloaded.ownedBy(other).isEmpty());
        assertTrue(reloaded.selected(owner).isEmpty());
        assertEquals(3, writes.get());
    }

    @Test
    void namesAndNonVehicleIdentifiersNeverAuthorizeOperations() {
        var a = garage.create(owner, "S-01");
        garage.create(other, "S-01");
        var design = garage.saveDesign(owner, a.id());
        var before = garage.snapshot();
        for (var wrong : List.of("S-01", a.spec().model(), design.key().workId(),
                "run_" + a.id().value().substring(4), "box_" + a.id().value().substring(4), a.id().shortCode())) {
            assertThrows(IllegalArgumentException.class, () -> new Vehicle.Id(wrong));
        }
        assertThrows(IllegalArgumentException.class, () -> new Blueprint.Key(a.id().value(), 1));
        assertThrows(IllegalArgumentException.class, () -> garage.select(other, a.id()));
        assertThrows(IllegalArgumentException.class, () -> garage.paint(other, a.id(), Vehicle.Paint.RED));
        assertThrows(IllegalArgumentException.class, () -> garage.rename(other, a.id(), "mine"));
        assertThrows(IllegalArgumentException.class, () -> garage.saveDesign(other, a.id()));
        assertEquals(before, garage.snapshot());
        assertEquals(3, writes.get());
    }

    @Test
    void rebuildingUsesTheFrozenDesignAndCreatesNewOwnership() {
        var a = garage.create(owner, "云朵");
        var cyan = garage.paint(owner, a.id(), Vehicle.Paint.CYAN);
        var saved = garage.saveDesign(owner, a.id());
        var next = garage.saveDesign(owner, a.id());
        assertNotEquals(saved.key(), next.key());
        assertEquals(1, saved.key().revision());
        garage.rename(owner, a.id(), "草莓");
        garage.paint(owner, a.id(), Vehicle.Paint.RED);
        var rebuilt = garage.rebuild(other, saved.key());
        assertNotEquals(a.id(), rebuilt.id());
        assertEquals(other, rebuilt.owner());
        assertEquals(Optional.of(saved.key()), rebuilt.source());
        assertEquals("云朵", rebuilt.name());
        assertEquals(cyan.spec(), rebuilt.spec());
        assertEquals(Vehicle.Paint.RED, garage.owned(owner, a.id()).spec().paint());
        var unknown = new Blueprint.Key(saved.key().workId(), 2);
        assertThrows(IllegalArgumentException.class, () -> garage.rebuild(owner, unknown));
        assertEquals(2, garage.snapshot().cars().size());
    }

    @Test
    void selectionsExpireOnSwitchDisconnectAndLoadingAnIdenticalCopy() {
        var a = garage.create(owner, "A");
        var b = garage.create(owner, "B");
        var first = garage.select(owner, a.id());
        assertEquals(Optional.of(a), garage.resolve(owner, first));
        assertTrue(garage.resolve(other, first).isEmpty());
        assertTrue(garage.resolve(owner, new Garage.Handle(first.token(), first.id(), 2)).isEmpty());
        var empty = new Garage(writes::incrementAndGet);
        assertTrue(empty.ownedBy(owner).isEmpty());
        assertTrue(empty.resolve(owner, first).isEmpty());
        var copy = new Garage(garage.snapshot(), writes::incrementAndGet);
        copy.select(owner, a.id());
        assertTrue(copy.resolve(owner, first).isEmpty());
        garage.select(owner, b.id());
        assertTrue(garage.resolve(owner, first).isEmpty());
        var second = garage.select(owner, a.id());
        assertTrue(garage.resolve(owner, first).isEmpty());
        garage.clearSelection(owner);
        assertTrue(garage.resolve(owner, second).isEmpty());
        assertEquals(2, writes.get());
    }

    @Test
    void rejectsConflictsAndIllFormedNamesWithoutDirtyingTheWorld() {
        var a = garage.create(owner, "甲");
        var design = garage.saveDesign(owner, a.id());
        var rebuilt = garage.rebuild(owner, design.key());
        assertThrows(IllegalArgumentException.class, () -> new Garage(
                new Garage.Snapshot(List.of(a, a), List.of()), writes::incrementAndGet));
        assertThrows(IllegalArgumentException.class, () -> new Garage(
                new Garage.Snapshot(List.of(a), List.of(design, design)), writes::incrementAndGet));
        assertThrows(IllegalArgumentException.class, () -> new Garage(
                new Garage.Snapshot(List.of(rebuilt), List.of()), writes::incrementAndGet));
        for (String name : List.of("", "  ", "a\nb", "ab§e", "x\u202Ey", "车".repeat(25))) {
            assertThrows(IllegalArgumentException.class, () -> garage.rename(owner, a.id(), name));
        }
        garage.rename(owner, a.id(), "甲");
        garage.paint(owner, a.id(), Vehicle.Paint.AMBER);
        assertEquals(3, writes.get());
        assertEquals(a, garage.owned(owner, a.id()));
    }
}
