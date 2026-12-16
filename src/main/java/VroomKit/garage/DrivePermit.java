package VroomKit.garage;

import VroomKit.control.DrivingRange;
import VroomKit.motion.Chassis.State;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;

import static VroomKit.garage.CarKit.message;

/** The controller decides whether an outing is valid. Only a paired box can change garage ownership state. */
sealed interface DrivePermit permits DrivePermit.Owned, CourseLoan {
    String code();
    DrivingRange range();
    boolean held(ServerPlayer owner);
    boolean launch(ServerPlayer owner, DrivingSurface surface, CarDisplay display, State state);
    boolean deployed();
    boolean retire();

    final class Owned implements DrivePermit {
        private final Garage garage;
        final Garage.Key key;
        private final BlockPos support;
        private final Direction heading;
        private Garage.Outing outing;

        Owned(Garage garage, Garage.Key key, BlockPos support, Direction heading) {
            this.garage = garage;
            this.key = key;
            this.support = support;
            this.heading = heading;
        }

        @Override public String code() { return key.id().shortCode(); }
        @Override public DrivingRange range() { return garage.range(); }
        @Override public boolean held(ServerPlayer owner) { return key.equals(CarKit.read(owner.getMainHandItem())); }
        @Override public boolean deployed() { return outing != null && garage.active(outing); }
        @Override public boolean retire() { return outing != null && garage.pack(outing); }

        @Override public boolean launch(ServerPlayer owner, DrivingSurface surface, CarDisplay display, State state) {
            var checked = surface.placement(owner, support, heading, display, state.tuning());
            if (!state.equals(checked)) {
                if (checked != null) owner.sendOverlayMessage(message("occupied", support.toShortString()));
                return false;
            }
            try {
                var car = garage.resolveKey(owner.getUUID(), key);
                if (!GarageDialogs.appearance(car.spec()).equals(display.appearance)) {
                    owner.sendOverlayMessage(message("stale"));
                    return false;
                }
                outing = garage.deploy(owner.getUUID(), key);
                return true;
            } catch (IllegalArgumentException stale) {
                owner.sendOverlayMessage(message("stale"));
                return false;
            }
        }
    }
}
