package VroomKit.client;

import VroomKit.challenge.CourseBook.Site;
import VroomKit.challenge.Official;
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
        String goal = t(run.passed() == 0 ? "first" : run.passed() == 1 ? "second" : "stop");
        String feedback;
        String controls;
        int color = GOLD;
        if (ready) {
            goal = t("objective");
            feedback = t("temporary");
            controls = t("take", key(CONNECT), key(RELEASE));
        } else if (run.finished()) {
            color = GREEN;
            goal = t("finished");
            feedback = t(site.rewarding() ? "verified" : "practice");
            controls = site.rewarding() ? t("delivering") : t("again", key(CONNECT), key(RELEASE));
        } else {
            var o = game.options;
            controls = t("actions", key(VIEW), key(RESET), key(CONNECT), key(RELEASE));
            if (status.signal().braking()) feedback = t("signal", key(RELEASE));
            else if (status.condition() != DriveStatus.Condition.UPRIGHT) feedback = t("recover", key(RESET));
            else if (run.hint() != TrialStatus.Hint.DRIVE) {
                feedback = t(run.hint().name().toLowerCase(Locale.ROOT));
                color = run.hint() == TrialStatus.Hint.RESET ? MINT : RED;
            } else if (status.needsNeutral()) feedback = Component.translatable("vroomkit.drive.neutral").getString();
            else if (run.held() != 0) feedback = t("steady", run.held() * 100 / TrialStatus.REQUIRED);
            else if (status.notice() != DriveStatus.Notice.NONE) feedback = DriveHud.notice(status);
            else {
                color = MINT;
                feedback = t("drive", key(o.keyUp), key(o.keyDown), key(o.keyLeft), key(o.keyRight), key(o.keyJump));
            }
        }
        String title = t("trial", run.passed(), String.format(Locale.ROOT, "%.1f", status.speed()));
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
        g.fill(2, 62, 2 + (w - 2) * steps / (3 * TrialStatus.REQUIRED), 64, run.finished() ? GREEN : MINT);
        g.pose().popMatrix();
        map(g, status.display(), site, run);
    }

    private static void map(GuiGraphicsExtractor g, int display, Site site, TrialStatus run) {
        var game = Minecraft.getInstance();
        if (game.level == null) return;
        var layout = Official.C01.layout(site.turns());
        int step = 11, w = layout.width() * step, h = layout.depth() * step;
        // Leave room for the recipe notification that often follows a first craft.
        int x = g.guiWidth() - w - 12, y = 48;
        g.fill(x - 5, y - 5, x + w + 5, y + h + 5, INK);
        int bend = 0;
        for (var tile : layout.tiles()) {
            int u = x + tile.x() * step, v = y + tile.z() * step;
            int color = switch (tile.part()) {
                case CORNER -> ++bend <= run.passed() ? GREEN : bend == run.passed() + 1 ? GOLD : GREY;
                case TRAY -> run.finished() ? GREEN : run.passed() == 2 ? GOLD : GREY;
                case LAUNCH -> MINT;
                default -> 0xFF49667B;
            };
            g.fill(u, v, u + step, v + step, color);
            if (tile.part() != Part.STRAIGHT) {
                String label = tile.part() == Part.CORNER ? String.valueOf(bend) : tile.part() == Part.TRAY ? "F" : "S";
                g.text(game.font, label, u + (step - game.font.width(label)) / 2, v + 2, 0xFF0C1A25, false);
            }
        }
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
