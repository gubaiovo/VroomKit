package VroomKit.garage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class GarageDataTest {
    private final UUID owner = UUID.randomUUID();

    private Garage cars() {
        var garage = new Garage(() -> {});
        var a = garage.create(owner, "甲");
        garage.create(owner, "甲");
        garage.edit(owner, a.id(), a.name(), Vehicle.Paint.CYAN);
        var design = garage.saveDesign(owner, a.id());
        garage.rebuild(owner, design.key());
        garage.edit(owner, a.id(), "山茶", Vehicle.Paint.CYAN);
        return garage;
    }

    @Test
    void bothFramesAreDrivableAndRetainTheirFactoryOrigins() throws Exception {
        var garage = new Garage(() -> {});
        for (var origin : java.util.List.of(Vehicle.Origin.STARTER, Vehicle.Origin.LONG_STARTER,
                Vehicle.Origin.SHORT_FRAME, Vehicle.Origin.LONG_FRAME)) {
            var car = garage.create(owner, "Test", origin);
            var set = car.spec().tuning();
            assertEquals(origin.name().startsWith("LONG") ? 18 : 14, set.board().studs);
            assertEquals(origin.name().endsWith("FRAME"), car.spec().body().pieces().isEmpty());
            assertEquals(VroomKit.motion.Tuning.standard(set.board(), VroomKit.motion.Tires.ROAD), set);
            assertEquals(origin, garage.pair(owner, car.id()).origin());
        }
        var loaded = GarageData.decode(GarageFormat.encode(garage.snapshot())).requireGarage();
        assertEquals(garage.snapshot(), loaded.snapshot());
        assertThrows(IllegalArgumentException.class, () -> garage.create(owner, "Invalid", Vehicle.Origin.SPROUT));
    }

    @Test
    void upgradesOriginalCarsAndBlueprintsWithoutReassigningIdentity() throws Exception {
        var original = cars().snapshot();
        for (int schema : new int[]{1, 2, 3, 4, 5}) {
            var old = GarageFormat.encode(original);
            downgrade(old, schema);
            var copy = old.copy();
            var data = GarageData.decode(old);
            assertEquals(original, data.requireGarage().snapshot());
            assertEquals(copy, old);
            assertEquals(GarageFormat.SCHEMA, data.encode().getIntOr("schema", -1));
            assertFalse(data.isDirty());
        }
    }

    private static void downgrade(CompoundTag tag, int schema) {
        tag.putInt("schema", schema);
        if (schema < 4) tag.remove("parts");
        for (var item : tag.getListOrEmpty("cars")) {
            if (schema < 5) ((CompoundTag) item).remove("origin");
            if (schema >= 4) continue;
            ((CompoundTag) item).remove("author");
            ((CompoundTag) item).remove("note");
        }
        for (String list : new String[]{"cars", "designs"}) {
            for (var item : tag.getListOrEmpty(list)) {
                var spec = ((CompoundTag) item).getCompoundOrEmpty("spec");
                if (schema == 1) spec.remove("pieces");
                spec.remove("drive");
                spec.remove("spring");
                if (schema < 3) spec.remove("rules");
                else spec.putInt("rules", 1);
            }
        }
    }

    @Test
    void rejectsUnlistedSlotsDrivingValuesAndTiresUnavailableInOldVersions() {
        for (String key : new String[]{"speed", "acceleration", "suspension", "gearbox", "radius", "mass"}) {
            reject(t -> first(t).getCompoundOrEmpty("spec").putDouble(key, 99));
        }
        reject(t -> first(t).getCompoundOrEmpty("spec").putInt("rules", 999));
        reject(t -> first(t).getCompoundOrEmpty("spec").putString("model", "vroomkit:other"));
        reject(t -> first(t).getCompoundOrEmpty("spec").putString("spring", "vroomkit:float"));
        reject(t -> first(t).getCompoundOrEmpty("spec").putString("drive", "vroomkit:turbo"));
        reject(t -> first(t).getCompoundOrEmpty("spec").remove("drive"));
        reject(t -> {
            downgrade(t, 5);
            first(t).getCompoundOrEmpty("spec").putString("model", "vroomkit:long");
        });
        reject(t -> first(t).getCompoundOrEmpty("spec").putString("tires", "vroomkit:tire_boost"));
        reject(t -> {
            downgrade(t, 2);
            first(t).getCompoundOrEmpty("spec").putString("tires", "vroomkit:tire_tread");
        });
    }

    @Test
    void doesNotGuessMissingGeometryOrLoadUntrustedPieceNumbers() {
        reject(t -> first(t).getCompoundOrEmpty("spec").remove("pieces"));
        reject(t -> first(t).getCompoundOrEmpty("spec").putIntArray("pieces", new int[]{-1}));
        reject(t -> first(t).getCompoundOrEmpty("spec").putIntArray("pieces", new int[0]));
    }

    @Test
    void compressedNbtRetainsCarsDesignsAndOwnerButNotTheActiveSelection() throws Exception {
        var original = cars();
        var root = GarageFormat.encode(original.snapshot());
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, out);
        var tags = NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()), NbtAccounter.create(65536));
        var data = GarageData.decode(tags);
        var copy = data.requireGarage();
        assertEquals(original.snapshot(), copy.snapshot());
        assertEquals(root, data.encode());
        assertTrue(original.selected(owner).isPresent());
        assertTrue(copy.selected(owner).isEmpty());
        var first = copy.ownedBy(owner).getFirst();
        copy.select(owner, first.id());
        assertFalse(data.isDirty());
        copy.edit(owner, first.id(), first.name(), Vehicle.Paint.RED);
        assertTrue(data.isDirty());
        assertNotEquals(root, data.encode());
    }

    @Test
    void designPayloadContainsNoCarIdOwnershipOrSession() {
        var garage = cars();
        String design = GarageFormat.encode(garage.snapshot()).getListOrEmpty("designs").toString();
        assertTrue(design.contains("work_"));
        assertFalse(design.contains(owner.toString()));
        assertFalse(design.contains("car_"));
        assertFalse(design.contains("holder_version"));
        assertFalse(design.contains("session"));
    }

    @Test
    void oldAndFutureSchemasAreNeverLoadedOrMarkedDirty() {
        for (int version : new int[]{0, GarageFormat.SCHEMA + 1, Integer.MAX_VALUE}) {
            reject(tag -> tag.putInt("schema", version), GarageData.Problem.UNSUPPORTED);
        }
    }

    @Test
    void incompleteOrInconsistentDataCannotPartiallyLoad() {
        reject(t -> t.remove("schema"));
        reject(t -> t.putLong("schema", 1));
        reject(t -> t.putString("new_field", "future"));
        reject(t -> t.remove("designs"));
        reject(t -> t.getListOrEmpty("designs").clear());
        reject(t -> t.getListOrEmpty("cars").add(StringTag.valueOf("bad")));
        reject(t -> t.getListOrEmpty("cars").add(first(t).copy()));
        reject(t -> first(t).putString("owner", "1-2-3-4-5"));
        reject(t -> first(t).putLong("holder_version", 0));
        reject(t -> first(t).putString("state", "lost"));
        reject(t -> first(t).putString("id", "box_00000000000000000000000000000000"));
        reject(t -> first(t).getCompoundOrEmpty("spec").remove("tires"));
        reject(t -> first(t).getCompoundOrEmpty("spec").putString("shell", "vroomkit:missing"));
        reject(t -> t.getListOrEmpty("designs").getCompoundOrEmpty(0).putString("owner", owner.toString()));
    }

    @Test
    void unreadableExistingFilesCannotBecomeNewGarages(@TempDir Path folder) throws Exception {
        var path = folder.resolve("garage.dat");
        GarageData.requireAbsent(path);
        byte[] corrupt = {31, -117, 8, 0};
        Files.write(path, corrupt);
        var problem = assertThrows(GarageData.Unavailable.class, () -> GarageData.requireAbsent(path));
        assertEquals(GarageData.Problem.DAMAGED, problem.reason);
        assertArrayEquals(corrupt, Files.readAllBytes(path));
        assertThrows(GarageData.Unavailable.class, () -> GarageData.requireAbsent(folder));
    }

    private static CompoundTag first(CompoundTag tag) {
        return tag.getListOrEmpty("cars").getCompoundOrEmpty(0);
    }

    private void reject(Consumer<CompoundTag> change) {
        reject(change, GarageData.Problem.DAMAGED);
    }

    private void reject(Consumer<CompoundTag> change, GarageData.Problem expected) {
        var tag = GarageFormat.encode(cars().snapshot());
        change.accept(tag);
        var before = tag.copy();
        var data = GarageData.decode(tag);
        assertEquals(expected, assertThrows(GarageData.Unavailable.class, data::requireGarage).reason);
        assertFalse(data.isDirty());
        assertThrows(IllegalStateException.class, data::encode);
        assertEquals(before, tag);
    }
}
