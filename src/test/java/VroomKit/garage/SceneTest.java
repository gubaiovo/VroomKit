package VroomKit.garage;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static VroomKit.garage.ScenePiece.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class SceneTest {
    private final UUID player = UUID.randomUUID();
    private final AtomicInteger saves = new AtomicInteger();
    private final Garage garage = new Garage(saves::incrementAndGet);
    private final Garage.Key a = pair();
    private final Garage.Key b = pair();

    private Garage.Key pair() {
        var car = garage.create(player, "S-01");
        var paired = garage.pair(player, car.id());
        return new Garage.Key(paired.id(), paired.holderVersion());
    }

    private static ScenePiece part(Garage.Key key, ScenePiece.Kind kind, int x) {
        return new ScenePiece(key.id(), kind, "minecraft:overworld", new BlockPos(x, 65, 8),
                Direction.EAST, UUID.randomUUID());
    }

    @Test
    void tenPackingCyclesNextToAnotherBoxKeepOneOfEachAndNoExtraController() {
        var neighbor = List.of(part(b, LID, 1), part(b, TRAY, 2), part(b, CASE, 3));
        garage.setParts(player, b, List.of(), neighbor);
        for (int i = 0; i < 10; i++) {
            var first = List.of(part(a, LID, 4), part(a, TRAY, 5));
            garage.setParts(player, a, List.of(), first);
            var second = List.of(first.getFirst(), part(a, TRAY, 7), part(a, CASE, 6));
            garage.setParts(player, a, first, second);
            assertThrows(IllegalArgumentException.class, () -> garage.setParts(player, a, first, List.of()));
            assertEquals(second, garage.parts(a.id()));
            assertTrue(garage.shelved(a.id()));
            assertThrows(IllegalArgumentException.class, () -> garage.deploy(player, a));
            assertThrows(IllegalArgumentException.class, () -> garage.begin(player, a.id()));
            garage.setParts(player, a, second, List.of());
            assertEquals(neighbor, garage.parts(b.id()));
            assertFalse(garage.shelved(a.id()));
            assertTrue(garage.pack(garage.deploy(player, a)));
        }
        assertEquals(2, garage.ownedBy(player).size());
        assertEquals(2, garage.resolveKey(player, a).holderVersion());
        assertEquals(2, garage.resolveKey(player, b).holderVersion());
    }

    @Test
    void staleOrForeignRequestsAndDuplicateAnchorsCannotAlterEitherBox() {
        var lid = part(a, LID, 1);
        var tray = part(a, TRAY, 2);
        var before = List.of(lid, tray);
        garage.setParts(player, a, List.of(), before);
        int count = saves.get();
        assertThrows(IllegalArgumentException.class, () -> garage.setParts(player, b, List.of(), before));
        assertThrows(IllegalArgumentException.class, () -> garage.setParts(UUID.randomUUID(), a, before, List.of()));
        assertThrows(IllegalArgumentException.class, () -> garage.setParts(player, b, List.of(), List.of(part(b, CASE, 2))));
        assertThrows(IllegalArgumentException.class, () -> garage.setParts(player, a, before, List.of(lid, part(a, LID, 3))));
        assertEquals(count, saves.get());
        assertEquals(before, garage.parts(a.id()));
        garage.pair(player, a.id());
        assertThrows(IllegalArgumentException.class, () -> garage.setParts(player, a, before, List.of()));
    }

    @Test
    void reloadKeepsLabelsAndLocationsOnOriginalCarsOnly() throws Exception {
        var plate = new Vehicle.Plate("阿青", "第一辆猫耳车");
        garage.inscribe(player, a.id(), "薄荷", plate);
        var design = garage.saveDesign(player, a.id());
        var parts = List.of(part(a, LID, 3), part(a, CASE, 4));
        garage.setParts(player, a, List.of(), parts);
        var data = GarageFormat.encode(garage.snapshot());
        var restored = GarageData.decode(data).requireGarage();
        assertEquals(garage.snapshot(), restored.snapshot());
        var fresh = restored.rebuild(player, design.key());
        assertEquals(Vehicle.Plate.EMPTY, fresh.plate());
        assertTrue(restored.parts(fresh.id()).isEmpty());
        assertEquals(plate, restored.resolveKey(player, a).plate());
        assertThrows(IllegalArgumentException.class, () -> restored.inscribe(player, a.id(), "换名", plate));
        assertThrows(IllegalArgumentException.class, () -> new Vehicle.Plate("x", "\n"));
        assertThrows(IllegalArgumentException.class, () -> new Vehicle.Plate("x".repeat(17), ""));
        for (String key : List.of("seal", "car", "dimension", "kind", "facing")) {
            var broken = data.copy();
            broken.getListOrEmpty("parts").getCompoundOrEmpty(0).putString(key, "bad input");
            assertThrows(GarageData.Unavailable.class, () -> GarageData.decode(broken).requireGarage());
        }
        var orphaned = data.copy();
        orphaned.getListOrEmpty("parts").getCompoundOrEmpty(0).putString("car", Vehicle.Id.fresh().value());
        assertThrows(GarageData.Unavailable.class, () -> GarageData.decode(orphaned).requireGarage());
    }
}
