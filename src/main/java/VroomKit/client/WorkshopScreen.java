package VroomKit.client;

import VroomKit.workshop.Appearance;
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
    private static final String[] SLOTS = {"board", "drive", "rubber", "spring"};

    private record Control(String key, int x, int y, int width, int height, Runnable run) {
        boolean hit(int mx, int my) {
            return inside(mx, my, x, y, width, height);
        }
    }

    private final Workbench.View view;
    private final Runnable returnToCar;
    private final Draft draft;
    private final WorkshopSetup setup;
    private final List<Control> controls;
    private enum Tool { BUILD, REMOVE, SETUP }

    private Tool tool = Tool.BUILD;
    private int turn, mx, my, pressed = -1;
    private double pointerX, pointerY, travel;
    private Piece highlighted;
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
    private Component billHover;
    private int flash;

    WorkshopScreen(Workbench.View view, Runnable returnToCar) {
        super(t("title"));
        this.view = view;
        this.returnToCar = returnToCar;
        draft = new Draft(view.body(), view.tuning());
        setup = new WorkshopSetup(draft);
        controls = List.of(
                new Control("home", 9, 5, 52, 19, this::home),
                new Control("undo", 393, 5, 52, 19, draft::undo),
                new Control("redo", 450, 5, 52, 19, draft::redo),
                new Control("align", 134, 35, 79, 16, () -> camera = camera.equals(WorkshopCamera.PLAN)
                        ? WorkshopCamera.HOME : WorkshopCamera.PLAN),
                new Control("build", 10, 196, 58, 24, () -> tool(Tool.BUILD)),
                new Control("remove", 70, 196, 68, 24, () -> tool(Tool.REMOVE)),
                new Control("setup", 143, 196, 75, 24, () -> tool(Tool.SETUP)),
                new Control("stock", 10, 227, 64, 39, () -> preset(Shell.stock(draft.current().board()))),
                new Control("cat", 77, 227, 66, 39, () -> preset(Draft.cat(draft.current().board()))),
                new Control("bare", 146, 227, 66, 39, () -> preset(new Shell(List.of(), draft.current().board()))),
                new Control("previous", 215, 227, 107, 39, () -> setup.restore(view.previous().orElseThrow())),
                new Control("cancel_swap", 10, 285, 76, 21, () -> setup.decide(false)),
                new Control("use_swap", 405, 285, 97, 21, () -> setup.decide(true)),
                new Control("auto", RAIL, 35, 50, 17, () -> selectLayer(AUTO)),
                new Control("close", 10, 285, 76, 21, this::onClose),
                new Control("save", 405, 285, 97, 21, this::save));
        refresh();
    }

    private void home() {
        if (!draft.current().equals(view.body()) || !draft.tuning().equals(view.tuning()) || setup.comparing()) {
            PanelScreen.confirmDiscard(this, this::openHome);
        } else openHome();
    }

    private void openHome() {
        super.onClose();
        if (minecraft.player != null) minecraft.player.connection.sendCommand("vroomkit");
    }

    @Override public void onClose() {
        super.onClose();
        returnToCar.run();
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
        pointerX = (x - left) / scale;
        pointerY = (y - top) / scale;
        mx = (int) Math.floor(pointerX);
        my = (int) Math.floor(pointerY);
        if (placed != null && (!grid() || placed.x() != row() || placed.z() != column())) placed = null;
    }

    private void sound(float pitch) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch, .16f));
    }

    private void refresh() {
        plan = new WorkshopPlan(draft.current());
        bill = Materials.delta(view.body(), setup.body(), view.tuning(), setup.tuning());
        refreshCar();
    }

    private void refreshCar() {
        preview = CarItemModel.workshop(setup.body(), view.paint(), setup.tuning(), layer);
        highlighted = null;
        lastTarget = null;
        ghost = null;
        placed = null;
        note = null;
    }

    private void tool(Tool next) {
        tool = next;
        if (next == Tool.SETUP) selectLayer(AUTO);
        highlighted = null;
        ghost = null;
        lastTarget = null;
        placed = null;
        scroll = 0;
        pressed = -1;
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
        int snapped = -1;
        if (grid()) {
            if (tool == Tool.REMOVE) {
                int i = plan.pick(row(), column(), layer);
                if (i >= 0) snapped = draft.current().pieces().get(i).top() - 1;
            } else snapped = cursor().piece().y();
        }
        selectLayer(WorkshopPlan.step(layer, snapped, direction));
    }

    private boolean grid() { return tool != Tool.SETUP && plan.grid.contains(mx, my); }
    private int row() { return plan.grid.row(my); }
    private int column() { return plan.grid.column(mx); }
    private boolean table() { return inside(mx, my, 10, 52, 208, 138); }
    private boolean rail() { return tool != Tool.SETUP && inside(mx, my, RAIL, GY, 50, BOTTOM - GY); }
    private int railLayer() { return Shell.LAYERS - 1 - (my - GY) / ROW; }

    private int directions() {
        if (tool != Tool.BUILD) return 0;
        return switch (part) {
            case BRICK, TILE, LIGHT -> 0;
            case STICKER, WINDOW -> 2;
            default -> 4;
        };
    }

    private int facingButton() {
        return inside(mx, my, FACING, 196, 25 * directions(), 24) ? (mx - FACING) / 25 : -1;
    }

    private Part card() {
        return tool != Tool.SETUP && inside(mx, my, 10, 227, CARD * PARTS.length - 3, 39) ? PARTS[(mx - 10) / CARD] : null;
    }

    private WorkshopPlan.Placement cursor() {
        return plan.preview(part, row(), column(), turn, layer);
    }

    private int pick() {
        if (grid()) return plan.pick(row(), column(), layer);
        if (!inside(mx, my, 10, 53, 208, 120)) return -1;
        int i = camera.pick(preview.body(), preview.wheel(), pointerX - 114, pointerY - 113, 120);
        if (i < 0) return -1;
        var piece = draft.current().pieces().get(i);
        return layer == AUTO || layer < piece.top() ? i : -1;
    }

    private void remove(int index) {
        if (index < 0) return;
        draft.remove(index);
        refresh();
        sound(.8f);
    }

    private void editAtCursor(int button) {
        if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
            int index = pick();
            if (index < 0) return;
            var source = draft.current().pieces().get(index);
            tool(Tool.BUILD);
            part = source.part();
            face(source.turn());
            sound(1.15f);
        } else if (button == InputConstants.MOUSE_BUTTON_RIGHT
                || button == InputConstants.MOUSE_BUTTON_LEFT && tool == Tool.REMOVE) {
            remove(pick());
        } else if (button == InputConstants.MOUSE_BUTTON_LEFT && tool == Tool.BUILD) {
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
        }
    }

    private Workbench.Result status() {
        if (!draft.issues().isEmpty()) return Workbench.Result.CONFLICT;
        if (minecraft.player == null) return Workbench.Result.STALE;
        if (minecraft.player.isCreative() || bill.isEmpty()) return Workbench.Result.OK;
        return Materials.exchange(minecraft.player.getInventory(), bill, false);
    }

    private void save() {
        if (pending || setup.comparing() || status() != Workbench.Result.OK) return;
        pending = true;
        ClientPacketDistributor.sendToServer(new Workbench.Apply(view, draft.current(), draft.tuning()));
    }

    void receive(Workbench.Receipt receipt) {
        if (!receipt.token().equals(view.token())) return;
        pending = false;
        if (receipt.result() == Workbench.Result.OK) {
            if (minecraft.player != null) minecraft.player.sendOverlayMessage(t(draft.current().board() != view.body().board()
                    ? "saved_swap" : "saved", view.code()));
            onClose();
        } else note = t(key(receipt.result()));
    }

    private static boolean setupChoice(Control c) {
        return switch (c.key) {
            case "stock", "cat", "bare", "previous" -> true;
            default -> false;
        };
    }

    private boolean visible(Control control) {
        if (!setup.activePage(control.key)) return false;
        if (control.key.equals("previous") && view.previous().isEmpty()) return false;
        if (control.key.equals("auto")) return tool != Tool.SETUP;
        if (setupChoice(control)) return tool == Tool.SETUP;
        return switch (control.key) {
            case "undo" -> draft.canUndo() || draft.canRedo();
            case "redo" -> draft.canRedo();
            default -> true;
        };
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
        if (pending || dragging) return true;
        if (grid() || table() && event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            if (tool != Tool.SETUP) editAtCursor(event.button());
            return true;
        }
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (table()) {
            if (twice && tool != Tool.REMOVE) camera = WorkshopCamera.HOME;
            pressed = tool == Tool.REMOVE && !twice ? pick() : -1;
            travel = 0;
            dragging = true;
            return true;
        }
        if (tool == Tool.SETUP && setup.at(mx, my) != null) {
            setup.select(setup.at(mx, my));
            refresh();
        } else if (rail()) selectLayer(railLayer());
        else if (facingButton() >= 0) face(facingButton());
        else if (card() != null) {
            part = card();
            tool(Tool.BUILD);
        }
        else {
            for (var c : controls) {
                if (!visible(c) || !c.hit(mx, my)) continue;
                if (!enabled(c, status())) return true;
                var body = draft.current();
                var tuning = draft.tuning();
                var review = setup.review();
                c.run.run();
                if (setupChoice(c) && !setup.comparing()) tool(Tool.BUILD);
                if (draft.current() != body || draft.tuning() != tuning || review != setup.review()) refresh();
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
        travel += Math.hypot(dx, dy) / scale;
        if (pressed >= 0 && travel < 2) return true;
        pressed = -1;
        camera = camera.drag(dx / scale, dy / scale);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && dragging) {
            dragging = false;
            point(event.x(), event.y());
            if (!pending && table() && pressed >= 0 && pressed == pick()) remove(pressed);
            pressed = -1;
        }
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
        if (DriveKeys.HANDBOOK.matches(event)) {
            if (!event.repeat()) home();
            return true;
        }
        int code = event.key();
        if (setup.comparing()) {
            if (code == InputConstants.KEY_ESCAPE) {
                setup.decide(false);
                refresh();
            }
            return true;
        }
        if (event.hasControlDown() && code == InputConstants.KEY_Z) {
            if (event.hasShiftDown()) draft.redo();
            else draft.undo();
            refresh();
        } else if (event.hasControlDown() && code == InputConstants.KEY_Y) {
            draft.redo();
            refresh();
        } else if (code == InputConstants.KEY_DELETE || code == InputConstants.KEY_BACKSPACE) {
            if (!event.repeat() && !dragging && tool != Tool.SETUP) remove(pick());
        } else if (code == InputConstants.KEY_X) {
            if (!event.repeat()) tool(tool == Tool.REMOVE ? Tool.BUILD : Tool.REMOVE);
        } else if (code == InputConstants.KEY_R) {
            if (!event.repeat() && tool == Tool.BUILD) {
                face(WorkshopPlan.rotate(turn, event.hasShiftDown() ? -1 : 1));
                sound(1.12f);
            }
        } else if (tool == Tool.SETUP && code != InputConstants.KEY_HOME) return super.keyPressed(event);
        else if (code == InputConstants.KEY_MINUS || code == InputConstants.KEY_PAGEDOWN) step(-1);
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
        label(g, t("title"), 69, 10, PAPER);
        label(g, Component.literal("#" + view.code()), 224, 10, MUTED);
        fit(g, Appearance.summary(setup.tuning()), 287, 10, 99, MUTED);
        int nameX = 78 + font.width(t("title"));
        if (nameX < 208) label(g, Component.literal(font.plainSubstrByWidth(view.name(), 208 - nameX)), nameX, 10, MINT);

        var target = tool == Tool.BUILD && grid() && !dragging && !pending && placed == null ? cursor() : null;
        boolean removing = tool == Tool.REMOVE;
        int chosen = !dragging && !pending && (removing || tool == Tool.BUILD && table()) ? pick() : -1;
        Piece focus = chosen < 0 ? null : draft.current().pieces().get(chosen);
        if (target != lastTarget || focus != highlighted) {
            lastTarget = target;
            highlighted = focus;
            ghost = focus != null ? CarMesh.highlight(focus, removing, draft.tuning())
                    : target == null ? null : CarMesh.preview(target.piece(), target.allowed(), draft.tuning());
        }
        drawTurntable(g);
        if (setup.comparing()) drawComparison(g);
        else {
            if (tool == Tool.SETUP) drawSetup(g);
            else drawPlan(g, target);
            drawFacing(g);
            if (tool != Tool.SETUP) drawPalette(g);
        }
        drawBill(g);
        var status = status();
        Control hover = null;
        for (var c : controls) {
            if (!visible(c)) continue;
            drawControl(g, c, enabled(c, status));
            if (c.hit(mx, my)) hover = c;
        }
        if (!pending) {
            if (removing && highlighted != null) g.requestCursor(CursorTypes.POINTING_HAND);
            else if (dragging || table()) g.requestCursor(CursorTypes.RESIZE_ALL);
            else if (grid()) g.requestCursor(CursorTypes.CROSSHAIR);
            else if (hover != null && !enabled(hover, status)) g.requestCursor(CursorTypes.NOT_ALLOWED);
            else if (hover != null || card() != null || facingButton() >= 0 || rail()
                    || tool == Tool.SETUP && setup.at(mx, my) != null) {
                g.requestCursor(CursorTypes.POINTING_HAND);
            }
        }
        fit(g, help(hover), 11, 273, 490, MUTED);
        if (setup.comparing()) fit(g, t("review_hint"), 97, 291, 298, MINT);
        else drawFeedback(g, status);
        g.pose().popMatrix();
    }

    private void drawTurntable(GuiGraphicsExtractor g) {
        g.fill(10, 33, 218, 190, PANEL);
        label(g, setup.comparing() ? t("after") : layer == AUTO ? t("preview") : t("slice", layer + 1), 16, 39, PAPER);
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
        center(g, t(tool == Tool.REMOVE ? "remove_drag" : "drag"), 114, 177, MUTED);
    }

    private void drawSetup(GuiGraphicsExtractor g) {
        g.fill(224, 33, 502, 190, WELL);
        for (int i = 0; i < SLOTS.length; i++) {
            int top = 42 + i * 37;
            fit(g, t(SLOTS[i]), 232, top + 8, 62, MUTED);
            if (i > 0) g.fill(232, top - 7, 494, top - 6, PANEL);
        }
        for (var choice : setup.options()) {
            boolean selected = choice.tuning().equals(draft.tuning());
            boolean hover = choice.hit(mx, my);
            int tint = selected ? MINT : hover ? PAPER : PANEL;
            button(g, choice.left(), choice.top(), choice.width(), 24, tint);
            var caption = t(choice.item());
            center(g, caption, choice.left() + choice.width() / 2, choice.top() + 8, hover || selected ? DARK : PAPER);
        }
    }

    private void drawComparison(GuiGraphicsExtractor g) {
        var review = setup.review();
        var grid = plan.grid;
        g.fill(224, 33, 502, 190, WELL);
        label(g, t("before"), GX, 39, PAPER);
        right(g, t("front"), RIGHT - 17, 39, GOLD);
        arrow(g, RIGHT - 7, 43, 0, GOLD);
        WorkshopDiagram.plan(g, draft, grid, AUTO, null);
        for (var i : review.removed().keySet()) {
            WorkshopDiagram.highlight(g, grid, draft.current().pieces().get(i), true);
        }
        int count = review.removed().size();
        int color = count > 0 ? BAD : MINT;
        label(g, t(review.restoring() ? "previous" : "change_board"), 12, 204, GOLD);
        fit(g, Appearance.summary(setup.tuning()), 12, 222, 208, PAPER);
        fit(g, t("swap_counts", draft.current().pieces().size(), setup.body().pieces().size()), 12, 242, 208, MUTED);
        fit(g, t(review.restoring() ? "replace" : count == 0 ? "all_fit" : "blocked_count", count),
                230, 204, 265, color);
        fit(g, t("retain"), 230, 216, 266, MUTED);
    }

    private void drawPlan(GuiGraphicsExtractor g, WorkshopPlan.Placement target) {
        g.fill(224, 33, 502, 190, WELL);
        var heading = grid() && !dragging ? t("coordinates", row() + 1, column() + 1)
                : t("plan", draft.current().pieces().size(), Shell.LIMIT);
        fit(g, heading, GX, 39, 152, PAPER);
        right(g, t("front"), RIGHT - 17, 39, GOLD);
        arrow(g, RIGHT - 7, 43, 0, GOLD);
        WorkshopDiagram.plan(g, draft, plan.grid, layer, target);
        if (highlighted != null) WorkshopDiagram.highlight(g, plan.grid, highlighted, tool == Tool.REMOVE);
        for (int y = 0; y < Shell.LAYERS; y++) {
            int v = GY + ROW * (Shell.LAYERS - 1 - y);
            boolean hover = rail() && railLayer() == y;
            var piece = highlighted != null ? highlighted : target == null ? null : target.piece();
            boolean span = piece != null && y >= piece.y() && y < piece.top();
            int accent = span && (tool == Tool.REMOVE || target != null && !target.allowed()) ? BAD : MINT;
            int bg = layer == y ? 0xFF1F5D60 : hover ? RIM : PANEL;
            g.fill(RAIL, v, 496, v + ROW - 2, bg);
            if (layer == y || span) g.outline(RAIL, v, 50, ROW - 2, accent);
            if (layer == y) g.fill(RAIL, v, RAIL + 3, v + ROW - 2, accent);
            label(g, Component.literal(Integer.toString(y + 1)), RAIL + 7, v + 5, span ? accent : PAPER);
            side(g, plan, y, RAIL + 17, v + 4, target);
        }
        if (tool == Tool.REMOVE) {
            var feedback = highlighted != null ? t("taking", t(highlighted.part().key()), span(highlighted))
                    : grid() || table() ? t("empty_pick") : t("remove_where");
            fit(g, feedback, GX, 177, 266, highlighted == null ? MUTED : BAD);
        } else if (highlighted != null) {
            fit(g, t("pick_hint", t(highlighted.part().key()), span(highlighted)), GX, 177, 266, MINT);
        } else if (target != null) {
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
        if (tool != Tool.BUILD) {
            g.fill(224, 196, 502, 220, tool == Tool.REMOVE ? 0xFF4A2937 : PANEL);
            var caption = tool == Tool.REMOVE ? t("remove_how") : t("setup_how", draft.current().pieces().size());
            fit(g, caption, 231, 204, 264, tool == Tool.REMOVE ? 0xFFFFABB2 : PAPER);
            return;
        }
        g.fill(224, 194, 352, 222, PANEL);
        var p = new Piece(part, 0, 0, 0, turn);
        int cell = 24 / Math.max(p.width(), p.length());
        WorkshopDiagram.part(g, p, 240 - p.length() * cell / 2, 208 - p.width() * cell / 2, cell, color(part));
        fit(g, t("size", t(part.key()), p.length(), p.width(), part.height), 257, 198, 92, PAPER);
        fit(g, orientation(), 257, 210, 92, GOLD);
        int count = directions();
        if (count > 0) right(g, t("rotate"), 499, 204, MUTED);
        for (int d = 0; d < count; d++) {
            int u = FACING + 25 * d;
            boolean selected = turn % count == d;
            button(g, u, 196, 23, 24, selected ? GOLD : facingButton() == d ? RIM : PANEL);
            int color = selected ? DARK : PAPER;
            if (count == 4) arrow(g, u + 12, 207, d, color);
            else if (d == 0) g.fill(u + 9, 200, u + 14, 214, color);
            else g.fill(u + 5, 205, u + 19, 210, color);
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
            boolean selected = part == kind && tool == Tool.BUILD;
            button(g, u, 227, CARD - 3, 39, selected ? 0xFF225352 : card() == kind ? RIM : PANEL);
            g.fill(u + 1, 228, u + CARD - 4, 230, color(kind));
            if (selected) g.outline(u, 227, CARD - 3, 39, MINT);
            g.fakeItem(Materials.stack(kind.key()), u + 13, 232);
            center(g, t(kind.key()), u + 21, 252, selected ? MINT : PAPER);
        }
    }

    private void drawBill(GuiGraphicsExtractor g) {
        billHover = null;
        g.fill(328, 227, 502, 266, WELL);
        boolean free = minecraft.player != null && minecraft.player.isCreative();
        boolean compact = bill.size() > 8;
        if (!compact) label(g, t(free ? "creative" : "bill"), 334, 230, MUTED);
        if (bill.isEmpty()) {
            label(g, t("same"), 334, 248, MINT);
            return;
        }
        int index = 0;
        for (var entry : bill.entrySet()) {
            int amount = entry.getValue();
            int available = minecraft.player == null ? 0 : Materials.available(minecraft.player.getInventory(), entry.getKey());
            boolean missing = !free && amount > available;
            var item = Materials.stack(entry.getKey());
            int x = 331 + index % 8 * 21, y = compact ? 228 + index / 8 * 19 : 240;
            int color = missing ? BAD : amount > 0 ? GOLD : MINT;
            if (inside(mx, my, x, y, 21, compact ? 19 : 26)) {
                g.fill(x, y, x + 20, y + (compact ? 18 : 25), RIM);
                billHover = t(free ? "preview_item" : amount < 0 ? "return_item" : "use_item",
                        item.getHoverName(), Math.abs(amount), available);
            }
            g.pose().pushMatrix();
            g.pose().translate(x + 10, y);
            if (compact) g.pose().scale(.72f);
            g.fakeItem(item, -8, 0);
            g.pose().popMatrix();
            String value = (amount < 0 ? "+" : "-") + Math.abs(amount);
            float ratio = Math.min(compact ? .75f : 1f, 20f / font.width(value));
            g.pose().pushMatrix();
            g.pose().translate(x + 10, y + (compact ? 12 : 16)).scale(ratio);
            center(g, Component.literal(value), 0, 0, color);
            g.pose().popMatrix();
            index++;
        }
    }

    private void drawControl(GuiGraphicsExtractor g, Control c, boolean enabled) {
        boolean active = switch (c.key) {
            case "build" -> tool == Tool.BUILD;
            case "remove" -> tool == Tool.REMOVE;
            case "setup" -> tool == Tool.SETUP;
            case "auto" -> layer == AUTO;
            case "align" -> camera.equals(WorkshopCamera.PLAN);
            case "stock" -> draft.current().sameLayout(Shell.stock(draft.current().board()));
            case "cat" -> draft.current().sameLayout(Draft.cat(draft.current().board()));
            case "bare" -> draft.current().pieces().isEmpty();
            default -> false;
        };
        boolean hover = c.hit(mx, my);
        int color = !enabled ? 0xFF1A303F : hover ? PAPER : c.key.equals("save") || c.key.equals("use_swap") ? GOLD : active ? MINT : RIM;
        if (c.key.equals("remove") && active) color = BAD;
        int ink = !enabled ? 0xFF7994A2 : color == RIM ? PAPER : DARK;
        button(g, c.x, c.y, c.width, c.height, color);
        var caption = switch (c.key) {
            case "home" -> Results.text("home");
            case "align" -> t(active ? "reset" : "align");
            default -> t(c.key);
        };
        center(g, caption, c.x + c.width / 2, c.y + (c.height - 9) / 2, ink);
    }

    private static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + h, color);
        g.fill(x, y, x + w, y + 1, 0x25FFFFFF);
        g.fill(x, y + h - 2, x + w, y + h, 0x55050F1D);
    }

    private Component help(Control hover) {
        if (billHover != null) return billHover;
        if (setup.comparing()) return t(setup.review().restoring() ? "previous_hint" : "swap_hint");
        if (tool == Tool.SETUP && setup.at(mx, my) != null) return t(setup.at(mx, my).item() + "_hint");
        if (tool == Tool.REMOVE && (table() || grid())) return t("remove_hint");
        if (dragging || table()) return t("drag_hint");
        if (rail()) return t("rail_hint", railLayer() + 1);
        if (facingButton() >= 0) {
            int d = facingButton();
            var aim = directions() == 2 ? t(d == 0 ? "across" : "along")
                    : t(part == Part.SLOPE ? "low_end" : "hood_end", t(DIRECTIONS[d]));
            return t("turn_hint", aim);
        }
        if (card() != null) {
            var kind = card();
            var p = new Piece(kind, 0, 0, 0, turn);
            return t("part_hint", t(kind.key()), p.length(), p.width(), kind.height);
        }
        if (hover != null) {
            return switch (hover.key) {
                case "align" -> t(camera.equals(WorkshopCamera.PLAN) ? "reset_hint" : "align_hint");
                case "stock", "cat", "bare" -> t("preset_hint");
                default -> t(hover.key + "_hint");
            };
        }
        if (tool == Tool.REMOVE) return t("remove_hint");
        if (tool == Tool.SETUP) return t("setup_hint");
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
