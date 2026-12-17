package VroomKit.client;

import VroomKit.ride.RidePose;
import VroomKit.ride.RideStatus;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.phys.Vec3;

/** Opt-in local timing capture. Positions are relative to the launch point, with no player or save identifiers. */
final class RideTrace {
    private static final boolean ENABLED = Boolean.getBoolean("vroomkit.traceRide");
    private static final int MAX_ROWS = 32_000;
    private static BufferedWriter out;
    private static int rows;
    private static long start, arrival, frameTime, previous;
    private static boolean onboard;
    private static RideTimeline.Sample sample;
    private static Vec3 ideal, clipped;

    private RideTrace() {}

    static void received(RideStatus ride, long now) {
        if (!ENABLED || rows >= MAX_ROWS) return;
        try {
            if (out == null) {
                var logs = Files.createDirectories(Path.of("logs"));
                out = Files.newBufferedWriter(Files.createTempFile(logs, "vroomkit-ride-", ".csv"));
                out.write("event,kind,ns,tick,arrival_ns,reset,onboard,frame_ns,from,to,fraction,"
                        + "seat_x,seat_y,seat_z,target_x,target_y,target_z,clipped_x,clipped_y,clipped_z,eye_x,eye_y,eye_z\n");
                start = now;
            }
            arrival = now - start;
            write("state," + ride.kind() + "," + arrival + "," + ride.tick() + "," + arrival + ","
                    + ride.reset() + ",,,,,,,,,,,,,,,,,");
        } catch (IOException failed) {
            disable(failed);
        }
    }

    static void camera(long now, RideTimeline.Sample pose, boolean aboard, RideCamera camera) {
        if (out == null) return;
        frameTime = now;
        onboard = aboard;
        sample = pose;
        ideal = camera.target();
        clipped = camera.clipped();
    }

    static void extracted(RideStatus ride, RidePose pose, Vec3 eye) {
        if (out == null || sample == null) return;
        long delta = previous == 0 ? 0 : frameTime - previous;
        previous = frameTime;
        var origin = ride.anchor();
        try {
            write("frame," + ride.kind() + "," + (frameTime - start) + "," + ride.tick() + "," + arrival + ","
                    + ride.reset() + "," + onboard + "," + delta + "," + sample.from() + "," + sample.to()
                    + "," + sample.fraction() + xyz(ride.kind().seat(pose), origin) + xyz(ideal, origin)
                    + xyz(clipped, origin) + xyz(eye, origin));
        } catch (IOException failed) {
            disable(failed);
        }
    }

    private static String xyz(Vec3 point, Vec3 origin) {
        return "," + (point.x - origin.x) + "," + (point.y - origin.y) + "," + (point.z - origin.z);
    }

    private static void write(String line) throws IOException {
        out.write(line);
        out.newLine();
        if (++rows >= MAX_ROWS) reset();
    }

    static void reset() {
        var recording = out;
        out = null;
        sample = null;
        previous = 0;
        if (recording != null) {
            try {
                recording.close();
            } catch (IOException failed) {
                disable(failed);
            }
        }
    }

    private static void disable(IOException failed) {
        rows = MAX_ROWS;
        reset();
        System.getLogger("vroomkit").log(System.Logger.Level.WARNING, "Could not record ride timing", failed);
    }
}
