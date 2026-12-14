package VroomKit.garage;

import VroomKit.control.DriveInput;
import VroomKit.control.DriveStatus;
import VroomKit.control.DriveStatus.Mode;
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
    private State state;
    private Garage.Outing outing;
    private Mode mode = Mode.PREVIEW;
    private UUID token = UUID.randomUUID();
    private int sequence, ticks, silence;
    private ShortChassis.Input controls = STOP;

    DriveSession(Garage garage, ServerPlayer owner, Garage.Key key, DrivingSurface surface,
                 BlockPos support, Direction heading, State state, CarDisplay display) {
        this.garage = garage;
        this.owner = owner;
        this.key = key;
        this.surface = surface;
        this.support = support;
        this.heading = heading;
        this.display = display;
        this.state = state;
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
        if (!valid() || !held()) return;
        if (packet.keys() == PACK && deployed()) end(true);
        else if (packet.keys() == CONFIRM) connect();
        else if (mode == Mode.DRIVE && packet.isMotion()) {
            controls = packet.motion();
            silence = 0;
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
        }
        if (deployed()) change(Mode.DRIVE);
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
        if (!ShortChassis.fits(state, boxes)) {
            owner.sendSystemMessage(message("occupied", display.blockPosition().toShortString()));
            end(true);
            return;
        }
        if (++silence > 4) controls = STOP;
        state = ShortChassis.advance(state, controls, boxes).state();
        display.moveTo(state);
        if (mode == Mode.DRIVE || ticks % 10 == 0) sync();
    }

    private void park() {
        change(Mode.PARK);
        owner.sendOverlayMessage(message("parked", key.id().shortCode(), display.blockPosition().toShortString()));
    }

    private void change(Mode next) {
        mode = next;
        token = UUID.randomUUID();
        controls = STOP;
        sequence = ticks = silence = 0;
        sync();
    }

    void sync() {
        var status = new DriveStatus(token, display.getId(), mode, key.id().shortCode(), heading.getName(),
                (float) state.speed(), owner.distanceTo(display));
        PacketDistributor.sendToPlayer(owner, status);
    }

    void end(boolean notify) {
        if (mode == Mode.END) return;
        DriveServer.remove(surface.level().getServer(), this);
        mode = Mode.END;
        if (notify) sync();
        display.discard();
        if (outing != null && garage.pack(outing) && notify) {
            owner.sendOverlayMessage(message("packed", key.id().shortCode()));
        }
    }
}
