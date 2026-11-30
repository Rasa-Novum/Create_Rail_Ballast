package net.rasanovum.createrailballast.client;

import net.minecraft.util.Mth;
import net.rasanovum.createrailballast.BallastGeometry;

import java.util.ArrayList;
import java.util.List;

final class BallastTextureLayout {
    static final int PIXELS = 16;
    static final int REPEAT_BLOCKS = 8;
    static final int HEIGHT = PIXELS * REPEAT_BLOCKS;
    private static final int CENTER_WIDTH = (int) (BallastGeometry.CENTER_HALF_WIDTH * 2 * PIXELS);
    private static final int WIDTH_STEP = 4;
    private static final int MAX_SHOULDER_WIDTH = 40;
    private static final int SHOULDER_SIZES = MAX_SHOULDER_WIDTH / WIDTH_STEP;
    private static final int FEATHERED_STRIPS_WIDTH = WIDTH_STEP * SHOULDER_SIZES * (SHOULDER_SIZES + 1) / 2;
    private static final int SHOULDER_GROUP_WIDTH = FEATHERED_STRIPS_WIDTH + MAX_SHOULDER_WIDTH;
    static final int STRAIGHT_WIDTH = CENTER_WIDTH + SHOULDER_GROUP_WIDTH;
    private static final int CORNERS_START = STRAIGHT_WIDTH + SHOULDER_GROUP_WIDTH;
    static final int WIDTH = CORNERS_START + FEATHERED_STRIPS_WIDTH * SHOULDER_SIZES;
    static final int FEATHER = 4;
    private static final int OPAQUE_DEPTH = -1;
    private static final int STRAIGHT_FEATHER_DEPTH = 0;
    private static final double TRANSITION_PIXELS = 6.0;
    private static final List<Band> TRANSITION_BANDS = createBands(true);
    private static final List<Band> FULL_BANDS = createBands(false);

    record Band(int start, int width, int depth, boolean transpose) {
        float near() { return (start + .01f) / WIDTH; }
        float far() { return (start + width - .01f) / WIDTH; }
        float atDistance(double distance) {
            return (float) ((start + Math.min(width - .01, Math.max(.01, snap(distance) * PIXELS - .01))) / WIDTH);
        }
    }

    private BallastTextureLayout() {}

    static Band center() { return new Band(0, CENTER_WIDTH, OPAQUE_DEPTH, false); }

    private static int shoulderGroupStart(boolean transpose) {
        return transpose ? STRAIGHT_WIDTH : CENTER_WIDTH;
    }

    static Band solid(boolean transpose) {
        return new Band(shoulderGroupStart(transpose) + FEATHERED_STRIPS_WIDTH,
            MAX_SHOULDER_WIDTH, OPAQUE_DEPTH, transpose);
    }

    private static int bandSize(double length) {
        return Mth.clamp((int) Math.round(length * PIXELS / WIDTH_STEP) * WIDTH_STEP, WIDTH_STEP, MAX_SHOULDER_WIDTH);
    }

    private static int stripOffset(int width) {
        int sizeIndex = width / WIDTH_STEP;
        return WIDTH_STEP * (sizeIndex - 1) * sizeIndex / 2;
    }

    static Band shoulder(double length, boolean transpose) { return shoulderPixels(bandSize(length), transpose); }

    private static Band shoulderPixels(int width, boolean transpose) {
        return new Band(shoulderGroupStart(transpose) + stripOffset(width), width, STRAIGHT_FEATHER_DEPTH, transpose);
    }

    static Band corner(double across, double along) { return cornerPixels(bandSize(across), bandSize(along)); }

    private static Band cornerPixels(int width, int depth) {
        int depthGroupStart = CORNERS_START + (depth / WIDTH_STEP - 1) * FEATHERED_STRIPS_WIDTH;
        return new Band(depthGroupStart + stripOffset(width), width, depth, false);
    }

    static List<Band> bands(boolean transition) { return transition ? TRANSITION_BANDS : FULL_BANDS; }

    private static List<Band> createBands(boolean transition) {
        List<Band> bands = new ArrayList<>();
        bands.add(center());
        addShoulderBands(bands, false);
        if (!transition) {
            addShoulderBands(bands, true);
            for (int depth = WIDTH_STEP; depth <= MAX_SHOULDER_WIDTH; depth += WIDTH_STEP)
                for (int width = WIDTH_STEP; width <= MAX_SHOULDER_WIDTH; width += WIDTH_STEP)
                    bands.add(cornerPixels(width, depth));
        }
        return List.copyOf(bands);
    }

    private static void addShoulderBands(List<Band> bands, boolean transpose) {
        bands.add(solid(transpose));
        for (int width = WIDTH_STEP; width <= MAX_SHOULDER_WIDTH; width += WIDTH_STEP)
            bands.add(shoulderPixels(width, transpose));
    }

    static double snap(double distance) { return Math.round(distance * PIXELS) / (double) PIXELS; }
    static float gridV(double distance) { return (float) (snap(distance) / REPEAT_BLOCKS); }

    static boolean opaque(int x, int y, Band band) {
        if (band.depth < 0) return true;
        double distance = featherDistance(x - band.start, y, band);
        if (distance >= FEATHER) return true;
        if (distance < -.25) return false;
        return noise(x, y) < (distance + .25) / FEATHER;
    }

    private static double featherDistance(int localX, int y, Band band) {
        if (band.depth == STRAIGHT_FEATHER_DEPTH) return band.width - 1 - localX;
        double diagonal = 1 - (localX + .5) / band.width - (y + .5) / band.depth;
        return diagonal / Math.hypot(1.0 / band.width, 1.0 / band.depth) - .5;
    }

    static int transitionSource(int x, int y, int length, int phase, boolean start, boolean end) {
        double startWeight = start ? transitionWeight(y) : 0;
        double endWeight = end ? transitionWeight(length - 1 - y) : 0;
        double random = noise(x + 137, (y + phase) % HEIGHT);
        if (random < startWeight) return 1;
        return random >= 1 - endWeight ? 2 : 0;
    }

    private static double transitionWeight(int distance) {
        return .5 * Math.max(0, 1 - distance / TRANSITION_PIXELS);
    }

    private static double noise(int x, int y) {
        long seed = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL;
        seed = (seed ^ (seed >>> 30)) * 0xBF58476D1CE4E5B9L;
        seed = (seed ^ (seed >>> 27)) * 0x94D049BB133111EBL;
        return ((seed ^ (seed >>> 31)) >>> 11) * 0x1.0p-53;
    }
}
