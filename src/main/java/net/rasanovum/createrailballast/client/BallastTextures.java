package net.rasanovum.createrailballast.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.rasanovum.createrailballast.RailBallastEntrypoint;
import net.rasanovum.createrailballast.mixin.SpriteContentsMixin;
import net.rasanovum.rosetta.client.render.TextureCompat;
import net.rasanovum.rosetta.util.ClientCompat;
import net.rasanovum.rosetta.util.RegistryCompat;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

final class BallastTextures {
    static final long EVICT_TICKS = 600;
    static final long PRUNE_INTERVAL = 100;

    record Key(ResourceLocation material, ResourceLocation start, ResourceLocation end, int pixels, int phase) {
        static Key plain(ResourceLocation material) { return new Key(material, null, null, 0, 0); }
        static Key transition(ResourceLocation material, ResourceLocation start, ResourceLocation end, BallastMesh.Quad quad) {
            int first = Math.round(quad.startLeft().v() * BallastTextureLayout.HEIGHT);
            int last = Math.round(quad.endLeft().v() * BallastTextureLayout.HEIGHT);
            return new Key(material, start, end, Math.max(1, last - first), Math.floorMod(first, BallastTextureLayout.HEIGHT));
        }
        boolean transition() { return pixels > 0; }
        float u(float u) { return transition() ? u * BallastTextureLayout.WIDTH / BallastTextureLayout.STRAIGHT_WIDTH : u; }
        float v(float v, float first) {
            return transition() ? Math.max(.01f, Math.min(pixels - .01f,
                (v - first) * BallastTextureLayout.HEIGHT)) / pixels : v;
        }
    }

    private static final class Material {
        final SpriteContents source, start, end;
        final ResourceLocation texture;
        final RenderType type;
        long lastUsed;

        Material(SpriteContents source, SpriteContents start, SpriteContents end, ResourceLocation texture, RenderType type, long now) {
            this.source = source;
            this.start = start;
            this.end = end;
            this.texture = texture;
            this.type = type;
            this.lastUsed = now;
        }
    }
    private record Source(NativeImage image, int width, int height) {
        static Source of(SpriteContents sprite) {
            return new Source(((SpriteContentsMixin) (Object) sprite).railBallast$image(), sprite.width(), sprite.height());
        }
        int pixel(int x, int y, boolean transpose) {
            int sx = ((transpose ? y : x) % BallastTextureLayout.PIXELS) * width / BallastTextureLayout.PIXELS;
            int sy = ((transpose ? x : y) % BallastTextureLayout.PIXELS) * height / BallastTextureLayout.PIXELS;
            return ClientCompat.nativeImageGetPixel(image, sx, sy);
        }
    }
    private final Map<Key, Material> materials = new HashMap<>();
    private final Deque<ResourceLocation> freeTransitionIds = new ArrayDeque<>();
    private int nextBlend;
    private boolean hasPruned;
    private long lastPruned;

    private static SpriteContents sprite(Minecraft mc, ResourceLocation material) {
        return material == null ? null : mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(
            RegistryCompat.registryGet(BuiltInRegistries.BLOCK, material).defaultBlockState()).contents();
    }

    RenderType type(Minecraft minecraft, Key key, long now) {
        SpriteContents base = sprite(minecraft, key.material), start = sprite(minecraft, key.start), end = sprite(minecraft, key.end);
        Material cached = materials.get(key);
        if (cached != null && cached.source == base && cached.start == start && cached.end == end) {
            cached.lastUsed = now;
            return cached.type;
        }
        if (cached != null) minecraft.getTextureManager().release(cached.texture);
        Source[] sources = { Source.of(base), start == null ? null : Source.of(start), end == null ? null : Source.of(end) };
        int width = key.transition() ? BallastTextureLayout.STRAIGHT_WIDTH : BallastTextureLayout.WIDTH;
        int height = key.transition() ? key.pixels : BallastTextureLayout.HEIGHT;
        NativeImage strip = new NativeImage(width, height, false);
        for (BallastTextureLayout.Band band : BallastTextureLayout.bands(key.transition()))
            copyBand(sources, strip, band, key, height);

        DynamicTexture texture = ClientCompat.dynamicTexture(RailBallastEntrypoint.MOD_ID, strip);
        ResourceLocation id = cached != null ? cached.texture : allocateTextureId(key);
        minecraft.getTextureManager().register(id, texture);
        TextureCompat.configure(texture, false, false, !key.transition());
        RenderType type = RenderType.entityCutout(id);
        materials.put(key, new Material(base, start, end, id, type, now));
        return type;
    }

    private ResourceLocation allocateTextureId(Key key) {
        if (!key.transition())
            return RegistryCompat.getLocation(RailBallastEntrypoint.MOD_ID, "ballast/" + key.material.getNamespace() + "/" + key.material.getPath());
        ResourceLocation reused = freeTransitionIds.pollFirst();
        return reused != null ? reused : RegistryCompat.getLocation(RailBallastEntrypoint.MOD_ID, "ballast_transition/" + nextBlend++);
    }

    static boolean shouldPrune(boolean hasPruned, long lastPruned, long now) {
        return !hasPruned || now < lastPruned || Long.compareUnsigned(now - lastPruned, PRUNE_INTERVAL) >= 0;
    }

    static boolean isExpired(long lastUsed, long now) {
        return now < lastUsed || Long.compareUnsigned(now - lastUsed, EVICT_TICKS) > 0;
    }

    void prune(Minecraft minecraft, long now) {
        if (materials.isEmpty() || !shouldPrune(hasPruned, lastPruned, now)) return;
        hasPruned = true;
        lastPruned = now;
        for (Iterator<Map.Entry<Key, Material>> it = materials.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Key, Material> entry = it.next();
            Material material = entry.getValue();
            if (isExpired(material.lastUsed, now)) {
                minecraft.getTextureManager().release(material.texture);
                if (entry.getKey().transition()) freeTransitionIds.addLast(material.texture);
                it.remove();
            }
        }
    }

    private static void copyBand(Source[] sources, NativeImage output, BallastTextureLayout.Band band, Key key, int height) {
        for (int y = 0; y < height; y++) {
            int row = (key.phase + y) % BallastTextureLayout.HEIGHT;
            for (int x = 0; x < band.width(); x++) {
                int target = band.start() + x;
                int choice = key.transition() ? BallastTextureLayout.transitionSource(target, y, height, key.phase,
                    key.start != null, key.end != null) : 0;
                int color = sources[choice].pixel(x, row, band.transpose());
                if (!BallastTextureLayout.opaque(target, row, band)) color &= 0x00FFFFFF;
                ClientCompat.nativeImageSetPixel(output, target, y, color);
            }
        }
    }

    void clear(Minecraft minecraft) {
        materials.values().forEach(material -> minecraft.getTextureManager().release(material.texture));
        materials.clear();
        freeTransitionIds.clear();
        nextBlend = 0;
        hasPruned = false;
        lastPruned = 0;
    }
}
