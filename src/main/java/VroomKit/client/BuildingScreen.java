package VroomKit.client;

import VroomKit.challenge.SiteEdit.Action;
import VroomKit.challenge.SiteParts.Group;
import VroomKit.challenge.Track.Part;
import VroomKit.workshop.Materials;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import static VroomKit.client.Building.*;

/** Secondary actions stay off the crosshair. Every bulk action shows its outstanding bill first. */
final class BuildingScreen extends PanelScreen {
    private enum Page { SUPPLY, REPLACE, SAVE }
    private record Cost(Part item, int have, int need) {
        int lack() { return Math.max(0, need - have); }
    }

    private final Building editor;
    private final List<Cost> costs = new ArrayList<>();
    private Page page;
    private Group group = Group.ALL;
    private EditBox name;
    private int level, count, missing;

    BuildingScreen(Building editor, boolean replace) {
        super(Component.literal(editor.view.title()));
        this.editor = editor;
        page = replace ? Page.REPLACE : Page.SUPPLY;
        if (editor.selected >= 0) level = editor.track.layer(editor.selected);
        if (editor.filter.group() == Group.LEVEL) level = editor.filter.level();
        group = editor.filter.group();
        if (group == Group.LEVEL && editor.selected < 0) group = Group.ALL;
    }

    private void home() {
        onClose();
        editor.finish(true);
    }

    private void submit(Action action, Part part, String title) {
        onClose();
        editor.send(action, part, title);
    }

    private void back() {
        if (page == Page.SAVE) {
            page = Page.SUPPLY;
            rebuildWidgets();
        } else onClose();
    }

    @Override protected void init() {
        size(448, 282);
        button("back", t(page == Page.SAVE ? "back" : "world"), left + 7, top + 5, 64, 19, false, this::back);
        button("home", Results.text("home"), right - 62, top + 5, 55, 19, false, this::home);
        if (page == Page.SAVE) {
            var base = editor.view.title();
            if (base.codePointCount(0, base.length()) > 38) base = base.substring(0, base.offsetByCodePoints(0, 38));
            name = field(left + 36, top + h / 2 - 12, w - 72, 48, t("copy", base).getString(), t("name"));
            button("confirm", t("write"), left + w / 2 - 75, bottom - 37, 150, 22, true, this::save);
            return;
        }
        if (page == Page.REPLACE) {
            replacements();
            return;
        }
        int cell = (w - 16) / 4;
        int n = 0;
        for (var mode : Group.values()) {
            String key = mode.name().toLowerCase(Locale.ROOT);
            var tab = button(key, t("group." + key, level + 1), left + 10 + cell * n++, top + 38,
                    cell - 4, 21, group == mode, () -> {
                        group = mode;
                        rebuildWidgets();
                    });
            tab.active = (mode != Group.LEVEL || editor.selected >= 0)
                    && (mode != Group.SCENERY || !editor.track.props().isEmpty());
        }
        bill();
        int third = (w - 16) / 3;
        button("undo", t("undo"), left + 10, bottom - 32, third - 4, 22, false,
                () -> submit(Action.UNDO, null, "")).active = editor.view.undo();
        button("save", t("save"), left + 10 + third, bottom - 32, third - 4, 22, false, () -> {
            page = Page.SAVE;
            rebuildWidgets();
        }).active = !editor.view.installed().empty();
        boolean ready = count > 0 && missing == 0;
        button("fill", count == 0 ? t("complete") : missing > 0 ? t("lack", missing) : t("fill", count),
                left + 10 + third * 2, bottom - 32, third - 4, 22, ready,
                () -> submit(Action.valueOf(group.name()), null, "")).active = ready;
    }

    private void bill() {
        costs.clear();
        var need = new EnumMap<Part, Integer>(Part.class);
        for (int i = 0; i < editor.track.size(); i++) {
            if (!editor.view.installed().has(i) && group.includes(editor.track, i, level)) {
                need.merge(editor.track.part(i), 1, Integer::sum);
            }
        }
        need.forEach((part, n) -> costs.add(new Cost(part, stock(part), n)));
        costs.sort(Comparator.comparingInt(Cost::lack).reversed());
        count = costs.stream().mapToInt(Cost::need).sum();
        missing = costs.stream().mapToInt(Cost::lack).sum();
    }

    private void save() {
        if (!name.getValue().isBlank()) submit(Action.SAVE, null, name.getValue());
    }

    private void replacements() {
        int at = editor.selected;
        int cell = (w - 16) / 2;
        var before = editor.track.part(at);
        count = 0;
        for (var item : Part.values()) {
            if (item == before || item.scenery() != before.scenery()) continue;
            try {
                editor.view.installed().set(editor.view.plan().track(), at, item);
            } catch (IllegalArgumentException unsupported) {
                continue;
            }
            int have = stock(item);
            int x = left + 10 + (count % 2) * cell, y = top + 88 + count / 2 * 31;
            button(item.item, t("swap_to", part(item), have), x, y, cell - 4, 25, false,
                    () -> submit(Action.REPLACE, item, "")).active = have > 0;
            count++;
        }
        button("remove", t("remove", part(before)), left + 12, bottom - 35, w - 24, 22, false,
                () -> submit(Action.REMOVE, null, ""));
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) { back(); return true; }
        if (page != Page.SAVE && DriveKeys.HANDBOOK.matches(event)) { home(); return true; }
        if (page != Page.SAVE && DriveKeys.CONNECT.matches(event)) { onClose(); return true; }
        return super.keyPressed(event);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        frame(g);
        int mid = left + w / 2;
        fit(g, title, mid, top + 14, w - 155, MINT);
        if (page == Page.SAVE) {
            fit(g, t("name"), mid, top + 53, w - 32, MINT);
            fit(g, t("preserve"), mid, top + h / 2 + 26, w - 36, WHITE);
            fit(g, t("source"), mid, top + h / 2 + 45, w - 36, GOLD);
        } else if (page == Page.REPLACE) {
            fit(g, editor.target(), mid, top + 47, w - 28, MINT);
            fit(g, t("swap_hint"), mid, top + 67, w - 28, WHITE);
            if (count == 0) fit(g, t("fixed"), mid, top + h / 2 + 12, w - 32, GOLD);
        } else {
            fit(g, t("bill"), mid, top + 73, w - 24, MINT);
            g.fill(left + 10, top + 84, right - 10, bottom - 60, WELL);
            if (costs.isEmpty()) fit(g, t("complete"), mid, top + h / 2, w - 30, MINT);
            int cols = costs.size() > 6 ? 2 : 1, cell = (w - 22) / cols;
            int step = Math.min(22, (h - 146) / 6);
            for (int i = 0; i < costs.size(); i++) {
                var cost = costs.get(i);
                int x = left + 15 + cell * (i / 6), y = top + 85 + step * (i % 6) + step / 2;
                if (step >= 17) g.item(Materials.stack(cost.item.item), x, y - 8);
                int indent = step >= 17 ? 19 : 0;
                int room = cell / 2 - indent - 2;
                var item = part(cost.item);
                fit(g, item, x + indent + Math.min(room, font.width(item)) / 2, y, room, WHITE);
                fit(g, Component.literal(cost.have + " / " + cost.need + " / " + cost.lack()),
                        x + cell * 3 / 4 - 4, y, cell / 2 - 8, cost.lack() == 0 ? MINT : BAD);
            }
            fit(g, t(editor.selected < 0 ? "select_level" : "big_hint"), mid, bottom - 47, w - 22, GREY);
        }
        super.extractRenderState(g);
    }
}
