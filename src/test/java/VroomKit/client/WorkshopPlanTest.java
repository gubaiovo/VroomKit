package VroomKit.client;

import VroomKit.workshop.Draft;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static VroomKit.client.WorkshopPlan.AUTO;
import static VroomKit.workshop.Part.*;
import static VroomKit.workshop.Shell.Conflict.*;
import static org.junit.jupiter.api.Assertions.*;

class WorkshopPlanTest {
    @Test void everyLongStudMapsToOneCell() {
        var board = VroomKit.motion.Tuning.Board.LONG;
        var shell = new Shell(List.of(new Piece(LIGHT, 3, 17, 0, 0)), board).checked();
        var plan = new WorkshopPlan(shell);
        var grid = plan.grid;
        assertEquals(18, grid.columns());
        assertEquals(0, plan.pick(3, 17, 0));
        assertTrue(plan.occupied(17, 0));
        assertTrue(plan.preview(LIGHT, 3, 17, 0, -1).allowed());
        assertEquals(Shell.Conflict.WHEEL, plan.preview(LIGHT, 1, 16, 0, 0).conflict());
        assertEquals(Shell.Conflict.EDGE, plan.preview(BRICK, 3, 17, 0, 0).conflict());
        assertFalse(grid.contains(grid.left() - 1, grid.top()));
        assertFalse(grid.contains(grid.right(), grid.top()));
        for (int z = 0; z < 18; z++) for (int x = 0; x < Shell.WIDTH; x++) {
            int px = grid.right() - (z + 1) * grid.size(), py = grid.top() + x * grid.size();
            assertTrue(grid.contains(px, py));
            assertEquals(x, grid.row(py));
            assertEquals(z, grid.column(px));
        }
    }

    @Test
    void autoUsesTheHighestSupportAnywhereUnderTheRotatedPiece() {
        var plan = new WorkshopPlan(new Shell(List.of(new Piece(BRICK, 3, 6, 0, 0))).checked());
        var flat = plan.preview(WINDOW, 2, 4, 0, AUTO);
        var across = plan.preview(WINDOW, 2, 4, 1, AUTO);
        assertTrue(flat.allowed());
        assertEquals(0, flat.piece().y());
        assertEquals(0, across.piece().y());
        var supported = plan.preview(WINDOW, 3, 5, 1, AUTO);
        assertTrue(supported.allowed());
        assertEquals(2, supported.piece().y());
        assertEquals(3, supported.piece().top());
        assertEquals(0, plan.preview(WINDOW, 3, 5, 0, AUTO).piece().y());
    }

    @Test
    void manualSlicesOnlyPickPiecesThatCrossThem() {
        var plan = new WorkshopPlan(Shell.STOCK);
        assertEquals(8, plan.pick(4, 6, 0));
        assertEquals(8, plan.pick(4, 6, 1));
        assertEquals(-1, plan.pick(4, 6, 2));
        assertEquals(8, plan.highest(4, 6, 2));
        assertEquals(17, plan.pick(4, 6, 3));
        assertEquals(-1, plan.pick(4, 6, 4));
        assertEquals(17, plan.pick(4, 6, AUTO));
    }

    @Test
    void previewRejectsAllFiveConflictsBeforeTheClick() {
        var plan = new WorkshopPlan(Shell.STOCK);
        assertEquals(EDGE, plan.preview(SLOPE, 7, 0, 0, AUTO).conflict());
        assertEquals(WHEEL, plan.preview(LIGHT, 0, 2, 0, AUTO).conflict());
        assertEquals(CAMERA, plan.preview(LIGHT, 3, 1, 2, 3).conflict());
        assertEquals(OVERLAP, plan.preview(TILE, 2, 4, 0, 1).conflict());
        assertEquals(FLOATING, plan.preview(LIGHT, 1, 6, 0, 4).conflict());
        assertEquals(EDGE, plan.preview(BRICK, 2, 6, 0, 5).conflict());
        assertEquals(22, Shell.STOCK.pieces().size());
    }

    @Test
    void slopeDirectionAndLayerSpanMatchTheCatPreset() {
        var draft = new Draft(Shell.STOCK);
        int turn = 0;
        for (int i = 22; i < 25; i++) {
            var expected = Draft.cat().pieces().get(i);
            int delta = switch (i) { case 23 -> 1; case 24 -> 2; default -> 0; };
            turn = WorkshopPlan.rotate(turn, delta);
            var p = new WorkshopPlan(draft.current()).preview(expected.part(), expected.x(), expected.z(), turn, AUTO);
            assertTrue(p.allowed());
            assertEquals(expected, p.piece());
            assertTrue(draft.add(p.piece()));
        }
        assertEquals(Draft.cat(), draft.current());
        assertEquals(3, WorkshopPlan.rotate(0, -1));
        assertEquals(0, WorkshopPlan.rotate(3, 1));
        assertEquals(EDGE, new WorkshopPlan(draft.current()).preview(LIGHT, 1, 6, 0, AUTO).conflict());
    }

    @Test
    void sideProfileShowsTheFullHeightOfEachRotatedPart() {
        var plan = new WorkshopPlan(Draft.cat());
        for (int z = 0; z < Shell.LENGTH; z++) {
            for (int y = 0; y < Shell.LAYERS; y++) {
                boolean present = false;
                for (int x = 0; x < Shell.WIDTH; x++) present |= plan.pick(x, z, y) >= 0;
                assertEquals(present, plan.occupied(z, y));
            }
        }
        assertTrue(plan.occupied(6, 5));
        assertFalse(plan.occupied(5, 5));
    }

    @Test
    void changingLayersStartsFromTheSnapAndDoesNotWrapAtTheRoof() {
        assertEquals(0, WorkshopPlan.step(AUTO, -1, 1));
        assertEquals(3, WorkshopPlan.step(AUTO, 4, -1));
        assertEquals(5, WorkshopPlan.step(AUTO, 4, 1));
        assertEquals(5, WorkshopPlan.step(5, 0, 1));
        assertEquals(AUTO, WorkshopPlan.step(0, 4, -1));
        assertEquals(AUTO, WorkshopPlan.step(AUTO, -1, -1));
    }

    @Test
    void fullDraftStillSupportsPickingWithoutBuildingAnOversizedShell() {
        var pieces = new ArrayList<Piece>();
        for (int y = 0; pieces.size() < Shell.LIMIT; y++) {
            for (int z = 0; z < Shell.LENGTH && pieces.size() < Shell.LIMIT; z++) {
                for (int x = 0; x < Shell.WIDTH && pieces.size() < Shell.LIMIT; x++) {
                    if (Shell.reserved(x, z, y) == null) pieces.add(new Piece(LIGHT, x, z, y, 0));
                }
            }
        }
        var plan = new WorkshopPlan(new Shell(pieces).checked());
        assertTrue(plan.preview(LIGHT, 2, 1, 0, AUTO).full());
        assertFalse(plan.preview(LIGHT, 2, 1, 0, AUTO).allowed());
        assertNotEquals(-1, plan.pick(2, 1, AUTO));
    }
}
