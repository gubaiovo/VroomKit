package VroomKit.garage;

import VroomKit.VroomKitMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The rescue point is saved in the same player snapshot as position, never in a separate world file. */
record SeatReturn(Vec3 home, float yaw, float pitch, float width, float height, float eye) {
    private static final String KEY = "vroomkit_seat";
    private static final Identifier SCALE = Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "passenger");
    private static final List<Integer> HEIGHTS = List.of(0, 1, -1, 2, -2);

    static SeatReturn capture(ServerPlayer player) {
        var size = player.getDimensions(Pose.STANDING);
        return new SeatReturn(player.position(), player.getYRot(), player.getXRot(),
                size.width(), size.height(), size.eyeHeight());
    }

    void save(ServerPlayer player, double factor) {
        var tag = new CompoundTag();
        tag.putString("world", player.level().dimension().identifier().toString());
        tag.putDouble("x", home.x);
        tag.putDouble("y", home.y);
        tag.putDouble("z", home.z);
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        tag.putFloat("width", width);
        tag.putFloat("height", height);
        tag.putFloat("eye", eye);
        player.getPersistentData().put(KEY, tag);
        // Don't replace the base attributes, which may already include other mods' adjustments.
        if (factor == 1) return;
        var scale = new AttributeModifier(SCALE, factor - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        for (var key : List.of(Attributes.SCALE, Attributes.BLOCK_INTERACTION_RANGE, Attributes.ENTITY_INTERACTION_RANGE)) {
            player.getAttribute(key).addOrUpdateTransientModifier(scale);
        }
        player.refreshDimensions();
    }

    static void clear(ServerPlayer player) {
        player.getPersistentData().remove(KEY);
        unscale(player);
    }

    private static void unscale(ServerPlayer player) {
        for (var key : List.of(Attributes.SCALE, Attributes.BLOCK_INTERACTION_RANGE, Attributes.ENTITY_INTERACTION_RANGE)) {
            player.getAttribute(key).removeModifier(SCALE);
        }
        player.refreshDimensions();
    }

    static void login(ServerPlayer player) {
        var data = player.getPersistentData();
        if (!data.contains(KEY) || !player.isAlive() || player.isPassenger()) return;
        var tag = data.getCompoundOrEmpty(KEY);
        if (!tag.getStringOr("world", "").equals(player.level().dimension().identifier().toString())) {
            clear(player);
            return;
        }
        var home = new Vec3(tag.getDoubleOr("x", player.getX()), tag.getDoubleOr("y", player.getY()),
                tag.getDoubleOr("z", player.getZ()));
        var size = player.getDimensions(Pose.STANDING);
        var seat = new SeatReturn(home, tag.getFloatOr("yaw", player.getYRot()), tag.getFloatOr("pitch", 0),
                size.width(), size.height(), size.eyeHeight());
        seat.restore(player, home);
    }

    static boolean pending(ServerPlayer player) {
        return player.getPersistentData().contains(KEY);
    }

    boolean safe(ServerPlayer player, Vec3 feet) {
        var room = new AABB(feet.x - width / 2, feet.y, feet.z - width / 2,
                feet.x + width / 2, feet.y + height, feet.z + width / 2);
        var level = player.level();
        if (!RideSpace.clear(player, room) || !level.getBlockCollisions(player, room.move(0, -.04, 0)).iterator().hasNext()) {
            return false;
        }
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(room.minX, room.minY - .04, room.minZ),
                BlockPos.containing(room.maxX, room.maxY - .001, room.maxZ))) {
            if (RideSpace.hazardous(level, pos) || ToySites.reserved(level, pos)) return false;
        }
        return true;
    }

    private Vec3 nearby(ServerPlayer player, Vec3 center, int radius) {
        var origin = BlockPos.containing(center);
        for (int r = 1; r <= radius; r++) {
            for (int dy : HEIGHTS) {
                for (int x = -r; x <= r; x++) {
                    for (int z = -r; z <= r; z++) {
                        if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                        var feet = Vec3.atBottomCenterOf(origin.offset(x, dy, z));
                        if (safe(player, feet)) return feet;
                    }
                }
            }
        }
        return null;
    }

    boolean restore(ServerPlayer player, Vec3 at) {
        unscale(player);
        player.setPose(Pose.STANDING);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        Vec3 feet = at.equals(home) ? null : nearby(player, at, 2);
        if (feet == null) feet = safe(player, home) ? home : nearby(player, home, 6);
        if (feet == null && !at.equals(home)) feet = nearby(player, at, 6);
        if (feet == null) {
            // During login the safe chunk can still be streaming. Retry with normal dimensions.
            if (player.tickCount % 40 == 0) player.sendOverlayMessage(RideKit.text("sealed"));
            return false;
        }
        player.getPersistentData().remove(KEY);
        if (player.connection.isAcceptingMessages()) player.connection.teleport(feet.x, feet.y, feet.z, yaw, pitch);
        else player.snapTo(feet, yaw, pitch);
        player.setOnGround(true);
        return true;
    }
}
