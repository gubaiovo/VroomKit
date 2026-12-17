package VroomKit.garage;

import VroomKit.control.DriveInput;
import VroomKit.ride.LoopTrack;
import VroomKit.ride.PuddleBoat;
import VroomKit.ride.PaperPlane;
import VroomKit.ride.RideMotion;
import VroomKit.ride.RideKind;
import VroomKit.ride.RidePose;
import VroomKit.ride.RideStatus;
import VroomKit.ride.YardKart;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import static VroomKit.control.DriveInput.*;

/** Single-player only. The seat is a real passenger mount, never a saved entity or a second inventory. */
final class RideServer {
    private static final Map<MinecraftServer, RideServer> ACTIVE = new IdentityHashMap<>();
    private final ServerPlayer owner;
    private final ServerLevel level;
    private final RideKit kit;
    private final RideKind kind;
    private final SeatReturn exit;
    private final UUID token = UUID.randomUUID();
    private final Seat seat;
    private final Vec3 anchor;
    private final float heading;
    private RideMotion motion;
    private int sequence, keys, silence;
    private long tick;
    private boolean suspended, reset = true;

    private static final class Seat extends Display.ItemDisplay {
        Seat(ServerLevel level) {
            super(EntityTypes.ITEM_DISPLAY, level);
        }

        // Exclude both normal entity saving and the separate RootVehicle field in player data.
        @Override public boolean shouldBeSaved() { return false; }
        @Override public boolean hasExactlyOnePlayerPassenger() { return false; }
    }

    private RideServer(ServerPlayer player, RideKit kit, Vec3 anchor, float heading, SeatReturn exit) {
        owner = player;
        level = owner.level();
        this.kit = kit;
        kind = kit.kind;
        this.anchor = anchor;
        this.heading = heading;
        this.exit = exit;
        motion = deploy();
        seat = new Seat(level);
        seat.snapTo(kind.seat(motion.pose()), heading, 0);
    }

    private RideMotion deploy() {
        return switch (kind) {
            case LOOP -> new LoopTrack(anchor, heading);
            case BOAT -> new PuddleBoat(anchor, heading, p -> RideSpace.water(owner, p));
            case PLANE -> new PaperPlane(anchor, heading, new RideSpace(owner));
            case KART -> new YardKart(anchor, heading, new RideSpace(owner));
        };
    }

    private static boolean fits(ServerPlayer player, RideKind kind, Vec3 anchor, float heading) {
        return switch (kind) {
            case LOOP -> RideSpace.rails(player, anchor, heading);
            case BOAT -> RideSpace.water(player, anchor);
            case PLANE, KART -> RideMotion.bay(anchor, heading, new RideSpace(player));
        };
    }

    static RideServer active(ServerPlayer player) {
        var ride = ACTIVE.get(player.level().getServer());
        return ride != null && ride.owner == player ? ride : null;
    }

    static void start(ServerPlayer player, RideKit kit, BlockPos pos) {
        if (!DriveServer.allowed(player) || player.getMainHandItem().getItem() != kit
                || player.containerMenu != player.inventoryMenu) {
            player.sendOverlayMessage(CarKit.message("local"));
            return;
        }
        if (DriveServer.busy(player) || SiteEditor.editing(player)) {
            player.sendOverlayMessage(DriveServer.busyMessage(player));
            return;
        }
        var exit = SeatReturn.capture(player);
        if (SeatReturn.pending(player) || !exit.safe(player, exit.home())) {
            player.sendOverlayMessage(RideKit.text("footing"));
            return;
        }
        var anchor = Vec3.atBottomCenterOf(pos);
        float heading = player.getDirection().toYRot();
        if (!fits(player, kit.kind, anchor, heading)) {
            player.sendOverlayMessage(RideKit.text(kit.kind.id + ".room"));
            return;
        }
        var ride = new RideServer(player, kit, anchor, heading, exit);
        if (!ride.level.addFreshEntity(ride.seat)) {
            player.sendOverlayMessage(RideKit.text("closed"));
            return;
        }
        exit.save(player, ride.kind.scale);
        if (!player.startRiding(ride.seat, true, true)) {
            ride.seat.discard();
            SeatReturn.clear(player);
            player.sendOverlayMessage(RideKit.text("closed"));
            return;
        }
        ride.owner.resetFallDistance();
        ACTIVE.put(ride.level.getServer(), ride);
        ride.sync(false);
    }

    void input(DriveInput in) {
        boolean flight = kind == RideKind.PLANE && in.validFlightAfter(token, sequence);
        if (!flight && !in.validAfter(token, sequence)) return;
        sequence = in.sequence();
        if (in.keys() == EXIT || in.keys() == PACK) {
            close(true, "packed");
        } else if (in.keys() == SUSPEND) {
            suspended = true;
            keys = 0;
        } else if (in.keys() == RECOVER || in.isMotion() || flight) {
            if (suspended) reset = true;
            suspended = false;
            silence = 0;
            if (in.keys() == RECOVER) {
                if (!fits(owner, kind, anchor, heading)) {
                    close(true, kind.id + ".room");
                    return;
                }
                motion = deploy();
                reset = true;
                keys = 0;
            } else keys = in.keys();
        }
    }

    // Check before LivingEntity.baseTick can apply suffocation damage, including while controls are paused.
    static void checkSeat(ServerPlayer player) {
        var ride = active(player);
        if (ride != null && player.getVehicle() == ride.seat && (player.isInWall() || player.isUnderWater())) {
            ride.close(true, "unsafe");
        }
    }

    static void tick(MinecraftServer server) {
        var ride = ACTIVE.get(server);
        if (ride != null) ride.tick();
        else if (server.getTickCount() % 5 == 0 && server.getSingleplayerProfile() != null) {
            var host = server.getPlayerList().getPlayer(server.getSingleplayerProfile().id());
            if (host != null && SeatReturn.pending(host)) SeatReturn.login(host);
        }
    }

    private void tick() {
        if (!owner.connection.isAcceptingMessages()) {
            close(false, "closed");
            return;
        }
        if (level.getServer().isPublished() || owner.level() != level || owner.isRemoved() || !owner.isAlive()
                || owner.isSpectator() || owner.getVehicle() != seat || seat.isRemoved()
                || owner.getMainHandItem().getItem() != kit) {
            close(true, "packed");
            return;
        }
        if (kind == RideKind.LOOP && !RideSpace.rails(owner, anchor, heading)) {
            close(true, "rail_removed");
            return;
        }
        if (suspended) return;
        if (++silence > 80) {
            close(true, "closed");
            return;
        }
        // The ride clock advances only with the simulation, never for packets or suspended menus.
        tick++;
        motion.tick(silence <= 5 ? keys : 0);
        RidePose pose = motion.pose();
        if ((pose.state() == RidePose.State.JUMP || pose.state() == RidePose.State.MISSED)
                && !new RideSpace(owner).free(AABB.ofSize(pose.at().add(0, .3, 0), .85, .6, .85))) {
            close(true, "rail_removed");
            return;
        }
        seat.setPos(kind.seat(pose));
        seat.positionRider(owner);
        owner.resetFallDistance();
        sync(false);
    }

    private void sync(boolean end) {
        PacketDistributor.sendToPlayer(owner, new RideStatus(token, kind, anchor, heading, motion.pose(), tick, reset, end));
        reset = false;
    }

    void close(boolean notify, String reason) {
        if (!ACTIVE.remove(level.getServer(), this)) return;
        if (owner.getVehicle() == seat) owner.stopRiding();
        seat.discard();
        if (owner.level() == level && owner.isAlive() && !owner.isRemoved() && !owner.isPassenger()) {
            if (!exit.restore(owner, motion.pose().at())) reason = "sealed";
        } else SeatReturn.clear(owner);
        if (notify && !owner.isRemoved() && owner.connection.isAcceptingMessages()) {
            sync(true);
            owner.sendOverlayMessage(RideKit.text(reason));
        }
    }

    static void stop(MinecraftServer server) { ACTIVE.remove(server); }
}
