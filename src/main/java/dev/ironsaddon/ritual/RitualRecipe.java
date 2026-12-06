package dev.ironsaddon.ritual;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.ironsaddon.registry.AddonRecipes;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A pedestal ritual: an item on the centre pedestal (standing on a sculk catalyst), four items on the side pedestals
 * in any order, and {@code experience} points of kill XP fed to the catalyst.
 */
public record RitualRecipe(Ingredient center, List<Ingredient> sides, ItemStack result, int experience) implements Recipe<RitualRecipe.Input> {
    public static final int SIDES = 4;

    public static final MapCodec<RitualRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Ingredient.CODEC_NONEMPTY.fieldOf("center").forGetter(RitualRecipe::center),
            Ingredient.CODEC_NONEMPTY.listOf(SIDES, SIDES).fieldOf("sides").forGetter(RitualRecipe::sides),
            ItemStack.STRICT_CODEC.fieldOf("result").forGetter(RitualRecipe::result),
            Codec.INT.optionalFieldOf("experience", 150).forGetter(RitualRecipe::experience)
    ).apply(i, RitualRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, RitualRecipe> STREAM_CODEC = StreamCodec.composite(
            Ingredient.CONTENTS_STREAM_CODEC, RitualRecipe::center,
            Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list(SIDES)), RitualRecipe::sides,
            ItemStack.STREAM_CODEC, RitualRecipe::result,
            ByteBufCodecs.VAR_INT, RitualRecipe::experience,
            RitualRecipe::new);

    /** Slot 0 is the centre, slots 1-4 the sides. */
    public record Input(ItemStack center, List<ItemStack> sides) implements RecipeInput {
        @Override
        public ItemStack getItem(int index) {
            return index == 0 ? center : sides.get(index - 1);
        }

        @Override
        public int size() {
            return 1 + sides.size();
        }
    }

    @Override
    public boolean matches(Input input, Level level) {
        return input.sides().size() == SIDES && center.test(input.center()) && assign(input.sides(), 0, new boolean[SIDES]);
    }

    /** Each side ingredient takes a different side item, in any order. */
    private boolean assign(List<ItemStack> items, int ingredient, boolean[] used) {
        if (ingredient == SIDES) {
            return true;
        }
        for (int i = 0; i < SIDES; i++) {
            if (!used[i] && sides.get(ingredient).test(items.get(i))) {
                used[i] = true;
                if (assign(items, ingredient + 1, used)) {
                    return true;
                }
                used[i] = false;
            }
        }
        return false;
    }

    @Override
    public ItemStack assemble(Input input, HolderLookup.Provider registries) {
        return result.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return false;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return result;
    }

    @Override
    public boolean isSpecial() {
        return true; // keeps it out of the recipe book
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return AddonRecipes.RITUAL_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return AddonRecipes.RITUAL.get();
    }

    public static final class Serializer implements RecipeSerializer<RitualRecipe> {
        @Override
        public MapCodec<RitualRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, RitualRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
