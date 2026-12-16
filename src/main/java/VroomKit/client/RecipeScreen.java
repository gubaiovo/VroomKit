package VroomKit.client;

import VroomKit.Handbook;
import VroomKit.Handbook.Section;
import VroomKit.challenge.Discovery;
import VroomKit.challenge.Sprout;
import VroomKit.motion.Tires;
import VroomKit.ride.RideCatalog;
import VroomKit.workshop.Materials;
import VroomKit.workshop.Shell;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Only an explicit remake spends anything. Discovered designs come from the host's save. */
final class RecipeScreen extends PanelScreen {
    private record Recipe(ItemStack icon, String product, String materials) {
        static Recipe of(String key) {
            String[] lines = t("recipe." + key).getString().split("\\n", 2);
            return new Recipe(Materials.stack(key), lines[0], lines.length == 2 ? lines[1] : "");
        }
    }

    private final Handbook.Mode mode;
    private Section section = Section.START;
    private List<Recipe> recipes;
    private RideCatalog catalog;
    private boolean waiting;
    private final List<Recipe> known = new ArrayList<>();
    private CarItemModel.Frame model;
    private int content, foot, inner;
    private final boolean fromChallenge;

    RecipeScreen(Handbook.Mode mode, boolean fromChallenge) {
        super(Component.literal("VroomKit"));
        this.mode = mode;
        this.fromChallenge = fromChallenge;
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("vroomkit.guide." + key, args);
    }

    @Override public void onClose() { navigate(fromChallenge ? "challenge" : ""); }

    @Override protected void init() {
        size(474, 285);
        inner = w - 20;
        content = top + 59;
        foot = bottom - 8;
        homeButton();
        if (fromChallenge) button("back", Component.translatable("vroomkit.course.back"),
                right - 70, top + 5, 62, 19, false, this::onClose);
        for (var group : Section.values()) {
            if (group != Section.PRIZES || !mode.freePlay()) addRenderableWidget(new Tab(group));
        }
        recipes = section.items.stream().map(Recipe::of).toList();
        if (section == Section.RIDES) {
            drawOffers();
            return;
        }
        model = section == Section.PRIZES
                ? CarItemModel.workshop(Sprout.CAR.body(), Sprout.CAR.paint(), Sprout.CAR.tires(), WorkshopPlan.AUTO)
                : CarItemModel.workshop(Shell.STOCK, "amber", Tires.ROAD, WorkshopPlan.AUTO);
    }

    private void request(RideCatalog.Request request) {
        waiting = true;
        rebuildWidgets();
        ClientPacketDistributor.sendToServer(request);
    }

    void receive(RideCatalog reply) {
        if (section != Section.RIDES || !waiting) return;
        catalog = reply;
        waiting = false;
        rebuildWidgets();
    }

    private int offerY(int index) {
        return content + 61 + index * 38;
    }

    private void drawOffers() {
        known.clear();
        if (catalog == null) return;
        for (var find : Discovery.values()) {
            if (!catalog.has(find)) continue;
            String key = find.ride.id;
            var stack = Materials.stack(key);
            int y = offerY(known.size());
            known.add(new Recipe(stack, stack.getHoverName().getString(), t("cost." + key).getString()));
            button(key, t("remake.one"), right - 112, y + 6, 100, 22, true,
                    () -> request(new RideCatalog.Request(catalog.token(), find.source()))).active = !waiting;
        }
    }

    private void rides(GuiGraphicsExtractor g, int x) {
        int span = (inner + 4) / recipes.size();
        for (int i = 0; i < recipes.size(); i++) {
            recipe(g, recipes.get(i), x + i * span, content, span - 4, 38);
        }
        fit(g, t("tip.rides"), left + w / 2, content + 49, inner, GREY);
        for (int i = 0; i < known.size(); i++) recipe(g, known.get(i), x, offerY(i), inner - 108, 35);
        String status;
        if (waiting) status = "waiting";
        else if (catalog == null) status = "survival";
        else if (catalog.result() == RideCatalog.Result.OPEN && known.isEmpty()) status = "hidden";
        else status = catalog.result().name().toLowerCase(Locale.ROOT);
        fit(g, t("remake." + status), left + w / 2, known.isEmpty() ? content + 95 : foot - 11, inner,
                status.equals("made") ? MINT : GOLD);
    }

    private int columns() { return Section.values().length - (mode.freePlay() ? 1 : 0); }

    private final class Tab extends Choice {
        Tab(Section group) {
            super(group.name(), t("tab." + group.name().toLowerCase(Locale.ROOT)),
                    left + 10 + inner * group.ordinal() / columns(), top + 31,
                    inner / columns(), 21, group == section, () -> {
                        section = group;
                        if (group == Section.RIDES && mode == Handbook.Mode.SURVIVAL) {
                            catalog = null;
                            request(new RideCatalog.Request(RideCatalog.OPEN, ""));
                        } else rebuildWidgets();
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
            navigate("");
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        frame(g);
        line(g, t("recipes"), left + 73, top + 10, w - (fromChallenge ? 148 : 85), MINT);
        int x = left + 10;
        if (section == Section.RIDES) {
            rides(g, x);
        } else if (section == Section.START || section == Section.PRIZES) {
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
                if (mode.freePlay()) {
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
                hint(g, textX, width, 0, tall, t(mode == Handbook.Mode.SURVIVAL ? "win" : "practice"), GOLD);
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
            String key = section == Section.BOX && !mode.scenes() ? "plain" : section.name().toLowerCase(Locale.ROOT);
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
