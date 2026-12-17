package VroomKit.garage;

import VroomKit.challenge.CourseBook.End;
import VroomKit.challenge.TrialStatus.Hint;
import VroomKit.control.ControlBuffer;
import VroomKit.control.DriveInput;
import VroomKit.control.DriveStatus;
import VroomKit.control.DriveStatus.Mode;
import VroomKit.control.DrivingRange;
import VroomKit.control.DrivingRange.Signal;
import VroomKit.motion.Chassis;
import VroomKit.motion.Chassis.State;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.PacketDistributor;

import static VroomKit.control.DriveInput.*;
import static VroomKit.garage.CarKit.message;

final class DriveSession {
    private static final Chassis.Input STOP = new Chassis.Input(0, 0, true);
    final ServerPlayer owner;
    final DrivePermit permit;
    private final DrivingSurface surface;
    private final Direction heading;
    private final CarDisplay display;
    private CarRecovery recovery;
    private State state;
    private Mode mode = Mode.PREVIEW;
    private UUID token = UUID.randomUUID();
    private int sequence, ticks, visibility, finishTicks, nextHorn;
    private Signal signal = Signal.CLEAR;
    private final ControlBuffer controls = new ControlBuffer();

    DriveSession(ServerPlayer owner, DrivePermit permit, DrivingSurface surface,
                 Direction heading, State state, CarDisplay display) {
        this.owner = owner;
        this.permit = permit;
        this.surface = surface;
        this.heading = heading;
        this.display = display;
        this.recovery = new CarRecovery(owner, surface, display);
        this.state = state;
    }

    State personalCar() {
        return permit instanceof DrivePermit.Owned && deployed() && !display.isRemoved()
                && recovery.condition() == DriveStatus.Condition.UPRIGHT ? state : null;
    }

    boolean parkedOn(BlockPos tray, Vehicle.Id car) {
        return permit instanceof DrivePermit.Owned box && deployed() && (car == null || car.equals(box.key.id()))
                && recovery.condition() == DriveStatus.Condition.UPRIGHT && !display.isRemoved()
                && StopLight.contains(tray, state);
    }

    boolean deployed() {
        return permit.deployed();
    }

    void input(DriveInput packet) {
        if (!packet.validAfter(token, sequence)) return;
        if (packet.keys() == HORN && permit instanceof CourseLoan loan) loan.trace("horn", "received");
        sequence = packet.sequence();
        if (packet.keys() == EXIT) {
            if (mode == Mode.PREVIEW || permit instanceof CourseLoan) end(true);
            else if (mode == Mode.DRIVE) park();
            return;
        }
        if (!valid()) return;
        if (!held()) {
            if (packet.keys() == PACK || packet.keys() == CONFIRM) {
                owner.sendOverlayMessage(permit instanceof CourseLoan ? CourseLoan.text("closed")
                        : message("wrong_kit", permit.code()));
            }
            return;
        }
        if (permit instanceof CourseLoan loan) {
            if (packet.keys() == PACK) {
                owner.sendOverlayMessage(CourseLoan.text("temporary"));
                return;
            }
            if (loan.progress.finished()) return;
            if (packet.keys() == CONFIRM && mode == Mode.DRIVE) {
                retry(loan);
                return;
            }
        }
        if (packet.keys() == HORN) {
            if (mode != Mode.DRIVE || controls.needsNeutral() || signal.braking()
                    || recovery.condition() != DriveStatus.Condition.UPRIGHT) {
                if (permit instanceof CourseLoan loan) loan.trace("result", "controls_unavailable");
                return;
            }
            if (ticks >= nextHorn) {
                nextHorn = ticks + 6;
                owner.level().playSound(null, owner, SoundEvents.NOTE_BLOCK_BIT, SoundSource.PLAYERS, .56f, 1.18f);
                owner.level().playSound(null, owner, SoundEvents.NOTE_BLOCK_BIT, SoundSource.PLAYERS, .31f, 1.48f);
                if (permit instanceof CourseLoan loan) {
                    loan.progress.horn(state);
                    var result = loan.progress.status();
                    loan.trace("result", result.discovered() ? result.finding() : result.alignment());
                    loan.sync(owner);
                }
            } else if (permit instanceof CourseLoan loan) {
                loan.progress.waitForHorn(state, nextHorn - ticks);
                loan.trace("result", "cooldown");
                loan.sync(owner);
            }
            return;
        }
        if (packet.keys() == PACK && deployed()) end(true);
        else if (packet.keys() == CONFIRM) connect();
        else if (mode == Mode.DRIVE && packet.keys() == SUSPEND) controls.suspend();
        else if (mode == Mode.DRIVE && packet.keys() == TIP && !signal.braking()) recovery.tip(state);
        else if (mode == Mode.DRIVE && packet.keys() == RECOVER && !signal.braking()) {
            controls.suspend();
            state = recovery.reset(state, permit.range().blocks());
            if (permit instanceof CourseLoan loan) loan.progress.interrupt(Hint.RESET);
        }
        else if (mode == Mode.DRIVE && packet.isMotion()) {
            visibility = packet.keys() & (NO_VIEW | VIEW_EDGE);
            controls.offer(packet, state.tuning().drive());
        }
    }

    private void retry(CourseLoan loan) {
        var start = loan.site.launch();
        if (!loan.launch(owner, surface, display, start)) {
            end(true, End.BLOCKED);
            return;
        }
        state = start;
        display.moveTo(start, 0);
        recovery = new CarRecovery(owner, surface, display);
        recovery.remember(start);
        loan.restart();
        change(Mode.DRIVE);
        loan.sync(owner);
    }

    void connect() {
        if (mode == Mode.DRIVE || !valid() || !held()) return;
        if (mode == Mode.PREVIEW) {
            // The placement packet can reach the player one tick before the display is tracked.
            if (permit instanceof CourseLoan && !tracked()) {
                owner.sendOverlayMessage(CourseLoan.text("loading"));
                return;
            }
            if (!permit.launch(owner, surface, display, state)) {
                end(true, End.BLOCKED);
                return;
            }
            display.setGlowingTag(false);
            recovery.remember(state);
        }
        if (!deployed()) return;
        if (!permit.range().reconnect(owner.distanceTo(display)) || !tracked()
                || !surface.ready(state.x(), state.z())) {
            if (permit instanceof CourseLoan) end(true, End.RANGE);
            else change(Mode.PARK);
            owner.sendOverlayMessage(message("closer", display.blockPosition().toShortString()));
            return;
        }
        change(Mode.DRIVE);
    }

    private boolean tracked() {
        return surface.level().getChunkSource().chunkMap.getPlayersWatching(display).contains(owner);
    }

    private Signal signal(Chassis.Input input) {
        if (signal.braking()) return signal;
        double direction = Math.signum(state.speed() == 0 ? input.throttle() : state.speed());
        boolean ready = visibility != NO_VIEW && tracked()
                && surface.visibleAhead(owner, state, direction * DrivingRange.brakeAhead(state.speed()));
        boolean ahead = ready && visibility != VIEW_EDGE
                && surface.visibleAhead(owner, state, direction * DrivingRange.WARNING);
        return permit.range().signal(owner.distanceTo(display), state.speed(), ready, ahead);
    }

    private boolean valid() {
        return owner.level() == surface.level() && !owner.hasDisconnected() && DriveServer.allowed(owner)
                && !display.isRemoved() && (mode == Mode.PREVIEW || deployed());
    }

    private boolean held() {
        return permit.held(owner);
    }

    void tick() {
        if (!valid()) {
            end(!owner.hasDisconnected(), End.INTERRUPTED);
            return;
        }
        ticks++;
        if (permit instanceof CourseLoan loan) {
            if (loan.progress.finished()) {
                if (++finishTicks >= 24) end(true);
                return;
            }
            var check = loan.site.inspect(owner, display, null);
            if (!held() || !check.clear() || owner.distanceTo(display) > permit.range().blocks()) {
                End reason = End.RANGE;
                if (!check.clear()) reason = End.BLOCKED;
                else if (!held()) {
                    reason = loan.journal.current().rewarding() && !CourseJournal.rewarding(owner)
                            ? End.MODE : End.CONTROLLER;
                }
                end(true, reason);
                if (!check.clear()) {
                    var key = check.problem().name().toLowerCase(java.util.Locale.ROOT);
                    owner.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                            "vroomkit.course." + key, check.pos().toShortString()));
                } else owner.sendOverlayMessage(CourseLoan.text("closed"));
                return;
            }
        }
        if (mode == Mode.PREVIEW) {
            if (!held() || (!(permit instanceof CourseLoan) && ticks >= 200)) end(true);
            return;
        }
        if (mode == Mode.DRIVE && !held()) park();
        if (!surface.ready(state.x(), state.z()) || !surface.inside(state)) {
            end(true, End.RANGE);
            return;
        }
        var boxes = surface.nearby(state);
        var input = mode == Mode.DRIVE ? controls.step() : STOP;
        if (controls.disconnected()) {
            if (permit instanceof CourseLoan) {
                end(true, End.INTERRUPTED);
                return;
            }
            park();
        }
        if (mode == Mode.DRIVE) {
            signal = signal(input);
            if (signal.braking()) input = STOP;
        }
        var next = recovery.advance(state, input, boxes);
        if (!surface.inside(next) || !surface.ready(next.x(), next.z())) {
            // A chunk can leave simulation between ticks. Never move the entity into it.
            end(true, End.RANGE);
            return;
        }
        if (permit instanceof CourseLoan loan) {
            if (!loan.site.contains(next)) {
                controls.suspend();
                next = recovery.reset(state, permit.range().blocks());
                loan.progress.interrupt(Hint.EDGE);
            } else {
                boolean driving = mode == Mode.DRIVE && !controls.needsNeutral() && !signal.braking()
                        && recovery.condition() == DriveStatus.Condition.UPRIGHT;
                loan.progress.step(state, next, driving);
                if (loan.progress.finished()) {
                    try {
                        if (!CourseJournal.rewarding(owner) && loan.journal.current().rewarding()) {
                            end(true, End.MODE);
                            return;
                        }
                        loan.journal.confirm(loan.progress.status(), loan.progress.found());
                        loan.trace("finish", loan.progress.status().finding());
                    } catch (WorldFile.Fault fault) {
                        end(true);
                        CourseJournal.report(owner, fault);
                        return;
                    }
                }
            }
            loan.sync(owner);
        }
        if (!state.equals(next)) recovery.remember(next);
        state = next;
        display.moveTo(state, recovery.rollAngle());
        if (mode == Mode.DRIVE || ticks % 10 == 0) sync();
    }

    private void park() {
        change(Mode.PARK);
        owner.sendOverlayMessage(message("parked", permit.code(), display.blockPosition().toShortString()));
    }

    private void change(Mode next) {
        mode = next;
        token = UUID.randomUUID();
        controls.reset();
        visibility = 0;
        signal = Signal.CLEAR;
        sequence = ticks = nextHorn = 0;
        sync();
    }

    void sync() {
        var status = new DriveStatus(token, display.getId(), mode, permit.code(), heading.getName(),
                (float) state.speed(), owner.distanceTo(display), controls.needsNeutral(), permit.range().blocks(), signal,
                recovery.condition(), recovery.lastSafe(), recovery.notice());
        PacketDistributor.sendToPlayer(owner, status);
    }

    void end(boolean notify) {
        end(notify, notify ? End.LEFT : End.INTERRUPTED);
    }

    private void end(boolean notify, End reason) {
        if (mode == Mode.END) return;
        DriveServer.remove(surface.level().getServer(), this);
        mode = Mode.END;
        // Retire the token before sending packets. A disappearing connection cannot strand the car.
        boolean packed = permit.retire();
        if (!display.isRemoved()) display.discard();
        if (permit instanceof CourseLoan loan) loan.clearSite(owner, reason);
        if (notify && !owner.hasDisconnected()) {
            sync();
            if (permit instanceof CourseLoan loan) {
                CourseLoan.clear(owner);
                if (loan.progress.finished()) RewardPage.finish(owner);
                else owner.sendSystemMessage(RewardPage.text("unfinished", loan.site.stage().code()));
            }
            if (packed) owner.sendOverlayMessage(message("packed", permit.code()));
        }
    }
}
