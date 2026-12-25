package net.rasanovum.createrailballast;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.rasanovum.rosetta.attachment.ChunkAttachmentKey;
import net.rasanovum.rosetta.attachment.RosettaAttachments;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

public final class BallastStorage {
    private static final ChunkAttachmentKey<List<BallastEntry>> BALLAST =
        RosettaAttachments.chunk(RailBallastEntrypoint.MOD_ID)
            .persistent("ballast", List::of, BallastEntry.CODEC.listOf()).synced();

    private BallastStorage() {}

    public static void initialize() {}

    public static List<BallastEntry> clientEntries(LevelChunk chunk) {
        return BALLAST.findClient(chunk).orElse(List.of());
    }

    public static void placeAll(Level level, List<BallastEntry> entries, BooleanSupplier consume) {
        Map<LevelChunk, List<BallastEntry>> changed = new HashMap<>();
        for (BallastEntry entry : entries) {
            if (!level.hasChunkAt(entry.owner())) continue;
            LevelChunk chunk = level.getChunkAt(entry.owner());
            List<BallastEntry> staged = changed.get(chunk);
            List<BallastEntry> current = staged != null ? staged : BALLAST.find(chunk).orElse(List.of());
            if (current.stream().anyMatch(entry::sameSection)) continue;
            if (!consume.getAsBoolean()) break;
            changed.computeIfAbsent(chunk, key -> new ArrayList<>(current)).add(entry);
        }
        changed.forEach((chunk, values) -> BALLAST.set(chunk, List.copyOf(values)));
    }

    public static void removeTrack(Level level, BlockPos owner) {
        remove(level, owner, entry -> true);
    }

    public static void removeStraight(Level level, BlockPos owner) {
        remove(level, owner, BallastEntry::straight);
    }

    public static void removeCurve(Level level, BlockPos first, BlockPos second) {
        remove(level, first, entry -> !entry.straight() && entry.target().equals(second));
        remove(level, second, entry -> !entry.straight() && entry.target().equals(first));
    }

    private static void remove(Level level, BlockPos owner, Predicate<BallastEntry> matchSection) {
        if (level.isClientSide || !level.hasChunkAt(owner)) return;
        LevelChunk chunk = level.getChunkAt(owner);
        List<BallastEntry> current = BALLAST.find(chunk).orElse(List.of());
        List<BallastEntry> updated = current.stream()
            .filter(entry -> !entry.owner().equals(owner) || !matchSection.test(entry))
            .toList();
        if (updated.size() == current.size()) return;
        if (updated.isEmpty()) BALLAST.remove(chunk);
        else BALLAST.set(chunk, updated);
    }
}
