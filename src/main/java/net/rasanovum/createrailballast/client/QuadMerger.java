package net.rasanovum.createrailballast.client;

import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.client.BallastMesh.PointKey;
import net.rasanovum.createrailballast.client.BallastMesh.Quad;
import net.rasanovum.createrailballast.client.BallastMesh.Vertex;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class QuadMerger {
    private static final double MERGE_NORMAL_DOT = 0.9999;
    private static final double MERGE_POINT_TOLERANCE_SQR = 0.002 * 0.002;
    private static final float MERGE_U_TOLERANCE = 1.01f / BallastTextureLayout.WIDTH;
    private static final float MERGE_V_TOLERANCE = 1.01f / BallastTextureLayout.HEIGHT;

    private record Edge(PointKey left, PointKey right) {
        static Edge of(Vertex left, Vertex right) {
            return new Edge(PointKey.of(left.point()), PointKey.of(right.point()));
        }

        static Edge start(Quad quad) { return of(quad.startLeft(), quad.startRight()); }
        static Edge end(Quad quad) { return of(quad.endLeft(), quad.endRight()); }
    }

    private QuadMerger() {}

    static List<Quad> merge(List<Quad> input) {
        if (input.size() < 2) return input;
        Map<Edge, Quad> starts = new HashMap<>(), ends = new HashMap<>();
        for (Quad quad : input) {
            if (!mergeable(quad)) continue;
            indexUniqueEdge(starts, Edge.start(quad), quad);
            indexUniqueEdge(ends, Edge.end(quad), quad);
        }

        Set<Quad> seen = new HashSet<>();
        List<Quad> result = new ArrayList<>();
        List<Vertex> leftJoints = new ArrayList<>(), rightJoints = new ArrayList<>();
        for (Quad quad : input) {
            while (!seen.contains(quad)) {
                if (!mergeable(quad)) {
                    seen.add(quad);
                    result.add(quad);
                    break;
                }
                Quad first = walkChainBackward(quad, ends, seen);
                leftJoints.clear();
                rightJoints.clear();
                result.add(extendChainForward(first, starts, seen, leftJoints, rightJoints));
            }
        }
        return List.copyOf(result);
    }

    private static void indexUniqueEdge(Map<Edge, Quad> index, Edge edge, Quad quad) {
        index.put(edge, index.containsKey(edge) ? null : quad);
    }

    private static Quad walkChainBackward(Quad seed, Map<Edge, Quad> ends, Set<Quad> seen) {
        Quad first = seed;
        while (true) {
            Quad previous = ends.get(Edge.start(first));
            if (previous == null || previous == first || previous == seed || seen.contains(previous)
                || join(previous, first, List.of(), List.of()) == null) return first;
            first = previous;
        }
    }

    private static Quad extendChainForward(Quad first, Map<Edge, Quad> starts, Set<Quad> seen,
                                           List<Vertex> leftJoints, List<Vertex> rightJoints) {
        Quad combined = first;
        seen.add(first);
        while (true) {
            Quad next = starts.get(Edge.end(combined));
            if (next == null || seen.contains(next)) return combined;
            Quad merged = join(combined, next, leftJoints, rightJoints);
            if (merged == null) return combined;
            leftJoints.add(combined.endLeft());
            rightJoints.add(combined.endRight());
            combined = merged;
            seen.add(next);
        }
    }

    private static boolean isTriangle(Quad quad) {
        return BallastMesh.coincident(quad.c(), quad.d());
    }

    private static boolean mergeable(Quad quad) {
        return !quad.terminal() && !isTriangle(quad);
    }

    private static Quad join(Quad a, Quad b, List<Vertex> leftJoints, List<Vertex> rightJoints) {
        if (!mergeable(a) || !mergeable(b) || a.shoulder() != b.shoulder()
            || a.normal().dot(b.normal()) < MERGE_NORMAL_DOT) return null;

        Vertex leftStart = a.startLeft(), rightStart = a.startRight();
        Vertex leftEnd = b.endLeft(), rightEnd = b.endRight();
        Vertex leftJoint = a.endLeft(), rightJoint = a.endRight();
        Vertex nextLeft = b.startLeft(), nextRight = b.startRight();
        if (!matchingEdgeVertex(leftJoint, nextLeft) || !matchingEdgeVertex(rightJoint, nextRight)) return null;
        float shift = Math.round(leftJoint.v() - nextLeft.v());
        if (Math.abs(leftJoint.v() - nextLeft.v() - shift) > 1e-5
            || Math.abs(rightJoint.v() - nextRight.v() - shift) > 1e-5) return null;
        if (!linear(leftStart, leftJoint, leftEnd, shift) || !linear(rightStart, rightJoint, rightEnd, shift)) return null;
        for (int i = 0; i < leftJoints.size(); i++) {
            if (!linear(leftStart, leftJoints.get(i), leftEnd, shift)
                || !linear(rightStart, rightJoints.get(i), rightEnd, shift)) return null;
        }
        return BallastMesh.oriented(leftStart, new Vertex(leftEnd.point(), leftEnd.u(), leftEnd.v() + shift),
            new Vertex(rightEnd.point(), rightEnd.u(), rightEnd.v() + shift), rightStart,
            a.normal(), a.shoulder(), false, a.startEdge(), b.endEdge());
    }

    private static boolean matchingEdgeVertex(Vertex a, Vertex b) {
        return a.point().distanceToSqr(b.point()) <= 1e-8 && Math.abs(a.u() - b.u()) <= 1e-5;
    }

    private static boolean linear(Vertex start, Vertex joint, Vertex end, float shift) {
        Vec3 total = end.point().subtract(start.point()), part = joint.point().subtract(start.point());
        double length = total.lengthSqr();
        if (length < 1e-10) return false;
        double t = part.dot(total) / length;
        if (t <= 0 || t >= 1 || part.distanceToSqr(total.scale(t)) > MERGE_POINT_TOLERANCE_SQR) return false;
        return Math.abs(joint.u() - (start.u() + (end.u() - start.u()) * t)) <= MERGE_U_TOLERANCE
            && Math.abs(joint.v() - (start.v() + (end.v() + shift - start.v()) * t)) <= MERGE_V_TOLERANCE;
    }
}
