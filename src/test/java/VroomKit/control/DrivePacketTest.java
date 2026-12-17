package VroomKit.control;

import VroomKit.challenge.Discovery;
import VroomKit.ride.RideCatalog;
import VroomKit.ride.RideKind;
import VroomKit.ride.RidePose;
import VroomKit.ride.RideStatus;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DrivePacketTest {
    private final RegistryFriendlyByteBuf buffer =
            new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
    private final UUID token = UUID.randomUUID();

    @AfterEach
    void releaseBuffer() {
        buffer.release();
    }

    @Test
    void remakeOffersKeepOnlyTheUnlockedProductsAndTheServerTicket() {
        for (var result : RideCatalog.Result.values()) {
            for (var find : Discovery.values()) {
                var reply = new RideCatalog(token, 1 << find.ordinal(), result);
                RideCatalog.CODEC.encode(buffer, reply);
                var request = new RideCatalog.Request(token, find.source());
                RideCatalog.Request.CODEC.encode(buffer, request);
                assertEquals(reply, RideCatalog.CODEC.decode(buffer));
                for (var product : Discovery.values()) assertEquals(product == find, reply.has(product));
                assertEquals(request, RideCatalog.Request.CODEC.decode(buffer));
                assertFalse(buffer.isReadable());
            }
        }
    }

    @Test
    void mountedFramesKeepTheOriginAndInvertedAnglesThroughPacking() {
        var origin = new Vec3(-15342.5, -58, 230030.5);
        for (var kind : RideKind.values()) for (var state : RidePose.State.values()) {
            var pose = new RidePose(origin.add(0, 3.75, 4.25), -90, 185, 12.5, .125, state);
            for (boolean end : new boolean[]{false, true}) {
                var packet = new RideStatus(token, kind, origin, -90, pose, 4_294_967_312L, !end, end);
                RideStatus.CODEC.encode(buffer, packet);
                assertEquals(packet, RideStatus.CODEC.decode(buffer));
                assertFalse(buffer.isReadable());
            }
        }
    }

    @Test
    void roundTripsEveryStateWithAndWithoutASafePoint() {
        for (var mode : DriveStatus.Mode.values()) {
            for (var signal : DrivingRange.Signal.values()) {
                for (var condition : DriveStatus.Condition.values()) {
                    for (var notice : DriveStatus.Notice.values()) for (var pos : new BlockPos[]{null, new BlockPos(-31, -59, 142)}) {
                        var message = new DriveStatus(token, 307, mode, "abcde123", "north", -1.25f, 14.5f,
                                true, 24, signal, condition, pos, notice);
                        DriveStatus.CODEC.encode(buffer, message);
                        assertEquals(message, DriveStatus.CODEC.decode(buffer));
                        assertFalse(buffer.isReadable());
                    }
                }
            }
        }
    }

    @Test
    void unknownStatusCodesCannotStartDrivingOrReportAClearPath() {
        buffer.writeUUID(token).writeVarInt(17).writeVarInt(128).writeUtf("abcde123").writeUtf("south");
        buffer.writeFloat(0).writeFloat(0).writeBoolean(false);
        buffer.writeVarInt(16).writeVarInt(-1).writeVarInt(512).writeBoolean(false).writeVarInt(-2);
        var status = DriveStatus.CODEC.decode(buffer);
        assertEquals(DriveStatus.Mode.END, status.mode());
        assertEquals(DrivingRange.Signal.UNAVAILABLE, status.signal());
        assertEquals(DriveStatus.Condition.BLOCKED, status.condition());
        assertEquals(DriveStatus.Notice.NONE, status.notice());
        assertFalse(buffer.isReadable());
    }

    @Test
    void consecutiveControlActionsStayInSeparateSamples() {
        int sequence = 12000;
        for (int key : new int[]{DriveInput.FORWARD | DriveInput.RIGHT, DriveInput.RECOVER, DriveInput.PACK}) {
            var packet = new DriveInput(token, sequence++, key);
            DriveInput.CODEC.encode(buffer, packet);
            assertEquals(packet, DriveInput.CODEC.decode(buffer));
        }
        assertFalse(buffer.isReadable());
    }
}
