package VroomKit.client;

import VroomKit.challenge.LocalWork.Pin;
import VroomKit.challenge.RouteDraft;
import VroomKit.challenge.Track.Part;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Keep hit testing and drawing on the same grid even when large blueprints need a fractional scale. */
record StudioMap(int left, int top, int w, int h, double ox, double oy, double step) {
    static StudioMap fit(RouteDraft route, int x, int y, int w, int h) {
        var xs = route.path().stream().mapToInt(Pin::x).summaryStatistics();
        var zs = route.path().stream().mapToInt(Pin::z).summaryStatistics();
        for (var prop : route.props()) {
            xs.accept(prop.x());
            zs.accept(prop.z());
        }
        double step = Math.min(24, Math.min((double) w / Math.max(9, xs.getMax() - xs.getMin() + 5),
                (double) h / Math.max(7, zs.getMax() - zs.getMin() + 5)));
        return new StudioMap(x, y, w, h, x + (w - (xs.getMax() + xs.getMin()) * step) / 2,
                y + (h - (zs.getMax() + zs.getMin()) * step) / 2, step);
    }

    StudioMap pan(double dx, double dy) {
        return new StudioMap(left, top, w, h, ox + dx, oy + dy, step);
    }

    StudioMap zoom(double x, double y, double delta) {
        double next = Math.clamp(step * Math.pow(1.3, delta), .4, 36);
        return new StudioMap(left, top, w, h, x - (x - ox) * next / step, y - (y - oy) * next / step, next);
    }

    boolean inside(double x, double y) { return x >= left && y >= top && x < left + w && y < top + h; }
    int column(double x) { return (int) Math.round((x - ox) / step); }
    int row(double y) { return (int) Math.round((y - oy) / step); }
    int x(double column) { return (int) Math.round(ox + column * step); }
    int y(double row) { return (int) Math.round(oy + row * step); }

    private void cell(GuiGraphicsExtractor g, int x, int z, int tint, double inset) {
        int r = (int) Math.max(1, step * (.5 - inset));
        g.fill(x(x) - r, y(z) - r, x(x) + r, y(z) + r, tint);
    }

    static int tint(Part part) {
        return switch (part) {
            case WALL -> 0xFFE3BA84;
            case ROOF -> 0xFFBC6B54;
            case LAMP -> 0xFFFFE894;
            case PLANTER -> 0xFFDA7182;
            case RIDGE -> 0xFF577359;
            case MEADOW -> 0xFF77B46B;
            case SLOPE -> 0xFF37A48D;
            case BRIDGE -> 0xFF5CC8E9;
            default -> 0xFF8AB0C4;
        };
    }

    private void decor(GuiGraphicsExtractor g, RouteDraft route, boolean onTop) {
        for (var p : route.props()) {
            int color = tint(p.part());
            cell(g, p.x(), p.z(), color, p.part() == Part.LAMP ? .23 : .04);
            if (step >= 10 && (onTop || p.y() > 0)) {
                int x = x(p.x()), y = y(p.z());
                int n = Math.min((int) (step * .35), 1 + p.y());
                g.fill(x - n, y - 1, x + n, y + 1, 0xCCFFFFFF);
            }
        }
    }

    void draw(GuiGraphicsExtractor g, Font font, RouteDraft route, RouteTools tools) {
        boolean edit = tools != null;
        boolean scenery = edit && tools.tool() == RouteTools.Tool.SCENERY;
        g.fill(left, top, left + w, top + h, 0xFF102733);
        g.enableScissor(left, top, left + w, top + h);
        if (step >= 5) {
            for (int i = column(left) - 1; i <= column(left + w); i++) {
                int x = x(i + .5);
                g.fill(x, top, x + 1, top + h, 0xFF1F4051);
            }
            for (int i = row(top) - 1; i <= row(top + h); i++) {
                int y = y(i + .5);
                g.fill(left, y, left + w, y + 1, 0xFF1F4051);
            }
        }
        int mx = column(g.mouseX()), mz = row(g.mouseY());
        boolean hover = inside(g.mouseX(), g.mouseY());
        int r = (int) Math.max(1, step * .32);
        if (scenery && hover) {
            g.fill(x(mx - 5.5), y(mz - .5), x(mx + 5.5), y(mz + .5), 0xFF284A58);
        }
        if (!scenery) decor(g, route, false);
        if (edit && hover && tools.tool() == RouteTools.Tool.ROAD) {
            var last = route.path().getLast();
            boolean aligned = last.x() == mx || last.z() == mz;
            if (!route.markers() && aligned) {
                int a = x(mx), b = y(mz), u = x(last.x()), v = y(last.z());
                g.fill(Math.min(a, u) - r, Math.min(b, v) - r, Math.max(a, u) + r, Math.max(b, v) + r, 0xFF28675F);
            }
        }
        for (int i = 1; i < route.path().size(); i++) {
            var a = route.path().get(i - 1);
            var b = route.path().get(i);
            int ax = x(a.x()), ay = y(a.z()), bx = x(b.x()), by = y(b.z());
            if (route.markers()) {
                int n = (int) Math.min(80, Math.hypot(bx - ax, by - ay) / 5);
                for (int j = 1; j < n; j++) {
                    int u = ax + (bx - ax) * j / n, v = ay + (by - ay) * j / n;
                    g.fill(u, v, u + 2, v + 2, 0xFF6E9BAE);
                }
            } else {
                g.fill(Math.min(ax, bx) - r, Math.min(ay, by) - r, Math.max(ax, bx) + r, Math.max(ay, by) + r,
                        0xFF56788F);
                if (step >= 10) {
                    int u = (ax + bx) / 2, v = (ay + by) / 2;
                    g.fill(u - 1, v - 1, u + 1, v + 1, 0xFFE1FCFF);
                }
            }
        }
        if (route.layers() != null) {
            for (var p : route.layers().tiles()) {
                if (p.part() == Part.SLOPE) cell(g, p.x(), p.z(), tint(p.part()), .12);
                else if (p.part() == Part.BRIDGE) cell(g, p.x(), p.z(), tint(p.part()), .15);
            }
        }
        if (scenery) decor(g, route, true);
        for (int i = 0; i < route.path().size(); i++) {
            var p = route.path().get(i);
            boolean end = i == 0 || i == route.path().size() - 1;
            if (!end && !route.markers() && !route.corner(i)) continue;
            int x = x(p.x()), y = y(p.z());
            int radius = (int) Math.max(end ? 4 : 1, Math.round(step * .43));
            boolean over = edit && tools.tool() == RouteTools.Tool.ROAD && hover && mx == p.x() && mz == p.z();
            int color = end ? 0xFF82E4C2 : route.markers() ? 0xFFCCDFE5 : 0xFFFFC764;
            g.fill(x - radius, y - radius, x + radius, y + radius, over ? 0xFFFFFFFF : color);
            if (route.corner(i)) {
                int stroke = Math.max(1, radius / 4);
                for (int neighbor : new int[]{i - 1, i + 1}) {
                    var next = route.path().get(neighbor);
                    int u = x + (next.x() - p.x()) * (radius - stroke);
                    int v = y + (next.z() - p.z()) * (radius - stroke);
                    g.fill(Math.min(u, x) - stroke, Math.min(v, y) - stroke,
                            Math.max(u, x) + stroke, Math.max(v, y) + stroke, 0xFF573618);
                }
                continue;
            }
            String label = i == 0 ? "S" : end ? "F" : Integer.toString(i);
            int size = font.width(label);
            if (radius >= 4 && size < 2 * radius) {
                float scale = Math.min(1, (radius * 2 - 1) / 9f);
                g.pose().pushMatrix();
                g.pose().translate(x, y).scale(scale);
                g.text(font, label, -size / 2, -4, 0xFF122734, false);
                g.pose().popMatrix();
                if (p.y() != 0) g.text(font, (p.y() > 0 ? "+" : "") + p.y(), x, y - radius - 9, 0xFFFFFFFF);
            }
        }
        if (edit && tools.start() >= 0) {
            var pin = route.path().get(tools.start());
            cell(g, pin.x(), pin.z(), 0xFFFFD77B, .08);
        }
        if (edit && hover) {
            var candidate = tools.preview(route, mx, mz);
            if (candidate != null && tools.tool() == RouteTools.Tool.BRIDGE) {
                int end = route.index(mx, mz), first = tools.start() < 0 ? end : tools.start();
                for (int i = Math.min(first, end) - 2; i <= Math.max(first, end) + 2; i++) {
                    var p = candidate.layers().tiles().get(i);
                    cell(g, p.x(), p.z(), p.part() == Part.BRIDGE ? 0xBC9EEBFF : 0xBC77FFC1, .1);
                }
            }
            int color = candidate == null ? 0xFFFF9983 : 0xFF8DF8D6;
            g.outline(x(mx - .5), y(mz - .5), Math.max(2, (int) step), Math.max(2, (int) step), color);
        }
        g.disableScissor();
        g.outline(left, top, w, h, 0xFF355765);
    }
}
