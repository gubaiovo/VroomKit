package VroomKit.control;

import java.util.UUID;
import org.junit.jupiter.api.Test;

import static VroomKit.control.DriveInput.*;
import static org.junit.jupiter.api.Assertions.*;

class ControlBufferTest {
    private final ControlBuffer buffer = new ControlBuffer();
    private final UUID token = UUID.randomUUID();
    private int seq;

    private void send(int keys) {
        buffer.offer(new DriveInput(token, ++seq, keys));
    }

    @Test
    void consumesOneSamplePerWorldTickDespiteArrivalJitter() {
        send(FORWARD);
        assertTrue(buffer.step().brake());
        send(FORWARD | RIGHT);
        send(BRAKE);
        var first = buffer.step();
        assertTrue(first.throttle() > 0);
        assertEquals(0, first.steering());
        assertEquals(1, buffer.step().steering());
        assertTrue(buffer.step().brake());
    }

    @Test
    void pauseDropsPendingThrottleAndRequiresARelease() {
        send(FORWARD);
        send(FORWARD | FAST);
        assertTrue(buffer.step().throttle() > 0);
        buffer.suspend();
        for (int i = 0; i < 25; i++) {
            send(FORWARD);
            assertTrue(buffer.step().brake());
        }
        assertFalse(buffer.disconnected());
        assertTrue(buffer.needsNeutral());
        send(0);
        assertFalse(buffer.needsNeutral());
        send(FORWARD);
        assertEquals(0, buffer.step().throttle());
        assertTrue(buffer.step().throttle() > 0);
    }

    @Test
    void lossBrakesBeforeDisconnectAndResetCannotReuseOldInput() {
        send(REVERSE);
        send(REVERSE);
        assertTrue(buffer.step().throttle() < 0);
        for (int i = 0; i < 4; i++) buffer.step();
        assertTrue(buffer.step().brake());
        assertFalse(buffer.disconnected());
        for (int i = 0; i < 14; i++) buffer.step();
        assertTrue(buffer.disconnected());
        buffer.reset();
        assertFalse(buffer.disconnected());
        assertTrue(buffer.step().brake());
    }

    @Test
    void overflowDiscardsTheOldBurst() {
        for (int i = 0; i < 4; i++) send(FORWARD | FAST);
        send(BRAKE);
        send(BRAKE);
        for (int i = 0; i < 4; i++) assertTrue(buffer.step().brake());
    }
}
