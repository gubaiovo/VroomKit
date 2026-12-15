package VroomKit.client;

import VroomKit.challenge.LocalWork.Pin;
import VroomKit.challenge.RouteDraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Keep hit testing and drawing on the same grid even when large blueprints need a fractional scale. */
record StudioMap(int left, int top, int w, int h, double ox, double oy, double step) {
    static StudioMap fit(RouteDraft route, int x, int y, int w, int h) {
        var xs = route.path().stream().mapToInt(Pin::x).summaryStatistics();
        var zs = route.path().stream().mapToInt(Pin::z).summaryStatistics();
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

    void draw(GuiGraphicsExtractor g, Font font, RouteDraft route, boolean edit) {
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
        if (edit && hover) {
            var last = route.path().getLast();
            boolean aligned = last.x() == mx || last.z() == mz;
            if (!route.markers() && aligned) {
                int a = x(mx), b = y(mz), u = x(last.x()), v = y(last.z());
                g.fill(Math.min(a, u) - r, Math.min(b, v) - r, Math.max(a, u) + r, Math.max(b, v) + r, 0xFF28675F);
            }
            int color = route.markers() || aligned || route.corner(route.index(mx, mz)) ? 0xFF8DF8D6 : 0xFFFF9983;
            g.outline(x(mx - .5), y(mz - .5), Math.max(1, (int) step), Math.max(1, (int) step), color);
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
        for (int i = 0; i < route.path().size(); i++) {
            var p = route.path().get(i);
            boolean end = i == 0 || i == route.path().size() - 1;
            if (!end && !route.markers() && !route.corner(i)) continue;
            int x = x(p.x()), y = y(p.z());
            int radius = (int) Math.max(1, step * .43);
            boolean over = edit && hover && mx == p.x() && mz == p.z();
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
            if (radius >= 5 && size < 2 * radius) {
                g.text(font, label, x - size / 2, y - 4, 0xFF122734, false);
                if (p.y() != 0) g.text(font, (p.y() > 0 ? "+" : "") + p.y(), x, y - radius - 9, 0xFFFFFFFF);
            }
        }
        g.disableScissor();
        g.outline(left, top, w, h, 0xFF355765);
    }
}
