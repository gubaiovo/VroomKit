package VroomKit.client;

import VroomKit.ride.LoopTrack;
import VroomKit.ride.RidePose;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Local +Z is the nose. Rails and chassis use the same contact line as the server. */
final class RideMesh extends ToyMesh {
    private static final int INK = 0xff182339, TYRE = 0xff364056, HUB = 0xffb1c4d7;
    private static final int AQUA = 0xff47dace, TEAL = 0xff087f98, RED = 0xffed4d3e;
    private static final int CREAM = 0xfffff6d7, AMBER = 0xffffaf24;

    static RideMesh racer() {
        var m = new RideMesh();
        m.box(-.18f, .060f, -.30f, .18f, .135f, .32f, INK);
        m.prism(-.17f, .115f, -.30f, .17f, .19f, .225f, .19f, AQUA, .017f);
        m.prism(-.15f, .09f, .17f, .15f, .20f, .385f, .13f, RED, .018f);
        m.prism(-.028f, .135f, .165f, .028f, .207f, .38f, .14f, CREAM);
        m.box(-.2f, .07f, .339f, .2f, .10f, .40f, TEAL);
        m.box(-.105f, .183f, -.17f, .105f, .2f, .11f, INK);
        m.box(-.119f, .193f, -.19f, .119f, .306f, -.128f, TEAL);
        for (int side : new int[]{-1, 1}) {
            float x = .147f * side;
            m.box(x - .031f, .12f, -.23f, x + .031f, .22f, .175f, TEAL);
            m.box(x - .024f, .22f, -.08f, x + .024f, .235f, .09f, CREAM);
            m.box(x - .016f, .17f, -.30f, x + .016f, .317f, -.25f, INK);
            m.box(x - .032f, .14f, -.315f, x + .032f, .183f, -.302f, RED);
            m.box(.1f * side - .029f, .117f, .374f, .1f * side + .029f, .146f, .393f, GLOW);
            for (float z : new float[]{-.221f, .227f}) m.wheel(.193f * side, .087f, z, .087f, .071f);
        }
        m.prism(-.22f, .304f, -.355f, .22f, .362f, -.239f, .34f, RED, .01f);
        m.box(-.045f, .361f, -.355f, .045f, .365f, -.335f, CREAM);
        return m;
    }

    private void wheel(float x, float y, float z, float r, float width) {
        for (int i = 0; i < 12; i++) {
            var a = new Vector3f(0, (float) Math.cos(i * Math.PI / 6), (float) Math.sin(i * Math.PI / 6));
            var b = new Vector3f(0, (float) Math.cos((i + 1) * Math.PI / 6), (float) Math.sin((i + 1) * Math.PI / 6));
            var l = new Vector3f(x - width / 2, y, z);
            var h = new Vector3f(x + width / 2, y, z);
            face(new Vector3f(l).fma(r, a), new Vector3f(l).fma(r, b),
                    new Vector3f(h).fma(r, b), new Vector3f(h).fma(r, a), i % 2 == 0 ? TYRE : INK);
            for (int side : new int[]{-1, 1}) {
                var point = side > 0 ? h : l;
                var u = side > 0 ? a : b;
                var v = side > 0 ? b : a;
                face(new Vector3f(point).fma(r, u), new Vector3f(point).fma(r, v),
                        new Vector3f(point).fma(r * .58f, v), new Vector3f(point).fma(r * .58f, u), INK);
                face(new Vector3f(point).fma(r * .58f, u), new Vector3f(point).fma(r * .58f, v),
                        new Vector3f(point).fma(r * .18f, v), new Vector3f(point).fma(r * .18f, u), i % 3 == 0 ? CREAM : HUB);
            }
        }
        box(x - width * .52f, y - r * .18f, z - r * .18f, x + width * .52f, y + r * .18f, z + r * .18f, AMBER);
    }

    static RideMesh boat() {
        var m = new RideMesh();
        int marine = 0xff1278b6;
        m.prism(-.218f, -.105f, -.362f, .218f, .105f, .266f, .165f, marine, .02f);
        m.box(-.2f, .101f, -.32f, .2f, .14f, .23f, CREAM);
        m.prism(-.177f, -.047f, .254f, .177f, .157f, .372f, .194f, marine, .02f);
        m.prism(-.096f, .06f, .362f, .096f, .18f, .469f, .223f, AQUA, .015f);
        m.box(-.121f, .143f, -.165f, .121f, .231f, .024f, AMBER);
        m.box(-.128f, .183f, -.212f, .128f, .317f, -.147f, RED);
        m.box(-.105f, .118f, -.443f, .105f, .248f, -.33f, INK);
        m.box(-.111f, .242f, -.452f, .111f, .273f, -.32f, RED);
        m.box(-.148f, .177f, .123f, .148f, .281f, .166f, TEAL);
        m.box(-.174f, .274f, .122f, .174f, .294f, .17f, AQUA);
        m.prism(-.06f, .156f, .182f, .06f, .205f, .392f, .217f, CREAM);
        for (int side : new int[]{-1, 1}) {
            float x = .215f * side;
            m.prism(x - .041f, .018f, -.39f, x + .041f, .172f, .26f, .222f, CREAM, .022f);
            m.prism(x - .045f, .045f, -.394f, x + .045f, .096f, .23f, .127f, RED, .009f);
            m.box(x - .022f, .153f, -.296f, x + .022f, .197f, -.191f, AMBER);
            m.box(x - .031f, .155f, .198f, x + .031f, .238f, .244f, GLOW);
        }
        return m;
    }

    static RideMesh rails() {
        var m = new RideMesh();
        m.section(-.42, LoopTrack.ENTRY, 24, TEAL);
        m.section(LoopTrack.ENTRY, LoopTrack.ENTRY + LoopTrack.ARC, 64, RED);
        m.section(LoopTrack.ENTRY + LoopTrack.ARC, LoopTrack.LIP + LoopTrack.ARC, 24, TEAL);
        m.section(LoopTrack.RECEIVE + LoopTrack.ARC, LoopTrack.STOP + LoopTrack.ARC + .4, 20, AQUA);
        for (float x : new float[]{-.50f, .17f, -1.17f}) {
            m.box(x - .073f, 0, 3.925f, x + .073f, .115f, 4.075f, INK);
        }
        for (float x : new float[]{-1.19f, -.81f}) {
            m.box(x - .04f, 0, 8.07f, x + .04f, .35f, 8.16f, RED);
            m.box(x - .06f, .11f, 9.87f, x + .06f, .15f, 9.95f, GLOW);
        }
        m.box(-1.31f, 0, 13.39f, -.69f, .212f, 13.46f, TEAL);
        for (int i = 0; i < 6; i++) {
            float x = -1.3f + i * .1f;
            m.box(x, .092f, 13.38f, x + .1f, .197f, 13.391f, i % 2 == 0 ? CREAM : INK);
        }
        return m;
    }

    private void section(double start, double end, int count, int color) {
        for (int i = 0; i < count; i++) {
            double step = (end - start) / count;
            var a = LoopTrack.sample(start + step * i);
            var b = LoopTrack.sample(start + step * (i + 1));
            if (i % 2 == 0) {
                beam(a, LoopTrack.sample(start + step * (i + .58)), -.32, .32, -.10, -.052, TEAL,
                        i % 8 == 0 ? AMBER : HUB);
            }
            beam(a, b, -.25, -.135, -.064, 0, color, CREAM);
            beam(a, b, .135, .25, -.064, 0, color, CREAM);
            beam(a, b, -.024, .024, -.06, -.012, INK, i % 6 == 0 ? GLOW : color);
        }
    }

    private void beam(RidePose start, RidePose end, double lo, double hi, double base, double roof, int side, int top) {
        var a = point(start.offset(lo, base, 0));
        var b = point(start.offset(hi, base, 0));
        var c = point(end.offset(hi, base, 0));
        var d = point(end.offset(lo, base, 0));
        var e = point(start.offset(lo, roof, 0));
        var f = point(start.offset(hi, roof, 0));
        var g = point(end.offset(hi, roof, 0));
        var h = point(end.offset(lo, roof, 0));
        face(a, b, c, d, side);
        face(e, h, g, f, top);
        face(a, d, h, e, side);
        face(b, f, g, c, side);
        face(a, e, f, b, side);
        face(d, c, g, h, side);
    }

    private static Vector3f point(Vec3 p) { return new Vector3f((float) p.x, (float) p.y, (float) p.z); }
}
