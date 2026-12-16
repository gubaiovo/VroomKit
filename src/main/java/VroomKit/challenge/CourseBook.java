package VroomKit.challenge;

import VroomKit.VroomKitMod;
import VroomKit.challenge.Footprint.Edge;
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

    public enum Problem { CLEAR, GROUND, OCCUPIED, ENTITY, PROTECTED, HEIGHT, UNLOADED, REACH, LENGTH, SLOPE, OVERLAP,
        SELF, CREATURE, CONTAINER, FAR }

    public record Check(Problem problem, BlockPos pos, BlockPos stand) {
        public Check(Problem problem, BlockPos pos) { this(problem, pos, null); }
        public static final Check CLEAR = new Check(Problem.CLEAR, BlockPos.ZERO);

        public Check(RegistryFriendlyByteBuf in) {
            this(in.readEnum(Problem.class), in.readBlockPos(), in.readBoolean() ? in.readBlockPos() : null);
        }

        public void write(RegistryFriendlyByteBuf out) {
            out.writeEnum(problem);
            out.writeBlockPos(pos);
            out.writeBoolean(stand != null);
            if (stand != null) out.writeBlockPos(stand);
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

    /** Conventional coordinates for the original reference pads. Live surveys keep their chosen edge. */
    public static BlockPos anchor(Official stage, int turns) {
        var layout = stage.layout(turns);
        var area = Footprint.of(layout);
        return area.offset(!area.large() ? Edge.NORTH_WEST : layout.width() >= layout.depth() ? Edge.NORTH : Edge.WEST);
    }

    /** A rectangular footprint has just two different clearance checks, even after four rotations. */
    public record Survey(UUID token, BlockPos origin, Check even, Check odd, int turns,
                         boolean rewarding, Official stage, Edge edge, UUID previous) implements CustomPacketPayload {
        public BlockPos corner(int rotation) { return Footprint.of(stage.layout(rotation)).origin(origin, edge); }

        public static final Type<Survey> TYPE = id("survey");
        public static final StreamCodec<RegistryFriendlyByteBuf, Survey> CODEC =
                StreamCodec.ofMember(Survey::write, Survey::new);

        public Check check(int rotation) { return (rotation & 1) == 0 ? even : odd; }

        private Survey(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readBoolean() ? in.readBlockPos() : null, new Check(in), new Check(in),
                    in.readUnsignedByte(), in.readBoolean(), readStage(in), in.readEnum(Edge.class),
                    in.readBoolean() ? in.readUUID() : null);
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
            out.writeEnum(edge);
            out.writeBoolean(previous != null);
            if (previous != null) out.writeUUID(previous);
        }

        @Override public Type<Survey> type() { return TYPE; }
    }

    public enum Action { CHECK, PLACE, CLOSE, PREVIOUS, NEXT, COPY, EDGE, UPDATE, BACK }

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
