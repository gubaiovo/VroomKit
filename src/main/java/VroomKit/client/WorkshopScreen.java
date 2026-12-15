package VroomKit.client;

import VroomKit.workshop.Appearance;
import VroomKit.workshop.Draft;
import VroomKit.workshop.Materials;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import VroomKit.workshop.Workbench;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** The stud plan and turntable share the same draft. Closing never auto-applies it. */
final class WorkshopScreen extends Screen {
    private static final int W = 460, H = 296, GX = 234, GY = 52, CELL = 14;
    private static final int PAPER = 0xFFF4F3E9, MUTED = 0xFFA4BDC5, DARK = 0xFF11222F;
    private static final int GOLD = 0xFFFFC55B, MINT = 0xFF6FE4C0, BAD = 0xFFFF6974;
    private static final int[] COLORS = {0xFF489C9B, 0xFFCEE8E6, 0xFFFF993E, 0xFFAD95E8,
            0xFF70C7EE, 0xFFFFDF7A, 0xFFFF7698};

    private record Control(String key, int x, int y, int width, int height, Runnable run) {
        boolean hit(int mx, int my) {
            return inside(mx, my, x, y, width, height);
        }
    }

    private final Workbench.View view;
    private final Draft draft;
    private final List<Control> controls;
    private int turn, mx, my;
    private int layer = -1;
    private float scale, left, top;
    private WorkshopCamera camera = WorkshopCamera.HOME;
    private boolean dragging, pending;
    private Part part = Part.SLOPE;
    private Component note;
    private ItemStack preview;
    private Appearance last;
    private Map<String, Integer> bill;

    WorkshopScreen(Workbench.View view) {
        super(t("title"));
        this.view = view;
        draft = new Draft(view.body(), view.tires());
        controls = List.of(
                new Control("tires", 291, 5, 91, 17, draft::swapTires),
                new Control("stock", 12, 175, 58, 18, () -> draft.replace(Shell.STOCK)),
                new Control("cat", 74, 175, 65, 18, () -> draft.replace(Draft.cat())),
                new Control("bare", 143, 175, 64, 18, () -> draft.replace(Shell.EMPTY)),
                new Control("layer", 218, 175, 56, 18, () -> layer = -1),
                new Control("less", 277, 175, 18, 18, () -> layer = Math.max(-1, layer - 1)),
                new Control("more", 298, 175, 18, 18, () -> layer = Math.min(Shell.LAYERS - 1, layer + 1)),
                new Control("rotate", 320, 175, 45, 18, this::rotate),
                new Control("undo", 369, 175, 38, 18, draft::undo),
                new Control("redo", 410, 175, 38, 18, draft::redo),
                new Control("close", 12, 264, 62, 21, this::onClose),
                new Control("save", 366, 264, 82, 21, this::save));
        refresh();
    }

    @Override protected void init() {
        scale = Math.min(1f, Math.min((width - 6f) / W, (height - 6f) / H));
        left = (width - W * scale) * .5f;
        top = (height - H * scale) * .5f;
    }

    @Override public boolean isPauseScreen() { return false; }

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
    }

    private void refresh() {
        bill = Materials.delta(view.body(), draft.current(), view.tires(), draft.tires());
        note = null;
    }

    private void rotate() {
        turn = (turn + 1) % 4;
    }

    private boolean grid() {
        return inside(mx, my, GX, GY, CELL * Shell.LENGTH, CELL * Shell.WIDTH);
    }

    private int pick(int x, int z) {
        var pieces = draft.current().pieces();
        int selected = -1;
        for (int i = 0; i < pieces.size(); i++) {
            var p = pieces.get(i);
            if (p.covers(x, z) && (layer < 0 || p.y() <= layer && p.top() > layer)
                    && (selected < 0 || pieces.get(selected).top() <= p.top())) selected = i;
        }
        return selected;
    }

    private Piece cursor() {
        int x = (my - GY) / CELL;
        int z = Shell.LENGTH - 1 - (mx - GX) / CELL;
        int height = Math.max(0, layer);
        if (layer == -1) {
            var base = new Piece(part, x, z, 0, turn);
            for (var p : draft.current().pieces()) {
                if (p.x() < x + base.width() && p.x() + p.width() > x
                        && p.z() < z + base.length() && p.z() + p.length() > z) {
                    height = Math.max(height, p.top());
                }
            }
        }
        return new Piece(part, x, z, Math.min(Shell.LAYERS, height), turn);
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

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        point(event.x(), event.y());
        if (pending) return true;
        boolean primary = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        if (grid()) {
            var p = cursor();
            if (primary) {
                if (!draft.add(p)) {
                    note = t("limit", Shell.LIMIT);
                    return true;
                }
            } else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
                int i = pick(p.x(), p.z());
                if (i >= 0) draft.remove(i);
            }
            refresh();
            return true;
        }
        if (!primary) return false;
        if (inside(mx, my, 12, 34, 195, 135)) {
            if (twice) camera = WorkshopCamera.HOME;
            dragging = true;
            return true;
        }
        if (inside(mx, my, 12, 200, 7 * 39, 39)) {
            part = Part.values()[(mx - 12) / 39];
            return true;
        }
        for (var c : controls) {
            if (c.hit(mx, my)) {
                c.run.run();
                refresh();
                return true;
            }
        }
        return false;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        camera = camera.drag(dx / scale, dy / scale);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        point(x, y);
        if (!inside(mx, my, 12, 34, 195, 135)) return false;
        camera = camera.scroll(dy);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (!pending && event.hasControlDown() && event.key() == InputConstants.KEY_Z) {
            if (event.hasShiftDown()) draft.redo();
            else draft.undo();
        } else if (!pending && event.hasControlDown() && event.key() == InputConstants.KEY_Y) draft.redo();
        else if (event.key() == InputConstants.KEY_R) rotate();
        else if (event.key() == InputConstants.KEY_MINUS) layer = Math.max(-1, layer - 1);
        else if (event.key() == InputConstants.KEY_EQUALS || event.key() == InputConstants.KEY_ADD) {
            layer = Math.min(Shell.LAYERS - 1, layer + 1);
        }
        else return super.keyPressed(event);
        refresh();
        return true;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        point(g.mouseX(), g.mouseY());
        g.pose().pushMatrix();
        g.pose().translate(left, top).scale(scale);
        g.fill(2, 3, W + 2, H + 3, 0x80050B13);
        g.fill(0, 0, W, H, DARK);
        g.outline(0, 0, W, H, 0xFF547480);
        g.fill(1, 1, W - 1, 26, 0xFF1A3744);
        g.fill(12, 9, 16, 18, GOLD);
        label(g, t("title"), 22, 9, PAPER);
        label(g, Component.literal(font.plainSubstrByWidth(view.name(), 124)), 156, 9, MINT);
        right(g, Component.literal("#" + view.code()), 448, 9, MUTED);
        drawTurntable(g);
        drawGrid(g);
        var status = status();
        for (var c : controls) drawControl(g, c, status);
        drawPalette(g);
        drawBill(g);
        boolean explain = inside(mx, my, 291, 5, 91, 17);
        label(g, explain ? t(draft.tires().item + "_hint") : t("hint"), 12, 246, explain ? MINT : MUTED);
        var feedback = note;
        if (pending) feedback = t("waiting");
        else if (!draft.issues().isEmpty()) {
            int i = draft.issues().keySet().stream().min(Integer::compareTo).orElseThrow();
            var p = draft.current().pieces().get(i);
            feedback = t("blocked", t(key(draft.issues().get(i))), p.x() + 1, p.z() + 1, p.y() + 1);
        } else if (feedback == null) feedback = t(key(status));
        label(g, Component.literal(font.plainSubstrByWidth(feedback.getString(), 278)), 82, 271,
                status == Workbench.Result.OK && note == null ? MINT : BAD);
        g.pose().popMatrix();
    }

    private void drawTurntable(GuiGraphicsExtractor g) {
        g.fill(12, 34, 207, 169, 0xFF213F4E);
        for (int i = 0; i < 12; i++) g.fill(15 + i * 16, 34, 16 + i * 16, 169, 0xFF274958);
        for (int i = 0; i < 8; i++) g.fill(12, 40 + i * 16, 207, 41 + i * 16, 0xFF274958);
        for (int i = 0; i < 8; i++) {
            int x = (int) (56 * camera.zoom() * Math.sqrt(1 - Math.pow(i / 8.0, 2)));
            g.fill(109 - x, 134 - i, 109 + x, 135 + i, 0x2412202F);
        }
        var appearance = new Appearance(draft.current(), view.paint(), draft.tires(), Math.round(camera.yaw()));
        if (!appearance.equals(last)) {
            last = appearance;
            preview = appearance.model().create();
        }
        TurntableRenderer.extract(g, preview, camera);
        label(g, t("preview"), 18, 40, PAPER);
        right(g, Component.literal(Math.round(camera.zoom() * 100) + "%"), 201, 40, MINT);
        label(g, t("drag"), 18, 155, MUTED);
    }

    private void drawGrid(GuiGraphicsExtractor g) {
        g.fill(218, 34, 448, 169, 0xFF0B1822);
        label(g, t("plan", draft.current().pieces().size()), 225, 39, PAPER);
        right(g, t("front"), 442, 39, GOLD);
        for (int x = 0; x < Shell.WIDTH; x++) {
            for (int z = 0; z < Shell.LENGTH; z++) {
                int u = GX + (Shell.LENGTH - 1 - z) * CELL;
                int v = GY + x * CELL;
                var forbidden = Shell.reserved(x, z, Math.max(0, layer));
                int color = forbidden == null ? 0xFF284653 : 0xFF242E3D;
                int index = pick(x, z);
                if (index >= 0) {
                    var p = draft.current().pieces().get(index);
                    color = draft.issues().containsKey(index) ? BAD : COLORS[p.part().ordinal()];
                }
                g.fill(u, v, u + CELL - 1, v + CELL - 1, color);
                g.fill(u + 5, v + 5, u + 8, v + 8, index >= 0 ? 0x9FFFFFFF : 0x50497785);
                if (index < 0 && forbidden != null) g.fill(u + 4, v + 6, u + 9, v + 7, MUTED);
                for (int i : draft.issues().keySet()) {
                    if (index != i && draft.current().pieces().get(i).covers(x, z)) {
                        g.fill(u + 9, v, u + 13, v + 4, BAD);
                        break;
                    }
                }
            }
        }
        if (grid()) {
            var p = cursor();
            int u = GX + (Shell.LENGTH - p.z() - p.length()) * CELL;
            int v = GY + p.x() * CELL;
            boolean fits = p.x() + p.width() <= Shell.WIDTH && p.z() + p.length() <= Shell.LENGTH
                    && p.top() <= Shell.LAYERS;
            g.enableScissor(GX - 1, GY - 1, GX + CELL * Shell.LENGTH + 1, GY + CELL * Shell.WIDTH + 1);
            g.outline(u - 1, v - 1, p.length() * CELL + 1, p.width() * CELL + 1, fits ? PAPER : BAD);
            g.disableScissor();
        }
    }

    private void drawPalette(GuiGraphicsExtractor g) {
        for (var kind : Part.values()) {
            int u = 12 + kind.ordinal() * 39;
            boolean over = inside(mx, my, u, 200, 37, 39);
            g.fill(u, 200, u + 37, 239, over ? 0xFF396471 : 0xFF213D4A);
            if (part == kind) g.outline(u, 200, 37, 39, MINT);
            g.fakeItem(Materials.stack(kind.key()), u + 10, 202);
            var name = t(kind.key());
            center(g, name, u + 18, 223, kind == part ? MINT : PAPER);
        }
    }

    private void drawBill(GuiGraphicsExtractor g) {
        g.fill(290, 200, 448, 239, 0xFF0C1C26);
        boolean free = minecraft.player != null && minecraft.player.isCreative();
        label(g, t(free ? "creative" : "bill"), 296, 204, MUTED);
        if (bill.isEmpty()) {
            label(g, t("same"), 296, 221, MINT);
            return;
        }
        int x = 295;
        for (var entry : bill.entrySet()) {
            int amount = entry.getValue();
            boolean missing = !free && minecraft.player != null && amount > Materials.available(
                    minecraft.player.getInventory(), entry.getKey());
            g.fakeItem(Materials.stack(entry.getKey()), x, 213);
            String value = (amount < 0 ? "+" : "-") + Math.abs(amount);
            int spacing = Math.min(26, 151 / bill.size());
            int color = missing ? BAD : amount > 0 ? GOLD : MINT;
            float ratio = Math.min(1f, (spacing - 1f) / font.width(value));
            g.pose().pushMatrix();
            g.pose().translate(x + 8, 229).scale(ratio);
            center(g, Component.literal(value), 0, 0, color);
            g.pose().popMatrix();
            x += spacing;
        }
    }

    private void drawControl(GuiGraphicsExtractor g, Control c, Workbench.Result status) {
        boolean save = c.key.equals("save");
        boolean enabled = !pending && switch (c.key) {
            case "undo" -> draft.canUndo();
            case "redo" -> draft.canRedo();
            case "save" -> status == Workbench.Result.OK;
            default -> true;
        };
        int color = !enabled ? 0xFF21323D : c.hit(mx, my) ? PAPER : save ? GOLD : 0xFF315365;
        g.fill(c.x, c.y, c.x + c.width, c.y + c.height, color);
        Component label = switch (c.key) {
            case "tires" -> t(draft.tires().item);
            case "less" -> Component.literal("-");
            case "more" -> Component.literal("+");
            case "layer" -> layer == -1 ? t("auto") : t("layer", layer + 1);
            case "rotate" -> Component.literal("R " + turn * 90 + "°");
            default -> t(c.key);
        };
        center(g, label, c.x + c.width / 2, c.y + (c.height - 8) / 2,
                !enabled ? 0xFF668493 : color == GOLD || color == PAPER ? DARK : PAPER);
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
