package VroomKit.client;

import VroomKit.VroomKitMod;
import VroomKit.ride.RideKind;
import VroomKit.ride.RidePose;
import VroomKit.ride.RideStatus;
import com.mojang.math.Axis;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.context.ContextKey;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/** The mesh, rider and camera sample one interpolated pose. Never turn the player's saved view. */
final class RideClient {
    private record Frame(RideStatus ride, RidePose pose) {}
    private static final ContextKey<Frame> KEY = new ContextKey<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "ride"));
    private static final RideMesh RAILS = RideMesh.rails(), CAR = RideMesh.racer(), BOAT = RideMesh.boat();
    private static final RideMesh PLANE = RideMesh.plane(), KART = RideMesh.kart();
    private static RidePose previous;
    private static boolean onboard;
    private static RideStatus current;

    private RideClient() {}

    static void register(IEventBus events) {
        events.addListener(RideClient::extract);
        events.addListener(RideClient::submit);
        events.addListener(EventPriority.LOWEST, RideClient::rider);
        events.addListener((RenderPlayerEvent.Post<?> event) -> {
            if (event.getRenderState().getRenderData(KEY) != null) event.getPoseStack().popPose();
        });
    }

    static void receive(RideStatus next) {
        previous = current == null ? next.pose() : current.pose();
        current = next;
        if (previous.state() != next.pose().state()) {
            if (next.pose().state() == RidePose.State.CAUGHT) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, 1.25f, .45f));
            } else if (next.pose().state() == RidePose.State.MISSED) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS, .75f, .38f));
            }
        }
    }

    static void reset() {
        previous = null;
        current = null;
        onboard = false;
    }

    static RideStatus status() { return current; }
    static boolean active() { return current != null; }
    static boolean detached() { return current != null && !onboard; }
    static void cycle() { onboard = !onboard; }
    static float roll(float t) { return onboard ? (float) previous.between(current.pose(), t).bank() : 0; }

    static DriveCamera.Pose camera(LocalPlayer player, float t) {
        var p = previous.between(current.pose(), t);
        var pivot = current.kind().seat(p);
        if (onboard) {
            boolean kart = current.kind() == RideKind.KART;
            var eye = kart ? p.offset(0, 1.345, -.235) : p.offset(0, .462, .085);
            return new DriveCamera.Pose(DriveCamera.clipped(player, pivot, eye), (float) p.yaw(),
                    (kart ? 17 : 8) - (float) p.pitch());
        }
        if (current.kind() == RideKind.KART) {
            var target = RidePose.local(pivot, p.yaw(), .56, 2.05, -3.65);
            return new DriveCamera.Pose(DriveCamera.clipped(player, pivot, target), (float) p.yaw() + 8, 19);
        }
        if (current.kind() == RideKind.PLANE) {
            var target = RidePose.local(pivot, p.yaw(), 0, 1.05, -3.04);
            return new DriveCamera.Pose(DriveCamera.clipped(player, pivot, target), (float) p.yaw(), 9);
        }
        if (current.kind() != RideKind.LOOP) {
            var target = RidePose.local(pivot, p.yaw(), .32, 1.02, -2.25);
            return new DriveCamera.Pose(DriveCamera.clipped(player, pivot, target), (float) p.yaw() + 7, 15);
        }
        double rise = 1.18 - .43 * (pivot.y - current.anchor().y() - .29);
        var target = RidePose.local(pivot, current.heading(), 1.78, rise, -2.65);
        float pitch = (float) Math.toDegrees(Math.atan2(rise, 3.19)) - 10;
        return new DriveCamera.Pose(DriveCamera.clipped(player, pivot, target), current.heading() + 32, pitch);
    }

    static void hud(GuiGraphicsExtractor g) {
        var pose = current.pose();
        var options = Minecraft.getInstance().options;
        var phase = Component.translatable("item.vroomkit." + current.kind().id);
        var hint = text("state." + pose.state().name().toLowerCase(Locale.ROOT),
                options.keyUp.getTranslatedKeyMessage(), options.keyJump.getTranslatedKeyMessage(),
                DriveKeys.RESET.getTranslatedKeyMessage(), options.keyDown.getTranslatedKeyMessage(),
                options.keyLeft.getTranslatedKeyMessage(), options.keyRight.getTranslatedKeyMessage(),
                options.keySprint.getTranslatedKeyMessage());
        var keys = text(onboard ? "onboard" : "steady", DriveKeys.VIEW.getTranslatedKeyMessage(),
                DriveKeys.RESET.getTranslatedKeyMessage(), DriveKeys.STORE.getTranslatedKeyMessage());
        boolean attention = switch (pose.state()) {
            case MISSED, LIMIT, BANK, BEACHED, EDGE, BLOCKED, CEILING, IMPACT, REAR -> true;
            default -> false;
        };
        SiteHud.strip(g, phase, hint, keys, attention ? PanelScreen.GOLD : PanelScreen.MINT);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("vroomkit.ride." + key, args);
    }

    private static void extract(ExtractLevelRenderStateEvent event) {
        if (!active() || Minecraft.getInstance().player == null) return;
        var level = event.getRenderState();
        var t = event.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        var pose = previous.between(current.pose(), t);
        var frame = new Frame(current, pose);
        level.setRenderData(KEY, frame);
        for (var state : level.entityRenderStates) {
            if (state instanceof AvatarRenderState rider && rider.id == Minecraft.getInstance().player.getId()) {
                var seat = current.kind().seat(pose);
                rider.x = seat.x;
                rider.y = seat.y - rider.scale * .6;
                rider.z = seat.z;
                rider.bodyRot = rider.yRot = rider.xRot = 0;
                rider.isPassenger = true;
                rider.rightHandItemState.clear();
                rider.leftHandItemState.clear();
                rider.setRenderData(KEY, frame);
            }
        }
    }

    private static void rider(RenderPlayerEvent.Pre<?> event) {
        var state = event.getRenderState();
        var frame = state.getRenderData(KEY);
        if (frame == null) return;
        var stack = event.getPoseStack();
        stack.pushPose();
        stack.translate(0, .6 * state.scale, 0);
        orient(stack, frame.pose);
        stack.translate(0, -.6 * state.scale, 0);
    }

    private static void orient(com.mojang.blaze3d.vertex.PoseStack stack, RidePose pose) {
        stack.rotateDegrees(Axis.YP, -(float) pose.yaw());
        stack.rotateDegrees(Axis.XP, -(float) pose.pitch());
        stack.rotateDegrees(Axis.ZP, (float) pose.bank());
    }

    private static void submit(SubmitCustomGeometryEvent event) {
        var level = event.getLevelRenderState();
        var frame = level.getRenderData(KEY);
        if (frame == null) return;
        var eye = level.cameraRenderState.pos;
        var pose = frame.pose;
        var relative = pose.at().subtract(eye);
        var stack = event.getPoseStack();
        stack.pushPose();
        stack.translate(relative.x, relative.y, relative.z);
        orient(stack, pose);
        draw(event, switch (frame.ride.kind()) {
            case LOOP -> CAR;
            case BOAT -> BOAT;
            case PLANE -> PLANE;
            case KART -> KART;
        });
        stack.popPose();
        if (frame.ride.kind() != RideKind.LOOP) return;
        var origin = frame.ride.anchor().subtract(eye);
        stack.pushPose();
        stack.translate(origin.x, origin.y, origin.z);
        stack.rotateDegrees(Axis.YP, -frame.ride.heading());
        draw(event, RAILS);
        stack.popPose();
    }

    private static void draw(SubmitCustomGeometryEvent event, RideMesh mesh) {
        event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), RenderTypes.entitySolid(CarItemModel.WHITE),
                (p, v) -> mesh.draw(p, v, 0xF000F0, OverlayTexture.NO_OVERLAY, false));
    }
}
