package VroomKit.client;

import VroomKit.workshop.Draft;
import VroomKit.workshop.Materials;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import VroomKit.workshop.Workbench;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import static VroomKit.client.WorkshopDiagram.*;
import static VroomKit.client.WorkshopPlan.AUTO;

/** The stud plan and turntable share the same draft. Closing never auto-applies it. */
final class WorkshopScreen extends Screen {
    private static final int W = 512, H = 314, RAIL = 446, ROW = 20, FACING = 356, CARD = 45;
    private static final int PANEL = 0xFF1D3647, WELL = 0xFF0A1824, RIM = 0xFF395769;
    private static final Part[] PARTS = Part.values();
    private static final String[] DIRECTIONS = {"right", "down", "left", "up"};
    private static final Shell CAT = Draft.cat();

    private record Control(String key, int x, int y, int width, int height, Runnable run) {
        boolean hit(int mx, int my) {
            return inside(mx, my, x, y, width, height);
        }
    }

    private final Workbench.View view;
    private final Draft draft;
    private final List<Control> controls;
    private int turn, mx, my;
    private int layer = AUTO;
    private WorkshopPlan plan;
    private float scale, left, top;
    private double scroll;
    private WorkshopCamera camera = WorkshopCamera.HOME;
    private boolean dragging, pending;
    private Part part = Part.SLOPE;
    private Component note;
    private CarItemModel.Frame preview;
    private WorkshopPlan.Placement lastTarget;
    private CarMesh ghost;
    private Map<String, Integer> bill;
    private Piece placed;
    private int flash;

    WorkshopScreen(Workbench.View view) {
        super(t("title"));
        this.view = view;
        draft = new Draft(view.body(), view.tires());
        controls = List.of(
                new Control("tires", 284, 5, 104, 19, draft::swapTires),
                new Control("undo", 393, 5, 52, 19, draft::undo),
                new Control("redo", 450, 5, 52, 19, draft::redo),
                new Control("align", 124, 35, 43, 16, () -> camera = WorkshopCamera.PLAN),
                new Control("reset", 171, 35, 42, 16, () -> camera = WorkshopCamera.HOME),
                new Control("stock", 10, 196, 65, 24, () -> preset(Shell.STOCK)),
                new Control("cat", 80, 196, 68, 24, () -> preset(CAT)),
                new Control("bare", 153, 196, 65, 24, () -> preset(Shell.EMPTY)),
                new Control("auto", RAIL, 35, 50, 17, () -> selectLayer(AUTO)),
                new Control("rotate", 460, 196, 42, 24, () -> face(WorkshopPlan.rotate(turn, 1))),
                new Control("close", 10, 285, 76, 21, this::onClose),
                new Control("save", 405, 285, 97, 21, this::save));
        refresh();
    }

    @Override protected void init() {
        scale = Math.min(1f, Math.min((width - 6f) / W, (height - 6f) / H));
        left = (width - W * scale) * .5f;
        top = (height - H * scale) * .5f;
        dragging = false;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        // Keep a successful placement visible until the pointer moves if the next one would fail.
        if (flash > 0 && --flash == 0 && placed != null && grid() && cursor().allowed()) placed = null;
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("vroomkit.workshop." + key, args);
    }

    private static String key(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static boolean inside(int x, int y, int u, int v, int w, int h) {
        return x >= u && y >= v && x < u + w && y < v + h;
    }

    private void point(double x, double y) {
        mx = (int) Math.floor((x - left) / scale);
        my = (int) Math.floor((y - top) / scale);
        if (placed != null && (!grid() || placed.x() != row() || placed.z() != column())) placed = null;
    }

    private void sound(float pitch) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch, .16f));
    }

    private void refresh() {
        plan = new WorkshopPlan(draft.current());
        bill = Materials.delta(view.body(), draft.current(), view.tires(), draft.tires());
        refreshCar();
    }

    private void refreshCar() {
        preview = CarItemModel.workshop(draft.current(), view.paint(), draft.tires(), layer);
        placed = null;
        note = null;
    }

    private void preset(Shell shell) {
        if (draft.current().equals(shell)) selectLayer(AUTO);
        else {
            draft.replace(shell);
            layer = AUTO;
        }
    }

    private void face(int direction) {
        turn = direction;
        placed = null;
    }

    private void selectLayer(int selected) {
        if (selected == layer) return;
        layer = selected;
        refreshCar();
    }

    private void step(int direction) {
        int snapped = grid() ? cursor().piece().y() : -1;
        selectLayer(WorkshopPlan.step(layer, snapped, direction));
    }

    private boolean grid() { return inside(mx, my, GX, GY, RIGHT - GX, BOTTOM - GY); }
    private int row() { return (my - GY) / CELL; }
    private int column() { return Shell.LENGTH - 1 - (mx - GX) / CELL; }
    private boolean table() { return inside(mx, my, 10, 52, 208, 138); }
    private boolean rail() { return inside(mx, my, RAIL, GY, 50, BOTTOM - GY); }
    private int railLayer() { return Shell.LAYERS - 1 - (my - GY) / ROW; }

    private int facingButton() {
        return inside(mx, my, FACING, 196, 100, 24) ? (mx - FACING) / 25 : -1;
    }

    private Part card() {
        return inside(mx, my, 10, 227, CARD * PARTS.length - 3, 39) ? PARTS[(mx - 10) / CARD] : null;
    }

    private WorkshopPlan.Placement cursor() {
        return plan.preview(part, row(), column(), turn, layer);
    }

    private void editAtCursor(int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            var target = cursor();
            if (!target.allowed()) {
                placed = null;
                sound(.65f);
                return;
            }
            draft.add(target.piece());
            refresh();
            placed = target.piece();
            flash = 16;
            sound(1.3f);
        } else {
            int i = plan.pick(row(), column(), layer);
            if (i < 0) return;
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                draft.remove(i);
                refresh();
                sound(.8f);
            } else if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
                var source = draft.current().pieces().get(i);
                part = source.part();
                face(source.turn());
                sound(1.15f);
            }
        }
    }

    private Workbench.Result status() {
        if (!draft.issues().isEmpty()) return Workbench.Result.CONFLICT;
        if (minecraft.player == null) return Workbench.Result.STALE;
        if (minecraft.player.isCreative() || bill.isEmpty()) return Workbench.Result.OK;
        return Materials.exchange(minecraft.player.getInventory(), bill, false);
    }

    private void save() {
        if (pending || status() != Workbench.Result.OK) return;
        pending = true;
        ClientPacketDistributor.sendToServer(new Workbench.Apply(view, draft.current(), draft.tires()));
    }

    void receive(Workbench.Receipt receipt) {
        if (!receipt.token().equals(view.token())) return;
        pending = false;
        if (receipt.result() == Workbench.Result.OK) {
            if (minecraft.player != null) minecraft.player.sendOverlayMessage(t("saved", view.code()));
            onClose();
        } else note = t(key(receipt.result()));
    }

    private boolean enabled(Control c, Workbench.Result status) {
        return !pending && switch (c.key) {
            case "undo" -> draft.canUndo();
            case "redo" -> draft.canRedo();
            case "save" -> status == Workbench.Result.OK;
            default -> true;
        };
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        point(event.x(), event.y());
        if (pending) return true;
        if (grid()) {
            editAtCursor(event.button());
            return true;
        }
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (table()) {
            if (twice) camera = WorkshopCamera.HOME;
            dragging = true;
            return true;
        }
        if (rail()) selectLayer(railLayer());
        else if (facingButton() >= 0) face(facingButton());
        else if (card() != null) part = card();
        else {
            for (var c : controls) {
                if (!c.hit(mx, my)) continue;
                if (!enabled(c, status())) return true;
                var body = draft.current();
                var tires = draft.tires();
                c.run.run();
                if (draft.current() != body || draft.tires() != tires) refresh();
                sound(1);
                return true;
            }
            return false;
        }
        sound(1.12f);
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        camera = camera.drag(dx / scale, dy / scale);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) dragging = false;
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        point(x, y);
        if (pending || dy == 0) return false;
        if (dragging) return true;
        if (grid() || rail()) {
            if (scroll * dy < 0) scroll = 0;
            scroll += dy;
            int steps = (int) scroll;
            scroll -= steps;
            if (steps != 0) step(steps);
            return true;
        }
        if (!table()) return false;
        camera = camera.scroll(dy);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (pending) return true;
        int code = event.key();
        if (event.hasControlDown() && code == InputConstants.KEY_Z) {
            if (event.hasShiftDown()) draft.redo();
            else draft.undo();
            refresh();
        } else if (event.hasControlDown() && code == InputConstants.KEY_Y) {
            draft.redo();
            refresh();
        } else if (code == InputConstants.KEY_R) {
            if (!event.repeat()) {
                face(WorkshopPlan.rotate(turn, event.hasShiftDown() ? -1 : 1));
                sound(1.12f);
            }
        } else if (code == InputConstants.KEY_MINUS || code == InputConstants.KEY_PAGEDOWN) step(-1);
        else if (code == InputConstants.KEY_EQUALS || code == InputConstants.KEY_ADD || code == InputConstants.KEY_PAGEUP) step(1);
        else if (code == InputConstants.KEY_0 || code == InputConstants.KEY_NUMPAD0) selectLayer(AUTO);
        else if (code >= InputConstants.KEY_1 && code <= InputConstants.KEY_6) selectLayer(code - InputConstants.KEY_1);
        else if (code >= InputConstants.KEY_NUMPAD1 && code <= InputConstants.KEY_NUMPAD6) selectLayer(code - InputConstants.KEY_NUMPAD1);
        else if (code == InputConstants.KEY_HOME) camera = WorkshopCamera.HOME;
        else return super.keyPressed(event);
        return true;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        // GuiGraphicsExtractor truncates mouse coordinates before the panel's inverse scale.
        // Read the same fractional GUI coordinates that mouse clicks and scrolling receive.
        var window = minecraft.getWindow();
        var mouse = minecraft.mouseHandler;
        point(mouse.getScaledXPos(window), mouse.getScaledYPos(window));
        g.pose().pushMatrix();
        g.pose().translate(left, top).scale(scale);
        g.fill(2, 3, W + 2, H + 3, 0x80050B13);
        g.fill(0, 0, W, H, DARK);
        g.outline(0, 0, W, H, 0xFF547480);
        g.fill(1, 1, W - 1, 28, PANEL);
        g.fill(11, 11, 26, 19, 0xFFDE8739);
        g.fill(11, 11, 26, 16, GOLD);
        g.fill(13, 8, 17, 11, GOLD);
        g.fill(20, 8, 24, 11, GOLD);
        label(g, t("title"), 33, 10, PAPER);
        right(g, Component.literal("#" + view.code()), 275, 10, MUTED);
        int nameX = 43 + font.width(t("title"));
        if (nameX < 208) label(g, Component.literal(font.plainSubstrByWidth(view.name(), 208 - nameX)), nameX, 10, MINT);

        var target = grid() && !dragging && !pending && placed == null ? cursor() : null;
        if (target != lastTarget) {
            lastTarget = target;
            ghost = target == null ? null : CarMesh.preview(target.piece(), target.allowed());
        }
        drawTurntable(g);
        drawPlan(g, target);
        drawFacing(g);
        drawPalette(g);
        drawBill(g);
        var status = status();
        Control hover = null;
        for (var c : controls) {
            drawControl(g, c, enabled(c, status));
            if (c.hit(mx, my)) hover = c;
        }
        if (!pending) {
            if (dragging || table()) g.requestCursor(CursorTypes.RESIZE_ALL);
            else if (grid()) g.requestCursor(CursorTypes.CROSSHAIR);
            else if (hover != null && !enabled(hover, status)) g.requestCursor(CursorTypes.NOT_ALLOWED);
            else if (hover != null || card() != null || facingButton() >= 0 || rail()) {
                g.requestCursor(CursorTypes.POINTING_HAND);
            }
        }
        fit(g, help(hover), 11, 273, 490, MUTED);
        drawFeedback(g, status);
        g.pose().popMatrix();
    }

    private void drawTurntable(GuiGraphicsExtractor g) {
        g.fill(10, 33, 218, 190, PANEL);
        label(g, layer == AUTO ? t("preview") : t("slice", layer + 1), 16, 39, PAPER);
        right(g, Component.literal(Math.round(camera.zoom() * 100) + "%"), 117, 39, MINT);
        g.fillGradient(10, 53, 218, 173, 0xFF284657, 0xFF45677A);
        for (int i = 0; i < 13; i++) g.fill(18 + i * 16, 53, 19 + i * 16, 173, 0x146FC8D6);
        for (int i = 0; i < 7; i++) g.fill(10, 65 + i * 16, 218, 66 + i * 16, 0x146FC8D6);
        double pitch = Math.toRadians(camera.pitch());
        int center = 113 + (int) (33 * Math.cos(pitch) * camera.zoom());
        int radius = (int) (Math.min(21, 5 + 18 * Math.sin(pitch)) * camera.zoom());
        for (int i = 0; i < radius; i++) {
            int x = (int) (62 * camera.zoom() * Math.sqrt(1 - Math.pow(i / (double) radius, 2)));
            g.fill(114 - x, Math.max(53, center - i), 114 + x, Math.min(173, center + i + 1), 0x10061122);
        }
        TurntableRenderer.extract(g, preview, ghost, camera, 10, 53, 218, 173);
        center(g, t("drag"), 114, 177, MUTED);
    }

    private void drawPlan(GuiGraphicsExtractor g, WorkshopPlan.Placement target) {
        g.fill(224, 33, 502, 190, WELL);
        var heading = grid() && !dragging ? t("coordinates", row() + 1, column() + 1)
                : t("plan", draft.current().pieces().size(), Shell.LIMIT);
        fit(g, heading, GX, 39, 152, PAPER);
        right(g, t("front"), RIGHT - 17, 39, GOLD);
        arrow(g, RIGHT - 7, 43, 0, GOLD);
        WorkshopDiagram.plan(g, draft, layer, target);
        for (int y = 0; y < Shell.LAYERS; y++) {
            int v = GY + ROW * (Shell.LAYERS - 1 - y);
            boolean hover = rail() && railLayer() == y;
            boolean span = target != null && y >= target.piece().y() && y < target.piece().top();
            int accent = span && !target.allowed() ? BAD : MINT;
            int bg = layer == y ? 0xFF1F5D60 : hover ? RIM : PANEL;
            g.fill(RAIL, v, 496, v + ROW - 2, bg);
            if (layer == y || span) g.outline(RAIL, v, 50, ROW - 2, accent);
            if (layer == y) g.fill(RAIL, v, RAIL + 3, v + ROW - 2, accent);
            label(g, Component.literal(Integer.toString(y + 1)), RAIL + 7, v + 5, span ? accent : PAPER);
            side(g, plan, y, RAIL + 17, v + 4, target);
        }
        if (target != null) {
            var p = target.piece();
            var state = target.allowed() ? t("valid") : problem(target);
            var mode = t(layer == AUTO ? "snap" : "manual");
            var caption = p.top() > Shell.LAYERS ? mode : t("landing", mode, span(p));
            label(g, caption, GX, 177, PAPER);
            int gap = GX + font.width(caption) + 6;
            fit(g, state, Math.max(gap, 496 - font.width(state)), 177, 496 - gap, target.allowed() ? MINT : BAD);
        } else if (placed != null) {
            label(g, t("placed", t(placed.part().key()), span(placed)), GX, 177, MINT);
        } else {
            var caption = layer == AUTO ? t("snap_hint") : t("slice_hint", layer + 1);
            fit(g, caption, GX, 177, 266, layer == AUTO ? MINT : GOLD);
        }
    }

    private static Component span(Piece p) {
        return p.part().height == 1 ? t("layer", p.y() + 1) : t("span", p.y() + 1, p.top());
    }

    private static Component problem(WorkshopPlan.Placement target) {
        if (target.full()) return t("limit", Shell.LIMIT);
        if (target.piece().top() > Shell.LAYERS) return t("too_high", Shell.LAYERS);
        return t(key(target.conflict()));
    }

    private void drawFacing(GuiGraphicsExtractor g) {
        g.fill(224, 194, 352, 222, PANEL);
        var p = new Piece(part, 0, 0, 0, turn);
        int cell = 24 / Math.max(p.width(), p.length());
        WorkshopDiagram.part(g, p, 240 - p.length() * cell / 2, 208 - p.width() * cell / 2, cell, color(part));
        fit(g, t("size", t(part.key()), p.length(), p.width(), part.height), 257, 198, 92, PAPER);
        fit(g, orientation(), 257, 210, 92, GOLD);
        for (int d = 0; d < 4; d++) {
            int u = FACING + 25 * d;
            button(g, u, 196, 23, 24, d == turn ? GOLD : facingButton() == d ? RIM : PANEL);
            arrow(g, u + 12, 207, d, d == turn ? DARK : PAPER);
        }
    }

    private Component orientation() {
        return switch (part) {
            case SLOPE -> t("low_end", t(DIRECTIONS[turn]));
            case CURVE_SHELL -> t("hood_end", t(DIRECTIONS[turn]));
            case WINDOW, STICKER -> t((turn & 1) == 0 ? "across" : "along");
            default -> t("symmetric");
        };
    }

    private void drawPalette(GuiGraphicsExtractor g) {
        for (var kind : PARTS) {
            int u = 10 + kind.ordinal() * CARD;
            boolean selected = part == kind;
            button(g, u, 227, CARD - 3, 39, selected ? 0xFF225352 : card() == kind ? RIM : PANEL);
            g.fill(u + 1, 228, u + CARD - 4, 230, color(kind));
            if (selected) g.outline(u, 227, CARD - 3, 39, MINT);
            g.fakeItem(Materials.stack(kind.key()), u + 13, 232);
            center(g, t(kind.key()), u + 21, 252, selected ? MINT : PAPER);
        }
    }

    private void drawBill(GuiGraphicsExtractor g) {
        g.fill(328, 227, 502, 266, WELL);
        boolean free = minecraft.player != null && minecraft.player.isCreative();
        label(g, t(free ? "creative" : "bill"), 334, 231, MUTED);
        if (bill.isEmpty()) {
            label(g, t("same"), 334, 248, MINT);
            return;
        }
        int x = 333;
        for (var entry : bill.entrySet()) {
            int amount = entry.getValue();
            boolean missing = !free && minecraft.player != null && amount > Materials.available(
                    minecraft.player.getInventory(), entry.getKey());
            g.fakeItem(Materials.stack(entry.getKey()), x, 240);
            String value = (amount < 0 ? "+" : "-") + Math.abs(amount);
            int spacing = Math.min(26, 164 / bill.size());
            int color = missing ? BAD : amount > 0 ? GOLD : MINT;
            float ratio = Math.min(1f, (spacing - 1f) / font.width(value));
            g.pose().pushMatrix();
            g.pose().translate(x + 8, 256).scale(ratio);
            center(g, Component.literal(value), 0, 0, color);
            g.pose().popMatrix();
            x += spacing;
        }
    }

    private void drawControl(GuiGraphicsExtractor g, Control c, boolean enabled) {
        boolean active = switch (c.key) {
            case "auto" -> layer == AUTO;
            case "align" -> camera.equals(WorkshopCamera.PLAN);
            case "stock" -> draft.current().equals(Shell.STOCK);
            case "cat" -> draft.current().equals(CAT);
            case "bare" -> draft.current().pieces().isEmpty();
            default -> false;
        };
        boolean hover = c.hit(mx, my);
        int color = !enabled ? 0xFF1A303F : hover ? PAPER : c.key.equals("save") ? GOLD : active ? MINT : RIM;
        int ink = !enabled ? 0xFF7994A2 : color == RIM ? PAPER : DARK;
        button(g, c.x, c.y, c.width, c.height, color);
        var caption = c.key.equals("tires") ? t(draft.tires().item) : t(c.key);
        center(g, caption, c.x + c.width / 2, c.y + (c.height - 9) / 2, ink);
    }

    private static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + h, color);
        g.fill(x, y, x + w, y + 1, 0x25FFFFFF);
        g.fill(x, y + h - 2, x + w, y + h, 0x55050F1D);
    }

    private Component help(Control hover) {
        if (dragging || table()) return t("drag_hint");
        if (rail()) return t("rail_hint", railLayer() + 1);
        if (facingButton() >= 0) return t("turn_hint", t(DIRECTIONS[facingButton()]));
        if (card() != null) {
            var kind = card();
            var p = new Piece(kind, 0, 0, 0, turn);
            return t("part_hint", t(kind.key()), p.length(), p.width(), kind.height);
        }
        if (hover != null) {
            return switch (hover.key) {
                case "tires" -> t(draft.tires().item + "_hint");
                case "stock", "cat", "bare" -> t("preset_hint");
                default -> t(hover.key + "_hint");
            };
        }
        if (grid()) {
            int i = plan.pick(row(), column(), layer);
            if (i >= 0) {
                var p = draft.current().pieces().get(i);
                return t("pick_hint", t(p.part().key()), span(p));
            }
            if (layer > 0 && plan.highest(row(), column(), layer - 1) >= 0) return t("support_hint");
        }
        return t("hint");
    }

    private void drawFeedback(GuiGraphicsExtractor g, Workbench.Result status) {
        var feedback = note;
        if (pending) feedback = t("waiting");
        else if (!draft.issues().isEmpty()) {
            int i = draft.issues().keySet().stream().min(Integer::compareTo).orElseThrow();
            var p = draft.current().pieces().get(i);
            feedback = t("blocked", t(key(draft.issues().get(i))), p.x() + 1, p.z() + 1, p.y() + 1);
        } else if (feedback == null) feedback = t(key(status));
        fit(g, feedback, 97, 291, 298, status == Workbench.Result.OK && note == null ? MINT : BAD);
    }

    private void fit(GuiGraphicsExtractor g, Component value, int x, int y, int width, int color) {
        if (width <= 0) return;
        float ratio = Math.min(1f, (float) width / Math.max(1, font.width(value)));
        g.pose().pushMatrix();
        g.pose().translate(x, y).scale(ratio);
        label(g, value, 0, 0, color);
        g.pose().popMatrix();
    }

    private void label(GuiGraphicsExtractor g, Component value, int x, int y, int color) {
        g.text(font, value, x, y, color, false);
    }

    private void right(GuiGraphicsExtractor g, Component value, int x, int y, int color) {
        label(g, value, x - font.width(value), y, color);
    }

    private void center(GuiGraphicsExtractor g, Component value, int x, int y, int color) {
        label(g, value, x - font.width(value) / 2, y, color);
    }
}
