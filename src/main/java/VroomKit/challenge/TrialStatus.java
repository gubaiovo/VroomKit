package VroomKit.challenge;

import VroomKit.VroomKitMod;
import VroomKit.motion.ShortChassis;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Trial feedback flows only from the server. A green light is not a reward receipt. */
public record TrialStatus(int passed, int held, Hint hint) implements CustomPacketPayload {
    public static final int REQUIRED = ShortChassis.TICKS_PER_SECOND;
    public enum Hint { DRIVE, ORDER, REVERSE, EDGE, RESET }

    public boolean finished() { return held == REQUIRED; }

    public static final Type<TrialStatus> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
            VroomKitMod.MOD_ID, "course/progress"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TrialStatus> CODEC =
            StreamCodec.ofMember(TrialStatus::write, TrialStatus::new);

    private TrialStatus(RegistryFriendlyByteBuf in) {
        this(in.readUnsignedByte(), in.readUnsignedByte(), in.readEnum(Hint.class));
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeByte(passed);
        out.writeByte(held);
        out.writeEnum(hint);
    }

    @Override public Type<TrialStatus> type() { return TYPE; }
}
