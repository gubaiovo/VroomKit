package VroomKit.room;

import VroomKit.motion.ShortChassis;
import VroomKit.motion.ShortChassis.Input;
import VroomKit.motion.ShortChassis.State;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import static VroomKit.motion.ShortChassis.MAX_SPEED;

/** Local start poses and timed inputs only. No intermediate positions, heights or collision answers. */
record DriveCourse(String id, State start, List<Control> inputs) {
    private static final int MAX_TICKS = 400;
    private static final Pattern SEGMENT = Pattern.compile("([a-z]+):([1-9][0-9]{0,2})");

    static final DriveCourse GARDEN = course("garden", State.parked(2.5, 1, 10.5, -90),
            "forward:27 right:8 forward:72 brake:10");
    static final List<DriveCourse> PRESETS = List.of(
            GARDEN,
            course("slant", State.parked(6.5, 1, 6, 8.5), "forward:56 brake:10"),
            course("stairs", State.parked(9.5, 1, 5.5, 0), "forward:35 brake:10"),
            course("drop", State.parked(13.25, 2, 7.5, 0), "reverse:28 brake:10"),
            course("corner", State.parked(2.2, 1, 4, -135), "forward:44 reverse:23 brake:10"),
            course("seam", State.parked(1.75, 1, 10.5, 0), "fast:60 brake:10"),
            course("turn", State.parked(8.5, 1, 11, 0), "slow:16 uturn:30 slow:16 brake:10"));

    enum Control {
        FORWARD(cruise(), 0), LEFT(cruise(), -1), RIGHT(cruise(), 1),
        REVERSE(-1, 0), BACKLEFT(-1, -1), BACKRIGHT(-1, 1),
        FAST(1, 0), SLOW(turnThrottle(), 0), UTURN(turnThrottle(), -1), COAST(0, 0), BRAKE(new Input(0, 0, true));

        final Input input;

        Control(double throttle, int steer) {
            this(new Input(throttle, steer, false));
        }

        Control(Input input) {
            this.input = input;
        }

        private static double cruise() {
            return ShortChassis.CRUISE / MAX_SPEED;
        }

        // At full steering lock, half a circle in 30 ticks without reaching the yaw-rate limit.
        private static double turnThrottle() {
            return Math.PI * ShortChassis.MIN_RADIUS / (1.5 * MAX_SPEED);
        }
    }

    static DriveCourse custom(String sequence) {
        return course("custom", GARDEN.start, sequence);
    }

    private static DriveCourse course(String id, State start, String sequence) {
        var inputs = new ArrayList<Control>();
        for (String part : sequence.strip().split(" +")) {
            var m = SEGMENT.matcher(part);
            if (!m.matches()) throw new IllegalArgumentException("Expected action:ticks");
            Control control = Control.valueOf(m.group(1).toUpperCase(Locale.ROOT));
            int count = Integer.parseInt(m.group(2));
            if (inputs.size() + count > MAX_TICKS) throw new IllegalArgumentException("Trial too long");
            for (int i = 0; i < count; i++) inputs.add(control);
        }
        return new DriveCourse(id, start, List.copyOf(inputs));
    }
}
