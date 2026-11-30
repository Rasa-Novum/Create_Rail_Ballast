package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackPaver;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.TrackCorePaver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

@Mixin(value = TrackPaver.class, remap = false)
public class ManualPaverMixin {
    @Inject(method = "paveStraight", at = @At("HEAD"), cancellable = true)
    private static void railBallast$paveStraight(Level level, BlockPos startPos, Vec3 direction, int extent,
            Block block, boolean simulate, Set<BlockPos> visited, CallbackInfoReturnable<Integer> cir) {
        if (block instanceof FallingBlock) {
            cir.setReturnValue(TrackCorePaver.paveStraight(level, startPos, direction, extent, block, simulate, visited));
        }
    }

    @Inject(method = "paveCurve", at = @At("HEAD"), cancellable = true)
    private static void railBallast$paveCurve(Level level, BezierConnection curve, Block block, boolean simulate,
            Set<BlockPos> visited, CallbackInfoReturnable<Integer> cir) {
        if (block instanceof FallingBlock) {
            cir.setReturnValue(TrackCorePaver.paveCurve(level, curve, block, simulate, visited));
        }
    }
}
