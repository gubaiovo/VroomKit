package VroomKit.workshop;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.motion.Tuning.Board;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static VroomKit.workshop.Part.*;
import static VroomKit.workshop.Shell.Conflict.*;
import static org.junit.jupiter.api.Assertions.*;

class ShellTest {
    @Test
    void longBoardsUseAdditionalRowsWithoutReinterpretingOldPieceIds() {
        assertEquals(2 << 13 | 3 << 11 | 4 << 8 | 12 << 4 | 6, new Piece(TILE, 6, 12, 4, 3).packed());
        for (int z : new int[]{14, 15, 16, 17}) {
            var lamp = new Piece(LIGHT, 3, z, 0, 2);
            assertEquals(lamp, Piece.unpack(lamp.packed()));
            assertThrows(IllegalArgumentException.class, () -> Piece.unpack(lamp.packed() | 1 << 17));
            var shell = new Shell(List.of(lamp), Board.LONG).checked();
            assertEquals(shell, Shell.unpack(shell.packed(), Board.LONG).checked());
            assertThrows(IllegalArgumentException.class, () -> Shell.unpack(shell.packed()).checked());
        }
        assertEquals(18, Draft.cat(Board.LONG).checked().length());
        assertEquals(14, Shell.STOCK.length());
        assertFalse(Shell.EMPTY.sameLayout(new Shell(List.of(), Board.LONG)));
        assertEquals(WHEEL, Shell.reserved(Board.LONG, 1, 16, 0));
        assertNull(Shell.reserved(Board.LONG, 1, 12, 0));
        assertEquals(EDGE, Shell.reserved(Board.LONG, 1, 18, 0));
    }

    @Test
    void boardPreviewIsReadOnlyAndDropsOnlyInvalidOrDisconnectedPieces() {
        var safe = new Piece(LIGHT, 3, 1, 0, 1);
        var longShell = new Shell(List.of(safe, new Piece(LIGHT, 6, 17, 0, 0),
                new Piece(BRICK, 0, 10, 0, 0), new Piece(WINDOW, 0, 10, 2, 0)), Board.LONG).checked();
        var draft = new Draft(longShell);
        var preview = longShell.preview(Board.SHORT);
        assertEquals(Map.of(1, EDGE, 2, WHEEL, 3, FLOATING), preview.removed());
        assertEquals(longShell, draft.current());
        assertFalse(draft.canUndo());
        draft.transfer(preview);
        assertEquals(List.of(safe), draft.current().pieces());
        assertEquals(Tuning.STOCK, draft.tuning());
        assertThrows(IllegalArgumentException.class, () -> draft.transfer(preview));
        draft.undo();
        assertEquals(longShell, draft.current());
        assertEquals(Board.LONG, draft.tuning().board());
        draft.redo();
        assertEquals(preview.kept(), draft.current());
    }

    @Test
    void aFullConversionIsReversibleWithoutExchangingUnchangedParts() {
        var draft = new Draft(Shell.STOCK);
        var next = new Tuning(Board.LONG, Tuning.Drive.CLIMB, Tires.TREAD, Tuning.Spring.HIGH);
        draft.transfer(draft.current().preview(Board.LONG));
        draft.tune(next);
        var cost = Materials.delta(Shell.STOCK, draft.current(), Tuning.STOCK, draft.tuning());
        assertEquals(Map.of("board_long", 1, "board_short", -1, "drive_climb", 1, "drive_even", -1,
                "tire_tread", 1, "tire_road", -1, "spring_high", 1, "spring_low", -1), cost);
        var back = Materials.delta(draft.current(), Shell.STOCK, draft.tuning(), Tuning.STOCK);
        cost.forEach((part, count) -> assertEquals(-count, back.get(part)));
        assertThrows(IllegalArgumentException.class, () -> new Assembly(Shell.STOCK, next));
    }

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
