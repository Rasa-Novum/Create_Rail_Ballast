package net.rasanovum.createrailballast;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.TerrainRaycast.RayHit;

import java.util.List;

import static net.rasanovum.createrailballast.TerrainRaycast.EPSILON;

public final class BallastTerrain {
    private static final double BED_DROP = 1.125;
    private static final double SHOULDER_DROP = 3.0;
    public static final double SLOPE_RUN_PER_DROP = 0.55;
    public static final double KNEE_HEIGHT = BallastGeometry.CENTER_HEIGHT;
    public static final double FLARE_RUN = 0.5;
    private static final double MIN_FLARE_RUN = 0.125;
    private static final double FLARE_BLEND_DROP = 0.25;
    public static final double MAX_SLOPE_DROP = 2.125;
    private static final double NOMINAL_RUN = BallastGeometry.OUTER_HALF_WIDTH - BallastGeometry.CENTER_HALF_WIDTH;

    @FunctionalInterface
    interface CollisionGrid {
        List<AABB> boxes(int x, int y, int z);
    }

    public record Toe(Vec3 knee, Vec3 point, boolean wall, boolean grounded, boolean flared) {
        public Toe(Vec3 point, boolean wall) {
            this(point, point, wall, true, false);
        }

        public boolean hasSlope(Vec3 crest) {
            return crest.distanceToSqr(knee) > 1e-6;
        }

        public boolean hasApron() {
            return flared && knee.distanceToSqr(point) > 1e-6;
        }
    }

    public record ShoulderSpan(double t0, double t1, Vec3 startCrest, Vec3 endCrest, Toe startToe, Toe endToe) {}

    public record StepCheek(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 facing) {
        public StepCheek(Vec3 a, Vec3 b, Vec3 c, Vec3 facing) {
            this(a, b, c, c, facing);
        }
    }

    public record Shoulder(List<ShoulderSpan> spans, List<StepCheek> cheeks) {
        public Toe startProfile(Vec3 fallback) {
            return spans.isEmpty() ? new Toe(fallback, false) : spans.get(0).startToe();
        }

        public Toe endProfile(Vec3 fallback) {
            return spans.isEmpty() ? new Toe(fallback, false) : spans.get(spans.size() - 1).endToe();
        }

        public Vec3 startToe(Vec3 fallback) {
            return startProfile(fallback).point();
        }

        public Vec3 endToe(Vec3 fallback) {
            return endProfile(fallback).point();
        }
    }

    public record FittedSection(BallastGeometry.Section section, Shoulder left, Shoulder right) {}

    private BallastTerrain() {}

    public static boolean isSupported(Level level, BallastGeometry.Section section) {
        return isSupported(TerrainRaycast.grid(level), section);
    }

    static boolean isSupported(CollisionGrid grid, BallastGeometry.Section section) {
        for (double t : new double[] { .25, .5, .75 }) {
            Vec3 center = section.start().center().lerp(section.end().center(), t);
            if (!Double.isNaN(TerrainRaycast.ground(grid, center, BED_DROP))) return true;
        }
        return false;
    }

    public static FittedSection fitDetailed(Level level, BallastGeometry.Section section) {
        return fitDetailed(TerrainRaycast.grid(level), section);
    }

    static FittedSection fitDetailed(CollisionGrid grid, BallastGeometry.Section section) {
        if (!isSupported(grid, section)) return null;
        BallastGeometry.Frame start = section.start(), end = section.end();
        Shoulder left = new ShoulderFitter(grid, start.vertex(1), end.vertex(1),
            start.lateral().scale(-1), end.lateral().scale(-1), start.center(), end.center()).fit();
        Shoulder right = new ShoulderFitter(grid, start.vertex(2), end.vertex(2),
            start.lateral(), end.lateral(), start.center(), end.center()).fit();
        BallastGeometry.Frame fittedStart = new BallastGeometry.Frame(start.center(), start.lateral(),
            left.startToe(start.vertex(0)), right.startToe(start.vertex(3)), start.centerHalfWidth());
        BallastGeometry.Frame fittedEnd = new BallastGeometry.Frame(end.center(), end.lateral(),
            left.endToe(end.vertex(0)), right.endToe(end.vertex(3)), end.centerHalfWidth());
        return new FittedSection(new BallastGeometry.Section(fittedStart, fittedEnd), left, right);
    }

    public static Toe probeToe(Level level, Vec3 crest, Vec3 lateral) {
        return probeToe(TerrainRaycast.grid(level), crest, lateral);
    }

    static Toe probeToe(CollisionGrid grid, Vec3 crest, Vec3 lateral) {
        Vec3 outward = BallastGeometry.horizontalNormalize(lateral);
        double maxRun = MAX_SLOPE_DROP * SLOPE_RUN_PER_DROP;
        Vec3 slopeEnd = crest.add(outward.scale(maxRun)).add(0, -MAX_SLOPE_DROP, 0);
        RayHit hit = TerrainRaycast.raycast(grid, crest, slopeEnd);
        if (hit != null) {
            if (hit.face() != Direction.UP) return new Toe(hit.point(), hit.point(), true, true, false);
            return resolveFlaredToe(grid, crest, outward, maxRun, hit);
        }

        double deep = TerrainRaycast.ground(grid, crest.add(outward.scale(maxRun)), SHOULDER_DROP);
        Vec3 compactEnd = crest.add(outward.scale(NOMINAL_RUN * SLOPE_RUN_PER_DROP));
        if (Double.isNaN(deep))
            deep = TerrainRaycast.ground(grid, compactEnd, SHOULDER_DROP);
        if (!Double.isNaN(deep)) return new Toe(slopeEnd, slopeEnd, false, true, false);
        Vec3 compact = compactEnd.add(0, -NOMINAL_RUN, 0);
        return new Toe(compact, compact, false, false, false);
    }

    private static Toe resolveFlaredToe(CollisionGrid grid, Vec3 crest, Vec3 outward,
                                        double maxRun, RayHit hit) {
        double surfaceY = hit.point().y;
        double liftedY = liftedSurfaceY(crest, surfaceY);
        double hitRun = hit.t() * maxRun;
        double kneeDrop = Math.max(0.0, crest.y - (surfaceY + KNEE_HEIGHT));
        double kneeRun = kneeDrop * SLOPE_RUN_PER_DROP;
        Vec3 knee = kneeDrop <= EPSILON ? crest
            : crest.add(outward.scale(kneeRun)).add(0, -kneeDrop, 0);

        double desiredFlare = Mth.lerp(Mth.clamp(kneeDrop / FLARE_BLEND_DROP, 0.0, 1.0), NOMINAL_RUN, FLARE_RUN);
        Vec3 flareTarget = crest.add(outward.scale(kneeRun + desiredFlare)).add(0, liftedY - crest.y, 0);
        RayHit flareWall = TerrainRaycast.raycast(grid, knee, flareTarget);
        double flareMaxRun = flareWall != null ? kneeRun + flareWall.t() * desiredFlare : kneeRun + desiredFlare;
        double supportedRun = TerrainRaycast.supportedSpan(grid, crest, outward, surfaceY, hitRun, flareMaxRun);

        if (kneeDrop > EPSILON && supportedRun - kneeRun < MIN_FLARE_RUN) {
            Vec3 land = new Vec3(hit.point().x, liftedY, hit.point().z);
            return new Toe(land, land, false, true, false);
        }
        if (supportedRun < flareMaxRun - EPSILON) {
            Vec3 edge = crest.add(outward.scale(supportedRun)).add(0, liftedY - crest.y, 0);
            return new Toe(knee, edge, false, true, true);
        }
        if (flareWall != null) {
            Vec3 point = flareWall.point();
            if (flareWall.face() != Direction.UP) {
                return new Toe(knee, point, true, true, true);
            }
            return new Toe(knee, new Vec3(point.x, liftedSurfaceY(crest, point.y), point.z),
                false, true, true);
        }
        return new Toe(knee, flareTarget, false, true, true);
    }

    private static double liftedSurfaceY(Vec3 crest, double surfaceY) {
        return Math.min(crest.y - BallastGeometry.EDGE_HEIGHT, surfaceY + BallastGeometry.EDGE_HEIGHT);
    }

    public static boolean matchesMaterial(Level level, Vec3 a, Vec3 b, Block material) {
        Vec3 middle = a.lerp(b, .5).subtract(0, BallastGeometry.EDGE_HEIGHT + EPSILON, 0);
        BlockPos pos = BlockPos.containing(middle);
        return level.hasChunkAt(pos) && level.getBlockState(pos).is(material);
    }
}
