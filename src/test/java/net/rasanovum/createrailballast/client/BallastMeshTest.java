package net.rasanovum.createrailballast.client;

import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.BallastGeometry;
import net.rasanovum.createrailballast.BallastTerrain;
import net.rasanovum.createrailballast.TrackProfile;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.*;

class BallastMeshTest {
    private static final BiPredicate<Vec3, Vec3> FEATHERED = (a, b) -> false;
    private static final BiPredicate<Vec3, Vec3> SOLID = (a, b) -> true;

    private static List<BallastMesh.Quad> build(BallastGeometry.Section section, BallastMesh.Uvs uvs,
                                                BiPredicate<Vec3, Vec3> solidEdge) {
        List<BallastMesh.Quad> mesh = new ArrayList<>();
        BallastMesh.build(mesh, new BallastTerrain.FittedSection(section,
            flatShoulder(section, 1, 0), flatShoulder(section, 2, 3)), uvs, solidEdge);
        return List.copyOf(mesh);
    }

    private static BallastTerrain.Shoulder flatShoulder(BallastGeometry.Section section, int crest, int outer) {
        var start = section.start();
        var end = section.end();
        return new BallastTerrain.Shoulder(List.of(new BallastTerrain.ShoulderSpan(
            0, 1, start.vertex(crest), end.vertex(crest),
            flatToe(start.vertex(crest), start.vertex(outer)), flatToe(end.vertex(crest), end.vertex(outer)))), List.of());
    }

    private static BallastTerrain.Toe flatToe(Vec3 crest, Vec3 point) {
        return new BallastTerrain.Toe(crest, point, false, true, true);
    }

    private static List<BallastMesh.Quad> cap(BallastGeometry.Frame frame, Vec3 leftFront, Vec3 rightFront,
                                              Vec3 outward, BiPredicate<Vec3, Vec3> solidEdge) {
        List<BallastMesh.Quad> mesh = new ArrayList<>();
        BallastMesh.cap(mesh, frame,
            flatToe(frame.vertex(1), frame.vertex(0)), flatToe(frame.vertex(2), frame.vertex(3)),
            flatToe(frame.vertex(1), leftFront), flatToe(frame.vertex(2), rightFront), outward, solidEdge);
        return List.copyOf(mesh);
    }

    @Test
    void centerTexelDensityAndMergingAreGaugeIndependent() {
        Vec3 lateral = new Vec3(1, 0, 0);
        assertEquals(54, BallastTextureLayout.center().width());
        for (var profile : List.of(TrackProfile.NARROW, TrackProfile.STANDARD, TrackProfile.WIDE)) {
            double width = profile.centerHalfWidth();
            List<BallastMesh.Quad> quads = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                var section = new BallastGeometry.Section(
                    new BallastGeometry.Frame(new Vec3(.5, 64, i), lateral, width),
                    new BallastGeometry.Frame(new Vec3(.5, 64, i + 1), lateral, width));
                for (var quad : build(section, BallastMesh.straightUvs(section), FEATHERED)) {
                    if (quad.shoulder()) continue;
                    double texels = (quad.startRight().u() - quad.startLeft().u()) * BallastTextureLayout.WIDTH;
                    assertEquals(width * 2 * BallastTextureLayout.PIXELS - .02, texels, 1e-4);
                    quads.add(quad);
                }
            }
            assertEquals(4, quads.size());
            assertEquals(1, QuadMerger.merge(quads).size());
        }
    }

    @Test
    void bothTrackDirectionsStayWithinThreeQuads() {
        Vec3 lateral = new Vec3(1, 0, 0);
        var start = new BallastGeometry.Frame(new Vec3(.5, 64, 0), lateral,
            new Vec3(-2, 63, 0), new Vec3(2.4375, 64, 0), BallastGeometry.CENTER_HALF_WIDTH);
        var end = new BallastGeometry.Frame(new Vec3(.5, 64.5, 1), lateral,
            new Vec3(-2, 63.5, 1), new Vec3(2.4375, 64.5, 1), BallastGeometry.CENTER_HALF_WIDTH);
        for (var section : List.of(new BallastGeometry.Section(start, end),
                                   new BallastGeometry.Section(end, start))) {
            var uvs = BallastMesh.straightUvs(section);
            var mesh = build(section, uvs, FEATHERED);
            assertEquals(3, mesh.size());
            assertEquals(2, mesh.stream().filter(BallastMesh.Quad::shoulder).count());
            assertEquals(mesh, build(section, uvs, FEATHERED));
            for (var quad : mesh) {
                assertTrue(quad.b().point().subtract(quad.a().point()).cross(quad.c().point().subtract(quad.a().point())).y > 0);
                assertTrue(quad.normal().y > 0);
                for (var vertex : List.of(quad.a(), quad.b(), quad.c(), quad.d()))
                    assertTrue(vertex.u() >= 0 && vertex.u() <= 1);
            }
        }
    }

    @Test
    void straightAndDiagonalQuadsRemainGridAlignedAndMergeAcrossUvBoundary() {
        assertStraightRunMerges(new Vec3(.5, 64, 5), new Vec3(0, 0, 1), new Vec3(1, 0, 0));
        assertStraightRunMerges(new Vec3(5, 64, 5), new Vec3(1, 0, 1), new Vec3(1, 0, -1).normalize());
    }

    private static void assertStraightRunMerges(Vec3 origin, Vec3 step, Vec3 lateral) {
        List<BallastMesh.Quad> quads = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Vec3 start = origin.add(step.scale(i));
            var section = new BallastGeometry.Section(new BallastGeometry.Frame(start, lateral),
                new BallastGeometry.Frame(start.add(step), lateral));
            for (var quad : build(section, BallastMesh.straightUvs(section), FEATHERED)) {
                for (var vertex : List.of(quad.a(), quad.b(), quad.c(), quad.d()))
                    assertEquals(Math.round(vertex.v() * BallastTextureLayout.HEIGHT), vertex.v() * BallastTextureLayout.HEIGHT);
                quads.add(quad);
            }
        }
        assertEquals(30, quads.size());
        assertEquals(3, QuadMerger.merge(quads).size());
    }

    @Test
    void nonCoplanarOrMismatchedUvQuadsDoNotMerge() {
        Vec3 lateral = new Vec3(1, 0, 0);
        var flat = new BallastGeometry.Section(new BallastGeometry.Frame(new Vec3(.5, 64, 0), lateral),
            new BallastGeometry.Frame(new Vec3(.5, 64, 1), lateral));
        var rising = new BallastGeometry.Section(new BallastGeometry.Frame(new Vec3(.5, 64, 1), lateral),
            new BallastGeometry.Frame(new Vec3(.5, 64.5, 2), lateral));
        List<BallastMesh.Quad> bent = new ArrayList<>();
        bent.addAll(build(flat, BallastMesh.straightUvs(flat), FEATHERED));
        bent.addAll(build(rising, BallastMesh.straightUvs(rising), FEATHERED));
        assertEquals(6, QuadMerger.merge(bent).size());

        var nextFlat = new BallastGeometry.Section(new BallastGeometry.Frame(new Vec3(.5, 64, 1), lateral),
            new BallastGeometry.Frame(new Vec3(.5, 64, 2), lateral));
        List<BallastMesh.Quad> mismatchedUv = new ArrayList<>();
        mismatchedUv.addAll(build(flat, BallastMesh.straightUvs(flat), FEATHERED));
        mismatchedUv.addAll(build(nextFlat, new BallastMesh.Uvs(BallastMesh.Phase.at(1.25), BallastMesh.Phase.at(2.25)), FEATHERED));
        assertEquals(6, QuadMerger.merge(mismatchedUv).size());
    }

    @Test
    void ninetyDegreeCurvesKeepEachStripUnshearedInEveryOrientation() {
        for (int rotation = 0; rotation < 4; rotation++) {
            for (int direction : new int[] { -1, 1 }) {
                var phase = BallastMesh.Phase.at(3);
                for (int i = 0; i < 18; i++) {
                    double start = rotation * Math.PI / 2 + direction * i * Math.PI / 36;
                    double end = start + direction * Math.PI / 36;
                    var section = new BallastGeometry.Section(curveFrame(start), curveFrame(end));
                    var next = phase.advance(section);
                    var mesh = build(section, new BallastMesh.Uvs(phase, next), FEATHERED);
                    assertEquals(3, mesh.size());
                    for (int strip = 0; strip < 3; strip++) {
                        var quad = mesh.get(strip);
                        assertEquals(quad.startLeft().v(), quad.startRight().v());
                        assertEquals(quad.endLeft().v(), quad.endRight().v());
                        double length = (quad.startLeft().point().distanceTo(quad.endLeft().point())
                            + quad.startRight().point().distanceTo(quad.endRight().point())) * .5;
                        assertEquals(length, next.get(strip) - phase.get(strip), 1e-6);
                        assertEquals(BallastTextureLayout.gridV(phase.get(strip)), quad.startLeft().v());
                        assertEquals(BallastTextureLayout.gridV(next.get(strip)), quad.endLeft().v());
                    }
                    assertTrue(next.get(0) < next.get(1) && next.get(1) < next.get(2));
                    phase = next;
                }
            }
        }
    }

    private static BallastGeometry.Frame curveFrame(double angle) {
        Vec3 radial = new Vec3(Math.cos(angle), 0, Math.sin(angle));
        return new BallastGeometry.Frame(radial.scale(8).add(0, 64, 0), radial);
    }

    @Test
    void terminalCornersFollowTheirOwnPhysicalTextureScale() {
        var frame = new BallastGeometry.Frame(new Vec3(0, 64, 0), new Vec3(1, 0, 0));
        Vec3 outward = new Vec3(0, 0, 1);
        Vec3 left = frame.vertex(1).add(0, -.1, .75);
        Vec3 right = frame.vertex(2).add(0, -.1, .75);
        var faces = cap(frame, left, right, outward, FEATHERED);
        assertEquals(3, faces.size());
        for (var face : faces) assertTrue(face.terminal() && face.shoulder());
        for (int i = 1; i < faces.size(); i++) {
            var corner = faces.get(i);
            Vec3 toe = frame.vertex(i == 1 ? 0 : 3);
            Vec3 front = i == 1 ? left : right;
            var vertices = List.of(corner.a(), corner.b(), corner.c(), corner.d());
            var toeUv = vertices.stream().filter(v -> v.point().equals(toe)).findFirst().orElseThrow();
            var frontUv = vertices.stream().filter(v -> v.point().equals(front)).findFirst().orElseThrow();
            Vec3 crest = frame.vertex(i == 1 ? 1 : 2);
            var crestUv = vertices.stream().filter(v -> v.point().equals(crest)).findFirst().orElseThrow();
            var band = BallastTextureLayout.corner(crest.distanceTo(toe), crest.distanceTo(front));
            assertEquals(crestUv.u(), frontUv.u());
            assertEquals(crestUv.v(), toeUv.v());
            assertEquals(band.far(), toeUv.u());
            assertEquals((float) band.depth() / BallastTextureLayout.HEIGHT, frontUv.v());
        }
    }

    @Test
    void opaqueTerminalCapAndCornersUseSolidBands() {
        var frame = new BallastGeometry.Frame(new Vec3(0, 64, 0), new Vec3(1, 0, 0));
        Vec3 left = frame.vertex(1).add(0, -.1, .75);
        Vec3 right = frame.vertex(2).add(0, -.1, .75);
        var faces = cap(frame, left, right, new Vec3(0, 0, 1), SOLID);
        assertEquals(3, faces.size());
        var rotatedSolid = BallastTextureLayout.solid(true);
        for (var vertex : List.of(faces.get(0).a(), faces.get(0).b(), faces.get(0).c(), faces.get(0).d()))
            assertTrue(vertex.u() >= rotatedSolid.near() && vertex.u() <= rotatedSolid.far());
        var straightSolid = BallastTextureLayout.solid(false);
        for (int i = 1; i < faces.size(); i++) {
            var corner = faces.get(i);
            for (var vertex : List.of(corner.a(), corner.b(), corner.c(), corner.d()))
                assertTrue(vertex.u() >= straightSolid.near() && vertex.u() <= straightSolid.far());
        }
    }

    @Test
    void matchingMaterialUsesOpaqueBandWithoutAddingFaces() {
        var lateral = new Vec3(1, 0, 0);
        var section = new BallastGeometry.Section(new BallastGeometry.Frame(new Vec3(0, 64, 0), lateral),
            new BallastGeometry.Frame(new Vec3(0, 64, 1), lateral));
        var quads = build(section, BallastMesh.straightUvs(section), SOLID);
        var band = BallastTextureLayout.solid(false);
        assertEquals(3, quads.size());
        for (var quad : quads) if (quad.shoulder()) {
            for (var vertex : List.of(quad.a(), quad.b(), quad.c(), quad.d()))
                assertTrue(vertex.u() >= band.near() && vertex.u() <= band.far());
        }
        for (int y = 0; y < BallastTextureLayout.HEIGHT; y++)
            for (int x = band.start(); x < band.start() + band.width(); x++)
                assertTrue(BallastTextureLayout.opaque(x, y, band));
    }

    @Test
    void cornerMaskFeathersTheDiagonalButPreservesTextureAxes() {
        var band = BallastTextureLayout.corner(1, 1);
        assertTrue(BallastTextureLayout.opaque(band.start(), 0, band));
        assertFalse(BallastTextureLayout.opaque(band.start() + 15, 15, band));
        int holes = 0;
        for (int x = 0; x < 16; x++) for (int y = 0; y < 16 - x; y++) {
            if (!BallastTextureLayout.opaque(band.start() + x, y, band)) {
                assertTrue(x + y >= 9);
                holes++;
            }
        }
        assertTrue(holes > 0);
        assertFalse(band.transpose());
    }

    @Test
    void transitionDithersAtBothEndsWithoutChangingInteriorPixels() {
        int start = 0, end = 0, base = 0;
        for (int x = 0; x < 64; x++) {
            for (int y = 0; y < 16; y++) {
                int choice = BallastTextureLayout.transitionSource(x, y, 16, 23, true, true);
                if (y >= 6 && y < 10) assertEquals(0, choice);
                if (choice == 1) { assertTrue(y < 6); start++; }
                if (choice == 2) { assertTrue(y >= 10); end++; }
                if (choice == 0) base++;
                assertNotEquals(2, BallastTextureLayout.transitionSource(x, y, 16, 23, true, false));
                assertNotEquals(1, BallastTextureLayout.transitionSource(x, y, 16, 23, false, true));
            }
        }
        assertTrue(start > 0 && end > 0 && base > start + end);
    }

    @Test
    void transitionKeyRemapsUAndClampsVWithinStrip() {
        var key = new BallastTextures.Key(null, null, null, 16, 0);
        assertTrue(key.transition());
        float edge = (float) BallastTextureLayout.STRAIGHT_WIDTH / BallastTextureLayout.WIDTH;
        assertEquals(1f, key.u(edge), 1e-6f);
        float firstV = BallastTextureLayout.gridV(2);
        float endV = BallastTextureLayout.gridV(3);
        assertEquals(.01f / 16, key.v(firstV, firstV), 1e-6f);
        assertEquals(15.99f / 16, key.v(endV, firstV), 1e-6f);
    }

    @Test
    void texturePruningHandlesFirstRunExpiryClockRollbackAndOverflow() {
        assertTrue(BallastTextures.shouldPrune(false, 0, 0));
        assertTrue(BallastTextures.shouldPrune(false, Long.MIN_VALUE, 0));
        assertFalse(BallastTextures.shouldPrune(true, 100, 100 + BallastTextures.PRUNE_INTERVAL - 1));
        assertTrue(BallastTextures.shouldPrune(true, 100, 100 + BallastTextures.PRUNE_INTERVAL));
        assertTrue(BallastTextures.shouldPrune(true, 100, 50));
        assertTrue(BallastTextures.shouldPrune(true, Long.MIN_VALUE, 0));
        assertTrue(BallastTextures.shouldPrune(true, -10, Long.MAX_VALUE));

        assertFalse(BallastTextures.isExpired(100, 100));
        assertFalse(BallastTextures.isExpired(100, 100 + BallastTextures.EVICT_TICKS));
        assertTrue(BallastTextures.isExpired(100, 100 + BallastTextures.EVICT_TICKS + 1));
        assertTrue(BallastTextures.isExpired(100, 99));
        assertTrue(BallastTextures.isExpired(Long.MIN_VALUE, 0));
        assertTrue(BallastTextures.isExpired(-10, Long.MAX_VALUE));
    }

    @Test
    void shoulderTextureHasTransparentPixelsOnlyInItsFeather() {
        var band = BallastTextureLayout.shoulder(.75, false);
        int holes = 0;
        for (int y = 0; y < BallastTextureLayout.HEIGHT; y++) {
            for (int x = band.start(); x < band.start() + band.width(); x++) {
                if (!BallastTextureLayout.opaque(x, y, band)) {
                    assertTrue(x >= band.start() + band.width() - BallastTextureLayout.FEATHER);
                    holes++;
                }
            }
        }
        assertTrue(holes > 0 && holes < BallastTextureLayout.HEIGHT * BallastTextureLayout.FEATHER);
    }

    @Test
    void splitShoulderMarksBoundaryEdgesEmitsVerticalCheekAndKeepsWallUvsProportional() {
        Vec3 lateral = new Vec3(1, 0, 0);
        var start = new BallastGeometry.Frame(new Vec3(.5, 65.5, 0), lateral);
        var end = new BallastGeometry.Frame(new Vec3(.5, 65.5, 1), lateral);
        var section = new BallastGeometry.Section(start, end);
        Vec3 midCrest = start.vertex(2).lerp(end.vertex(2), .5);

        var leftShoulder = new BallastTerrain.Shoulder(List.of(new BallastTerrain.ShoulderSpan(
            0, 1, start.vertex(1), end.vertex(1),
            new BallastTerrain.Toe(start.vertex(1).add(-.4, -.05, 0), true),
            new BallastTerrain.Toe(end.vertex(1).add(-1.2, -.15, 0), true))), List.of());

        var rightShoulder = new BallastTerrain.Shoulder(List.of(
            new BallastTerrain.ShoulderSpan(0, .5, start.vertex(2), midCrest,
                new BallastTerrain.Toe(start.vertex(2).add(1.5, -1.5, 0), false),
                new BallastTerrain.Toe(midCrest.add(1.5, -1.5, 0), false)),
            new BallastTerrain.ShoulderSpan(.5, 1, midCrest, end.vertex(2),
                new BallastTerrain.Toe(midCrest.add(.75, -.5, 0), false),
                new BallastTerrain.Toe(end.vertex(2).add(.75, -.5, 0), false))),
            List.of(new BallastTerrain.StepCheek(
                midCrest.add(.5, -.5, 0),
                midCrest.add(.5, -1.5, 0),
                midCrest.add(1.5, -1.5, 0),
                new Vec3(0, 0, 1))));

        var fitted = new BallastTerrain.FittedSection(section, leftShoulder, rightShoulder);
        List<BallastMesh.Quad> quads = new ArrayList<>();
        BallastMesh.build(quads, fitted, BallastMesh.straightUvs(section), FEATHERED);

        assertEquals(5, quads.size());

        var solid = BallastTextureLayout.solid(false);
        var wallQuad = quads.get(0);
        assertTrue(wallQuad.shoulder() && !wallQuad.terminal());
        assertTrue(wallQuad.startLeft().u() >= solid.near() && wallQuad.startLeft().u() <= solid.far());
        assertTrue(wallQuad.endLeft().u() >= solid.near() && wallQuad.endLeft().u() <= solid.far());
        assertTrue(wallQuad.endLeft().u() > wallQuad.startLeft().u());

        var firstHalf = quads.get(2);
        var secondHalf = quads.get(3);
        assertTrue(firstHalf.startEdge() && !firstHalf.endEdge());
        assertTrue(!secondHalf.startEdge() && secondHalf.endEdge());

        var cheek = quads.get(4);
        assertTrue(cheek.terminal() && cheek.shoulder());
        assertEquals(0.0, cheek.normal().y, 1e-6);
        assertEquals(1.0, cheek.normal().z, 1e-6);
    }

    @Test
    void flaredElevatedShoulderEmitsSolidSlopeAndFeatheredApronWithMatchingCap() {
        Vec3 lateral = new Vec3(1, 0, 0);
        var start = new BallastGeometry.Frame(new Vec3(.5, 65.0, 0), lateral);
        var end = new BallastGeometry.Frame(new Vec3(.5, 65.0, 1), lateral);
        var section = new BallastGeometry.Section(start, end);

        Vec3 rStartKnee = start.vertex(2).add(.55, -1.0, 0);
        Vec3 rStartApron = rStartKnee.add(.5, -BallastGeometry.CENTER_HEIGHT + BallastGeometry.EDGE_HEIGHT, 0);
        Vec3 rEndKnee = end.vertex(2).add(.55, -1.0, 0);
        Vec3 rEndApron = rEndKnee.add(.5, -BallastGeometry.CENTER_HEIGHT + BallastGeometry.EDGE_HEIGHT, 0);
        var rStartToe = new BallastTerrain.Toe(rStartKnee, rStartApron, false, true, true);
        var rEndToe = new BallastTerrain.Toe(rEndKnee, rEndApron, false, true, true);

        var lStartToe = new BallastTerrain.Toe(start.vertex(1), start.vertex(1).add(-.75, -.09, 0), false, true, true);
        var lEndToe = new BallastTerrain.Toe(end.vertex(1), end.vertex(1).add(-.75, -.09, 0), false, true, true);

        var fitted = new BallastTerrain.FittedSection(section,
            new BallastTerrain.Shoulder(List.of(new BallastTerrain.ShoulderSpan(0, 1, start.vertex(1), end.vertex(1), lStartToe, lEndToe)), List.of()),
            new BallastTerrain.Shoulder(List.of(new BallastTerrain.ShoulderSpan(0, 1, start.vertex(2), end.vertex(2), rStartToe, rEndToe)), List.of()));

        List<BallastMesh.Quad> quads = new ArrayList<>();
        BallastMesh.build(quads, fitted, BallastMesh.straightUvs(section), FEATHERED);

        assertEquals(4, quads.size());
        var solid = BallastTextureLayout.solid(false);
        var steepSlope = quads.get(2);
        var flaredApron = quads.get(3);
        for (var v : List.of(steepSlope.a(), steepSlope.b(), steepSlope.c(), steepSlope.d()))
            assertTrue(v.u() >= solid.near() && v.u() <= solid.far());
        assertTrue(flaredApron.endRight().u() < solid.near());

        Vec3 outward = new Vec3(0, 0, 1);
        var frontLeft = new BallastTerrain.Toe(end.vertex(1).add(0, -1.0, .55),
            end.vertex(1).add(0, -1.0 - BallastGeometry.CENTER_HEIGHT + BallastGeometry.EDGE_HEIGHT, 1.05), false, true, true);
        var frontRight = new BallastTerrain.Toe(end.vertex(2).add(0, -1.0, .55),
            end.vertex(2).add(0, -1.0 - BallastGeometry.CENTER_HEIGHT + BallastGeometry.EDGE_HEIGHT, 1.05), false, true, true);
        List<BallastMesh.Quad> capQuads = new ArrayList<>();
        BallastMesh.cap(capQuads, end, lEndToe, rEndToe, frontLeft, frontRight, outward, FEATHERED);
        assertTrue(capQuads.size() >= 5);
        for (var q : capQuads) assertTrue(q.terminal() && q.shoulder());
    }

    @Test
    void bezierRampSideSlopesAndFlaredApronsMergeAcrossRoundingWhileRespectingBends() {
        Vec3 lateral = new Vec3(1, 0, 0);
        List<BallastMesh.Quad> slopeQuads = new ArrayList<>();
        List<BallastMesh.Quad> apronQuads = new ArrayList<>();
        double phase = 0;
        double stepZ = 0.52;
        for (int i = 0; i < 12; i++) {
            double z0 = i * stepZ, z1 = (i + 1) * stepZ;
            double drop0 = 0.5 + 0.2 * z0, drop1 = 0.5 + 0.2 * z1;
            double run0 = drop0 * BallastTerrain.SLOPE_RUN_PER_DROP;
            double run1 = drop1 * BallastTerrain.SLOPE_RUN_PER_DROP;
            Vec3 c0 = new Vec3(1.6875, 64.0 + BallastGeometry.CENTER_HEIGHT + drop0, z0);
            Vec3 c1 = new Vec3(1.6875, 64.0 + BallastGeometry.CENTER_HEIGHT + drop1, z1);
            Vec3 k0 = new Vec3(1.6875 + run0, 64.0 + BallastGeometry.CENTER_HEIGHT, z0);
            Vec3 k1 = new Vec3(1.6875 + run1, 64.0 + BallastGeometry.CENTER_HEIGHT, z1);
            Vec3 p0 = new Vec3(k0.x + 0.5, 64.0 + BallastGeometry.EDGE_HEIGHT, z0);
            Vec3 p1 = new Vec3(k1.x + 0.5, 64.0 + BallastGeometry.EDGE_HEIGHT, z1);
            var section = new BallastGeometry.Section(
                new BallastGeometry.Frame(new Vec3(.5, 64.0 + drop0, z0), lateral),
                new BallastGeometry.Frame(new Vec3(.5, 64.0 + drop1, z1), lateral));
            var fitted = new BallastTerrain.FittedSection(section,
                new BallastTerrain.Shoulder(List.of(), List.of()),
                new BallastTerrain.Shoulder(List.of(new BallastTerrain.ShoulderSpan(0, 1, c0, c1,
                    new BallastTerrain.Toe(k0, p0, false, true, true),
                    new BallastTerrain.Toe(k1, p1, false, true, true))), List.of()));
            double nextPhase = phase + k0.distanceTo(k1);
            List<BallastMesh.Quad> built = new ArrayList<>();
            BallastMesh.build(built, fitted, new BallastMesh.Uvs(BallastMesh.Phase.at(phase), BallastMesh.Phase.at(nextPhase)), FEATHERED);
            slopeQuads.add(built.get(1));
            apronQuads.add(built.get(2));
            phase = nextPhase;
        }
        assertEquals(12, slopeQuads.size());
        assertEquals(12, apronQuads.size());
        assertEquals(1, QuadMerger.merge(slopeQuads).size());
        assertEquals(1, QuadMerger.merge(apronQuads).size());
    }

    @Test
    void mergeNeverDropsTrailingQuadsWhenReverseOrderHitsCurvatureLimit() {
        Vec3 lateral = new Vec3(1, 0, 0);
        double[] xs = { 0.0, 0.0, 0.0025, 0.0075 };
        List<BallastMesh.Quad> forward = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            var s = new BallastGeometry.Frame(new Vec3(xs[i], 64, i), lateral);
            var e = new BallastGeometry.Frame(new Vec3(xs[i + 1], 64, i + 1), lateral);
            var section = new BallastGeometry.Section(s, e);
            forward.add(build(section, new BallastMesh.Uvs(BallastMesh.Phase.at(i), BallastMesh.Phase.at(i + 1)), FEATHERED).get(1));
        }
        List<BallastMesh.Quad> reversed = List.of(forward.get(2), forward.get(1), forward.get(0));
        List<BallastMesh.Quad> merged = QuadMerger.merge(reversed);
        double totalZ = merged.stream().mapToDouble(q -> Math.abs(q.endLeft().point().z - q.startLeft().point().z)).sum();
        assertEquals(3.0, totalZ, 1e-6);
    }

    @Test
    void trianglesOnBothSidesOfTrackAlwaysEmitNonDegenerateFirstTriangleFacingOutward() {
        Vec3 lateral = new Vec3(1, 0, 0);
        var start = new BallastGeometry.Frame(new Vec3(.5, 65.0, 0), lateral);
        var end = new BallastGeometry.Frame(new Vec3(.5, 65.0, 1), lateral);
        var section = new BallastGeometry.Section(start, end);
        Vec3 facing = new Vec3(0, 0, -1);

        var leftShoulder = new BallastTerrain.Shoulder(
            List.of(new BallastTerrain.ShoulderSpan(0, 1, start.vertex(1), end.vertex(1),
                new BallastTerrain.Toe(start.vertex(1).add(-.55, -1, 0), start.vertex(1).add(-1.05, -1.09, 0), false, true, true),
                new BallastTerrain.Toe(end.vertex(1).add(-.55, -1, 0), end.vertex(1).add(-.55, -1, 0), false, true, false))),
            List.of(new BallastTerrain.StepCheek(
                start.vertex(1).add(-.55, -1, 0),
                start.vertex(1).add(-.60, -1.09, 0),
                start.vertex(1).add(-1.05, -1.09, 0),
                facing)));

        var rightShoulder = new BallastTerrain.Shoulder(
            List.of(new BallastTerrain.ShoulderSpan(0, 1, start.vertex(2), end.vertex(2),
                new BallastTerrain.Toe(start.vertex(2).add(.55, -1, 0), start.vertex(2).add(1.05, -1.09, 0), false, true, true),
                new BallastTerrain.Toe(end.vertex(2).add(.55, -1, 0), end.vertex(2).add(.55, -1, 0), false, true, false))),
            List.of(new BallastTerrain.StepCheek(
                start.vertex(2).add(.55, -1, 0),
                start.vertex(2).add(.60, -1.09, 0),
                start.vertex(2).add(1.05, -1.09, 0),
                facing)));

        var fitted = new BallastTerrain.FittedSection(section, leftShoulder, rightShoulder);
        List<BallastMesh.Quad> quads = new ArrayList<>();
        BallastMesh.build(quads, fitted, BallastMesh.straightUvs(section), FEATHERED);

        assertEquals(7, quads.size());
        for (var q : quads) {
            Vec3 tri1 = q.b().point().subtract(q.a().point()).cross(q.c().point().subtract(q.a().point()));
            assertTrue(tri1.lengthSqr() > 1e-8, "First triangle (a, b, c) must be non-degenerate");
            assertTrue(tri1.dot(q.normal()) > 0, "First triangle winding must match quad normal");
        }
    }
}
