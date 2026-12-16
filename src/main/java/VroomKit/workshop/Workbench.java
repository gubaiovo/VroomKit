package VroomKit.workshop;

import VroomKit.VroomKitMod;
import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One-use server invitation, proposed layout and receipt. No client-supplied cost or driving properties. */
public final class Workbench {
    private Workbench() {}

    public enum Result { OK, STALE, CONFLICT, MISSING, FULL }

    public record View(UUID token, long version, String code, String name, String paint, Assembly build,
                       Optional<Assembly> previous)
            implements CustomPacketPayload {
        public static final Type<View> TYPE = id("workbench");
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.ofMember(View::write, View::new);

        public Shell body() { return build.body(); }
        public Tuning tuning() { return build.tuning(); }
        public Tires tires() { return tuning().tires(); }

        private View(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readVarLong(), in.readUtf(8), in.readUtf(48), in.readUtf(16),
                    Assembly.read(in), in.readBoolean() ? Optional.of(Assembly.read(in)) : Optional.empty());
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeVarLong(version);
            out.writeUtf(code, 8);
            out.writeUtf(name, 48);
            out.writeUtf(paint, 16);
            build.write(out);
            out.writeBoolean(previous.isPresent());
            previous.ifPresent(value -> value.write(out));
        }

        @Override public Type<View> type() { return TYPE; }
    }

    public record Apply(UUID token, long version, List<Integer> pieces, int tuningCode) implements CustomPacketPayload {
        public static final Type<Apply> TYPE = id("assemble");
        public static final StreamCodec<RegistryFriendlyByteBuf, Apply> CODEC = StreamCodec.ofMember(Apply::write, Apply::new);

        public Apply {
            if (pieces.size() > Shell.LIMIT) throw new IllegalArgumentException("Oversized draft");
            pieces = List.copyOf(pieces);
        }

        public Apply(View view, Shell draft) {
            this(view, draft, view.tuning());
        }

        public Apply(View view, Shell draft, Tires tires) {
            this(view, draft, view.tuning().withTires(tires));
        }

        public Apply(View view, Shell draft, Tuning tuning) {
            this(view.token(), view.version(), draft.pieces().stream().map(Piece::packed).toList(), tuning.code());
            if (draft.board() != tuning.board()) throw new IllegalArgumentException("Wrong board");
        }

        private Apply(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readVarLong(), java.util.Arrays.stream(in.readVarIntArray(Shell.LIMIT)).boxed().toList(), in.readVarInt());
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeVarLong(version);
            out.writeVarIntArray(pieces.stream().mapToInt(Integer::intValue).toArray());
            out.writeVarInt(tuningCode);
        }

        public Assembly proposed() {
            var tuning = Tuning.decode(tuningCode);
            return new Assembly(new Shell(pieces.stream().map(Piece::unpack).toList(), tuning.board()), tuning);
        }

        @Override public Type<Apply> type() { return TYPE; }
    }

    public record Receipt(UUID token, Result result) implements CustomPacketPayload {
        public static final Type<Receipt> TYPE = id("assembly_result");
        public static final StreamCodec<RegistryFriendlyByteBuf, Receipt> CODEC =
                StreamCodec.ofMember(Receipt::write, Receipt::new);

        private Receipt(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), result(in.readUnsignedByte()));
        }

        private static Result result(int id) {
            return id < Result.values().length ? Result.values()[id] : Result.STALE;
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeByte(result.ordinal());
        }

        @Override public Type<Receipt> type() { return TYPE; }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(String path) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, path));
    }
}
