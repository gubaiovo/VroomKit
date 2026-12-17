package VroomKit.client;

import VroomKit.ride.RideKind;
import VroomKit.ride.RidePose;
import VroomKit.ride.RideStatus;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static VroomKit.client.RideTimeline.TICK_NS;
import static org.junit.jupiter.api.Assertions.*;

class RideTimelineTest {
    private static RidePose point(double z) {
        return new RidePose(new Vec3(0, 3, z), 0, 0, 0, .18, RidePose.State.FLY);
    }

    @Test void oneFrameLateCannotReverseAnySeatOrCameraAtEitherFrameCap() {
        for (int fps : new int[]{60, 120}) for (var kind : RideKind.values()) for (boolean onboard : new boolean[]{true, false}) {
            var timeline = new RideTimeline();
            var token = UUID.randomUUID();
            int frames = fps / 20;
            double lastSeat = 0, lastEye = 0;
            for (int i = 0; i < 40 * frames; i++) {
                long now = Math.round(i * TICK_NS / (double) frames);
                int tick = i / frames;
                if (i % frames == (tick % 3 == 1 ? 1 : 0)) {
                    assertTrue(timeline.push(tick, point(tick * .18), now, tick == 0));
                }
                var sample = timeline.sample(now, false);
                var pose = sample.pose();
                var status = new RideStatus(token, kind, Vec3.ZERO, 0, pose, tick, false, false);
                var seat = kind.seat(pose);
                var eye = RideCamera.desired(status, pose, seat, onboard).position();
                if (tick >= 3) {
                    assertEquals(.18 / frames, seat.z - lastSeat, 1e-6);
                    assertEquals(.18 / frames, eye.z - lastEye, 1e-6);
                    assertTrue(tick - sample.to() <= 1);
                }
                lastSeat = seat.z;
                lastEye = eye.z;
            }
        }
    }

    @Test void staleBurstAndStarvationStayBoundedUntilFreshSamplesArrive() {
        var track = new RideTimeline();
        track.push(21, point(0), 0, true);
        track.push(22, point(1), TICK_NS, false);
        assertFalse(track.push(21, point(77), TICK_NS, true));
        assertFalse(track.push(22, point(78), TICK_NS, false));
        assertEquals(1, track.sample(5 * TICK_NS, false).pose().at().z, 1e-8);
        for (int i = 23; i <= 40; i++) track.push(i, point(i - 21), 5 * TICK_NS, false);
        var after = track.sample(5 * TICK_NS, false);
        assertTrue(after.from() >= 34);
        assertTrue(after.pose().at().z <= 19);
        assertEquals(19, track.sample(30 * TICK_NS, false).pose().at().z, 1e-8);
    }

    @Test void pauseShortRecoverAndChangedRideNeverBlendDifferentPositions() {
        var t = new RideTimeline();
        t.push(0, point(0), 0, true);
        t.push(1, point(1), TICK_NS, false);
        var before = t.sample(2 * TICK_NS, false);
        assertEquals(before, t.sample(4 * TICK_NS, true));
        t.push(2, point(.05), 4 * TICK_NS, true);
        assertEquals(point(.05), t.sample(4 * TICK_NS, false).pose());
        t.clear();
        t.push(0, point(-45), 6 * TICK_NS, true);
        assertEquals(point(-45), t.sample(6 * TICK_NS, false).pose());
    }

    @Test void aLowCeilingHidesTheKartDriverUntilThereIsRoomToSeePastTheirHead() {
        var camera = new RideCamera();
        for (double clipped : new double[]{2.69, 3.30}) {
            camera.reset();
            camera.distance(RideKind.KART, 4.22, clipped, TICK_NS);
            assertTrue(camera.close());
            for (int i = 2; i < 20; i++) {
                double visible = camera.distance(RideKind.KART, 4.22, 4.22, i * TICK_NS);
                assertEquals(visible < .92 * 4.22, camera.close());
            }
            assertFalse(camera.close());
        }
        for (var kind : new RideKind[]{RideKind.LOOP, RideKind.BOAT, RideKind.PLANE}) {
            camera.reset();
            camera.distance(kind, 3, 1.9, TICK_NS);
            assertFalse(camera.close());
            camera.distance(kind, 3, 1, 2 * TICK_NS);
            assertTrue(camera.close());
        }
    }

    @Test void shortenImmediatelyButReleaseGraduallyAndRestartAfterSwitchingView() {
        var camera = new RideCamera();
        assertEquals(4, camera.distance(RideKind.KART, 4, 4, TICK_NS));
        assertEquals(.8, camera.distance(RideKind.KART, 4, .8, 2 * TICK_NS));
        assertTrue(camera.close());
        double previous = .8;
        for (int i = 3; i < 48; i++) {
            double distance = camera.distance(RideKind.KART, 4, 4, i * TICK_NS);
            assertTrue(distance >= previous && distance <= 4 && distance - previous <= .141);
            previous = distance;
        }
        assertEquals(4, previous);
        assertFalse(camera.close());
        assertEquals(.01, camera.distance(RideKind.KART, 4, .01, 49 * TICK_NS));
        camera.reset();
        assertEquals(2, camera.distance(RideKind.KART, 2, 2, 50 * TICK_NS));
        assertFalse(camera.close());
    }
}
