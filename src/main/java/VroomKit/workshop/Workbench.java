package VroomKit.workshop;

import VroomKit.VroomKitMod;
import VroomKit.motion.Tires;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One-use server invitation, proposed layout and receipt. No client-supplied cost or driving properties. */
public final class Workbench {
    private Workbench() {}

    public enum Result { OK, STALE, CONFLICT, MISSING, FULL }

    public record View(UUID token, long version, String code, String name, String paint, Shell body, Tires tires)
            implements CustomPacketPayload {
        public static final Type<View> TYPE = id("workbench");
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.ofMember(View::write, View::new);

        private View(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readVarLong(), in.readUtf(8), in.readUtf(48), in.readUtf(16),
                    Shell.unpack(in.readVarIntArray(Shell.LIMIT)).checked(), Tires.decode(in.readVarInt()));
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeVarLong(version);
            out.writeUtf(code, 8);
            out.writeUtf(name, 48);
            out.writeUtf(paint, 16);
            out.writeVarIntArray(body.packed());
            out.writeVarInt(tires.code);
        }

        @Override public Type<View> type() { return TYPE; }
    }

    public record Apply(UUID token, long version, List<Integer> pieces, int tireCode) implements CustomPacketPayload {
        public static final Type<Apply> TYPE = id("assemble");
        public static final StreamCodec<RegistryFriendlyByteBuf, Apply> CODEC = StreamCodec.ofMember(Apply::write, Apply::new);

        public Apply {
            if (pieces.size() > Shell.LIMIT) throw new IllegalArgumentException("Oversized draft");
            pieces = List.copyOf(pieces);
        }

        public Apply(View view, Shell draft) {
            this(view, draft, view.tires());
        }

        public Apply(View view, Shell draft, Tires tires) {
            this(view.token(), view.version(), draft.pieces().stream().map(Piece::packed).toList(), tires.code);
        }

        private Apply(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readVarLong(), java.util.Arrays.stream(in.readVarIntArray(Shell.LIMIT)).boxed().toList(), in.readVarInt());
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeVarLong(version);
            out.writeVarIntArray(pieces.stream().mapToInt(Integer::intValue).toArray());
            out.writeVarInt(tireCode);
        }

        public Shell proposed() {
            return new Shell(pieces.stream().map(Piece::unpack).toList()).checked();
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
