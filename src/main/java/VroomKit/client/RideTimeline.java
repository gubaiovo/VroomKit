package VroomKit.client;

import VroomKit.ride.RidePose;
import java.util.ArrayDeque;

/** Playout follows the ride clock, independent of the client's partial tick and the packet delivery phase. */
final class RideTimeline {
    static final long TICK_NS = 50_000_000L;
    private static final double DELAY = 1.65; // one interval to interpolate, plus 32.5 ms for late delivery
    private static final int LIMIT = 6;

    record Sample(RidePose pose, long from, long to, float fraction) {}
    private record Point(long tick, RidePose pose) {}
    private final ArrayDeque<Point> future = new ArrayDeque<>();
    private Point left, latest;
    private double cursor;
    private long lastFrame, received;

    void clear() {
        latest = left = null;
        future.clear();
    }

    boolean push(long tick, RidePose pose, long now, boolean reset) {
        if (latest != null && tick <= latest.tick) return false;
        var point = new Point(tick, pose);
        if (latest == null || reset || tick - latest.tick > LIMIT || now - received > LIMIT * TICK_NS) {
            future.clear();
            left = point;
            cursor = tick - DELAY;
            lastFrame = now;
        } else {
            future.addLast(point);
            while (future.size() > LIMIT) left = future.removeFirst();
        }
        latest = point;
        received = now;
        return true;
    }

    Sample sample(long now, boolean paused) {
        if (latest == null) throw new IllegalStateException("No ride samples");
        double elapsed = Math.max(0, now - lastFrame) / (double) TICK_NS;
        lastFrame = Math.max(lastFrame, now);
        if (!paused) {
            // Leave normal packet jitter alone. Gently follow sustained drift without rewinding or predicting.
            double target = latest.tick + (now - received) / (double) TICK_NS - DELAY;
            double error = target - (cursor + elapsed);
            double drift = error - Math.clamp(error, -.4, .4);
            double rate = 1 + Math.clamp(drift * .25, -.12, .12);
            cursor = Math.min(latest.tick, cursor + elapsed * rate);
        }
        while (!future.isEmpty() && future.getFirst().tick <= cursor) left = future.removeFirst();
        if (future.isEmpty() || cursor <= left.tick) return new Sample(left.pose, left.tick, left.tick, 0);
        var right = future.getFirst();
        float fraction = (float) ((cursor - left.tick) / (right.tick - left.tick));
        return new Sample(left.pose.between(right.pose, fraction), left.tick, right.tick, fraction);
    }
}
