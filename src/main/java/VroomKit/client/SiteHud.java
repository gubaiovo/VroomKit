package VroomKit.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.network.chat.Component;

import static VroomKit.client.PanelScreen.*;

/** One short strip above the sight line. Keep the center and the vanilla hotbar unobstructed. */
final class SiteHud {
    private SiteHud() {}

    // Picking up parts can unlock recipes. Keep the amount and confirmation visible next to the toast.
    private static int room(GuiGraphicsExtractor g) {
        var toast = Minecraft.getInstance().gui.toastManager().getToast(Toast.class, Toast.NO_TOKEN);
        int width = g.guiWidth();
        if (toast == null || width >= 354 + 2 * toast.width()) return width;
        return width - toast.width();
    }

    static int offset(GuiGraphicsExtractor g) { return room(g) < 244 ? Toast.SLOT_HEIGHT : 0; }

    static void strip(GuiGraphicsExtractor g, Component phase, Component instruction, Component keys, int color) {
        int width = room(g);
        int offset = width < 244 ? Toast.SLOT_HEIGHT : 0;
        int cx = (offset == 0 ? width : g.guiWidth()) / 2;
        int label = Math.min(84, Minecraft.getInstance().font.width(phase) + 16);
        int half = Math.min(cx - 5, 177);
        int start = cx - half + label;
        int span = half * 2 - label - 18;
        g.pose().pushMatrix();
        g.pose().translate(0, offset);
        g.fill(cx - half, 5, cx + half, 39, 0xE00B1924);
        g.fill(cx - half, 5, start, 39, color);
        line(g, phase, cx - half + label / 2, 22, label - 9, INK);
        line(g, instruction, start + (span + 18) / 2, 15, span, WHITE);
        line(g, keys, start + (span + 18) / 2, 29, span, GREY);
        g.pose().popMatrix();
    }

    static void message(GuiGraphicsExtractor g, Component label, int color) {
        int cx = g.guiWidth() / 2;
        int half = Math.min(cx - 5, Minecraft.getInstance().font.width(label) / 2 + 9);
        int y = 42 + offset(g);
        g.fill(cx - half, y, cx + half, y + 18, 0xE00B1924);
        line(g, label, cx, y + 9, half * 2 - 12, color);
    }

    static void line(GuiGraphicsExtractor g, Component label, int cx, int cy, int limit, int color) {
        var font = Minecraft.getInstance().font;
        int width = Math.max(1, font.width(label));
        float scale = Math.min(1, (float) limit / width);
        g.pose().pushMatrix();
        g.pose().translate(cx - width * scale / 2, cy - 4 * scale).scale(scale);
        g.text(font, label, 0, 0, color, false);
        g.pose().popMatrix();
    }
}
