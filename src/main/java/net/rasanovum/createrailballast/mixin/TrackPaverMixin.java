package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.contraptions.actors.roller.TrackPaverV2;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.rasanovum.createrailballast.RollerBackfill;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrackPaverV2.class, remap = false)
public class TrackPaverMixin {
    @Inject(method = "pave", at = @At("HEAD"))
    private static void railBallast$visit(PaveTask task, TrackGraph graph, TrackEdge edge, double from, double to, CallbackInfo ci) {
        RollerBackfill.visit(task, graph, edge, from, to);
    }

    @Inject(method = "paveCurve", at = @At("HEAD"), cancellable = true)
    private static void railBallast$paveCurve(PaveTask task, BezierConnection bc, double from, double to, CallbackInfo ci) {
        if (RollerBackfill.paveCurveCore(task, bc, from, to)) ci.cancel();
    }
}
