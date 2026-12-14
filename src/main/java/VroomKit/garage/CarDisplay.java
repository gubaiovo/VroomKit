package VroomKit.garage;

import VroomKit.motion.ShortChassis;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

/** One transient model, from the placement outline through to packing. Never a second copy of the car. */
final class CarDisplay extends Display.ItemDisplay {
    final Vehicle.Spec appearance;

    CarDisplay(ServerLevel level, Vehicle car, ShortChassis.State state) {
        super(EntityTypes.ITEM_DISPLAY, level);
        appearance = car.spec();
        var settings = new CompoundTag();
        settings.putInt("teleport_duration", 1);
        readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), settings));
        Objects.requireNonNull(getSlot(0)).set(GarageDialogs.model(appearance).create());
        snapTo(center(state), rotation(state), 0);
        setGlowingTag(true);
    }

    void moveTo(ShortChassis.State state) {
        setPos(center(state));
        setYRot(rotation(state));
    }

    private static Vec3 center(ShortChassis.State state) {
        return new Vec3(state.x(), state.y() + ShortChassis.HEIGHT / 2, state.z());
    }

    private static float rotation(ShortChassis.State state) {
        return (float) (Math.toDegrees(state.yaw()) + 180);
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
