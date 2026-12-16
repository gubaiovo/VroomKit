package VroomKit.client;

import VroomKit.challenge.BuildOffer;
import VroomKit.challenge.BuildOffer.Action;
import VroomKit.challenge.BuildOffer.Mode;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.ToyLayout;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Keep the center of the world clear while choosing a support, rotation or recovery. */
final class PlacementScreen extends Screen implements ToyRenderer.Preview {
    private static final int LIGHT = 0xFFF2F5E9, DARK = 0xEF0C1D2A, MINT = 0xFF79E6C0, BAD = 0xFFFF957A;
    private final BuildOffer offer;
    private boolean sent, peek;
    private int left, bar, span;
    private Action[] buttons;

    PlacementScreen(BuildOffer offer) {
        super(offer.title().isEmpty() ? Component.translatable("item.vroomkit.span") : Component.literal(offer.title()));
        this.offer = offer;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g) {}
    @Override public ToyLayout layout() { return offer.mode() == Mode.RECOVER ? null : offer.layout(); }
    @Override public java.util.UUID replacing() { return offer.replacing(); }
    @Override public Check problem() { return offer.check(); }

    @Override protected void init() {
        int count = offer.mode().changing() ? 1 : offer.layout().end() != null ? 2
                : offer.mode().placing() ? 3 : offer.canLayer() ? 2 : 1;
        span = Math.min(112, (width - 20) / count);
        left = (width - span * count) / 2;
        bar = height - 31;
        buttons = new Action[count];
        if (count == 3) buttons[0] = Action.ROTATE;
        if (count >= 2) buttons[count - 2] = offer.canLayer() ? Action.LAYER : Action.RETARGET;
        buttons[count - 1] = offer.ready() ? Action.CONFIRM : Action.RECHECK;
    }

    @Override public void removed() { submit(Action.CANCEL); }

    private void submit(Action action) {
        if (sent || minecraft.getConnection() == null) return;
        sent = true;
        ClientPacketDistributor.sendToServer(new BuildOffer.Reply(offer.token(), action));
        if (action != Action.CANCEL) onClose();
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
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
        if (event.key() == InputConstants.KEY_SPACE) peek = true;
        else if (event.key() == InputConstants.KEY_R && buttons.length == 3) {
            if (!event.repeat()) submit(Action.ROTATE);
        } else if (event.key() == InputConstants.KEY_RETURN) {
            if (!event.repeat()) submit(buttons[buttons.length - 1]);
        } else return super.keyPressed(event);
        return true;
    }

    @Override public boolean keyReleased(KeyEvent event) {
        if (event.key() != InputConstants.KEY_SPACE) return super.keyReleased(event);
        peek = false;
        return true;
    }

    private static Component t(String key, Object... args) { return Component.translatable("vroomkit.place." + key, args); }

    private Component status() {
        if (!offer.check().clear()) {
            return Component.translatable("vroomkit.course." + offer.check().problem().name().toLowerCase(Locale.ROOT),
                    offer.check().pos().toShortString());
        }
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
            case CANCEL -> "cancelled";
        });
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        if (peek) return;
        int center = width / 2;
        var plan = offer.layout();
        g.fill(0, 0, width, plan.end() == null ? 28 : 46, DARK);
        var headline = Component.empty().append(title).append("   ·   ").append(t("escape"));
        center(g, headline, center, 9, width - 20, LIGHT);
        if (plan.end() != null) {
            var bridge = plan.span();
            var detail = t("measure", String.format(Locale.ROOT, "%.1f", Math.max(0, bridge.gap())),
                    bridge.rise(), Math.round(100 * bridge.slope()));
            center(g, detail, center, 27, width - 16, MINT);
        }
        g.fill(0, bar - 22, width, height, DARK);
        center(g, status(), center, bar - 16, width - 14, offer.ready() ? MINT : BAD);
        for (int i = 0; i < buttons.length; i++) {
            int x = left + i * span;
            boolean over = g.mouseX() >= x && g.mouseX() < x + span && g.mouseY() >= bar && g.mouseY() < bar + 22;
            boolean last = i == buttons.length - 1;
            g.fill(x + 2, bar, x + span - 2, bar + 22, last ? (over ? LIGHT : MINT) : over ? 0xFF3D657A : 0xFF214155);
            center(g, caption(buttons[i]), x + span / 2, bar + 7, span - 10, last ? 0xFF102736 : LIGHT);
        }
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
