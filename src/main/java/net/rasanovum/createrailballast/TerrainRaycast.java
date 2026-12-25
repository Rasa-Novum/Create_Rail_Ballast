package net.rasanovum.createrailballast;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.BallastTerrain.CollisionGrid;
import net.rasanovum.rosetta.util.RegistryCompat;

import java.util.ArrayList;
import java.util.List;

final class TerrainRaycast {
    static final double EPSILON = 1e-5;
    private static final double SUPPORT_TOLERANCE = 0.02;

    record RayHit(double t, Vec3 point, Direction face) {}

    private TerrainRaycast() {}

    static boolean isInsideSolid(CollisionGrid grid, Vec3 point) {
        List<AABB> boxes = grid.boxes(Mth.floor(point.x), Mth.floor(point.y), Mth.floor(point.z));
        if (boxes == null || boxes.isEmpty()) return false;
        for (AABB box : boxes) {
            if (point.x > box.minX + EPSILON && point.x < box.maxX - EPSILON
                && point.y > box.minY + EPSILON && point.y < box.maxY - EPSILON
                && point.z > box.minZ + EPSILON && point.z < box.maxZ - EPSILON) {
                return true;
            }
        }
        return false;
    }

    static double supportedSpan(CollisionGrid grid, Vec3 crest, Vec3 outward,
                                double surfaceY, double startRun, double maxRun) {
        double r = startRun;
        int probeY = Mth.floor(surfaceY - EPSILON);
        for (int guard = 0; guard < 8 && r < maxRun - EPSILON; guard++) {
            double px = crest.x + outward.x * r;
            double pz = crest.z + outward.z * r;
            int bx = Mth.floor(px + outward.x * EPSILON);
            int bz = Mth.floor(pz + outward.z * EPSILON);
            AABB support = findSupportBox(grid, bx, probeY, bz, px, pz, outward, surfaceY);
            if (support == null) return r;
            double exit = horizontalExit(px, pz, outward.x, outward.z, support);
            if (r + exit >= maxRun - EPSILON) return maxRun;
            double edge = r + exit;
            double next = edge + Math.max(1e-4, EPSILON * 4);
            double nx = crest.x + outward.x * next;
            double nz = crest.z + outward.z * next;
            if (findSupportBox(grid, Mth.floor(nx + outward.x * EPSILON), probeY,
                Mth.floor(nz + outward.z * EPSILON), nx, nz, outward, surfaceY) == null) {
                return edge;
            }
            r = next;
        }
        return Math.min(r, maxRun);
    }

    private static AABB findSupportBox(CollisionGrid grid, int x, int y, int z,
                                       double px, double pz, Vec3 outward, double surfaceY) {
        List<AABB> boxes = grid.boxes(x, y, z);
        if (boxes == null || boxes.isEmpty()) return null;
        AABB best = null;
        double bestExit = -1;
        for (AABB box : boxes) {
            if (Math.abs(box.maxY - surfaceY) > SUPPORT_TOLERANCE) continue;
            if (px < box.minX - EPSILON || px > box.maxX + EPSILON
                || pz < box.minZ - EPSILON || pz > box.maxZ + EPSILON) continue;
            double exit = horizontalExit(px, pz, outward.x, outward.z, box);
            if (exit > bestExit) {
                bestExit = exit;
                best = box;
            }
        }
        return best;
    }

    private static double horizontalExit(double px, double pz, double dx, double dz, AABB box) {
        double tx = dx > 1e-12 ? (box.maxX - px) / dx
            : dx < -1e-12 ? (box.minX - px) / dx : Double.POSITIVE_INFINITY;
        double tz = dz > 1e-12 ? (box.maxZ - pz) / dz
            : dz < -1e-12 ? (box.minZ - pz) / dz : Double.POSITIVE_INFINITY;
        return Math.max(0.0, Math.min(tx, tz));
    }

    static RayHit raycast(CollisionGrid grid, Vec3 from, Vec3 to) {
        Vec3 dir = to.subtract(from);
        if (dir.lengthSqr() < 1e-12) return null;
        int minX = Mth.floor(Math.min(from.x, to.x) - EPSILON);
        int maxX = Mth.floor(Math.max(from.x, to.x) + EPSILON);
        int minY = Mth.floor(Math.min(from.y, to.y) - EPSILON);
        int maxY = Mth.floor(Math.max(from.y, to.y) + EPSILON);
        int minZ = Mth.floor(Math.min(from.z, to.z) - EPSILON);
        int maxZ = Mth.floor(Math.max(from.z, to.z) + EPSILON);

        SlabIntersection interval = new SlabIntersection();
        RayHit best = null;
        double bestT = 1.0 + EPSILON;
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (!rayIntersectsCell(interval, from, dir, x, y, z, bestT)) continue;
                    List<AABB> boxes = grid.boxes(x, y, z);
                    if (boxes == null || boxes.isEmpty()) continue;
                    for (AABB box : boxes) {
                        RayHit hit = intersectBox(interval, from, dir, box);
                        if (hit == null || hit.t() > bestT + EPSILON) continue;
                        if (best == null || hit.t() < bestT - EPSILON
                            || (hit.face() == Direction.UP && best.face() != Direction.UP)) {
                            best = hit;
                            bestT = hit.t();
                        }
                    }
                }
            }
        }
        return best;
    }

    private static boolean rayIntersectsCell(SlabIntersection interval, Vec3 from, Vec3 dir,
                                             int x, int y, int z, double maxT) {
        interval.reset(0.0, maxT);
        return interval.clipBounds(from, dir, x, y, z, x + 1, y + 1, z + 1)
            && interval.tMin <= interval.tMax + EPSILON && interval.tMax > EPSILON;
    }

    private static RayHit intersectBox(SlabIntersection interval, Vec3 from, Vec3 dir, AABB box) {
        interval.reset(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        if (!interval.clipBounds(from, dir, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)
            || interval.tMin > interval.tMax + EPSILON || interval.tMax <= EPSILON
            || interval.tMin > 1.0 + EPSILON) return null;
        if (interval.tMin < -EPSILON) return new RayHit(0.0, from, Direction.NORTH);
        double t = Mth.clamp(interval.tMin, 0.0, 1.0);
        return new RayHit(t, from.add(dir.scale(t)), interval.face == null ? Direction.UP : interval.face);
    }

    private static final class SlabIntersection {
        private double tMin;
        private double tMax;
        private Direction face;

        private void reset(double tMin, double tMax) {
            this.tMin = tMin;
            this.tMax = tMax;
            this.face = null;
        }

        private boolean clipBounds(Vec3 from, Vec3 dir, double minX, double minY, double minZ,
                                   double maxX, double maxY, double maxZ) {
            return clipAxis(from.y, dir.y, minY, maxY, Direction.DOWN, Direction.UP)
                && clipAxis(from.x, dir.x, minX, maxX, Direction.WEST, Direction.EAST)
                && clipAxis(from.z, dir.z, minZ, maxZ, Direction.NORTH, Direction.SOUTH);
        }

        private boolean clipAxis(double origin, double direction, double min, double max,
                                 Direction minFace, Direction maxFace) {
            if (Math.abs(direction) < 1e-12) {
                return !(origin < min - EPSILON || origin > max + EPSILON);
            }
            double t1 = (min - origin) / direction;
            double t2 = (max - origin) / direction;
            double axisMin = Math.min(t1, t2);
            double axisMax = Math.max(t1, t2);
            if (axisMin > tMin + EPSILON || (axisMin > tMin && face != Direction.UP)) {
                face = t1 <= t2 ? minFace : maxFace;
            }
            tMin = Math.max(tMin, axisMin);
            tMax = Math.min(tMax, axisMax);
            return true;
        }
    }

    static double ground(CollisionGrid grid, Vec3 point, double depth) {
        int x = Mth.floor(point.x + EPSILON), z = Mth.floor(point.z + EPSILON);
        int top = Mth.floor(point.y + EPSILON), bottom = Mth.floor(point.y - depth);
        for (int y = top; y >= bottom; y--) {
            List<AABB> boxes = grid.boxes(x, y, z);
            if (boxes == null) return Double.NaN;
            double highest = Double.NEGATIVE_INFINITY;
            for (AABB box : boxes) {
                if (point.x < box.minX - EPSILON || point.x > box.maxX + EPSILON
                    || point.z < box.minZ - EPSILON || point.z > box.maxZ + EPSILON
                    || box.minY > point.y + EPSILON) continue;
                highest = Math.max(highest, box.maxY);
            }
            if (highest >= point.y - depth) return highest;
        }
        return Double.NaN;
    }

    private static final class CasingCollision {
        private static final Block BLOCK = BuiltInRegistries.BLOCK
            .getOptional(RegistryCompat.getLocation("railways", "casing_collision")).orElse(null);
    }

    static CollisionGrid grid(Level level) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return (x, y, z) -> {
            pos.set(x, y, z);
            if (!level.hasChunkAt(pos)) return null;
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getBlock() instanceof ITrackBlock
                || (CasingCollision.BLOCK != null && state.is(CasingCollision.BLOCK))
                || AllBlocks.FAKE_TRACK.has(state))
                return List.of();
            List<AABB> local = state.getCollisionShape(level, pos).toAabbs();
            if (local.isEmpty()) return List.of();
            List<AABB> world = new ArrayList<>(local.size());
            for (AABB box : local) world.add(box.move(x, y, z));
            return world;
        };
    }
}
