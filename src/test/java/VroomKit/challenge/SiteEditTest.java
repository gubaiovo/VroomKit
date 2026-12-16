package VroomKit.challenge;

import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.CourseBook.Problem;
import VroomKit.challenge.SiteEdit.Action;
import VroomKit.challenge.SiteEdit.Note;
import VroomKit.challenge.SiteParts.Group;
import VroomKit.challenge.Track.Part;
import io.netty.buffer.Unpooled;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SiteEditTest {
    private final RegistryFriendlyByteBuf buffer =
            new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
    private final Official street = Official.find("vroomkit:c03", 1);

    @AfterEach void release() { buffer.release(); }

    @Test void filterSeparatesAllFivePairsAndStopsAtARealBlock() {
        for (int i = 0; i < 4; i++) {
            var plan = street.layout(i).track().relativeToStart();
            for (int j = 0; j < 5; j++) {
                var at = SiteAim.bounds(plan, 115 + j).getCenter();
                var eye = at.add(0, 2, 0);
                var end = at.add(0, -.125, 0);
                assertEquals(6 + j, SiteAim.ALL.pick(plan, eye, end));
                assertEquals(6 + j, SiteAim.ROAD.pick(plan, eye, end));
                assertEquals(115 + j, SiteAim.SCENERY.pick(plan, eye, end));
                assertEquals(115 + j, new SiteAim(Group.LEVEL, 0).pick(plan, eye, end));
                assertEquals(-1, SiteAim.ALL.pick(plan, eye, eye.add(0, -.25, 0)));
            }
            assertEquals(-1, SiteAim.ALL.pick(plan, new Vec3(-40, 0, -40), Vec3.ZERO.add(-36, 0, -40)));
        }
    }

    @Test void reportingWhyARayMissesNeverExtendsItsReachOrCutsThroughAWall() {
        var track = street.layout(0).track();
        var spot = SiteAim.bounds(track, 1).getCenter();
        var eye = spot.add(0, 4, 0);
        var down = new Vec3(0, -1, 0);
        var aim = SiteAim.ALL;
        assertEquals(new SiteAim.Hit(1, SiteAim.Miss.NONE), aim.trace(track, eye, spot, down, true));
        assertEquals(new SiteAim.Hit(-1, SiteAim.Miss.FAR), aim.trace(track, eye, eye.add(down), down, false));
        assertEquals(new SiteAim.Hit(-1, SiteAim.Miss.OBSTRUCTED), aim.trace(track, eye, eye.add(down), down, true));
        var up = down.reverse();
        assertEquals(new SiteAim.Hit(-1, SiteAim.Miss.BLANK), aim.trace(track, eye, eye.add(up), up, false));
        assertEquals(new SiteAim.Hit(-1, SiteAim.Miss.BLANK), SiteAim.SCENERY.trace(track, eye, spot, down, true));
    }

    @Test void aRayOverTheLowEndOfASlopeDoesNotSelectThinAir() {
        for (int turns = 0; turns < 4; turns++) {
            var track = street.layout(turns).track();
            for (int i = 0; i < track.tiles().size(); i++) {
                var tile = track.tiles().get(i);
                if (tile.part() != Part.SLOPE) continue;
                int low = tile.fromHalf() < tile.toHalf() ? 0 : TrackShape.STEPS - 1;
                var center = TrackShape.step(track, i, low).getCenter();
                var from = center.add(0, .72, 0);
                assertEquals(-1, SiteAim.ROAD.pick(track, from, center.add(0, .12, 0)));
                assertEquals(i, SiteAim.ROAD.pick(track, from, center));
            }
        }
    }

    @Test void placingOnePieceDoesNotTreatTheEntirePlanAsNewlyOccupied() {
        var plan = street.layout(0).track().relativeToStart();
        var before = SiteParts.EMPTY.fill(plan, Group.ROAD, 0);
        var after = before.set(plan, 115, Part.MEADOW);
        var paid = new ToyLayout(BlockPos.ZERO, plan, null, null, after);
        var grass = plan.props().get(115 - plan.tiles().size());
        assertEquals(java.util.List.of(new BlockPos(grass.x(), 0, grass.z())), paid.additions(before));
        assertTrue(paid.additions(after).isEmpty());
    }

    @Test void receiptAndEveryEditActionKeepTheSameTargetAcrossTheWire() {
        var site = UUID.randomUUID();
        var token = UUID.randomUUID();
        var plan = ToyLayout.at(new BlockPos(-100, 72, 53), LocalWork.example(street).design());
        var pieces = SiteParts.EMPTY.fill(plan.track(), Group.ROAD, 0);
        var result = new SiteEdit(token, site, street.title(), plan, pieces, true, Note.MISSING, 0,
                new Check(Problem.GROUND, plan.origin()), Map.of(Part.MEADOW, 2, Part.ROOF, 32));
        SiteEdit.CODEC.encode(buffer, result);
        assertEquals(result, SiteEdit.CODEC.decode(buffer));
        for (var mode : SiteAim.filters(plan.track())) for (var action : Action.values()) {
            var request = new SiteEdit.Request(token, action, 115, mode,
                    action == Action.REPLACE ? Part.PLANTER : null, action == Action.SAVE ? "New block" : "");
            SiteEdit.Request.CODEC.encode(buffer, request);
            assertEquals(request, SiteEdit.Request.CODEC.decode(buffer));
        }
        var closed = SiteEdit.closed(site, Note.EXPIRED);
        SiteEdit.CODEC.encode(buffer, closed);
        assertEquals(closed, SiteEdit.CODEC.decode(buffer));
        assertFalse(buffer.isReadable());
        assertThrows(IllegalArgumentException.class, () -> new SiteAim(Group.LEVEL, Track.HEIGHT));
        assertThrows(IllegalArgumentException.class, () -> new SiteAim(Group.ALL, 1));
    }

    @Test void aWorkPageRetainsTheExactUnfinishedSlotsOrLastRefund() {
        var road = street.layout(3).track();
        var piece = SiteParts.EMPTY.set(road, 1, Part.STRAIGHT);
        var at = new BlockPos(-27, 10, 89);
        var view = new Studio(UUID.randomUUID(), Studio.Tab.SHELF, 0, 1, java.util.List.of(), Studio.Mode.DETAIL,
                LocalWork.example(street).json(), false, false, Map.of("straight", 3), false, "",
                new Studio.Addition(at, 3, piece, true), null, null);
        var sites = new Studio(UUID.randomUUID(), Studio.Tab.SITES, 0, 1, java.util.List.of(), Studio.Mode.LIST,
                "", false, false, Map.of(), false, "", null, null, new Studio.Refund(street.title(), at, 136));
        for (var page : java.util.List.of(view, sites)) {
            Studio.CODEC.encode(buffer, page);
            assertEquals(page, Studio.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        }
    }

    @Test void aLiveSurveyNeedsAnActualBlockAndCanExplicitlyReturnControl() {
        var site = ToyLayout.at(BlockPos.ZERO, LocalWork.example(street).design());
        for (var mode : BuildOffer.Mode.values()) {
            if (!mode.placing()) continue;
            var preview = new BuildOffer(UUID.randomUUID(), ToyLayout.Update.CLEAR, site, "Preview", mode,
                    Check.CLEAR, 0, 0, false, false, Footprint.Edge.WEST, null, 1, null);
            BuildOffer.CODEC.encode(buffer, preview);
            assertEquals(preview, BuildOffer.CODEC.decode(buffer));
            assertTrue(preview.live());
            assertFalse(preview.ready());
            assertFalse(preview.canEdit());
            var closed = new BuildOffer.Closed(preview.token());
            BuildOffer.Closed.CODEC.encode(buffer, closed);
            assertEquals(closed, BuildOffer.Closed.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        }
        assertFalse(BuildOffer.Action.EDIT.adjusts());
        assertFalse(BuildOffer.Action.CONFIRM.adjusts());
        assertTrue(BuildOffer.Action.FOLLOW.adjusts());
    }

    @Test void aPlanCannotBeConfirmedAsAnAutomaticPurchase() {
        var site = ToyLayout.at(BlockPos.ZERO, LocalWork.example(street).design());
        for (var mode : new BuildOffer.Mode[]{BuildOffer.Mode.PLAN, BuildOffer.Mode.PLAN_ROAD}) {
            for (var problem : Problem.values()) {
                var preview = new BuildOffer(UUID.randomUUID(), ToyLayout.Update.CLEAR, site, "Preview", mode,
                        new Check(problem, BlockPos.ZERO), 0, 0, false, false, Footprint.Edge.NORTH, BlockPos.ZERO, 0, null);
                assertFalse(preview.ready());
                if (problem == Problem.CLEAR || problem == Problem.OCCUPIED) assertTrue(preview.canEdit());
                if (problem == Problem.PROTECTED || problem == Problem.REACH) assertFalse(preview.canEdit());
            }
        }
    }
}
