package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.trains.track.FakeTrackBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FakeTrackBlock.class)
public abstract class FakeTrackBlockMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/state/BlockBehaviour$Properties;noCollission()Lnet/minecraft/world/level/block/state/BlockBehaviour$Properties;"))
    private static BlockBehaviour.Properties railBallast$dynamicCollision(BlockBehaviour.Properties properties) {
        ((BlockPropertiesMixin) (Object) properties).railBallast$setCollision(true);
        return properties.dynamicShape();
    }
}
