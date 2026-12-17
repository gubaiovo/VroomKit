package VroomKit.challenge;

import VroomKit.VroomKitMod;
import VroomKit.motion.Chassis;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Trial feedback flows only from the server. A green light is not a reward receipt. */
public record TrialStatus(int passed, int held, Hint hint, Alignment alignment, Finding finding)
        implements CustomPacketPayload {
    public static final int REQUIRED = Chassis.TICKS_PER_SECOND;
    public enum Hint { DRIVE, ORDER, REVERSE, EDGE, RESET }

    /** A passed gate and a parked car are separate facts. The client never tests either for rewards. */
    public enum Alignment { NONE, FORWARD, BACK, LEFT, RIGHT, STOP, LAND, HONK, WAIT, RETRY }
    public enum Finding { NONE, FIRST, KNOWN, WAITING, PRACTICE }

    public TrialStatus(int passed, int held, Hint hint) {
        this(passed, held, hint, Alignment.NONE, Finding.NONE);
    }

    public boolean parking() {
        return !discovered() && !finished() && alignment != Alignment.NONE && alignment != Alignment.RETRY;
    }

    public boolean discovered() { return finding != Finding.NONE; }

    public boolean finished() { return held == REQUIRED; }

    public static final Type<TrialStatus> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
            VroomKitMod.MOD_ID, "course/progress"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TrialStatus> CODEC =
            StreamCodec.ofMember(TrialStatus::write, TrialStatus::new);

    private TrialStatus(RegistryFriendlyByteBuf in) {
        this(in.readUnsignedByte(), in.readUnsignedByte(), in.readEnum(Hint.class),
                in.readEnum(Alignment.class), in.readEnum(Finding.class));
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeByte(passed);
        out.writeByte(held);
        out.writeEnum(hint);
        out.writeEnum(alignment);
        out.writeEnum(finding);
    }

    @Override public Type<TrialStatus> type() { return TYPE; }
}
