package dev.ironsaddon.ritual;

import com.mojang.serialization.MapCodec;
import dev.ironsaddon.registry.AddonRecipes;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

/** A shaped recipe whose result keeps the spells of the spell book in the grid (the Codex of the Deep upgrade). */
public class CodexUpgradeRecipe extends ShapedRecipe {
    public CodexUpgradeRecipe(ShapedRecipe base) {
        super(base.getGroup(), base.category(), base.pattern, base.getResultItem(null), base.showNotification());
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack result = super.assemble(input, registries);
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (ISpellContainer.isSpellContainer(stack)) {
                ISpellContainerMutable spells = ISpellContainer.get(stack).mutableCopy();
                spells.setMaxSpellCount(Math.max(spells.getMaxSpellCount(), maxSlots(result)));
                ISpellContainer.set(result, spells.toImmutable());
                break;
            }
        }
        return result;
    }

    private static int maxSlots(ItemStack result) {
        return result.getItem() instanceof io.redspace.ironsspellbooks.item.SpellBook book ? book.getMaxSpellSlots() : 0;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return AddonRecipes.CODEX_UPGRADE_SERIALIZER.get();
    }

    public static final class Serializer implements RecipeSerializer<CodexUpgradeRecipe> {
        private static final MapCodec<CodexUpgradeRecipe> CODEC = ShapedRecipe.Serializer.CODEC.xmap(CodexUpgradeRecipe::new, recipe -> recipe);
        private static final StreamCodec<RegistryFriendlyByteBuf, CodexUpgradeRecipe> STREAM_CODEC =
                ShapedRecipe.Serializer.STREAM_CODEC.map(CodexUpgradeRecipe::new, recipe -> recipe);

        @Override
        public MapCodec<CodexUpgradeRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, CodexUpgradeRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
