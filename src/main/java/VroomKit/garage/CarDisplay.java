package VroomKit.garage;

import VroomKit.motion.Rollover;
import VroomKit.motion.ShortChassis;
import com.mojang.math.Transformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** One transient model, from the placement outline through to packing. Never a second copy of the car. */
final class CarDisplay extends Display.ItemDisplay {
    final Vehicle.Spec appearance;
    private float angle;

    CarDisplay(ServerLevel level, Vehicle car, ShortChassis.State state) {
        super(EntityTypes.ITEM_DISPLAY, level);
        appearance = car.spec();
        setRoll(0);
        snapTo(center(state, 0), rotation(state), 0);
        setGlowingTag(true);
    }

    void moveTo(ShortChassis.State state, float roll) {
        setPos(center(state, roll));
        setYRot(rotation(state));
        if (roll != angle) setRoll(roll);
    }

    private void setRoll(float roll) {
        // Entity pitch is clamped to 90 degrees. Rotate the local model, keeping its heading unchanged.
        var rotation = new Quaternionf().rotationX((float) Math.toRadians(roll));
        var settings = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level().registryAccess());
        settings.putInt("teleport_duration", 1);
        settings.putInt("interpolation_duration", 1);
        settings.store("transformation", Transformation.CODEC, new Transformation(null, rotation, null, null));
        settings.store("item", ItemStack.CODEC, GarageDialogs.model(appearance).create());
        readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, level().registryAccess(), settings.buildResult()));
        angle = roll;
    }

    private static Vec3 center(ShortChassis.State state, float roll) {
        return new Vec3(state.x(), state.y() + Rollover.height(roll) / 2, state.z());
    }

    private static float rotation(ShortChassis.State state) {
        return (float) (Math.toDegrees(state.yaw()) + 180);
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
