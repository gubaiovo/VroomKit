package VroomKit.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RideMeshTest {
    private static float height(RideMesh model, float x, float z) {
        var hit = model.cast(new Vector3f(x, 2, z), new Vector3f(0, -1, 0));
        assertNotNull(hit);
        return 2 - hit.distance();
    }

    private static void profile(RideMesh model, float side, float back, float front, boolean rises) {
        float aft = height(model, side, back);
        float fore = height(model, side, front);
        assertEquals(aft, height(model, -side, back), .0001);
        assertEquals(fore, height(model, -side, front), .0001);
        assertTrue(rises ? fore > aft + .005 : aft > fore + .005);
    }

    @Test void slopeRunsFromTailToNoseWithMatchingHeightsOnBothSides() {
        profile(RideMesh.kart(), .208f, .54f, .747f, false);
        profile(RideMesh.racer(), .086f, .24f, .336f, false);
        profile(RideMesh.boat(), .051f, .405f, .446f, true);
        profile(RideMesh.plane(), .041f, .473f, .548f, false);
    }
}
