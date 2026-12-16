package VroomKit.client;

import VroomKit.Handbook;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.RewardReport.Item;
import VroomKit.challenge.RewardReport.Kind;
import VroomKit.workshop.Materials;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** U always starts at the latest attempt, including a practice run or an empty world. */
final class GuideScreen extends PanelScreen {
    private final Handbook book;
    private final RewardReport recent;
    private int columns, unit, row, grid;

    GuideScreen(Handbook book) {
        super(Component.literal("VroomKit"));
        this.book = book;
        recent = book.report();
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("vroomkit.guide." + key, args);
    }

    @Override protected void init() {
        size(466, 278);
        button("done", Component.literal("×"), right - 30, top + 5, 22, 19, false, this::onClose);
        boolean free = book.mode().freePlay();
        columns = free ? 2 : 3;
        unit = (w - 14) / columns;
        grid = top + h * 48 / 100;
        row = (bottom - grid - 5) / 2;
        if (!free) {
            addRenderableWidget(new Recent());
            card(0, "challenge", "guide", () -> navigate("challenge"));
            card(5, "album", "series_key", () -> navigate("album"));
        }
        card(free ? 0 : 1, "garage", "starter_box", () -> navigate("garage"));
        card(free ? 1 : 2, "works", "straight", () -> navigate("works"));
        card(free ? 2 : 3, "sites", "launch", () -> navigate("works sites"));
        card(free ? 3 : 4, "recipes", "brick", () -> minecraft.gui.setScreen(new RecipeScreen(book.mode(), false)));
    }

    private void card(int i, String key, String item, Runnable run) {
        addRenderableWidget(new Destination(i, key, item, run));
    }

    private final class Destination extends Choice {
        private final ItemStack icon;
        private final Component hint;

        Destination(int index, String key, String item, Runnable run) {
            super(key, t(key), left + 10 + index % columns * unit, grid + index / columns * row,
                    unit - 6, row - 5, false, run);
            icon = Materials.stack(item);
            hint = t("go." + key);
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            int x = getX(), y = getY(), mid = y + getHeight() / 2;
            int area = getWidth() - 12;
            g.fill(x, y, x + getWidth(), y + getHeight(), isHighlighted() ? HOVER : CARD);
            if (isFocused()) g.outline(x, y, getWidth(), getHeight(), MINT);
            g.item(icon, x + 6, mid - 16);
            fit(g, label, x + 25 + Math.min(area - 19, font.width(label)) / 2, mid - 8, area - 19, WHITE);
            fit(g, hint, x + 6 + Math.min(area, font.width(hint)) / 2, mid + 10, area, GREY);
        }
    }

    private final class Recent extends Choice {
        Recent() {
            super("rewards", Results.text("history"), left + 10, top + 36, w - 20, grid - top - 42, false,
                    () -> navigate("rewards history 0"));
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            int action = Math.min(135, w / 3);
            int body = w - action - 22;
            g.fill(x, y, x + w, y + h, isHighlighted() ? 0xFF244C56 : WELL);
            g.fill(x, y, x + 3, y + h, book.waiting() > 0 ? GOLD : MINT);
            if (isFocused()) g.outline(x, y, w, h, MINT);
            Component heading = recent.course() == null ? Results.status(recent) : t("recent", Results.title(recent));
            line(g, heading, x + 10, y + h / 5 - 4, body, WHITE);
            var summary = recent.course() == null ? Results.reason(recent) : Results.status(recent);
            if (recent.kind() == Kind.PAID && recent.remaining() == 0) {
                summary = t("destinations", Results.location(recent));
            }
            fit(g, summary, x + 10 + Math.min(body, font.width(summary)) / 2, y + h / 2, body,
                    recent.remaining() > 0 || recent.kind() == Kind.PRACTICE ? GOLD : MINT);
            var hint = next();
            fit(g, hint, x + 10 + Math.min(body, font.width(hint)) / 2, y + h * 4 / 5, body, GREY);
            int cy = y + h / 2;
            g.fill(x + w - action, cy - 13, x + w - 8, cy + 13, isHighlighted() ? WHITE : MINT);
            var actionText = book.waiting() > 0 ? t("records_waiting", book.waiting()) : t("records");
            fit(g, actionText, x + w - action / 2 - 4, cy, action - 14, INK);
        }
    }

    private Component next() {
        if (recent.remaining() > 0) return Results.balance(recent);
        if (recent.kind() == Kind.REVIEW) return Results.reason(recent);
        if (recent.kind() == Kind.PRACTICE) return t(book.mode() == Handbook.Mode.SURVIVAL ? "rematch" : "practice_next");
        if (recent.kind() == Kind.INCOMPLETE) return t("again", Results.reason(recent));
        if (recent.delivered(Item.CAR)) return t("build_next");
        if (Materials.available(minecraft.player.getInventory(), "guide") == 0) return t("get_book");
        return t("first_run");
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (DriveKeys.HANDBOOK.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        frame(g);
        line(g, title, left + 11, top + 10, 64, MINT);
        int modeWidth = Math.min(w / 2, 157);
        var mode = Results.mode(book.mode());
        fit(g, mode, right - 40 - Math.min(modeWidth, font.width(mode)) / 2, top + 14, modeWidth, GOLD);
        if (w >= 340) line(g, Component.literal(book.version()), left + 78, top + 10, w - modeWidth - 132, GREY);
        if (book.mode().freePlay()) {
            fit(g, t("collect"), left + w / 2, top + h / 4, w - 24, MINT);
            fit(g, t("collect_hint"), left + w / 2, top + h / 4 + 19, w - 24, WHITE);
        }
        super.extractRenderState(g);
    }
}
