package net.rasanovum.createrailballast.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.rasanovum.createrailballast.BallastEntry;
import net.rasanovum.createrailballast.BallastGeometry;
import net.rasanovum.createrailballast.BallastStorage;
import net.rasanovum.createrailballast.BallastTerrain;
import net.rasanovum.createrailballast.RailBallastEntrypoint;
import net.rasanovum.rosetta.client.render.GeometryBuffers;
import net.rasanovum.rosetta.client.render.VertexEmitter;
import net.rasanovum.rosetta.entrypoint.RosettaClientEntrypoint;
import net.rasanovum.rosetta.util.ClientCompat;
import net.rasanovum.rosetta.util.RegistryCompat;
import net.rasanovum.rosetta.util.WorldCompat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

public final class BallastRenderer implements RosettaClientEntrypoint {
    private record CachedMesh(BallastGeometry.Section section, BallastMesh.Uvs uvs, long checkedAt,
                              boolean startCap, boolean endCap, long freshUntil,
                              List<BallastMesh.Quad> quads) {}
    private record Geometry(BallastGeometry.Section section, BallastMesh.Uvs uvs) {}
    private record RenderSection(BallastEntry entry, Geometry geometry) {}
    private static final class Junction {
        private int count;
        private ResourceLocation first, second;
        void add(ResourceLocation material) {
            if (count == 0) first = material;
            else if (count == 1) second = material;
            count++;
        }
        ResourceLocation neighbor(ResourceLocation material) {
            if (count != 2 || first.equals(second)) return null;
            return material.equals(first) ? second : first;
        }
    }
    private record Draw(List<BallastMesh.Quad> quads, int light) {}
    private record Batch(List<Draw> source, List<Draw> merged) {}

    private final Map<BallastTextures.Key, Batch> batches = new HashMap<>();
    private final Map<BallastEntry, CachedMesh> meshes = new HashMap<>();
    private final BallastTextures textures = new BallastTextures();
    private final GeometryBuffers buffers = new GeometryBuffers(RailBallastEntrypoint.MOD_ID);
    private ClientLevel meshLevel;

    private static List<Geometry> curveGeometry(BezierConnection curve) {
        List<BallastGeometry.Section> sections = BallastGeometry.curveSections(curve);
        List<Geometry> result = new ArrayList<>(sections.size());
        BallastMesh.Phase phase = BallastMesh.Phase.at(Math.floorMod(curve.bePositions.getFirst().hashCode(),
            BallastTextureLayout.REPEAT_BLOCKS));
        for (BallastGeometry.Section section : sections) {
            BallastMesh.Phase next = phase.advance(section);
            result.add(new Geometry(section, new BallastMesh.Uvs(phase, next)));
            phase = next;
        }
        return result;
    }

    private List<BallastMesh.Quad> sectionMesh(ClientLevel level, BallastEntry entry, BallastGeometry.Section section,
                                               BallastMesh.Uvs uvs, boolean startCap, boolean endCap) {
        CachedMesh cached = meshes.get(entry);
        long now = level.getGameTime();
        boolean same = cached != null && cached.section().equals(section) && cached.uvs().equals(uvs)
            && cached.startCap() == startCap && cached.endCap() == endCap;
        if (same && now >= cached.checkedAt()) {
            long refreshInterval = cached.quads().isEmpty() || now < cached.freshUntil() ? 1 : 20;
            if (now - cached.checkedAt() < refreshInterval) return cached.quads();
        }

        BallastTerrain.FittedSection fitted = BallastTerrain.fitDetailed(level, section);
        Vec3 delta = section.end().center().subtract(section.start().center());
        List<BallastMesh.Quad> quads = new ArrayList<>(9);
        if (fitted != null && delta.lengthSqr() >= 1e-10) {
            var material = RegistryCompat.registryGet(BuiltInRegistries.BLOCK, entry.material());
            BiPredicate<Vec3, Vec3> solidEdge = (a, b) -> BallastTerrain.matchesMaterial(level, a, b, material);
            BallastMesh.build(quads, fitted, uvs, solidEdge);
            if (startCap) buildEndCap(quads, level, fitted, true, delta.scale(-1), solidEdge);
            if (endCap) buildEndCap(quads, level, fitted, false, delta, solidEdge);
        }
        List<BallastMesh.Quad> result = same && cached.quads().equals(quads) ? cached.quads() : List.copyOf(quads);
        meshes.put(entry, new CachedMesh(section, uvs, now, startCap, endCap, same ? cached.freshUntil() : now + 5, result));
        return result;
    }

    private static void buildEndCap(List<BallastMesh.Quad> quads, ClientLevel level, BallastTerrain.FittedSection fitted,
                                    boolean start, Vec3 direction, BiPredicate<Vec3, Vec3> solidEdge) {
        BallastGeometry.Frame frame = start ? fitted.section().start() : fitted.section().end();
        BallastTerrain.Toe leftSide = start ? fitted.left().startProfile(frame.vertex(0))
            : fitted.left().endProfile(frame.vertex(0));
        BallastTerrain.Toe rightSide = start ? fitted.right().startProfile(frame.vertex(3))
            : fitted.right().endProfile(frame.vertex(3));
        Vec3 outward = BallastGeometry.horizontalNormalize(direction);
        BallastMesh.cap(quads, frame, leftSide, rightSide,
            BallastTerrain.probeToe(level, frame.vertex(1), outward),
            BallastTerrain.probeToe(level, frame.vertex(2), outward), outward, solidEdge);
    }

    private List<Draw> mergedDraws(BallastTextures.Key material, List<Draw> source) {
        if (material.transition()) return source;
        Batch cached = batches.get(material);
        if (cached != null && cached.source().equals(source)) return cached.merged();
        Map<Integer, List<BallastMesh.Quad>> byLight = new HashMap<>();
        for (Draw draw : source)
            byLight.computeIfAbsent(draw.light(), ignored -> new ArrayList<>()).addAll(draw.quads());
        List<Draw> merged = new ArrayList<>(byLight.size());
        byLight.forEach((light, quads) -> merged.add(new Draw(QuadMerger.merge(quads), light)));
        List<Draw> result = List.copyOf(merged);
        batches.put(material, new Batch(List.copyOf(source), result));
        return result;
    }

    private void clearCaches() {
        meshes.clear();
        batches.clear();
    }

    @Override
    public void onDisconnect() {
        clearCaches();
        textures.clear(Minecraft.getInstance());
        buffers.close();
        meshLevel = null;
    }

    @Override
    public void onClientStopping() {
        onDisconnect();
    }

    @Override
    public void renderWorld(PoseStack stack, ClientLevel level, Player player, float tickDelta, Frustum frustum) {
        if (meshLevel != level) {
            clearCaches();
            meshLevel = level;
        }
        Minecraft mc = Minecraft.getInstance();
        long now = level.getGameTime();
        Vec3 camera = ClientCompat.cameraPosition(ClientCompat.mainCamera(mc));
        Map<BallastMesh.PointKey, Junction> connections = new HashMap<>();
        List<RenderSection> sectionsToDraw = collectSections(level, camera, mc.options.getEffectiveRenderDistance(), connections);
        Map<BallastTextures.Key, List<Draw>> materials = buildMaterialBatches(level, sectionsToDraw, connections);
        renderBatches(stack.last(), mc, materials, camera, frustum, now);
        textures.prune(mc, now);
    }

    private static List<RenderSection> collectSections(ClientLevel level, Vec3 camera, int radius,
                                                       Map<BallastMesh.PointKey, Junction> connections) {
        BlockPos cameraPos = BlockPos.containing(camera);
        int cx = cameraPos.getX() >> 4, cz = cameraPos.getZ() >> 4;
        Map<BezierConnection, List<Geometry>> curves = new HashMap<>();
        List<RenderSection> sectionsToDraw = new ArrayList<>();
        for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
                LevelChunk chunk = WorldCompat.getFullChunk(level, x, z);
                if (chunk == null) continue;
                for (BallastEntry entry : BallastStorage.clientEntries(chunk)) {
                    Geometry geometry = resolveGeometry(level, entry, curves);
                    if (geometry == null) continue;
                    BallastGeometry.Section section = geometry.section();
                    connections.computeIfAbsent(BallastMesh.PointKey.of(section.start().center()), ignored -> new Junction()).add(entry.material());
                    connections.computeIfAbsent(BallastMesh.PointKey.of(section.end().center()), ignored -> new Junction()).add(entry.material());
                    sectionsToDraw.add(new RenderSection(entry, geometry));
                }
            }
        }
        return sectionsToDraw;
    }

    private static Geometry resolveGeometry(ClientLevel level, BallastEntry entry, Map<BezierConnection, List<Geometry>> curves) {
        if (entry.straight()) {
            BallastGeometry.Section section = BallastGeometry.straight(level, entry.owner());
            return section == null ? null : new Geometry(section, BallastMesh.straightUvs(section));
        }
        BezierConnection curve = BallastGeometry.curve(level, entry);
        if (curve == null) return null;
        List<Geometry> geometry = curves.computeIfAbsent(curve, BallastRenderer::curveGeometry);
        return entry.segment() >= 0 && entry.segment() < geometry.size() ? geometry.get(entry.segment()) : null;
    }

    private Map<BallastTextures.Key, List<Draw>> buildMaterialBatches(ClientLevel level, List<RenderSection> sectionsToDraw,
                                                                      Map<BallastMesh.PointKey, Junction> connections) {
        Set<BallastEntry> visible = new HashSet<>();
        Map<BallastTextures.Key, List<Draw>> materials = new HashMap<>();
        for (RenderSection draw : sectionsToDraw) {
            BallastEntry entry = draw.entry();
            BallastGeometry.Section section = draw.geometry().section();
            visible.add(entry);
            Junction start = connections.get(BallastMesh.PointKey.of(section.start().center()));
            Junction end = connections.get(BallastMesh.PointKey.of(section.end().center()));
            List<BallastMesh.Quad> quads = sectionMesh(level, entry, section, draw.geometry().uvs(), start.count == 1, end.count == 1);
            if (quads.isEmpty()) continue;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(section.midpoint().add(0, .1, 0)));
            BallastTextures.Key plain = BallastTextures.Key.plain(entry.material());
            ResourceLocation startMaterial = start.neighbor(entry.material()), endMaterial = end.neighbor(entry.material());
            if (startMaterial == null && endMaterial == null) {
                materials.computeIfAbsent(plain, ignored -> new ArrayList<>()).add(new Draw(quads, light));
            } else {
                for (BallastMesh.Quad quad : quads) {
                    ResourceLocation qs = quad.startEdge() ? startMaterial : null;
                    ResourceLocation qe = quad.endEdge() ? endMaterial : null;
                    BallastTextures.Key key = quad.terminal() || (qs == null && qe == null) ? plain
                        : BallastTextures.Key.transition(entry.material(), qs, qe, quad);
                    materials.computeIfAbsent(key, ignored -> new ArrayList<>()).add(new Draw(List.of(quad), light));
                }
            }
        }
        meshes.keySet().retainAll(visible);
        batches.keySet().retainAll(materials.keySet());
        return materials;
    }

    private void renderBatches(PoseStack.Pose pose, Minecraft mc, Map<BallastTextures.Key, List<Draw>> materials,
                               Vec3 camera, Frustum frustum, long now) {
        boolean debug = ClientCompat.showDebugScreen(mc);
        List<BallastMesh.Quad> debugQuads = debug ? new ArrayList<>() : List.of();
        for (Map.Entry<BallastTextures.Key, List<Draw>> material : materials.entrySet()) {
            BallastTextures.Key key = material.getKey();
            RenderType type = textures.type(mc, key, now);
            VertexConsumer consumer = buffers.getBuffer(type);
            for (Draw draw : mergedDraws(key, material.getValue())) {
                for (BallastMesh.Quad quad : draw.quads()) {
                    AABB bounds = quadBounds(quad);
                    if (frustum != null && !frustum.isVisible(bounds)) continue;
                    float firstV = quad.startLeft().v();
                    texturedVertex(pose, consumer, quad.a(), quad.normal(), draw.light(), camera, key, firstV);
                    texturedVertex(pose, consumer, quad.b(), quad.normal(), draw.light(), camera, key, firstV);
                    texturedVertex(pose, consumer, quad.c(), quad.normal(), draw.light(), camera, key, firstV);
                    texturedVertex(pose, consumer, quad.d(), quad.normal(), draw.light(), camera, key, firstV);
                    if (debug && bounds.inflate(16).contains(camera)) debugQuads.add(quad);
                }
            }
            buffers.endBatch(type);
        }
        if (debug && !debugQuads.isEmpty()) {
            VertexConsumer lines = buffers.getBuffer(RenderType.lines());
            for (BallastMesh.Quad quad : debugQuads) debugQuad(pose, lines, quad, camera);
            buffers.endBatch(RenderType.lines());
        }
        buffers.endFrame();
    }

    private static AABB quadBounds(BallastMesh.Quad quad) {
        return new AABB(quad.a().point(), quad.b().point())
            .minmax(new AABB(quad.c().point(), quad.d().point()))
            .inflate(0.05);
    }

    private static void texturedVertex(PoseStack.Pose pose, VertexConsumer consumer, BallastMesh.Vertex vertex,
                                       Vec3 normal, int light, Vec3 camera, BallastTextures.Key key, float firstV) {
        Vec3 point = vertex.point().subtract(camera);
        VertexEmitter.lit(pose, consumer, (float) point.x, (float) point.y, (float) point.z,
            1f, 1f, 1f, 1f, key.u(vertex.u()), key.v(vertex.v(), firstV), light,
            (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static void debugQuad(PoseStack.Pose pose, VertexConsumer lines, BallastMesh.Quad quad, Vec3 camera) {
        Vec3 offset = quad.normal().scale(.003).subtract(camera);
        Vec3 a = quad.a().point().add(offset), b = quad.b().point().add(offset);
        Vec3 c = quad.c().point().add(offset), d = quad.d().point().add(offset);
        int red = quad.shoulder() ? 255 : 32;
        int green = quad.shoulder() ? 170 : 220;
        int blue = quad.shoulder() ? 32 : 255;
        line(pose, lines, a, b, red, green, blue);
        line(pose, lines, b, c, red, green, blue);
        line(pose, lines, c, d, red, green, blue);
        line(pose, lines, d, a, red, green, blue);
        if (!c.equals(d) && !a.equals(b) && !b.equals(c) && !d.equals(a))
            line(pose, lines, a, c, red, green, blue);
    }

    private static void line(PoseStack.Pose pose, VertexConsumer lines, Vec3 a, Vec3 b, int r, int g, int blue) {
        Vec3 direction = b.subtract(a).normalize();
        if (direction.lengthSqr() < 1e-6) return;
        VertexEmitter.line(pose, lines, (float) a.x, (float) a.y, (float) a.z, r, g, blue, 255,
            (float) direction.x, (float) direction.y, (float) direction.z);
        VertexEmitter.line(pose, lines, (float) b.x, (float) b.y, (float) b.z, r, g, blue, 255,
            (float) direction.x, (float) direction.y, (float) direction.z);
    }
}
