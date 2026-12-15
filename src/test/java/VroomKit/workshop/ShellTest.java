package VroomKit.workshop;

import VroomKit.motion.Tires;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static VroomKit.workshop.Part.*;
import static VroomKit.workshop.Shell.Conflict.*;
import static org.junit.jupiter.api.Assertions.*;

class ShellTest {
    @Test
    void restoringInADifferentOrderKeepsTheFactoryShape() {
        var reverse = new Shell(Shell.STOCK.pieces().reversed()).checked();
        assertTrue(reverse.sameLayout(Shell.STOCK));
        assertFalse(reverse.sameLayout(Draft.cat()));
        var a = new Shell(List.of(new Piece(SLOPE, 2, 4, 0, 0)));
        var b = new Shell(List.of(new Piece(SLOPE, 2, 4, 0, 2)));
        assertFalse(a.sameLayout(b));
    }

    @Test
    void changingTheShellDoesNotResetTiresAndUndoFollowsBoth() {
        var draft = new Draft(Shell.STOCK, Tires.ROAD);
        draft.swapTires();
        draft.replace(Draft.cat());
        assertEquals(Tires.TREAD, draft.tires());
        draft.undo();
        assertEquals(Shell.STOCK, draft.current());
        assertEquals(Tires.TREAD, draft.tires());
        draft.undo();
        assertEquals(Tires.ROAD, draft.tires());
        draft.redo();
        draft.redo();
        assertEquals(Draft.cat(), draft.current());
        assertEquals(Map.of("slope", 2, "curve_shell", 1, "tire_road", -1, "tire_tread", 1),
                Materials.delta(Shell.STOCK, draft.current(), Tires.ROAD, draft.tires()));
    }

    @Test
    void quarterTurnsPreserveAllSevenKindsAndUseTheRotatedFootprint() {
        assertEquals(7, Part.values().length);
        for (var part : Part.values()) {
            for (int turn = 0; turn < 4; turn++) {
                var piece = new Piece(part, 1, 5, 1, turn);
                assertEquals(piece, Piece.unpack(piece.packed()));
                assertEquals((turn & 1) == 0 ? part.width : part.length, piece.width());
                assertTrue(piece.covers(1, 5));
                assertFalse(piece.covers(1 + piece.width(), 5));
            }
        }
        assertEquals(Draft.cat(), Shell.unpack(Draft.cat().packed()).checked());
        assertThrows(IllegalArgumentException.class, () -> Piece.unpack(-1));
        assertThrows(IllegalArgumentException.class, () -> Piece.unpack(0));
        assertThrows(IllegalArgumentException.class, () -> Shell.unpack(new int[Shell.LIMIT + 1]));
    }

    @Test
    void validatesTheWholeFootprintAndMarksOnlyTheOffendingParts() {
        var shell = new Shell(List.of(new Piece(LIGHT, 2, 1, 0, 1),
                new Piece(BRICK, 7, 0, 0, 0), new Piece(TILE, 1, 8, 0, 0),
                new Piece(WINDOW, 2, 1, 3, 0), new Piece(STICKER, 2, 7, 4, 0)));
        assertEquals(Map.of(1, EDGE, 2, WHEEL, 3, CAMERA, 4, FLOATING), shell.conflicts());
        assertThrows(IllegalArgumentException.class, shell::checked);
        var pair = new Piece(TILE, 3, 6, 0, 0);
        assertEquals(Map.of(0, OVERLAP, 1, OVERLAP), new Shell(List.of(pair, pair)).conflicts());
    }

    @Test
    void detachedGroupsAreNotSupportedByCornerContact() {
        var draft = new Draft(Shell.EMPTY);
        draft.add(new Piece(TILE, 2, 5, 0, 0));
        draft.add(new Piece(BRICK, 4, 7, 1, 0));
        draft.add(new Piece(WINDOW, 2, 8, 3, 0));
        assertEquals(Map.of(1, FLOATING, 2, FLOATING), draft.issues());
        draft.add(new Piece(TILE, 4, 7, 0, 0));
        assertTrue(draft.issues().isEmpty());
        draft.remove(3);
        assertEquals(2, draft.issues().size());
    }

    @Test
    void undoAndRedoRestoreTheExactBillOfMaterials() {
        var draft = new Draft(Shell.STOCK);
        draft.replace(Draft.cat());
        assertEquals(Map.of(SLOPE, 2, CURVE_SHELL, 1), draft.current().costFrom(Shell.STOCK));
        draft.undo();
        assertEquals(Shell.STOCK, draft.current());
        assertTrue(draft.current().costFrom(Shell.STOCK).isEmpty());
        draft.redo();
        assertEquals(Map.of(SLOPE, -2, CURVE_SHELL, -1), Shell.STOCK.costFrom(draft.current()));
        draft.undo();
        draft.replace(Shell.EMPTY);
        assertFalse(draft.canRedo());
        assertEquals(-Shell.STOCK.pieces().size(), draft.current().costFrom(Shell.STOCK)
                .values().stream().mapToInt(Integer::intValue).sum());
    }
}
