package VroomKit.client;

import VroomKit.challenge.CourseBook.*;
import VroomKit.challenge.Official;
import VroomKit.challenge.RoutePreview;
import VroomKit.challenge.Sprout;
import VroomKit.challenge.Track.Part;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

final class ChallengeScreen extends Screen {
    private static final int W = 424, H = 266;
    private static final int INK = 0xFF0B1924, CARD = 0xFF193544, WHITE = 0xFFF3F7F1, GREY = 0xFFB2CAD3;
    private static final int MINT = 0xFF7CE5C6, GOLD = 0xFFFFC865, BAD = 0xFFFF9384;
    private final ItemStack car = Sprout.CAR.model().create();
    private final Survey survey;
    private int turns, mx, my;
    private float left, top, scale;
    private boolean used, peek, personal;
    private RoutePreview design;

    ChallengeScreen(Survey survey) {
        super(Component.translatable("item.vroomkit.guide"));
        this.survey = survey;
        this.turns = survey.turns();
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("vroomkit.course." + key, args);
    }

    @Override protected void init() {
        scale = Math.min(1f, Math.min((width - 6f) / W, (height - 6f) / H));
        left = (width - W * scale) / 2;
        top = (height - H * scale) / 2;
        peek = false;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g) {}

    Site preview() { return selected() ? new Site(survey.origin(), turns) : null; }
    Check check() { return survey.check(turns); }
    private boolean selected() { return !used && survey.origin() != null; }

    private void send(Action action) {
        if (selected() && minecraft.getConnection() != null) {
            used = true;
            ClientPacketDistributor.sendToServer(new Choice(survey.token(), turns, action));
        }
    }

    @Override public void removed() { send(Action.CLOSE); }

    @Override public void onFilesDrop(List<Path> files) {
        // Revoke even on a failed import. No player-provided data crosses the connection.
        send(Action.CLOSE);
        personal = true;
        peek = false;
        design = null;
        if (files.size() != 1) return;
        Path path = files.getFirst();
        if (path.getFileName() == null || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")
                || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return;
        try (var file = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = file.readNBytes(RoutePreview.MAX_BYTES + 1);
            if (bytes.length <= RoutePreview.MAX_BYTES) {
                design = RoutePreview.read(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString());
            }
        } catch (IllegalArgumentException | IOException invalid) {
            // Keep the failure in the read-only panel. Never substitute C01 for bad input.
        }
    }

    private void point(double x, double y) {
        mx = (int) ((x - left) / scale);
        my = (int) ((y - top) / scale);
    }

    private boolean over(int x, int w) { return mx >= x && mx < x + w && my >= 231 && my < 254; }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, twice);
        point(event.x(), event.y());
        if (over(344, 68)) onClose();
        else if (over(230, 108)) {
            if (personal) {
                personal = false;
                turns = 0;
            } else {
                if (selected()) send(check().clear() ? Action.PLACE : Action.CHECK);
                else if (minecraft.player != null) minecraft.player.sendOverlayMessage(t("aim"));
                onClose();
            }
        } else if (!personal && over(12, 91)) turns = (turns + 1) & 3;
        else if (selected() && over(109, 115)) peek = true;
        else return super.mouseClicked(event, twice);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!peek) return super.mouseReleased(event);
        peek = false;
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_R && !personal) {
            if (!event.repeat()) turns = (turns + 1) & 3;
        }
        else if (event.key() == InputConstants.KEY_SPACE && selected()) peek = true;
        else return super.keyPressed(event);
        return true;
    }

    @Override public boolean keyReleased(KeyEvent event) {
        if (event.key() != InputConstants.KEY_SPACE) return super.keyReleased(event);
        peek = false;
        return true;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        point(g.mouseX(), g.mouseY());
        if (peek) {
            g.fill(0, 0, width, 22, 0xD00B1924);
            center(g, t("looking", turns * 90), width / 2, 7, check().clear() ? MINT : BAD);
            return;
        }
        g.fill(0, 0, width, height, 0x85030C14);
        g.pose().pushMatrix();
        g.pose().translate(left, top).scale(scale);
        g.fill(3, 4, W + 3, H + 4, 0x99050B13);
        g.fill(0, 0, W, H, INK);
        g.outline(0, 0, W, H, 0xFF527384);
        g.fill(1, 1, W - 1, 27, CARD);
        g.fill(12, 9, 16, 18, personal ? GOLD : MINT);
        label(g, personal ? t("personal") : t("title", Official.C01.manifest().version()), 22, 9, WHITE);
        right(g, personal ? t("readonly") : t("preset"), 411, 9, personal ? GOLD : MINT);
        if (personal) drawDesign(g);
        else drawCourse(g);
        button(g, 344, 68, "back", false, true);
        g.pose().popMatrix();
    }

    private void drawCourse(GuiGraphicsExtractor g) {
        var data = Official.C01.manifest();
        var layout = Official.C01.layout(turns);
        var check = check();
        boolean blocked = selected() && !check.clear();
        g.fill(12, 35, 224, 192, 0xFF102734);
        label(g, t("size", layout.width(), layout.height(), layout.depth()), 18, 40, WHITE);
        right(g, t("north", turns * 90), 218, 40, MINT);
        RouteMap.of(layout).draw(g, font, 118, 121, blocked ? check.pos().subtract(survey.origin()) : null);
        g.fill(230, 35, 412, 114, CARD);
        TurntableRenderer.extract(g, car, 231, 36, 411, 96, 96f);
        label(g, t("loan"), 238, 41, MINT);
        right(g, t("car"), 405, 99, WHITE);
        label(g, t("objective"), 231, 121, WHITE);
        label(g, t(survey.rewarding() ? "forecast" : "training"), 231, 139, GOLD);
        var bill = data.parts();
        label(g, t("parts", bill.get(Part.LAUNCH), bill.get(Part.STRAIGHT), bill.get(Part.CORNER),
                bill.get(Part.TRAY)), 231, 153, GREY);
        label(g, t("prizes", data.cases()), 231, 166, GREY);
        label(g, t("drop"), 231, 183, MINT);
        g.fill(12, 199, 412, 224, blocked ? 0xFF50272B : CARD);
        var message = !selected() ? t("pick") : blocked
                ? t(check.problem().name().toLowerCase(Locale.ROOT), check.pos().toShortString())
                : t("clear", survey.origin().toShortString());
        // A position near the world border can add sixteen digits to the status line.
        float fit = Math.min(1f, 386f / font.width(message));
        g.pose().pushMatrix();
        g.pose().translate(19, 207).scale(fit);
        label(g, message, 0, 0, blocked ? BAD : WHITE);
        g.pose().popMatrix();
        button(g, 12, 91, "rotate", false, true);
        button(g, 109, 115, "peek", false, selected());
        button(g, 230, 108, !selected() ? "choose" : blocked ? "recheck" : "place", true, true);
    }

    private void drawDesign(GuiGraphicsExtractor g) {
        g.fill(12, 35, 224, 192, 0xFF102734);
        if (design == null) center(g, t("invalid"), 118, 110, BAD);
        else {
            var name = font.plainSubstrByWidth(design.title(), 194);
            label(g, Component.literal(name), 18, 41, WHITE);
            RouteMap.of(design.track()).draw(g, font, 118, 121, null);
        }
        label(g, t("flat"), 235, 64, MINT);
        label(g, t("local"), 235, 85, WHITE);
        label(g, t("no_prize"), 235, 103, GOLD);
        label(g, t("format"), 235, 139, GREY);
        label(g, t("drop"), 235, 156, GREY);
        label(g, t("pick"), 14, 207, GREY);
        button(g, 230, 108, "return", true, true);
    }

    private void button(GuiGraphicsExtractor g, int x, int w, String key, boolean primary, boolean enabled) {
        int color = enabled && over(x, w) ? (primary ? WHITE : 0xFF396275) : primary ? MINT : CARD;
        g.fill(x, 231, x + w, 254, color);
        center(g, t(key), x + w / 2, 238, !enabled ? 0xFF7795A4 : primary ? INK : WHITE);
    }

    private void label(GuiGraphicsExtractor g, Component text, int x, int y, int color) {
        g.text(font, text, x, y, color, false);
    }

    private void center(GuiGraphicsExtractor g, Component text, int x, int y, int color) {
        label(g, text, x - font.width(text) / 2, y, color);
    }

    private void right(GuiGraphicsExtractor g, Component text, int x, int y, int color) {
        label(g, text, x - font.width(text), y, color);
    }
}
