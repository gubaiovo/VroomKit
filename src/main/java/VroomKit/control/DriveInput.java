package VroomKit.control;

import VroomKit.VroomKitMod;
import VroomKit.motion.Chassis;
import VroomKit.motion.Tuning;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One sample of the controls. Position, owner and vehicle identity are never client inputs. */
public record DriveInput(UUID token, int sequence, int keys) implements CustomPacketPayload {
    public static final Type<DriveInput> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "input"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DriveInput> CODEC =
            StreamCodec.ofMember(DriveInput::write, DriveInput::new);

    public static final int FORWARD = 1, REVERSE = 2, LEFT = 4, RIGHT = 8, BRAKE = 16, FAST = 32;
    public static final int CONFIRM = 64, EXIT = 128, PACK = 256, SUSPEND = 512;
    public static final int VIEW_EDGE = 1024, NO_VIEW = 2048;
    public static final int RECOVER = 4096, TIP = 8192, HORN = 16384;
    public static final int AUTO_CRUISE = 32768, FLY_DOWN = 65536;
    private static final int FLIGHT = AUTO_CRUISE | FLY_DOWN | FORWARD | REVERSE | LEFT | RIGHT | BRAKE;
    private static final int MOTION = FORWARD | REVERSE | LEFT | RIGHT | BRAKE | FAST | VIEW_EDGE | NO_VIEW;

    private DriveInput(RegistryFriendlyByteBuf in) {
        this(in.readUUID(), in.readVarInt(), in.readVarInt());
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeUUID(token);
        out.writeVarInt(sequence);
        out.writeVarInt(keys);
    }

    @Override
    public Type<DriveInput> type() {
        return TYPE;
    }

    public boolean validAfter(UUID current, int last) {
        return token.equals(current) && sequence > last && (isMotion()
                || keys == CONFIRM || keys == EXIT || keys == PACK || keys == SUSPEND || keys == RECOVER || keys == TIP
                || keys == HORN);
    }

    /** A cruise sample is accepted only by a mounted plane, never as a ground control or command. */
    public boolean validFlightAfter(UUID current, int last) {
        return token.equals(current) && sequence > last && (keys & AUTO_CRUISE) != 0 && (keys & ~FLIGHT) == 0;
    }

    public boolean isMotion() {
        return (keys & ~MOTION) == 0 && (keys & (VIEW_EDGE | NO_VIEW)) != (VIEW_EDGE | NO_VIEW);
    }

    public Chassis.Input motion() { return motion(Tuning.Drive.EVEN); }

    Chassis.Input motion(Tuning.Drive gear) {
        if (!isMotion()) throw new IllegalStateException("Expected a driving sample");
        int drive = pressed(FORWARD) - pressed(REVERSE);
        double speed = drive > 0 && pressed(FAST) == 0 ? Chassis.CRUISE / gear.speed : drive;
        return new Chassis.Input(speed, pressed(RIGHT) - pressed(LEFT), pressed(BRAKE) == 1);
    }

    private int pressed(int key) {
        return (keys & key) == 0 ? 0 : 1;
    }
}
