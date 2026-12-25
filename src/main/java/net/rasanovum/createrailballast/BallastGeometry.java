package net.rasanovum.createrailballast;

import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackShape;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class BallastGeometry {
    public static final double CENTER_HALF_WIDTH = TrackProfile.STANDARD.centerHalfWidth();
    public static final double OUTER_HALF_WIDTH = 31.0 / 16;
    public static final double CENTER_HEIGHT = 1.5 / 16;
    public static final double EDGE_HEIGHT = 1.0 / 512;

    private BallastGeometry() {}

    public static Vec3 horizontal(Vec3 vector) {
        return vector.multiply(1, 0, 1);
    }

    public static Vec3 horizontalNormalize(Vec3 vector) {
        return horizontal(vector).normalize();
    }

    public static double horizontalDistance(Vec3 a, Vec3 b) {
        return Math.hypot(b.x - a.x, b.z - a.z);
    }

    public record Frame(Vec3 center, Vec3 lateral, Vec3 leftToe, Vec3 rightToe, double centerHalfWidth) {
        public Frame(Vec3 center, Vec3 lateral) {
            this(center, lateral, CENTER_HALF_WIDTH);
        }

        public Frame(Vec3 center, Vec3 lateral, double centerHalfWidth) {
            this(center, lateral,
                center.subtract(lateral.scale(centerHalfWidth + OUTER_HALF_WIDTH - CENTER_HALF_WIDTH)).add(0, EDGE_HEIGHT, 0),
                center.add(lateral.scale(centerHalfWidth + OUTER_HALF_WIDTH - CENTER_HALF_WIDTH)).add(0, EDGE_HEIGHT, 0),
                centerHalfWidth);
        }

        public Vec3 vertex(int column) {
            return switch (column) {
                case 0 -> leftToe;
                case 1 -> center.subtract(lateral.scale(centerHalfWidth)).add(0, CENTER_HEIGHT, 0);
                case 2 -> center.add(lateral.scale(centerHalfWidth)).add(0, CENTER_HEIGHT, 0);
                case 3 -> rightToe;
                default -> throw new IllegalArgumentException("Invalid ballast column");
            };
        }
    }

    public record Section(Frame start, Frame end) {
        public Vec3 midpoint() { return start.center().lerp(end.center(), .5); }
    }

    public static Section straight(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof TrackBlock track) || !state.hasProperty(TrackBlock.SHAPE)) return null;
        TrackProfile profile = TrackProfile.of(track.getMaterial());
        if (!profile.allowsBallast()) return null;
        TrackShape shape = state.getValue(TrackBlock.SHAPE);
        if (shape.isPortal() || shape.getAxes().size() != 1) return null;
        Vec3 axis = shape.getAxes().get(0);
        Vec3 direction = horizontalNormalize(axis);
        if (direction.lengthSqr() < .9) return null;
        Vec3 lateral = new Vec3(0, 1, 0).cross(direction);
        Vec3 start = track.getCurveStart(level, pos, state, axis.scale(-1));
        Vec3 end = track.getCurveStart(level, pos, state, axis);
        if (level.getBlockEntity(pos) instanceof TrackBlockEntity entity && entity.isTilted()) {
            for (BezierConnection connection : entity.getConnections().values()) {
                double alignment = horizontalNormalize(connection.axes.getFirst()).dot(direction);
                if (alignment < -.999) start = connection.starts.getFirst();
                else if (alignment > .999) end = connection.starts.getFirst();
            }
        }
        return new Section(new Frame(start, lateral, profile.centerHalfWidth()),
            new Frame(end, lateral, profile.centerHalfWidth()));
    }

    public static List<Section> curveSections(BezierConnection curve) {
        return curveSections(curve, TrackProfile.of(curve.getMaterial()));
    }

    static List<Section> curveSections(BezierConnection curve, TrackProfile profile) {
        if (!profile.allowsBallast()) return List.of();
        List<Section> sections = new ArrayList<>();
        Vec3 offset = Vec3.atLowerCornerOf(curve.bePositions.getFirst()).subtract(0, 3.0 / 16, 0);
        Frame previous = null;
        for (BezierConnection.Segment segment : curve) {
            if (horizontal(segment.derivative).lengthSqr() < 1e-6) return List.of();
            Vec3 lateral = horizontalNormalize(segment.normal);
            if (previous != null && lateral.dot(previous.lateral()) < 0) lateral = lateral.scale(-1);
            Frame current = new Frame(segment.position.add(offset), lateral, profile.centerHalfWidth());
            if (previous != null) sections.add(new Section(previous, current));
            previous = current;
        }
        return sections;
    }

    static boolean overlapsSegment(BezierConnection curve, int segment, double min, double max) {
        return !(curve.getSegmentT(segment + 1) <= min || curve.getSegmentT(segment) >= max);
    }

    public static BezierConnection connection(Level level, BlockPos owner, BlockPos target) {
        return level.getBlockEntity(owner) instanceof TrackBlockEntity track ? track.getConnections().get(target) : null;
    }

    public static BezierConnection curve(Level level, BallastEntry entry) {
        BezierConnection curve = connection(level, entry.owner(), entry.target());
        return curve != null && curve.isPrimary() ? curve : null;
    }
}
