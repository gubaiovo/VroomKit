package VroomKit.client;

import VroomKit.challenge.SeriesCars;
import VroomKit.challenge.Starbridge;
import VroomKit.workshop.Materials;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The outcome is already in this world's ledger. Leaving at any point is safe. */
final class RevealScreen extends Screen {
    private final Starbridge prize;
    private final ItemStack box = Materials.stack("starbridge_case");
    private final ItemStack result;
    private final Component caption;
    private final long start = System.nanoTime();
    private boolean skipped;

    RevealScreen(Starbridge prize) {
        super(t("box"));
        this.prize = prize;
        result = switch (prize) {
            case COMET -> SeriesCars.COMET.model().create();
            case PAPER_MOON -> SeriesCars.PAPER_MOON.model().create();
            default -> Materials.stack(prize.item);
        };
        var name = prize.car() ? Component.translatable("vroomkit.rewards." + prize.item) : result.getHoverName();
        caption = t("option", name, prize.count);
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("vroomkit.series." + key, args);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g) {}

    private float progress() { return skipped ? 1 : Math.min(1, (System.nanoTime() - start) / 1_100_000_000f); }

    private boolean advance() {
        if (progress() < 1) skipped = true;
        else onClose();
        return true;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        return event.isLeftMouse() && advance();
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (DriveKeys.HANDBOOK.matches(event)) {
            if (!event.repeat()) {
                onClose();
                minecraft.player.connection.sendCommand("vroomkit");
            }
            return true;
        }
        if (event.key() == InputConstants.KEY_SPACE || event.key() == InputConstants.KEY_RETURN) {
            return event.repeat() || advance();
        }
        return super.keyPressed(event);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = width / 2, y = height / 2;
        float t = progress();
        boolean done = t >= 1;
        g.fill(0, 0, width, height, 0xAD030918);
        g.fill(x - 119, y - 88, x + 119, y + 88, 0xFF10243A);
        g.outline(x - 119, y - 88, 238, 176, 0xFF49779B);
        g.fill(x - 118, y - 87, x + 118, y - 62, 0xFF183451);
        center(g, title, y - 79, 0xFF9DDFFD);
        for (int i = 0; i < 14; i++) {
            double angle = i * Math.PI / 7 + t * 1.8;
            double r = (.65 + (i % 3) * .15) * (26 + 82 * Math.abs(2 * t - 1));
            int px = x + (int) (Math.cos(angle) * r), py = y - 10 + (int) (Math.sin(angle) * r * .45);
            g.fill(px - 1, py - 1, px + 1, py + 1, (i & 1) == 0 ? 0xFFE5E9AF : 0xFF75B9ED);
            if (i % 4 == 1) {
                g.fill(px - 3, py, px + 4, py + 1, 0xFFFAE4AB);
                g.fill(px, py - 3, px + 1, py + 4, 0xFFFAE4AB);
            }
        }
        if (done && prize.car()) {
            TurntableRenderer.extract(g, result, x - 84, y - 53, x + 84, y + 27, 128f);
        } else {
            float scale = done ? 4.2f : (3.2f + t * .6f) * (1 - Math.max(0, (t - .83f) * 5));
            g.pose().pushMatrix();
            g.pose().translate(x, y - 12).scale(scale).rotate(done ? 0 : (float) Math.sin(19 * t) * t * .25f);
            g.item(done ? result : box, -8, -8);
            g.pose().popMatrix();
        }
        center(g, done ? caption : t("opening"), y + 36, 0xFFFFD177);
        center(g, done ? t("close") : t("skip"), y + 66, 0xFF94D9CF);
    }

    private void center(GuiGraphicsExtractor g, Component line, int y, int color) {
        g.text(font, line, (width - font.width(line)) / 2, y, color, false);
    }
}
