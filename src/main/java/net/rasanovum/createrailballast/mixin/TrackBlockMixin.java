package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.AllShapes;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.rasanovum.createrailballast.BallastStorage;
import net.rasanovum.createrailballast.ManualBackfill;
import net.rasanovum.createrailballast.TrackCollision;
import net.rasanovum.createrailballast.TrackProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TrackBlock.class)
public class TrackBlockMixin {
    @Inject(method = "getCollisionShape", at = @At("RETURN"), cancellable = true)
    private void railBallast$trackCollision(BlockState state, BlockGetter level, BlockPos pos,
        CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        if (cir.getReturnValue() != AllShapes.TRACK_COLLISION && !cir.getReturnValue().isEmpty()) return;
        VoxelShape shape = TrackCollision.straight(state);
        if (shape != null) cir.setReturnValue(shape);
    }

    @Inject(method = "setPlacedBy", at = @At("TAIL"))
    private void railBallast$placed(Level level, BlockPos pos, BlockState state, LivingEntity placer,
                                       ItemStack stack, CallbackInfo ci) {
        if (placer instanceof Player player)
            ManualBackfill.placeTrack(level, player, pos);
    }

    @Inject(method = "onRemove", at = @At("HEAD"))
    private void railBallast$remove(BlockState oldState, Level level, BlockPos pos, BlockState newState, boolean moving, CallbackInfo ci) {
        if (oldState.getBlock() != newState.getBlock()
            && (!(newState.getBlock() instanceof TrackBlock) || !TrackProfile.of(newState).allowsBallast())) {
            if (level.getBlockEntity(pos) instanceof TrackBlockEntity track) {
                for (BlockPos target : track.getConnections().keySet())
                    BallastStorage.removeCurve(level, target, pos);
            }
            BallastStorage.removeTrack(level, pos);
            return;
        }
        if (oldState.getValue(TrackBlock.SHAPE) == newState.getValue(TrackBlock.SHAPE)) return;
        if (oldState.getValue(TrackBlock.HAS_BE) && !newState.getValue(TrackBlock.HAS_BE))
            BallastStorage.removeTrack(level, pos);
        else
            BallastStorage.removeStraight(level, pos);
    }
}
