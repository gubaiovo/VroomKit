package VroomKit.challenge;

import VroomKit.motion.Tires;
import VroomKit.workshop.Appearance;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import java.util.List;

import static VroomKit.workshop.Part.*;

/** The new shapes reuse the same studs, supported layers, tire sets and short chassis. */
public final class SeriesCars {
    private SeriesCars() {}

    public static final Appearance COMET = new Appearance(new Shell(List.of(
            new Piece(SLOPE, 2, 0, 0, 0), new Piece(SLOPE, 4, 0, 0, 0),
            new Piece(LIGHT, 1, 0, 0, 0), new Piece(LIGHT, 6, 0, 0, 0),
            new Piece(BRICK, 2, 2, 0, 0), new Piece(BRICK, 4, 2, 0, 0),
            new Piece(BRICK, 2, 4, 0, 0), new Piece(BRICK, 4, 4, 0, 0),
            new Piece(BRICK, 2, 6, 0, 0), new Piece(BRICK, 4, 6, 0, 0),
            new Piece(SLOPE, 0, 6, 0, 1), new Piece(SLOPE, 6, 6, 0, 3),
            new Piece(BRICK, 2, 8, 0, 0), new Piece(BRICK, 4, 8, 0, 0),
            new Piece(SLOPE, 2, 10, 0, 2), new Piece(SLOPE, 4, 10, 0, 2),
            new Piece(WINDOW, 2, 5, 2, 0), new Piece(WINDOW, 2, 7, 2, 0),
            new Piece(CURVE_SHELL, 2, 5, 3, 0),
            new Piece(BRICK, 2, 12, 0, 0), new Piece(BRICK, 4, 12, 0, 0),
            new Piece(TILE, 1, 12, 2, 0), new Piece(TILE, 3, 12, 2, 0), new Piece(TILE, 5, 12, 2, 0),
            new Piece(STICKER, 3, 3, 2, 0))).checked(), "cobalt", Tires.ROAD, 32);

    public static final Appearance PAPER_MOON = new Appearance(new Shell(List.of(
            new Piece(CURVE_SHELL, 2, 0, 0, 0),
            new Piece(LIGHT, 1, 0, 0, 0), new Piece(LIGHT, 6, 0, 0, 0),
            new Piece(BRICK, 2, 3, 0, 0), new Piece(BRICK, 4, 3, 0, 0),
            new Piece(TILE, 0, 5, 0, 0), new Piece(TILE, 6, 5, 0, 0),
            new Piece(TILE, 0, 7, 0, 0), new Piece(TILE, 6, 7, 0, 0),
            new Piece(BRICK, 2, 5, 0, 0), new Piece(BRICK, 4, 5, 0, 0),
            new Piece(BRICK, 2, 7, 0, 0), new Piece(BRICK, 4, 7, 0, 0),
            new Piece(BRICK, 2, 9, 0, 0), new Piece(BRICK, 4, 9, 0, 0),
            new Piece(CURVE_SHELL, 2, 11, 0, 2),
            new Piece(WINDOW, 2, 5, 2, 0), new Piece(WINDOW, 2, 10, 2, 0),
            new Piece(WINDOW, 2, 6, 2, 1), new Piece(WINDOW, 5, 6, 2, 1),
            new Piece(CURVE_SHELL, 2, 5, 3, 0), new Piece(CURVE_SHELL, 2, 8, 3, 2),
            new Piece(STICKER, 3, 9, 5, 0), new Piece(LIGHT, 3, 2, 2, 0),
            new Piece(LIGHT, 4, 2, 2, 0))).checked(), "ivory", Tires.TREAD, 32);
}
