package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.contraptions.actors.roller.TrackPaverV2;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.RollerBackfill;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrackPaverV2.class, remap = false)
public class TrackPaverMixin {
    @Inject(method = "pave", at = @At("HEAD"))
    private static void railBallast$visit(PaveTask task, TrackGraph graph, TrackEdge edge, double from, double to, CallbackInfo ci) {
        RollerBackfill.visit(task, graph, edge, from, to);
    }

    @Inject(method = "pave", at = @At("RETURN"))
    private static void railBallast$finishVisit(PaveTask task, TrackGraph graph, TrackEdge edge, double from, double to, CallbackInfo ci) {
        RollerBackfill.finishVisit(task);
    }

    @Redirect(method = "pave", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/contraptions/actors/roller/TrackPaverV2;paveStraight"))
    private static void railBallast$paveStraight(PaveTask task, BlockPos pos, Vec3 direction, int extent,
            PaveTask originalTask, TrackGraph graph, TrackEdge edge, double from, double to) {
        if (!RollerBackfill.paveStraightCore(task, pos, direction, extent, edge))
            TrackPaverV2.paveStraight(task, pos, direction, extent);
    }

    @Inject(method = "paveCurve", at = @At("HEAD"), cancellable = true)
    private static void railBallast$paveCurve(PaveTask task, BezierConnection bc, double from, double to, CallbackInfo ci) {
        if (RollerBackfill.paveCurveCore(task, bc, from, to)) ci.cancel();
    }
}
