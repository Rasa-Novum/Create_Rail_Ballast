package net.rasanovum.createrailballast;

import com.mojang.serialization.Codec;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createmod.catnip.data.Pair;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.rasanovum.rosetta.attachment.BlockEntityAttachmentKey;
import net.rasanovum.rosetta.attachment.RosettaAttachments;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class TrackCollision {
    private static final double[] RASTER_SAMPLES = { .25, .75 };
    private static final Map<TrackShape, VoxelShape> TRACK = create(TrackProfile.STANDARD.collisionHalfWidth());
    private static final Map<TrackShape, VoxelShape> NARROW = create(TrackProfile.NARROW.collisionHalfWidth());
    private static final VoxelShape[] CURVE = createCurve();

    private static final class Attachment {
        private static final BlockEntityAttachmentKey<Integer> GRADE =
            RosettaAttachments.blockEntity(RailBallastEntrypoint.MOD_ID).persistent("track_grade", () -> 0, Codec.INT).synced();
    }

    private TrackCollision() {}

    public static void initialize() {
        Objects.requireNonNull(Attachment.GRADE);
    }

    public static void update(BlockEntity be, double relativeHeight) {
        int height = Mth.clamp((int) Math.round(relativeHeight * 16), -16, 0);
        if (Attachment.GRADE.find(be).orElse(Integer.MIN_VALUE) != height) Attachment.GRADE.set(be, height);
    }

    public static void clear(BlockEntity be) {
        if (Attachment.GRADE.find(be).isPresent()) Attachment.GRADE.remove(be);
    }

    public static VoxelShape curve(BlockEntity be) {
        if (be == null || be.getLevel() == null) return Shapes.empty();
        var height = be.getLevel().isClientSide ? Attachment.GRADE.findClient(be) : Attachment.GRADE.find(be);
        return height.map(value -> CURVE[Mth.clamp(value + 16, 0, 16)]).orElse(Shapes.empty());
    }

    private static VoxelShape[] createCurve() {
        VoxelShape[] shapes = new VoxelShape[17];
        for (int i = 0; i < shapes.length; i++) {
            double top = i - 16 + 2;
            shapes[i] = box(0, top - 2, 0, 16, top, 16);
        }
        return shapes;
    }

    private static VoxelShape box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return Shapes.box(minX / 16, minY / 16, minZ / 16, maxX / 16, maxY / 16, maxZ / 16);
    }

    public static VoxelShape straight(BlockState state) {
        TrackProfile profile = TrackProfile.of(state);
        if (!profile.allowsCollision()) return null;
        return (profile == TrackProfile.NARROW ? NARROW : TRACK).get(state.getValue(TrackBlock.SHAPE));
    }

    public static Map<Pair<Integer, Integer>, Double> rasterise(BezierConnection curve) {
        return rasterise(curve, TrackProfile.of(curve.getMaterial()));
    }

    static Map<Pair<Integer, Integer>, Double> rasterise(BezierConnection curve, TrackProfile profile) {
        Map<Pair<Integer, Integer>, Double> center = curve.rasterise();
        if (!profile.allowsCollision()) return center;
        double halfWidth = profile.collisionHalfWidth();
        int steps = (int) Math.ceil(halfWidth * 4);
        Map<Pair<Integer, Integer>, Double> wide = new HashMap<>();
        Vec3 origin = Vec3.atLowerCornerOf(curve.bePositions.getFirst());
        for (BallastGeometry.Section section : BallastGeometry.curveSections(curve, profile)) {
            for (double t : RASTER_SAMPLES) {
                Vec3 centerPoint = section.start().center().lerp(section.end().center(), t).subtract(origin);
                Vec3 lateral = section.start().lateral().lerp(section.end().lateral(), t).normalize();
                for (int i = -steps; i <= steps; i++) {
                    double across = i / (double) steps * (halfWidth - 1e-5);
                    Vec3 pos = centerPoint.add(lateral.scale(across));
                    var key = Pair.of(Mth.floor(pos.x), Mth.floor(pos.z));
                    wide.merge(key, pos.y - 1.0 / 16, Math::min);
                }
            }
        }
        wide.putAll(center);
        return wide;
    }

    private static Map<TrackShape, VoxelShape> create(double halfWidth) {
        double min = 8 - halfWidth * 16, max = 8 + halfWidth * 16;
        Map<TrackShape, VoxelShape> shapes = new EnumMap<>(TrackShape.class);
        VoxelShape x = box(0, 0, min, 16, 2, max);
        VoxelShape z = box(min, 0, 0, max, 2, 16);
        VoxelShape pd = diagonal(true, halfWidth);
        VoxelShape nd = diagonal(false, halfWidth);
        shapes.put(TrackShape.XO, x);
        shapes.put(TrackShape.ZO, z);
        shapes.put(TrackShape.PD, pd);
        shapes.put(TrackShape.ND, nd);
        shapes.put(TrackShape.CR_O, Shapes.or(x, z).optimize());
        shapes.put(TrackShape.CR_D, Shapes.or(pd, nd).optimize());
        shapes.put(TrackShape.CR_PDX, Shapes.or(pd, x).optimize());
        shapes.put(TrackShape.CR_PDZ, Shapes.or(pd, z).optimize());
        shapes.put(TrackShape.CR_NDX, Shapes.or(nd, x).optimize());
        shapes.put(TrackShape.CR_NDZ, Shapes.or(nd, z).optimize());
        for (TrackShape shape : new TrackShape[] { TrackShape.AE, TrackShape.AW, TrackShape.AN, TrackShape.AS }) {
            shapes.put(shape, ascending(shape, min, max));
        }
        return Map.copyOf(shapes);
    }

    private static VoxelShape ascending(TrackShape shape, double min, double max) {
        VoxelShape combined = Shapes.empty();
        for (int i = 0; i < 4; i++) {
            int low = i * 4;
            int high = low + 4;
            int height = Math.min(16, high + 1);
            VoxelShape step = switch (shape) {
                case AE -> box(low, 0, min, high, height, max);
                case AW -> box(16 - high, 0, min, 16 - low, height, max);
                case AS -> box(min, 0, low, max, height, high);
                case AN -> box(min, 0, 16 - high, max, height, 16 - low);
                default -> throw new IllegalStateException();
            };
            combined = Shapes.or(combined, step);
        }
        return combined.optimize();
    }

    private static VoxelShape diagonal(boolean positive, double halfWidth) {
        VoxelShape result = Shapes.empty();
        double width = halfWidth * 16 * Math.sqrt(2);
        for (int x = -16; x < 32; x += 4) {
            double lo = Math.max(-16, Math.max(x - width, -x - 4));
            double hi = Math.min(32, Math.min(x + 4 + width, 32 - x));
            if (hi <= lo) continue;
            double minZ = positive ? lo : 16 - hi;
            double maxZ = positive ? hi : 16 - lo;
            result = Shapes.or(result, box(x, 0, minZ, x + 4, 2, maxZ));
        }
        return result.optimize();
    }
}
