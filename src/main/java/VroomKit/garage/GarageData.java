package VroomKit.garage;

import VroomKit.VroomKitMod;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;

/** One SavedData instance per save, shared by all dimensions on the integrated server. */
final class GarageData extends SavedData {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "garage");
    private static final SavedDataType<GarageData> TYPE = new SavedDataType<>(
            ID, GarageData::new, CompoundTag.CODEC.xmap(GarageData::decode, GarageData::encode));

    enum Problem { UNSUPPORTED, DAMAGED }

    static final class Unavailable extends Exception {
        final Problem reason;

        Unavailable(Problem reason) {
            super(reason.name());
            this.reason = reason;
        }
    }

    private final Garage garage;
    private final Problem problem;

    private GarageData() {
        garage = new Garage(this::setDirty);
        problem = null;
    }

    private GarageData(Garage.Snapshot snapshot) {
        garage = new Garage(snapshot, this::setDirty);
        problem = null;
    }

    private GarageData(Problem problem) {
        garage = null;
        this.problem = problem;
    }

    static Garage open(MinecraftServer server) throws Unavailable {
        var storage = server.getDataStorage();
        var data = storage.get(TYPE);
        if (data == null) {
            // Vanilla returns null both for a missing file and for a failed read. Only
            // proven absence is a new garage. computeIfAbsent would dirty a replacement.
            var file = ID.withSuffix(".dat").resolveAgainst(server.getWorldPath(LevelResource.DATA));
            requireAbsent(file);
            data = new GarageData();
            storage.set(TYPE, data);
            data.setDirty(false);
        }
        return data.requireGarage();
    }

    static void receive(MinecraftServer server, Vehicle car) {
        try {
            var garage = open(server);
            garage.receive(car);
            server.getDataStorage().saveAndJoin();
            var path = ID.withSuffix(".dat").resolveAgainst(server.getWorldPath(LevelResource.DATA));
            var tag = NbtIo.readCompressed(path, NbtAccounter.defaultQuota()).getCompoundOrEmpty("data");
            if (!GarageFormat.decode(tag).cars().contains(car)) throw new WorldFile.Fault("Missing boxed vehicle");
        } catch (java.io.IOException | Unavailable | RuntimeException failure) {
            throw new WorldFile.Fault("Vehicle save not verified: " + car.id().shortCode(), failure);
        }
    }

    static void requireAbsent(Path file) throws Unavailable {
        if (!Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) throw new Unavailable(Problem.DAMAGED);
    }

    static GarageData decode(CompoundTag tag) {
        if (tag.get("schema") instanceof IntTag schema && !GarageFormat.supports(schema.value())) {
            return new GarageData(Problem.UNSUPPORTED);
        }
        try {
            return new GarageData(GarageFormat.decode(tag));
        } catch (IllegalArgumentException ex) {
            return new GarageData(Problem.DAMAGED);
        }
    }

    Garage requireGarage() throws Unavailable {
        if (problem != null) throw new Unavailable(problem);
        return garage;
    }

    CompoundTag encode() {
        if (problem != null) throw new IllegalStateException("Refusing to overwrite an unreadable garage");
        return GarageFormat.encode(garage.snapshot());
    }
}
