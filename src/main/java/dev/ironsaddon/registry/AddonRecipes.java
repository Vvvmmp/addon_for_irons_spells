package dev.ironsaddon.registry;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.ritual.CodexUpgradeRecipe;
import dev.ironsaddon.ritual.RitualRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class AddonRecipes {
    public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, IronsAddon.MODID);
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, IronsAddon.MODID);

    public static final DeferredHolder<RecipeType<?>, RecipeType<RitualRecipe>> RITUAL = RECIPE_TYPES.register("ritual",
            () -> RecipeType.simple(IronsAddon.id("ritual")));
    public static final DeferredHolder<RecipeSerializer<?>, RitualRecipe.Serializer> RITUAL_SERIALIZER = RECIPE_SERIALIZERS.register("ritual",
            RitualRecipe.Serializer::new);
    public static final DeferredHolder<RecipeSerializer<?>, CodexUpgradeRecipe.Serializer> CODEX_UPGRADE_SERIALIZER = RECIPE_SERIALIZERS.register("codex_upgrade",
            CodexUpgradeRecipe.Serializer::new);

    private AddonRecipes() {
    }
}
