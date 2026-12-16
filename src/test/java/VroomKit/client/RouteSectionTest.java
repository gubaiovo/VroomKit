package VroomKit.client;

import VroomKit.challenge.RouteDraft;
import VroomKit.challenge.Track.Part;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RouteSectionTest {
    private final RouteDraft road = RouteDraft.start(false).click(14, 0, false);

    @Test void bridgeProfileFollowsTheDriveEvenWhenTheMapIsReversed() {
        var west = road.rotate().rotate();
        var plan = west.bridge(6, 9);
        var profile = RouteSection.of(west, plan, true, -9, 0);
        assertEquals(9, profile.focus());
        assertEquals(8, profile.pieces().stream().filter(RouteSection.Piece::proposed).count());
        assertEquals(new RouteSection.Piece(4, Part.SLOPE, 0, .5, true), profile.pieces().get(4));
        assertEquals(new RouteSection.Piece(11, Part.SLOPE, .5, 0, true), profile.pieces().get(11));
        var cut = RouteSection.of(plan, null, false, -4, 0);
        assertTrue(cut.pieces().contains(new RouteSection.Piece(5, Part.SLOPE, .5, 0, false)));
    }

    @Test void rowShowsTheMeadowBelowTheDeckAndTheNewRoofOverTheStreet() {
        var deck = road.bridge(4, 6);
        var withGrass = deck.decorate(5, 0, Part.MEADOW, false);
        var cut = RouteSection.of(deck, withGrass, false, 5, 0);
        assertTrue(cut.pieces().contains(new RouteSection.Piece(5, Part.BRIDGE, 1, 1, false)));
        assertTrue(cut.pieces().contains(new RouteSection.Piece(5, Part.MEADOW, 0, .25, true)));
        var wall = withGrass.decorate(10, 1, Part.WALL, false).decorate(10, 1, Part.ROOF, false);
        var gate = RouteSection.of(wall, wall.decorate(10, 0, Part.ROOF, false), false, 10, 0);
        assertTrue(gate.pieces().contains(new RouteSection.Piece(5, Part.ROOF, 2, 3, true)));
        assertTrue(gate.pieces().stream().noneMatch(p -> p.part() == Part.WALL));
    }

    @Test void longRoutesKeepTheCursorInViewAtBothEnds() {
        var longRoute = RouteDraft.start(false).click(63, 0, false);
        for (int x : new int[]{0, 35, 63}) {
            var view = RouteSection.of(longRoute, null, true, x, 0);
            assertEquals(25, view.width());
            assertTrue(view.focus() >= 0 && view.focus() < view.width());
        }
    }
}
