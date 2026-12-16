package VroomKit.client;

import VroomKit.challenge.CourseBook.Problem;
import VroomKit.challenge.SiteAim;
import VroomKit.challenge.SiteEdit;
import VroomKit.challenge.SiteEdit.Action;
import VroomKit.challenge.SiteEdit.Note;
import VroomKit.challenge.SiteEdit.Request;
import VroomKit.challenge.Track;
import VroomKit.challenge.Track.Part;
import VroomKit.workshop.Materials;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import static VroomKit.client.DriveKeys.*;
import static VroomKit.client.PanelScreen.*;

/** In-world input and HUD. Selection is local, while every change waits for a new server receipt. */
final class Building {
    private static Building editor;
    SiteEdit view;
    SiteAim filter = SiteAim.ALL;
    Track track;
    ToyMesh mesh, selection;
    int selected = -1;
    private int age;
    private boolean busy, attacking, using, leaving, home;
    private List<SiteAim> filters;

    static boolean active() { return editor != null; }
    static Building current() { return editor; }
    static void clear() { editor = null; }

    static Component t(String key, Object... args) {
        return Component.translatable("vroomkit.edit." + key, args);
    }

    static Component part(Part part) { return Materials.stack(part.item).getHoverName(); }
    static int stock(Part part) { return Materials.available(Minecraft.getInstance().player.getInventory(), part.item); }

    static void receive(SiteEdit next) {
        var game = Minecraft.getInstance();
        if (game.player == null || game.level == null) return;
        if (next.plan() == null) {
            if (!active() || !editor.view.site().equals(next.site())) return;
            boolean home = editor.home;
            boolean empty = editor.view.installed().empty();
            clear();
            if (game.gui.screen() instanceof BuildingScreen) game.gui.setScreen(null);
            if (home) game.player.connection.sendCommand("vroomkit");
            else game.player.sendOverlayMessage(t(next.note() == Note.EXPIRED ? "expired" : empty ? "empty" : "finished"));
            return;
        }
        if (next.note() == Note.OPEN || next.note() == Note.OPEN_ROAD || next.note() == Note.RESUMED) {
            editor = new Building();
            if (next.note() == Note.OPEN_ROAD) editor.filter = SiteAim.ROAD;
        } else if (!active() || !next.site().equals(editor.view.site())) return;
        editor.update(next);
    }

    private void update(SiteEdit next) {
        view = next;
        age = 0;
        busy = false;
        if (leaving) {
            send(Action.EXIT, null, "");
            return;
        }
        track = next.installed().resolve(next.plan().track());
        filters = SiteAim.filters(track);
        if (!filters.contains(filter)) filter = SiteAim.ALL;
        rebuild();
    }

    private void rebuild() {
        mesh = PlanMesh.draw(track, view.installed(), filter);
        selected = -1;
        selection = null;
        pick();
    }

    private void pick() {
        int at = filter.pick(Minecraft.getInstance().player, view.plan().origin(), track);
        if (at != selected) {
            selected = at;
            selection = at < 0 ? null : PlanMesh.selection(track, at, view.installed().has(at));
        }
    }

    void cycle() {
        filter = filters.get((filters.indexOf(filter) + 1) % filters.size());
        rebuild();
    }

    Component layer() {
        return t("filter." + filter.group().name().toLowerCase(Locale.ROOT), filter.level() + 1);
    }

    void send(Action action, Part replacement, String name) {
        if (busy || editor != this) return;
        busy = true;
        ClientPacketDistributor.sendToServer(new Request(view.token(), action, selected, filter, replacement, name));
    }

    void finish(boolean toHome) {
        leaving = true;
        home = toHome;
        send(Action.EXIT, null, "");
    }

    static void tick(Minecraft game, boolean home, boolean exit, boolean layer, boolean undo, boolean tools) {
        if (game.player == null || game.level == null) { clear(); return; }
        if (!game.options.keyAttack.isDown()) editor.attacking = false;
        if (!game.options.keyUse.isDown()) editor.using = false;
        if (game.isPaused() || game.gui.screen() != null || game.gui.overlay() != null) return;
        editor.age++;
        if (home || exit) editor.finish(home);
        else if (!editor.busy) {
            editor.pick();
            if (tools) game.gui.setScreen(new BuildingScreen(editor, false));
            else if (undo) {
                if (editor.view.undo()) editor.send(Action.UNDO, null, "");
                else game.player.sendOverlayMessage(t("no_undo"));
            } else if (layer) editor.cycle();
        }
    }

    static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        event.setSwingHand(false);
        event.setCanceled(true);
        var game = Minecraft.getInstance();
        if (event.getHand() != InteractionHand.MAIN_HAND || game.gui.screen() != null || editor.busy) return;
        boolean remove = event.isAttack();
        if (!remove && !event.isUseItem()) return;
        if (remove ? editor.attacking : editor.using) return;
        if (remove) editor.attacking = true;
        else editor.using = true;
        editor.pick();
        if (editor.selected < 0) game.player.sendOverlayMessage(t("aim"));
        else if (editor.view.installed().has(editor.selected)) {
            if (remove) editor.send(Action.REMOVE, null, "");
            else game.gui.setScreen(new BuildingScreen(editor, true));
        } else if (!remove) editor.send(Action.PLACE, null, "");
        else game.player.sendOverlayMessage(t("unpaid"));
    }

    Component target() {
        if (selected < 0) return t("aim");
        var item = track.part(selected);
        int have = stock(item);
        boolean paid = view.installed().has(selected);
        return t(paid ? "placed_part" : "outline", part(item), track.layer(selected) + 1, have, have == 0 ? 1 : 0);
    }

    private Component feedback() {
        if (view.note() == Note.BLOCKED) {
            var issue = view.issue();
            if (issue.problem() == Problem.SELF) return t("step");
            return Component.translatable("vroomkit.course." + issue.problem().name().toLowerCase(Locale.ROOT),
                    issue.pos().toShortString());
        }
        if (view.note() == Note.MISSING) {
            var first = view.missing().entrySet().stream().min(java.util.Map.Entry.comparingByKey()).orElseThrow();
            return t("short", part(first.getKey()), first.getValue(), view.missing().size(), CONNECT.getTranslatedKeyMessage());
        }
        return t("note." + view.note().name().toLowerCase(Locale.ROOT), view.amount());
    }

    private void hud(GuiGraphicsExtractor g) {
        int width = g.guiWidth(), mid = width / 2;
        g.fill(0, 0, width, 37, 0xE0091925);
        var status = t("progress", view.title(), view.installed().pieces().size(), track.size(),
                RESET.getTranslatedKeyMessage(), layer());
        line(g, status, mid, 10, width - 18, MINT);
        var actions = t("controls", CONNECT.getTranslatedKeyMessage(), UNDO.getTranslatedKeyMessage(),
                RELEASE.getTranslatedKeyMessage(), HANDBOOK.getTranslatedKeyMessage());
        line(g, actions, mid, 25, width - 18, WHITE);
        int y = g.guiHeight() / 2 + 24;
        var goal = target();
        int span = Math.min(width / 2 - 6, Minecraft.getInstance().font.width(goal) / 2 + 10);
        g.fill(mid - span, y - 9, mid + span, y + 10, 0xDB081A28);
        line(g, goal, mid, y, span * 2 - 12, view.installed().has(selected) ? GOLD : WHITE);
        if (age < 90) {
            var notice = feedback();
            int half = Math.min(width / 2 - 6, Minecraft.getInstance().font.width(notice) / 2 + 10);
            g.fill(mid - half, 41, mid + half, 59, 0xDB081A28);
            line(g, notice, mid, 50, half * 2 - 12, view.note().ordinal() >= Note.BLOCKED.ordinal() ? BAD : MINT);
        }
    }

    private static void line(GuiGraphicsExtractor g, Component label, int cx, int cy, int limit, int color) {
        var font = Minecraft.getInstance().font;
        int width = Math.max(1, font.width(label));
        float scale = Math.min(1, (float) limit / width);
        g.pose().pushMatrix();
        g.pose().translate(cx - width * scale / 2, cy - 4 * scale).scale(scale);
        g.text(font, label, 0, 0, color, false);
        g.pose().popMatrix();
    }

    static void render(GuiGraphicsExtractor g) {
        var game = Minecraft.getInstance();
        if (game.gui.screen() == null && !game.gui.hud.isHidden()) editor.hud(g);
    }
}
