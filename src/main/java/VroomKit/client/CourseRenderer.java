package VroomKit.client;

import VroomKit.VroomKitMod;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.CourseBook.Site;
import VroomKit.challenge.Official;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/** Temporary road pieces do not replace blocks or drop inventory. Submit only immutable frame data. */
final class CourseRenderer {
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "course"));
    private record Frame(Site site, Check preview, CourseMesh mesh) {}
    private static Site active;
    private static Frame cached;

    private CourseRenderer() {}

    static void receive(Site site) {
        active = site.origin() == null ? null : site;
        var game = Minecraft.getInstance();
        if (active != null && game.player != null) {
            game.player.sendOverlayMessage(Component.translatable("vroomkit.course.placed"));
        }
    }

    static void clear() {
        active = null;
        cached = null;
    }

    static void extract(ExtractLevelRenderStateEvent event) {
        Site site = active;
        Check preview = null;
        if (Minecraft.getInstance().gui.screen() instanceof ChallengeScreen book) {
            site = book.preview();
            preview = book.check();
        }
        if (site == null) {
            cached = null;
            return;
        }
        if (cached == null || !site.equals(cached.site) || !java.util.Objects.equals(preview, cached.preview)) {
            var layout = Official.C01.layout(site.turns());
            var mesh = new CourseMesh(layout, 0, false);
            if (preview != null) mesh.outline(layout, site.origin(), preview);
            cached = new Frame(site, preview, mesh);
        }
        event.getRenderState().setRenderData(KEY, cached);
    }

    static void submit(SubmitCustomGeometryEvent event) {
        var level = event.getLevelRenderState();
        var frame = level.getRenderData(KEY);
        if (frame == null) return;
        var eye = level.cameraRenderState.pos;
        var origin = frame.site.origin();
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(origin.getX() - eye.x, origin.getY() - eye.y, origin.getZ() - eye.z);
        var nodes = event.getSubmitNodeCollector();
        nodes.submitCustomGeometry(pose, RenderTypes.entitySolid(CarItemModel.WHITE),
                (p, v) -> frame.mesh.draw(p, v, 0xF000F0, OverlayTexture.NO_OVERLAY, false));
        if (frame.preview != null && !frame.preview.clear()) {
            nodes.submitCustomGeometry(pose, RenderTypes.entityTranslucent(CarItemModel.WHITE),
                    (p, v) -> frame.mesh.draw(p, v, 0xF000F0, OverlayTexture.NO_OVERLAY, true));
        }
        pose.popPose();
    }
}
