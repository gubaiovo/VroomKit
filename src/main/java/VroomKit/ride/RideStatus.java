package VroomKit.ride;

import VroomKit.VroomKitMod;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** Sent only to the local rider. The client never supplies a position or an angle. */
public record RideStatus(UUID token, RideKind kind, Vec3 anchor, float heading, RidePose pose,
                         long tick, boolean reset, boolean end)
        implements CustomPacketPayload {
    public static final Type<RideStatus> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "ride"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RideStatus> CODEC =
            StreamCodec.ofMember(RideStatus::write, RideStatus::new);

    private RideStatus(RegistryFriendlyByteBuf in) {
        this(in.readUUID(), in.readEnum(RideKind.class), readPoint(in), in.readFloat(),
                new RidePose(readPoint(in), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(),
                        in.readEnum(RidePose.State.class)), in.readVarLong(), in.readBoolean(), in.readBoolean());
    }

    private static Vec3 readPoint(RegistryFriendlyByteBuf in) {
        return new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
    }

    private static void point(RegistryFriendlyByteBuf out, Vec3 value) {
        out.writeDouble(value.x);
        out.writeDouble(value.y);
        out.writeDouble(value.z);
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeUUID(token);
        out.writeEnum(kind);
        point(out, anchor);
        out.writeFloat(heading);
        point(out, pose.at());
        out.writeFloat((float) pose.yaw());
        out.writeFloat((float) pose.pitch());
        out.writeFloat((float) pose.bank());
        out.writeFloat((float) pose.speed());
        out.writeEnum(pose.state());
        out.writeVarLong(tick);
        out.writeBoolean(reset);
        out.writeBoolean(end);
    }

    @Override public Type<RideStatus> type() { return TYPE; }
}
