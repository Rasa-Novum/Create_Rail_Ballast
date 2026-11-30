package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.contraptions.actors.roller.RollerMovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.rasanovum.createrailballast.RollerBackfill;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RollerMovementBehaviour.class, remap = false)
public abstract class RollerMixin {
    @Shadow protected abstract BlockState getStateToPaveWith(MovementContext context);

    @Inject(method = "triggerPaver", at = @At("HEAD"))
    private void railBallast$begin(MovementContext context, BlockPos pos, CallbackInfo ci) {
        RollerBackfill.begin(context, getStateToPaveWith(context));
    }

    @Inject(method = "createHeightProfileForTracks", at = @At("RETURN"))
    private void railBallast$recessProfile(MovementContext context, CallbackInfoReturnable<PaveTask> cir) {
        RollerBackfill.recessSideProfile(cir.getReturnValue());
    }

    @Inject(method = "triggerPaver", at = @At("RETURN"))
    private void railBallast$finish(MovementContext context, BlockPos pos, CallbackInfo ci) {
        RollerBackfill.finish();
    }
}
