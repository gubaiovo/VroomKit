package VroomKit.garage;

import VroomKit.motion.ShortChassis.State;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StopLightTest {
    private final BlockPos tray = new BlockPos(8, 64, 4);
    private final double top = 64 + 1.0 / 16;

    @Test
    void requiresTheWholeFootprintAtRestOnThisTray() {
        assertTrue(StopLight.contains(tray, State.parked(8.5, top, 4.5, 0)));
        assertTrue(StopLight.contains(tray, State.parked(8.5, top, 4.5, 45)));
        assertFalse(StopLight.contains(tray, State.parked(8.78, top, 4.5, 0)));
        assertFalse(StopLight.contains(tray, State.parked(8.5, top + .01, 4.5, 0)));
        assertFalse(StopLight.contains(tray, new State(8.5, top, 4.5, 0, .05, 0, true)));
        assertFalse(StopLight.contains(tray, new State(8.5, top, 4.5, 0, 0, -.1, false)));
    }

    @Test
    void halfASecondMustBeContinuousAndLeavingTurnsItOffImmediately() {
        var light = new StopLight();
        for (int i = 0; i < 9; i++) assertFalse(light.update(true));
        assertFalse(light.update(false));
        for (int i = 0; i < 9; i++) assertFalse(light.update(true));
        assertTrue(light.update(true));
        assertTrue(light.update(true));
        assertFalse(light.update(false));
    }
}
