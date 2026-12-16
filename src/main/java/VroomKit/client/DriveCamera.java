package VroomKit.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.ClipContext;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Samples the exact same interpolation as the item display. No surrogate camera entity or player teleport. */
public final class DriveCamera {
    enum View {
        EYES, CHASE, ONBOARD;

        View next() {
            return switch (this) {
                case EYES -> CHASE;
                case CHASE -> ONBOARD;
                case ONBOARD -> EYES;
            };
        }
    }

    public record Pose(Vec3 position, float yaw, float pitch) {}

    private DriveCamera() {}

    static Pose pose(View view, LocalPlayer player, Display.ItemDisplay car, float partial) {
        if (view == View.EYES || car == null) {
            return new Pose(player.getEyePosition(partial), player.getViewYRot(partial), player.getViewXRot(partial));
        }
        var center = car.getPosition(partial);
        float degrees = car.getYRot(partial) - 180;
        var forward = new Vec3(Math.cos(Math.toRadians(degrees)), 0, Math.sin(Math.toRadians(degrees)));
        float yaw = degrees - 90;
        if (view == View.CHASE) {
            var pivot = center.add(0, 0.07, 0);
            var target = pivot.add(forward.scale(-1.36)).add(0, 0.69, 0);
            var position = clipped(player, pivot, target);
            double back = position.subtract(pivot).horizontalDistance();
            if (back > 0.28) {
                // Lift a short boom along the wall so the roof does not fill the road ahead.
                if (back < 0.85) {
                    double rise = 0.45 * (0.85 - back);
                    position = clipped(player, pivot, position.add(0, rise, 0));
                }
                float pitch = (float) Math.toDegrees(Math.atan2(position.y - pivot.y,
                        position.subtract(pivot).horizontalDistance() + 0.36));
                return new Pose(position, yaw, pitch);
            }
        }
        // Near a wall there may be no room even for a shortened chase camera.
        var mount = center.add(forward.scale(0.035)).add(0, 0.215, 0);
        return new Pose(clipped(player, center, mount), yaw, 9);
    }

    private static Vec3 clipped(LocalPlayer player, Vec3 pivot, Vec3 target) {
        var offset = target.subtract(pivot);
        double length = offset.length();
        double max = ToyRenderer.cameraDistance(pivot, target, length);
        // Sweep the near-plane corners as well as the line of sight through doors and under shelves.
        for (int i = 0; i <= 8; i++) {
            var from = i == 8 ? pivot : pivot.add(corner(i, 1), corner(i, 2), corner(i, 4));
            var hit = player.level().clip(new ClipContext(from, from.add(offset), ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.MISS) max = Math.min(max, from.distanceTo(hit.getLocation()) - 0.03);
        }
        return pivot.add(offset.scale(Math.max(0, max) / length));
    }

    /** A projected gatehouse or bridge has no vanilla collision shape for Level.clip to see. */
    static double beforeObstacles(Vec3 pivot, Vec3 target, AABB area, List<AABB> boxes, double max) {
        for (var box : boxes) {
            if (!box.intersects(area)) continue;
            var expanded = box.inflate(.07);
            if (expanded.contains(pivot)) return 0;
            var point = expanded.clip(pivot, target);
            if (point.isPresent()) max = Math.min(max, Math.max(0, pivot.distanceTo(point.get()) - .03));
        }
        return max;
    }

    private static double corner(int index, int bit) {
        return (index & bit) == 0 ? -0.07 : 0.07;
    }
}
