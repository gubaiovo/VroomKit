package VroomKit.control;

import VroomKit.VroomKitMod;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** HUD and camera binding only. The display's ordinary entity stream supplies its interpolated pose. */
public record DriveStatus(UUID token, int display, Mode mode, String code, String heading, float speed, float distance,
                          boolean needsNeutral, int range, DrivingRange.Signal signal, Condition condition, BlockPos lastSafe)
        implements CustomPacketPayload {
    public enum Mode { PREVIEW, DRIVE, PARK, END }
    public enum Condition { UPRIGHT, ROLLING, FLIPPED, BLOCKED }

    public static final Type<DriveStatus> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "status"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DriveStatus> CODEC =
            StreamCodec.ofMember(DriveStatus::write, DriveStatus::new);

    private DriveStatus(RegistryFriendlyByteBuf in) {
        this(in.readUUID(), in.readVarInt(), in.readEnum(Mode.class), in.readUtf(8), in.readUtf(5),
                in.readFloat(), in.readFloat(), in.readBoolean(), in.readVarInt(), in.readEnum(DrivingRange.Signal.class),
                in.readEnum(Condition.class), in.readBoolean() ? in.readBlockPos() : null);
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeUUID(token);
        out.writeVarInt(display);
        out.writeEnum(mode);
        out.writeUtf(code, 8);
        out.writeUtf(heading, 5);
        out.writeFloat(speed);
        out.writeFloat(distance);
        out.writeBoolean(needsNeutral);
        out.writeVarInt(range);
        out.writeEnum(signal);
        out.writeEnum(condition);
        out.writeBoolean(lastSafe != null);
        if (lastSafe != null) out.writeBlockPos(lastSafe);
    }

    @Override
    public Type<DriveStatus> type() {
        return TYPE;
    }
}
