package VroomKit.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Shared chrome. Native widgets retain focus navigation, input methods, narration and key activation. */
abstract class PanelScreen extends Screen {
    static final int INK = 0xFF0B1924, WELL = 0xFF102734, CARD = 0xFF1B3849, HOVER = 0xFF305367;
    static final int MINT = 0xFF7CE5C6, GOLD = 0xFFFFC865, BAD = 0xFFFF9988, WHITE = 0xFFF3F7F1, GREY = 0xFFAFC8D3;
    int left, top, w, h, right, bottom;

    PanelScreen(Component title) { super(title); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g) {}

    void navigate(String command) {
        if (minecraft.player == null || minecraft.gui.screen() != this) return;
        super.onClose();
        minecraft.player.connection.sendCommand(command.isEmpty() ? "vroomkit" : "vroomkit " + command);
    }

    static void confirmDiscard(Screen owner, Runnable leave) {
        var game = Minecraft.getInstance();
        game.gui.setScreen(new ConfirmScreen(discard -> {
            game.gui.setScreen(owner);
            if (discard) leave.run();
        }, Results.text("discard_title"), Results.text("discard_hint"), Results.text("discard"), Results.text("keep")));
    }

    void homeButton() {
        button("home", Results.text("home"), left + 8, top + 5, 55, 19, false, () -> navigate(""));
    }

    void size(int maxWidth, int maxHeight) {
        w = Math.min(width - 12, maxWidth);
        h = Math.min(height - 12, maxHeight);
        left = (width - w) / 2;
        top = (height - h) / 2;
        right = left + w;
        bottom = top + h;
    }

    void frame(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0x99040B11);
        g.fill(left + 3, top + 4, right + 3, bottom + 4, 0x99030A12);
        g.fill(left, top, right, bottom, INK);
        g.outline(left, top, w, h, 0xFF527384);
        g.fill(left + 1, top + 1, right - 1, top + 29, WELL);
    }

    void line(GuiGraphicsExtractor g, Component value, int x, int y, int span, int color) {
        if (font.width(value) <= span) g.text(font, value, x, y, color, false);
        else {
            g.text(font, font.plainSubstrByWidth(value.getString(), Math.max(1, span - 8)) + "…", x, y, color, false);
            if (g.mouseX() >= x && g.mouseX() < x + span && g.mouseY() >= y - 2 && g.mouseY() <= y + 10) {
                g.setTooltipForNextFrame(value, g.mouseX(), g.mouseY());
            }
        }
    }

    void fit(GuiGraphicsExtractor g, Component label, int cx, int cy, int span, int color) {
        int width = Math.max(1, font.width(label));
        float scale = Math.min(1, (float) span / width);
        g.pose().pushMatrix();
        g.pose().translate(cx - width * scale / 2, cy - 4 * scale).scale(scale);
        g.text(font, label, 0, 0, color, false);
        g.pose().popMatrix();
    }

    EditBox field(int x, int y, int span, int limit, String value, Component hint) {
        var edit = addRenderableWidget(new EditBox(font, x, y, span, 19, hint));
        edit.setMaxLength(limit);
        edit.setHint(hint);
        edit.setValue(value);
        return edit;
    }

    Choice button(String key, Component text, int x, int y, int width, int height, boolean primary, Runnable run) {
        return addRenderableWidget(new Choice(key, text, x, y, width, height, primary, run));
    }

    class Choice extends Button {
        final String key;
        final boolean primary;
        final Component label;

        Choice(String key, Component text, int x, int y, int width, int height, boolean primary, Runnable run) {
            super(x, y, width, height, text, ignored -> run.run(), DEFAULT_NARRATION);
            this.key = key;
            this.primary = primary;
            label = text;
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean focus = active && isHighlighted();
            g.fill(x, y, x + w, y + h, !active ? WELL : primary ? (focus ? WHITE : MINT) : focus ? HOVER : CARD);
            if (isFocused()) g.outline(x, y, w, h, GOLD);
            fit(g, label, x + w / 2, y + h / 2, w - 8, !active ? GREY : primary ? INK : WHITE);
        }
    }
}
