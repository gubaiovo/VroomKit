package VroomKit.client;

import VroomKit.challenge.BuildOffer;
import VroomKit.challenge.BuildOffer.Action;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.ToyLayout;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import static VroomKit.client.DriveKeys.*;
import static VroomKit.client.PanelScreen.*;

/** A saved road follows the normal game camera. Only a survey of the current support can be confirmed. */
final class SitePreview implements ToyRenderer.Preview {
    private static SitePreview preview;
    private BuildOffer offer;
    private Action pending, next;
    private BlockPos cursor, requested;
    private Vec3 checkedAt;
    private int cooldown, waiting, age;
    private Component message;
    private boolean manual, bill, home, refreshing;

    private SitePreview(BuildOffer offer) {
        this.offer = offer;
        var player = Minecraft.getInstance().player;
        cursor = BuildOffer.support(player);
        checkedAt = player.position();
    }

    static SitePreview current() { return preview; }
    static boolean active() { return preview != null; }
    static void clear() { preview = null; }

    @Override public ToyLayout layout() {
        if (cursor == null || offer.target() == null) return null;
        var plan = offer.layout();
        if (matched()) return plan;
        return new ToyLayout(plan.origin().offset(cursor.subtract(offer.target())), plan.track(), null, null);
    }

    @Override public boolean drawing() { return offer.mode().planning(); }
    @Override public UUID replacing() { return offer.replacing(); }
    @Override public Check problem() { return matched() ? offer.check() : Check.CLEAR; }

    static Component t(String key, Object... args) { return Component.translatable("vroomkit.place." + key, args); }

    static void receive(BuildOffer offer) {
        var game = Minecraft.getInstance();
        if (offer.previous() == null) {
            SiteInput.ready();
            preview = new SitePreview(offer);
            BuildTrace.event("preview", offer.layout().track().size());
            return;
        }
        var current = preview;
        if (current == null || !current.offer.token().equals(offer.previous())) return;
        if (current.submitting()) current.hint(t("moved_cursor"));
        current.offer = offer;
        current.pending = null;
        current.refreshing = false;
        current.waiting = 0;
        if (current.requested != null) {
            var cursor = BuildOffer.support(game.player);
            if (current.requested.equals(cursor) && current.requested.equals(offer.target())
                    && offer.canEdit() && current.next == null && game.gui.screen() == null) {
                current.send(Action.EDIT);
            } else if (current.next == null) current.hint(t("moved_cursor"));
            current.requested = null;
        }
    }

    static void closed(UUID token) {
        if (preview == null || !preview.offer.token().equals(token)) return;
        boolean home = preview.home;
        clear();
        SiteInput.ready();
        var player = Minecraft.getInstance().player;
        if (home && player != null) player.connection.sendCommand("vroomkit");
    }

    private boolean matched() { return cursor != null && cursor.equals(offer.target()); }
    private boolean submitting() { return pending != null && !pending.adjusts(); }

    // Do not flash away a known obstruction every time we poll it. Explicit clicks always get feedback.
    private boolean checking() {
        return !matched() || pending != null && (!refreshing || waiting > 4 || requested != null);
    }

    private void hint(Component text) {
        message = text;
        age = 45;
    }

    private void send(Action action) {
        if (action == Action.EDIT) BuildTrace.event("open-request", offer.turns());
        pending = action;
        refreshing = false;
        waiting = 0;
        cooldown = 4;
        checkedAt = Minecraft.getInstance().player.position();
        ClientPacketDistributor.sendToServer(new BuildOffer.Reply(offer.token(), action));
    }

    void keys(boolean toHome, boolean cancel, boolean rotate, boolean edge, boolean tools) {
        if (submitting()) return;
        if (toHome || cancel) {
            requested = null;
            home = toHome;
            next = toHome ? Action.CANCEL : Action.BACK;
        } else if (tools) {
            bill = !bill;
        } else if (rotate || edge) {
            requested = null;
            if (edge) manual = true;
            next = edge ? Action.EDGE : Action.ROTATE;
        }
    }

    void update(Minecraft game, boolean confirm, boolean attack) {
        if (age > 0) age--;
        if (cooldown > 0) cooldown--;
        if (pending != null && ++waiting > 120) {
            closed(offer.token());
            game.player.sendOverlayMessage(t("expired"));
            return;
        }
        if (submitting()) return;
        cursor = BuildOffer.support(game.player);
        if (next != null) {
            if (confirm && next.adjusts()) hint(t("check_again"));
            if (pending == null) {
                send(next);
                next = null;
            }
            return;
        }
        if (attack) {
            bill = false;
            requested = null;
            hint(t(drawing() ? "before_edit" : "before_build"));
        }
        if (cursor == null) {
            requested = null;
            if (confirm) hint(t("aim_ground"));
            return;
        }
        if (requested != null && !requested.equals(cursor)) {
            requested = null;
            hint(t("moved_cursor"));
        }
        if (confirm && !attack) {
            bill = false;
            age = 0;
            if (pending != null || !matched()) {
                // Defer only the free transition. A purchase always needs a separate press on a checked total.
                if (drawing() && (pending == null || pending == Action.FOLLOW || pending == Action.UPDATE)) {
                    requested = cursor;
                } else hint(t("check_again"));
            } else if (offer.canEdit()) {
                send(Action.EDIT);
                return;
            } else if (offer.ready()) {
                send(Action.CONFIRM);
                return;
            } else {
                hint(instruction());
                send(Action.UPDATE);
                return;
            }
        }
        if (pending != null) return;
        boolean moved = checkedAt.distanceToSqr(game.player.position()) > .004;
        if (!matched() || cooldown == 0 && moved) {
            send(manual ? Action.UPDATE : Action.FOLLOW);
        } else if (cooldown == 0 && (!offer.check().clear() || offer.missing() > 0 || offer.full())) {
            send(Action.UPDATE);
            refreshing = true;
            cooldown = 10;
        }
    }

    private Component instruction() {
        if (pending == Action.EDIT) return t("opening");
        if (pending == Action.CONFIRM) return t("building");
        if (cursor == null) return t("aim_ground");
        if (checking()) return t(requested != null ? "checking_open" : "checking");
        if (!offer.check().clear()) return SitingScreen.reason(offer.check());
        if (drawing()) return t("drawing");
        if (offer.full()) return t("full");
        if (offer.missing() > 0) return t("missing", offer.missing());
        return t(offer.mode().roadOnly() ? "lay_road" : "lay_all", offer.materials());
    }

    void render(GuiGraphicsExtractor g) {
        var game = Minecraft.getInstance();
        if (game.gui.screen() != null || game.gui.hud.isHidden()) return;
        boolean partial = drawing() && offer.canEdit() && !offer.check().clear() && !checking();
        var edge = drawing() && offer.edge().ordinal() < 4
                ? t("side." + offer.edge().name().toLowerCase(Locale.ROOT)) : SitingScreen.edge(offer.edge());
        var keys = t("controls", edge, offer.turns() * 90, RESET.getTranslatedKeyMessage(), EDGE.getTranslatedKeyMessage(),
                CONNECT.getTranslatedKeyMessage(), RELEASE.getTranslatedKeyMessage());
        int color = checking() ? GOLD : !offer.check().clear() || offer.full() || offer.missing() > 0
                ? BAD : MINT;
        var instruction = instruction();
        SiteHud.strip(g, t("siting"), instruction, keys, color);
        if (bill) materials(g);
        else if (age > 0 && !message.equals(instruction)) SiteHud.message(g, message, GOLD);
        else if (partial) SiteHud.message(g, t("partial"), GOLD);
    }

    private void materials(GuiGraphicsExtractor g) {
        var costs = offer.layout().track().bill();
        int w = Math.min(162, g.guiWidth() / 2 - 12);
        int y = 55 + SiteHud.offset(g);
        int step = Math.clamp((g.guiHeight() - y - 55) / costs.size(), 9, 16);
        g.fill(6, y - 12, w + 6, y + 9 + step * costs.size(), 0xED0B1924);
        SiteHud.line(g, Building.t("bill"), 6 + w / 2, y, w - 8, MINT);
        for (var item : VroomKit.challenge.Track.Part.values()) {
            int need = costs.getOrDefault(item, 0);
            if (need == 0) continue;
            int have = Building.stock(item);
            y += step;
            SiteHud.line(g, Building.part(item), 6 + w / 4, y, w / 2 - 6, WHITE);
            var count = Component.literal(have + " / " + need + " / " + Math.max(0, need - have));
            SiteHud.line(g, count, 6 + 3 * w / 4, y, w / 2 - 6, have < need ? BAD : MINT);
        }
    }
}
