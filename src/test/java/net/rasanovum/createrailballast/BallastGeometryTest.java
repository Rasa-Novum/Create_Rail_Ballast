package net.rasanovum.createrailballast;

import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackMaterial;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.rasanovum.rosetta.util.RegistryCompat;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BallastGeometryTest {
    private static final Vec3 UP = new Vec3(0, 1, 0);

    @Test
    void railwaysProfilesUseTrackTypeAndTielessMaterial() {
        assertSame(TrackProfile.STANDARD, TrackProfile.of((TrackMaterial) null));
        assertProfile("create", "standard", "andesite", TrackProfile.STANDARD, 19.0 / 16, 1.5, 0, true, true);
        assertProfile("other", "unknown", "andesite", TrackProfile.STANDARD, 19.0 / 16, 1.5, 0, true, true);
        assertProfile("railways", "wide_gauge", "wide", TrackProfile.WIDE, 27.0 / 16, 2, 1, true, true);
        assertProfile("railways", "narrow_gauge", "narrow", TrackProfile.NARROW, .75, 17.0 / 16, 0, true, true);
        assertProfile("railways", "monorail", "monorail", TrackProfile.EXCLUDED, 19.0 / 16, 1.5, 0, false, false);
        assertProfile("railways", "universal", "phantom", TrackProfile.EXCLUDED, 19.0 / 16, 1.5, 0, false, false);
        assertProfile("railways", "wide_gauge", "phantom_wide", TrackProfile.EXCLUDED, 19.0 / 16, 1.5, 0, false, false);
        assertProfile("railways", "narrow_gauge", "phantom_narrow", TrackProfile.EXCLUDED, 19.0 / 16, 1.5, 0, false, false);
        assertProfile("create", "standard", "tieless", TrackProfile.TIELESS, 19.0 / 16, 1.5, 0, true, false);
        assertProfile("railways", "wide_gauge", "tieless_wide", TrackProfile.TIELESS_WIDE, 27.0 / 16, 2, 1, true, false);
        assertProfile("railways", "narrow_gauge", "tieless_narrow", TrackProfile.TIELESS_NARROW, .75, 17.0 / 16, 0, true, false);
    }

    @Test
    void curveCollisionRasterScalesByGaugeAndSkipsNonCollidableProfiles() {
        var curve = curve(new Vec3(1, 64, .5), new Vec3(12.5, 64, 12),
            new Vec3(1, 0, 0), new Vec3(0, 0, -1));
        var center = curve.rasterise();
        var narrow = TrackCollision.rasterise(curve, TrackProfile.NARROW);
        var standard = TrackCollision.rasterise(curve, TrackProfile.STANDARD);
        var wide = TrackCollision.rasterise(curve, TrackProfile.WIDE);
        assertEquals(center, TrackCollision.rasterise(curve, TrackProfile.TIELESS));
        assertEquals(center, TrackCollision.rasterise(curve, TrackProfile.EXCLUDED));
        assertTrue(narrow.size() > center.size());
        assertTrue(standard.size() > narrow.size());
        assertTrue(wide.size() > standard.size());
        assertTrue(wide.keySet().containsAll(standard.keySet()));
    }

    private static void assertProfile(String namespace, String type, String material, TrackProfile expected,
                                      double center, double collision, int core, boolean ballast, boolean collidable) {
        TrackProfile profile = TrackProfile.ofIds(RegistryCompat.getLocation(namespace, type),
            RegistryCompat.getLocation("railways", material));
        assertSame(expected, profile);
        assertEquals(center, profile.centerHalfWidth());
        assertEquals(collision, profile.collisionHalfWidth());
        assertEquals(core, profile.coreHalfWidth());
        assertEquals(ballast, profile.allowsBallast());
        assertEquals(collidable, profile.allowsCollision());
    }

    @Test
    void gaugeFramesAndCurvesRetainShoulderRun() {
        var curve = curve(new Vec3(1, 64, .5), new Vec3(12.5, 64, 12),
            new Vec3(1, 0, 0), new Vec3(0, 0, -1));
        for (var profile : List.of(TrackProfile.NARROW, TrackProfile.WIDE)) {
            double width = profile.centerHalfWidth();
            var frame = new BallastGeometry.Frame(Vec3.ZERO, new Vec3(1, 0, 0), width);
            assertEquals(-width, frame.vertex(1).x);
            assertEquals(width, frame.vertex(2).x);
            assertEquals(-width - .75, frame.vertex(0).x);
            assertEquals(width + .75, frame.vertex(3).x);
            for (var section : BallastGeometry.curveSections(curve, profile)) {
                assertEquals(width * 2, section.start().vertex(1).distanceTo(section.start().vertex(2)), 1e-8);
                assertEquals(width, section.end().centerHalfWidth());
            }
        }
        assertTrue(BallastGeometry.curveSections(curve, TrackProfile.EXCLUDED).isEmpty());
    }

    @Test
    void horizontalHelpersIgnoreHeight() {
        Vec3 vector = new Vec3(3, 12, 4);
        assertEquals(new Vec3(3, 0, 4), BallastGeometry.horizontal(vector));
        assertEquals(0, new Vec3(.6, 0, .8).distanceTo(BallastGeometry.horizontalNormalize(vector)), 1e-9);
        assertEquals(Vec3.ZERO, BallastGeometry.horizontalNormalize(UP));
        assertEquals(5, BallastGeometry.horizontalDistance(new Vec3(1, 50, 2), new Vec3(4, 100, 6)), 1e-9);
    }

    @Test
    void profileSpansTheStandardGaugeAndHasTwoDescendingShoulders() {
        var frame = new BallastGeometry.Frame(Vec3.ZERO, new Vec3(1, 0, 0));
        assertTrue(frame.vertex(1).x < -(.965 + .13125));
        assertTrue(frame.vertex(2).x > .965 + .13125);
        assertEquals(frame.vertex(1).y, frame.vertex(2).y);
        assertTrue(frame.vertex(0).y < frame.vertex(1).y);
        assertTrue(frame.vertex(3).y < frame.vertex(2).y);
        assertEquals(-frame.vertex(0).x, frame.vertex(3).x);
        assertEquals(-frame.vertex(1).x, frame.vertex(2).x);
    }

    @Test
    void createCurveSharesEveryBoundaryAndMatchesStraightTangents() {
        Vec3 start = new Vec3(1, 64, .5);
        Vec3 end = new Vec3(12.5, 64, 12);
        BezierConnection curve = curve(start, end, new Vec3(1, 0, 0), new Vec3(0, 0, -1));
        List<BallastGeometry.Section> sections = BallastGeometry.curveSections(curve);
        assertEquals(curve.getSegmentCount(), sections.size());
        assertFalse(sections.isEmpty());
        for (int i = 1; i < sections.size(); i++) {
            assertSame(sections.get(i - 1).end(), sections.get(i).start());
            for (int column = 0; column < 4; column++)
                assertEquals(sections.get(i - 1).end().vertex(column), sections.get(i).start().vertex(column));
        }
        var first = sections.get(0).start();
        var last = sections.get(sections.size() - 1).end();
        assertEquals(start, first.center());
        assertEquals(end, last.center());
        assertEquals(1, Math.abs(first.lateral().z), 1e-6);
        assertEquals(1, Math.abs(last.lateral().x), 1e-6);
        var reverse = BallastGeometry.curveSections(curve.secondary());
        for (int col = 0; col < 4; col++) {
            assertEquals(0, first.vertex(col).distanceTo(reverse.get(reverse.size() - 1).end().vertex(3 - col)), 1e-5);
            assertEquals(0, last.vertex(col).distanceTo(reverse.get(0).start().vertex(3 - col)), 1e-5);
        }
    }

    @Test
    void risingCurveSharesBoundariesAndReachesItsRaisedEndpoint() {
        var slope = curve(new Vec3(1, 64, .5), new Vec3(12.5, 65, 12),
            new Vec3(1, 0, 0), new Vec3(0, 0, -1));
        List<BallastGeometry.Section> sections = BallastGeometry.curveSections(slope);
        assertEquals(slope.getSegmentCount(), sections.size());
        assertEquals(64, sections.get(0).start().center().y, 1e-6);
        assertEquals(65, sections.get(sections.size() - 1).end().center().y, 1e-6);
        for (int i = 1; i < sections.size(); i++)
            assertSame(sections.get(i - 1).end(), sections.get(i).start());
    }

    private static BezierConnection curve(Vec3 start, Vec3 end, Vec3 startAxis, Vec3 endAxis) {
        return new BezierConnection(Couple.create(BlockPos.containing(start), BlockPos.containing(end)),
            Couple.create(start, end), Couple.create(startAxis, endAxis), Couple.create(UP, UP), true, false, null);
    }
}
