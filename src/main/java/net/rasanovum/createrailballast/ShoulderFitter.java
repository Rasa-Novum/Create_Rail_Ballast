package net.rasanovum.createrailballast;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.BallastTerrain.CollisionGrid;
import net.rasanovum.createrailballast.BallastTerrain.Shoulder;
import net.rasanovum.createrailballast.BallastTerrain.ShoulderSpan;
import net.rasanovum.createrailballast.BallastTerrain.StepCheek;
import net.rasanovum.createrailballast.BallastTerrain.Toe;

import java.util.ArrayList;
import java.util.List;

final class ShoulderFitter {
    private static final double SPLIT_TOLERANCE = 0.15;
    private static final double CHEEK_STEP = 0.05;
    private static final double EDGE_SNAP = 0.01;
    private static final double MIN_SPAN_LENGTH = 1.0 / 16;
    private static final int BINARY_STEPS = 7;
    private static final int MAX_SPLIT_DEPTH = 3;

    private final CollisionGrid grid;
    private final Vec3 startCrest;
    private final Vec3 endCrest;
    private final Vec3 startLateral;
    private final Vec3 endLateral;
    private final Vec3 alongDir;
    private final double sectionLength;
    private final List<ShoulderSpan> spans = new ArrayList<>(2);
    private final List<StepCheek> cheeks = new ArrayList<>(1);

    ShoulderFitter(CollisionGrid grid, Vec3 startCrest, Vec3 endCrest,
                   Vec3 startLateral, Vec3 endLateral, Vec3 startCenter, Vec3 endCenter) {
        this.grid = grid;
        this.startCrest = startCrest;
        this.endCrest = endCrest;
        this.startLateral = startLateral;
        this.endLateral = endLateral;
        Vec3 along = endCenter.subtract(startCenter);
        this.alongDir = along.lengthSqr() > 1e-12 ? along.normalize() : new Vec3(0, 0, 1);
        this.sectionLength = startCrest.distanceTo(endCrest);
    }

    Shoulder fit() {
        split(0, 1, probeAt(0), probeAt(1), 0);
        return new Shoulder(List.copyOf(spans), List.copyOf(cheeks));
    }

    private void split(double t0, double t1, Toe toe0, Toe toe1, int depth) {
        Vec3 c0 = crestAt(t0);
        Vec3 c1 = crestAt(t1);
        double spanLength = (t1 - t0) * sectionLength;
        double tMid = (t0 + t1) * .5;
        Vec3 midCrest = crestAt(tMid);
        Toe mid = probeAt(tMid);
        Vec3 expectedMidPoint = toe0.point().lerp(toe1.point(), .5);
        Vec3 expectedMidKnee = toe0.knee().lerp(toe1.knee(), .5);
        boolean smooth = mid.point().distanceTo(expectedMidPoint) <= SPLIT_TOLERANCE
            && mid.knee().distanceTo(expectedMidKnee) <= SPLIT_TOLERANCE
            && sameFlags(toe0, toe1)
            && sameFlags(toe0, mid)
            && !isSharpStep(toe0, toe1);
        if (smooth || depth >= MAX_SPLIT_DEPTH || spanLength <= MIN_SPAN_LENGTH) {
            spans.add(new ShoulderSpan(t0, t1, c0, c1, toe0, toe1));
            return;
        }

        boolean endsDifferent = !similarProfile(c0, toe0, c1, toe1);
        double minY = Math.min(toe0.point().y, toe1.point().y) - SPLIT_TOLERANCE;
        double maxY = Math.max(toe0.point().y, toe1.point().y) + SPLIT_TOLERANCE;
        boolean midBetween = mid.point().y >= minY && mid.point().y <= maxY;
        if (endsDifferent && (midBetween
            || similarProfile(c0, toe0, midCrest, mid)
            || similarProfile(midCrest, mid, c1, toe1))) {
            Step step = locateStep(t0, t1, toe0, toe1);
            splitAtStep(t0, t1, toe0, toe1, depth, step);
            return;
        }

        split(t0, tMid, toe0, mid, depth + 1);
        split(tMid, t1, mid, toe1, depth + 1);
    }

    private record Step(double t, Vec3 loCrest, Toe loToe, Vec3 hiCrest, Toe hiToe) {}

    private Step locateStep(double t0, double t1, Toe toe0, Toe toe1) {
        Vec3 c0 = crestAt(t0);
        Vec3 c1 = crestAt(t1);
        double lo = t0, hi = t1;
        Toe loToe = toe0, hiToe = toe1;
        Vec3 loCrest = c0, hiCrest = c1;
        for (int i = 0; i < BINARY_STEPS; i++) {
            double m = (lo + hi) * .5;
            Vec3 mc = crestAt(m);
            Toe mt = probeAt(m);
            if (similarProfile(c0, toe0, mc, mt)) {
                lo = m;
                loCrest = mc;
                loToe = mt;
            } else if (similarProfile(mc, mt, c1, toe1)) {
                hi = m;
                hiCrest = mc;
                hiToe = mt;
            } else if (Math.abs(mt.point().y - toe0.point().y) < Math.abs(mt.point().y - toe1.point().y)) {
                lo = m;
            } else {
                hi = m;
            }
        }
        double stepT = (lo + hi) * .5;
        return new Step(stepT, loCrest, loToe, hiCrest, hiToe);
    }

    private void splitAtStep(double t0, double t1, Toe toe0, Toe toe1, int depth, Step step) {
        Vec3 c0 = crestAt(t0);
        Vec3 c1 = crestAt(t1);
        double stepT = step.t();
        double span = t1 - t0;
        double minT = sectionLength > 1e-6 ? MIN_SPAN_LENGTH / sectionLength : span;
        double snap = Math.max(span * EDGE_SNAP, minT);
        if (stepT - t0 < snap) {
            Vec3 stepOutward = outwardAt(t0);
            Toe snappedRight = projectToe(c0, stepOutward, step.hiCrest(), step.hiToe());
            addStepCheek(c0, toe0, snappedRight);
            split(t0, t1, snappedRight, toe1, depth + 1);
            return;
        }
        if (t1 - stepT < snap) {
            Vec3 stepOutward = outwardAt(t1);
            Toe snappedLeft = projectToe(c1, stepOutward, step.loCrest(), step.loToe());
            split(t0, t1, toe0, snappedLeft, depth + 1);
            addStepCheek(c1, snappedLeft, toe1);
            return;
        }
        Vec3 stepCrest = crestAt(stepT);
        Vec3 stepOutward = outwardAt(stepT);
        Toe leftAtStep = projectToe(stepCrest, stepOutward, step.loCrest(), step.loToe());
        Toe rightAtStep = projectToe(stepCrest, stepOutward, step.hiCrest(), step.hiToe());
        split(t0, stepT, toe0, leftAtStep, depth + 1);
        addStepCheek(stepCrest, leftAtStep, rightAtStep);
        split(stepT, t1, rightAtStep, toe1, depth + 1);
    }

    private static boolean isSharpStep(Toe t0, Toe t1) {
        return Math.abs(t0.point().y - t1.point().y) > 0.35;
    }

    private static boolean sameFlags(Toe a, Toe b) {
        return a.wall() == b.wall() && a.grounded() == b.grounded() && a.flared() == b.flared();
    }

    private static boolean similarProfile(Vec3 c0, Toe t0, Vec3 c1, Toe t1) {
        if (!sameFlags(t0, t1)) return false;
        double run0 = BallastGeometry.horizontalDistance(c0, t0.point());
        double run1 = BallastGeometry.horizontalDistance(c1, t1.point());
        double kneeRun0 = BallastGeometry.horizontalDistance(c0, t0.knee());
        double kneeRun1 = BallastGeometry.horizontalDistance(c1, t1.knee());
        double riseAllowance = Math.abs(c0.y - c1.y);
        return Math.abs(t0.point().y - t1.point().y) <= SPLIT_TOLERANCE
            && Math.abs(t0.knee().y - t1.knee().y) <= SPLIT_TOLERANCE + riseAllowance
            && Math.abs(run0 - run1) <= SPLIT_TOLERANCE + riseAllowance
            && Math.abs(kneeRun0 - kneeRun1) <= SPLIT_TOLERANCE + riseAllowance;
    }

    private Vec3 crestAt(double t) {
        return startCrest.lerp(endCrest, t);
    }

    private Toe probeAt(double t) {
        return BallastTerrain.probeToe(grid, crestAt(t), outwardAt(t));
    }

    private Vec3 outwardAt(double t) {
        Vec3 blended = BallastGeometry.horizontal(startLateral.lerp(endLateral, t));
        return blended.lengthSqr() > 1e-12 ? blended.normalize() : BallastGeometry.horizontalNormalize(startLateral);
    }

    private static Toe projectToe(Vec3 targetCrest, Vec3 targetOutward, Vec3 sourceCrest, Toe source) {
        Vec3 point = projectPoint(targetCrest, targetOutward, sourceCrest, source.point());
        Vec3 knee;
        if (!source.hasSlope(sourceCrest)) {
            knee = targetCrest;
        } else if (!source.hasApron()) {
            knee = point;
        } else {
            knee = projectPoint(targetCrest, targetOutward, sourceCrest, source.knee());
        }
        return new Toe(knee, point, source.wall(), source.grounded(), source.flared());
    }

    private static Vec3 projectPoint(Vec3 targetCrest, Vec3 targetOutward, Vec3 sourceCrest, Vec3 source) {
        double run = BallastGeometry.horizontalDistance(sourceCrest, source);
        return new Vec3(targetCrest.x + targetOutward.x * run, source.y,
            targetCrest.z + targetOutward.z * run);
    }

    private void addStepCheek(Vec3 crest, Toe left, Toe right) {
        Toe lowToe, highToe;
        Vec3 lowToHigh;
        if (left.point().y < right.point().y - CHEEK_STEP) {
            lowToe = left;
            highToe = right;
            lowToHigh = alongDir;
        } else if (right.point().y < left.point().y - CHEEK_STEP) {
            lowToe = right;
            highToe = left;
            lowToHigh = alongDir.scale(-1);
        } else {
            return;
        }
        if (!highToe.grounded()) return;

        Vec3 lowKnee = lowToe.knee(), lowPoint = lowToe.point();
        Vec3 highKnee = highToe.knee(), highPoint = highToe.point();
        Vec3 pTop;
        if (highPoint.y >= lowKnee.y && crest.y - lowKnee.y > 1e-4) {
            double alpha = Mth.clamp((crest.y - highPoint.y) / (crest.y - lowKnee.y), 0.0, 1.0);
            pTop = crest.lerp(lowKnee, alpha);
        } else if (lowKnee.y - lowPoint.y > 1e-4) {
            double alpha = Mth.clamp((lowKnee.y - highPoint.y) / (lowKnee.y - lowPoint.y), 0.0, 1.0);
            pTop = lowKnee.lerp(lowPoint, alpha);
        } else {
            pTop = lowPoint;
        }
        Vec3 base = new Vec3(pTop.x, lowPoint.y, pTop.z);
        Vec3 lowBase = new Vec3(lowKnee.x, lowPoint.y, lowKnee.z);

        if (pTop.distanceToSqr(lowKnee) > 1e-4 && base.distanceToSqr(lowBase) > 1e-4
            && isExposed(pTop, base, lowKnee, lowToHigh)) {
            cheeks.add(new StepCheek(pTop, base, lowBase, lowKnee, lowToHigh));
            if (lowToe.hasApron() && lowBase.distanceToSqr(lowPoint) > 1e-4
                && lowKnee.distanceToSqr(lowBase) > 1e-4) {
                cheeks.add(new StepCheek(lowKnee, lowBase, lowPoint, lowToHigh));
            }
        }

        if (highToe.hasApron()
            && BallastGeometry.horizontalDistance(crest, highPoint) > BallastGeometry.horizontalDistance(crest, pTop) + 0.02
            && highKnee.distanceToSqr(pTop) > 1e-5
            && pTop.distanceToSqr(highPoint) > 1e-5) {
            cheeks.add(new StepCheek(highKnee, pTop, highPoint, lowToHigh.scale(-1)));
        }
    }

    private boolean isExposed(Vec3 pTop, Vec3 base, Vec3 low, Vec3 towardHigh) {
        Vec3 offset = towardHigh.scale(0.05);
        Vec3[] probes = {
            low.add(offset).add(0, 0.05, 0),
            pTop.lerp(low, 0.5).add(offset),
            base.lerp(low, 0.5).add(offset).add(0, 0.05, 0)
        };
        for (Vec3 probe : probes) {
            if (!TerrainRaycast.isInsideSolid(grid, probe)) return true;
        }
        return false;
    }
}
