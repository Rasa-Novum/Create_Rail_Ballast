package net.rasanovum.createrailballast;

import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TrackCorePaver {
    private TrackCorePaver() {}

    public static int paveStraight(Level level, BlockPos startPos, Vec3 direction, int extent,
                                   Block block, boolean simulate, Set<BlockPos> visited, TrackProfile profile) {
        BlockState state = block.defaultBlockState();
        int itemsNeeded = 0;
        for (BlockPos pos : sampleStraight(startPos, direction, extent, profile))
            if (placeBlockIfFree(level, pos, state, simulate, visited)) itemsNeeded++;
        return itemsNeeded;
    }

    public static Set<BlockPos> sampleStraight(BlockPos startPos, Vec3 direction, int extent, TrackProfile profile) {
        Set<BlockPos> positions = new LinkedHashSet<>();
        Vec3 start = Vec3.atCenterOf(startPos);
        int halfWidth = profile.coreHalfWidth();
        Vec3 lateral = BallastGeometry.horizontalNormalize(direction.cross(new Vec3(0, 1, 0)));
        Vec3 forward = direction.normalize();
        for (int i = 0; i < extent; i++) {
            Vec3 center = start.add(direction.scale(i));
            for (int j = -halfWidth; j <= halfWidth; j++)
                positions.add(BlockPos.containing(center.add(lateral.scale(j))));
            if (halfWidth > 0 && i < extent - 1) {
                for (int j = 0; j < halfWidth; j++) {
                    double across = j + 0.45;
                    positions.add(BlockPos.containing(center.add(lateral.scale(across)).add(forward.scale(0.45))));
                    positions.add(BlockPos.containing(center.add(lateral.scale(-across)).add(forward.scale(0.45))));
                }
            }
        }
        return positions;
    }

    public static int paveCurve(Level level, BezierConnection curve, Block block, boolean simulate, Set<BlockPos> visited) {
        BlockState state = block.defaultBlockState();
        Map<Long, Integer> columns = sampleCurveColumns(curve, 0, 1);
        int itemsNeeded = 0;
        for (Map.Entry<Long, Integer> entry : columns.entrySet()) {
            long key = entry.getKey();
            BlockPos pos = new BlockPos(columnX(key), entry.getValue(), columnZ(key));
            if (placeBlockIfFree(level, pos, state, simulate, visited)) itemsNeeded++;
        }
        return itemsNeeded;
    }

    static Map<Long, Integer> sampleCurveColumns(BezierConnection curve, double minT, double maxT) {
        return sampleCurveColumns(curve, minT, maxT, TrackProfile.of(curve.getMaterial()));
    }

    static Map<Long, Integer> sampleCurveColumns(BezierConnection curve, double minT, double maxT, TrackProfile profile) {
        Map<Long, Integer> columns = new HashMap<>();
        int halfWidth = profile.coreHalfWidth();
        List<BallastGeometry.Section> sections = BallastGeometry.curveSections(curve, profile);
        for (int i = 0; i < sections.size(); i++) {
            if (!BallastGeometry.overlapsSegment(curve, i, minT, maxT)) continue;
            BallastGeometry.Section section = sections.get(i);
            for (int sample = 1; sample <= 3; sample++) {
                Vec3 center = section.start().center().lerp(section.end().center(), sample * .25);
                Vec3 lateral = section.start().lateral().lerp(section.end().lateral(), sample * .25).normalize();
                int y = Mth.floor(center.y + 1e-4) - 1;
                for (int j = -halfWidth; j <= halfWidth; j++) {
                    Vec3 point = center.add(lateral.scale(j));
                    columns.merge(packColumn(Mth.floor(point.x), Mth.floor(point.z)), y, Math::min);
                }
            }
        }
        return columns;
    }

    private static boolean placeBlockIfFree(Level level, BlockPos pos, BlockState state, boolean simulate, Set<BlockPos> visited) {
        if (!visited.add(pos)) return false;
        BlockState current = level.getBlockState(pos);
        if (current.getBlock() == state.getBlock() || !current.canBeReplaced()) return false;
        if (!simulate) level.setBlock(pos, state, Block.UPDATE_ALL);
        return true;
    }

    static long packColumn(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    static int columnX(long key) {
        return (int) (key >> 32);
    }

    static int columnZ(long key) {
        return (int) key;
    }
}
