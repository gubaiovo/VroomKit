package VroomKit.garage;

import VroomKit.control.ControlBuffer;
import VroomKit.control.DriveInput;
import VroomKit.control.DriveStatus;
import VroomKit.control.DriveStatus.Mode;
import VroomKit.control.DrivingRange;
import VroomKit.control.DrivingRange.Signal;
import VroomKit.motion.ShortChassis;
import VroomKit.motion.ShortChassis.State;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import static VroomKit.control.DriveInput.*;
import static VroomKit.garage.CarKit.message;

final class DriveSession {
    private static final ShortChassis.Input STOP = new ShortChassis.Input(0, 0, true);
    private final Garage garage;
    final ServerPlayer owner;
    final Garage.Key key;
    private final DrivingSurface surface;
    private final BlockPos support;
    private final Direction heading;
    private final CarDisplay display;
    private final CarRecovery recovery;
    private State state;
    private Garage.Outing outing;
    private Mode mode = Mode.PREVIEW;
    private UUID token = UUID.randomUUID();
    private int sequence, ticks, visibility;
    private Signal signal = Signal.CLEAR;
    private final ControlBuffer controls = new ControlBuffer();

    DriveSession(Garage garage, ServerPlayer owner, Garage.Key key, DrivingSurface surface,
                 BlockPos support, Direction heading, State state, CarDisplay display) {
        this.garage = garage;
        this.owner = owner;
        this.key = key;
        this.surface = surface;
        this.support = support;
        this.heading = heading;
        this.display = display;
        this.recovery = new CarRecovery(owner, surface, display);
        this.state = state;
    }

    boolean parkedOn(BlockPos tray, Vehicle.Id car) {
        return deployed() && (car == null || car.equals(key.id()))
                && recovery.condition() == DriveStatus.Condition.UPRIGHT && !display.isRemoved()
                && StopLight.contains(tray, state);
    }

    boolean deployed() {
        return outing != null && garage.active(outing);
    }

    void input(DriveInput packet) {
        if (!packet.validAfter(token, sequence)) return;
        sequence = packet.sequence();
        if (packet.keys() == EXIT) {
            if (mode == Mode.PREVIEW) end(true);
            else if (mode == Mode.DRIVE) park();
            return;
        }
        if (!valid()) return;
        if (!held()) {
            if (packet.keys() == PACK || packet.keys() == CONFIRM) {
                owner.sendOverlayMessage(message("wrong_kit", key.id().shortCode()));
            }
            return;
        }
        if (packet.keys() == PACK && deployed()) end(true);
        else if (packet.keys() == CONFIRM) connect();
        else if (mode == Mode.DRIVE && packet.keys() == SUSPEND) controls.suspend();
        else if (mode == Mode.DRIVE && packet.keys() == TIP && !signal.braking()) recovery.tip(state);
        else if (mode == Mode.DRIVE && packet.keys() == RECOVER && !signal.braking()) {
            controls.suspend();
            state = recovery.reset(state, garage.range().blocks());
        }
        else if (mode == Mode.DRIVE && packet.isMotion()) {
            visibility = packet.keys() & (NO_VIEW | VIEW_EDGE);
            controls.offer(packet);
        }
    }

    void connect() {
        if (mode == Mode.DRIVE || !valid() || !held()) return;
        if (mode == Mode.PREVIEW) {
            var checked = surface.placement(owner, support, heading, display);
            if (!state.equals(checked)) {
                if (checked != null) owner.sendOverlayMessage(message("occupied", support.toShortString()));
                end(true);
                return;
            }
            try {
                var car = garage.resolveKey(owner.getUUID(), key);
                if (!car.spec().equals(display.appearance)) {
                    owner.sendOverlayMessage(message("stale"));
                    end(true);
                    return;
                }
                outing = garage.deploy(owner.getUUID(), key);
            } catch (IllegalArgumentException stale) {
                owner.sendOverlayMessage(message("stale"));
                end(true);
                return;
            }
            display.setGlowingTag(false);
            recovery.remember(state);
        }
        if (!deployed()) return;
        if (!garage.range().reconnect(owner.distanceTo(display)) || !tracked()
                || !surface.ready(state.x(), state.z())) {
            change(Mode.PARK);
            owner.sendOverlayMessage(message("closer", display.blockPosition().toShortString()));
            return;
        }
        change(Mode.DRIVE);
    }

    private boolean tracked() {
        return surface.level().getChunkSource().chunkMap.getPlayersWatching(display).contains(owner);
    }

    private Signal signal(ShortChassis.Input input) {
        if (signal.braking()) return signal;
        double direction = Math.signum(state.speed() == 0 ? input.throttle() : state.speed());
        boolean ready = visibility != NO_VIEW && tracked()
                && surface.visibleAhead(owner, state, direction * DrivingRange.brakeAhead(state.speed()));
        boolean ahead = ready && visibility != VIEW_EDGE
                && surface.visibleAhead(owner, state, direction * DrivingRange.WARNING);
        return garage.range().signal(owner.distanceTo(display), state.speed(), ready, ahead);
    }

    private boolean valid() {
        return owner.level() == surface.level() && !owner.hasDisconnected() && DriveServer.allowed(owner)
                && !display.isRemoved() && (mode == Mode.PREVIEW || deployed());
    }

    private boolean held() {
        return key.equals(CarKit.read(owner.getMainHandItem()));
    }

    void tick() {
        if (!valid()) {
            end(!owner.hasDisconnected());
            return;
        }
        ticks++;
        if (mode == Mode.PREVIEW) {
            if (!held() || ticks >= 200) end(true);
            return;
        }
        if (mode == Mode.DRIVE && !held()) park();
        if (!surface.ready(state.x(), state.z()) || !surface.inside(state)) {
            end(true);
            return;
        }
        var boxes = surface.nearby(state);
        var input = mode == Mode.DRIVE ? controls.step() : STOP;
        if (controls.disconnected()) park();
        if (mode == Mode.DRIVE) {
            signal = signal(input);
            if (signal.braking()) input = STOP;
        }
        var next = recovery.advance(state, input, boxes);
        if (!surface.inside(next) || !surface.ready(next.x(), next.z())) {
            // A chunk can leave simulation between ticks. Never move the entity into it.
            end(true);
            return;
        }
        if (!state.equals(next)) recovery.remember(next);
        state = next;
        display.moveTo(state, recovery.rollAngle());
        if (mode == Mode.DRIVE || ticks % 10 == 0) sync();
    }

    private void park() {
        change(Mode.PARK);
        owner.sendOverlayMessage(message("parked", key.id().shortCode(), display.blockPosition().toShortString()));
    }

    private void change(Mode next) {
        mode = next;
        token = UUID.randomUUID();
        controls.reset();
        visibility = 0;
        signal = Signal.CLEAR;
        sequence = ticks = 0;
        sync();
    }

    void sync() {
        var status = new DriveStatus(token, display.getId(), mode, key.id().shortCode(), heading.getName(),
                (float) state.speed(), owner.distanceTo(display), controls.needsNeutral(), garage.range().blocks(), signal,
                recovery.condition(), recovery.lastSafe());
        PacketDistributor.sendToPlayer(owner, status);
    }

    void end(boolean notify) {
        if (mode == Mode.END) return;
        DriveServer.remove(surface.level().getServer(), this);
        mode = Mode.END;
        // Retire the token before sending packets. A disappearing connection cannot strand the car.
        boolean packed = outing != null && garage.pack(outing);
        if (!display.isRemoved()) display.discard();
        if (notify && !owner.hasDisconnected()) {
            sync();
            if (packed) owner.sendOverlayMessage(message("packed", key.id().shortCode()));
        }
    }
}
