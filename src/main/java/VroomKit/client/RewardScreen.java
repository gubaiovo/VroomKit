package VroomKit.client;

import VroomKit.Handbook.Mode;
import VroomKit.challenge.Discovery;
import VroomKit.challenge.Official;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.RewardReport.*;
import VroomKit.ride.RideCatalog;
import VroomKit.ride.RideIngredients;
import VroomKit.workshop.Materials;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import static VroomKit.client.Results.text;

/** One selected run. Parts and remake previews replace only the detail area, never the run list. */
final class RewardScreen extends PanelScreen {
    private enum Detail { RESULT, PARTS, REMAKE }
    private final RewardReport report;
    private final Discovery prize;
    private Detail detail = Detail.RESULT;
    private RideCatalog catalog;
    private boolean waiting;
    private int rail, x, span, y, foot, step, action;

    RewardScreen(RewardReport report) {
        super(Results.title(report));
        this.report = report;
        prize = Discovery.forStage(report.stage());
    }

    String backCommand() { return "rewards record " + report.id(); }

    @Override protected void init() {
        size(538, 294);
        rail = report.total() == 0 ? 0 : Math.clamp(w / 3, 95, 158);
        x = left + 8 + rail;
        span = right - 8 - x;
        y = top + 36;
        foot = bottom - 29;
        step = (foot - y - 37) / 4;
        action = Math.clamp(span / 4, 48, 74);
        if (detail != Detail.RESULT) {
            button("back", text("back"), left + 8, top + 5, 55, 19, false, this::onClose);
        }
        button("home", text("home"), right - 87, top + 5, 53, 19, false, () -> navigate(""));
        button("close", Component.literal("×"), right - 30, top + 5, 22, 19, false, super::onClose);
        if (report.total() > 0) {
            for (int i = 0; i < report.rows().size(); i++) addRenderableWidget(new Entry(i, report.rows().get(i)));
            if (report.total() > RewardReport.WINDOW) {
                int start = report.index() / RewardReport.WINDOW * RewardReport.WINDOW;
                button("newer", Component.literal("◀"), left + 8, foot, 21, 21, false,
                        () -> page(start - 1)).active = start > 0;
                button("older", Component.literal("▶"), x - 28, foot, 21, 21, false,
                        () -> page(start + RewardReport.WINDOW)).active = start + RewardReport.WINDOW < report.total();
            }
        }
        if (detail == Detail.RESULT) actions();
        else if (detail == Detail.REMAKE && !waiting && catalog != null && catalog.has(prize)) {
            if (catalog.result() == RideCatalog.Result.MADE) {
                button("another", text("another"), x, foot, span, 21, false,
                        () -> request(new RideCatalog.Request(RideCatalog.OPEN, "")));
            } else {
                boolean enough = ready();
                button("confirm", enough ? text("confirm", Results.giftName(report)) : text("need_materials"),
                        x, foot, span, 21, true,
                        () -> request(new RideCatalog.Request(catalog.token(), prize.source()))).active = enough;
            }
        }
    }

    private void actions() {
        if (report.kind() == Kind.REVIEW) return;
        boolean take = report.remaining() > 0;
        boolean paid = report.kind() == Kind.PAID;
        boolean remake = (report.find() == Find.SENT || report.find() == Find.PRIOR) && report.mode() == Mode.SURVIVAL;
        if (report.delivered(Item.CAR)) rowAction(0, "garage", text("garage"),
                () -> minecraft.player.connection.sendCommand("vroomkit garage select " + report.car()));
        if (paid) rowAction(1, "parts", text("parts_detail"), () -> show(Detail.PARTS));
        if (Results.caseSlot(report) >= 0 || take) rowAction(2, "inventory",
                text(Results.caseSlot(report) >= 0 ? "case_button" : "organize"), () -> inventory(false));
        if (report.find() == Find.PRIOR_WAITING || report.find() == Find.MISSED && !report.firstRun().equals(RewardReport.NONE)) {
            rowAction(3, "source", text("original"), () -> select(report.firstRun()));
        } else if (report.find() != Find.NONE && Results.sameModels(report) > 0) {
            rowAction(3, "models", text("models"), () -> inventory(true));
        }
        if (take) {
            button("pending", text("claim_run", report.remaining()), x, foot, span, 21, true,
                    () -> navigate("rewards claim " + report.revision() + " " + report.id()));
        } else if (report.kind() == Kind.DRAW) {
            button("album", text("collection"), x, foot, span, 21, false, () -> navigate("album"));
        } else {
            int slots = paid && remake ? 3 : report.course() == null ? 1 : 2;
            int unit = (span + 4) / slots;
            boolean retry = !paid || report.find() == Find.MISSED && report.firstRun().equals(RewardReport.NONE);
            button("retry", Results.retryLabel(report), x, foot, unit - 4, 21, retry,
                    () -> navigate(Results.retry(report)));
            if (paid) {
                button("blueprint", text("blueprint"), x + unit, foot, unit - 4, 21, !retry && !remake,
                        () -> minecraft.player.connection.sendCommand("vroomkit works course " + report.course().page()));
                if (remake) button("remake", text("remake"), x + 2 * unit, foot, unit - 4, 21, true,
                        () -> request(new RideCatalog.Request(RideCatalog.OPEN, "")));
            } else if (report.course() != null) {
                button("other", text("other"), x + unit, foot, unit - 4, 21, false,
                        () -> minecraft.gui.setScreen(new CoursePicker(this, report)));
            }
        }
        if (!take && report.waiting() > 0) button("pending", text("pending_count", report.waiting()),
                left + 8, top + 5, rail - 7, 19, false, () -> navigate("rewards"));
    }

    private void rowAction(int row, String key, Component label, Runnable run) {
        button(key, label, x + span - action - 3, y + row * step + (step - 20) / 2, action, 19, false, run);
    }

    private void inventory(boolean models) {
        minecraft.gui.setScreen(new RewardInventory(minecraft.player, report, models, false));
    }

    private void show(Detail next) {
        detail = next;
        rebuildWidgets();
    }

    private void request(RideCatalog.Request request) {
        if (waiting) return;
        waiting = true;
        show(Detail.REMAKE);
        ClientPacketDistributor.sendToServer(request);
    }

    void receive(RideCatalog reply) {
        if (!waiting) return;
        waiting = false;
        catalog = reply;
        if (detail == Detail.REMAKE) rebuildWidgets();
    }

    private int available(String id) {
        return minecraft.player.getInventory().getNonEquipmentItems().stream()
                .filter(stack -> RideIngredients.matches(id, stack)).mapToInt(ItemStack::getCount).sum();
    }

    private boolean ready() { return prize.ingredients.stream().allMatch(id -> available(id) > 0); }

    private void select(UUID id) {
        if (id.equals(report.id())) show(Detail.RESULT);
        else if (!waiting) navigate("rewards record " + id);
    }

    private void page(int index) {
        if (index >= 0 && index < report.total() && !waiting) navigate("rewards history " + index);
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (dy == 0 || mx < left || mx >= x || my < y || my >= bottom) return false;
        page(report.index() + (dy > 0 ? -1 : 1));
        return true;
    }

    @Override public void onClose() {
        if (detail != Detail.RESULT) show(Detail.RESULT);
        else super.onClose();
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (DriveKeys.HANDBOOK.matches(event)) {
            navigate("");
            return true;
        }
        return super.keyPressed(event);
    }

    private class Entry extends Choice {
        final Row row;
        Entry(int i, Row row) {
            super("run" + i, heading(row), left + 8, RewardScreen.this.y + i * railStep(), rail - 7,
                    railStep() - 3, false, () -> select(row.id()));
            this.row = row;
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            int x = getX(), y = getY(), mid = y + getHeight() / 2, width = getWidth();
            boolean selected = row.id().equals(report.id());
            g.fill(x, y, x + width, y + getHeight(), isHighlighted() ? HOVER : selected ? CARD : WELL);
            if (selected) g.fill(x, y, x + 3, y + getHeight(), MINT);
            if (isFocused()) g.outline(x, y, width, getHeight(), GOLD);
            fit(g, label, x + 7 + Math.min(font.width(label), width - 12) / 2, mid - 8, width - 12,
                    selected ? MINT : WHITE);
            var caption = switch (row.kind()) {
                case PAID -> text(row.find() == Find.SENT || row.find() == Find.WAITING ? "run_gift" : "run_normal",
                        row.parts(), row.left());
                case DRAW -> text("run_draw", row.left());
                case PRACTICE -> text("run_practice");
                default -> text("run_incomplete");
            };
            fit(g, caption, x + width / 2 + 1, mid + 7, width - 10, row.left() > 0 ? GOLD : GREY);
        }
    }

    private static Component heading(Row row) {
        if (row.kind() == Kind.DRAW) return text("draw");
        var course = Official.find(row.stage(), 1);
        return row.win() == 0 ? Results.courseTitle(course) : text("nth", Results.courseTitle(course), row.win());
    }

    private int railStep() { return (foot - y - 3) / RewardReport.WINDOW; }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        frame(g);
        if (detail == Detail.RESULT && (report.waiting() == 0 || report.remaining() > 0) && rail > 0) {
            line(g, text("history"), left + 13, top + 10, rail - 14, GREY);
        }
        if (rail > 0) fit(g, Component.literal((report.index() + 1) + " / " + report.total()),
                left + 5 + rail / 2, foot + 10, rail - 52, GREY);
        var heading = switch (detail) {
            case RESULT -> title;
            case PARTS -> text("part_list", report.course().code());
            case REMAKE -> text("remaking", Results.giftName(report));
        };
        fit(g, heading, x + (span - 85) / 2, top + 14, span - 89, WHITE);
        switch (detail) {
            case PARTS -> parts(g);
            case REMAKE -> remake(g);
            case RESULT -> result(g);
        }
        super.extractRenderState(g);
    }

    private void result(GuiGraphicsExtractor g) {
        int mid = x + span / 2;
        if (report.lines().isEmpty()) {
            int center = (y + foot) / 2;
            g.fill(x, y, x + span, foot - 6, WELL);
            fit(g, Results.status(report), mid, center - 22, span - 15, report.kind() == Kind.REVIEW ? BAD : GOLD);
            fit(g, Results.reason(report), mid, center, span - 15, WHITE);
            if (report.kind() != Kind.REVIEW) fit(g, Results.next(report), mid, center + 22, span - 15, MINT);
            return;
        }
        if (report.kind() == Kind.DRAW) {
            var prize = report.lines().getFirst();
            item(g, 0, Materials.stack(prize.type() == Item.CAR ? "car_kit" : prize.item()), Results.name(prize),
                    prize.received(), prize.due());
        } else {
            var car = report.delivered(Item.CAR) ? text("parked", Results.model(report), report.car().substring(4, 12))
                    : text("unclaimed", Results.model(report));
            item(g, 0, Materials.stack("car_kit"), car, report.delivered(Item.CAR) ? 1 : 0, 1);
            item(g, 1, Materials.stack("straight"), text(report.left(Item.PART) == 0 ? "pieces" : "pieces_partial"), report.due(Item.PART) - report.left(Item.PART),
                    report.due(Item.PART));
            item(g, 2, Materials.stack("starbridge_case"), Results.location(report), report.delivered(Item.BOX) ? 1 : 0, 1);
            if (prize != null) item(g, 3, Materials.stack(prize.ride.id), Results.discovery(report),
                    report.delivered(Item.RIDE) ? 1 : 0, report.due(Item.RIDE));
        }
        boolean pending = report.remaining() > 0;
        Component state = pending ? Results.balance(report) : Results.status(report);
        if (prize != null && !pending) state = text("same_count", Results.giftName(report),
                report.delivered(Item.RIDE) ? 1 : 0, Results.sameModels(report));
        fit(g, state, mid, foot - 26, span - 6, pending ? GOLD : MINT);
        var hint = switch (report.notice()) {
            case STALE -> text("stale");
            case RECEIVED -> text("done");
            default -> {
                if (pending) yield text("space");
                if (report.find() == Find.MISSED && report.firstRun().equals(RewardReport.NONE)) yield Results.clue(report);
                if (report.find() == Find.PRIOR_WAITING) yield text("original_pending");
                if (report.find() == Find.SENT || report.find() == Find.PRIOR) {
                    yield text(report.mode() == Mode.SURVIVAL ? "preview_hint" : "remake_survival");
                }
                if (prize != null) yield text("same_note");
                if (!report.delivered(Item.BOX) || report.opened()) yield text("saved");
                yield text(Results.caseSlot(report) < 0 ? "find_case" : "key");
            }
        };
        fit(g, hint, mid, foot - 11, span - 4, report.notice() == Notice.STALE ? GOLD : GREY);
    }

    private void item(GuiGraphicsExtractor g, int i, ItemStack icon, Component name, int got, int due) {
        int start = y + step * i;
        int mid = start + (step - 2) / 2;
        g.fill(x, start, x + span, start + step - 2, WELL);
        g.item(icon, x + 5, mid - 8);
        int count = x + span - action - 8;
        var quantity = Component.literal(due == 0 ? "×0" : got < due ? got + "/" + due : "×" + due);
        int tint = got < due || due == 0 ? GOLD : MINT;
        int room = count - x - 29 - font.width(quantity);
        fit(g, name, x + 25 + Math.min(room, font.width(name)) / 2, mid, room, WHITE);
        g.text(font, quantity, count - font.width(quantity), mid - 4, tint, false);
    }

    private void parts(GuiGraphicsExtractor g) {
        var parts = report.lines().stream().filter(l -> l.type() == Item.PART).toList();
        int rows = Math.ceilDiv(parts.size(), 2);
        int stride = Math.min(32, (foot - y) / rows);
        int col = span / 2;
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            int start = x + i / rows * col, row = y + i % rows * stride, mid = row + (stride - 2) / 2;
            g.fill(start, row, start + col - 2, row + stride - 2, WELL);
            g.item(Materials.stack(part.item()), start + 3, mid - 8);
            var count = Component.literal(part.received() + "/" + part.due());
            int edge = start + col - 6 - font.width(count);
            line(g, Results.name(part), start + 22, mid - 4, edge - start - 24, WHITE);
            g.text(font, count, edge, mid - 4, part.left() == 0 ? MINT : GOLD, false);
        }
        fit(g, report.remaining() == 0 ? text("parts_sent", report.due(Item.PART)) : Results.balance(report),
                x + span / 2, foot + 10, span - 4, report.remaining() == 0 ? MINT : GOLD);
    }

    private void remake(GuiGraphicsExtractor g) {
        for (int i = 0; i < prize.ingredients.size(); i++) {
            var id = prize.ingredients.get(i);
            var icon = RideIngredients.icon(id);
            int have = available(id);
            int start = y + step * i, mid = start + (step - 2) / 2;
            g.fill(x, start, x + span, start + step - 2, WELL);
            g.item(icon, x + 6, mid - 8);
            var name = RideIngredients.planks(id) ? text("any_planks") : icon.getHoverName();
            line(g, name, x + 27, mid - 4, span / 2 - 28, WHITE);
            fit(g, text("stock", have), x + 3 * span / 4, mid, span / 2 - 8, have > 0 ? MINT : BAD);
        }
        boolean enough = ready();
        String state = waiting ? "waiting" : catalog.result().name().toLowerCase(Locale.ROOT);
        if (state.equals("open") && !enough) state = "missing";
        fit(g, Component.translatable("vroomkit.guide.remake." + state), x + span / 2, foot - 26, span - 4,
                state.equals("made") ? MINT : GOLD);
        fit(g, text("after", Results.giftName(report), Results.sameModels(report)), x + span / 2, foot - 11, span - 4, GREY);
    }
}
