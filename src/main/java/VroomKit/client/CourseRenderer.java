package VroomKit.client;

import VroomKit.challenge.Footprint;

import VroomKit.VroomKitMod;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.CourseBook.Site;
import VroomKit.challenge.TrialStatus;
import VroomKit.challenge.TrackShape;
import java.util.List;
import net.minecraft.world.phys.AABB;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.context.ContextKey;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/** Temporary road pieces do not replace blocks or drop inventory. Submit only immutable frame data. */
final class CourseRenderer {
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "course"));
    private record Frame(Site site, Check preview, int passed, boolean finished,
                         boolean lit, boolean parking, CourseMesh mesh) {}
    private static Site active;
    private static List<AABB> obstacles = List.of();
    private static Frame cached;
    private static TrialStatus progress;

    private CourseRenderer() {}

    static void receive(Site site) {
        active = site.origin() == null ? null : site;
        obstacles = active == null ? List.of() : TrackShape.boxes(site.origin(), site.stage().layout(site.turns()).track());
        progress = null;
    }

    static void receive(TrialStatus next) {
        if (active == null) return;
        if (progress != null && (next.passed() > progress.passed() || next.finished() && !progress.finished())) {
            float pitch = next.finished() ? 1.65f : next.passed() == 1 ? .85f : 1.2f;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                    SoundEvents.NOTE_BLOCK_CHIME, pitch, .45f));
        }
        progress = next;
    }

    static Site active() { return active; }
    static List<AABB> obstacles() { return obstacles; }
    static TrialStatus progress() { return progress; }

    static void clear() {
        active = null;
        obstacles = List.of();
        progress = null;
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
        int passed = progress == null ? 0 : progress.passed();
        boolean finished = progress != null && progress.finished();
        boolean lit = preview == null && progress != null && progress.discovered();
        boolean parking = preview == null && progress != null && progress.parking();
        if (cached == null || !site.equals(cached.site) || !Objects.equals(preview, cached.preview)
                || cached.passed != passed || cached.finished != finished || cached.lit != lit || cached.parking != parking) {
            var layout = site.stage().layout(site.turns());
            var mesh = new CourseMesh(layout.track(), passed, finished, site.stage().manifest().checkpoints());
            if (preview == null) mesh.clue(site.stage(), layout.track(), lit, parking);
            if (preview != null) SiteMarks.draw(mesh, layout.track(), Footprint.of(layout), layout.height(), site.origin(), preview);
            cached = new Frame(site, preview, passed, finished, lit, parking, mesh);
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
        if (frame.preview != null) {
            nodes.submitCustomGeometry(pose, RenderTypes.entityTranslucent(CarItemModel.WHITE),
                    (p, v) -> frame.mesh.draw(p, v, 0xF000F0, OverlayTexture.NO_OVERLAY, true));
        }
        pose.popPose();
    }
}
