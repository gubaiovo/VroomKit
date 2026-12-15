package VroomKit.client;

import VroomKit.Handbook;
import VroomKit.Handbook.Section;
import VroomKit.challenge.Sprout;
import VroomKit.motion.Tires;
import VroomKit.workshop.Materials;
import VroomKit.workshop.Shell;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Change a recipe section in place. Only the three main destinations and outstanding claims leave the guide. */
final class GuideScreen extends PanelScreen {
    private record Recipe(ItemStack icon, String product, String materials) {
        static Recipe of(String key) {
            String[] lines = t("recipe." + key).getString().split("\\n", 2);
            return new Recipe(Materials.stack(key), lines[0], lines.length == 2 ? lines[1] : "");
        }
    }

    private final Handbook book;
    private Section section = Section.START;
    private List<Recipe> recipes;
    private CarItemModel.Frame model;
    private int content, foot, inner;
    private boolean sent;

    GuideScreen(Handbook book) {
        super(Component.literal("VroomKit"));
        this.book = book;
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("vroomkit.guide." + key, args);
    }

    private void open(String command) {
        if (sent || minecraft.player == null) return;
        sent = true;
        onClose();
        minecraft.player.connection.sendCommand("vroomkit " + command);
    }

    @Override protected void init() {
        size(474, 285);
        inner = w - 20;
        content = top + 59;
        foot = bottom - 32;
        button("done", Component.literal("×"), right - 31, top + 5, 23, 19, false, this::onClose);
        if (book.waiting() > 0) button("rewards", t("waiting", book.waiting()), right - 122, top + 5, 88, 19,
                true, () -> open("rewards"));
        for (var group : Section.values()) {
            if (group != Section.PRIZES || !book.mode().freePlay()) addRenderableWidget(new Tab(group));
        }
        recipes = section.items.stream().map(Recipe::of).toList();
        model = section == Section.PRIZES
                ? CarItemModel.workshop(Sprout.CAR.body(), Sprout.CAR.paint(), Sprout.CAR.tires(), WorkshopPlan.AUTO)
                : CarItemModel.workshop(Shell.STOCK, "amber", Tires.ROAD, WorkshopPlan.AUTO);
        int unit = (inner + 4) / (book.mode().freePlay() ? 2 : 3);
        destination(0, unit, "garage", "garage.title");
        destination(1, unit, "works", "studio.title");
        if (!book.mode().freePlay()) destination(2, unit, "album", "series.album");
    }

    private void destination(int index, int unit, String key, String title) {
        button(key, Component.translatable("vroomkit." + title), left + 10 + index * unit, foot,
                unit - 4, 22, index == 0, () -> open(key));
    }

    private int columns() { return Section.values().length - (book.mode().freePlay() ? 1 : 0); }

    private final class Tab extends Choice {
        Tab(Section group) {
            super(group.name(), t("tab." + group.name().toLowerCase(Locale.ROOT)),
                    left + 10 + inner * group.ordinal() / columns(), top + 31,
                    inner / columns(), 21, group == section, () -> {
                        section = group;
                        rebuildWidgets();
                    });
            active = !primary;
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            int x = getX(), y = getY(), width = getWidth(), height = getHeight();
            if (isHighlighted()) g.fill(x, y, x + width, y + height, CARD);
            if (primary || isFocused()) g.fill(x, y + height - 2, x + width, y + height, primary ? MINT : GOLD);
            fit(g, label, x + width / 2, y + 9, width - 5, primary ? MINT : isHighlighted() ? WHITE : GREY);
        }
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
        line(g, title, left + 11, top + 10, 66, MINT);
        line(g, Component.literal(book.version()), left + 76, top + 10, w - (book.waiting() > 0 ? 202 : 114), GREY);
        int x = left + 10;
        if (section == Section.START || section == Section.PRIZES) {
            int unit = (inner + 4) / 2;
            int tall = foot - content - 39;
            g.fill(x, content, x + unit - 4, content + tall, WELL);
            TurntableRenderer.extract(g, model, null, WorkshopCamera.HOME, x, content, x + unit - 4, content + tall);
            int textX = x + unit, width = inner - unit;
            if (section == Section.START) {
                hint(g, textX, width, 0, tall, t("first_car"), GOLD);
                hint(g, textX, width, 1, tall, t("drive", DriveKeys.CONNECT.getTranslatedKeyMessage(),
                        DriveKeys.STORE.getTranslatedKeyMessage()), WHITE);
                hint(g, textX, width, 2, tall, t("edit"), GREY);
                if (book.mode().freePlay()) {
                    hint(g, textX, width, 3, tall, t("collect"), MINT);
                    hint(g, textX, width, 4, tall, t("collect_hint"), WHITE);
                    recipe(g, recipes.getFirst(), x, foot - 35, inner, 28);
                } else {
                    hint(g, textX, width, 3, tall, t("first_course"), MINT);
                    hint(g, textX, width, 4, tall, t("borrow"), WHITE);
                    recipe(g, recipes.getFirst(), x, foot - 35, unit - 4, 28);
                    recipe(g, recipes.getLast(), textX, foot - 35, width, 28);
                }
            } else {
                hint(g, textX, width, 0, tall, t(book.mode() == Handbook.Mode.SURVIVAL ? "win" : "practice"), GOLD);
                hint(g, textX, width, 1, tall, t("finish"), WHITE);
                hint(g, textX, width, 2, tall, t("prize_car"), MINT);
                hint(g, textX, width, 3, tall, t("prize_parts"), WHITE);
                hint(g, textX, width, 4, tall, t("prize_box"), GREY);
                recipe(g, recipes.getFirst(), x, foot - 35, unit - 4, 28);
                fit(g, t("cycle"), textX + width / 2, foot - 21, width - 4, GREY);
            }
        } else {
            int unit = (inner + 4) / 2;
            int rows = Math.ceilDiv(recipes.size(), 2);
            int step = (foot - content - 21) / rows;
            for (int i = 0; i < recipes.size(); i++) {
                recipe(g, recipes.get(i), x + (i % 2) * unit, content + (i / 2) * step, unit - 4, step - 2);
            }
            String key = section == Section.BOX && !book.mode().scenes() ? "plain" : section.name().toLowerCase(Locale.ROOT);
            fit(g, t("tip." + key), left + w / 2, foot - 13, inner, GREY);
        }
        super.extractRenderState(g);
    }

    private void hint(GuiGraphicsExtractor g, int x, int width, int i, int tall, Component message, int color) {
        int size = Math.min(font.width(message), width - 2);
        fit(g, message, x + size / 2, content + (2 * i + 1) * tall / 10, size, color);
    }

    private void recipe(GuiGraphicsExtractor g, Recipe row, int x, int y, int span, int h) {
        g.fill(x, y, x + span, y + h, WELL);
        int mid = y + h / 2;
        g.item(row.icon(), x + 5, mid - 8);
        int room = span - 30;
        line(g, Component.literal(row.product()), x + 25, mid - 10, room, WHITE);
        fit(g, Component.literal(row.materials()), x + 25 + Math.min(font.width(row.materials()), room) / 2,
                mid + 6, room, GREY);
    }
}
