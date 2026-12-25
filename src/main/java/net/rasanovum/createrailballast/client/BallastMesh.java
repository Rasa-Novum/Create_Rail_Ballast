package net.rasanovum.createrailballast.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.BallastGeometry;
import net.rasanovum.createrailballast.BallastTerrain;

import java.util.List;
import java.util.function.BiPredicate;

final class BallastMesh {
    private static final Vec3 UP = new Vec3(0, 1, 0);

    record Vertex(Vec3 point, float u, float v) {}
    record Quad(Vertex a, Vertex b, Vertex c, Vertex d, Vec3 normal, boolean shoulder, boolean reversed,
                boolean terminal, boolean startEdge, boolean endEdge) {
        Vertex startLeft() { return a; }
        Vertex endLeft() { return reversed ? d : b; }
        Vertex endRight() { return c; }
        Vertex startRight() { return reversed ? b : d; }
    }
    record PointKey(long x, long y, long z) {
        static PointKey of(Vec3 p) {
            return new PointKey(Math.round(p.x * 4096), Math.round(p.y * 4096), Math.round(p.z * 4096));
        }
    }
    private record Span(float near, float far) {
        static Span of(BallastTextureLayout.Band band, boolean solid, double solidDistance) {
            if (!solid) return new Span(band.near(), band.far());
            BallastTextureLayout.Band opaque = BallastTextureLayout.solid(band.transpose());
            return new Span(opaque.near(), opaque.atDistance(solidDistance));
        }
    }

    record Phase(double leftShoulder, double center, double rightShoulder) {
        static Phase at(double distance) { return new Phase(distance, distance, distance); }

        double get(int strip) {
            return switch (strip) {
                case 0 -> leftShoulder;
                case 1 -> center;
                case 2 -> rightShoulder;
                default -> throw new IllegalArgumentException("Invalid ballast strip");
            };
        }

        Phase advance(BallastGeometry.Section section) {
            double left = length(section, 0), leftRail = length(section, 1);
            double rightRail = length(section, 2), right = length(section, 3);
            return new Phase(leftShoulder + (left + leftRail) * .5,
                center + (leftRail + rightRail) * .5, rightShoulder + (rightRail + right) * .5);
        }

        private static double length(BallastGeometry.Section section, int column) {
            return section.start().vertex(column).distanceTo(section.end().vertex(column));
        }
    }

    record Uvs(Phase start, Phase end) {}
    private BallastMesh() {}

    static Uvs straightUvs(BallastGeometry.Section section) {
        Vec3 delta = section.end().center().subtract(section.start().center());
        double length = delta.length();
        if (length < 1e-10) return new Uvs(Phase.at(0), Phase.at(0));
        double step = BallastTextureLayout.snap(length);
        double distance = section.start().center().dot(delta) * step / (length * length);
        distance -= Math.floor(distance / BallastTextureLayout.REPEAT_BLOCKS) * BallastTextureLayout.REPEAT_BLOCKS;
        double start = BallastTextureLayout.snap(distance);
        return new Uvs(Phase.at(start), Phase.at(start + step));
    }

    static void build(List<Quad> mesh, BallastTerrain.FittedSection fitted, Uvs uvs,
                      BiPredicate<Vec3, Vec3> solidEdge) {
        buildShoulder(mesh, fitted.left(), 0, uvs, solidEdge);
        buildCenter(mesh, fitted.section(), uvs);
        buildShoulder(mesh, fitted.right(), 2, uvs, solidEdge);
    }

    private static void buildCenter(List<Quad> mesh, BallastGeometry.Section section, Uvs uvs) {
        BallastGeometry.Frame a = section.start(), b = section.end();
        BallastTextureLayout.Band band = BallastTextureLayout.center();
        float startV = BallastTextureLayout.gridV(uvs.start.get(1));
        float endV = BallastTextureLayout.gridV(uvs.end.get(1));
        add(mesh, new Vertex(a.vertex(1), band.near(), startV), new Vertex(b.vertex(1), band.near(), endV),
            new Vertex(b.vertex(2), band.atDistance(b.centerHalfWidth() * 2), endV),
            new Vertex(a.vertex(2), band.atDistance(a.centerHalfWidth() * 2), startV),
            UP, false, false, true, true);
    }

    private static void buildShoulder(List<Quad> mesh, BallastTerrain.Shoulder shoulder, int column,
                                      Uvs uvs, BiPredicate<Vec3, Vec3> solidEdge) {
        float v0 = BallastTextureLayout.gridV(uvs.start.get(column));
        float v1 = BallastTextureLayout.gridV(uvs.end.get(column));
        for (BallastTerrain.ShoulderSpan span : shoulder.spans()) {
            boolean startEdge = span.t0() <= 1e-6, endEdge = span.t1() >= 1 - 1e-6;
            float startV = startEdge ? v0 : (float) Mth.lerp(span.t0(), v0, v1);
            float endV = endEdge ? v1 : (float) Mth.lerp(span.t1(), v0, v1);

            Vec3 startCrest = span.startCrest(), endCrest = span.endCrest();
            BallastTerrain.Toe startToe = span.startToe(), endToe = span.endToe();

            if (startToe.hasSlope(startCrest) || endToe.hasSlope(endCrest)) {
                emitShoulderStrip(mesh, column, startCrest, endCrest, startToe.knee(), endToe.knee(),
                    startV, endV, true, startEdge, endEdge);
            }

            if (startToe.hasApron() || endToe.hasApron()) {
                boolean wall = startToe.wall() && endToe.wall();
                boolean solid = wall || solidEdge.test(startToe.point(), endToe.point());
                emitShoulderStrip(mesh, column, startToe.knee(), endToe.knee(), startToe.point(), endToe.point(),
                    startV, endV, solid, startEdge, endEdge);
            }
        }
        for (BallastTerrain.StepCheek cheek : shoulder.cheeks()) {
            addCheek(mesh, cheek);
        }
    }

    private static void emitShoulderStrip(List<Quad> mesh, int column, Vec3 startInner, Vec3 endInner,
                                          Vec3 startOuter, Vec3 endOuter, float startV, float endV,
                                          boolean solid, boolean startEdge, boolean endEdge) {
        double startLen = startInner.distanceTo(startOuter);
        double endLen = endInner.distanceTo(endOuter);
        BallastTextureLayout.Band band = solid ? BallastTextureLayout.solid(false)
            : BallastTextureLayout.shoulder((startLen + endLen) * .5, false);
        float startFar = solid ? band.atDistance(startLen) : band.far();
        float endFar = solid ? band.atDistance(endLen) : band.far();
        Vertex innerStart = new Vertex(startInner, band.near(), startV);
        Vertex innerEnd = new Vertex(endInner, band.near(), endV);
        Vertex outerStart = new Vertex(startOuter, startFar, startV);
        Vertex outerEnd = new Vertex(endOuter, endFar, endV);
        if (column == 0) add(mesh, outerStart, outerEnd, innerEnd, innerStart, UP, true, false, startEdge, endEdge);
        else add(mesh, innerStart, innerEnd, outerEnd, outerStart, UP, true, false, startEdge, endEdge);
    }

    private static void addCheek(List<Quad> mesh, BallastTerrain.StepCheek cheek) {
        BallastTextureLayout.Band opaque = BallastTextureLayout.solid(false);
        Vec3 a = cheek.a(), b = cheek.b(), c = cheek.c(), d = cheek.d();
        add(mesh,
            new Vertex(a, opaque.near(), 0),
            cheekVertex(a, b, opaque), cheekVertex(a, c, opaque), cheekVertex(a, d, opaque),
            cheek.facing(), true, true, false, false);
    }

    private static Vertex cheekVertex(Vec3 origin, Vec3 point, BallastTextureLayout.Band band) {
        float u = band.atDistance(BallastGeometry.horizontalDistance(origin, point));
        float v = (float) (Math.abs(origin.y - point.y) / BallastTextureLayout.REPEAT_BLOCKS);
        return new Vertex(point, u, v);
    }

    private static void add(List<Quad> mesh, Vertex a, Vertex b, Vertex c, Vertex d,
                            Vec3 facing, boolean shoulder, boolean terminal, boolean startEdge, boolean endEdge) {
        Quad quad = oriented(a, b, c, d, facing, shoulder, terminal, startEdge, endEdge);
        if (quad != null) mesh.add(quad);
    }

    static Quad oriented(Vertex a, Vertex b, Vertex c, Vertex d,
                         Vec3 facing, boolean shoulder, boolean terminal, boolean startEdge, boolean endEdge) {
        boolean triangle = true;
        if (coincident(a, b)) {
            b = c;
            c = d;
        } else if (coincident(b, c)) {
            c = d;
        } else {
            triangle = coincident(c, d) || coincident(d, a);
        }

        Vec3 ac = c.point.subtract(a.point);
        Vec3 normal = b.point.subtract(a.point).cross(ac);
        if (!triangle) normal = normal.add(ac.cross(d.point.subtract(a.point)));
        return withWinding(a, b, c, d, normal, facing, triangle, shoulder, terminal, startEdge, endEdge);
    }

    private static Quad withWinding(Vertex a, Vertex b, Vertex c, Vertex d, Vec3 normal, Vec3 facing,
                                    boolean triangle, boolean shoulder, boolean terminal, boolean startEdge, boolean endEdge) {
        double lengthSqr = normal.lengthSqr();
        if (lengthSqr < 1e-12 || (!terminal && Math.abs(normal.y) < 1e-10)) return null;

        boolean reverse = normal.dot(facing) < 0;
        if (reverse) {
            Vertex swap = b;
            b = triangle ? c : d;
            if (triangle) c = swap;
            else d = swap;
            normal = normal.scale(-1);
        }
        if (triangle) d = c;
        return new Quad(a, b, c, d, normal.scale(1 / Math.sqrt(lengthSqr)),
            shoulder, reverse, terminal, startEdge, endEdge);
    }

    static boolean coincident(Vertex a, Vertex b) {
        return a.point.distanceToSqr(b.point) < 1e-10;
    }

    static void cap(List<Quad> mesh, BallastGeometry.Frame frame,
                    BallastTerrain.Toe leftSide, BallastTerrain.Toe rightSide,
                    BallastTerrain.Toe leftFront, BallastTerrain.Toe rightFront,
                    Vec3 outward, BiPredicate<Vec3, Vec3> solidEdge) {
        Vec3 left = frame.vertex(1), right = frame.vertex(2);
        Vec3 frontFacing = outward.add(0, 1, 0);
        Vec3 leftFacing = frontFacing.subtract(frame.lateral());
        Vec3 rightFacing = frontFacing.add(frame.lateral());
        boolean hasSlope = leftFront.hasSlope(left) || rightFront.hasSlope(right);
        boolean hasApron = leftFront.hasApron() || rightFront.hasApron();

        if (hasSlope) {
            emitCapStrip(mesh, left, leftFront.knee(), rightFront.knee(), right, frontFacing, true, true);
            capCorner(mesh, left, leftSide.knee(), leftFront.knee(), leftFacing, true);
            capCorner(mesh, right, rightSide.knee(), rightFront.knee(), rightFacing, true);
        }

        if (hasApron) {
            Vec3 lk = leftFront.knee(), rk = rightFront.knee();
            Vec3 lp = leftFront.point(), rp = rightFront.point();
            boolean vertical = lp.subtract(lk).multiply(1, 0, 1).lengthSqr() < 1e-10
                && rp.subtract(rk).multiply(1, 0, 1).lengthSqr() < 1e-10;
            boolean frontSolid = vertical || (leftFront.wall() && rightFront.wall()) || solidEdge.test(lp, rp);
            emitCapStrip(mesh, lk, lp, rp, rk, frontFacing, true, frontSolid);
            capSideCorner(mesh, left, leftSide, leftFront, leftFacing, hasSlope, vertical, solidEdge);
            capSideCorner(mesh, right, rightSide, rightFront, rightFacing, hasSlope, vertical, solidEdge);
        }
    }

    private static void capSideCorner(List<Quad> mesh, Vec3 crest, BallastTerrain.Toe side, BallastTerrain.Toe front,
                                      Vec3 facing, boolean hasSlope, boolean vertical, BiPredicate<Vec3, Vec3> solidEdge) {
        if (!hasSlope && !side.hasSlope(crest)) {
            boolean solid = vertical || front.wall() || solidEdge.test(side.point(), front.point());
            capCorner(mesh, crest, side.point(), front.point(), facing, solid);
        } else if (side.hasApron() || front.hasApron()) {
            boolean solid = front.wall() || side.wall() || solidEdge.test(side.point(), front.point());
            emitCapStrip(mesh, side.knee(), side.point(), front.point(), front.knee(), facing, false, solid);
        }
    }

    private static void capCorner(List<Quad> mesh, Vec3 crest, Vec3 toe, Vec3 front, Vec3 facing, boolean solid) {
        double across = crest.distanceTo(toe), along = crest.distanceTo(front);
        if (across < 1e-5 || along < 1e-5) return;
        BallastTextureLayout.Band band = BallastTextureLayout.corner(across, along);
        Span span = Span.of(band, solid, across);
        float endV = solid ? BallastTextureLayout.gridV(along) : (float) band.depth() / BallastTextureLayout.HEIGHT;
        Vertex forward = new Vertex(front, span.near, endV);
        add(mesh, new Vertex(crest, span.near, 0), new Vertex(toe, span.far, 0), forward, forward,
            facing, true, true, false, false);
    }

    private static void emitCapStrip(List<Quad> mesh, Vec3 firstInner, Vec3 firstOuter,
                                     Vec3 secondOuter, Vec3 secondInner, Vec3 facing, boolean transpose, boolean solid) {
        double depth = (firstInner.distanceTo(firstOuter) + secondInner.distanceTo(secondOuter)) * .5;
        if (depth < 1e-5) return;
        Span span = Span.of(BallastTextureLayout.shoulder(depth, transpose), solid, depth);
        float across = BallastTextureLayout.gridV((firstInner.distanceTo(secondInner) + firstOuter.distanceTo(secondOuter)) * .5);
        add(mesh, new Vertex(firstInner, span.near, 0), new Vertex(firstOuter, span.far, 0),
            new Vertex(secondOuter, span.far, across), new Vertex(secondInner, span.near, across),
            facing, true, true, false, false);
    }
}
