package VroomKit.challenge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Support positions are the air cells just above each table. The deck can also run diagonally. */
public record Span(BlockPos from, BlockPos to) {
    public static final double WIDTH = 1, THICKNESS = 1.0 / 16;
    public enum Problem { NONE, LENGTH, SLOPE }

    public Span {
        from = from.immutable();
        to = to.immutable();
    }

    public double distance() {
        return Math.hypot((double) to.getX() - from.getX(), (double) to.getZ() - from.getZ());
    }

    public double gap() { return distance() - 1; }
    public int rise() { return to.getY() - from.getY(); }
    public double slope() { return gap() <= 0 ? 0 : rise() / gap(); }
    public double yaw() { return Math.atan2(to.getZ() - from.getZ(), to.getX() - from.getX()); }

    public Problem problem() {
        if (gap() < 1 || gap() > 6) return Problem.LENGTH;
        if (Math.abs((long) to.getY() - from.getY()) > 1 || Math.abs(slope()) > .5) return Problem.SLOPE;
        return Problem.NONE;
    }

    /** Flat lips rest on the chosen supports. The mesh and physics use the same height samples. */
    public int slices() { return (int) Math.ceil((distance() + 1) * 8); }
    public double step() { return (distance() + 1) / slices(); }
    public double start(int row) { return row * step() - .5; }

    public double height(double along) {
        return THICKNESS + rise() * Math.clamp((along - .5) / gap(), 0, 1);
    }

    public List<AABB> deck() {
        if (problem() != Problem.NONE) return List.of();
        int rows = slices();
        double step = step();
        double dx = (to.getX() - from.getX()) / distance(), dz = (to.getZ() - from.getZ()) / distance();
        int lanes = dx == 0 || dz == 0 ? 1 : 8;
        double hx = (Math.abs(dx) * step + Math.abs(dz) * WIDTH / lanes) / 2;
        double hz = (Math.abs(dz) * step + Math.abs(dx) * WIDTH / lanes) / 2;
        var boxes = new ArrayList<AABB>(rows * lanes);
        for (int row = 0; row < rows; row++) {
            double along = start(row) + step / 2, top = from.getY() + height(along);
            for (int i = 0; i < lanes; i++) {
                double across = ((i + .5) / lanes - .5) * WIDTH;
                double x = from.getX() + .5 + along * dx - across * dz;
                double z = from.getZ() + .5 + along * dz + across * dx;
                boxes.add(new AABB(x - hx, top - THICKNESS, z - hz, x + hx, top, z + hz));
            }
        }
        return List.copyOf(boxes);
    }

    public Set<BlockPos> clearance() {
        var cells = new HashSet<BlockPos>();
        for (var box : deck()) {
            var a = BlockPos.containing(box.minX + 1e-7, box.minY + 1e-7, box.minZ + 1e-7);
            var b = BlockPos.containing(box.maxX - 1e-7, box.maxY + .5, box.maxZ - 1e-7);
            for (var cell : BlockPos.betweenClosed(a, b)) {
                if (!cell.equals(from.below()) && !cell.equals(to.below())) cells.add(cell.immutable());
            }
        }
        return Set.copyOf(cells);
    }
}
