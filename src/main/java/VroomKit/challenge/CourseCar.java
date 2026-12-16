package VroomKit.challenge;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Appearance;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import java.util.ArrayList;

import static VroomKit.workshop.Part.*;

/** Each catalog entry resolves to an ordinary editable car used for both the loan and delivery. */
public enum CourseCar {
    SPROUT("sprout", "豆芽号", "mint_bug", Sprout.CAR),
    BEE("bee", "蜜蜂号", "honey_bus", new Appearance(bus(), "honey",
            new Tuning(Tuning.Board.LONG, Tuning.Drive.CLIMB, Tires.TREAD, Tuning.Spring.HIGH), 32)),
    POSTCAT("postcat", "橘猫邮车", "cat_post", new Appearance(post(), "tangerine", Tuning.STOCK, 32));

    public final String item, name, shellId;
    public final Appearance model;

    CourseCar(String item, String name, String shell, Appearance model) {
        this.item = item;
        this.name = name;
        this.shellId = "vroomkit:" + shell;
        this.model = model;
    }

    public static CourseCar from(String id) {
        for (var car : values()) if (id.equals("vroomkit:" + car.item)) return car;
        throw new IllegalArgumentException("Unknown course vehicle");
    }

    private static Shell post() {
        var pieces = new ArrayList<>(Shell.STOCK.pieces());
        pieces.removeIf(p -> p.z() == 10 && p.part() == SLOPE);
        pieces.add(new Piece(CURVE_SHELL, 2, 1, 1, 0));
        pieces.add(new Piece(SLOPE, 1, 6, 4, 1));
        pieces.add(new Piece(SLOPE, 5, 6, 4, 3));
        for (int x : new int[]{2, 4}) {
            pieces.add(new Piece(BRICK, x, 10, 0, 0));
            pieces.add(new Piece(BRICK, x, 10, 2, 0));
            pieces.add(new Piece(TILE, x, 12, 0, 0));
        }
        pieces.add(new Piece(STICKER, 3, 10, 4, 0));
        return new Shell(pieces).checked();
    }

    private static Shell bus() {
        var pieces = new ArrayList<Piece>();
        pieces.add(new Piece(CURVE_SHELL, 2, 0, 0, 0));
        for (int x : new int[]{1, 6}) pieces.add(new Piece(LIGHT, x, 0, 0, 0));
        for (int z = 3; z < 15; z += 2) {
            for (int x = 0; x < 8; x += 2) {
                if (x == 2 || x == 4 || z >= 5 && z <= 11) pieces.add(new Piece(BRICK, x, z, 0, 0));
            }
        }
        pieces.add(new Piece(CURVE_SHELL, 2, 15, 0, 2));
        for (int z : new int[]{4, 6, 10, 13}) pieces.add(new Piece(WINDOW, 2, z, 2, 0));
        for (int side : new int[]{1, 6}) {
            pieces.add(new Piece(WINDOW, side, 5, 2, 1));
            pieces.add(new Piece(WINDOW, side, 9, 2, 1));
        }
        for (int z : new int[]{5, 8, 11}) pieces.add(new Piece(CURVE_SHELL, 2, z, 3, 0));
        for (int x : new int[]{2, 5}) pieces.add(new Piece(LIGHT, x, 5, 5, 0));
        pieces.add(new Piece(STICKER, 3, 9, 5, 0));
        return new Shell(pieces, Tuning.Board.LONG).checked();
    }
}
