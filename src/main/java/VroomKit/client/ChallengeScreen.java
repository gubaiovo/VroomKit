package VroomKit.client;

import VroomKit.challenge.CourseBook.*;
import VroomKit.challenge.Official;
import VroomKit.challenge.Footprint;
import VroomKit.workshop.Materials;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

final class ChallengeScreen extends SitingScreen {
    private static final int W = 424, H = 266;
    private static final int INK = 0xFF0B1924, CARD = 0xFF193544, WHITE = 0xFFF3F7F1, GREY = 0xFFB2CAD3;
    private static final int MINT = 0xFF7CE5C6, GOLD = 0xFFFFC865, BAD = 0xFFFF9384;
    private final Official stage;
    private final ItemStack car;
    private Survey survey;
    private int turns, mx, my, retryTicks;
    private float left, top, scale;
    private boolean used, peek;

    ChallengeScreen(Survey survey) {
        super(Component.translatable("item.vroomkit.guide"));
        this.survey = survey;
        stage = survey.stage();
        car = stage.manifest().vehicle().model.model().create();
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

    Site preview() { return selected() ? new Site(survey.corner(turns), turns, survey.rewarding(), stage) : null; }
    Check check() { return survey.check(turns); }
    private boolean selected() { return !used && survey.origin() != null; }

    @Override public void tick() {
        super.tick();
        if (retryTicks > 0) retryTicks--;
    }

    @Override boolean movable() { return selected(); }
    @Override void recheck() { adjust(Action.UPDATE); }

    void refresh(Survey next) {
        if (!used && survey.token().equals(next.previous())) {
            survey = next;
            adjusting = false;
        }
    }

    private void adjust(Action action) {
        if (adjusting || !selected()) return;
        adjusting = true;
        ClientPacketDistributor.sendToServer(new Choice(survey.token(), turns, action));
    }

    private void send(Action action) {
        if (!used && minecraft.getConnection() != null) {
            used = true;
            ClientPacketDistributor.sendToServer(new Choice(survey.token(), turns, action));
        }
    }

    @Override public void removed() { super.removed(); send(Action.CLOSE); }

    @Override public void onFilesDrop(List<Path> files) {
        send(Action.CLOSE);
        onClose();
        StudioScreen.drop(files);
    }

    private void point(double x, double y) {
        mx = (int) ((x - left) / scale);
        my = (int) ((y - top) / scale);
    }

    private boolean over(int x, int w) { return mx >= x && mx < x + w && my >= 231 && my < 254; }

    private boolean home() { return mx >= 10 && mx < 66 && my >= 3 && my < 24; }

    private boolean flip(int x) { return mx >= x && mx < x + 26 && my >= 3 && my < 24; }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, twice);
        point(event.x(), event.y());
        if (home()) showHome();
        else if (adjusting) {
            if (over(230, 108)) retryTicks = 40;
            return true;
        } else if (flip(300)) send(Action.PREVIOUS);
        else if (flip(386)) send(Action.NEXT);
        else if (!selected() && over(12, 212)) {
            send(Action.COPY);
        } else if (selected() && over(344, 68)) send(Action.BACK);
        else if (over(230, selected() ? 108 : 182)) {
            if (selected()) send(check().clear() ? Action.PLACE : Action.CHECK);
            else if (!hasBook()) {
                var mode = survey.rewarding() ? VroomKit.Handbook.Mode.SURVIVAL : VroomKit.Handbook.Mode.PRACTICE;
                minecraft.gui.setScreen(new RecipeScreen(mode, true));
                return true;
            } else if (minecraft.player != null) minecraft.player.sendOverlayMessage(t(large() ? "middle" : "aim"));
            onClose();
        } else if (selected() && over(12, 62)) turns = (turns + 1) & 3;
        else if (selected() && over(78, 62)) adjust(Action.EDGE);
        else if (selected() && over(144, 80)) peek = true;
        else return super.mouseClicked(event, twice);
        return true;
    }

    String backCommand() { return "challenge " + stage.page() + " " + turns; }

    private void showHome() {
        onClose();
        if (minecraft.player != null) minecraft.player.connection.sendCommand("vroomkit");
    }

    private boolean hasBook() {
        return minecraft.player != null && Materials.available(minecraft.player.getInventory(), "guide") > 0;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!peek) return super.mouseReleased(event);
        peek = false;
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (DriveKeys.HANDBOOK.matches(event)) showHome();
        else if (selected() && event.key() == InputConstants.KEY_G) {
            if (!event.repeat()) adjust(Action.EDGE);
        } else if (event.key() == InputConstants.KEY_LEFT || event.key() == InputConstants.KEY_RIGHT) {
            if (!adjusting && !event.repeat()) send(event.key() == InputConstants.KEY_LEFT ? Action.PREVIOUS : Action.NEXT);
        } else if (selected() && event.key() == InputConstants.KEY_R) {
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
        if (peek || walking()) {
            g.fill(0, 0, width, 37, 0xD00B1924);
            fit(g, t("looking", edge(survey.edge()), turns * 90), 9, 6, width - 18, MINT);
            var hint = adjusting ? t("checking") : check().clear() ? t("walk") : reason(check());
            fit(g, hint, 9, 21, width - 18, adjusting ? GOLD : check().clear() ? WHITE : BAD);
            return;
        }
        g.fill(0, 0, width, height, 0x85030C14);
        g.pose().pushMatrix();
        g.pose().translate(left, top).scale(scale);
        g.fill(3, 4, W + 3, H + 4, 0x99050B13);
        g.fill(0, 0, W, H, INK);
        g.outline(0, 0, W, H, 0xFF527384);
        g.fill(1, 1, W - 1, 27, CARD);
        g.fill(10, 4, 66, 23, home() ? WHITE : 0xFF30576B);
        center(g, Results.text("home"), 38, 9, home() ? INK : MINT);
        var name = Component.translatableWithFallback("vroomkit.course.name." + stage.key(), stage.title());
        fit(g, t("title", stage.code(), name), 72, 9, 222, WHITE);
        for (int x : new int[]{300, 386}) {
            g.fill(x, 4, x + 26, 23, flip(x) ? WHITE : 0xFF30576B);
            center(g, Component.literal(x == 300 ? "◀" : "▶"), x + 13, 9, flip(x) ? INK : MINT);
        }
        center(g, Component.literal((stage.page() + 1) + " / " + Official.ALL.size()), 356, 9, MINT);
        drawCourse(g);
        if (selected()) button(g, 344, 68, "back", false);
        g.pose().popMatrix();
    }

    private boolean large() { return Footprint.of(stage.layout(turns)).large(); }

    private void drawCourse(GuiGraphicsExtractor g) {
        var data = stage.manifest();
        var layout = stage.layout(turns);
        var check = check();
        boolean blocked = selected() && !check.clear();
        g.fill(12, 35, 224, 192, 0xFF102734);
        label(g, t("size", layout.width(), layout.height(), layout.depth()), 18, 40, WHITE);
        right(g, t("north", turns * 90), 218, 40, MINT);
        RouteMap.draw(g, font, stage, turns, 118, 121, selected() ? survey.edge() : null,
                blocked ? check.pos().subtract(survey.corner(turns)) : null);
        g.fill(230, 35, 412, 114, CARD);
        var model = data.vehicle();
        var tuning = model.model.tuning();
        var name = t("model." + model.item);
        TurntableRenderer.extract(g, car, 231, 36, 411, 96, tuning.board().studs == 18 ? 84f : 96f);
        label(g, t("loan"), 238, 41, MINT);
        fit(g, t("car", name, Component.translatable("vroomkit.workshop." + tuning.board().item()),
                Component.translatable("vroomkit.workshop." + tuning.tires().item)), 237, 99, 170, WHITE);
        fit(g, t("objective", data.checkpoints().size()), 231, 121, 180, WHITE);
        fit(g, t(survey.rewarding() ? "forecast" : "training"), 231, 139, 180, GOLD);
        if (survey.rewarding()) {
            fit(g, t("parts", layout.tiles().size(), layout.track().props().size()), 231, 153, 180, GREY);
            fit(g, t("prizes", name, data.cases()), 231, 166, 180, GREY);
        } else {
            fit(g, t("practice_car"), 231, 153, 180, GREY);
            fit(g, t("practice_end", DriveKeys.RELEASE.getTranslatedKeyMessage()), 231, 166, 180, GREY);
        }
        var hint = selected() ? t("on_edge", edge(survey.edge())) : t(large() ? "stand" : "drop");
        fit(g, hint, 231, 183, 180, MINT);
        g.fill(12, 199, 412, 224, blocked ? 0xFF50272B : CARD);
        var message = !selected() ? !hasBook() ? t("recipe") : !check.clear() ? t("last_site", reason(check()))
                : t(large() ? "middle" : "pick")
                : blocked ? reason(check()) : t("clear_here", edge(survey.edge()), survey.origin().toShortString());
        if (adjusting) message = t("checking");
        else if (retryTicks > 0 && !blocked) message = t("retry_after_check");
        fit(g, message, 19, 207, 386, adjusting ? GOLD : blocked ? BAD : WHITE);
        if (selected()) {
            button(g, 12, 62, "rotate", false);
            button(g, 78, 62, "edge", false);
            button(g, 144, 80, "peek", false);
            button(g, 230, 108, adjusting ? "checking" : blocked ? "recheck" : "place", !adjusting);
        } else {
            button(g, 12, 212, "copy", false);
            button(g, 230, 182, hasBook() ? "choose" : "craft_book", true);
        }
    }

    private void fit(GuiGraphicsExtractor g, Component message, int x, int y, int span, int color) {
        float factor = Math.min(1f, (float) span / Math.max(1, font.width(message)));
        g.pose().pushMatrix();
        g.pose().translate(x, y + 4 * (1 - factor)).scale(factor);
        label(g, message, 0, 0, color);
        g.pose().popMatrix();
    }

    private void button(GuiGraphicsExtractor g, int x, int w, String key, boolean primary) {
        int color = over(x, w) ? (primary ? WHITE : 0xFF396275) : primary ? MINT : CARD;
        g.fill(x, 231, x + w, 254, color);
        center(g, t(key), x + w / 2, 238, primary ? INK : WHITE);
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
