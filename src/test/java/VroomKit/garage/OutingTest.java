package VroomKit.garage;

import VroomKit.control.DrivingRange;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OutingTest {
    private final UUID player = UUID.randomUUID();
    private final AtomicInteger writes = new AtomicInteger();
    private final Garage garage = new Garage(writes::incrementAndGet);
    private final Vehicle first = garage.create(player, "S-01");
    private final Vehicle second = garage.create(player, "S-01");

    private Garage.Key pair(Vehicle car) {
        var paired = garage.pair(player, car.id());
        return new Garage.Key(paired.id(), paired.holderVersion());
    }

    @Test
    void aCopiedKitCannotCreateAnotherCarOrRetireANewerOuting() {
        var key = pair(first);
        var other = pair(second);
        var active = garage.deploy(player, key);
        var copy = new Garage.Key(key.id(), key.version());
        assertThrows(IllegalArgumentException.class, () -> garage.deploy(player, copy));
        assertThrows(IllegalArgumentException.class, () -> garage.deploy(player, other));
        assertThrows(IllegalArgumentException.class, () -> pair(first));
        assertTrue(garage.pack(active));
        var again = garage.deploy(player, key);
        assertFalse(garage.pack(active));
        assertTrue(garage.active(again));
        assertEquals(Vehicle.State.DEPLOYED, garage.owned(player, first.id()).state());
        assertTrue(garage.pack(again));
        assertEquals(2, garage.ownedBy(player).size());
    }

    @Test
    void oldOrForeignReferencesAreRejectedWithoutMutation() {
        var old = pair(first);
        var current = pair(first);
        int before = writes.get();
        assertThrows(IllegalArgumentException.class, () -> garage.deploy(player, old));
        assertThrows(IllegalArgumentException.class, () -> garage.deploy(UUID.randomUUID(), current));
        assertThrows(IllegalArgumentException.class, () -> garage.deploy(player, new Garage.Key(second.id(), 1)));
        assertThrows(IllegalArgumentException.class, () -> new Garage(() -> {}).deploy(player, current));
        assertEquals(before, writes.get());
    }

    @Test
    void repeatedPacksAndReloadsKeepBothKitsAndResetTheTemporaryRange() {
        var a = pair(first);
        var b = pair(second);
        var snapshot = garage.snapshot();
        int before = writes.get();
        var current = garage;
        for (int i = 0; i < 8; i++) {
            final var live = current;
            assertEquals(DrivingRange.DEFAULT, live.range());
            live.setRange(new DrivingRange(16));
            var out = live.deploy(player, i % 2 == 0 ? a : b);
            assertThrows(IllegalArgumentException.class, () -> live.setRange(new DrivingRange(32)));
            assertEquals(snapshot, live.snapshot());
            assertTrue(live.pack(out));
            assertFalse(live.pack(out));
            current = new Garage(GarageFormat.decode(GarageFormat.encode(live.snapshot())), writes::incrementAndGet);
            assertFalse(current.pack(out));
            assertEquals(snapshot, current.snapshot());
        }
        assertEquals(before, writes.get());
    }

    @Test
    void aMidRunSavePreservesTheSameBoxedCarAndRejectsTheOldSession() {
        var key = pair(first);
        var car = garage.edit(player, first.id(), "海风", Vehicle.Paint.CYAN);
        var design = garage.saveDesign(player, first.id());
        var snapshot = garage.snapshot();
        var outing = garage.deploy(player, key);
        assertThrows(IllegalArgumentException.class, () -> garage.edit(player, first.id(), "X", Vehicle.Paint.RED));
        var loaded = new Garage(GarageFormat.decode(GarageFormat.encode(garage.snapshot())), writes::incrementAndGet);
        assertEquals(car, loaded.resolveKey(player, key));
        assertEquals(design, loaded.blueprint(design.key()));
        assertEquals(snapshot, loaded.snapshot());
        assertFalse(loaded.pack(outing));
        assertTrue(garage.active(outing));
        assertTrue(garage.pack(outing));
        assertEquals(snapshot, garage.snapshot());
    }
}
