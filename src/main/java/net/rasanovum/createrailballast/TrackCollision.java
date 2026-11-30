package net.rasanovum.createrailballast;

import com.mojang.serialization.Codec;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createmod.catnip.data.Pair;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.rasanovum.rosetta.attachment.BlockEntityAttachmentKey;
import net.rasanovum.rosetta.attachment.RosettaAttachments;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

public final class TrackCollision {
    private static final double HALF_WIDTH = 1.5;
    private static final double[] RASTER_SAMPLES = { .25, .75 };
    private static final Map<TrackShape, VoxelShape> TRACK = create();
    private static final VoxelShape[] CURVE = createCurve();
    private static final BlockEntityAttachmentKey<Integer> GRADE =
        RosettaAttachments.blockEntity(RailBallastEntrypoint.MOD_ID).persistent("track_grade", () -> 0, Codec.INT).synced();

    private TrackCollision() {}

    public static void initialize() {}

    public static void update(BlockEntity be, double relativeHeight) {
        int height = Mth.clamp((int) Math.round(relativeHeight * 16), -16, 0);
        if (GRADE.find(be).orElse(Integer.MIN_VALUE) != height) GRADE.set(be, height);
    }

    public static VoxelShape curve(BlockEntity be) {
        if (be == null || be.getLevel() == null) return Shapes.empty();
        var height = be.getLevel().isClientSide ? GRADE.findClient(be) : GRADE.find(be);
        return height.map(value -> CURVE[Mth.clamp(value + 16, 0, 16)]).orElse(Shapes.empty());
    }

    private static VoxelShape[] createCurve() {
        VoxelShape[] shapes = new VoxelShape[17];
        for (int i = 0; i < shapes.length; i++) {
            double top = i - 16 + 2;
            shapes[i] = Block.box(0, top - 2, 0, 16, top, 16);
        }
        return shapes;
    }

    public static VoxelShape straight(TrackShape shape) {
        return TRACK.get(shape);
    }

    public static Map<Pair<Integer, Integer>, Double> rasterise(BezierConnection curve) {
        Map<Pair<Integer, Integer>, Double> center = curve.rasterise();
        Map<Pair<Integer, Integer>, Double> wide = new HashMap<>();
        Vec3 origin = Vec3.atLowerCornerOf(curve.bePositions.getFirst());
        for (BallastGeometry.Section section : BallastGeometry.curveSections(curve)) {
            for (double t : RASTER_SAMPLES) {
                Vec3 centerPoint = section.start().center().lerp(section.end().center(), t).subtract(origin);
                Vec3 lateral = section.start().lateral().lerp(section.end().lateral(), t).normalize();
                for (int i = -6; i <= 6; i++) {
                    double across = i / 6.0 * (HALF_WIDTH - 1e-5);
                    Vec3 pos = centerPoint.add(lateral.scale(across));
                    var key = Pair.of(Mth.floor(pos.x), Mth.floor(pos.z));
                    wide.merge(key, pos.y - 1.0 / 16, Math::min);
                }
            }
        }
        wide.putAll(center);
        return wide;
    }

    private static Map<TrackShape, VoxelShape> create() {
        Map<TrackShape, VoxelShape> shapes = new EnumMap<>(TrackShape.class);
        VoxelShape x = Block.box(0, 0, -16, 16, 2, 32);
        VoxelShape z = Block.box(-16, 0, 0, 32, 2, 16);
        VoxelShape pd = diagonal(true);
        VoxelShape nd = diagonal(false);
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
            shapes.put(shape, ascending(shape));
        }
        return Map.copyOf(shapes);
    }

    private static VoxelShape ascending(TrackShape shape) {
        VoxelShape combined = Shapes.empty();
        for (int i = 0; i < 4; i++) {
            int low = i * 4;
            int high = low + 4;
            int height = Math.min(16, high + 1);
            VoxelShape step = switch (shape) {
                case AE -> Block.box(low, 0, -16, high, height, 32);
                case AW -> Block.box(16 - high, 0, -16, 16 - low, height, 32);
                case AS -> Block.box(-16, 0, low, 32, height, high);
                case AN -> Block.box(-16, 0, 16 - high, 32, height, 16 - low);
                default -> throw new IllegalStateException();
            };
            combined = Shapes.or(combined, step);
        }
        return combined.optimize();
    }

    private static VoxelShape diagonal(boolean positive) {
        VoxelShape result = Shapes.empty();
        double width = HALF_WIDTH * 16 * Math.sqrt(2);
        for (int x = -16; x < 32; x += 4) {
            double lo = Math.max(-16, Math.max(x - width, -x - 4));
            double hi = Math.min(32, Math.min(x + 4 + width, 32 - x));
            if (hi <= lo) continue;
            double minZ = positive ? lo : 16 - hi;
            double maxZ = positive ? hi : 16 - lo;
            result = Shapes.or(result, Block.box(x, 0, minZ, x + 4, 2, maxZ));
        }
        return result.optimize();
    }
}
