package net.rasanovum.createrailballast;

import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TrackCorePaver {
    private TrackCorePaver() {}

    public static int paveStraight(Level level, BlockPos startPos, Vec3 direction, int extent,
                                   Block block, boolean simulate, Set<BlockPos> visited) {
        BlockState state = block.defaultBlockState();
        Vec3 start = Vec3.atCenterOf(startPos);
        int itemsNeeded = 0;
        for (int i = 0; i < extent; i++) {
            BlockPos pos = BlockPos.containing(start.add(direction.scale(i)));
            if (placeBlockIfFree(level, pos, state, simulate, visited)) itemsNeeded++;
        }
        return itemsNeeded;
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
        Map<Long, Integer> columns = new HashMap<>();
        List<BallastGeometry.Section> sections = BallastGeometry.curveSections(curve);
        for (int i = 0; i < sections.size(); i++) {
            if (!BallastGeometry.overlapsSegment(curve, i, minT, maxT)) continue;
            BallastGeometry.Section section = sections.get(i);
            for (int sample = 1; sample <= 3; sample++) {
                Vec3 center = section.start().center().lerp(section.end().center(), sample * .25);
                int x = Mth.floor(center.x);
                int z = Mth.floor(center.z);
                int y = Mth.floor(center.y + 1e-4) - 1;
                columns.merge(packColumn(x, z), y, Math::min);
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
