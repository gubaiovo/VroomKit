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
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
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
    private int age, hintTicks;
    private Component hint, receipt;
    private Part requestedPart;
    private int before;
    private boolean unavailable, undoRequested;
    private SiteAim.Miss miss = SiteAim.Miss.BLANK;
    private boolean firstHit = true;
    private boolean busy, leaving, home;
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
            SiteInput.ready();
            if (game.gui.screen() instanceof BuildingScreen) game.gui.setScreen(null);
            if (home) game.player.connection.sendCommand("vroomkit");
            else game.player.sendOverlayMessage(t(next.note() == Note.EXPIRED ? "expired" : empty ? "empty" : "finished"));
            return;
        }
        if (next.note() == Note.OPEN || next.note() == Note.OPEN_ROAD || next.note() == Note.RESUMED) {
            SitePreview.clear();
            SiteInput.ready();
            editor = new Building();
            BuildTrace.event("editor", next.installed().pieces().size());
            if (next.note() == Note.OPEN_ROAD) editor.filter = SiteAim.ROAD;
        } else if (!active() || !next.site().equals(editor.view.site())) return;
        editor.update(next);
    }

    private void update(SiteEdit next) {
        if (busy) BuildTrace.event("receipt-" + next.note().name(), next.amount());
        boolean undo = undoRequested && next.undo() && (next.note() == Note.PLACED
                || next.note() == Note.REMOVED || next.note() == Note.CHANGED);
        undoRequested = false;
        receipt = null;
        if (next.amount() == 1 && requestedPart != null && (next.note() == Note.PLACED || next.note() == Note.REMOVED)) {
            int now = stock(requestedPart);
            if (now == before + (next.note() == Note.PLACED ? -1 : 1)) {
                receipt = t(next.note() == Note.PLACED ? "paid" : "refund", part(requestedPart), before, now);
            }
        }
        view = next;
        hintTicks = age = 0;
        busy = false;
        if (leaving) {
            send(Action.EXIT, null, "");
            return;
        }
        track = next.installed().resolve(next.plan().track());
        filters = SiteAim.filters(track);
        if (!filters.contains(filter)) filter = SiteAim.ALL;
        rebuild();
        if (undo) send(Action.UNDO, null, "");
    }

    private void rebuild() {
        mesh = PlanMesh.draw(track, view.installed(), filter);
        selected = -1;
        selection = null;
        pick();
    }

    private void pick() {
        var hit = filter.trace(Minecraft.getInstance().player, view.plan().origin(), track);
        int at = hit.index();
        miss = hit.miss();
        if (firstHit && at >= 0) {
            firstHit = false;
            BuildTrace.event("first-hit", at);
        }
        boolean paid = at >= 0 && view.installed().has(at);
        boolean blocked = at >= 0 && !paid && (stock(track.part(at)) == 0 || obstructed(at));
        if (at != selected || blocked != unavailable) {
            selected = at;
            unavailable = blocked;
            selection = at < 0 ? null : PlanMesh.selection(track, at, paid, blocked);
        }
    }

    private boolean obstructed(int at) {
        var game = Minecraft.getInstance();
        var box = SiteAim.bounds(track, at).move(view.plan().origin());
        var center = box.getCenter();
        var pos = BlockPos.containing(center.x, box.minY, center.z);
        if (!game.level.isEmptyBlock(pos)) return true;
        var cell = new AABB(pos);
        return cell.intersects(game.player.getBoundingBox())
                || !game.level.getEntities(game.player, cell, e -> !e.isSpectator()).isEmpty();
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
        requestedPart = selected >= 0 && (action == Action.PLACE || action == Action.REMOVE) ? track.part(selected) : null;
        before = requestedPart == null ? 0 : stock(requestedPart);
        ClientPacketDistributor.sendToServer(new Request(view.token(), action, selected, filter, replacement, name));
    }

    void finish(boolean toHome) {
        leaving = true;
        home = toHome;
        send(Action.EXIT, null, "");
    }

    static void tick(Minecraft game, boolean home, boolean exit, boolean layer, boolean undo, boolean tools) {
        if (game.player == null || game.level == null) { clear(); return; }
        if (game.isPaused() || game.gui.screen() != null || game.gui.overlay() != null) return;
        editor.age++;
        if (editor.hintTicks > 0) editor.hintTicks--;
        if (home || exit) editor.finish(home);
        else if (editor.busy) {
            if (undo) editor.undoRequested = true;
            if (undo || layer || tools) editor.hint(t("waiting"));
        } else {
            editor.pick();
            if (tools) game.gui.setScreen(new BuildingScreen(editor, false));
            else if (undo) {
                if (editor.view.undo()) editor.send(Action.UNDO, null, "");
                else editor.hint(t("no_undo"));
            } else if (layer) editor.cycle();
        }
    }

    private void hint(Component text) {
        hint = text;
        hintTicks = 46;
    }

    void click(Minecraft game, boolean remove) {
        if (busy || leaving) {
            hint(t("waiting"));
            return;
        }
        pick();
        if (selected < 0) hint(t(remove ? "no_remove" : "no_place"));
        else if (view.installed().has(selected)) {
            if (remove) send(Action.REMOVE, null, "");
            else game.gui.setScreen(new BuildingScreen(this, true));
        } else if (!remove) send(Action.PLACE, null, "");
        else hint(t(unavailable ? "not_installed" : "unpaid"));
    }

    Component target() {
        if (selected < 0) return t(switch (miss) {
            case FAR -> "far";
            case OBSTRUCTED -> "obstructed";
            default -> "aim";
        });
        var item = track.part(selected);
        int have = stock(item);
        String key = view.installed().has(selected) ? "placed_part" : have == 0 ? "need_one"
                : unavailable ? "occupied" : "outline";
        return t(key, part(item), track.layer(selected) + 1, have, CONNECT.getTranslatedKeyMessage());
    }

    private Component feedback() {
        if (receipt != null) return receipt;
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
        var keys = t("controls", view.installed().pieces().size(), track.size(), RESET.getTranslatedKeyMessage(),
                layer(), CONNECT.getTranslatedKeyMessage(), UNDO.getTranslatedKeyMessage(), RELEASE.getTranslatedKeyMessage());
        boolean paid = selected >= 0 && view.installed().has(selected);
        var aim = target();
        SiteHud.strip(g, t("editing"), aim, keys, unavailable ? BAD : paid ? GOLD : MINT);
        if (busy) SiteHud.message(g, t("pending"), GOLD);
        else if (hintTicks > 0) SiteHud.message(g, hint, GOLD);
        else if (age < 70) {
            var message = feedback();
            if (!message.equals(aim)) SiteHud.message(g, message, view.note().warning() ? BAD : MINT);
        }
    }

    static void render(GuiGraphicsExtractor g) {
        var game = Minecraft.getInstance();
        if (game.gui.screen() == null && !game.gui.hud.isHidden()) editor.hud(g);
    }
}
