package net.rasanovum.createrailballast;

import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class BallastPlacement {
    private final Level level;
    private final ResourceLocation material;
    private final BooleanSupplier consume;
    private final Set<BallastEntry> attempted = new HashSet<>();
    private final List<BallastEntry> pending = new ArrayList<>();

    private BallastPlacement(Level level, BlockState state, BooleanSupplier consume) {
        this.level = level;
        this.material = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        this.consume = consume;
    }

    static BallastPlacement create(Level level, BlockState state, BooleanSupplier consume) {
        return level.isClientSide || !(state.getBlock() instanceof FallingBlock)
            ? null : new BallastPlacement(level, state, consume);
    }

    void placeStraight(BlockPos pos, Vec3 expectedAxis) {
        if (!level.hasChunkAt(pos)) return;
        BallastGeometry.Section section = BallastGeometry.straight(level, pos);
        if (section == null) return;
        if (expectedAxis != null) {
            Vec3 axis = BallastGeometry.horizontalNormalize(section.end().center().subtract(section.start().center()));
            if (Math.abs(axis.dot(BallastGeometry.horizontalNormalize(expectedAxis))) < .999) return;
        }
        place(new BallastEntry(pos, pos, -1, material), section);
    }

    void placeCurve(BezierConnection curve, double minT, double maxT) {
        if (!TrackProfile.of(curve.getMaterial()).allowsBallast()) return;
        if (!curve.isPrimary()) {
            curve = curve.secondary();
            double reversedMin = 1 - maxT;
            maxT = 1 - minT;
            minT = reversedMin;
        }
        BlockPos owner = curve.bePositions.getFirst();
        BlockPos target = curve.bePositions.getSecond();
        if (!level.hasChunkAt(owner)) return;
        List<BallastGeometry.Section> sections = BallastGeometry.curveSections(curve);
        for (int i = 0; i < sections.size(); i++) {
            if (BallastGeometry.overlapsSegment(curve, i, minT, maxT))
                place(new BallastEntry(owner, target, i, material), sections.get(i));
        }
    }

    void finish() {
        BallastStorage.placeAll(level, pending, consume);
    }

    private void place(BallastEntry entry, BallastGeometry.Section section) {
        if (attempted.add(entry) && BallastTerrain.isSupported(level, section))
            pending.add(entry);
    }
}
