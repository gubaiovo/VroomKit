package VroomKit.client;

import VroomKit.control.DriveStatus;
import VroomKit.control.DriveStatus.Condition;
import VroomKit.control.DriveStatus.Mode;
import VroomKit.control.DrivingRange.Signal;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import static VroomKit.client.DriveKeys.*;

final class DriveHud {
    private static final int MINT = 0xFF85F4D8, GOLD = 0xFFFFD383;

    private DriveHud() {}

    static String notice(DriveStatus status) {
        return text("road." + status.notice().name().toLowerCase(Locale.ROOT));
    }

    static void render(GuiGraphicsExtractor g, DriveStatus status, DriveCamera.View view) {
        var game = Minecraft.getInstance();
        if (game.gui.hud.isHidden() || game.gui.screen() != null) return;
        if (CourseRenderer.active() != null && CourseRenderer.progress() != null) {
            TrialHud.render(g, status, CourseRenderer.active(), CourseRenderer.progress());
            return;
        }
        String title, actions, hint = "";
        if (status.mode() == Mode.DRIVE) {
            title = text(view.name().toLowerCase(Locale.ROOT)) + "   " + status.code() + "     "
                    + text("meters", decimal(status.speed()), decimal(status.distance()), status.range());
            actions = text("actions", key(VIEW), key(RELEASE), key(STORE), key(RESET));
            var o = game.options;
            hint = text("keys", key(o.keyUp), key(o.keyDown), key(o.keyLeft), key(o.keyRight),
                    key(o.keyJump), key(o.keySprint));
        } else if (status.mode() == Mode.PREVIEW) {
            title = text("placement", status.code(), text(status.heading()));
            actions = text("confirm", key(CONNECT), key(RELEASE));
        } else {
            title = text("park", status.code(), decimal(status.distance()));
            actions = text("resume", key(CONNECT), key(STORE));
        }
        String recovery = "";
        if (status.mode() == Mode.DRIVE) {
            var point = status.lastSafe();
            recovery = point == null ? text("no_point") : text("safe", point.toShortString());
            if (status.condition() == Condition.UPRIGHT && Math.abs(status.speed()) < 1e-5) {
                recovery += "     " + text("tip", key(ROLL));
            }
            if (status.notice() != DriveStatus.Notice.NONE) hint = notice(status);
            if (status.condition() != Condition.UPRIGHT) {
                hint = text(status.condition() == Condition.BLOCKED ? "obstacle" : "flipped", key(RESET));
            }
        }
        if (status.needsNeutral()) hint = text("neutral");
        if (status.signal() == Signal.WEAK) hint = text("weak");
        if (status.signal().braking()) hint = text(status.signal() == Signal.LIMIT ? "limit" : "lost", key(RELEASE));
        var font = game.font;
        int width = Math.max(Math.max(font.width(title), font.width(recovery)),
                Math.max(font.width(actions), font.width(hint))) + 17;
        int color = status.mode() == Mode.DRIVE && !status.needsNeutral() && status.signal() == Signal.CLEAR
                && status.condition() == Condition.UPRIGHT && status.notice() == DriveStatus.Notice.NONE ? MINT : GOLD;
        int bottom = !recovery.isEmpty() ? 66 : hint.isEmpty() ? 40 : 53;
        g.fill(7, 7, 7 + width, bottom, 0xD7121C27);
        g.fill(7, 7, 9, bottom, color);
        g.text(font, title, 16, 13, color, false);
        g.text(font, actions, 16, 26, 0xFFF5F8FB, false);
        if (!hint.isEmpty()) g.text(font, hint, 16, 39, color == GOLD ? GOLD : 0xFFC0D0DD, false);
        if (!recovery.isEmpty()) g.text(font, recovery, 16, 52, 0xFFAEC4D1, false);
    }

    private static String key(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage().getString();
    }

    private static String decimal(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String text(String id, Object... args) {
        return Component.translatable("vroomkit.drive." + id, args).getString();
    }
}
