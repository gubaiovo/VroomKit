package VroomKit.client;

import VroomKit.workshop.Draft;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static VroomKit.client.WorkshopPlan.AUTO;

/** Top and side projections use the same coordinates as the car mesh. Positive Z goes toward the tail. */
final class WorkshopDiagram {
    static final int GX = 230, GY = 54, RIGHT = 440, BOTTOM = 174;
    static final int PAPER = 0xFFF2F6EC, MUTED = 0xFFB1C9D2, DARK = 0xFF101F2D;
    static final int GOLD = 0xFFFFCB64, MINT = 0xFF66E8BF, BAD = 0xFFFF7786;
    private static final int INK = 0xFF0A1622;

    private WorkshopDiagram() {}

    static int color(Part part) {
        return switch (part) {
            case BRICK -> 0xFF47ADA6;
            case TILE -> 0xFFBCDCD9;
            case SLOPE -> 0xFFFFA248;
            case CURVE_SHELL -> 0xFFB499EA;
            case WINDOW -> 0xFF63C6F0;
            case LIGHT -> 0xFFFFDF72;
            case STICKER -> 0xFFFF819F;
        };
    }

    static void plan(GuiGraphicsExtractor g, Draft draft, WorkshopPlan.Grid grid,
                     int layer, WorkshopPlan.Placement target) {
        g.fill(grid.left() - 1, grid.top() - 1, grid.right() + 1, grid.bottom() + 1, INK);
        for (int x = 0; x < Shell.WIDTH; x++) {
            for (int z = 0; z < grid.columns(); z++) {
                int u = grid.right() - (z + 1) * grid.size(), v = grid.top() + x * grid.size();
                var reserved = Shell.reserved(draft.current().board(), x, z, Math.max(0, layer));
                int cx = u + grid.size() / 2, cy = v + grid.size() / 2;
                if (reserved == null) {
                    g.fill(u, v, u + grid.size() - 1, v + grid.size() - 1, 0xFF294556);
                    g.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFF426479);
                    g.fill(cx - 2, cy - 2, cx + 2, cy - 1, 0xFF588097);
                } else {
                    g.fill(u, v, u + grid.size() - 1, v + grid.size() - 1, 0xFF1D2B3B);
                    g.fill(cx - 3, cy - 1, cx + 3, cy + 1, 0xFF637180);
                }
            }
        }

        // Draw whole parts in height order. A roof can hide just one end of a longer part.
        var pieces = draft.current().pieces();
        for (int y = 0; y < Shell.LAYERS; y++) {
            if (layer != AUTO && y > layer) break;
            for (int i = 0; i < pieces.size(); i++) {
                var p = pieces.get(i);
                if (p.y() != y) continue;
                int u = grid.right() - (p.z() + p.length()) * grid.size(), v = grid.top() + p.x() * grid.size();
                boolean issue = draft.issues().containsKey(i);
                part(g, p, u, v, grid.size(), issue ? BAD : color(p.part()));
                if (p.top() <= layer) {
                    g.fill(u, v, u + p.length() * grid.size() - 1, v + p.width() * grid.size() - 1, 0xB60D1C2A);
                }
            }
        }
        // A disconnected part may sit entirely above this slice, or underneath another piece.
        for (int index : draft.issues().keySet()) {
            var p = pieces.get(index);
            int x = grid.right() - p.z() * grid.size(), y = grid.top() + p.x() * grid.size();
            g.fill(x - 9, y, x, y + 9, INK);
            g.fill(x - 7, y + 1, x - 2, y + 6, BAD);
        }
        if (target != null) footprint(g, grid, target);
    }

    static void highlight(GuiGraphicsExtractor g, WorkshopPlan.Grid grid, Piece piece, boolean removing) {
        int right = grid.right() - piece.z() * grid.size(), top = grid.top() + piece.x() * grid.size();
        int w = piece.length() * grid.size() - 1, h = piece.width() * grid.size() - 1, left = right - w - 1;
        if (!removing) {
            g.outline(left, top, w, h, INK);
            g.outline(left + 1, top + 1, w - 2, h - 2, MINT);
            return;
        }
        g.fill(left, top, left + w, top + h, 0xBDCD374B);
        g.outline(left, top, w, h, BAD);
        g.outline(left + 1, top + 1, w - 2, h - 2, PAPER);
        int cx = left + w / 2, cy = top + h / 2;
        g.fill(cx - 5, cy - 4, cx + 6, cy + 4, INK);
        g.fill(cx - 3, cy - 1, cx + 4, cy + 1, PAPER);
    }

    private static void footprint(GuiGraphicsExtractor g, WorkshopPlan.Grid grid, WorkshopPlan.Placement target) {
        var p = target.piece();
        int right = grid.right() - p.z() * grid.size(), top = grid.top() + p.x() * grid.size();
        int w = p.length() * grid.size(), h = p.width() * grid.size(), left = right - w;
        int accent = target.allowed() ? MINT : BAD;
        g.enableScissor(grid.left() - 1, grid.top() - 1, grid.right() + 1, grid.bottom() + 1);
        g.fill(left, top, right, top + h, target.allowed() ? 0x9050F8CE : 0xACF45368);
        g.outline(left - 1, top - 1, w + 1, h + 1, INK);
        g.outline(left, top, w - 1, h - 1, accent);
        g.outline(left + 1, top + 1, w - 3, h - 3, accent);
        if (w >= 2 * grid.size() && h >= 2 * grid.size()) {
            int cx = left + w / 2, cy = top + h / 2;
            g.fill(cx - 9, cy - 9, cx + 9, cy + 9, INK);
            if (!target.allowed()) cross(g, cx, cy, accent);
            else if (p.part() == Part.SLOPE || p.part() == Part.CURVE_SHELL) arrow(g, cx, cy, p.turn(), accent);
            else {
                for (int i = 0; i < 3; i++) g.fill(cx - 5 + i, cy + i, cx - 3 + i, cy + 2 + i, accent);
                for (int i = 0; i < 7; i++) g.fill(cx - 2 + i, cy + 2 - i, cx + i, cy + 4 - i, accent);
            }
        }
        // The pin stays on the clicked stud when a rectangular footprint turns.
        g.fill(right - 9, top + 2, right - 3, top + 8, INK);
        g.fill(right - 8, top + 3, right - 4, top + 7, PAPER);
        g.disableScissor();
    }

    static void side(GuiGraphicsExtractor g, WorkshopPlan plan, int y, int left, int top,
                     WorkshopPlan.Placement target) {
        var p = target == null ? null : target.piece();
        int count = plan.grid.columns();
        for (int z = 0; z < count; z++) {
            int u = left + 28 * (count - 1 - z) / count;
            int end = left + 28 * (count - z) / count;
            boolean filled = plan.occupied(z, y);
            boolean over = p != null && y >= p.y() && y < p.top() && z >= p.z() && z < p.z() + p.length();
            int color = over ? target.allowed() ? MINT : BAD : filled ? 0xFF8EAFBF : 0xFF476274;
            int h = over ? 5 : filled ? 3 : 1;
            g.fill(u, top + 5 - h, end, top + 5 + h, color);
        }
    }

    static void part(GuiGraphicsExtractor g, Piece p, int u, int v, int cell, int color) {
        int w = p.length() * cell - 1, h = p.width() * cell - 1;
        int cx = u + w / 2, cy = v + h / 2;
        g.fill(u, v, u + w, v + h, color);
        g.fill(u, v, u + w, v + 1, 0x62FFFFFF);
        g.fill(u, v + 1, u + 1, v + h - 2, 0x42FFFFFF);
        g.fill(u, v + h - 2, u + w, v + h, 0x48091D2D);
        g.fill(u + w - 1, v + 1, u + w, v + h - 2, 0x30091D2D);
        if (cell >= 12) {
            for (int i = 1; i < p.length(); i++) {
                g.fill(u + i * cell - 1, v + 1, u + i * cell, v + h - 2, 0x200B2132);
            }
            for (int i = 1; i < p.width(); i++) {
                g.fill(u + 1, v + i * cell - 1, u + w - 1, v + i * cell, 0x200B2132);
            }
        }
        switch (p.part()) {
            case SLOPE, CURVE_SHELL -> {
                boolean slope = p.part() == Part.SLOPE;
                int end = ((p.turn() & 1) == 0 ? w : h) / 2;
                int span = ((p.turn() & 1) == 0 ? h : w) / 2 - 2;
                strip(g, cx, cy, p.turn(), -end + 2, -end + 4, span, 0x78FFFFFF);
                if (!slope) strip(g, cx, cy, p.turn(), -end + 6, -end + 7, span, 0x55FFFFFF);
                if (end >= 9) arrow(g, cx, cy, p.turn(), 0xC5122535);
            }
            case BRICK -> {
                for (int x = 0; x < p.width(); x++) {
                    for (int z = 0; z < p.length(); z++) {
                        int px = u + z * cell + cell / 2, py = v + x * cell + cell / 2;
                        int r = Math.max(1, cell / 4);
                        g.fill(px - r, py - r, px + r, py + r + 1, 0x680E3140);
                        g.fill(px - r, py - r, px + r, py + r - 1, 0x88DCFFFF);
                    }
                }
            }
            case TILE -> g.fill(u + 3, v + 3, u + w / 2, v + 4, 0x90FFFFFF);
            case WINDOW, STICKER -> {
                int end = Math.max(w, h) / 2 - 1;
                int band = Math.max(1, Math.min(w, h) / 4);
                strip(g, cx, cy, p.turn() + 1, -end, end, band, p.part() == Part.WINDOW ? 0xBB275976 : PAPER);
            }
            case LIGHT -> {
                int r = Math.max(1, cell / 4);
                g.fill(cx - r, cy - r, cx + r, cy + r, 0xFFFFFABF);
            }
        }
    }

    // A quarter turn is clockwise in plan space, exactly as in Piece and CarMesh.
    private static void strip(GuiGraphicsExtractor g, int x, int y, int turn, int from, int to, int r, int c) {
        switch (turn & 3) {
            case 0 -> g.fill(x + from, y - r, x + to, y + r, c);
            case 1 -> g.fill(x - r, y + from, x + r, y + to, c);
            case 2 -> g.fill(x - to, y - r, x - from, y + r, c);
            case 3 -> g.fill(x - r, y - to, x + r, y - from, c);
        }
    }

    static void arrow(GuiGraphicsExtractor g, int x, int y, int turn, int color) {
        strip(g, x, y, turn, -6, 0, 1, color);
        for (int i = 0; i < 5; i++) strip(g, x, y, turn, i, i + 1, 5 - i, color);
    }

    private static void cross(GuiGraphicsExtractor g, int x, int y, int color) {
        for (int d = -4; d <= 4; d++) {
            g.fill(x + d - 1, y + d - 1, x + d + 1, y + d + 1, color);
            g.fill(x + d - 1, y - d - 1, x + d + 1, y - d + 1, color);
        }
    }
}
