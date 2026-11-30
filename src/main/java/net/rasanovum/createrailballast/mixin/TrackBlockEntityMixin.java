package net.rasanovum.createrailballast.mixin;

import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.FakeTrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import net.createmod.catnip.data.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.rasanovum.createrailballast.BallastStorage;
import net.rasanovum.createrailballast.TrackCollision;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;

@Mixin(value = TrackBlockEntity.class, remap = false)
public class TrackBlockEntityMixin {
    @Unique
    private static final ThreadLocal<Integer> railBallast$temporaryUnlinks = new ThreadLocal<>();

    @Unique
    private final Deque<Map<Pair<Integer, Integer>, Double>> railBallast$gradeSamples = new ArrayDeque<>();

    @Inject(method = "removeInboundConnections", at = @At("HEAD"))
    private void railBallast$beginUnlink(boolean dropAndDiscard, CallbackInfo ci) {
        if (dropAndDiscard) return;
        Integer depth = railBallast$temporaryUnlinks.get();
        railBallast$temporaryUnlinks.set(depth == null ? 1 : depth + 1);
    }

    @Inject(method = "removeInboundConnections", at = @At("RETURN"))
    private void railBallast$endUnlink(boolean dropAndDiscard, CallbackInfo ci) {
        if (dropAndDiscard) return;
        Integer depth = railBallast$temporaryUnlinks.get();
        if (depth == null || depth <= 1) railBallast$temporaryUnlinks.remove();
        else railBallast$temporaryUnlinks.set(depth - 1);
    }

    @Redirect(method = "manageFakeTracksAlong", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/trains/track/BezierConnection;rasterise()Ljava/util/Map;"))
    private Map<Pair<Integer, Integer>, Double> railBallast$captureGrades(BezierConnection curve) {
        Map<Pair<Integer, Integer>, Double> samples = TrackCollision.rasterise(curve);
        railBallast$gradeSamples.push(samples);
        return samples;
    }

    @Inject(method = "manageFakeTracksAlong", at = @At("RETURN"))
    private void railBallast$trackGrade(BezierConnection curve, boolean remove, CallbackInfo ci) {
        Map<Pair<Integer, Integer>, Double> samples = railBallast$gradeSamples.pop();
        TrackBlockEntity track = (TrackBlockEntity) (Object) this;
        Level level = track.getLevel();
        if (remove || level == null || level.isClientSide) return;
        BlockPos origin = curve.bePositions.getFirst();
        samples.forEach((coords, y) -> {
            int floor = Mth.floor(y);
            BlockPos pos = new BlockPos(coords.getFirst(), floor, coords.getSecond()).offset(origin).above();
            if (level.getBlockEntity(pos) instanceof FakeTrackBlockEntity fake)
                TrackCollision.update(fake, y - floor - 1 + 1.0 / 16);
        });
    }

    @Inject(method = "removeConnection", at = @At("HEAD"))
    private void railBallast$removeCurve(BlockPos target, CallbackInfo ci) {
        if (railBallast$temporaryUnlinks.get() != null) return;
        TrackBlockEntity track = (TrackBlockEntity) (Object) this;
        Level level = track.getLevel();
        if (level == null) return;
        BlockPos owner = track.getBlockPos();
        BallastStorage.removeCurve(level, owner, target);
        BallastStorage.removeCurve(level, target, owner);
    }
}
