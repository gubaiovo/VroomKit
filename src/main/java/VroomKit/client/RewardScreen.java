package VroomKit.client;

import VroomKit.challenge.RewardReport;
import VroomKit.challenge.RewardReport.*;
import VroomKit.workshop.Materials;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import static VroomKit.client.Results.text;

/** The same receipt follows a player from the finish line, handbook, inventory and garage. */
final class RewardScreen extends PanelScreen {
    private final RewardReport report;
    private int x, split, span, y, foot, rightWidth;

    RewardScreen(RewardReport report) {
        super(Results.title(report));
        this.report = report;
    }

    String backCommand() { return "rewards record " + report.id(); }

    @Override protected void init() {
        size(502, 296);
        x = left + 10;
        span = (w - 26) / 2;
        split = x + span + 6;
        rightWidth = right - split - 10;
        y = top + 56;
        foot = bottom - 33;
        homeButton();
        button("close", Component.literal("×"), right - 30, top + 5, 22, 19, false, this::onClose);
        if (report.total() > 1) {
            button("newer", Component.literal("◀"), right - 143, top + 5, 20, 19, false,
                    () -> page(-1)).active = report.index() > 0;
            button("older", Component.literal("▶"), right - 54, top + 5, 20, 19, false,
                    () -> page(1)).active = report.index() + 1 < report.total();
        }
        if (report.delivered(Item.CAR)) button("garage", text("garage"), split + 8, y + rowHeight() - 3,
                rightWidth - 16, 19, false, () -> minecraft.player.connection.sendCommand("vroomkit garage select " + report.car()));
        boolean locate = report.delivered(Item.BOX) && Results.caseSlot(report) >= 0;
        if (locate || report.remaining() > 0) {
            button("inventory", text(locate ? "locate" : "organize"), split + 8, y + 2 * rowHeight() + 9,
                    rightWidth - 16, 19, false, () -> minecraft.gui.setScreen(new RewardInventory(minecraft.player, report)));
        }
        if (report.kind() == Kind.REVIEW) return;
        boolean take = report.remaining() > 0;
        if (take || report.waiting() > 0) {
            button("pending", text(take ? "take" : "pending_count", report.waiting()), split, foot, rightWidth, 22, true,
                    () -> navigate(take ? "rewards 0 " + report.revision() + " " + report.id() + " -1 256" : "rewards"));
        } else if (report.kind() == Kind.PAID) {
            button("blueprint", text("blueprint"), split, foot, rightWidth, 22, true,
                    () -> minecraft.player.connection.sendCommand("vroomkit works course " + report.course().page()));
        } else if (report.kind() == Kind.DISCOVERY) {
            button("inventory", text("ride_bag"), split, foot, rightWidth, 22, false,
                    () -> minecraft.gui.setScreen(new RewardInventory(minecraft.player, report)));
        } else if (report.kind() == Kind.DRAW) {
            button("album", text("collection"), split, foot, rightWidth, 22, false, () -> navigate("album"));
        } else {
            if (report.course() != null) {
                button("other", text("other"), x, foot, span, 22, false,
                        () -> minecraft.gui.setScreen(new CoursePicker(this, report)));
            }
            button("retry", Results.retryLabel(report), split, foot, rightWidth, 22, true,
                    () -> navigate(Results.retry(report)));
        }
        if (!report.related().equals(RewardReport.NONE)) {
            boolean gift = report.kind() == Kind.DISCOVERY;
            button("related", gift ? text("ordinary", report.course().code()) : Results.find(report),
                    x, foot, span, 22, !gift, () -> navigate("rewards record " + report.related()));
        } else if (report.course() != null && (take || report.waiting() > 0 || report.kind() == Kind.PAID)) {
            button("retry", Results.retryLabel(report), x, foot, span, 22, false, () -> navigate(Results.retry(report)));
        }
    }

    private void page(int delta) { navigate("rewards history " + (report.index() + delta)); }

    private int rowHeight() { return (foot - y - 48) / 3; }

    @Override public boolean keyPressed(KeyEvent event) {
        if (DriveKeys.HANDBOOK.matches(event)) {
            navigate("");
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        frame(g);
        int room = w - (report.total() > 1 ? 218 : 108);
        line(g, title, left + 72, top + 10, room, WHITE);
        if (report.total() > 1) fit(g, Component.literal((report.index() + 1) + " / " + report.total()),
                right - 89, top + 14, 60, GREY);
        int status = report.kind() == Kind.REVIEW ? BAD : report.remaining() == 0 && !report.lines().isEmpty() ? MINT : GOLD;
        if (!report.lines().isEmpty()) line(g, Results.status(report), x + 1, top + 37, span, status);
        if (report.lines().isEmpty()) {
            explain(g);
        } else {
            fit(g, text("where"), split + rightWidth / 2, top + 42, rightWidth, MINT);
            breakdown(g);
            destinations(g);
        }
        super.extractRenderState(g);
    }

    private void explain(GuiGraphicsExtractor g) {
        int start = top + 36;
        int mid = left + w / 2, center = (start + foot - 8) / 2;
        g.fill(x, start, right - 10, foot - 8, WELL);
        var fact = report.kind() == Kind.EMPTY ? Results.status(report) : Results.reason(report);
        fit(g, fact, mid, center - 12, w - 38, report.kind() == Kind.REVIEW ? BAD : WHITE);
        if (report.kind() != Kind.REVIEW) fit(g, Results.next(report), mid, center + 12, w - 38, MINT);
    }

    private void breakdown(GuiGraphicsExtractor g) {
        int last = foot - 28;
        g.fill(x, y, x + span, last, WELL);
        fit(g, text("items"), x + span / 2, y + 11, span - 12, MINT);
        int cols = report.lines().size() > 7 ? 2 : 1;
        int rows = Math.ceilDiv(report.lines().size(), cols);
        int step = Math.min(22, (last - y - 22) / rows);
        for (int i = 0; i < report.lines().size(); i++) {
            var item = report.lines().get(i);
            int start = x + 4 + (i / rows) * (span - 6) / cols;
            int width = (span - 6) / cols - 3;
            int ly = y + 22 + (i % rows) * step;
            if (step >= 18 && width > 91) {
                var icon = Materials.stack(item.type() == Item.CAR ? "car_kit" : item.item());
                g.item(icon, start, ly + step / 2 - 8);
                start += 18;
                width -= 18;
            }
            var name = Results.name(item);
            var amount = Component.literal(item.left() == 0 ? "×" + item.due() : item.received() + "/" + item.due());
            int suffix = font.width(amount) + 3;
            int room = width - suffix;
            fit(g, name, start + Math.min(font.width(name), room) / 2, ly + step / 2, room, WHITE);
            g.text(font, amount, start + width - suffix + 2, ly + step / 2 - 4, item.left() > 0 ? GOLD : GREY, false);
            if (g.mouseX() >= start && g.mouseX() < start + width && g.mouseY() >= ly && g.mouseY() < ly + step) {
                g.setTooltipForNextFrame(text("detail", name, item.received(), item.due(), item.left()), g.mouseX(), g.mouseY());
            }
        }
        fit(g, report.remaining() == 0 ? text("posted") : Results.balance(report),
                x + span / 2, foot - 14, span, report.remaining() == 0 ? GREY : GOLD);
    }

    private void destinations(GuiGraphicsExtractor g) {
        int rh = rowHeight();
        int mid = split + rightWidth / 2;
        g.fill(split, y, split + rightWidth, foot - 28, WELL);
        if (report.kind() == Kind.DISCOVERY) {
            boolean delivered = report.delivered(Item.RIDE);
            fit(g, Results.reason(report), mid, y + 13, rightWidth - 12, delivered ? MINT : GOLD);
            fit(g, Component.translatable("vroomkit.ride." + report.lines().getFirst().item() + ".use"),
                    mid, y + rh + 25, rightWidth - 12, WHITE);
            fit(g, text(delivered ? "remake_path" : "space"), mid, foot - 14, rightWidth, delivered ? GREY : GOLD);
            return;
        }
        if (report.due(Item.CAR) > 0) {
            var car = report.delivered(Item.CAR) ? text("in_garage", report.car().substring(4, 12)) : text("car_waiting");
            fit(g, car, mid, y + 12, rightWidth - 12, report.delivered(Item.CAR) ? MINT : GOLD);
        } else {
            fit(g, text("draw"), mid, y + 12, rightWidth - 12, MINT);
        }
        if (report.due(Item.BOX) > 0) {
            fit(g, Results.location(report), mid, y + rh + 28, rightWidth - 12, GOLD);
        }
        if (report.due(Item.PART) > 0) {
            fit(g, text("delivered", report.due(Item.PART) - report.left(Item.PART), report.due(Item.PART)),
                    mid, y + 3 * rh + 12, rightWidth - 12, WHITE);
        }
        String hint = switch (report.notice()) {
            case STALE -> "stale";
            case RECEIVED -> "done";
            default -> {
                if (report.remaining() > 0) yield "space";
                if (!report.delivered(Item.BOX) || report.opened()) yield "saved";
                yield Results.caseSlot(report) < 0 ? "find_case" : "key";
            }
        };
        fit(g, text(hint), mid, foot - 14, rightWidth, report.remaining() > 0 ? GOLD : GREY);
    }
}
