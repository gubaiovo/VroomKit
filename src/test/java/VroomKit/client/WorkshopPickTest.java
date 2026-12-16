package VroomKit.client;

import VroomKit.motion.Tuning;
import VroomKit.workshop.Draft;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import java.util.List;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorkshopPickTest {
    private final CarMesh wheel = CarMesh.wheel(false);

    @Test void lastStudOnALiftedLongBoardIsPickableAtItsRenderedPosition() {
        var shell = new Shell(List.of(new Piece(Part.LIGHT, 4, 17, 0, 0)), Tuning.Board.LONG).checked();
        var mesh = CarMesh.body(shell, "cyan", 5, true, Tuning.Spring.HIGH);
        var top = WorkshopCamera.PLAN;
        float zoom = top.scale(120, mesh);
        assertEquals(0, top.pick(mesh, wheel, -8.5 * .034 * zoom, .017 * zoom, 120));
        assertEquals(-1, top.pick(mesh, wheel, -6.5 * .034 * zoom, .017 * zoom, 120));
        assertEquals(Tuning.Board.LONG.wheelbase, mesh.wheelX(1) - mesh.wheelX(-1), 1e-6);
        assertEquals(-.143, mesh.wheelY() - CarMesh.RADIUS, 1e-6);
    }

    @Test void selectAnEarlierPartWithoutRollingBackLaterEdits() {
        var draft = new Draft(Draft.cat());
        var top = WorkshopCamera.PLAN;
        var car = CarMesh.body(draft.current(), "amber", 5, true);
        int firstEar = top.pick(car, wheel, 0, -.068 * top.scale(120), 120);
        assertEquals(23, firstEar);
        var earlier = draft.current().pieces().get(firstEar);
        var later = draft.current().pieces().getLast();
        assertEquals(Part.SLOPE, earlier.part());
        draft.remove(firstEar);
        assertFalse(draft.current().pieces().contains(earlier));
        assertEquals(later, draft.current().pieces().getLast());
        assertEquals(24, draft.current().pieces().size());
        draft.undo();
        assertEquals(Draft.cat(), draft.current());
        draft.redo();
        assertEquals(later, draft.current().pieces().getLast());
    }

    @Test void cameraInverseFindsTheVisibleRoofAfterZoomAndOrbit() {
        var bottom = new Piece(Part.BRICK, 3, 6, 0, 0);
        var roof = new Piece(Part.TILE, 3, 6, 2, 3);
        var shell = new Shell(List.of(bottom, roof)).checked();
        var full = CarMesh.body(shell, "red", 5, true);
        var cut = CarMesh.body(shell, "red", 1, true);
        for (int yaw : new int[]{0, 30, -80, 90, 180, 342}) {
            for (float zoom : new float[]{.65f, 1, 1.45f}) {
                var view = new WorkshopCamera(yaw, 42, zoom);
                var p = new Vector3f(0, -.013f + 3 * .023f, 0).rotateY((float) Math.toRadians(-yaw))
                        .rotateX((float) Math.toRadians(42)).mul(view.scale(120));
                assertEquals(1, view.pick(full, wheel, p.x, -p.y, 120));
                assertEquals(0, view.pick(cut, wheel, p.x, -p.y, 120));
            }
        }
    }

    @Test void emptySpaceChassisAndHiddenPiecesDoNotAcceptClicks() {
        var view = WorkshopCamera.PLAN;
        var chassis = CarMesh.body(Shell.EMPTY, "amber", 0, true);
        assertEquals(-1, view.pick(chassis, wheel, 0, 0, 120));
        assertEquals(-1, view.pick(chassis, wheel, 100, 56, 120));
        var car = CarMesh.body(Draft.cat(), "amber", 2, true);
        assertNotEquals(23, view.pick(car, wheel, 0, -.068 * view.scale(120), 120));
    }
}
