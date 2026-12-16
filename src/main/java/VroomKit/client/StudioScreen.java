package VroomKit.client;

import VroomKit.challenge.LocalWork;
import VroomKit.challenge.LocalWork.*;
import VroomKit.challenge.RouteDraft;
import VroomKit.challenge.SiteParts;
import VroomKit.challenge.Studio;
import VroomKit.challenge.Studio.*;
import VroomKit.challenge.Track.Part;
import VroomKit.client.RouteTools.Tool;
import VroomKit.challenge.WorkCodec;
import VroomKit.challenge.WorkFiles;
import VroomKit.workshop.Materials;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** One place to draw, inspect, rebuild and exchange designs. Closing never writes a draft. */
final class StudioScreen extends PanelScreen {
    private enum Page { LIST, DETAIL, EDIT, EXPORT }
    private record Cost(Component label, String quantity, int lack) {}

    private static final Map<Tab, Row> selected = new java.util.EnumMap<>(Tab.class);
    static void clearSelection() { selected.clear(); }

    private final Studio view;
    private final Runnable returnToCar;
    private final String returnToSource;
    private final LocalWork work;
    private final List<Cost> bill = new ArrayList<>();
    private Page page;
    private RouteDraft route, beforeEditing;
    private boolean detailRoadOnly, asking;
    private int detailScroll;
    private StudioMap map;
    private RouteTools tools = new RouteTools();
    private EditBox name, credit;
    private CarItemModel.Frame car;
    private WorkshopCamera camera = WorkshopCamera.HOME;
    private List<FormattedCharSequence> json;
    private int divider, info, span, turns, scroll, maxScroll;
    private boolean sent, drag, moved, raw, roadOnly, adding;
    private double startX, startY;
    private String error = "";

    StudioScreen(Studio view, Runnable returnToCar) {
        super(t("title"));
        this.view = view;
        this.returnToCar = returnToCar;
        var previous = Minecraft.getInstance().gui.screen();
        returnToSource = previous instanceof RewardScreen receipt ? receipt.backCommand()
                : previous instanceof ChallengeScreen course ? course.backCommand() : previous instanceof GuideScreen ? "" : null;
        work = view.document().isEmpty() ? null : LocalWork.read(view.document());
        page = work == null ? Page.LIST : view.mode() == Mode.SHELL ? Page.EDIT : Page.DETAIL;
        if (work != null) {
            if (work.design() instanceof Body body) {
                car = CarItemModel.workshop(body.shell(), body.paint(), body.tuning(), WorkshopPlan.AUTO);
            } else route = RouteDraft.of(work.design());
            if (view.addition() != null) {
                adding = true;
                turns = view.addition().turns();
            } else if (view.resume() != null) turns = view.resume().turns();
            if (view.resume() != null && view.resume().roadOnly()) layer(true);
            else {
                for (int i = 0; i < turns; i++) route = route.rotate();
                estimate(work.design());
            }
        }
    }

    private boolean partial() { return view.addition() != null && view.addition().partial() != null; }

    private void estimate(Design design) {
        bill.clear();
        if (view.mode() == Mode.SUBSTITUTE && !roadOnly) {
            for (var row : view.rows()) {
                var fallback = Materials.stack(row.caption()).getHoverName().getString();
                bill.add(new Cost(Component.literal(row.title()), "→ " + fallback, 0));
            }
        }
        if (adding && partial()) {
            var road = (Road) design;
            var remaining = view.addition().partial().remaining(road.track(), SiteParts.Group.ALL, 0);
            remaining.forEach((part, count) -> {
                int have = Building.stock(part);
                bill.add(new Cost(Building.part(part), have + " / " + count, Math.max(0, count - have)));
            });
            bill.sort(Comparator.comparingInt(Cost::lack).reversed());
            return;
        }
        var costs = design.bill();
        Map<String, Integer> installed = adding ? ((Road) design).roadOnly().bill() : Map.of();
        costs.keySet().stream().filter(k -> !installed.containsKey(k))
                .sorted(Comparator.comparing((String k) -> !k.equals(Part.STRAIGHT.item))
                        .thenComparing(k -> !view.missing().containsKey(k)).thenComparing(k -> k))
                .forEach(k -> {
                    int count = costs.get(k);
                    int have = Materials.available(Minecraft.getInstance().player.getInventory(), k);
                    String amount = count <= 0 ? "+" + -count : design instanceof Road ? have + " / " + count : "×" + count;
                    bill.add(new Cost(k.equals("planks") ? t("wood") : Materials.stack(k).getHoverName(),
                            amount, view.missing().getOrDefault(k, 0)));
                });
    }

    private void layer(boolean isolated) {
        roadOnly = isolated;
        var road = (Road) work.design();
        if (isolated) road = road.roadOnly();
        route = RouteDraft.of(road);
        for (int i = 0; i < turns; i++) route = route.rotate();
        estimate(road);
        scroll = maxScroll = 0;
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("vroomkit.studio." + key, args);
    }

    private static String id(Enum<?> type) { return type.name().toLowerCase(Locale.ROOT); }

    static void drop(List<Path> files) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        try {
            if (files.size() != 1) throw new IOException();
            var incoming = WorkFiles.preview(files.getFirst());
            ClientPacketDistributor.sendToServer(new Request(Studio.DROP, Action.DROP, 0, incoming.document()));
        } catch (WorkCodec.Invalid bad) {
            player.sendSystemMessage(t("reject." + id(bad.issue)));
        } catch (IllegalArgumentException | IOException bad) {
            player.sendSystemMessage(t("io"));
        }
    }

    @Override public void onFilesDrop(List<Path> files) {
        if (page == Page.EDIT || page == Page.EXPORT) {
            error = "editing";
            return;
        }
        onClose();
        drop(files);
    }

    private void submit(Action action, int index, String doc) {
        if (sent || minecraft.getConnection() == null) return;
        sent = true;
        if (action == Action.PLAN || action == Action.BUILD && work.design() instanceof Road) SiteInput.await();
        ClientPacketDistributor.sendToServer(new Request(view.token(), action, index, doc));
        if (action != Action.CLOSE) super.onClose();
    }

    private void send(Action action) { submit(action, 0, ""); }
    private void list(Tab tab, int page) { submit(Action.valueOf(tab.name()), page, ""); }
    @Override public void removed() { if (!asking) send(Action.CLOSE); }

    private void home() {
        boolean dirty = page == Page.EDIT && (!java.util.Objects.equals(beforeEditing, route)
                || !name.getValue().equals(work == null ? "" : work.title())
                || !credit.getValue().equals(view.revisable() ? work.credit() : ""));
        if (!dirty) navigate("");
        else {
            // The same editing ticket must survive a cancelled prompt.
            asking = true;
            confirmDiscard(this, () -> navigate(""));
            asking = false;
        }
    }

    private void change(Page next) {
        if (next == Page.EDIT || next == Page.EXPORT) {
            detailRoadOnly = roadOnly;
            detailScroll = scroll;
            if (roadOnly) layer(false);
            beforeEditing = route;
        }
        page = next;
        tools = new RouteTools();
        raw = false;
        name = credit = null;
        maxScroll = 0;
        scroll = next == Page.DETAIL ? detailScroll : 0;
        error = "";
        drag = false;
        rebuildWidgets();
    }

    private void back() {
        if (view.mode() == Mode.SHELL) {
            onClose();
            returnToCar.run();
        } else if (page == Page.LIST) onClose();
        else if (page == Page.DETAIL && returnToSource != null) navigate(returnToSource);
        else if (page == Page.DETAIL) list(view.tab(), view.page());
        else if (work == null) {
            route = null;
            change(Page.LIST);
        } else {
            if (work.design() instanceof Road) layer(detailRoadOnly);
            else if (car == null) {
                route = RouteDraft.of(work.design());
                for (int i = 0; i < turns; i++) route = route.rotate();
            }
            change(Page.DETAIL);
        }
    }

    @Override protected void init() {
        size(476, 298);
        divider = left + w / 2;
        info = divider + 8;
        span = right - info - 11;
        map = route == null ? null : StudioMap.fit(route, left + 10, top + 37, divider - left - 12, h - 112);
        if (page == Page.LIST) {
            tabs();
            return;
        }
        boolean fromHome = page == Page.DETAIL && "".equals(returnToSource);
        button("back", fromHome ? Results.text("home") : t("back"), left + 6, top + 5, 47, 19, false, this::back);
        if (!fromHome) button("home", Results.text("home"), page == Page.EDIT ? left + 57 : right - 63,
                top + 5, 55, 19, false, this::home);
        if (page == Page.EXPORT) {
            json = font.split(Component.literal(view.document()), w - 37);
            footer(0, 2, raw ? "summary" : "source", () -> {
                raw = !raw;
                scroll = maxScroll = 0;
                rebuildWidgets();
            });
            footer(1, 2, "write", () -> submit(Action.EXPORT, turns | (detailRoadOnly ? Studio.ROAD_ONLY : 0), ""));
            return;
        }
        if (page == Page.DETAIL && view.addition() != null) {
            button("bill", t(adding ? "all_parts" : partial() ? "remaining_bill" : "extra_parts"), left + 10, bottom - 72,
                    divider - left - 12, 19, false, () -> {
                        adding = !adding;
                        estimate(work.design());
                        scroll = maxScroll = 0;
                        rebuildWidgets();
                    });
        } else if (route != null) {
            int area = divider - left - 12;
            boolean canFilter = page == Page.DETAIL && view.mode() != Mode.CONFLICT
                    && work.design() instanceof Road road && road.hasScenery();
            if (canFilter) {
                button("layer", t(roadOnly ? "show_full" : "show_road"), left + 10 + area / 2, bottom - 72,
                        area - area / 2, 19, roadOnly, () -> {
                            layer(!roadOnly);
                            rebuildWidgets();
                        });
            }
            button("rotate", t(canFilter ? "short_turn" : "rotate"), left + 10, bottom - 72,
                    canFilter ? area / 2 - 3 : area, 19, false, this::rotate);
        }
        if (page == Page.EDIT) {
            fields();
            return;
        }
        switch (view.mode()) {
            case DETAIL -> {
                boolean ready = !(adding && partial()) && bill.stream().noneMatch(c -> c.lack() > 0) && !view.full();
                boolean pieces = work.design() instanceof Road && (!adding || view.addition().editable());
                int count = 2 + (pieces ? 1 : 0) + (ready ? 1 : 0);
                footer(0, count, view.revisable() ? "edit" : "fork", () -> change(Page.EDIT));
                footer(1, count, "export", () -> change(Page.EXPORT));
                if (pieces) footer(2, count, adding ? "continue" : "pieces",
                        () -> submit(Action.PLAN, adding ? -1 : turns | (roadOnly ? Studio.ROAD_ONLY : 0), ""));
                if (ready && adding) footer(count - 1, count, "attach", () -> send(Action.ATTACH));
                else if (ready) footer(count - 1, count, roadOnly ? "build_road" : car == null ? "build" : "make",
                        () -> submit(Action.BUILD, turns | (roadOnly ? Studio.ROAD_ONLY : 0), ""));
            }
            case IMPORT, SUBSTITUTE -> footer(0, 1,
                    roadOnly ? "take_road" : view.mode() == Mode.SUBSTITUTE ? "replace" : "accept",
                    () -> submit(Action.ACCEPT, turns | (roadOnly ? Studio.ROAD_ONLY : 0), ""));
            case CONFLICT -> footer(0, 1, "fork", () -> change(Page.EDIT));
            default -> throw new IllegalStateException();
        }
    }

    private void footer(int index, int count, String key, Runnable run) {
        int unit = Math.min(137, (w - 16) / count);
        button(key, t(key), right - 6 - (count - index) * unit, bottom - 30, unit - 4, 21, index == count - 1, run);
    }

    private void tabs() {
        homeButton();
        button("done", Component.literal("×"), right - 30, top + 5, 22, 20, false, this::onClose);
        int step = (w - 100) / 3;
        for (var tab : Tab.values()) {
            var button = button(id(tab), t(id(tab)), left + 68 + step * tab.ordinal(), top + 5, step - 3, 20,
                    view.tab() == tab, () -> list(tab, 0));
            button.active = view.tab() != tab;
        }
        int unit = (h - 88) / Studio.PAGE;
        for (int i = 0; i < view.rows().size(); i++) addRenderableWidget(new Entry(i, unit));
        if (view.page() > 0) button("prev", Component.literal("<"), left + 10, bottom - 30, 26, 21, false,
                () -> list(view.tab(), view.page() - 1));
        if (view.page() + 1 < view.pages()) button("next", Component.literal(">"), left + 91, bottom - 30, 26, 21, false,
                () -> list(view.tab(), view.page() + 1));
        if (view.tab() == Tab.SHELF) footer(0, 1, "new", () -> {
            route = RouteDraft.start(false);
            change(Page.EDIT);
        });
    }

    private final class Entry extends Choice {
        final Row row;
        Entry(int i, int unit) {
            super("row" + i, Component.literal(view.rows().get(i).title()), left + 10, top + 35 + i * unit, w - 20,
                    unit - 3, false, () -> {
                        selected.put(view.tab(), view.rows().get(i));
                        submit(Action.PICK, i, "");
                    });
            row = view.rows().get(i);
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            int x = getX(), y = getY(), width = getWidth(), h = getHeight();
            int mid = y + h / 2;
            g.fill(x, y, x + width, y + h, isHighlighted() ? HOVER : CARD);
            boolean chosen = row.equals(selected.get(view.tab()));
            if (chosen) g.outline(x, y, width, h, MINT);
            g.fill(x, y, x + 3, y + h, isHighlighted() || chosen ? GOLD : MINT);
            int suffix = row.caption().isEmpty() ? 0 : Math.min(125, width / 3);
            var title = row.title().isEmpty() ? Component.translatable("item.vroomkit.span") : Component.literal(row.title());
            fit(g, t(row.kind()), x + 37, mid, 59, MINT);
            line(g, title, x + 73, mid - 4, width - suffix - 82, WHITE);
            if (suffix != 0) fit(g, Component.literal(row.caption()), x + width - suffix / 2 - 5, mid, suffix - 4, GREY);
        }
    }

    private void fields() {
        String label = name != null ? name.getValue() : work == null ? "" : work.title();
        String alias = credit != null ? credit.getValue() : view.revisable() ? work.credit() : "";
        int split = tools.tool() == Tool.ROAD ? span : span / 2 - 3;
        name = field(info, top + 50, split, 96, label, t("name"));
        credit = field(info + span - split, top + (split == span ? 86 : 50), split, 80, alias, t("anonymous"));
        if (work == null && route.path().size() == 1) {
            button("kind", t(route.markers() ? "to_road" : "to_pins"), info, top + 111, span, 18, false, () -> {
                route = RouteDraft.start(!route.markers());
                rebuildWidgets();
            });
        }
        if (canBuild()) {
            int width = span / Tool.values().length;
            for (var tool : Tool.values()) {
                var key = "tool." + id(tool);
                button(key, t(key), info + width * tool.ordinal(), top + 5, width - 2, 19, tools.tool() == tool, () -> {
                    tools.select(tool);
                    error = "";
                    rebuildWidgets();
                }).active = tool != tools.tool();
            }
            if (tools.tool() == Tool.SCENERY) palette();
        }
        if (route != null && route.markers()) {
            button("goal", t(route.stop() ? "stop" : "pass"), info, bottom - 72, span, 19, false, () -> {
                route = tools.change(route, new RouteDraft(route.path(), true, !route.stop()));
                rebuildWidgets();
            });
        }
        var action = work == null || view.mode() == Mode.SHELL ? Action.CREATE
                : view.revisable() ? Action.REVISE : Action.FORK;
        if (view.revisable()) footer(0, 2, "copy", () -> save(Action.FORK));
        footer(view.revisable() ? 1 : 0, view.revisable() ? 2 : 1, action == Action.REVISE ? "revise" : "save", () -> save(action));
    }

    private boolean canBuild() {
        return route != null && !route.markers() && route.path().size() > 1;
    }

    private void palette() {
        int unit = span / RouteTools.PALETTE.size();
        int offset = info + (span - unit * RouteTools.PALETTE.size()) / 2;
        for (int i = 0; i < RouteTools.PALETTE.size(); i++) {
            var part = RouteTools.PALETTE.get(i);
            var stack = Materials.stack(part.item);
            addRenderableWidget(new Choice("part." + part.item, stack.getHoverName(), offset + i * unit,
                    top + 74, unit - 1, 22, false, () -> {
                tools.material(part);
                error = "";
            }) {
                @Override protected void extractContents(GuiGraphicsExtractor g) {
                    int x = getX(), y = getY();
                    g.fill(x, y, x + getWidth(), y + 22, isHighlighted() ? HOVER : CARD);
                    if (tools.material() == part) g.outline(x, y, getWidth(), 22, MINT);
                    g.fakeItem(stack, x + getWidth() / 2 - 8, y + 3);
                    if (isHovered()) g.setTooltipForNextFrame(label, g.mouseX(), g.mouseY());
                }
            });
        }
    }

    private void save(Action action) {
        if (route != null && route.path().size() == 1) {
            error = "short";
            return;
        }
        try {
            var design = route == null ? work.design() : route.design();
            var draft = new LocalWork(Key.fresh(), name.getValue().strip(), credit.getValue().strip(), null, design);
            submit(action, 0, draft.json());
        } catch (IllegalArgumentException bad) {
            error = "reject.identity";
        }
    }

    private void rotate() {
        if (route == null || page == Page.DETAIL && view.addition() != null) return;
        if (page == Page.DETAIL) turns = (turns + 1) & 3;
        route = page == Page.EDIT ? tools.change(route, route.rotate()) : route.rotate();
        refit();
    }

    private void refit() {
        error = "";
        map = StudioMap.fit(route, map.left(), map.top(), map.w(), map.h());
    }

    private void drawAt(double x, double y, boolean remove) {
        try {
            boolean single = route.path().size() == 1;
            var next = tools.click(route, map.column(x), map.row(y), remove);
            error = "";
            if (next.equals(route)) return;
            route = next;
            if (single != (route.path().size() == 1)) rebuildWidgets();
            else if (route.path().stream().anyMatch(p -> !map.inside(map.x(p.x()), map.y(p.z())))) refit();
        } catch (IllegalArgumentException invalid) {
            error = switch (tools.tool()) {
                case ROAD -> route.layers() == null ? "invalid" : "invalid_layer";
                case BRIDGE -> remove ? "occupied_bridge" : "invalid_bridge";
                case SCENERY -> remove ? "support" : "invalid_decor";
            };
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (page == Page.DETAIL || page == Page.EDIT) {
            boolean panel = event.x() >= left + 10 && event.x() < divider - 2
                    && event.y() >= top + 37 && event.y() < bottom - (map == null ? 53 : 75);
            if (panel) {
                clearFocus();
                if (event.isRightMouse() && map != null && page == Page.EDIT) {
                    drawAt(event.x(), event.y(), true);
                } else if (event.isLeftMouse()) {
                    if (twice && car != null) camera = WorkshopCamera.HOME;
                    drag = true;
                    moved = false;
                    startX = event.x();
                    startY = event.y();
                }
                return true;
            }
        }
        return super.mouseClicked(event, twice);
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!drag) return super.mouseDragged(event, dx, dy);
        if (!moved && Math.hypot(event.x() - startX, event.y() - startY) <= 2) return true;
        moved = true;
        if (car != null) camera = camera.drag(dx, dy);
        else map = map.pan(dx, dy);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!drag) return super.mouseReleased(event);
        drag = false;
        if (!moved && map != null && page == Page.EDIT && map.inside(event.x(), event.y())) drawAt(startX, startY, false);
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (map != null && page != Page.EXPORT && map.inside(x, y)) {
            int i = route.index(map.column(x), map.row(y));
            if (page == Page.EDIT && route.markers() && i > 0) {
                try {
                    route = tools.change(route, route.elevation(i, dy > 0 ? 1 : -1));
                    error = "";
                } catch (IllegalArgumentException bad) {
                    error = "invalid";
                }
            } else map = map.zoom(x, y, dy);
            return true;
        }
        if (maxScroll > 0) {
            scroll = Math.clamp(scroll - (int) Math.signum(dy) * (page == Page.EXPORT ? 3 : 1), 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (!(getFocused() instanceof EditBox) && DriveKeys.HANDBOOK.matches(event)) {
            home();
            return true;
        }
        if (event.isEscape() && page != Page.LIST) {
            if (page == Page.EDIT && tools.cancel()) {
                error = "";
                return true;
            }
            back();
            return true;
        }
        if (!(getFocused() instanceof EditBox) && map != null && page != Page.EXPORT) {
            if (page == Page.EDIT && event.hasControlDown()
                    && (event.key() == InputConstants.KEY_Z || event.key() == InputConstants.KEY_Y)) {
                route = tools.history(route, event.key() == InputConstants.KEY_Y || event.hasShiftDown());
                error = "";
                rebuildWidgets();
                return true;
            }
            if (event.key() == InputConstants.KEY_R) {
                if (!event.repeat()) rotate();
                return true;
            }
            if (event.key() == InputConstants.KEY_HOME) {
                refit();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        frame(g);
        if (page == Page.LIST) {
            if (view.rows().isEmpty()) fit(g, t("empty." + id(view.tab())), left + w / 2, top + h / 2 - 9, w - 42, WHITE);
            if (view.pages() > 1) fit(g, Component.literal((view.page() + 1) + " / " + view.pages()),
                    left + 64, bottom - 20, 49, GREY);
            var refund = view.refund();
            if (refund != null && error.isEmpty() && view.notice().isEmpty()) {
                var title = refund.title().isEmpty() ? Component.translatable("item.vroomkit.span")
                        : Component.literal(refund.title());
                fit(g, t("refund", title, refund.origin().toShortString(), refund.count()), divider,
                        bottom - 42, w - 22, MINT);
            } else status(g, t("hint." + id(view.tab())));
        } else {
            var heading = switch (page) {
                case EXPORT -> t("preview");
                case EDIT -> t(car != null ? "car_shell" : route.markers() ? "route_markers"
                        : route.layers() == null ? "flat_route" : "scene_route");
                default -> Component.literal(work.title());
            };
            if (page == Page.EDIT) fit(g, heading, (left + 117 + (canBuild() ? divider : right)) / 2,
                    top + 14, (canBuild() ? w / 2 : w) - 120, WHITE);
            else line(g, heading, left + 63, top + 10, w - 132, WHITE);
            if (page == Page.EXPORT) export(g);
            else {
                preview(g);
                if (page == Page.EDIT) editor(g);
                else detail(g);
            }
        }
        super.extractRenderState(g);
    }

    private void status(GuiGraphicsExtractor g, Component hint) {
        if (!error.isEmpty()) fit(g, t(error), divider, bottom - 42, w - 22, BAD);
        else if (!view.notice().isEmpty() && (page == Page.DETAIL || page == Page.LIST)) {
            boolean ok = switch (view.notice()) {
                case "same", "saved", "imported", "road_imported", "written" -> true;
                default -> false;
            };
            fit(g, t(view.notice()), divider, bottom - 42, w - 22, ok ? MINT : BAD);
        } else fit(g, hint, divider, bottom - 42, w - 22, GREY);
    }

    private void preview(GuiGraphicsExtractor g) {
        if (car != null) {
            int size = Math.min(divider - left - 12, h - 90);
            int y = top + 37 + (h - 90 - size) / 2;
            g.fill(left + 10, top + 37, divider - 2, bottom - 53, WELL);
            TurntableRenderer.extract(g, car, null, camera, left + 10, y, divider - 2, y + size);
        } else {
            map.draw(g, font, route, page == Page.EDIT ? tools : null);
            if (map.inside(g.mouseX(), g.mouseY())) {
                g.requestCursor(page == Page.EDIT && !drag ? CursorTypes.CROSSHAIR : CursorTypes.RESIZE_ALL);
            }
        }
    }

    private void editor(GuiGraphicsExtractor g) {
        line(g, t("name"), info, top + 37, name.getWidth(), GREY);
        line(g, t("alias"), credit.getX(), credit.getY() - 12, credit.getWidth(), GREY);
        int center = info + span / 2;
        boolean over = map != null && map.inside(g.mouseX(), g.mouseY());
        int x = over ? map.column(g.mouseX()) : 0, z = over ? map.row(g.mouseY()) : 0;
        if (tools.tool() != Tool.ROAD) {
            boolean bridge = tools.tool() == Tool.BRIDGE;
            if (!over && !bridge && !route.props().isEmpty()) {
                var last = route.props().getLast();
                x = last.x();
                z = last.z();
            }
            var example = over ? tools.preview(route, x, z) : null;
            int chart = top + (bridge ? 92 : 101);
            if (bottom - chart >= 112) {
                RouteSection.of(route, example, bridge, x, z).draw(g, font, info, chart, span, bottom - chart - 84, over);
            }
        }
        if (tools.tool() == Tool.SCENERY) {
            var part = tools.material();
            var selected = Materials.stack(part.item).getHoverName();
            var topPiece = over ? route.top(x, z) : null;
            boolean blocked = over && tools.preview(route, x, z) == null;
            var next = !over ? t("slice", selected) : blocked ? t("no_fit", selected)
                    : t("height", selected, route.base(x, z, part));
            fit(g, next, center, bottom - 75, span, blocked ? BAD : MINT);
            if (topPiece != null) {
                var old = Materials.stack(topPiece.part().item).getHoverName();
                fit(g, t("remove", old, topPiece.y()), center, bottom - 62, span, GOLD);
            } else fit(g, t("layers", route.path().size(), route.props().size()), center, bottom - 62, span, GREY);
        } else if (tools.tool() == Tool.BRIDGE) {
            fit(g, t("profile"), center, top + 81, span, MINT);
            fit(g, t("approach"), center, bottom - 62, span, GREY);
        } else if (work != null || route.path().size() != 1) {
            var caption = car != null ? t("private") : route.props().isEmpty() ? t("count", route.path().size())
                    : t("layers", route.path().size(), route.props().size());
            fit(g, caption, center, top + 121, span, MINT);
            if (route != null && h >= 266) fit(g, t("pan"), center, top + 143, span, GREY);
            if (canBuild()) fit(g, t("undo"), center, bottom - 62, span, GREY);
        }
        String hint = tools.tool() == Tool.SCENERY ? "decor_help"
                : tools.tool() == Tool.BRIDGE ? tools.start() < 0 ? "bridge_help" : "bridge_end"
                : car != null ? "anonymous_help" : route.markers() ? "pins_help" : "road_help";
        status(g, t(hint));
    }

    private void detail(GuiGraphicsExtractor g) {
        var parent = work.parent();
        int y = top + 39;
        String spec = adding ? partial() ? "outstanding" : "scenery_layer" : roadOnly ? "track_layer" : work.design().kind();
        if (car == null) {
            line(g, t("direction", t(spec), turns * 90), info, y, span, MINT);
        } else {
            var body = (Body) work.design();
            line(g, VroomKit.workshop.Appearance.summary(body.tuning()), info, y, span, MINT);
        }
        line(g, t("by", work.credit().isEmpty() ? t("anonymous") : work.credit()), info, y += 14, span, WHITE);
        line(g, Component.literal(work.key().code() + "  r" + work.key().revision()), info, y += 13, span, GREY);
        if (g.mouseX() >= info && g.mouseX() < info + span && g.mouseY() >= y && g.mouseY() <= y + 9) {
            g.setTooltipForNextFrame(Component.literal(work.key().workId()), g.mouseX(), g.mouseY());
        }
        if (parent != null) {
            line(g, t(view.unverified() ? "unverified" : "parent", parent.key().code(), parent.key().revision(),
                    parent.credit().isEmpty() ? t("anonymous") : parent.credit()), info, y += 13, span, GOLD);
        }
        g.fill(info, y + 13, right - 11, y + 14, CARD);
        y += 20;
        int total = bill.stream().mapToInt(Cost::lack).sum();
        boolean missing = view.full() || total != 0;
        if (bill.isEmpty()) {
            line(g, t(((Pins) work.design()).stop() ? "stop" : "pass"), info, y, span, WHITE);
            line(g, t("virtual"), info, y + 14, span, MINT);
        } else {
            int room = Math.max(1, (bottom - 53 - y - 14) / 13);
            maxScroll = Math.max(0, bill.size() - room);
            var note = view.full() ? t("full") : total > 0 ? t("shortage", total) : t("cost");
            if (work.design() instanceof Road) note = t("stock", note);
            if (maxScroll > 0) note = note.copy().append("  " + (scroll + 1) + "–" + Math.min(scroll + room, bill.size())
                    + "/" + bill.size() + " ↕");
            fit(g, note, info + Math.min(span, font.width(note)) / 2, y + 4, span, missing ? BAD : MINT);
            for (int i = scroll; i < Math.min(scroll + room, bill.size()); i++) {
                var cost = bill.get(i);
                y += 13;
                var count = Component.literal(cost.quantity());
                if (cost.lack() > 0) count.append("  ").append(t("need", cost.lack()));
                int wide = font.width(count);
                int color = cost.lack() > 0 ? BAD : cost.quantity().startsWith("→") ? GOLD
                        : cost.quantity().startsWith("+") ? MINT : WHITE;
                line(g, cost.label(), info, y, span - wide - 3, color);
                line(g, count, right - 11 - wide, y, wide, color);
            }
        }
        if (partial()) {
            var addition = view.addition();
            fit(g, t(adding ? "in_progress" : "new_site", addition.anchor().toShortString(),
                    addition.partial().pieces().size(), ((Road) work.design()).track().size()),
                    divider, bottom - 42, w - 22, MINT);
        } else if (view.addition() != null && (view.notice().isEmpty() || view.notice().equals("same")
                || view.notice().equals("imported"))) {
            fit(g, t(adding ? "road_here" : "whole_bill", view.addition().anchor().toShortString()),
                    divider, bottom - 42, w - 22, MINT);
        } else if (view.mode() == Mode.SUBSTITUTE && !roadOnly) {
            fit(g, t("substitutes"), divider, bottom - 42, w - 22, GOLD);
        } else if (roadOnly) {
            fit(g, t(view.mode() == Mode.DETAIL ? "partial_build" : "partial_copy"), divider, bottom - 42, w - 22, MINT);
        } else if (view.mode() == Mode.DETAIL && work.design() instanceof Road road
                && road.track().bill().containsKey(Part.STRAIGHT) && error.isEmpty()
                && java.util.Set.of("", "saved", "same", "imported", "road_imported").contains(view.notice())) {
            int have = Building.stock(Part.STRAIGHT);
            fit(g, t(have == 0 ? "first_missing" : "first_ready", have), divider, bottom - 42, w - 22, MINT);
        } else status(g, t(view.mode() == Mode.IMPORT ? "no_charge" : car != null ? "cost_note" : "map_help"));
    }

    private void export(GuiGraphicsExtractor g) {
        if (!raw) {
            int x = left + 16, width = w - 32, y = top + 42;
            var parent = work.parent();
            int count = switch (work.design()) {
                case Body body -> body.shell().pieces().size();
                case Road road -> road.track().tiles().size() + road.track().props().size();
                case Pins pins -> pins.points().size();
            };
            line(g, Component.literal(work.title()), x, y, width, WHITE);
            line(g, t("by", work.credit().isEmpty() ? t("anonymous") : work.credit()), x, y += 16, width, MINT);
            line(g, t("metadata", t(work.design().kind()), count, work.key().code(), work.key().revision()),
                    x, y += 16, width, GREY);
            if (parent != null) {
                line(g, t(view.unverified() ? "unverified" : "parent", parent.key().code(), parent.key().revision(),
                        parent.credit().isEmpty() ? t("anonymous") : parent.credit()), x, y += 16, width, GOLD);
            }
            g.fill(left + 10, y + 17, right - 10, bottom - 54, WELL);
            line(g, t("includes." + work.design().kind()), x, y + 24, width, WHITE);
            line(g, t("excluded"), x, y + 40, width, GREY);
            line(g, Component.literal(WorkFiles.FOLDER + "/" + WorkFiles.name(work)), x, bottom - 70, width, MINT);
            status(g, t("privacy"));
            return;
        }
        line(g, Component.literal(WorkFiles.FOLDER + "/" + WorkFiles.name(work)), left + 11, top + 39, w - 22, MINT);
        line(g, t("by", work.credit().isEmpty() ? t("anonymous") : work.credit()), left + 11, top + 54, w - 22, WHITE);
        g.fill(left + 10, top + 70, right - 10, bottom - 54, WELL);
        int visible = (h - 133) / 11;
        maxScroll = Math.max(0, json.size() - visible);
        scroll = Math.min(scroll, maxScroll);
        for (int i = scroll; i < Math.min(scroll + visible, json.size()); i++) {
            g.text(font, json.get(i), left + 15, top + 75 + (i - scroll) * 11, GREY, false);
        }
        if (maxScroll > 0) {
            int y = top + 72 + scroll * (h - 148) / maxScroll;
            g.fill(right - 14, y, right - 12, y + 20, MINT);
        }
        status(g, t("privacy"));
    }
}
