package VroomKit.challenge;

import VroomKit.VroomKitMod;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.EnumStreamCodec;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A client may turn or confirm one server-issued site. It never supplies a position or a design. */
public final class CourseBook {
    private CourseBook() {}

    /** A reason for the result screen. Only the original server-side run can authorize a grant. */
    public enum End { UNKNOWN, PRACTICED, LEFT, CONTROLLER, MODE, BLOCKED, RANGE, INTERRUPTED }

    public enum Problem { CLEAR, GROUND, OCCUPIED, ENTITY, PROTECTED, HEIGHT, UNLOADED, REACH, LENGTH, SLOPE, OVERLAP }

    public record Check(Problem problem, BlockPos pos) {
        public static final Check CLEAR = new Check(Problem.CLEAR, BlockPos.ZERO);

        public Check(RegistryFriendlyByteBuf in) {
            this(in.readEnum(Problem.class), in.readBlockPos());
        }

        public void write(RegistryFriendlyByteBuf out) {
            out.writeEnum(problem);
            out.writeBlockPos(pos);
        }

        public boolean clear() { return problem == Problem.CLEAR; }
    }

    private static Official readStage(RegistryFriendlyByteBuf in) {
        return Official.find(in.readUtf(40), in.readVarInt());
    }

    private static void writeStage(RegistryFriendlyByteBuf out, Official stage) {
        out.writeUtf(stage.manifest().id(), 40);
        out.writeVarInt(stage.manifest().version());
    }

    /** On large sets the player aims at the middle of the long edge, within reach of the far corners. */
    public static BlockPos anchor(Official stage, int turns) {
        var layout = stage.layout(turns);
        if (Math.max(layout.width(), layout.depth()) <= 16) return BlockPos.ZERO;
        return layout.width() >= layout.depth() ? new BlockPos(layout.width() / 2, 0, 0)
                : new BlockPos(0, 0, layout.depth() / 2);
    }

    /** A rectangular footprint has just two different clearance checks, even after four rotations. */
    public record Survey(UUID token, BlockPos origin, Check even, Check odd, int turns,
                         boolean rewarding, Official stage) implements CustomPacketPayload {
        public BlockPos corner(int rotation) { return origin.subtract(anchor(stage, rotation)); }

        public static final Type<Survey> TYPE = id("survey");
        public static final StreamCodec<RegistryFriendlyByteBuf, Survey> CODEC =
                StreamCodec.ofMember(Survey::write, Survey::new);

        public Check check(int rotation) { return (rotation & 1) == 0 ? even : odd; }

        private Survey(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readBoolean() ? in.readBlockPos() : null, new Check(in), new Check(in),
                    in.readUnsignedByte(), in.readBoolean(), readStage(in));
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeBoolean(origin != null);
            if (origin != null) out.writeBlockPos(origin);
            even.write(out);
            odd.write(out);
            out.writeByte(turns);
            out.writeBoolean(rewarding);
            writeStage(out, stage);
        }

        @Override public Type<Survey> type() { return TYPE; }
    }

    public enum Action { CHECK, PLACE, CLOSE, PREVIOUS, NEXT, COPY }

    public record Choice(UUID token, int turns, Action action) implements CustomPacketPayload {
        public static final Type<Choice> TYPE = id("choice");
        public static final StreamCodec<RegistryFriendlyByteBuf, Choice> CODEC =
                StreamCodec.ofMember(Choice::write, Choice::new);

        private static final EnumStreamCodec<Action> ACTION =
                ByteBufCodecs.sparseEnumCodec(Action.class, Action::ordinal, Action.CLOSE);

        private Choice(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readUnsignedByte(), ACTION.decode(in));
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeByte(turns);
            ACTION.encode(out, action);
        }

        @Override public Type<Choice> type() { return TYPE; }
    }

    public record Site(BlockPos origin, int turns, boolean rewarding, Official stage) implements CustomPacketPayload {
        public Site(BlockPos origin, int turns) { this(origin, turns, false, Official.C01); }
        public static final Type<Site> TYPE = id("site");
        public static final StreamCodec<RegistryFriendlyByteBuf, Site> CODEC =
                StreamCodec.ofMember(Site::write, Site::new);

        private Site(RegistryFriendlyByteBuf in) {
            this(in.readBoolean() ? in.readBlockPos() : null, in.readUnsignedByte(), in.readBoolean(), readStage(in));
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeBoolean(origin != null);
            if (origin != null) out.writeBlockPos(origin);
            out.writeByte(turns);
            out.writeBoolean(rewarding);
            writeStage(out, stage);
        }

        @Override public Type<Site> type() { return TYPE; }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(String name) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "course/" + name));
    }
}
