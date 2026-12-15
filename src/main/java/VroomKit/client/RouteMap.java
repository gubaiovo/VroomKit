package VroomKit.client;

import VroomKit.challenge.Track;
import VroomKit.challenge.Track.Tile;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;

/** North stays up. Numbered tiles belong only to a built-in course, never to a player drawing. */
record RouteMap(Track track, int minX, int minZ, int width, int depth, boolean official) {
    private static final int INK = 0xFF0E2130, MINT = 0xFF7CE5C6, GOLD = 0xFFFFC865, RED = 0xFFFF7769;

    static RouteMap of(Track.Layout layout) {
        return new RouteMap(layout.track(), 0, 0, layout.width(), layout.depth(), true);
    }

    static RouteMap of(Track track) {
        var xs = track.tiles().stream().mapToInt(Tile::x).summaryStatistics();
        var zs = track.tiles().stream().mapToInt(Tile::z).summaryStatistics();
        return new RouteMap(track, xs.getMin(), zs.getMin(), xs.getMax() - xs.getMin() + 1,
                zs.getMax() - zs.getMin() + 1, false);
    }

    void draw(GuiGraphicsExtractor g, Font font, int cx, int cy, BlockPos conflict) {
        int step = Math.min(208 / width, 130 / depth);
        int x0 = cx - width * step / 2, y0 = cy - depth * step / 2;
        int x1 = x0 + width * step, y1 = y0 + depth * step;
        g.fill(x0, y0, x1, y1, 0xFF122B39);
        if (step >= 5) {
            for (int x = x0; x < x1; x += step) g.fill(x, y0, x + 1, y1, 0xFF204050);
            for (int y = y0; y < y1; y += step) g.fill(x0, y, x1, y + 1, 0xFF204050);
        }
        g.outline(x0, y0, x1 - x0 + 1, y1 - y0 + 1, conflict == null ? 0xFF45847F : RED);
        int index = 0;
        Tile last = null;
        int inset = step / 6;
        for (var tile : track.tiles()) {
            int x = x0 + (tile.x() - minX) * step, y = y0 + (tile.z() - minZ) * step;
            if (last != null) {
                int dx = tile.dx(last) * step, dy = tile.dz(last) * step;
                g.fill(x - Math.max(0, dx) + inset, y - Math.max(0, dy) + inset,
                        x - Math.min(0, dx) + step - inset, y - Math.min(0, dy) + step - inset, 0xFF54758B);
                if (step >= 14) {
                    int a = x + (step - dx) / 2, b = y + (step - dy) / 2;
                    g.fill(a - 1, b - 1, a + 1, b + 1, MINT);
                }
            }
            last = tile;
        }
        for (var tile : track.tiles()) {
            String label = switch (tile.part()) {
                case LAUNCH -> "S";
                case CORNER -> official ? Integer.toString(++index) : "";
                case TRAY -> "F";
                default -> "";
            };
            if (label.isEmpty() || step < 11) continue;
            int x = x0 + (tile.x() - minX) * step, y = y0 + (tile.z() - minZ) * step;
            int pad = Math.max(0, inset - 1);
            g.fill(x + pad, y + pad, x + step - pad, y + step - pad,
                    tile.part() == Track.Part.CORNER ? GOLD : MINT);
            g.text(font, label, x + (step - font.width(label)) / 2, y + (step - 8) / 2, INK, false);
        }
        if (conflict != null && conflict.getX() >= 0 && conflict.getX() < width
                && conflict.getZ() >= 0 && conflict.getZ() < depth) {
            int x = x0 + conflict.getX() * step, y = y0 + conflict.getZ() * step;
            g.fill(x + 1, y + 1, x + step, y + step, 0xDDC84944);
            g.text(font, "!", x + step / 2 - 1, y + (step - 8) / 2, 0xFFFFFFFF, false);
        }
    }
}
