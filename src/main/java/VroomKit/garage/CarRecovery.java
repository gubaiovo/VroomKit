package VroomKit.garage;

import VroomKit.control.DriveStatus.Condition;
import VroomKit.motion.RecoveryTrail;
import VroomKit.motion.Rollover;
import VroomKit.motion.ShortChassis;
import VroomKit.motion.ShortChassis.Input;
import VroomKit.motion.ShortChassis.State;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

import static VroomKit.garage.CarKit.message;

/** Recovery history belongs to one outing. Recheck live terrain on every return. */
final class CarRecovery {
    private final RecoveryTrail trail = new RecoveryTrail();
    private final Rollover roll = new Rollover();
    private final ServerPlayer owner;
    private final DrivingSurface surface;
    private final CarDisplay display;
    private boolean blocked;

    CarRecovery(ServerPlayer owner, DrivingSurface surface, CarDisplay display) {
        this.owner = owner;
        this.surface = surface;
        this.display = display;
    }

    BlockPos lastSafe() {
        return trail.latest().map(CarRecovery::position).orElse(null);
    }

    Condition condition() {
        if (blocked) return Condition.BLOCKED;
        if (roll.flipped()) return Condition.FLIPPED;
        return roll.active() ? Condition.ROLLING : Condition.UPRIGHT;
    }

    void remember(State state) {
        if (condition() == Condition.UPRIGHT && state.grounded() && surface.safe(owner, state, display)) {
            trail.remember(state);
        }
    }

    void tip(State state) {
        if (condition() != Condition.UPRIGHT) return;
        if (Math.abs(state.speed()) > 1e-6 || !surface.canRoll(owner, state, display)) {
            owner.sendOverlayMessage(message("tip_hint"));
            return;
        }
        roll.start(false);
    }

    State advance(State current, Input input, List<AABB> boxes) {
        if (!blocked && !ShortChassis.fits(current, boxes)) {
            blocked = true;
            owner.sendSystemMessage(message("occupied", position(current).toShortString()));
        }
        if (blocked || roll.active()) return RecoveryTrail.stopped(current);
        if (roll.sharpTurn(current, input) && surface.canRoll(owner, current, display)) {
            roll.start(input.steering() < 0);
            return RecoveryTrail.stopped(current);
        }
        var grip = surface.grip(current, display.appearance.tires());
        return ShortChassis.advance(current, input, boxes, grip, surface.lip(current)).state();
    }

    float rollAngle() {
        return roll.step();
    }

    State reset(State state, int range) {
        var point = trail.recover(state, roll.active(), s -> {
            double distance = owner.distanceToSqr(s.x(), s.y() + ShortChassis.HEIGHT / 2, s.z());
            return distance < range * range && surface.visibleAhead(owner, s, 0) && surface.safe(owner, s, display);
        });
        if (point.isEmpty()) {
            owner.sendOverlayMessage(message("no_point"));
            return state;
        }
        roll.reset();
        blocked = false;
        var next = point.get();
        display.moveTo(next, 0);
        owner.sendOverlayMessage(message("recovered", position(next).toShortString()));
        return next;
    }

    private static BlockPos position(State state) {
        return BlockPos.containing(state.x(), state.y(), state.z());
    }
}
