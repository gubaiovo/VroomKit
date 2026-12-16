package VroomKit.client;

import VroomKit.challenge.Footprint;
import VroomKit.challenge.Official;
import VroomKit.challenge.Track;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;

/** Preview and driving share a north-up map. Only a packaged template can label gates. */
final class RouteMap {
    private static final int INK = 0xFF0E2130, MINT = 0xFF7CE5C6, GOLD = 0xFFFFC865, RED = 0xFFFF7769;
    private static final int GREEN = 0xFF6FF498, GREY = 0xFFB1CAD9;
    private RouteMap() {}

    static void draw(GuiGraphicsExtractor g, Font font, Official stage, int turns, int cx, int cy, Footprint.Edge edge, BlockPos conflict) {
        var layout = stage.layout(turns);
        int step = Math.min(202 / layout.width(), 126 / layout.depth());
        int width = layout.width() * step, height = layout.depth() * step;
        int x0 = cx - width / 2, y0 = cy - height / 2;
        g.fill(x0, y0, x0 + width, y0 + height, 0xFF122B39);
        if (step >= 5) {
            for (int x = x0; x < x0 + width; x += step) g.fill(x, y0, x + 1, y0 + height, 0xFF204050);
            for (int y = y0; y < y0 + height; y += step) g.fill(x0, y, x0 + width, y + 1, 0xFF204050);
        }
        g.outline(x0, y0, width + 1, height + 1, conflict == null ? 0xFF45847F : RED);
        road(g, font, stage, turns, x0, y0, step, -1, false);
        if (edge != null) {
            var aim = Footprint.of(layout).offset(edge);
            int u = x0 + aim.getX() * step, v = y0 + aim.getZ() * step;
            g.outline(u - 1, v - 1, step + 2, step + 2, MINT);
            if (u == x0) g.fill(u - 3, v, u + 1, v + step, MINT);
            if (u + step == x0 + width) g.fill(u + step, v, u + step + 4, v + step, MINT);
            if (v == y0) g.fill(u, v - 3, u + step, v + 1, MINT);
            if (v + step == y0 + height) g.fill(u, v + step, u + step, v + step + 4, MINT);
        }
        if (conflict != null && conflict.getX() >= 0 && conflict.getX() < layout.width()
                && conflict.getZ() >= 0 && conflict.getZ() < layout.depth()) {
            int x = x0 + conflict.getX() * step, y = y0 + conflict.getZ() * step;
            mark(g, font, "!", x, y, step, RED);
        }
    }

    static void road(GuiGraphicsExtractor g, Font font, Official stage, int turns, int x0, int y0,
                     int step, int passed, boolean finished) {
        var track = stage.layout(turns).track();
        var gates = stage.manifest().checkpoints();
        for (var p : track.props()) {
            int x = x0 + p.x() * step, y = y0 + p.z() * step;
            int color = switch (p.part()) {
                case WALL, ROOF -> 0xFF975E4C;
                case LAMP -> 0xFFFFDC88;
                case PLANTER -> 0xFFC87074;
                default -> 0xFF467A61;
            };
            int pad = p.part() == Track.Part.LAMP ? step / 3 : step / 10;
            g.fill(x + pad, y + pad, x + step - pad, y + step - pad, color);
        }
        int inset = step / 6;
        for (int i = 1; i < track.tiles().size(); i++) {
            var tile = track.tiles().get(i);
            var last = track.tiles().get(i - 1);
            int x = x0 + tile.x() * step, y = y0 + tile.z() * step;
            int dx = tile.dx(last) * step, dy = tile.dz(last) * step;
            int color = tile.high() > 0 || last.high() > 0 ? 0xFF489CB4 : 0xFF597A90;
            g.fill(x - Math.max(0, dx) + inset, y - Math.max(0, dy) + inset,
                    x - Math.min(0, dx) + step - inset, y - Math.min(0, dy) + step - inset, color);
            if (step >= 11) {
                int a = x + (step - dx) / 2, b = y + (step - dy) / 2;
                g.fill(a - 1, b - 1, a + 1, b + 1, MINT);
            }
        }
        for (int i = 0; i < track.tiles().size(); i++) {
            var t = track.tiles().get(i);
            int gate = gates.indexOf(i);
            boolean goal = t.part() == Track.Part.TRAY;
            if (gate < 0 && !goal && i != 0) continue;
            String label = goal ? "F" : i == 0 ? "S" : Integer.toString(gate + 1);
            int color = i == 0 ? MINT : goal ? finished ? GREEN : passed == gates.size() ? GOLD : MINT
                    : passed < 0 || gate == passed ? GOLD : gate < passed ? GREEN : GREY;
            mark(g, font, label, x0 + t.x() * step, y0 + t.z() * step, step, color);
        }
    }

    private static void mark(GuiGraphicsExtractor g, Font font, String label, int x, int y, int step, int color) {
        int width = Math.max(8, step - 2 * Math.max(0, step / 6 - 1));
        int u = x + (step - width) / 2, v = y + (step - width) / 2;
        g.fill(u, v, u + width, v + width, color);
        float scale = Math.min(1f, (width - 1f) / Math.max(9, font.width(label)));
        g.pose().pushMatrix();
        g.pose().translate(u + width * .5f, v + width * .5f).scale(scale);
        g.text(font, label, -font.width(label) / 2, -4, INK, false);
        g.pose().popMatrix();
    }
}
