package VroomKit.room;

import VroomKit.motion.Chassis;
import VroomKit.motion.Chassis.Contact;
import VroomKit.motion.Chassis.Frame;
import VroomKit.motion.Chassis.State;
import java.util.List;
import java.util.Set;
import net.minecraft.world.phys.AABB;

/** State and measurements for one run. The same input tape drives the world and the test fixtures. */
final class DriveRun {
    final DriveCourse course;
    private State state;
    private int tick;
    private Set<Contact> previous = Set.of();
    private double distance, slip, maxSpeed, minZ, maxZ;
    private int steps, landings, wallTicks;

    DriveRun(DriveCourse course) {
        this.course = course;
        state = course.start();
        minZ = state.z() - state.halfZ();
        maxZ = state.z() + state.halfZ();
    }

    record Reading(int tick, DriveCourse.Control control, Frame frame, boolean changed) {}

    Reading advance(List<AABB> blocks) {
        if (finished()) throw new IllegalStateException("Trial has finished");
        var control = course.inputs().get(tick);
        var frame = Chassis.advance(state, control.input, blocks);
        state = frame.state();
        var contacts = frame.contacts();
        distance += frame.distance();
        slip += frame.lateralSlip();
        maxSpeed = Math.max(maxSpeed, Math.abs(state.speed()));
        minZ = Math.min(minZ, state.z() - state.halfZ());
        maxZ = Math.max(maxZ, state.z() + state.halfZ());
        if (contacts.contains(Contact.STEP)) steps++;
        if (contacts.contains(Contact.LAND)) landings++;
        if (contacts.contains(Contact.WALL)) wallTicks++;
        boolean changed = tick == 0 || control != course.inputs().get(tick - 1) || !contacts.equals(previous);
        previous = contacts;
        tick++;
        return new Reading(tick, control, frame, changed || finished());
    }

    boolean finished() {
        return tick == course.inputs().size();
    }

    State state() {
        return state;
    }

    record Summary(int ticks, double distance, double slip, double maxSpeed, double spanZ,
                   int steps, int landings, int wallTicks) {}

    Summary summary() {
        return new Summary(tick, distance, slip, maxSpeed, maxZ - minZ, steps, landings, wallTicks);
    }
}
