package dev.ironsaddon.ritual;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.ironsaddon.registry.AddonAttachments;
import dev.ironsaddon.registry.AddonRecipes;
import io.redspace.ironsspellbooks.block.pedestal.PedestalTile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Drives pedestal rituals: XP from mobs a player kills within {@link #RANGE} blocks of a ritual's centre is swallowed by
 * the sculk catalyst and counted towards the matching {@link RitualRecipe}. Touching any of the ritual's pedestals,
 * or a different set of items, starts the count over.
 */
public final class RitualHandler {
    public static final int RANGE = 8;
    /** Side pedestals stand this far from the centre along x and z. */
    public static final int SIDE_DISTANCE = 2;

    /** Progress kept on the centre pedestal. */
    public record Progress(ResourceLocation recipe, int xp) {
        public static final Progress NONE = new Progress(ResourceLocation.withDefaultNamespace("none"), 0);
        public static final Codec<Progress> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("recipe").forGetter(Progress::recipe),
                Codec.INT.fieldOf("xp").forGetter(Progress::xp)
        ).apply(i, Progress::new));
    }

    private RitualHandler() {
    }

    public static List<BlockPos> sides(BlockPos center) {
        List<BlockPos> sides = new ArrayList<>(RitualRecipe.SIDES);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            sides.add(center.relative(direction, SIDE_DISTANCE));
        }
        return sides;
    }

    public static boolean isRitualCenter(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PedestalTile
                && level.getBlockState(pos.below()).is(Blocks.SCULK_CATALYST)
                && sides(pos).stream().allMatch(side -> level.getBlockEntity(side) instanceof PedestalTile);
    }

    /** The nearest ritual centre within {@link #RANGE} blocks of {@code around}. */
    public static Optional<BlockPos> findRitual(ServerLevel level, BlockPos around) {
        return BlockPos.betweenClosedStream(around.offset(-RANGE, -RANGE, -RANGE), around.offset(RANGE, RANGE, RANGE))
                .filter(pos -> isRitualCenter(level, pos))
                .map(BlockPos::immutable)
                .min(Comparator.comparingDouble(pos -> pos.distSqr(around)));
    }

    public static RitualRecipe.Input input(ServerLevel level, BlockPos center) {
        return new RitualRecipe.Input(held(level, center), sides(center).stream().map(pos -> held(level, pos)).toList());
    }

    private static ItemStack held(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PedestalTile tile ? tile.getHeldItem() : ItemStack.EMPTY;
    }

    public static void onExperienceDrop(LivingExperienceDropEvent event) {
        if (event.getAttackingPlayer() == null || event.getDroppedExperience() <= 0
                || !(event.getEntity().level() instanceof ServerLevel level)) {
            return;
        }
        findRitual(level, event.getEntity().blockPosition()).ifPresent(center -> {
            Optional<RecipeHolder<RitualRecipe>> recipe = level.getRecipeManager()
                    .getRecipeFor(AddonRecipes.RITUAL.get(), input(level, center), level);
            if (recipe.isEmpty()) {
                return;
            }
            PedestalTile tile = (PedestalTile) level.getBlockEntity(center);
            Progress progress = tile.getData(AddonAttachments.RITUAL_PROGRESS);
            int xp = (progress.recipe().equals(recipe.get().id()) ? progress.xp() : 0) + event.getDroppedExperience();
            event.setDroppedExperience(0);
            level.sendParticles(ParticleTypes.SCULK_SOUL, center.getX() + 0.5, center.getY() + 1.2, center.getZ() + 0.5, 4, 0.2, 0.2, 0.2, 0.02);
            if (xp >= recipe.get().value().experience()) {
                complete(level, center, recipe.get().value());
            } else {
                tile.setData(AddonAttachments.RITUAL_PROGRESS, new Progress(recipe.get().id(), xp));
                tile.setChanged();
            }
        });
    }

    private static void complete(ServerLevel level, BlockPos center, RitualRecipe recipe) {
        ItemStack result = recipe.assemble(input(level, center), level.registryAccess());
        for (BlockPos side : sides(center)) {
            setHeld(level, side, ItemStack.EMPTY);
        }
        setHeld(level, center, result);
        level.getBlockEntity(center).removeData(AddonAttachments.RITUAL_PROGRESS);
        level.sendParticles(ParticleTypes.SCULK_SOUL, center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5, 20, 0.3, 0.6, 0.3, 0.05);
        level.playSound(null, center, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 2f, 0.7f);
    }

    private static void setHeld(ServerLevel level, BlockPos pos, ItemStack stack) {
        if (level.getBlockEntity(pos) instanceof PedestalTile tile) {
            tile.setHeldItem(stack);
            level.sendBlockUpdated(pos, tile.getBlockState(), tile.getBlockState(), 3);
        }
    }

    /** Any hand on one of the ritual's pedestals breaks the count. */
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(level.getBlockEntity(event.getPos()) instanceof PedestalTile)) {
            return;
        }
        resetAround(level, event.getPos());
    }

    public static void resetAround(ServerLevel level, BlockPos pedestal) {
        List<BlockPos> centers = new ArrayList<>(sides(pedestal));
        centers.add(pedestal);
        for (BlockPos center : centers) {
            if (isRitualCenter(level, center)) {
                level.getBlockEntity(center).removeData(AddonAttachments.RITUAL_PROGRESS);
            }
        }
    }
}
