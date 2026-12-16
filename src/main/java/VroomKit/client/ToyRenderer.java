package VroomKit.client;

import VroomKit.VroomKitMod;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.ToyLayout;
import VroomKit.challenge.Footprint;
import VroomKit.challenge.ToyLayout.Update;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

final class ToyRenderer {
    interface Preview {
        ToyLayout layout();
        Check problem();
        UUID replacing();
        default boolean drawing() { return false; }
    }

    private static final ContextKey<List<Frame>> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "toys"));
    private static final Map<UUID, Frame> installed = new LinkedHashMap<>();
    private static Frame ghost;
    private record Frame(ToyLayout layout, ToyMesh mesh, Check issue, List<AABB> obstacles) {}
    private static final int DARK = 0xFF1C3543, WHITE = 0xFFFFF0BC, MINT = 0xFF4AD9BC, GOLD = 0xFFFFAD32;

    private ToyRenderer() {}

    static void clear() {
        installed.clear();
        ghost = null;
    }

    static void update(Update change) {
        if (change.id().equals(Update.CLEAR)) clear();
        else if (change.layout() == null) installed.remove(change.id());
        else installed.put(change.id(), frame(change.layout(), change.passed(), change.lit(), null));
    }

    private static Frame frame(ToyLayout layout, int passed, boolean lit, Check preview) {
        var mesh = layout.track() != null ? new CourseMesh(layout, lit) : new ToyMesh();
        if (layout.end() != null) bridge(mesh, layout);
        if (layout.pins() != null) {
            var points = layout.pins().points();
            for (int i = 0; i < points.size(); i++) {
                var at = points.get(i);
                var tint = i < passed ? MINT : i == passed ? GOLD : WHITE;
                int start = mesh.mark();
                mesh.box(-.34f, .07f, -.34f, .34f, .083f, -.3f, tint);
                mesh.box(-.34f, .07f, .3f, .34f, .083f, .34f, tint);
                for (int side : new int[]{-1, 1}) {
                    float x = .32f * side;
                    mesh.box(x - .02f, .07f, -.3f, x + .02f, .083f, .3f, tint);
                }
                mesh.box(.35f, 0, .35f, .4f, .62f, .4f, DARK);
                mesh.box(.1f, .44f, .36f, .4f, .62f, .39f, tint);
                if (i == points.size() - 1) mesh.box(.1f, .5f, .35f, .4f, .55f, .4f, DARK);
                mesh.move(start, 0, at.x() + .5f, at.y(), at.z() + .5f, 0);
            }
        }
        if (preview != null && layout.track() != null) {
            int height = layout.clearance().stream().mapToInt(p -> p.getY() - layout.origin().getY() + 1).max().orElse(1);
            SiteMarks.draw(mesh, layout.track(), Footprint.of(layout.track()), height, layout.origin(), preview);
        } else if (preview != null) {
            for (var pin : layout.supports()) {
                var at = pin.subtract(layout.origin());
                mesh.box(at.getX() + .05f, at.getY() + .075f, at.getZ() + .05f, at.getX() + .95f,
                        at.getY() + .1f, at.getZ() + .95f, 0xA563FFE4);
            }
            if (!preview.clear()) {
                var p = preview.pos().subtract(layout.origin());
                mesh.box(p.getX() - .01f, p.getY() - .01f, p.getZ() - .01f, p.getX() + 1.01f,
                        p.getY() + 1.01f, p.getZ() + 1.01f, 0xADFE464E);
            }
        }
        return new Frame(layout, mesh, preview, preview == null ? layout.deck() : List.of());
    }

    static double cameraDistance(Vec3 pivot, Vec3 target, double max) {
        var area = new AABB(pivot, target).inflate(.075);
        max = DriveCamera.beforeObstacles(pivot, target, area, CourseRenderer.obstacles(), max);
        for (var site : installed.values()) {
            max = DriveCamera.beforeObstacles(pivot, target, area, site.obstacles, max);
        }
        return max;
    }

    private static void bridge(ToyMesh mesh, ToyLayout layout) {
        var span = layout.span();
        if (span.problem() != VroomKit.challenge.Span.Problem.NONE) return;
        int n = span.slices();
        float step = (float) span.step();
        for (int i = 0; i < n; i++) {
            float x = (float) span.start(i);
            float y = (float) span.height(x + step / 2);
            mesh.box(x, y - .0625f, -.5f, x + step, y, .5f, i % 4 == 0 ? 0xFFB87039 : 0xFFDC9C58);
            for (int side : new int[]{-1, 1}) {
                float z = .452f * side;
                mesh.box(x, y - .046f, z - .047f, x + step, y + .035f, z + .047f, DARK);
                if (i % 4 <= 1) mesh.box(x, y + .035f, z - .032f, x + step, y + .043f, z + .032f, GOLD);
                if (i % 8 == 0 || i == n - 1) mesh.box(x, y, z - .045f, x + .09f, y + .125f, z + .045f, MINT);
            }
            if (i % 8 < 3) mesh.box(x, y, -.022f, x + step, y + .006f, .022f, WHITE);
        }
        mesh.move(0, (float) -span.yaw(), .5f, 0, .5f, 0);
    }

    static void extract(ExtractLevelRenderStateEvent event) {
        var game = Minecraft.getInstance();
        var display = new ArrayList<Frame>();
        if (game.player != null) {
            for (var entry : installed.entrySet()) {
                if (game.gui.screen() instanceof Preview preview && entry.getKey().equals(preview.replacing())) continue;
                if (Building.active() && entry.getKey().equals(Building.current().view.site())) continue;
                var frame = entry.getValue();
                if (game.player.blockPosition().distSqr(frame.layout.origin()) <= 192 * 192) display.add(frame);
            }
        }
        if (Building.active()) {
            var editor = Building.current();
            display.add(new Frame(editor.view.plan(), editor.mesh, Check.CLEAR, List.of()));
            if (editor.selection != null) display.add(new Frame(editor.view.plan(), editor.selection, null, List.of()));
        } else if (game.gui.screen() instanceof Preview preview && preview.layout() != null) {
            var layout = preview.layout();
            if (ghost == null || !ghost.layout.equals(layout) || !ghost.issue.equals(preview.problem())) {
                if (preview.drawing()) {
                    var mesh = PlanMesh.draw(layout.track(), VroomKit.challenge.SiteParts.EMPTY, VroomKit.challenge.SiteAim.ALL);
                    int height = layout.clearance().stream().mapToInt(p -> p.getY() - layout.origin().getY() + 1).max().orElse(1);
                    SiteMarks.draw(mesh, layout.track(), Footprint.of(layout.track()), height, layout.origin(), preview.problem());
                    ghost = new Frame(layout, mesh, preview.problem(), List.of());
                } else ghost = frame(layout, 0, false, preview.problem());
            }
            display.add(ghost);
        } else ghost = null;
        if (!display.isEmpty()) event.getRenderState().setRenderData(KEY, List.copyOf(display));
    }

    static void submit(SubmitCustomGeometryEvent event) {
        var level = event.getLevelRenderState();
        var frames = level.getRenderData(KEY);
        if (frames == null) return;
        var eye = level.cameraRenderState.pos;
        var pose = event.getPoseStack();
        var nodes = event.getSubmitNodeCollector();
        for (var frame : frames) {
            var origin = frame.layout.origin();
            pose.pushPose();
            pose.translate(origin.getX() - eye.x, origin.getY() - eye.y, origin.getZ() - eye.z);
            nodes.submitCustomGeometry(pose, RenderTypes.entitySolid(CarItemModel.WHITE),
                    (p, v) -> frame.mesh.draw(p, v, 0xF000F0, OverlayTexture.NO_OVERLAY, false));
            if (frame.issue != null) {
                nodes.submitCustomGeometry(pose, RenderTypes.entityTranslucent(CarItemModel.WHITE),
                        (p, v) -> frame.mesh.draw(p, v, 0xF000F0, OverlayTexture.NO_OVERLAY, true));
            }
            pose.popPose();
        }
    }
}
