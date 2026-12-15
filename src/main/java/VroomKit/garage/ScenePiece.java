package VroomKit.garage;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

/** One original box owns at most one of each part. A fresh seal identifies a particular placement. */
record ScenePiece(Vehicle.Id car, Kind kind, String dimension, BlockPos pos, Direction facing, UUID seal) {
    enum Kind { LID, TRAY, CASE }
    private record Slot(Vehicle.Id car, Kind kind) {}

    ScenePiece {
        Objects.requireNonNull(car);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(seal);
        pos = pos.immutable();
        var parsed = Identifier.tryParse(dimension);
        if (!facing.getAxis().isHorizontal() || dimension.length() > 256
                || parsed == null || !dimension.equals(parsed.toString())
                || Math.abs((long) pos.getX()) >= 30_000_000 || Math.abs((long) pos.getZ()) >= 30_000_000
                || pos.getY() < -2032 || pos.getY() > 2031) {
            throw new IllegalArgumentException("Invalid scene placement");
        }
    }

    static void check(List<ScenePiece> parts) {
        var slots = new HashSet<Slot>();
        var seals = new HashSet<UUID>();
        record Cell(String dimension, BlockPos pos) {}
        var occupied = new HashSet<Cell>();
        for (var part : parts) {
            if (!slots.add(new Slot(part.car, part.kind)) || !seals.add(part.seal)) {
                throw new IllegalArgumentException("Duplicate scene piece");
            }
            if (!occupied.add(new Cell(part.dimension, part.pos))) {
                throw new IllegalArgumentException("Two scene pieces share a cell");
            }
        }
    }
}
