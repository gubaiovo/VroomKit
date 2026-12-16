package VroomKit.client;

import VroomKit.challenge.RouteDraft;
import VroomKit.challenge.Track.Part;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Follow the route from launch to finish for bridges, or cut across the hovered map row for scenery. */
record RouteSection(int width, int focus, List<Piece> pieces) {
    record Piece(int cell, Part part, double left, double right, boolean proposed) {}
    private static final int HALF = 5;
    private static final int RUN = 25;

    static RouteSection of(RouteDraft route, RouteDraft example, boolean bridge, int x, int z) {
        var show = example == null ? route : example;
        var path = show.path();
        int cursor = route.index(x, z);
        int size = bridge ? Math.min(RUN, path.size()) : 2 * HALF + 1;
        int start = bridge ? Math.clamp(cursor - size / 2, 0, path.size() - size) : x - HALF;
        var pieces = new ArrayList<Piece>();
        for (int i = 0; i < path.size(); i++) {
            var p = path.get(i);
            int cell = (bridge ? i : p.x()) - start;
            if (cell < 0 || cell >= size || !bridge && p.z() != z) continue;
            var tile = show.layers() == null ? null : show.layers().tiles().get(i);
            var part = tile == null ? Part.STRAIGHT : tile.part();
            double from = tile == null ? 0 : tile.fromHalf() * .5;
            double to = tile == null ? 0 : tile.toHalf() * .5;
            if (!bridge && part == Part.SLOPE) {
                int dx = p.x() - path.get(i - 1).x();
                if (dx == 0) from = to = (from + to) * .5;
                else if (dx < 0) {
                    double swap = from;
                    from = to;
                    to = swap;
                }
            }
            boolean pending = bridge && example != null && tile != null && (part == Part.BRIDGE || part == Part.SLOPE)
                    && (route.layers() == null || !tile.equals(route.layers().tiles().get(i)));
            pieces.add(new Piece(cell, part, from, to, pending));
        }
        if (!bridge) {
            for (var p : show.props()) {
                int cell = p.x() - start;
                if (p.z() != z || cell < 0 || cell >= size) continue;
                pieces.add(new Piece(cell, p.part(), p.y(), p.y() + p.part().height,
                        example != null && p == show.props().getLast() && show.props().size() > route.props().size()));
            }
        }
        return new RouteSection(size, bridge ? cursor - start : HALF, List.copyOf(pieces));
    }

    void draw(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, boolean hover) {
        int floor = y + h - 6;
        double height = 1;
        for (var p : pieces) height = Math.max(height, Math.max(p.left, p.right));
        double scale = Math.min(h * .58, (h - 16) / height);
        double step = Math.min(24, (w - 22.0) / width);
        int origin = x + 17 + (int) ((w - 21 - step * width) / 2);
        g.fill(x, y, x + w, y + h, 0xFF102733);
        g.enableScissor(x, y, x + w, y + h);
        if (hover && focus >= 0) {
            int a = origin + (int) (step * focus);
            g.fill(a, y + 1, origin + (int) (step * (focus + 1)), floor, 0xFF284A58);
        }
        int stride = Math.max(1, (int) Math.ceil(11 / scale));
        for (int level = 0; level <= height; level += stride) {
            int v = floor - (int) Math.round(level * scale);
            g.fill(x + 16, v, x + w - 2, v + 1, level == 0 ? 0xFF64889B : 0xFF325360);
            g.text(font, Integer.toString(level), x + 3, v - 4, 0xFFA5C4D0, false);
        }
        for (var p : pieces) {
            int a = origin + (int) (step * p.cell);
            int b = origin + (int) (step * (p.cell + 1));
            int color = StudioMap.tint(p.part);
            if (p.part.scenery()) {
                int u = floor - (int) Math.round(p.right * scale);
                int v = floor - (int) Math.round(p.left * scale);
                int inset = p.part == Part.LAMP ? (b - a) / 3 : 1;
                g.fill(a + inset, u, b - inset, Math.max(u + 1, v - 1), color);
                if (p.proposed) g.outline(a, u - 1, b - a, v - u + 1, 0xFF94FFE0);
            } else {
                for (int px = a; px < b; px++) {
                    double level = p.left + (p.right - p.left) * (px + .5 - a) / (b - a);
                    int v = floor - (int) Math.round(level * scale);
                    g.fill(px, v - 3, px + 1, v, color);
                    if (p.proposed) g.fill(px, v - 4, px + 1, v - 3, 0xFF94FFE0);
                }
            }
        }
        g.disableScissor();
        g.outline(x, y, w, h, 0xFF355765);
    }
}
