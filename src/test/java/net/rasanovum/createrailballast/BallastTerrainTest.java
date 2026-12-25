package net.rasanovum.createrailballast;

import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BallastTerrainTest {
    private static final double NOMINAL_RUN = BallastGeometry.OUTER_HALF_WIDTH - BallastGeometry.CENTER_HALF_WIDTH;

    private static final class WorldGrid implements BallastTerrain.CollisionGrid {
        private record Key(int x, int y, int z) {}
        private final Map<Key, List<AABB>> blocks = new HashMap<>();

        WorldGrid fill(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
            for (int x = minX; x <= maxX; x++)
                for (int y = minY; y <= maxY; y++)
                    for (int z = minZ; z <= maxZ; z++)
                        put(x, y, z, new AABB(x, y, z, x + 1, y + 1, z + 1));
            return this;
        }

        WorldGrid put(int x, int y, int z, AABB... aabbs) {
            blocks.put(new Key(x, y, z), List.of(aabbs));
            return this;
        }

        WorldGrid clear(int x, int y, int z) {
            blocks.remove(new Key(x, y, z));
            return this;
        }

        @Override
        public List<AABB> boxes(int x, int y, int z) {
            return blocks.getOrDefault(new Key(x, y, z), List.of());
        }
    }

    @Test
    void terrainFitPreservesGaugeWidth() {
        var grid = new WorldGrid().fill(-4, 4, 63, 63, -2, 2);
        Vec3 lateral = new Vec3(1, 0, 0);
        for (var profile : List.of(TrackProfile.WIDE, TrackProfile.NARROW)) {
            double width = profile.centerHalfWidth();
            var section = new BallastGeometry.Section(
                new BallastGeometry.Frame(new Vec3(.5, 64, 0), lateral, width),
                new BallastGeometry.Frame(new Vec3(.5, 64, 1), lateral, width));
            var fitted = BallastTerrain.fitDetailed(grid, section).section();
            assertEquals(width, fitted.start().centerHalfWidth());
            assertEquals(width, fitted.end().centerHalfWidth());
            assertEquals(section.start().vertex(1), fitted.start().vertex(1));
            assertEquals(section.end().vertex(2), fitted.end().vertex(2));
        }
    }

    @Test
    void wideStraightCoreIncludesBothPerpendicularRows() {
        BlockPos start = new BlockPos(0, 63, 0);
        for (Vec3 direction : List.of(new Vec3(1, 0, 0), new Vec3(1, 1, 0), new Vec3(1, -1, 0))) {
            var wide = TrackCorePaver.sampleStraight(start, direction, 4, TrackProfile.WIDE);
            assertEquals(12, wide.size());
            var standard = TrackCorePaver.sampleStraight(start, direction, 4, TrackProfile.STANDARD);
            assertEquals(4, standard.size());
            assertEquals(standard, TrackCorePaver.sampleStraight(start, direction, 4, TrackProfile.NARROW));
            assertTrue(wide.containsAll(standard));
        }
        var diagonalWide = TrackCorePaver.sampleStraight(start, new Vec3(1, 0, 1), 4, TrackProfile.WIDE);
        var diagonalStandard = TrackCorePaver.sampleStraight(start, new Vec3(1, 0, 1), 4, TrackProfile.STANDARD);
        assertEquals(18, diagonalWide.size());
        assertEquals(4, diagonalStandard.size());
        assertTrue(diagonalWide.containsAll(diagonalStandard));
        for (int i = 0; i < 3; i++) {
            assertTrue(diagonalWide.contains(start.offset(i + 1, 0, i)));
            assertTrue(diagonalWide.contains(start.offset(i, 0, i + 1)));
        }
        assertEquals(Set.of(start, start.offset(0, 0, 1), start.offset(0, 0, -1)),
            TrackCorePaver.sampleStraight(start, new Vec3(1, 0, 0), 1, TrackProfile.WIDE));
        assertEquals(Set.of(start, start.offset(1, 0, -1), start.offset(-1, 0, 1)),
            TrackCorePaver.sampleStraight(start, new Vec3(1, 0, 1), 1, TrackProfile.WIDE));
    }

    @Test
    void rollerSideRecessionAppliesPerEdgeGaugeAndProtectsExcludedAndWideRails() {
        var side = new RollerBackfill.SideRecess();
        PaveTask offsetOne = new PaveTask(1.0, 1.0);
        recordEdge(side, offsetOne, TrackProfile.STANDARD, 0, 0);
        recordEdge(side, offsetOne, TrackProfile.WIDE, 2, 0);
        recordEdge(side, offsetOne, TrackProfile.EXCLUDED, 4, 0);
        side.apply(offsetOne);
        assertEquals(63f, offsetOne.get(Couple.create(0, 0)));
        assertEquals(64f, offsetOne.get(Couple.create(2, 0)));
        assertEquals(64f, offsetOne.get(Couple.create(4, 0)));

        PaveTask offsetTwo = new PaveTask(2.0, 2.0);
        recordEdge(side, offsetTwo, TrackProfile.STANDARD, 0, 0);
        recordEdge(side, offsetTwo, TrackProfile.WIDE, 2, 0);
        recordEdge(side, offsetTwo, TrackProfile.EXCLUDED, 4, 0);
        side.apply(offsetTwo);
        assertEquals(64f, offsetTwo.get(Couple.create(0, 0)));
        assertEquals(63f, offsetTwo.get(Couple.create(2, 0)));
        assertEquals(64f, offsetTwo.get(Couple.create(4, 0)));
    }

    private static void recordEdge(RollerBackfill.SideRecess side, PaveTask task, TrackProfile profile, int x, int z) {
        side.begin(task, profile);
        task.put(x, z, 64f);
        side.end(task);
    }

    @Test
    void elevatedEmbankmentProducesSteepSolidSlopeAndFlaredGroundApron() {
        var grid = new WorldGrid()
            .fill(-3, 6, 63, 63, -1, 3)
            .fill(0, 0, 64, 64, -1, 3);
        Vec3 lateral = new Vec3(1, 0, 0);
        Vec3 crest = new BallastGeometry.Frame(new Vec3(.5, 65.0, .5), lateral).vertex(2);

        var toe = BallastTerrain.probeToe(grid, crest, lateral);
        assertTrue(toe.grounded());
        assertFalse(toe.wall());
        assertTrue(toe.hasSlope(crest));
        assertTrue(toe.hasApron());

        assertEquals(64.0 + BallastTerrain.KNEE_HEIGHT, toe.knee().y, 1e-4);
        assertEquals(crest.x + BallastTerrain.SLOPE_RUN_PER_DROP, toe.knee().x, 1e-4);

        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, toe.point().y, 1e-4);
        assertEquals(toe.knee().x + BallastTerrain.FLARE_RUN, toe.point().x, 1e-4);
    }

    @Test
    void overhangingTopSlabStopsSlopeOnTopWithoutLeakingUnderneath() {
        var grid = new WorldGrid()
            .fill(-3, 5, 63, 63, -2, 4)
            .fill(0, 0, 64, 64, -2, 4)
            .put(2, 64, 0, new AABB(2, 64, 0, 3, 65, 1))
            .put(2, 64, 1, new AABB(2, 64.5, 1, 3, 65, 2));

        Vec3 lateral = new Vec3(1, 0, 0);
        var slabFrame = new BallastGeometry.Frame(new Vec3(.5, 65.5, 1.5), lateral);
        var slabToe = BallastTerrain.probeToe(grid, slabFrame.vertex(2), lateral);
        assertFalse(slabToe.wall());
        assertEquals(65.0 + BallastGeometry.EDGE_HEIGHT, slabToe.point().y, 1e-4);

        var section = new BallastGeometry.Section(
            new BallastGeometry.Frame(new Vec3(.5, 65.5, 1.5), lateral),
            new BallastGeometry.Frame(new Vec3(.5, 65.5, 2.5), lateral));
        var fitted = BallastTerrain.fitDetailed(grid, section);
        assertNotNull(fitted);
        assertEquals(2, fitted.right().spans().size());

        var overSlab = fitted.right().spans().get(0);
        var overGrass = fitted.right().spans().get(1);
        assertEquals(0.5, overSlab.t1(), 0.02);
        assertEquals(overSlab.t1(), overGrass.t0(), 1e-6);
        assertEquals(65.0 + BallastGeometry.EDGE_HEIGHT, overSlab.startToe().point().y, 1e-4);
        assertEquals(65.0 + BallastGeometry.EDGE_HEIGHT, overSlab.endToe().point().y, 1e-4);
        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, overGrass.startToe().point().y, 1e-4);
        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, overGrass.endToe().point().y, 1e-4);
        assertFalse(fitted.right().cheeks().isEmpty());
    }

    @Test
    void stoneLedgeStepSplitsCleanlyAndOnlyAddsCheekWhenSideIsExposed() {
        Vec3 lateral = new Vec3(1, 0, 0);
        var section = new BallastGeometry.Section(
            new BallastGeometry.Frame(new Vec3(.5, 65.5, 1.5), lateral),
            new BallastGeometry.Frame(new Vec3(.5, 65.5, 2.5), lateral));

        var narrow = new WorldGrid()
            .fill(-3, 5, 63, 63, 0, 4)
            .fill(0, 0, 64, 64, 0, 4)
            .put(2, 64, 2, new AABB(2, 64, 2, 2.4, 65, 3))
            .put(2, 64, 3, new AABB(2, 64, 3, 2.4, 65, 4));
        var fittedNarrow = BallastTerrain.fitDetailed(narrow, section);
        assertNotNull(fittedNarrow);
        assertEquals(2, fittedNarrow.right().spans().size());
        var leftSpan = fittedNarrow.right().spans().get(0);
        var rightSpan = fittedNarrow.right().spans().get(1);
        assertEquals(0.5, leftSpan.t1(), 0.02);
        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, leftSpan.startToe().point().y, 1e-4);
        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, leftSpan.endToe().point().y, 1e-4);
        assertEquals(65.0 + BallastGeometry.EDGE_HEIGHT, rightSpan.startToe().point().y, 1e-4);
        assertEquals(65.0 + BallastGeometry.EDGE_HEIGHT, rightSpan.endToe().point().y, 1e-4);
        assertFalse(fittedNarrow.right().cheeks().isEmpty());

        var wide = new WorldGrid()
            .fill(-3, 5, 63, 63, 0, 4)
            .fill(0, 0, 64, 64, 0, 4)
            .fill(2, 5, 64, 64, 2, 4);
        var fittedWide = BallastTerrain.fitDetailed(wide, section);
        assertNotNull(fittedWide);
        assertEquals(2, fittedWide.right().spans().size());
        assertTrue(fittedWide.right().cheeks().stream().noneMatch(c -> c.facing().z > 0.5));
        assertTrue(fittedWide.right().cheeks().stream().anyMatch(c -> c.facing().z < -0.5));
    }

    @Test
    void flatGrassWithOneByOneHoleNeverTunnelsUnderGrassRim() {
        var grid = new WorldGrid()
            .fill(-3, 5, 62, 63, -3, 3)
            .clear(2, 63, 0);

        Vec3 lateral = new Vec3(1, 0, 0);
        var besideHole = new BallastGeometry.Frame(new Vec3(.5, 64.0, .5), lateral);
        var holeRimToe = BallastTerrain.probeToe(grid, besideHole.vertex(2), lateral);
        assertFalse(holeRimToe.wall());
        assertFalse(holeRimToe.hasSlope(besideHole.vertex(2)));
        assertTrue(holeRimToe.hasApron());
        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, holeRimToe.point().y, 1e-4);
        assertEquals(2.0, holeRimToe.point().x, 1e-3);

        var solidGrass = new BallastGeometry.Frame(new Vec3(.5, 64.0, 1.5), lateral);
        var normalToe = BallastTerrain.probeToe(grid, solidGrass.vertex(2), lateral);
        assertFalse(normalToe.wall());
        assertFalse(normalToe.hasSlope(solidGrass.vertex(2)));
        assertTrue(normalToe.hasApron());
        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, normalToe.point().y, 1e-4);
        assertEquals(solidGrass.vertex(2).x + NOMINAL_RUN, normalToe.point().x, 1e-4);

        var farHole = new WorldGrid()
            .fill(-3, 5, 62, 63, -3, 3)
            .clear(3, 63, 0);
        var farToe = BallastTerrain.probeToe(farHole, besideHole.vertex(2), lateral);
        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, farToe.point().y, 1e-4);
        assertEquals(besideHole.vertex(2).x + NOMINAL_RUN, farToe.point().x, 1e-4);
    }

    @Test
    void verticalRetainingWallProducesSolidWallHitWithoutFlare() {
        var grid = new WorldGrid()
            .fill(-3, 5, 63, 63, -2, 2)
            .fill(2, 2, 64, 65, -2, 2);

        Vec3 lateral = new Vec3(1, 0, 0);
        var flatFrame = new BallastGeometry.Frame(new Vec3(.5, 64.0, .5), lateral);
        var flatToe = BallastTerrain.probeToe(grid, flatFrame.vertex(2), lateral);
        assertTrue(flatToe.wall());
        assertEquals(2.0, flatToe.point().x, 1e-4);

        var highFrame = new BallastGeometry.Frame(new Vec3(.5, 65.2, .5), lateral);
        var highToe = BallastTerrain.probeToe(grid, highFrame.vertex(2), lateral);
        assertTrue(highToe.wall());
        assertFalse(highToe.hasApron());
        assertEquals(2.0, highToe.point().x, 1e-4);
    }

    @Test
    void smoothTerrainAndInclineStayUnsplitWithNoCheeks() {
        var grid = new WorldGrid().fill(-4, 5, 63, 63, -1, 4);
        Vec3 lateral = new Vec3(1, 0, 0);

        var flat = new BallastGeometry.Section(
            new BallastGeometry.Frame(new Vec3(.5, 64.0, 0), lateral),
            new BallastGeometry.Frame(new Vec3(.5, 64.0, 1), lateral));
        var fittedFlat = BallastTerrain.fitDetailed(grid, flat);
        assertNotNull(fittedFlat);
        assertEquals(1, fittedFlat.left().spans().size());
        assertEquals(1, fittedFlat.right().spans().size());
        assertTrue(fittedFlat.left().cheeks().isEmpty());
        assertTrue(fittedFlat.right().cheeks().isEmpty());

        var incline = new BallastGeometry.Section(
            new BallastGeometry.Frame(new Vec3(.5, 64.8, 0), lateral),
            new BallastGeometry.Frame(new Vec3(.5, 65.2, 1), lateral));
        var fittedIncline = BallastTerrain.fitDetailed(grid, incline);
        assertNotNull(fittedIncline);
        assertEquals(1, fittedIncline.right().spans().size());
        assertTrue(fittedIncline.right().cheeks().isEmpty());

        var inclinedStep = new WorldGrid()
            .fill(-3, 5, 63, 63, 0, 4)
            .fill(0, 0, 64, 64, 0, 4)
            .fill(2, 2, 64, 64, 2, 4);
        var risingAcrossStep = new BallastGeometry.Section(
            new BallastGeometry.Frame(new Vec3(.5, 65.2, 1.5), lateral),
            new BallastGeometry.Frame(new Vec3(.5, 65.6, 2.5), lateral));
        var fittedStep = BallastTerrain.fitDetailed(inclinedStep, risingAcrossStep);
        assertNotNull(fittedStep);
        assertEquals(2, fittedStep.right().spans().size());
        assertEquals(0.5, fittedStep.right().spans().get(0).t1(), 0.02);
        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, fittedStep.right().spans().get(0).endToe().point().y, 1e-4);
        assertEquals(65.0 + BallastGeometry.EDGE_HEIGHT, fittedStep.right().spans().get(1).startToe().point().y, 1e-4);
    }

    @Test
    void deepDropFallsBackToCompactSolidSkirtWhileTwoBlockDropReachesGround() {
        Vec3 lateral = new Vec3(1, 0, 0);
        var crestTwo = new BallastGeometry.Frame(new Vec3(.5, 66.0, .5), lateral).vertex(2);
        var groundAt64 = new WorldGrid().fill(-2, 6, 63, 63, -1, 2);
        var landed = BallastTerrain.probeToe(groundAt64, crestTwo, lateral);
        assertTrue(landed.grounded());
        assertTrue(landed.hasSlope(crestTwo));
        assertTrue(landed.hasApron());
        assertEquals(64.0 + BallastGeometry.EDGE_HEIGHT, landed.point().y, 1e-4);

        var crestDeep = new BallastGeometry.Frame(new Vec3(.5, 66.5, .5), lateral).vertex(2);
        var extended = BallastTerrain.probeToe(groundAt64, crestDeep, lateral);
        assertTrue(extended.grounded());
        assertFalse(extended.hasApron());
        assertEquals(crestDeep.y - BallastTerrain.MAX_SLOPE_DROP, extended.point().y, 1e-4);

        var voidGrid = new WorldGrid();
        var compact = BallastTerrain.probeToe(voidGrid, crestDeep, lateral);
        assertFalse(compact.grounded());
        assertFalse(compact.hasApron());
        assertEquals(crestDeep.y - NOMINAL_RUN, compact.point().y, 1e-4);
    }

    @Test
    void highEmbankmentPastTwoBlocksStaysExtendedWithoutMidAirNotch() {
        var grid = new WorldGrid()
            .fill(-3, 6, 63, 63, 0, 4)
            .fill(0, 0, 64, 65, 0, 4)
            .fill(2, 2, 64, 64, 2, 4);

        Vec3 lateral = new Vec3(1, 0, 0);
        var section = new BallastGeometry.Section(
            new BallastGeometry.Frame(new Vec3(.5, 65.95, 1.2), lateral),
            new BallastGeometry.Frame(new Vec3(.5, 66.15, 2.2), lateral));
        var fitted = BallastTerrain.fitDetailed(grid, section);
        assertNotNull(fitted);
        assertEquals(2, fitted.right().spans().size());
        var overDirt = fitted.right().spans().get(0);
        var overStone = fitted.right().spans().get(1);
        assertTrue(overDirt.startToe().grounded() && overDirt.endToe().grounded());
        assertEquals(65.0 + BallastGeometry.EDGE_HEIGHT, overStone.startToe().point().y, 1e-4);
        assertEquals(65.0 + BallastGeometry.EDGE_HEIGHT, overStone.endToe().point().y, 1e-4);
    }

    @Test
    void angledTrackGrazingBlockCornerDoesNotEmitSliverQuad() {
        var grid = new WorldGrid()
            .fill(-3, 6, 63, 63, -2, 4)
            .fill(0, 0, 64, 64, -2, 4)
            .fill(2, 2, 64, 64, -1, 0);

        Vec3 lateral = new Vec3(0.99, 0, -0.141).normalize();
        var section = new BallastGeometry.Section(
            new BallastGeometry.Frame(new Vec3(.5, 65.7, 0.5), lateral),
            new BallastGeometry.Frame(new Vec3(.64, 65.7, 1.5), lateral));
        var fitted = BallastTerrain.fitDetailed(grid, section);
        assertNotNull(fitted);
        assertEquals(2, fitted.right().spans().size());
        for (var span : fitted.right().spans()) {
            assertFalse(span.startToe().wall());
            assertFalse(span.endToe().wall());
            assertTrue(span.startCrest().distanceTo(span.endCrest()) >= 1.0 / 16 - 1e-6);
        }
    }

    @Test
    void curveCorePavingStaysUnderCenterlineAndBelowRisingTrackBed() {
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 start = new Vec3(1, 64, .5), end = new Vec3(12.5, 65, 12);
        var curve = new BezierConnection(Couple.create(BlockPos.containing(start), BlockPos.containing(end)),
            Couple.create(start, end), Couple.create(new Vec3(1, 0, 0), new Vec3(0, 0, -1)),
            Couple.create(up, up), true, false, null);
        Map<Long, Integer> columns = TrackCorePaver.sampleCurveColumns(curve, 0, 1);
        assertFalse(columns.isEmpty());
        var wide = TrackCorePaver.sampleCurveColumns(curve, 0, 1, TrackProfile.WIDE);
        assertTrue(wide.keySet().containsAll(columns.keySet()));
        assertTrue(wide.size() > columns.size() * 2);
        assertEquals(columns, TrackCorePaver.sampleCurveColumns(curve, 0, 1, TrackProfile.NARROW));
        assertTrue(TrackCorePaver.sampleCurveColumns(curve, 0, 1, TrackProfile.EXCLUDED).isEmpty());

        var sections = BallastGeometry.curveSections(curve);
        for (var entry : columns.entrySet()) {
            int bx = TrackCorePaver.columnX(entry.getKey());
            int bz = TrackCorePaver.columnZ(entry.getKey());
            int by = entry.getValue();
            double minDist = Double.POSITIVE_INFINITY;
            double nearestY = Double.POSITIVE_INFINITY;
            for (var section : sections) {
                Vec3 mid = section.midpoint();
                double d = Math.hypot((bx + 0.5) - mid.x, (bz + 0.5) - mid.z);
                if (d < minDist) {
                    minDist = d;
                    nearestY = mid.y;
                }
            }
            assertTrue(minDist < 0.85, "Core block too far from centerline: " + minDist);
            assertTrue(by + 1 <= nearestY + 0.15, "Core block top poked above rising track bed");
        }
    }
}
