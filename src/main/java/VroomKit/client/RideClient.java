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
    private static final RideTimeline TIMELINE = new RideTimeline();
    private static final RideCamera CAMERA = new RideCamera();
    private static Frame frame;
    private static boolean onboard, cruise;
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
        long now = System.nanoTime();
        if (!TIMELINE.push(next.tick(), next.pose(), now, next.reset())) return;
        RideTrace.received(next, now);
        var previous = current;
        current = next;
        if (next.reset() || previous == null) {
            frame = null;
            CAMERA.reset();
        } else if (previous.pose().state() != next.pose().state()) {
            if (next.pose().state() == RidePose.State.CAUGHT) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, 1.25f, .45f));
            } else if (next.pose().state() == RidePose.State.MISSED) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS, .75f, .38f));
            }
        }
    }

    static void reset() {
        TIMELINE.clear();
        CAMERA.reset();
        RideTrace.reset();
        frame = null;
        current = null;
        onboard = false;
        cruise = false;
    }

    static RideStatus status() { return current; }
    static boolean active() { return current != null; }
    static boolean cruising() { return cruise; }
    static void toggleCruise() {
        if (current.kind() == RideKind.PLANE) cruise = !cruise;
    }
    static boolean detached() { return current != null && !onboard && !CAMERA.close(); }
    static void cycle() {
        onboard = !onboard;
        CAMERA.reset();
    }

    static float roll() { return onboard && frame != null ? (float) frame.pose.bank() : 0; }

    // Camera alignment runs before extraction. Freeze its exact sample for bank, rider and mesh.
    static DriveCamera.Pose camera(LocalPlayer player) {
        long now = System.nanoTime();
        var sample = TIMELINE.sample(now, Minecraft.getInstance().isPaused());
        frame = new Frame(current, sample.pose());
        var view = CAMERA.view(player, current, sample.pose(), onboard, now);
        RideTrace.camera(now, sample, onboard, CAMERA);
        return view;
    }

    static void hud(GuiGraphicsExtractor g) {
        var pose = current.pose();
        var options = Minecraft.getInstance().options;
        Component phase = Component.translatable("item.vroomkit." + current.kind().id);
        boolean plane = current.kind() == RideKind.PLANE;
        if (plane) phase = text(cruise ? "cruise.label" : "manual.label", phase);
        boolean assisted = cruise && switch (pose.state()) {
            case TAXI, LIFT, FLY, DESCEND, LANDED, CEILING -> true;
            default -> false;
        };
        var hint = text((assisted ? "cruise." : "state.") + pose.state().name().toLowerCase(Locale.ROOT),
                options.keyUp.getTranslatedKeyMessage(), options.keyJump.getTranslatedKeyMessage(),
                DriveKeys.RESET.getTranslatedKeyMessage(), options.keyDown.getTranslatedKeyMessage(),
                options.keyLeft.getTranslatedKeyMessage(), options.keyRight.getTranslatedKeyMessage(),
                options.keySprint.getTranslatedKeyMessage(), DriveKeys.LOWER.getTranslatedKeyMessage());
        var keys = text(onboard ? "onboard" : "steady", DriveKeys.VIEW.getTranslatedKeyMessage(),
                DriveKeys.RESET.getTranslatedKeyMessage(), DriveKeys.STORE.getTranslatedKeyMessage());
        if (plane) {
            keys = text(cruise ? "manual.switch" : "cruise.switch", DriveKeys.FLIGHT_MODE.getTranslatedKeyMessage(),
                    DriveKeys.VIEW.getTranslatedKeyMessage(), DriveKeys.RESET.getTranslatedKeyMessage(),
                    DriveKeys.STORE.getTranslatedKeyMessage());
        }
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
        if (frame == null) return;
        RideTrace.extracted(frame.ride, frame.pose, level.cameraRenderState.pos);
        level.setRenderData(KEY, frame);
        for (var state : level.entityRenderStates) {
            if (state instanceof AvatarRenderState rider && rider.id == Minecraft.getInstance().player.getId()) {
                var seat = frame.ride.kind().seat(frame.pose);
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
