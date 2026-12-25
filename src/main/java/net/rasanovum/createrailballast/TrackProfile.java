package net.rasanovum.createrailballast;

import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackMaterial;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

public enum TrackProfile {
    STANDARD(19.0 / 16, 1.5, 0, true, true),
    WIDE(27.0 / 16, 2, 1, true, true),
    NARROW(12.0 / 16, 17.0 / 16, 0, true, true),
    TIELESS(STANDARD, true, false),
    TIELESS_WIDE(WIDE, true, false),
    TIELESS_NARROW(NARROW, true, false),
    EXCLUDED(STANDARD, false, false);

    private final double centerHalfWidth, collisionHalfWidth;
    private final int coreHalfWidth;
    private final boolean allowsBallast, allowsCollision;

    TrackProfile(double center, double collision, int core, boolean ballast, boolean collidable) {
        centerHalfWidth = center;
        collisionHalfWidth = collision;
        coreHalfWidth = core;
        allowsBallast = ballast;
        allowsCollision = collidable;
    }

    TrackProfile(TrackProfile gauge, boolean ballast, boolean collidable) {
        this(gauge.centerHalfWidth, gauge.collisionHalfWidth, gauge.coreHalfWidth, ballast, collidable);
    }

    public double centerHalfWidth() { return centerHalfWidth; }
    public double collisionHalfWidth() { return collisionHalfWidth; }
    public int coreHalfWidth() { return coreHalfWidth; }
    public boolean allowsBallast() { return allowsBallast; }
    public boolean allowsCollision() { return allowsCollision; }

    public static TrackProfile of(BlockState state) {
        return state.getBlock() instanceof ITrackBlock track ? of(track.getMaterial()) : EXCLUDED;
    }

    public static TrackProfile of(TrackMaterial material) {
        return material == null ? STANDARD : ofIds(material.trackType.id, material.id);
    }

    static TrackProfile ofIds(ResourceLocation type, ResourceLocation material) {
        boolean tieless = false;
        if (material != null && material.getNamespace().equals("railways")) {
            switch (material.getPath()) {
                case "phantom", "phantom_wide", "phantom_narrow", "monorail": return EXCLUDED;
                case "tieless", "tieless_wide", "tieless_narrow": tieless = true; break;
            }
        }
        if (type != null && type.getNamespace().equals("railways")) {
            switch (type.getPath()) {
                case "wide_gauge": return tieless ? TIELESS_WIDE : WIDE;
                case "narrow_gauge": return tieless ? TIELESS_NARROW : NARROW;
                case "monorail", "universal": return EXCLUDED;
            }
        }
        return tieless ? TIELESS : STANDARD;
    }
}
