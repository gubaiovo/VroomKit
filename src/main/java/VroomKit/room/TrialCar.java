package VroomKit.room;

import VroomKit.motion.ShortChassis;
import VroomKit.motion.ShortChassis.State;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import static VroomKit.room.RoomPlan.*;
import static VroomKit.room.RoomSite.error;

/** Server-only trial controller. The client sees one ordinary, interpolated item display. */
final class TrialCar extends Display.ItemDisplay {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int READY_TICKS = 20;
    private static final int PARKED_TICKS = 60;
    private static final double REACH = Math.hypot(BODY_LENGTH, BODY_WIDTH) / 2
            + ShortChassis.MAX_SPEED / ShortChassis.TICKS_PER_SECOND + 0.01;

    private final UUID owner;
    private final RoomSite site;
    private final DriveRun run;

    private TrialCar(RoomSite site, UUID owner, DriveCourse course) {
        super(EntityTypes.ITEM_DISPLAY, site.level());
        this.site = site;
        this.owner = owner;
        this.run = new DriveRun(course);
        // Use the vanilla display's position interpolation between server ticks.
        var settings = new CompoundTag();
        settings.putInt("teleport_duration", 1);
        readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, site.level().registryAccess(), settings));
        Objects.requireNonNull(getSlot(0)).set(ScaleSample.model("test_chassis").create());
        snapTo(center(), rotation(), 0);
    }

    static void start(RoomSite site, ServerPlayer player, DriveCourse course) throws CommandSyntaxException {
        site.checkLayout();
        var car = new TrialCar(site, player.getUUID(), course);
        if (!ShortChassis.fits(course.start(), car.nearby())) throw error("trial_blocked");
        stop(player);
        if (!site.level().addFreshEntity(car)) throw error("trial_blocked");
        player.sendSystemMessage(message("start", car.title()));
    }

    static int stop(ServerPlayer player) {
        var active = player.level().getEntitiesOfClass(TrialCar.class, player.getBoundingBox().inflate(64),
                car -> car.owner.equals(player.getUUID()));
        active.forEach(TrialCar::discard);
        return active.size();
    }

    @Override
    public void tick() {
        super.tick();
        var server = site.level().getServer();
        var player = server.getPlayerList().getPlayer(owner);
        if (player == null || player.level() != site.level() || server.isPublished() || !server.isSingleplayer()) {
            discard();
            return;
        }
        try {
            site.requireLoaded(player, false);
        } catch (CommandSyntaxException unavailable) {
            stopWith(player, "outside");
            return;
        }

        if (run.finished()) {
            if (tickCount >= READY_TICKS + run.course.inputs().size() + PARKED_TICKS) discard();
            return;
        }
        if (tickCount <= READY_TICKS) return;
        var boxes = nearby();
        if (!ShortChassis.fits(run.state(), boxes)) {
            stopWith(player, "blocked");
            return;
        }
        var reading = run.advance(boxes);
        if (!inside(run.state())) {
            stopWith(player, "outside");
            return;
        }
        setPos(center());
        setYRot(rotation());
        record(reading);
        if (run.finished()) {
            var state = run.state();
            var stats = run.summary();
            player.sendSystemMessage(message("end", title(), stats.ticks(), number(stats.distance()),
                    number(stats.maxSpeed()), number(state.x()), number(state.y()), number(state.z())));
            player.sendSystemMessage(message("contacts", stats.steps(), stats.landings(), stats.wallTicks(),
                    number(stats.slip()), number(stats.spanZ())));
            if (!state.grounded() || Math.abs(state.speed()) > 1e-6) discard();
        }
    }

    /** Live block shapes, in room coordinates. The query covers the whole next tick, not just the current pose. */
    private List<AABB> nearby() {
        var origin = site.origin();
        var s = run.state();
        var query = new AABB(Math.max(0, s.x() - REACH), s.y() - 1, Math.max(0, s.z() - REACH),
                Math.min(WIDTH, s.x() + REACH), s.y() + ShortChassis.MAX_STEP + BODY_HEIGHT + 0.01,
                Math.min(DEPTH, s.z() + REACH)).move(origin);
        var boxes = new ArrayList<AABB>();
        for (var shape : site.level().getBlockCollisions(null, query)) {
            shape.forAllBoxes((x1, y1, z1, x2, y2, z2) -> boxes.add(new AABB(
                    x1 - origin.getX(), y1 - origin.getY(), z1 - origin.getZ(),
                    x2 - origin.getX(), y2 - origin.getY(), z2 - origin.getZ())));
        }
        return boxes;
    }

    private static boolean inside(State s) {
        return s.x() - s.halfX() >= 0 && s.x() + s.halfX() <= WIDTH
                && s.z() - s.halfZ() >= 0 && s.z() + s.halfZ() <= DEPTH
                && s.y() >= 1 && s.y() + BODY_HEIGHT <= HEIGHT;
    }

    private Vec3 center() {
        var s = run.state();
        return Vec3.atLowerCornerOf(site.origin()).add(s.x(), s.y() + BODY_HEIGHT / 2, s.z());
    }

    private float rotation() {
        // The model points along +X. Vanilla item displays apply an additional half turn.
        return (float) (Math.toDegrees(run.state().yaw()) + 180);
    }

    private void record(DriveRun.Reading reading) {
        if (!reading.changed() && !LOG.isDebugEnabled()) return;
        var s = run.state();
        var line = String.format(Locale.ROOT,
                "VroomKit trial=%s tick=%d input=%s local=%.5f,%.5f,%.5f yaw=%.4f speed=%.5f vy=%.5f grounded=%s contact=%s",
                run.course.id(), reading.tick(), reading.control(), s.x(), s.y(), s.z(), Math.toDegrees(s.yaw()),
                s.speed(), s.verticalSpeed(), s.grounded(), reading.frame().contacts().stream().sorted().toList());
        if (reading.changed()) LOG.info(line);
        else LOG.debug(line);
    }

    private Component title() {
        return message(run.course.id());
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("vroomkit.trial." + key, args);
    }

    private void stopWith(ServerPlayer player, String key) {
        player.sendSystemMessage(message(key));
        discard();
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
