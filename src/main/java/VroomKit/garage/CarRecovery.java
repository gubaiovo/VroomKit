package VroomKit.garage;

import VroomKit.control.DriveStatus.Condition;
import VroomKit.control.DriveStatus.Notice;
import VroomKit.motion.Chassis.Contact;
import VroomKit.motion.Tires;
import VroomKit.motion.RecoveryTrail;
import VroomKit.motion.Rollover;
import VroomKit.motion.Chassis;
import VroomKit.motion.Chassis.Input;
import VroomKit.motion.Chassis.State;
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
    private Notice notice = Notice.NONE;
    private int remaining;

    Notice notice() { return remaining > 0 ? notice : Notice.NONE; }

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
        if (!blocked && !Chassis.fits(current, boxes)) {
            blocked = true;
            owner.sendSystemMessage(message("occupied", position(current).toShortString()));
        }
        if (blocked || roll.active()) return RecoveryTrail.stopped(current);
        if (roll.sharpTurn(current, input) && surface.canRoll(owner, current, display)) {
            roll.start(input.steering() < 0);
            return RecoveryTrail.stopped(current);
        }
        var grip = surface.grip(current, current.tuning().tires());
        var frame = Chassis.advance(current, input, boxes, grip, surface.lip(current));
        var warning = explain(frame, grip, input);
        if (remaining > 0) remaining--;
        if (warning != Notice.NONE && (warning != Notice.SOFT || remaining == 0 || notice == Notice.SOFT)) {
            notice = warning;
            remaining = 22;
        }
        return frame.state();
    }

    static Notice explain(Chassis.Frame frame, Tires.Grip grip, Input input) {
        var contacts = frame.contacts();
        if (contacts.contains(Contact.LOW_CEILING)) return Notice.HEADROOM;
        if (contacts.contains(Contact.BOTTOM)) return Notice.SCRAPE;
        if (contacts.contains(Contact.TURN_LIMIT) || contacts.contains(Contact.SLIDE)) return Notice.CORNER;
        if (contacts.contains(Contact.WALL)) return Notice.WALL;
        if (!frame.state().grounded() && frame.state().verticalSpeed() < -3.9) return Notice.DROP;
        if (grip == Tires.Grip.ROAD_LOOSE && input.throttle() > 0 && !input.brake()) return Notice.SOFT;
        return Notice.NONE;
    }

    float rollAngle() {
        return roll.step();
    }

    State reset(State state, int range) {
        var point = trail.recover(state, roll.active(), s -> {
            double distance = owner.distanceToSqr(s.x(), s.y() + s.tuning().height() / 2, s.z());
            return distance < range * range && surface.visibleAhead(owner, s, 0) && surface.safe(owner, s, display);
        });
        if (point.isEmpty()) {
            owner.sendOverlayMessage(message("no_point"));
            return state;
        }
        roll.reset();
        remaining = 0;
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
