package dev.echoofthedeep.gametest;

import dev.echoofthedeep.EchoOfTheDeep;
import dev.echoofthedeep.registry.AddonItems;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The mod is one item: the Echo of the Deep talisman. */
@GameTestHolder(EchoOfTheDeep.MODID)
@PrefixGameTestTemplate(false)
public class TalismanGameTests {

    @GameTest(template = TestSupport.FLOOR)
    public static void onlyTalismanRegistered(GameTestHelper helper) {
        var items = AddonItems.ITEMS.getEntries().stream().map(e -> e.getId().toString()).toList();
        helper.assertTrue(items.equals(java.util.List.of("echo_of_the_deep:echo_of_the_deep")), "items " + items);
        var spells = SpellRegistry.REGISTRY.keySet().stream().filter(id -> id.getNamespace().equals(EchoOfTheDeep.MODID)).toList();
        helper.assertTrue(spells.isEmpty(), "spells " + spells);
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void talismanRecipe(GameTestHelper helper) {
        var recipe = helper.getLevel().getRecipeManager().byKey(EchoOfTheDeep.id("echo_of_the_deep")).orElseThrow().value();
        helper.assertTrue(recipe.getResultItem(helper.getLevel().registryAccess()).is(AddonItems.ECHO_AMULET.get()), "result is the talisman");
        java.util.Map<String, Integer> expected = new java.util.HashMap<>(java.util.Map.of(
                "irons_spellbooks:concentration_amulet", 1, "irons_spellbooks:eldritch_manuscript", 2,
                "minecraft:nether_star", 1, "irons_spellbooks:mithril_ingot", 2,
                "irons_spellbooks:dragonskin", 2, "minecraft:echo_shard", 1));
        java.util.Map<String, Integer> actual = new java.util.HashMap<>();
        for (var ingredient : recipe.getIngredients()) {
            var items = ingredient.getItems();
            helper.assertTrue(items.length == 1, "one item per ingredient: " + java.util.Arrays.toString(items));
            actual.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(items[0].getItem()).toString(), 1, Integer::sum);
        }
        helper.assertTrue(actual.equals(expected), "ingredients " + actual);
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void talismanInIronsEquipmentTab(GameTestHelper helper) {
        var level = helper.getLevel();
        net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess());
        var tab = io.redspace.ironsspellbooks.registries.CreativeTabRegistry.EQUIPMENT_TAB.get();
        helper.assertTrue(tab.getDisplayItems().stream().anyMatch(stack -> stack.is(AddonItems.ECHO_AMULET.get())),
                "the talisman is in Iron's Spellbooks Equipment");
        helper.succeed();
    }
}
