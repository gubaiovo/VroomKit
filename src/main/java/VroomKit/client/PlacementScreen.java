package VroomKit.client;

import VroomKit.challenge.BuildOffer;
import VroomKit.challenge.BuildOffer.Action;
import VroomKit.challenge.BuildOffer.Mode;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.ToyLayout;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Keep the center of the world clear while choosing a support, rotation or recovery. */
final class PlacementScreen extends SitingScreen implements ToyRenderer.Preview {
    private static final int LIGHT = 0xFFF2F5E9, DARK = 0xEF0C1D2A, MINT = 0xFF79E6C0, BAD = 0xFFFF957A;
    private BuildOffer offer;
    private boolean sent, peek, locating;
    private int left, bar, span;
    private Action[] buttons;

    PlacementScreen(BuildOffer offer) {
        super(offer.title().isEmpty() ? Component.translatable("item.vroomkit.span") : Component.literal(offer.title()));
        this.offer = offer;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g) {}
    @Override public ToyLayout layout() { return offer.layout(); }
    @Override public java.util.UUID replacing() { return offer.replacing(); }
    @Override public Check problem() { return offer.check(); }
    @Override public boolean drawing() { return offer.mode().planning(); }

    @Override protected void init() {
        var actions = new java.util.ArrayList<Action>();
        if (offer.mode() == Mode.RECOVER) {
            actions.add(Action.LOCATE);
            if (offer.canEdit()) actions.add(Action.EDIT);
            if (offer.canLayer()) actions.add(Action.LAYER);
            if (offer.layout().end() != null) actions.add(Action.RETARGET);
        } else if (!offer.mode().changing()) {
            if (offer.layout().end() == null) actions.add(Action.ROTATE);
            if (offer.edge() != null) actions.add(Action.EDGE);
            actions.add(Action.RETARGET);
        }
        actions.add(offer.mode().planning() && offer.canEdit() ? Action.EDIT
                : offer.ready() ? Action.CONFIRM : Action.RECHECK);
        buttons = actions.toArray(Action[]::new);
        span = Math.min(112, (width - 20) / buttons.length);
        left = (width - span * buttons.length) / 2;
        bar = height - 31;
    }

    @Override public void removed() { super.removed(); submit(Action.CANCEL); }
    @Override boolean movable() { return !sent; }
    @Override boolean canJump() { return locating; }
    @Override void recheck() { if (offer.mode() != Mode.RECOVER) submit(Action.UPDATE); }

    void refresh(BuildOffer next) {
        if (sent || !offer.token().equals(next.previous())) return;
        offer = next;
        adjusting = false;
        init();
    }

    private void home() {
        onClose();
        if (minecraft.player != null) minecraft.player.connection.sendCommand("vroomkit");
    }

    private boolean back() { return offer.layout().end() == null || offer.mode() == Mode.RECOVER; }

    private void submit(Action action) {
        if (sent || minecraft.getConnection() == null) return;
        if (action == Action.LOCATE) {
            stop();
            locating = !locating;
            return;
        }
        if (action == Action.UPDATE || action == Action.EDGE || action == Action.ROTATE) {
            if (adjusting) return;
            adjusting = true;
            ClientPacketDistributor.sendToServer(new BuildOffer.Reply(offer.token(), action));
            return;
        }
        if (adjusting && action != Action.CANCEL) return;
        sent = true;
        ClientPacketDistributor.sendToServer(new BuildOffer.Reply(offer.token(), action));
        if (action != Action.CANCEL) onClose();
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (!peek && event.isLeftMouse() && event.y() >= 4 && event.y() < 24) {
            if (event.x() >= 6 && event.x() < 64 && back()) { submit(Action.BACK); return true; }
            if (event.x() >= width - 64 && event.x() < width - 6) { home(); return true; }
        }
        if (!peek && event.isLeftMouse() && event.y() >= bar && event.y() < bar + 22) {
            int index = (int) Math.floor((event.x() - left) / span);
            if (index >= 0 && index < buttons.length) {
                submit(buttons[index]);
                return true;
            }
        }
        return super.mouseClicked(event, twice);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (DriveKeys.HANDBOOK.matches(event)) home();
        else if (event.isEscape() && locating) submit(Action.LOCATE);
        else if (!locating && event.key() == InputConstants.KEY_SPACE) peek = true;
        else if (event.key() == InputConstants.KEY_G && offer.edge() != null) {
            if (!event.repeat()) submit(Action.EDGE);
        } else if (event.key() == InputConstants.KEY_R && offer.mode().placing() && offer.layout().end() == null) {
            if (!event.repeat()) submit(Action.ROTATE);
        } else if (event.key() == InputConstants.KEY_RETURN) {
            if (!event.repeat() && offer.mode() != Mode.RECOVER) submit(buttons[buttons.length - 1]);
        } else return super.keyPressed(event);
        return true;
    }

    @Override public boolean keyReleased(KeyEvent event) {
        if (!peek || event.key() != InputConstants.KEY_SPACE) return super.keyReleased(event);
        peek = false;
        return true;
    }

    private static Component t(String key, Object... args) { return Component.translatable("vroomkit.place." + key, args); }

    private Component guidance() {
        var target = offer.layout().origin();
        var player = minecraft.player;
        double distance = Math.hypot(player.getX() - target.getX() - .5, player.getZ() - target.getZ() - .5);
        if (distance < 1.5) {
            int height = target.getY() - player.getBlockY();
            if (Math.abs(height) <= 1) return t("arrived");
            return t(height > 0 ? "above" : "below", Math.abs(height));
        }
        return t("toward", direction(target), minecraft.options.keyJump.getTranslatedKeyMessage());
    }

    private Component status() {
        if (!offer.check().clear()) return reason(offer.check());
        if (offer.mode().planning()) return t("drawing");
        if (offer.full()) return t("full");
        if (offer.missing() > 0) return t("missing", offer.missing());
        if (offer.mode() == Mode.MOVE) return t("unchanged");
        if (offer.mode() == Mode.ATTACH) return t("add_cost", offer.materials());
        if (offer.mode() == Mode.STRIP) return t("strip_cost", offer.materials());
        if (offer.mode() == Mode.ROAD) return t("road_cost", offer.materials());
        if (offer.materials() == 0) return t("virtual");
        return t(offer.mode() == Mode.RECOVER ? "refund" : "charge", offer.materials());
    }

    private Component caption(Action action) {
        return t(switch (action) {
            case RECHECK -> "recheck";
            case ROTATE -> "rotate";
            case RETARGET -> offer.layout().end() == null ? "retarget" : offer.mode() == Mode.RECOVER ? "adjust" : "repick";
            case LAYER -> offer.layout().track().props().isEmpty() ? "add" : "strip";
            case CONFIRM -> switch (offer.mode()) {
                case MOVE -> "confirm_move";
                case RECOVER -> offer.canLayer() ? "undo_all" : "undo";
                case STRIP -> "confirm_strip";
                case ATTACH -> "confirm_add";
                default -> "confirm";
            };
            case EDGE -> "edge";
            case BACK -> "back";
            case EDIT -> offer.mode().planning() ? "begin" : "edit";
            case LOCATE -> locating ? "located" : "locate";
            case CANCEL, FOLLOW, UPDATE -> "cancelled";
        });
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int center = width / 2;
        var plan = offer.layout();
        if (peek) {
            if (!offer.check().clear()) {
                g.fill(0, 0, width, 24, DARK);
                center(g, reason(offer.check()), center, 8, width - 18, BAD);
            }
            return;
        }
        g.fill(0, 0, width, 46, DARK);
        if (back()) shortcut(g, 6, t("back"));
        shortcut(g, width - 64, Results.text("home"));
        center(g, title, center, 9, width - 142, LIGHT);
        if (plan.end() != null) {
            var bridge = plan.span();
            var detail = t("measure", String.format(Locale.ROOT, "%.1f", Math.max(0, bridge.gap())),
                    bridge.rise(), Math.round(100 * bridge.slope()));
            center(g, detail, center, 27, width - 16, MINT);
        } else if (offer.mode() == Mode.RECOVER) {
            var at = plan.origin();
            int distance = (int) Math.round(minecraft.player.position().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(at)));
            center(g, t("position", at.toShortString(), distance, offer.turns() * 90), center, 28, width - 16, MINT);
        } else if (offer.edge() != null) {
            center(g, t("near", edge(offer.edge()), offer.turns() * 90), center, 28, width - 16, MINT);
        } else {
            center(g, t("at", plan.origin().toShortString(), offer.turns() * 90), center, 28, width - 16, MINT);
        }
        g.fill(0, bar - 22, width, height, DARK);
        var text = locating ? guidance() : status();
        center(g, text, center, bar - 16, width - 14, locating || offer.canEdit() && offer.check().clear()
                && !offer.full() || offer.ready() ? MINT : BAD);
        for (int i = 0; i < buttons.length; i++) {
            int x = left + i * span;
            boolean over = g.mouseX() >= x && g.mouseX() < x + span && g.mouseY() >= bar && g.mouseY() < bar + 22;
            boolean last = offer.mode() == Mode.RECOVER && offer.canEdit() ? buttons[i] == Action.EDIT
                    : i == buttons.length - 1;
            g.fill(x + 2, bar, x + span - 2, bar + 22, last ? (over ? LIGHT : MINT) : over ? 0xFF3D657A : 0xFF214155);
            center(g, caption(buttons[i]), x + span / 2, bar + 7, span - 10, last ? 0xFF102736 : LIGHT);
        }
    }

    private void shortcut(GuiGraphicsExtractor g, int x, Component label) {
        boolean hover = g.mouseX() >= x && g.mouseX() < x + 58 && g.mouseY() >= 4 && g.mouseY() < 24;
        g.fill(x, 4, x + 58, 24, hover ? 0xFF3D657A : 0xFF214155);
        center(g, label, x + 29, 10, 53, MINT);
    }

    private void center(GuiGraphicsExtractor g, Component message, int x, int y, int limit, int color) {
        int w = Math.max(1, font.width(message));
        float scale = Math.min(1, (float) limit / w);
        g.pose().pushMatrix();
        g.pose().translate(x - w * scale / 2, y).scale(scale);
        g.text(font, message, 0, 0, color, false);
        g.pose().popMatrix();
    }
}
