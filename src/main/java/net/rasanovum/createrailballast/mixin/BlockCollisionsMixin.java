package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.trains.track.TrackBlock;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(BlockCollisions.class)
public abstract class BlockCollisionsMixin {
    @Redirect(method = "computeNext", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/world/level/block/Block;)Z"))
    private boolean railBallast$includeTrackCorners(BlockState state, Block block) {
        return state.is(block) || (block == Blocks.MOVING_PISTON && state.getBlock() instanceof TrackBlock);
    }
}
