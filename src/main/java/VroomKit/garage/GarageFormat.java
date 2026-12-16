package VroomKit.garage;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Shell;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** Strict, all-or-nothing NBT. A partial decode must never replace the original collection. */
final class GarageFormat {
    static final int SCHEMA = 6;

    static boolean supports(int schema) {
        return schema >= 1 && schema <= SCHEMA;
    }

    private GarageFormat() {}

    static CompoundTag encode(Garage.Snapshot snapshot) {
        var data = new CompoundTag();
        data.putInt("schema", SCHEMA);
        var cars = new ListTag();
        for (var car : snapshot.cars()) {
            var tag = new CompoundTag();
            tag.putString("id", car.id().value());
            tag.putString("owner", car.owner().toString());
            tag.putLong("holder_version", car.holderVersion());
            tag.putString("state", car.state().name().toLowerCase(Locale.ROOT));
            tag.putString("name", car.name());
            tag.putString("origin", car.origin().name().toLowerCase(Locale.ROOT));
            tag.putString("author", car.plate().author());
            tag.putString("note", car.plate().note());
            tag.put("spec", spec(car.spec()));
            tag.put("source", car.source().map(GarageFormat::key).orElseGet(CompoundTag::new));
            cars.add(tag);
        }
        var designs = new ListTag();
        for (var design : snapshot.designs()) {
            var tag = new CompoundTag();
            tag.put("key", key(design.key()));
            tag.putString("title", design.title());
            tag.put("spec", spec(design.spec()));
            designs.add(tag);
        }
        var parts = new ListTag();
        for (var part : snapshot.parts()) {
            var tag = new CompoundTag();
            tag.putString("car", part.car().value());
            tag.putString("kind", part.kind().name().toLowerCase(Locale.ROOT));
            tag.putString("dimension", part.dimension());
            tag.putInt("x", part.pos().getX());
            tag.putInt("y", part.pos().getY());
            tag.putInt("z", part.pos().getZ());
            tag.putString("facing", part.facing().getSerializedName());
            tag.putString("seal", part.seal().toString());
            parts.add(tag);
        }
        data.put("parts", parts);
        data.put("cars", cars);
        data.put("designs", designs);
        return data;
    }

    private static CompoundTag spec(Vehicle.Spec spec) {
        var tag = new CompoundTag();
        tag.putString("model", spec.model());
        tag.putString("shell", spec.shell());
        tag.putIntArray("pieces", spec.body().packed());
        tag.putString("tires", spec.tires().id());
        tag.putString("drive", spec.tuning().drive().id());
        tag.putString("spring", spec.tuning().spring().id());
        tag.putInt("rules", Tuning.RULES);
        tag.putString("paint", spec.paint().name().toLowerCase(Locale.ROOT));
        return tag;
    }

    private static CompoundTag key(Blueprint.Key key) {
        var tag = new CompoundTag();
        tag.putString("work_id", key.workId());
        tag.putInt("revision", key.revision());
        return tag;
    }

    static Garage.Snapshot decode(CompoundTag data) {
        int version = required(data, "schema", IntTag.class).value();
        if (!supports(version)) {
            throw new IllegalArgumentException("Unsupported garage schema");
        }
        if (version < 4) requireKeys(data, "schema", "cars", "designs");
        else requireKeys(data, "schema", "cars", "designs", "parts");
        return new Garage.Snapshot(readList(data, "cars", item -> vehicle(item, version)),
                readList(data, "designs", item -> blueprint(item, version)),
                version < 4 ? List.of() : readList(data, "parts", GarageFormat::piece));
    }

    private static ScenePiece piece(CompoundTag tag) {
        requireKeys(tag, "car", "kind", "dimension", "x", "y", "z", "facing", "seal");
        var pos = new BlockPos(required(tag, "x", IntTag.class).value(),
                required(tag, "y", IntTag.class).value(), required(tag, "z", IntTag.class).value());
        var seal = UUID.fromString(text(tag, "seal"));
        if (!seal.toString().equals(text(tag, "seal"))) throw new IllegalArgumentException("Invalid scene seal");
        return new ScenePiece(new Vehicle.Id(text(tag, "car")), value(ScenePiece.Kind.class, text(tag, "kind")),
                text(tag, "dimension"), pos, value(Direction.class, text(tag, "facing")), seal);
    }

    private static Vehicle vehicle(CompoundTag tag, int version) {
        Vehicle.Plate plate;
        if (version < 4) {
            requireKeys(tag, "id", "owner", "holder_version", "state", "name", "spec", "source");
            plate = Vehicle.Plate.EMPTY;
        } else {
            if (version == 4) requireKeys(tag, "id", "owner", "holder_version", "state", "name", "spec", "source", "author", "note");
            else requireKeys(tag, "id", "owner", "holder_version", "state", "name", "spec", "source", "author", "note", "origin");
            plate = new Vehicle.Plate(text(tag, "author"), text(tag, "note"));
        }
        var rawOwner = text(tag, "owner");
        var owner = UUID.fromString(rawOwner);
        if (!owner.toString().equals(rawOwner)) throw new IllegalArgumentException("Invalid owner");
        var source = required(tag, "source", CompoundTag.class);
        var origin = version >= 5 ? value(Vehicle.Origin.class, text(tag, "origin"))
                : source.isEmpty() ? Vehicle.Origin.STARTER : Vehicle.Origin.DESIGN;
        if (version == 5 && origin.ordinal() > Vehicle.Origin.REBUILT.ordinal()) {
            throw new IllegalArgumentException("Invalid legacy origin");
        }
        return new Vehicle(new Vehicle.Id(text(tag, "id")), owner,
                required(tag, "holder_version", LongTag.class).value(),
                value(Vehicle.State.class, text(tag, "state")), text(tag, "name"),
                readSpec(required(tag, "spec", CompoundTag.class), version),
                source.isEmpty() ? Optional.empty() : Optional.of(readKey(source)), plate, origin);
    }

    private static Blueprint blueprint(CompoundTag tag, int version) {
        requireKeys(tag, "key", "title", "spec");
        return new Blueprint(readKey(required(tag, "key", CompoundTag.class)), text(tag, "title"),
                readSpec(required(tag, "spec", CompoundTag.class), version));
    }

    private static Blueprint.Key readKey(CompoundTag tag) {
        requireKeys(tag, "work_id", "revision");
        return new Blueprint.Key(text(tag, "work_id"), required(tag, "revision", IntTag.class).value());
    }

    private static Vehicle.Spec readSpec(CompoundTag tag, int version) {
        switch (version) {
            case 1 -> requireKeys(tag, "model", "shell", "tires", "paint");
            case 2 -> requireKeys(tag, "model", "shell", "tires", "paint", "pieces");
            case 3, 4, 5 -> requireKeys(tag, "model", "shell", "tires", "paint", "pieces", "rules");
            default -> requireKeys(tag, "model", "shell", "tires", "paint", "pieces", "drive", "spring", "rules");
        }
        if (version >= 3 && required(tag, "rules", IntTag.class).value() != (version < 6 ? Tires.RULES : Tuning.RULES)) {
            throw new IllegalArgumentException("Unknown driving rules");
        }
        var board = Tuning.Board.fromId(text(tag, "model"));
        var tires = Tires.fromId(text(tag, "tires"));
        if (version < 6 && board != Tuning.Board.SHORT) throw new IllegalArgumentException("Invalid legacy board");
        if (version < 3 && tires != Tires.ROAD) throw new IllegalArgumentException("Invalid legacy tires");
        var tuning = version < 6 ? Tuning.standard(board, tires)
                : new Tuning(board, Tuning.Drive.fromId(text(tag, "drive")), tires, Tuning.Spring.fromId(text(tag, "spring")));
        var body = version == 1 ? Shell.STOCK : Shell.unpack(required(tag, "pieces", IntArrayTag.class).getAsIntArray(), board);
        var spec = new Vehicle.Spec(tuning, value(Vehicle.Paint.class, text(tag, "paint")), body);
        if (version < 5 && spec.paint().ordinal() > Vehicle.Paint.RED.ordinal()) throw new IllegalArgumentException("Unknown legacy paint");
        if (!spec.shell().equals(text(tag, "shell"))) throw new IllegalArgumentException("Mismatched shell");
        return spec;
    }

    private static <T extends Enum<T>> T value(Class<T> type, String name) {
        var result = Enum.valueOf(type, name.toUpperCase(Locale.ROOT));
        if (!result.name().toLowerCase(Locale.ROOT).equals(name)) throw new IllegalArgumentException("Invalid value");
        return result;
    }

    private static <T> List<T> readList(CompoundTag data, String name, Function<CompoundTag, T> read) {
        var list = required(data, name, ListTag.class);
        var result = new ArrayList<T>(list.size());
        for (var entry : list) {
            if (!(entry instanceof CompoundTag tag)) throw new IllegalArgumentException("Invalid " + name);
            result.add(read.apply(tag));
        }
        return result;
    }

    private static void requireKeys(CompoundTag tag, String... keys) {
        if (!tag.keySet().equals(Set.of(keys))) throw new IllegalArgumentException("Unexpected or missing fields");
    }

    private static String text(CompoundTag tag, String key) {
        return required(tag, key, StringTag.class).value();
    }

    private static <T extends Tag> T required(CompoundTag tag, String key, Class<T> type) {
        var value = tag.get(key);
        if (!type.isInstance(value)) throw new IllegalArgumentException("Missing or invalid " + key);
        return type.cast(value);
    }
}
