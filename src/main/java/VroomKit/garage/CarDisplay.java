package VroomKit.garage;

import VroomKit.motion.Rollover;
import VroomKit.motion.ShortChassis;
import VroomKit.workshop.Appearance;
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
    final Appearance appearance;
    private float angle, tilt;

    CarDisplay(ServerLevel level, Vehicle car, ShortChassis.State state) {
        this(level, GarageDialogs.appearance(car.spec()), state);
    }

    CarDisplay(ServerLevel level, Appearance appearance, ShortChassis.State state) {
        super(EntityTypes.ITEM_DISPLAY, level);
        this.appearance = appearance;
        orient(0, 0);
        snapTo(center(state, 0), rotation(state), 0);
        setGlowingTag(true);
    }

    void moveTo(ShortChassis.State state, float roll) {
        setPos(center(state, roll));
        setYRot(rotation(state));
        float pitch = 0;
        if (!state.grounded() && state.speed() > 0 && (state.verticalSpeed() > 0 || tilt != 0)) {
            pitch = Math.clamp((float) Math.toDegrees(Math.atan2(state.verticalSpeed(), state.speed())), -20f, 24f);
        }
        if (roll != angle || pitch != tilt) orient(roll, pitch);
    }

    private void orient(float roll, float pitch) {
        // Entity pitch is clamped to 90 degrees. Rotate the local model, keeping its heading unchanged.
        var rotation = new Quaternionf().rotationX((float) Math.toRadians(roll)).rotateZ((float) Math.toRadians(pitch));
        var settings = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level().registryAccess());
        settings.putInt("teleport_duration", 1);
        settings.putInt("interpolation_duration", 1);
        settings.store("transformation", Transformation.CODEC, new Transformation(null, rotation, null, null));
        settings.store("item", ItemStack.CODEC, appearance.model().create());
        readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, level().registryAccess(), settings.buildResult()));
        angle = roll;
        tilt = pitch;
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
