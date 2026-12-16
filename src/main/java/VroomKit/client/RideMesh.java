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

    // ToyMesh slopes run along +X. The two deck heights here belong to the tail and nose (+Z).
    private void deck(float left, float bottom, float back, float right, float rearHeight,
                      float front, float noseHeight, int color, float rim) {
        int first = mark();
        prism(back, bottom, -right, front, rearHeight, -left, noseHeight, color, rim);
        move(first, (float) (-Math.PI / 2), 0, 0, 0, 0);
    }

    static RideMesh racer() {
        var m = new RideMesh();
        m.box(-.18f, .060f, -.30f, .18f, .135f, .32f, INK);
        m.deck(-.17f, .115f, -.30f, .17f, .19f, .225f, .19f, AQUA, .017f);
        m.deck(-.15f, .09f, .17f, .15f, .20f, .385f, .13f, RED, .018f);
        m.deck(-.028f, .135f, .165f, .028f, .207f, .38f, .14f, CREAM, 0);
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
        m.deck(-.22f, .304f, -.355f, .22f, .362f, -.239f, .34f, RED, .01f);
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

    static RideMesh kart() {
        var m = new RideMesh();
        int green = 0xff149a76, jade = 0xff095966, yellow = 0xffffce42;
        // Split axles, low bucket and rear motor. Two white insets point toward the nose.
        m.box(-.38f, .12f, -.76f, .38f, .225f, .77f, INK);
        m.box(-.37f, .224f, -.38f, .37f, .33f, .45f, jade);
        m.box(-.288f, .318f, -.265f, .288f, .425f, .196f, TYRE);
        m.deck(-.32f, .27f, -.397f, .32f, .935f, -.272f, .82f, jade, .042f);
        m.box(-.26f, .54f, -.28f, .26f, .83f, -.239f, INK);
        m.deck(-.336f, .255f, -.72f, .336f, .398f, -.417f, .46f, green, .036f);
        for (int i = 0; i < 5; i++) {
            float x = i * .096f - .192f;
            m.box(x - .029f, .397f, -.683f, x + .029f, .471f, -.46f, TYRE);
        }
        m.deck(-.35f, .235f, .465f, .35f, .525f, .827f, .327f, yellow, .04f);
        m.deck(-.105f, .323f, .477f, .105f, .536f, .791f, .363f, CREAM, 0);
        m.box(-.034f, .313f, .38f, .034f, .704f, .444f, TYRE);
        m.box(-.175f, .68f, .358f, .175f, .727f, .42f, INK);
        for (int s : new int[]{-1, 1}) {
            float x = s * .449f;
            m.box(x - .1f, .182f, -.309f, x + .1f, .353f, .309f, jade);
            m.deck(x - .099f, .35f, -.307f, x + .099f, .476f, .31f, .403f, green, .024f);
            m.box(x - .11f, .251f, -.095f, x + .11f, .357f, .095f, CREAM);
            m.box(.154f * s - .026f, .614f, .356f, .154f * s + .026f, .778f, .428f, INK);
            m.box(.26f * s - .061f, .29f, -.754f, .26f * s + .061f, .388f, -.717f, RED);
            m.box(.226f * s - .061f, .27f, .817f, .226f * s + .061f, .324f, .852f, GLOW);
            m.box(.284f * s - .025f, .286f, -.677f, .284f * s + .025f, .641f, -.609f, INK);
            m.wheel(.493f * s, .207f, -.536f, .207f, .236f);
            m.wheel(.488f * s, .176f, .577f, .176f, .191f);
        }
        m.box(-.484f, .134f, .783f, .484f, .228f, .898f, jade);
        m.box(-.412f, .155f, -.839f, .412f, .248f, -.713f, INK);
        m.deck(-.511f, .606f, -.789f, .511f, .703f, -.55f, .662f, yellow, .026f);
        m.box(-.065f, .617f, -.798f, .065f, .692f, -.787f, CREAM);
        return m;
    }

    static RideMesh plane() {
        var m = new RideMesh();
        m.deck(-.096f, .108f, -.445f, .096f, .227f, .45f, .243f, RED, .018f);
        m.deck(-.074f, .136f, .434f, .074f, .247f, .583f, .218f, AMBER, .018f);
        m.box(-.083f, .218f, -.146f, .083f, .239f, .095f, TEAL);
        m.box(-.082f, .228f, -.172f, .082f, .298f, -.115f, INK);
        m.box(-.103f, .245f, .139f, .103f, .317f, .167f, AQUA);
        m.box(-.031f, .238f, .206f, .031f, .25f, .433f, CREAM);
        m.box(-.012f, .19f, -.564f, .012f, .422f, -.398f, TEAL);
        m.box(-.017f, .379f, -.568f, .017f, .441f, -.442f, AMBER);
        m.box(-.051f, .046f, -.435f, .051f, .132f, -.361f, INK);
        m.box(-.222f, .065f, .094f, .222f, .147f, .156f, TEAL);
        for (int s : new int[]{-1, 1}) {
            m.wheel(.216f * s, .073f, .126f, .073f, .062f);
            m.foil(s, .071f, .49f, .184f, .213f, .037f, -.104f, .4f, .172f, CREAM);
            m.foil(s, .49f, .558f, .213f, .227f, .02f, -.104f, .172f, .135f, AMBER);
            m.foil(s, .558f, .722f, .227f, .263f, -.016f, -.102f, .135f, .041f, TEAL);
            m.foil(s, .071f, .248f, .191f, .227f, -.036f, -.551f, -.288f, -.376f, CREAM);
            m.foil(s, .248f, .315f, .227f, .242f, -.022f, -.551f, -.376f, -.41f, RED);
        }
        return m;
    }

    private void foil(int side, float inner, float outer, float y, float tip, float sweep,
                      float tail, float leading, float end, int color) {
        var a = new Vector3f(side * inner, y, tail);
        var b = new Vector3f(side * outer, tip, tail + sweep);
        var c = new Vector3f(side * outer, tip, end);
        var d = new Vector3f(side * inner, y, leading);
        var e = new Vector3f(a).add(0, .033f, 0);
        var f = new Vector3f(b).add(0, .033f, 0);
        var g = new Vector3f(c).add(0, .033f, 0);
        var h = new Vector3f(d).add(0, .033f, 0);
        if (side < 0) {
            var swap = a; a = b; b = swap;
            swap = c; c = d; d = swap;
            swap = e; e = f; f = swap;
            swap = g; g = h; h = swap;
        }
        face(a, b, c, d, color);
        face(e, h, g, f, color);
        face(a, e, f, b, color);
        face(d, c, g, h, color);
        face(a, d, h, e, color);
        face(b, f, g, c, color);
    }

    static RideMesh boat() {
        var m = new RideMesh();
        int marine = 0xff1278b6;
        m.deck(-.218f, -.105f, -.362f, .218f, .105f, .266f, .165f, marine, .02f);
        m.box(-.2f, .101f, -.32f, .2f, .14f, .23f, CREAM);
        m.deck(-.177f, -.047f, .254f, .177f, .157f, .372f, .194f, marine, .02f);
        m.deck(-.096f, .06f, .362f, .096f, .18f, .469f, .223f, AQUA, .015f);
        m.box(-.121f, .143f, -.165f, .121f, .231f, .024f, AMBER);
        m.box(-.128f, .183f, -.212f, .128f, .317f, -.147f, RED);
        m.box(-.105f, .118f, -.443f, .105f, .248f, -.33f, INK);
        m.box(-.111f, .242f, -.452f, .111f, .273f, -.32f, RED);
        m.box(-.148f, .177f, .123f, .148f, .281f, .166f, TEAL);
        m.box(-.174f, .274f, .122f, .174f, .294f, .17f, AQUA);
        m.deck(-.06f, .156f, .182f, .06f, .205f, .392f, .217f, CREAM, 0);
        for (int side : new int[]{-1, 1}) {
            float x = .215f * side;
            m.deck(x - .041f, .018f, -.39f, x + .041f, .172f, .26f, .222f, CREAM, .022f);
            m.deck(x - .045f, .045f, -.394f, x + .045f, .096f, .23f, .127f, RED, .009f);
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
