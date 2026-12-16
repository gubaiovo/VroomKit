package VroomKit.client;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Assembly;
import VroomKit.workshop.Draft;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorkshopSetupTest {
    @Test void selectAllSlotsBeforeConfirmingAndCancelWithoutChangingHistory() {
        var draft = new Draft(new Shell(List.of(new Piece(Part.LIGHT, 4, 17, 0, 0)), Tuning.Board.LONG));
        var initial = new Assembly(draft.current(), draft.tuning());
        var setup = new WorkshopSetup(draft);
        assertEquals(9, setup.options().size());
        assertEquals(4, setup.options().stream().filter(o -> o.tuning().equals(draft.tuning())).count());
        setup.select(setup.at(320, 50));
        assertTrue(setup.comparing());
        assertTrue(setup.body().pieces().isEmpty());
        assertEquals(Shell.Conflict.EDGE, setup.review().removed().get(0));
        assertNull(setup.at(320, 90));
        assertEquals(initial.body(), draft.current());
        setup.decide(false);
        assertFalse(draft.canUndo());
        assertEquals(initial.tuning(), setup.tuning());
        setup.select(setup.at(320, 90));
        setup.select(setup.at(410, 130));
        setup.select(setup.at(410, 160));
        setup.select(setup.at(320, 50));
        setup.decide(true);
        assertEquals(new Tuning(Tuning.Board.SHORT, Tuning.Drive.CLIMB, Tires.TREAD, Tuning.Spring.HIGH), draft.tuning());
        draft.undo();
        assertEquals(initial.body(), draft.current());
        draft.redo();
        setup.restore(initial);
        assertTrue(setup.review().restoring());
        setup.decide(true);
        assertEquals(initial, new Assembly(draft.current(), draft.tuning()));
    }
}
