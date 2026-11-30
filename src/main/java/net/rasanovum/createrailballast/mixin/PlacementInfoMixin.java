package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = TrackPlacement.PlacementInfo.class, remap = false)
public interface PlacementInfoMixin {
    @Accessor("valid") boolean railBallast$isValid();
    @Accessor("pos1") BlockPos railBallast$pos1();
    @Accessor("pos2") BlockPos railBallast$pos2();
    @Accessor("axis1") Vec3 railBallast$axis1();
    @Accessor("axis2") Vec3 railBallast$axis2();
    @Accessor("end1Extent") int railBallast$extent1();
    @Accessor("end2Extent") int railBallast$extent2();
    @Accessor("curve") BezierConnection railBallast$curve();
}
