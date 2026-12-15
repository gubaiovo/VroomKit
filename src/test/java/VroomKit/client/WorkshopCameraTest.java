package VroomKit.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorkshopCameraTest {
    @Test
    void draggingMovesTheNearSideOfTheCarWithThePointer() {
        var home = WorkshopCamera.HOME;
        assertTrue(projectedX(home.drag(12, 0)) > projectedX(home));
        assertTrue(projectedX(home.drag(-12, 0)) < projectedX(home));
        assertTrue(home.drag(0, 12).pitch() > home.pitch());
        assertTrue(home.drag(0, -12).pitch() < home.pitch());
        assertEquals(home, home.drag(20, 30).drag(-20, -30));
    }

    private static double projectedX(WorkshopCamera camera) {
        // Follow the point at +Z after the model's rotation around Y.
        return Math.sin(Math.toRadians(-camera.yaw()));
    }

    @Test
    void alignedViewPointsTheNoseRightAndThePassengerSideDown() {
        var view = WorkshopCamera.PLAN;
        assertEquals(0, view.yaw());
        assertEquals(90, view.pitch());
        assertEquals(1, view.zoom());
        assertTrue(view.drag(0, -8).pitch() < view.pitch());
        assertTrue(view.drag(8, 0).yaw() < view.yaw());
    }

    @Test
    void motionIsBoundedAndZoomDoesNotSpinTheModel() {
        var high = WorkshopCamera.HOME.drag(1440, 999);
        assertEquals(90, high.pitch());
        assertTrue(Math.abs(high.yaw()) < 360);
        assertEquals(8, high.drag(0, -999).pitch());
        assertEquals(high.yaw(), high.scroll(999).yaw());
        assertEquals(1.45f, high.scroll(999).zoom());
        assertEquals(.65f, high.scroll(-999).zoom());
    }
}
