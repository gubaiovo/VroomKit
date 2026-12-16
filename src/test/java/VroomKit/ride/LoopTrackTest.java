package VroomKit.ride;

import java.util.EnumSet;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static VroomKit.control.DriveInput.*;
import static VroomKit.ride.RidePose.State.*;

class LoopTrackTest {
    @Test void everyApproachUsesTheSameLoopAndCatchesAFastStraightJump() {
        for (int yaw : new int[]{0, 90, 180, -90}) {
            var start = new Vec3(-12.5, 70, 6.5);
            var track = new LoopTrack(start, yaw);
            var seen = EnumSet.of(READY);
            double high = 0;
            for (int tick = 0; tick < 160; tick++) {
                var prev = track.pose();
                track.tick(FORWARD);
                var p = track.pose();
                seen.add(p.state());
                high = Math.max(high, p.at().y - start.y);
                assertTrue(p.at().distanceTo(prev.at()) < .28, p.toString());
            }
            assertEquals(EnumSet.of(READY, GUIDED, LOOP, JUMP, CAUGHT, FINISH), seen);
            assertTrue(high > 3.6);
            assertEquals(0, track.pose().speed());
            var end = RidePose.local(start, yaw, -1, LoopTrack.BED, LoopTrack.STOP);
            assertEquals(0, end.distanceTo(track.pose().at()), 1e-8);
        }
    }

    @Test void upwardCrossingsGlancingHitsAndLandingsOutsideTheReceiverAreRejected() {
        assertTrue(LoopTrack.accepts(10, .16, -12, -.1));
        assertTrue(LoopTrack.accepts(10, 0, 359, -.1));
        assertFalse(LoopTrack.accepts(10, .161, 0, -.1));
        assertFalse(LoopTrack.accepts(10, 0, 12.1, -.1));
        assertFalse(LoopTrack.accepts(10, 0, 0, .1));
        assertFalse(LoopTrack.accepts(9.8, 0, 0, -.1));
        assertFalse(LoopTrack.accepts(11.5, 0, 0, -.1));
        for (int key : new int[]{LEFT, RIGHT}) {
            var track = new LoopTrack(Vec3.ZERO, 0);
            for (int t = 0; t < 160; t++) track.tick(FORWARD | key);
            assertEquals(MISSED, track.pose().state());
            assertEquals(0, track.pose().speed());
        }
    }

    @Test void riderAndCameraDoNotSpinBackwardsAtTheEndOfTheLoop() {
        var top = LoopTrack.sample(LoopTrack.ENTRY + LoopTrack.ARC / 2);
        assertEquals(top.at().y - .3, top.offset(0, .3, 0).y, 1e-6);
        assertTrue(top.offset(0, 0, 1).z < top.at().z);
        var before = LoopTrack.sample(LoopTrack.ENTRY + LoopTrack.ARC - .1);
        var after = LoopTrack.sample(LoopTrack.ENTRY + LoopTrack.ARC + .1);
        assertTrue(before.between(after, .5f).pitch() > 355);
    }
}
