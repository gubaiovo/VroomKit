package VroomKit.workshop;

import java.util.Objects;

/** The origin is the front left stud. A quarter turn swaps footprint dimensions. */
public record Piece(Part part, int x, int z, int y, int turn) {
    public Piece {
        Objects.requireNonNull(part);
        if (turn < 0 || turn > 3 || x < 0 || x > 15 || z < 0 || z > 15 || y < 0 || y > 7) {
            throw new IllegalArgumentException("Invalid stud coordinates or rotation");
        }
    }

    public int width() {
        return (turn & 1) == 0 ? part.width : part.length;
    }

    public int length() {
        return (turn & 1) == 0 ? part.length : part.width;
    }

    public int top() {
        return y + part.height;
    }

    public boolean covers(int column, int row) {
        return column >= x && column < x + width() && row >= z && row < z + length();
    }

    public int packed() {
        return part.code << 13 | turn << 11 | y << 8 | z << 4 | x;
    }

    public static Piece unpack(int bits) {
        return new Piece(Part.decode(bits >>> 13), bits & 15, bits >>> 4 & 15, bits >>> 8 & 7, bits >>> 11 & 3);
    }

    // A positive area on a stud face counts. Merely touching a corner cannot carry another piece.
    boolean joins(Piece other) {
        if (top() != other.y && other.top() != y) return false;
        return x < other.x + other.width() && other.x < x + width()
                && z < other.z + other.length() && other.z < z + length();
    }
}
