package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.trains.track.FakeTrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.rasanovum.createrailballast.TrackCollision;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockBehaviour.class)
public abstract class BlockBehaviourMixin {
    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void railBallast$fakeTrackCollision(BlockState state, BlockGetter level, BlockPos pos,
        CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        if ((Object) this instanceof FakeTrackBlock)
            cir.setReturnValue(TrackCollision.curve(level.getBlockEntity(pos)));
    }
}
