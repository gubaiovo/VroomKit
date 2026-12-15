package VroomKit.challenge;

import VroomKit.motion.Tires;
import VroomKit.workshop.Appearance;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import java.util.List;

import static VroomKit.workshop.Part.*;

/** The guide and the loan use the same editable short chassis shell. No vehicle identity lives here. */
public final class Sprout {
    private Sprout() {}

    public static final Shell MINT_BUG = new Shell(List.of(
            new Piece(CURVE_SHELL, 2, 0, 0, 0),
            new Piece(LIGHT, 1, 0, 0, 0), new Piece(LIGHT, 6, 0, 0, 0),
            new Piece(BRICK, 2, 3, 0, 0), new Piece(BRICK, 4, 3, 0, 0),
            new Piece(BRICK, 0, 5, 0, 0), new Piece(BRICK, 2, 5, 0, 0),
            new Piece(BRICK, 4, 5, 0, 0), new Piece(BRICK, 6, 5, 0, 0),
            new Piece(BRICK, 0, 7, 0, 0), new Piece(BRICK, 2, 7, 0, 0),
            new Piece(BRICK, 4, 7, 0, 0), new Piece(BRICK, 6, 7, 0, 0),
            new Piece(BRICK, 2, 9, 0, 0), new Piece(BRICK, 4, 9, 0, 0),
            new Piece(CURVE_SHELL, 2, 11, 0, 2),
            new Piece(WINDOW, 2, 5, 2, 0), new Piece(WINDOW, 2, 9, 2, 0),
            new Piece(WINDOW, 1, 6, 2, 1), new Piece(WINDOW, 6, 6, 2, 1),
            new Piece(CURVE_SHELL, 2, 5, 3, 0), new Piece(CURVE_SHELL, 2, 8, 3, 2),
            new Piece(STICKER, 3, 7, 5, 0))).checked();

    public static final Appearance CAR = new Appearance(MINT_BUG, "mint", Tires.ROAD, 32);
}
