package net.rasanovum.createrailballast;

import com.simibubi.create.AllTags.AllItemTags;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class ManualBackfill {
    private ManualBackfill() {}

    public static void placeTrack(Level level, Player player, BlockPos pos) {
        BallastPlacement placement = begin(level, player);
        if (placement == null) return;
        placement.placeStraight(pos, null);
        placement.finish();
    }

    public static void placeConnection(Level level, Player player, BlockPos pos1, Vec3 axis1, int extent1,
                                       BlockPos pos2, Vec3 axis2, int extent2, BezierConnection curve) {
        BallastPlacement placement = begin(level, player);
        if (placement == null) return;
        placement.placeStraight(pos1, axis1);
        placement.placeStraight(pos2, axis2);
        int endpoint = curve != null ? 1 : 0;
        placeExtension(placement, pos1, axis1, extent1 + endpoint);
        placeExtension(placement, pos2, axis2, extent2 + endpoint);
        if (curve != null) {
            BezierConnection installed = BallastGeometry.connection(level, curve.bePositions.getFirst(), curve.bePositions.getSecond());
            if (installed != null) placement.placeCurve(installed, 0, 1);
        }
        placement.finish();
    }

    private static BallastPlacement begin(Level level, Player player) {
        ItemStack offhand = player.getOffhandItem();
        if (level.isClientSide || offhand.isEmpty() || !(offhand.getItem() instanceof BlockItem item)
            || AllItemTags.INVALID_FOR_TRACK_PAVING.matches(offhand)) return null;
        return BallastPlacement.create(level, item.getBlock().defaultBlockState(), () -> consume(player, item));
    }

    private static void placeExtension(BallastPlacement placement, BlockPos start, Vec3 axis, int extent) {
        for (int i = 1; i < extent; i++)
            placement.placeStraight(start.offset(BlockPos.containing(axis.scale(i))), axis);
    }

    private static boolean consume(Player player, Item item) {
        if (player.isCreative()) return true;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item) && !stack.isEmpty()) {
                stack.shrink(1);
                player.getInventory().setChanged();
                return true;
            }
        }
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.is(item) || offhand.isEmpty()) return false;
        offhand.shrink(1);
        player.getInventory().setChanged();
        return true;
    }
}
