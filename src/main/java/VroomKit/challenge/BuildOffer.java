package VroomKit.challenge;

import VroomKit.VroomKitMod;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.Footprint.Edge;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** The client can act only on the placement the server just inspected. */
public record BuildOffer(UUID token, UUID replacing, ToyLayout layout, String title, Mode mode, Check check,
                         int materials, int missing, boolean full, boolean canLayer, Edge edge, BlockPos target, int turns,
                         UUID previous) implements CustomPacketPayload {
    public enum Mode {
        PLACE, RECOVER, MOVE, ROAD, ATTACH, STRIP, PLAN, PLAN_ROAD;
        public boolean planning() { return this == PLAN || this == PLAN_ROAD; }
        public boolean roadOnly() { return this == ROAD || this == PLAN_ROAD; }
        public boolean placing() { return this == PLACE || this == ROAD || planning(); }
        public boolean changing() { return this == ATTACH || this == STRIP; }
    }
    public enum Action {
        CONFIRM, ROTATE, RETARGET, RECHECK, CANCEL, LAYER, EDGE, UPDATE, BACK, EDIT, LOCATE, FOLLOW;

        public boolean adjusts() { return this == FOLLOW || this == UPDATE || this == EDGE || this == ROTATE; }
    }
    public static final Type<BuildOffer> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "placement"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BuildOffer> CODEC =
            StreamCodec.ofMember(BuildOffer::write, BuildOffer::new);

    private BuildOffer(RegistryFriendlyByteBuf in) {
        this(in.readUUID(), in.readUUID(), ToyLayout.read(in), in.readUtf(100), in.readEnum(Mode.class),
                new Check(in), in.readVarInt(), in.readVarInt(), in.readBoolean(), in.readBoolean(),
                in.readBoolean() ? in.readEnum(Edge.class) : null, in.readBoolean() ? in.readBlockPos() : null,
                in.readUnsignedByte(),
                in.readBoolean() ? in.readUUID() : null);
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeUUID(token);
        out.writeUUID(replacing);
        layout.write(out);
        out.writeUtf(title, 100);
        out.writeEnum(mode);
        check.write(out);
        out.writeVarInt(materials);
        out.writeVarInt(missing);
        out.writeBoolean(full);
        out.writeBoolean(canLayer);
        out.writeBoolean(edge != null);
        if (edge != null) out.writeEnum(edge);
        out.writeBoolean(target != null);
        if (target != null) out.writeBlockPos(target);
        out.writeByte(turns);
        out.writeBoolean(previous != null);
        if (previous != null) out.writeUUID(previous);
    }

    /** Both sides raycast independently. A client never sends a world position. */
    public static BlockPos support(Player player) {
        return player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP
                ? hit.getBlockPos().above() : null;
    }

    public boolean live() { return mode.placing() && edge != null; }

    public boolean ready() { return !mode.planning() && (!live() || target != null) && check.clear() && missing == 0 && !full; }

    /** Opening a drawing never changes the world. Each paid placement still needs its own checks. */
    public boolean canEdit() {
        if (layout.track() == null) return false;
        if (mode == Mode.RECOVER) return true;
        return mode.planning() && target != null && permitsDrawing(check);
    }

    public static boolean permitsDrawing(Check check) {
        return switch (check.problem()) {
            case REACH, HEIGHT, PROTECTED, UNLOADED -> false;
            default -> true;
        };
    }
    @Override public Type<BuildOffer> type() { return TYPE; }

    /** Suppress client item prediction only while the server owns the next support click. */
    public record Aiming(boolean active) implements CustomPacketPayload {
        public static final Type<Aiming> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "aim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Aiming> CODEC =
                StreamCodec.of((buf, packet) -> buf.writeBoolean(packet.active), buf -> new Aiming(buf.readBoolean()));

        @Override public Type<Aiming> type() { return TYPE; }
    }

    /** Release client input only for the ticket whose final reply was processed. */
    public record Closed(UUID token) implements CustomPacketPayload {
        public static final Type<Closed> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "site_closed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Closed> CODEC =
                StreamCodec.of((buf, packet) -> buf.writeUUID(packet.token), buf -> new Closed(buf.readUUID()));

        @Override public Type<Closed> type() { return TYPE; }
    }

    public record Reply(UUID token, Action action) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "place"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC =
                StreamCodec.ofMember(Reply::write, Reply::new);

        private Reply(RegistryFriendlyByteBuf in) { this(in.readUUID(), in.readEnum(Action.class)); }
        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeEnum(action);
        }

        @Override public Type<Reply> type() { return TYPE; }
    }
}
