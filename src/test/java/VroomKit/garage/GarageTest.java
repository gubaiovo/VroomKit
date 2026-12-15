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
        var repaint = garage.edit(owner, a.id(), a.name(), Vehicle.Paint.CYAN);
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
        assertThrows(IllegalArgumentException.class, () -> garage.edit(other, a.id(), a.name(), Vehicle.Paint.RED));
        assertThrows(IllegalArgumentException.class, () -> garage.edit(other, a.id(), "mine", a.spec().paint()));
        assertThrows(IllegalArgumentException.class, () -> garage.saveDesign(other, a.id()));
        assertEquals(before, garage.snapshot());
        assertEquals(3, writes.get());
    }

    @Test
    void rebuildingUsesTheFrozenDesignAndCreatesNewOwnership() {
        var a = garage.create(owner, "云朵");
        var cyan = garage.edit(owner, a.id(), a.name(), Vehicle.Paint.CYAN);
        var saved = garage.saveDesign(owner, a.id());
        var next = garage.saveDesign(owner, a.id());
        assertNotEquals(saved.key(), next.key());
        assertEquals(1, saved.key().revision());
        garage.edit(owner, a.id(), "草莓", Vehicle.Paint.RED);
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
    void oneInscriptionPreservesTheSourceAndBoxAndNeverPartiallyWrites() {
        var original = garage.create(owner, "S-01");
        var source = garage.saveDesign(owner, original.id());
        var built = garage.pair(owner, garage.rebuild(owner, source.key()).id());
        var key = new Garage.Key(built.id(), built.holderVersion());
        var plate = new Vehicle.Plate("秋日", "给下一次绕桌的自己");
        int before = writes.get();
        assertThrows(IllegalArgumentException.class,
                () -> garage.inscribe(owner, built.id(), " ", plate, Vehicle.Paint.MINT));
        assertThrows(IllegalArgumentException.class,
                () -> garage.inscribe(other, built.id(), "copy", plate, Vehicle.Paint.RED));
        assertSame(built, garage.resolveKey(owner, key));
        assertEquals(before, writes.get());

        var signed = garage.inscribe(owner, built.id(), "远行", plate, Vehicle.Paint.MINT);
        assertEquals(signed, garage.inscribe(owner, built.id(), "远行", plate, Vehicle.Paint.MINT));
        assertEquals(before + 1, writes.get());
        var reload = new Garage(garage.snapshot(), writes::incrementAndGet);
        assertEquals(signed, reload.resolveKey(owner, key));
        assertEquals(plate, signed.plate());
        assertEquals("远行", signed.name());
        assertEquals("design", signed.series());
        assertEquals(built.source(), signed.source());
        assertEquals(built.spec().painted(Vehicle.Paint.MINT), signed.spec());
        assertEquals(original, reload.owned(owner, original.id()));
        assertEquals(source, reload.blueprint(source.key()));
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
            assertThrows(IllegalArgumentException.class, () -> garage.edit(owner, a.id(), name, Vehicle.Paint.RED));
        }
        garage.edit(owner, a.id(), "甲", Vehicle.Paint.AMBER);
        assertEquals(3, writes.get());
        assertEquals(a, garage.owned(owner, a.id()));
    }
}
