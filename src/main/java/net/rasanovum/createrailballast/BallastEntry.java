package net.rasanovum.createrailballast;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

public record BallastEntry(BlockPos owner, BlockPos target, int segment, ResourceLocation material) {
    public static final Codec<BallastEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        BlockPos.CODEC.fieldOf("owner").forGetter(BallastEntry::owner),
        BlockPos.CODEC.fieldOf("target").forGetter(BallastEntry::target),
        Codec.INT.fieldOf("segment").forGetter(BallastEntry::segment),
        ResourceLocation.CODEC.fieldOf("material").forGetter(BallastEntry::material)
    ).apply(instance, BallastEntry::new));

    public boolean straight() { return segment == -1; }

    public boolean sameSection(BallastEntry other) {
        return owner.equals(other.owner) && target.equals(other.target) && segment == other.segment;
    }
}
