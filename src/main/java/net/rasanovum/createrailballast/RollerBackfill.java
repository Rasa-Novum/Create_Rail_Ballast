package net.rasanovum.createrailballast;

import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.foundation.item.ItemHelper;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class RollerBackfill {
    private static final ThreadLocal<Pass> ACTIVE = new ThreadLocal<>();

    private RollerBackfill() {}

    private record Pass(BallastPlacement placement, List<Runnable> sections) {}

    public static void begin(MovementContext context, BlockState state) {
        ACTIVE.remove();
        if (context.localPos.getY() != 0) return;
        BallastPlacement placement = BallastPlacement.create(context.world, state,
            () -> extractFilterMaterial(context, state));
        if (placement != null) ACTIVE.set(new Pass(placement, new ArrayList<>()));
    }

    private static boolean extractFilterMaterial(MovementContext context, BlockState state) {
        return !ItemHelper.extract(context.contraption.getStorage().getAllItems(),
            stack -> stack.getItem() instanceof BlockItem item && item.getBlock() == state.getBlock()
                && context.getFilterFromBE().test(context.world, stack), 1, false).isEmpty();
    }

    public static void finish() {
        Pass pass = ACTIVE.get();
        ACTIVE.remove();
        if (pass == null) return;
        pass.sections().forEach(Runnable::run);
        pass.placement().finish();
    }

    public static void recessSideProfile(PaveTask task) {
        if (ACTIVE.get() == null || task == null) return;
        double offset = profileOffset(task);
        if (offset <= 0.5 || offset >= 1.5) return;
        for (Couple<Integer> coords : List.copyOf(task.keys())) {
            task.put(coords.getFirst(), coords.getSecond(), task.get(coords) - 1.0f);
        }
    }

    public static boolean paveCurveCore(PaveTask task, BezierConnection curve, double from, double to) {
        if (ACTIVE.get() == null || profileOffset(task) > 1e-6) return false;
        double length = curve.getLength();
        if (length < 1e-6 || to <= from) return true;
        double minT = Math.max(0, from / length);
        double maxT = Math.min(1, to / length);
        TrackCorePaver.sampleCurveColumns(curve, minT, maxT).forEach((key, y) ->
            task.put(TrackCorePaver.columnX(key), TrackCorePaver.columnZ(key), y));
        return true;
    }

    public static void visit(PaveTask task, TrackGraph graph, TrackEdge edge, double from, double to) {
        Pass pass = ACTIVE.get();
        if (pass == null || profileOffset(task) > 1e-6) return;
        double length = edge.getLength();
        if (edge.isInterDimensional() || length < 1e-6 || to <= from) return;
        double min = Math.max(0, from / length);
        double max = Math.min(1, to / length);
        if (max <= min) return;
        if (edge.isTurn()) {
            pass.sections().add(() -> pass.placement().placeCurve(edge.getTurn(), min, max));
        } else {
            enqueueStraightSteps(pass, edge.getPosition(graph, min), edge.getPosition(graph, max));
        }
    }

    private static void enqueueStraightSteps(Pass pass, Vec3 start, Vec3 end) {
        Vec3 axis = end.subtract(start);
        int steps = Math.max(1, (int) Math.ceil(axis.length() * 4));
        for (int i = 0; i < steps; i++) {
            BlockPos pos = BlockPos.containing(start.lerp(end, (i + .5) / steps).add(0, 1e-5, 0));
            pass.sections().add(() -> pass.placement().placeStraight(pos, axis));
        }
    }

    private static double profileOffset(PaveTask task) {
        return Math.abs(task.getHorizontalInterval().getFirst());
    }
}
