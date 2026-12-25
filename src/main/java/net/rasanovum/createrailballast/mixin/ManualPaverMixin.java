package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackPaver;
import com.simibubi.create.content.trains.track.TrackPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.TrackCorePaver;
import net.rasanovum.createrailballast.TrackProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Set;

@Mixin(value = TrackPlacement.class, remap = false)
public class ManualPaverMixin {
    @Redirect(method = "paveTracks", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/trains/track/TrackPaver;paveStraight"))
    private static int railBallast$paveStraight(Level level, BlockPos startPos, Vec3 direction, int extent,
            Block block, boolean simulate, Set<BlockPos> visited, Level placementLevel,
            TrackPlacement.PlacementInfo info, BlockItem item, boolean placementSimulate) {
        TrackProfile profile = TrackProfile.of(info.trackMaterial);
        if (block instanceof FallingBlock && profile.allowsBallast())
            return TrackCorePaver.paveStraight(level, startPos, direction, extent, block, simulate, visited, profile);
        return TrackPaver.paveStraight(level, startPos, direction, extent, block, simulate, visited);
    }

    @Redirect(method = "paveTracks", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/trains/track/TrackPaver;paveCurve"))
    private static int railBallast$paveCurve(Level level, BezierConnection curve, Block block, boolean simulate,
            Set<BlockPos> visited) {
        if (block instanceof FallingBlock && TrackProfile.of(curve.getMaterial()).allowsBallast())
            return TrackCorePaver.paveCurve(level, curve, block, simulate, visited);
        return TrackPaver.paveCurve(level, curve, block, simulate, visited);
    }
}
