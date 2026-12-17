package VroomKit.client;

import VroomKit.challenge.LocalWork;
import VroomKit.workshop.CarCard;
import VroomKit.workshop.CarCard.State;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Browsing, previewing and signing stay on the same car. A model never grants a driving key. */
final class GarageScreen extends PanelScreen {
    private static final List<String> PAINTS = List.of("amber", "cyan", "red", "mint", "cobalt", "ivory", "honey", "tangerine");
    private final CarCard view;
    private final String result;
    private final CarCard.Info car;
    private CarItemModel.Frame preview;
    private WorkshopCamera camera = WorkshopCamera.HOME;
    private String paint;
    private EditBox name, author, note;
    private boolean editing, error, dragging, sent;
    private int rail, x, area, modelTop, modelHeight;
    private int waiting;

    GarageScreen(CarCard view) {
        super(t("title"));
        var previous = net.minecraft.client.Minecraft.getInstance().gui.screen();
        result = previous instanceof RewardScreen receipt ? receipt.backCommand()
                : previous instanceof GarageScreen last ? last.result : null;
        this.view = view;
        car = view.car();
        if (car != null) look(car.paint());
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("vroomkit.garage." + key, args);
    }

    private void look(String id) {
        paint = id;
        preview = CarItemModel.workshop(car.body(), id, car.tuning(), WorkshopPlan.AUTO);
    }

    String vehicle() { return view.rows().get(view.index()).id(); }

    private void run(String command) {
        if (sent || waiting > 0 || minecraft.player == null) return;
        if (command.startsWith("select ") || command.startsWith("page ")) waiting = 40;
        else {
            sent = true;
            super.onClose();
        }
        minecraft.player.connection.sendCommand("vroomkit garage " + command);
    }

    private void child(String command) {
        if (sent || waiting > 0 || minecraft.player == null) return;
        waiting = 40;
        minecraft.player.connection.sendCommand("vroomkit garage " + command + " " + vehicle());
    }

    @Override public void tick() {
        super.tick();
        if (waiting > 0) waiting--;
    }

    /** A child entered from the garage requests a fresh card after saving or backing out. */
    static Runnable returnToCar(net.minecraft.client.Minecraft game) {
        if (!(game.gui.screen() instanceof GarageScreen parent) || parent.waiting == 0) return () -> {};
        var connection = game.getConnection();
        String id = parent.vehicle();
        return () -> {
            if (connection == null || game.getConnection() != connection) return;
            if (parent.result != null) game.gui.setScreen(parent);
            connection.sendCommand("vroomkit garage select " + id);
        };
    }

    @Override protected void init() {
        size(490, 304);
        rail = Math.clamp(w * 27 / 100, 89, 130);
        x = left + (view.total() > 1 ? rail + 18 : 10);
        area = right - 10 - x;
        modelTop = top + 60;
        modelHeight = Math.min(h - 159, area / 2);
        if (editing) {
            form();
            return;
        }
        if (result == null) homeButton();
        else {
            button("back", Results.text("back"), left + 8, top + 5, 55, 19, false, () -> navigate(result));
            button("home", Results.text("home"), left + 67, top + 5, 48, 19, false, this::home);
        }
        button("done", Component.literal("×"), right - 30, top + 5, 23, 19, false, this::onClose);
        int column = right - 35;
        if (view.creative()) button("new", t("new"), column -= 71, top + 5, 68, 19, false, () -> run("new"));
        if (view.archive()) button("archive", t("archive"), column - 70, top + 5, 66, 19, false, () -> run("blueprints"));
        if (car == null) return;
        if (view.total() > 1) {
            int rowHeight = (h - 68) / CarCard.PAGE;
            for (int i = 0; i < view.rows().size(); i++) addRenderableWidget(new Entry(i, rowHeight));
        }
        if (view.page() > 1) button("prev", Component.literal("<"), left + 8, bottom - 28, 22, 19, false,
                () -> run("page " + (view.page() - 1)));
        if (view.page() * CarCard.PAGE < view.total()) button("next", Component.literal(">"), left + rail - 14,
                bottom - 28, 22, 19, false, () -> run("page " + (view.page() + 1)));
        var state = car.state();
        if (state == State.DRIVING) {
            action(0, 1, "pack", () -> run("pack " + vehicle()));
            return;
        }
        boolean shelved = state == State.DISPLAYED || state == State.MISSING_DISPLAYED;
        int count = shelved ? 2 : 4;
        boolean kit = state == State.UNPAIRED || state == State.MISSING || state == State.MISSING_DISPLAYED;
        if (!shelved) {
            action(0, count, "workshop", () -> child("workshop"));
            action(1, count, "plate", () -> {
                editing = true;
                rebuildWidgets();
            });
        }
        action(count - 2, count, "shell", () -> child("shell"));
        if (kit) action(count - 1, count, state == State.UNPAIRED ? "pair" : "find", () -> run("kit " + vehicle()));
        else if (shelved) action(1, count, "take", () -> run("scene take " + vehicle()));
        else action(3, count, view.mode().scenes() ? "scene" : "display", () -> run("scene for " + vehicle()));
    }

    private void action(int i, int count, String key, Runnable run) {
        int unit = (area + 3) / count;
        button(key, t(key), x + unit * i, bottom - 32, unit - 3, 22, i == 0 && count == 4 || count < 4 && i == count - 1, run);
    }

    private final class Entry extends Choice {
        private final int index;
        Entry(int i, int unit) {
            super("row" + i, Component.literal(view.rows().get(i).name()), left + 8, top + 36 + i * unit, rail,
                    unit - 3, view.index() == i, () -> run("select " + view.rows().get(i).id()));
            index = i;
            active = !primary;
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            int mid = y + h / 2;
            g.fill(x, y, x + w, y + h, primary ? 0xFF1B504D : isHighlighted() ? HOVER : CARD);
            if (primary || isFocused()) g.fill(x, y, x + 3, y + h, primary ? MINT : GOLD);
            line(g, label, x + 8, mid - 10, w - 13, WHITE);
            line(g, Component.literal("#" + view.rows().get(index).code()), x + 8, mid + 2, w - 13, primary ? MINT : GREY);
        }
    }

    private void home() {
        if (editing && (!name.getValue().equals(view.rows().get(view.index()).name()) || !paint.equals(car.paint())
                || !author.getValue().equals(car.author()) || !note.getValue().equals(car.note()))) {
            confirmDiscard(this, () -> navigate(""));
        } else navigate("");
    }

    private void form() {
        button("home", Results.text("home"), left + 8, top + 5, 55, 19, false, this::home);
        int a = left + 13, full = w - 26;
        int nameWidth = view.creative() ? full - 95 : full;
        name = field(a, top + 53, nameWidth, 48, name == null ? view.rows().get(view.index()).name() : name.getValue(), t("name"));
        if (view.creative()) button("paint", t("color." + paint), a + nameWidth + 4, top + 53, 91, 19, false, () -> {
            look(PAINTS.get((PAINTS.indexOf(paint) + 1) % PAINTS.size()));
            rebuildWidgets();
        });
        author = field(a, top + 95, full, 32, author == null ? car.author() : author.getValue(), t("optional"));
        note = field(a, top + 137, full, 96, note == null ? car.note() : note.getValue(), t("optional"));
        button("cancel", t("cancel"), a, bottom - 33, 84, 22, false, this::cancel);
        button("apply", t("apply"), right - 115, bottom - 33, 102, 22, true, this::apply);
    }

    private void cancel() {
        editing = error = false;
        name = author = note = null;
        look(car.paint());
        rebuildWidgets();
    }

    private void apply() {
        if (sent) return;
        String label = name.getValue().strip(), alias = author.getValue().strip(), message = note.getValue().strip();
        try {
            LocalWork.printable(label, 24);
            LocalWork.printable(alias, 16);
            LocalWork.printable(message, 48);
            if (label.isEmpty()) throw new IllegalArgumentException();
        } catch (IllegalArgumentException invalid) {
            error = true;
            return;
        }
        sent = true;
        ClientPacketDistributor.sendToServer(new CarCard.Inscription(view.token(), label, alias, message, paint));
        if (result == null) super.onClose();
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.isEscape() && editing) {
            cancel();
            return true;
        }
        if (event.isEscape() && result != null) {
            navigate(result);
            return true;
        }
        if (!(getFocused() instanceof EditBox) && DriveKeys.HANDBOOK.matches(event)) {
            home();
            return true;
        }
        return super.keyPressed(event);
    }

    private boolean overCar(double mx, double my) {
        return car != null && !editing && mx >= x && mx < x + area && my >= modelTop && my < modelTop + modelHeight;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (event.isLeftMouse() && overCar(event.x(), event.y())) {
            dragging = true;
            if (twice) camera = WorkshopCamera.HOME;
            return true;
        }
        return super.mouseClicked(event, twice);
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) return super.mouseDragged(event, dx, dy);
        camera = camera.drag(dx, dy);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!dragging) return super.mouseReleased(event);
        dragging = false;
        return true;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        frame(g);
        if (editing) {
            line(g, t("plate"), left + 71, top + 10, w - 83, MINT);
            line(g, t("name"), left + 13, top + 40, w - 26, WHITE);
            line(g, t("author"), left + 13, top + 82, w - 26, WHITE);
            line(g, t("note"), left + 13, top + 124, w - 26, WHITE);
            fit(g, t(error ? "invalid" : "plate_hint"), left + w / 2, bottom - 51, w - 24, error ? BAD : GREY);
        } else {
            int offset = result == null ? 70 : 122;
            int available = w - offset - 40 - (view.creative() ? 71 : 0) - (view.archive() ? 71 : 0);
            fit(g, t("total", view.total()), left + offset + Math.min(available, font.width(t("total", view.total()))) / 2,
                    top + 14, available, MINT);
            if (car == null) {
                fit(g, t(view.creative() ? "empty" : "empty_readonly"), left + w / 2, top + h / 2 - 8, w - 32, WHITE);
                fit(g, t(view.mode().freePlay() ? "craft_hint" : "challenge_hint"), left + w / 2, top + h / 2 + 14, w - 32, GREY);
            } else {
                card(g);
            }
        }
        super.extractRenderState(g);
    }

    private void card(GuiGraphicsExtractor g) {
        if (view.total() > CarCard.PAGE) {
            fit(g, Component.literal(view.page() + " / " + Math.ceilDiv(view.total(), CarCard.PAGE)),
                    left + 8 + rail / 2, bottom - 19, rail - 46, GREY);
        }
        var state = t("status." + car.state().name().toLowerCase(Locale.ROOT));
        int stateWidth = Math.min(area / 3, font.width(state) + 12);
        var row = view.rows().get(view.index());
        int codeWidth = view.total() == 1 ? 65 : 0;
        if (codeWidth > 0) line(g, Component.literal("#" + row.code()), x + 2, top + 42, codeWidth, GREY);
        line(g, Component.literal(row.name()), x + 2 + codeWidth, top + 42, area - stateWidth - codeWidth - 8, WHITE);
        fit(g, state, x + area - stateWidth / 2, top + 46, stateWidth, MINT);
        g.fill(x, modelTop, right - 10, modelTop + modelHeight, WELL);
        TurntableRenderer.extract(g, preview, null, camera, x, modelTop, right - 10, modelTop + modelHeight);
        if (overCar(g.mouseX(), g.mouseY())) g.requestCursor(CursorTypes.RESIZE_ALL);
        if (g.mouseX() >= x && g.mouseX() < x + area && g.mouseY() > top + 32 && g.mouseY() < modelTop) {
            g.setTooltipForNextFrame(Component.literal(row.id()), g.mouseX(), g.mouseY());
        }
        int y = modelTop + modelHeight + 6;
        var source = t("series." + car.series());
        if (!car.source().isEmpty()) source = source.copy().append("  " + car.source());
        boolean unknown = car.series().equals("rebuilt") && car.source().isEmpty();
        var badge = t(unknown ? "unknown" : car.modified() ? "modified" : "original");
        int sw = Math.min(area / 3, font.width(badge) + 8);
        line(g, source, x + 1, y, area - sw - 3, GOLD);
        fit(g, badge, x + area - sw / 2, y + 4, sw, car.modified() ? GOLD : MINT);
        var spec = t("color." + car.paint()).copy().append(" · ").append(VroomKit.workshop.Appearance.summary(car.tuning()));
        line(g, spec, x + 1, y += 13, area - 2, GREY);
        if (!car.author().isEmpty()) line(g, t("by", car.author()), x + 1, y += 13, area - 2, MINT);
        if (!car.note().isEmpty()) line(g, Component.literal(car.note()), x + 1, y += 13, area - 2, WHITE);
        if (car.author().isEmpty() && car.note().isEmpty()) {
            var hint = switch (car.state()) {
                case BOXED -> !car.inHand() ? "kit_ready" : view.mode().scenes() ? "in_hand" : "in_hand_plain";
                case DISPLAYED -> "shelf_hint";
                case DRIVING -> "pack_hint";
                case UNPAIRED -> "pair_hint";
                case MISSING, MISSING_DISPLAYED -> "replace_hint";
            };
            fit(g, t(hint), x + area / 2, y + 21, area - 6, GREY);
        }
    }
}
