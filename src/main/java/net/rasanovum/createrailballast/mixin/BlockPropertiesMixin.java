package net.rasanovum.createrailballast.mixin;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlockBehaviour.Properties.class)
public interface BlockPropertiesMixin {
    @Accessor("hasCollision") void railBallast$setCollision(boolean value);
}
