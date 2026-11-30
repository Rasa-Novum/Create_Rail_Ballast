package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.trains.track.TrackPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.rasanovum.createrailballast.ManualBackfill;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TrackPlacement.class, remap = false)
public class TrackPlacementMixin {
    @Inject(method = "tryConnect", at = @At("RETURN"))
    private static void railBallast$placed(Level level, Player player, BlockPos pos, BlockState state,
        ItemStack stack, boolean girder, boolean maximiseTurn,
        CallbackInfoReturnable<TrackPlacement.PlacementInfo> cir) {
        if (level.isClientSide) return;
        PlacementInfoMixin info = (PlacementInfoMixin) (Object) cir.getReturnValue();
        if (!info.railBallast$isValid()) return;
        ManualBackfill.placeConnection(level, player,
            info.railBallast$pos1(), info.railBallast$axis1(), info.railBallast$extent1(),
            info.railBallast$pos2(), info.railBallast$axis2(), info.railBallast$extent2(),
            info.railBallast$curve());
    }
}
