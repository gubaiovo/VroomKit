package VroomKit.client;

import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.CourseBook.Problem;
import VroomKit.challenge.Footprint.Edge;
import java.util.Locale;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/** Allow walking during a preview without passing attacks, item use or inventory keys to the game. */
abstract class SitingScreen extends Screen {
    private final Walk walk = new Walk();
    private LocalPlayer walker;
    private ClientInput previous;
    private Vec3 checkedAt;
    private int cooldown;
    boolean adjusting;

    SitingScreen(Component title) { super(title); }

    abstract boolean movable();
    boolean canJump() { return false; }
    abstract void recheck();

    static Component edge(Edge side) {
        return Component.translatable("vroomkit.place.edge." + side.name().toLowerCase(Locale.ROOT));
    }

    static Component direction(BlockPos pos) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        var player = minecraft.player;
        double yaw = Math.toRadians(player.getYRot());
        double x = pos.getX() + .5 - player.getX(), z = pos.getZ() + .5 - player.getZ();
        double forward = z * Math.cos(yaw) - x * Math.sin(yaw);
        double left = x * Math.cos(yaw) + z * Math.sin(yaw);
        var keys = minecraft.options;
        var key = Math.abs(forward) >= Math.abs(left) ? forward > 0 ? keys.keyUp : keys.keyDown
                : left > 0 ? keys.keyLeft : keys.keyRight;
        return key.getTranslatedKeyMessage();
    }

    static Component reason(Check check) {
        if (check.problem() == Problem.SELF && check.stand() != null) {
            return Component.translatable("vroomkit.course.step", direction(check.stand()), check.stand().toShortString());
        }
        return Component.translatable("vroomkit.course." + check.problem().name().toLowerCase(Locale.ROOT),
                check.pos().toShortString());
    }

    private static final class Walk extends ClientInput {
        boolean forward, back, left, right, jump;

        @Override public void tick() {
            keyPresses = new Input(forward, back, left, right, jump, false, false);
            moveVector = new Vec2(axis(left, right), axis(forward, back)).normalized();
        }

        private static float axis(boolean pos, boolean neg) { return pos == neg ? 0 : pos ? 1 : -1; }
    }

    boolean walking() { return walker != null; }

    private boolean move(KeyEvent event, boolean pressed) {
        if (minecraft.player == null || !movable() && !walking()) return false;
        var keys = minecraft.options;
        if (keys.keyUp.matches(event)) walk.forward = pressed;
        else if (keys.keyDown.matches(event)) walk.back = pressed;
        else if (keys.keyLeft.matches(event)) walk.left = pressed;
        else if (keys.keyRight.matches(event)) walk.right = pressed;
        else if (canJump() && keys.keyJump.matches(event)) walk.jump = pressed;
        else return false;
        if (!walk.forward && !walk.back && !walk.left && !walk.right && !walk.jump) stop();
        else if (walker == null) {
            walker = minecraft.player;
            previous = walker.input;
            walker.input = walk;
        }
        return true;
    }

    final void stop() {
        walk.forward = walk.back = walk.left = walk.right = walk.jump = false;
        if (walker != null && walker.input == walk) walker.input = previous;
        walker = null;
        previous = null;
    }

    @Override public void removed() { stop(); }

    @Override public void tick() {
        super.tick();
        if (walker != null && (walker != minecraft.player || !minecraft.isWindowActive() || !movable())) stop();
        if (!movable() || minecraft.player == null) return;
        var feet = minecraft.player.position();
        if (checkedAt == null) checkedAt = feet;
        if (cooldown > 0) cooldown--;
        if (cooldown == 0 && !adjusting && checkedAt.distanceToSqr(feet) > .001) {
            checkedAt = feet;
            cooldown = 4;
            recheck();
        }
    }

    @Override public boolean keyPressed(KeyEvent event) {
        return move(event, true) || super.keyPressed(event);
    }

    @Override public boolean keyReleased(KeyEvent event) {
        return move(event, false) || super.keyReleased(event);
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (movable() && event.isLeftMouse() && minecraft.player != null) {
            var options = minecraft.options;
            minecraft.player.turn(options.invertMouseX().get() ? -dx * 2 : dx * 2,
                    options.invertMouseY().get() ? -dy * 2 : dy * 2);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }
}
