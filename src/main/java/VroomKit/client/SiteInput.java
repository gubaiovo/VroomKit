package VroomKit.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.InputEvent;

import static VroomKit.client.DriveKeys.clicked;

/** Only a new press acts. Held buttons must not cross from confirmation to editing or to vanilla mining. */
final class SiteInput {
    private static int opening;
    private static boolean use, attack, enter;

    private SiteInput() {}

    static boolean active() { return opening > 0 || SitePreview.active() || Building.active(); }

    static void await() {
        opening = 100;
        release();
    }

    static void release() {
        use = attack = enter = false;
        var game = Minecraft.getInstance();
        if (game.player != null && game.gameMode != null && game.gameMode.isDestroying()) {
            game.gameMode.stopDestroyBlock();
        }
        if (game.options == null) return;
        game.options.keyAttack.setDown(false);
        game.options.keyUse.setDown(false);
    }

    static void ready() {
        opening = 0;
        release();
    }

    static void clear() {
        if (active()) ready();
        SitePreview.clear();
        Building.clear();
    }

    static void key(InputEvent.Key event) {
        if (event.getAction() == InputConstants.PRESS && SitePreview.active()
                && Minecraft.getInstance().gui.screen() == null
                && (event.getKey() == InputConstants.KEY_RETURN || event.getKey() == InputConstants.KEY_NUMPADENTER)) {
            enter = true;
        }
    }

    static void capture(Minecraft game) {
        if (!active()) return;
        attack = clicked(game.options.keyAttack);
        use = clicked(game.options.keyUse);
        if (opening > 0) {
            attack = use = false;
            if (game.gui.screen() == null && game.player != null && !game.isPaused()) {
                if (--opening == 0) {
                    release();
                    game.player.sendOverlayMessage(SitePreview.t("expired"));
                } else if (opening == 96 || opening % 30 == 0) {
                    game.player.sendOverlayMessage(SitePreview.t("checking"));
                }
            }
        }
    }

    // Vanilla sends movement and look during the tick. Dispatch afterwards so the server checks that same ray.
    static void apply(Minecraft game) {
        boolean right = use || enter, left = attack;
        attack = use = enter = false;
        if (game.player == null || game.level == null || game.gui.screen() != null || game.gui.overlay() != null
                || game.isPaused() || !game.isWindowActive()) return;
        if (SitePreview.active()) SitePreview.current().update(game, right, left);
        else if (Building.active() && (left || right)) Building.current().click(game, left);
    }
}
