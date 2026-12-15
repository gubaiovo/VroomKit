package VroomKit.motion;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.phys.AABB;

/** One authoritative 20 Hz step. Distances are blocks, speeds are blocks/s, yaw is +X towards +Z. */
public final class ShortChassis {
    public static final double LENGTH = 0.50;
    public static final double WIDTH = 0.30;
    public static final double HEIGHT = 0.25;
    public static final double MAX_STEP = 0.50;
    public static final double MAX_SPEED = 4.5;
    public static final double CRUISE = 3.0;
    public static final int TICKS_PER_SECOND = 20;

    // Wheel centres in the short model are 4.70 model units apart (16 units per block).
    public static final double WHEELBASE = 4.70 / 16;
    public static final double HALF_TRACK = 1.945 / 16;
    public static final double MIN_RADIUS = WHEELBASE / Math.tan(Math.toRadians(22.5));
    private static final double MAX_YAW_RATE = Math.toRadians(225);
    private static final double ACCELERATION = 6;
    private static final double BRAKING = 10;
    private static final double COAST = 1.8;
    private static final double GRAVITY = 16;
    private static final double LAUNCH_SPEED = 3.6;
    private static final int SUBSTEPS = 8;
    private static final double DT = 1.0 / (TICKS_PER_SECOND * SUBSTEPS);
    static final double EPS = 1e-9;

    private ShortChassis() {}

    public record Input(double throttle, double steering, boolean brake) {
        public Input {
            if (!(Math.abs(throttle) <= 1 && Math.abs(steering) <= 1)) {
                throw new IllegalArgumentException("Throttle and steering must be in [-1, 1]");
            }
        }
    }

    /** (x, y, z) is the bottom centre. Positive steering turns right when moving forward. */
    public record State(double x, double y, double z, double yaw, double speed, double verticalSpeed, boolean grounded) {
        public State {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(yaw)
                    || !(Math.abs(speed) <= MAX_SPEED) || !Double.isFinite(verticalSpeed)
                    || verticalSpeed > MAX_SPEED / 2 || grounded && verticalSpeed != 0) {
                throw new IllegalArgumentException("Invalid chassis state");
            }
        }

        public static State parked(double x, double y, double z, double degrees) {
            return new State(x, y, z, Math.toRadians(degrees), 0, 0, true);
        }

        public double halfX() {
            return Footprint.at(yaw).halfX();
        }

        public double halfZ() {
            return Footprint.at(yaw).halfZ();
        }
    }

    public enum Contact { STEP, WALL, SLIDE, TURN_LIMIT, LOW_CEILING, TAKEOFF, AIR, LAND }

    /** Only a real lid can supply this marker. Other slabs and stairs never impart lift. */
    public record Lip(int x, int y, int z, int dx, int dz) {
        public Lip {
            if (Math.abs((long) dx) + Math.abs((long) dz) != 1) throw new IllegalArgumentException("Not horizontal");
        }

        private double progress(double px, double pz) {
            return (px - x - .5) * dx + (pz - z - .5) * dz;
        }

        private boolean crossed(double beforeX, double beforeZ, double px, double py, double pz, double yaw) {
            double release = .5 + LENGTH / 2 - .02;
            double offset = (px - x - .5) * dz - (pz - z - .5) * dx;
            return Math.abs(py - y - .5) < EPS && Math.abs(offset) <= .5 - WIDTH / 2
                    && Math.cos(yaw) * dx + Math.sin(yaw) * dz >= .95
                    && progress(beforeX, beforeZ) < release && progress(px, pz) >= release;
        }
    }

    public record Frame(State state, Set<Contact> contacts, double distance, double lateralSlip, double rise) {}

    /** Conservative level-ground stopping distance for the same brake used by drive(). */
    public static double stoppingDistance(double speed) {
        return speed * speed / (2 * BRAKING);
    }

    public static boolean fits(State state, List<AABB> blocks) {
        return clear(Footprint.at(state.yaw), state.x, state.z, state.y, state.y + HEIGHT, blocks);
    }

    /** Recovery requires support directly under all four wheel centres, not just a corner of the body. */
    public static boolean stable(State s, List<AABB> blocks) {
        if (!s.grounded || !fits(s, blocks)) return false;
        var body = Footprint.at(s.yaw);
        for (int i = 0; i < 4; i++) {
            double along = (i & 1) == 0 ? -WHEELBASE / 2 : WHEELBASE / 2;
            double across = (i & 2) == 0 ? -HALF_TRACK : HALF_TRACK;
            double x = s.x + along * body.cos() - across * body.sin();
            double z = s.z + along * body.sin() + across * body.cos();
            boolean supported = false;
            for (var box : blocks) {
                if (Math.abs(box.maxY - s.y) < EPS && x >= box.minX && x <= box.maxX
                        && z >= box.minZ && z <= box.maxZ) {
                    supported = true;
                    break;
                }
            }
            if (!supported) return false;
        }
        return true;
    }

    private static boolean clear(Footprint body, double x, double z, double bottom, double top, List<AABB> blocks) {
        for (var box : blocks) {
            if (box.maxY > bottom + EPS && box.minY < top - EPS && body.overlaps(x, z, box)) return false;
        }
        return true;
    }

    /** Supply nearby collision boxes, including support below and clearance above a full step. */
    public static Frame advance(State start, Input input, List<AABB> blocks) {
        return advance(start, input, blocks, Tires.Grip.ROAD_FIRM);
    }

    public static Frame advance(State start, Input input, List<AABB> blocks, Tires.Grip grip) {
        return advance(start, input, blocks, grip, null);
    }

    public static Frame advance(State start, Input input, List<AABB> blocks, Tires.Grip grip, Lip lip) {
        if (!fits(start, blocks)) throw new IllegalArgumentException("Blocked starting position");
        var step = new Step(start, blocks);
        for (int i = 0; i < SUBSTEPS; i++) step.move(input, grip, lip);
        return step.finish();
    }

    private static double drive(double speed, Input input, Tires.Grip grip) {
        boolean reversing = speed * input.throttle < 0;
        double limit = (input.throttle < 0 ? MAX_SPEED / 2 : MAX_SPEED) * grip.speed;
        double target = input.brake || reversing ? 0 : input.throttle * limit;
        double rate = input.brake || reversing ? BRAKING : input.throttle == 0 ? COAST : ACCELERATION * grip.acceleration;
        return speed + Math.clamp(target - speed, -rate * DT, rate * DT);
    }

    // Mutable only for the substeps of this tick. No state belongs to a client frame or a shared world cache.
    private static final class Step {
        final List<AABB> blocks;
        final EnumSet<Contact> contacts = EnumSet.noneOf(Contact.class);
        double x, y, z, yaw, speed, vy;
        double distance, slip, rise;
        boolean grounded;
        Footprint body;

        Step(State start, List<AABB> blocks) {
            this.blocks = blocks;
            x = start.x;
            y = start.y;
            z = start.z;
            yaw = start.yaw;
            speed = start.speed;
            vy = start.verticalSpeed;
            body = Footprint.at(yaw);
            grounded = start.grounded && floor() >= y - EPS;
        }

        void move(Input input, Tires.Grip grip, Lip lip) {
            double direction = yaw;
            if (grounded) {
                speed = drive(speed, input, grip);
                double turnRate = Math.clamp(speed / MIN_RADIUS, -MAX_YAW_RATE, MAX_YAW_RATE);
                double change = input.steering * grip.steering * turnRate * DT;
                if (change != 0) {
                    var next = Footprint.at(yaw + change);
                    // Each substep rotates at most 1.41 degrees. Do not pivot through a wall.
                    if (clear(next, x, z, y, y + HEIGHT, blocks)
                            && clear(Footprint.at(yaw + change / 2), x, z, y, y + HEIGHT, blocks)) {
                        direction += change / 2;
                        yaw += change;
                        body = next;
                    } else {
                        contacts.add(Contact.TURN_LIMIT);
                    }
                }
            }
            if (speed != 0) {
                double cx = Math.cos(direction);
                double cz = Math.sin(direction);
                double beforeX = x, beforeZ = z;
                translate(cx * speed * DT, cz * speed * DT);
                double dx = x - beforeX, dz = z - beforeZ;
                distance += Math.hypot(dx, dz);
                double lateral = Math.abs(dz * cx - dx * cz);
                if (lateral > EPS) {
                    slip += lateral;
                    contacts.add(Contact.SLIDE);
                }
                if (Math.abs(dx) + Math.abs(dz) < EPS) speed = 0;
                if (lip != null && grounded && !input.brake && speed >= LAUNCH_SPEED
                        && lip.crossed(beforeX, beforeZ, x, y, z, yaw)) {
                    // The lip redirects the existing velocity through 30 degrees. No speed boost.
                    vy = speed * .5;
                    speed *= Math.sqrt(.75);
                    grounded = false;
                    contacts.add(Contact.TAKEOFF);
                }
            }
            settle();
        }

        private void translate(double dx, double dz) {
            // A step and two independent wall normals can be resolved in the same substep.
            for (int pass = 0; pass < 3; pass++) {
                var hit = firstHit(dx, dz, y);
                if (hit == null) {
                    x += dx;
                    z += dz;
                    return;
                }
                x += dx * hit.fraction();
                z += dz * hit.fraction();
                dx *= 1 - hit.fraction();
                dz *= 1 - hit.fraction();
                if (grounded && hit.top() > y + EPS && hit.top() - y + rise <= MAX_STEP + EPS) {
                    if (clear(body, x, z, y, hit.top() + HEIGHT, blocks)) {
                        var above = firstHit(dx, dz, hit.top());
                        if (above == null || above.fraction() > EPS) {
                            rise += hit.top() - y;
                            y = hit.top();
                            contacts.add(Contact.STEP);
                            continue;
                        }
                    } else {
                        contacts.add(Contact.LOW_CEILING);
                    }
                }
                contacts.add(Contact.WALL);
                // Keep only motion tangent to the contact. A second wall can clip it again.
                double normal = dx * hit.normalX() + dz * hit.normalZ();
                dx -= normal * hit.normalX();
                dz -= normal * hit.normalZ();
                if (Math.abs(dx) + Math.abs(dz) < EPS) return;
            }
        }

        private Footprint.Hit firstHit(double dx, double dz, double bottom) {
            Footprint.Hit first = null;
            for (var box : blocks) {
                if (box.maxY <= bottom + EPS || box.minY >= bottom + HEIGHT - EPS) continue;
                var hit = body.sweep(x, z, dx, dz, box);
                if (hit != null && (first == null || hit.fraction() < first.fraction())) first = hit;
            }
            return first;
        }

        private double floor() {
            double highest = Double.NEGATIVE_INFINITY;
            for (var box : blocks) {
                if (box.maxY <= y + EPS && box.maxY > highest && body.overlaps(x, z, box)) highest = box.maxY;
            }
            return highest;
        }

        private void settle() {
            double floor = floor();
            vy = Math.max(-12, vy - GRAVITY * DT);
            if (vy > 0) {
                double next = y + vy * DT;
                for (var box : blocks) {
                    if (box.minY >= y + HEIGHT - EPS && box.minY < next + HEIGHT && body.overlaps(x, z, box)) {
                        next = Math.max(y, box.minY - HEIGHT);
                        vy = 0;
                        contacts.add(Contact.LOW_CEILING);
                    }
                }
                y = next;
                contacts.add(Contact.AIR);
                grounded = false;
                return;
            }
            // Follow a carpet edge without a false jump. Larger drops have a real airborne phase.
            if (floor >= y + vy * DT - EPS || (grounded && y - floor <= 1.0 / 16 + EPS)) {
                if (!grounded) contacts.add(Contact.LAND);
                y = floor;
                vy = 0;
                grounded = true;
            } else {
                contacts.add(Contact.AIR);
                y += vy * DT;
                grounded = false;
            }
        }

        Frame finish() {
            var state = new State(x, y, z, Math.IEEEremainder(yaw, 2 * Math.PI), speed, vy, grounded);
            return new Frame(state, Set.copyOf(contacts), distance, slip, rise);
        }
    }
}
