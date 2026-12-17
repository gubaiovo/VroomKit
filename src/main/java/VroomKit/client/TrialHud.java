package VroomKit.client;

import VroomKit.challenge.CourseBook.Site;
import VroomKit.challenge.Discovery;
import VroomKit.challenge.Track.Part;
import VroomKit.challenge.TrialStatus;
import VroomKit.control.DriveStatus;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import static VroomKit.client.DriveKeys.*;

final class TrialHud {
    private static final int INK = 0xE8122330, WHITE = 0xFFF5F8FB, GREY = 0xFFC2D6DF;
    private static final int MINT = 0xFF85F4D8, GOLD = 0xFFFFD383, RED = 0xFFFF9687, GREEN = 0xFF76F68E;

    private TrialHud() {}

    static void render(GuiGraphicsExtractor g, DriveStatus status, Site site, TrialStatus run) {
        var game = Minecraft.getInstance();
        var font = game.font;
        boolean ready = status.mode() == DriveStatus.Mode.PREVIEW;
        var stage = site.stage();
        var gates = stage.manifest().checkpoints();
        var name = t("model." + stage.manifest().vehicle().item);
        String goal = goal(site, run.passed());
        String feedback;
        String controls;
        int color = GOLD;
        if (ready) {
            goal = t("objective", gates.size());
            feedback = t("temporary");
            controls = t("take", key(CONNECT), name, key(RELEASE));
        } else if (run.finished()) {
            color = GREEN;
            goal = t("finished");
            feedback = run.discovered() ? finding(site, run) : t(site.rewarding() ? "verified" : "practice");
            controls = site.rewarding() ? t("delivering") : t("retry_survival");
        } else {
            var o = game.options;
            controls = t("actions", key(VIEW), key(RESET), key(CONNECT), key(RELEASE), key(HONK));
            if (status.signal().braking()) feedback = t("signal", key(RELEASE));
            else if (status.condition() != DriveStatus.Condition.UPRIGHT) feedback = t("recover", key(RESET));
            else if (run.alignment() != TrialStatus.Alignment.NONE) {
                if (run.parking()) goal = t("align.goal");
                var alignment = run.alignment();
                feedback = t("align." + alignment.name().toLowerCase(Locale.ROOT), key(HONK));
                color = alignment == TrialStatus.Alignment.HONK ? MINT : GOLD;
            } else if (run.hint() != TrialStatus.Hint.DRIVE) {
                feedback = t(run.hint().name().toLowerCase(Locale.ROOT));
                color = run.hint() == TrialStatus.Hint.RESET ? MINT : RED;
            } else if (status.needsNeutral()) feedback = Component.translatable("vroomkit.drive.neutral").getString();
            else if (run.held() != 0) feedback = t("steady", run.held() * 100 / TrialStatus.REQUIRED);
            else if (status.notice() != DriveStatus.Notice.NONE) feedback = DriveHud.notice(status);
            else if (run.discovered()) {
                color = GREEN;
                feedback = finding(site, run);
            } else {
                color = MINT;
                feedback = t("drive", key(o.keyUp), key(o.keyDown), key(o.keyLeft), key(o.keyRight), key(o.keyJump));
            }
        }
        String title = t("trial", stage.code(), name, run.passed(), gates.size(), String.format(Locale.ROOT, "%.1f", status.speed()));
        int w = 18 + Math.max(Math.max(font.width(title), font.width(goal)),
                Math.max(font.width(controls), font.width(feedback)));
        float scale = Math.min(1f, (g.guiWidth() - 120f) / w);
        g.pose().pushMatrix();
        g.pose().translate(7, 7).scale(scale);
        g.fill(0, 0, w, 64, INK);
        g.fill(0, 0, 2, 64, color);
        g.text(font, title, 9, 7, GREY, false);
        g.text(font, goal, 9, 21, WHITE, false);
        g.text(font, feedback, 9, 34, color, false);
        g.text(font, controls, 9, 49, GREY, false);
        g.fill(2, 62, w, 64, 0xFF415868);
        int steps = run.passed() * TrialStatus.REQUIRED + run.held();
        g.fill(2, 62, 2 + (w - 2) * steps / ((gates.size() + 1) * TrialStatus.REQUIRED), 64, run.finished() ? GREEN : MINT);
        g.pose().popMatrix();
        map(g, status.display(), site, run);
    }

    private static String finding(Site site, TrialStatus run) {
        var discovery = Discovery.forStage(site.stage().manifest().id());
        if (discovery == null) return t("verified");
        var name = Component.translatable("item.vroomkit." + discovery.ride.id);
        return t("found." + run.finding().name().toLowerCase(Locale.ROOT), name);
    }

    private static String goal(Site site, int passed) {
        var gates = site.stage().manifest().checkpoints();
        if (passed >= gates.size()) return t("stop");
        var tiles = site.stage().layout(site.turns()).tiles();
        int index = gates.get(passed);
        var tile = tiles.get(index);
        if (tile.part() == Part.BRIDGE) return t("cross_bridge", passed + 1);
        if (tile.part() != Part.CORNER) return t("through", passed + 1);
        var last = tiles.get(index - 1);
        var next = tiles.get(index + 1);
        int cross = tile.dx(last) * next.dz(tile) - tile.dz(last) * next.dx(tile);
        return t(cross > 0 ? "turn_right" : "turn_left", passed + 1);
    }

    private static void map(GuiGraphicsExtractor g, int display, Site site, TrialStatus run) {
        var game = Minecraft.getInstance();
        if (game.level == null) return;
        var layout = site.stage().layout(site.turns());
        int step = Math.min(11, Math.min(96 / layout.width(), 108 / layout.depth()));
        int w = layout.width() * step, h = layout.depth() * step;
        int x = g.guiWidth() - w - 12, y = 48;
        g.fill(x - 5, y - 5, x + w + 5, y + h + 5, INK);
        RouteMap.road(g, game.font, site.stage(), site.turns(), x, y, step, run.passed(), run.finished());
        var car = game.level.getEntity(display);
        if (car == null) return;
        float cx = x + (float) (car.getX() - site.origin().getX()) * step;
        float cy = y + (float) (car.getZ() - site.origin().getZ()) * step;
        g.pose().pushMatrix();
        g.pose().translate(cx, cy).rotate((float) Math.toRadians(car.getYRot() - 180));
        g.fill(-4, -3, 4, 3, 0xFF102434);
        g.fill(-3, -2, 3, 2, WHITE);
        g.fill(2, -1, 6, 1, 0xFFF45141);
        g.pose().popMatrix();
    }

    private static String key(KeyMapping mapping) { return mapping.getTranslatedKeyMessage().getString(); }

    private static String t(String key, Object... args) {
        return Component.translatable("vroomkit.course." + key, args).getString();
    }
}
