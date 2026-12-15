package VroomKit.garage;

import VroomKit.challenge.SeriesCars;
import VroomKit.challenge.Starbridge;
import VroomKit.garage.InventoryCommit.Slot;
import VroomKit.motion.Tires;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class AlbumTest {
    @TempDir Path root;
    private final UUID owner = UUID.randomUUID();

    private static InventoryCommit key() {
        return new InventoryCommit(UUID.randomUUID(), List.of(new Slot(1, Parcel.CASE, 1, 0),
                new Slot(5, Starbridge.KEY, 3, 2)));
    }

    @Test void everyIndexInEveryRoundIsReachableOnce() {
        var album = Album.empty(owner);
        var first = new HashSet<Starbridge>();
        var ids = new HashSet<Vehicle.Id>();
        for (int i = 0; i < 10; i++) {
            var box = UUID.randomUUID();
            var debit = key();
            assertEquals(5 - i % 5, album.available().size());
            int index = (i + 1) % album.available().size();
            var selected = album.available().get(index);
            var committed = album.reserve(box, debit).decide(index);
            var paid = committed.release(debit.id().toString());
            var draw = paid.previous(debit.id());
            assertEquals(selected, draw.prize());
            assertTrue(paid.used(box));
            assertThrows(WorldFile.Fault.class, () -> paid.reserve(box, key()));
            assertThrows(WorldFile.Fault.class, () -> paid.reserve(UUID.randomUUID(), debit));
            assertTrue(first.add(selected));
            if (i % 5 == 4) first.clear();
            var gift = Parcel.series(owner, draw);
            assertEquals(selected.count, gift.remaining());
            if (selected.car()) {
                var car = gift.vehicle();
                assertTrue(ids.add(car.id()));
                assertEquals(selected == Starbridge.COMET ? SeriesCars.COMET.body() : SeriesCars.PAPER_MOON.body(),
                        car.spec().body());
                assertEquals(selected == Starbridge.COMET ? Tires.ROAD : Tires.TREAD, car.spec().tires());
                var garage = new Garage(() -> {});
                garage.receive(car);
                assertEquals(garage.snapshot(), GarageFormat.decode(GarageFormat.encode(garage.snapshot())));
            } else assertNull(gift.car());
            album = paid;
        }
        assertEquals(4, ids.size());
        assertEquals(Starbridge.ALL, album.available());
        assertTrue(Album.empty(owner).draws().isEmpty());
    }

    @Test void reservationCanRollBackButDrawAndConsumptionCannotPartCompany() {
        var file = new WorldFile<>(root.resolve("series.vk"), Album.class);
        var original = Album.empty(owner);
        var box = UUID.randomUUID();
        var debit = key();
        var hold = original.reserve(box, debit);
        file.put(null, hold);
        assertEquals(original, file.read().release(""));
        assertThrows(WorldFile.Fault.class, () -> hold.release(debit.id().toString()));
        assertThrows(WorldFile.Fault.class, () -> hold.reserve(UUID.randomUUID(), key()));
        var committed = hold.decide(3);
        file.put(hold, committed);
        assertEquals(committed, file.read());
        assertEquals("", file.read().receipt());
        assertThrows(WorldFile.Fault.class, () -> committed.release(""));
        assertThrows(IllegalStateException.class, () -> committed.decide(4));
        var paid = file.read().release(debit.id().toString());
        assertEquals(committed.draws(), paid.draws());
        file.put(committed, paid);
        assertEquals(4, file.read().available().size());
        assertEquals(debit.id().toString(), file.read().receipt());
        assertThrows(WorldFile.Fault.class, () -> file.put(committed, original));
    }

    @Test void incompatibleAndTamperedPoolsAndPaymentsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Album(owner, "vroomkit:starbridge_v2", List.of(), null));
        var hold = Album.empty(owner).reserve(UUID.randomUUID(), key());
        var committed = hold.decide(0);
        var draw = committed.draws().getFirst();
        assertThrows(WorldFile.Fault.class, () -> new Album(owner, Starbridge.POOL, List.of(draw,
                new Album.Draw(UUID.randomUUID(), UUID.randomUUID(), draw.prize(), null)), null));
        assertThrows(IllegalArgumentException.class, () -> new Album.Hold(UUID.randomUUID(),
                new InventoryCommit(UUID.randomUUID(), List.of(new Slot(0, Starbridge.KEY, 1, 0)))));
    }
}
