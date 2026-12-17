package VroomKit.client;

import VroomKit.Handbook;
import VroomKit.challenge.LocalWork;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.RewardReport.Item;
import VroomKit.challenge.RewardReport.Kind;
import VroomKit.challenge.Studio;
import VroomKit.challenge.Track;
import VroomKit.workshop.Materials;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** History stays separate from the action that starts a new attempt or opens a drawing. */
final class GuideScreen extends PanelScreen {
    private final Handbook book;
    private final RewardReport recent;
    private final LocalWork work;
    private final boolean showRun;
    private int columns, unit, row, grid, section, actions;

    GuideScreen(Handbook book) {
        super(Component.literal("VroomKit"));
        this.book = book;
        recent = book.report();
        work = book.project() == null ? null : LocalWork.read(book.project().document());
        showRun = recent.kind() != Kind.EMPTY || work == null;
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
        boolean both = showRun && work != null;
        section = both ? Math.max(51, (h - 126) / 2) : Math.min(92, h / 3);
        grid = top + 34 + (both ? 2 : 1) * section;
        row = (bottom - grid - 5) / 2;
        actions = Math.min(128, w / 3);
        if (!free) {
            var label = book.waiting() > 0 ? t("records_waiting", book.waiting()) : t("records");
            button("rewards", label, right - 39 - actions, top + 5, actions, 19, false,
                    () -> navigate("rewards history 0"));
            if (showRun) recentActions(top + 34);
            if (work != null) projectActions(projectTop());
            card(0, "challenge", "guide", () -> navigate("challenge"));
            card(5, "album", "series_key", () -> navigate("album"));
        }
        card(free ? 0 : 1, "garage", "starter_box", () -> navigate("garage"));
        card(free ? 1 : 2, "works", "straight", () -> navigate("works"));
        card(free ? 2 : 3, "sites", "launch", () -> navigate("works sites"));
        card(free ? 3 : 4, "recipes", "brick", () -> minecraft.gui.setScreen(new RecipeScreen(book.mode(), false)));
    }

    private int projectTop() { return top + 34 + (showRun ? section : 0); }

    private void action(int y, int index, String key, Component title, Runnable run) {
        int height = Math.min(22, (section - 12) / 2);
        int mid = y + (section - 5) / 2;
        int at = index == 0 ? mid - height / 2 : index == 1 ? mid - height - 1 : mid + 2;
        button(key, title, right - 14 - actions, at, actions, height, index < 2, run);
    }

    private void recentActions(int y) {
        if (recent.kind() == Kind.PRACTICE || recent.kind() == Kind.INCOMPLETE) {
            action(y, 1, "retry", Results.retryLabel(recent), () -> navigate(Results.retry(recent)));
            action(y, 2, "other", Results.text("other"), () -> minecraft.gui.setScreen(new CoursePicker(this, recent)));
        } else if (recent.remaining() > 0) {
            action(y, 0, "pending", Results.text("pending_count", book.waiting()),
                    () -> navigate("rewards record " + recent.id()));
        } else if (recent.kind() == Kind.PAID && recent.delivered(Item.CAR)) {
            boolean locate = Results.caseSlot(recent) >= 0;
            action(y, locate ? 1 : 0, "car", t("view_car", Results.model(recent)),
                    () -> navigate("garage select " + recent.car()));
            if (locate) action(y, 2, "case", t("find_case"),
                    () -> minecraft.gui.setScreen(new RewardInventory(minecraft.player, recent, false, true)));
        } else if (recent.kind() == Kind.EMPTY) {
            if (Materials.available(minecraft.player.getInventory(), "guide") == 0) {
                action(y, 0, "guide", t("get_guide"), () -> minecraft.gui.setScreen(new RecipeScreen(book.mode(), false)));
            } else action(y, 0, "choose", Results.text("choose"), () -> minecraft.gui.setScreen(new CoursePicker(this, recent)));
        }
    }

    private void projectActions(int y) {
        var project = book.project();
        boolean resume = project.addition() != null;
        action(y, 1, resume ? "resume" : "first", t(resume ? "resume" : "first_piece"), () -> {
            SiteInput.await();
            ClientPacketDistributor.sendToServer(new Studio.Request(project.token(), Studio.Action.PLAN, resume ? -1 : 0, ""));
            onClose();
        });
        action(y, 2, "materials", t(resume ? "remaining" : "materials"),
                () -> minecraft.gui.setScreen(new StudioScreen(project, null)));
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

    private void summary(GuiGraphicsExtractor g, int top, Component fact, Component detail, int color) {
        int mid = top + (section - 5) / 2, x = left + 20, room = w - actions - 43;
        g.fill(left + 10, top, right - 10, top + section - 5, WELL);
        g.fill(left + 10, top, left + 13, top + section - 5, color);
        fit(g, fact, x + Math.min(font.width(fact), room) / 2, mid - 8, room, WHITE);
        fit(g, detail, x + Math.min(font.width(detail), room) / 2, mid + 8, room, color);
    }

    private void run(GuiGraphicsExtractor g) {
        var fact = Results.status(recent);
        var detail = Results.reason(recent);
        if (recent.kind() == Kind.PRACTICE) {
            fact = t("practice_fact", Results.title(recent));
            detail = t(book.mode() == Handbook.Mode.SURVIVAL ? "now_survival" : "practice_next");
        } else if (recent.kind() == Kind.INCOMPLETE) {
            fact = t("last_result", Results.title(recent), Results.status(recent));
        } else if (recent.kind() == Kind.PAID) {
            if (recent.remaining() > 0) {
                fact = t("part_received", recent.course().code(), recent.due(Item.PART) - recent.left(Item.PART),
                        recent.due(Item.PART));
                detail = Results.balance(recent);
            } else {
                fact = t("sent", recent.course().code(), Results.model(recent), recent.due(Item.PART));
                detail = Results.location(recent);
                if (recent.find() != RewardReport.Find.NONE) {
                    detail = Component.empty().append(Results.discovery(recent)).append("  ·  ").append(detail);
                }
            }
        } else if (recent.kind() == Kind.EMPTY) {
            detail = t(Materials.available(minecraft.player.getInventory(), "guide") == 0 ? "get_book" : "first_run");
        }
        summary(g, top + 34, fact, detail, recent.remaining() > 0 || recent.kind() == Kind.PRACTICE ? GOLD : MINT);
    }

    private void project(GuiGraphicsExtractor g) {
        var track = ((LocalWork.Road) work.design()).track();
        var addition = book.project().addition();
        Component detail;
        if (addition != null) {
            int count = addition.partial() == null ? track.tiles().size() : addition.partial().pieces().size();
            detail = t("progress", count, track.size(), addition.anchor().toShortString());
        } else {
            detail = t("supplies");
            if (track.bill().containsKey(Track.Part.STRAIGHT)) {
                int have = Building.stock(Track.Part.STRAIGHT);
                detail = have > 0 ? t("one", have) : t("no_straight");
            }
        }
        summary(g, projectTop(), t("drawing", work.title()), detail, MINT);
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
        int end = right - 46 - (book.mode().freePlay() ? 0 : actions);
        var mode = Results.mode(book.mode());
        int span = Math.min(w / 3, end - left - 78);
        fit(g, mode, end - Math.min(span, font.width(mode)) / 2, top + 14, span, GOLD);
        int versionWidth = end - left - 86 - Math.min(span, font.width(mode));
        if (versionWidth >= font.width(book.version())) line(g, Component.literal(book.version()), left + 78, top + 10,
                versionWidth, GREY);
        if (book.mode().freePlay()) {
            fit(g, t("collect"), left + w / 2, top + h / 4, w - 24, MINT);
            fit(g, t("collect_hint"), left + w / 2, top + h / 4 + 19, w - 24, WHITE);
        } else {
            if (showRun) run(g);
            if (work != null) project(g);
        }
        super.extractRenderState(g);
    }
}
