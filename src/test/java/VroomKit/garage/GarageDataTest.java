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
    void upgradesOriginalCarsAndBlueprintsWithoutReassigningIdentity() throws Exception {
        var original = cars().snapshot();
        var old = GarageFormat.encode(original);
        old.putInt("schema", 1);
        for (String list : new String[]{"cars", "designs"}) {
            old.getListOrEmpty(list).forEach(item -> ((CompoundTag) item).getCompoundOrEmpty("spec").remove("pieces"));
        }
        var copy = old.copy();
        var data = GarageData.decode(old);
        assertEquals(original, data.requireGarage().snapshot());
        assertEquals(copy, old);
        assertEquals(2, data.encode().getIntOr("schema", -1));
        assertFalse(data.isDirty());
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
        for (int version : new int[]{0, 3, Integer.MAX_VALUE}) {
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
