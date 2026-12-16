package VroomKit.client;

import VroomKit.challenge.Track.Part;
import VroomKit.challenge.Track.Prop;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Miniature scenery on projected roads. Windows face exposed streets and eaves follow joined roofs. */
final class SceneryMesh {
    private static final int WOOD = 0xFF7D4832, TIMBER = 0xFFB06B3C, CREAM = 0xFFFFE2A6;
    private static final int GOLD = 0xFFFFBC43, TEAL = 0xFF16627A, PANE = 0xFF6FBEBF;
    private static final int LEAF = 0xFF35976C, LAWN = 0xFF99CB5B, DARK = 0xFF225265;
    private static final int CLAY = 0xFFC9573D, TILE = 0xFFE27344;
    private static final int[] BLOOMS = {0xFFFF8566, 0xFFFFF1C8, 0xFFEF668B, GOLD};

    private SceneryMesh() {}

    static void add(ToyMesh m, List<Prop> props) {
        if (props.isEmpty()) return;
        var cells = new HashSet<>(props);
        for (var p : props) {
            int mark = m.mark();
            switch (p.part()) {
                case WALL -> wall(m, p, cells);
                case ROOF -> roof(m, p, cells);
                case MEADOW, RIDGE -> lawn(m, p.part() == Part.MEADOW ? .25f : 1);
                case PLANTER -> planter(m);
                case LAMP -> lamp(m);
                default -> throw new IllegalArgumentException("Not scenery");
            }
            m.move(mark, 0, p.x() + .5f, p.y(), p.z() + .5f, 0);
        }
    }

    private static void lawn(ToyMesh m, float height) {
        m.box(-.499f, 0, -.499f, .499f, height - .11f, .499f, height == 1 ? TIMBER : WOOD);
        m.prism(-.5f, height - .11f, -.5f, .5f, height, .5f, height, LAWN, .024f);
        for (int i = 0; i < 3; i++) {
            float x = -.38f + i * .29f, z = i == 1 ? .19f : -.25f;
            m.box(x, height, z, x + .11f, height + .003f, z + .055f, LEAF);
        }
    }

    private static void planter(ToyMesh m) {
        m.box(-.4f, 0, -.4f, .4f, .12f, .4f, WOOD);
        m.prism(-.4f, .12f, -.4f, .4f, .46f, .4f, .46f, TILE, .025f);
        m.box(-.44f, .46f, -.44f, .44f, .56f, .44f, CLAY);
        m.box(-.36f, .56f, -.36f, .36f, .64f, .36f, LEAF);
        for (int i = 0; i < 4; i++) {
            float x = (i % 2) * .42f - .21f, z = (i / 2) * .42f - .21f, top = .82f + i * .05f;
            m.box(x - .045f, .64f, z - .045f, x + .045f, top, z + .045f, LAWN);
            m.box(x - .13f, top - .1f, z - .1f, x + .13f, top, z + .1f, BLOOMS[i]);
            m.box(x - .045f, top, z - .045f, x + .045f, top + .02f, z + .045f, TILE);
        }
    }

    private static void lamp(ToyMesh m) {
        m.box(-.18f, 0, -.18f, .18f, .19f, .18f, DARK);
        m.box(-.16f, .19f, -.16f, .16f, .25f, .16f, GOLD);
        m.box(-.09f, .25f, -.09f, .09f, 1.42f, .09f, TEAL);
        m.box(-.19f, 1.42f, -.19f, .19f, 1.5f, .19f, DARK);
        m.box(-.15f, 1.5f, -.15f, .15f, 1.84f, .15f, ToyMesh.GLOW);
        m.box(-.19f, 1.84f, -.19f, .19f, 1.94f, .19f, TILE);
        m.box(-.08f, 1.94f, -.08f, .08f, 2, .08f, TEAL);
    }

    private static void wall(ToyMesh m, Prop p, Set<Prop> cells) {
        m.box(-.5f, 0, -.5f, .5f, .4f, .5f, CLAY);
        m.box(-.49f, .4f, -.49f, .49f, 1.8f, .49f, CREAM);
        m.box(-.5f, 1.8f, -.5f, .5f, 2, .5f, WOOD);
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI / 2;
            int mark = m.mark();
            m.box(-.5f, .4f, -.5f, -.38f, 1.8f, -.38f, TIMBER);
            if (!neighbor(cells, p, angle)) {
                m.box(-.32f, .64f, -.495f, .32f, 1.56f, -.49f, TEAL);
                m.box(-.26f, .69f, -.498f, .26f, 1.51f, -.495f, PANE);
                m.box(-.024f, .67f, -.5f, .024f, 1.53f, -.498f, CREAM);
                m.box(-.26f, 1.13f, -.501f, .26f, 1.18f, -.498f, CREAM);
                m.box(-.35f, .57f, -.51f, .35f, .65f, -.47f, WOOD);
            }
            m.move(mark, (float) angle, 0, 0, 0, 0);
        }
    }

    private static boolean neighbor(Set<Prop> cells, Prop p, double angle) {
        int x = p.x() - (int) Math.round(Math.sin(angle)), z = p.z() - (int) Math.round(Math.cos(angle));
        return Math.abs(x) <= 64 && Math.abs(z) <= 64 && cells.contains(p.at(x, z));
    }

    private static void roof(ToyMesh m, Prop p, Set<Prop> cells) {
        m.box(-.5f, 0, -.5f, .5f, .13f, .5f, WOOD);
        m.box(-.5f, .13f, -.5f, .5f, .9f, .5f, CLAY);
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI / 2;
            if (neighbor(cells, p, angle)) continue;
            int mark = m.mark();
            for (int j = 0; j < 3; j++) {
                float y = .13f + .25f * j;
                m.prism(-.499f, y, -.54f, .499f, y + .24f, -.49f, y + .24f, TILE, .014f);
            }
            m.move(mark, (float) angle, 0, 0, 0, 0);
        }
        for (int j = 0; j < 4; j++) {
            float x = -.5f + j * .25f;
            m.prism(x, .9f, -.5f, x + .25f, 1, .5f, 1, TILE, .038f);
        }
    }
}
