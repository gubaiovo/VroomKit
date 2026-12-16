package VroomKit.control;

import VroomKit.motion.Chassis;
import VroomKit.motion.Tuning;
import java.util.ArrayDeque;

/** Main-thread buffer for two clocks at 20 Hz. Never advances the car twice in one world tick. */
public final class ControlBuffer {
    private static final int MAX_PENDING = 4;
    private static final int TIMEOUT = 4;
    private static final int DISCONNECT = Chassis.TICKS_PER_SECOND;
    private static final Chassis.Input STOP = new Chassis.Input(0, 0, true);

    private final ArrayDeque<Chassis.Input> pending = new ArrayDeque<>();
    private Chassis.Input last = STOP;
    private boolean neutralRequired;
    private boolean primed;
    private int silence;

    public void offer(DriveInput sample) { offer(sample, Tuning.Drive.EVEN); }

    public void offer(DriveInput sample, Tuning.Drive gear) {
        if (!sample.isMotion()) throw new IllegalArgumentException("Expected a driving sample");
        silence = 0;
        if (neutralRequired) {
            int directions = DriveInput.FORWARD | DriveInput.REVERSE | DriveInput.LEFT | DriveInput.RIGHT;
            if ((sample.keys() & directions) != 0) return;
            neutralRequired = false;
        }
        // A backlog is stale. Drop it rather than replaying a burst after a stall.
        if (pending.size() == MAX_PENDING) pending.clear();
        pending.addLast(sample.motion(gear));
    }

    public void suspend() {
        reset();
        neutralRequired = true;
    }

    public void reset() {
        pending.clear();
        last = STOP;
        silence = 0;
        neutralRequired = false;
        primed = false;
    }

    public Chassis.Input step() {
        if (++silence > TIMEOUT) {
            pending.clear();
            neutralRequired = true;
            last = STOP;
        }
        // Keep one spare sample for jitter between the render thread and integrated server.
        if (!primed && pending.size() >= 2) primed = true;
        if (primed && !pending.isEmpty()) last = pending.removeFirst();
        return last;
    }

    public boolean disconnected() {
        return silence >= DISCONNECT;
    }

    public boolean needsNeutral() {
        return neutralRequired;
    }
}
