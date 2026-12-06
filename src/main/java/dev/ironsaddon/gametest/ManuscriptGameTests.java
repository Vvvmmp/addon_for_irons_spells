package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.item.AwakenedManuscriptItem;
import dev.ironsaddon.network.LearnAddonSpellPayload;
import dev.ironsaddon.registry.AddonItems;
import dev.ironsaddon.registry.AddonSpells;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class ManuscriptGameTests {
    private static ResourceLocation hollowVessel() {
        return AddonSpells.HOLLOW_VESSEL.get().getSpellResource();
    }

    private static boolean learned(ServerPlayer p) {
        return MagicData.getPlayerMagicData(p).getSyncedData().isSpellLearned(AddonSpells.HOLLOW_VESSEL.get());
    }

    private static ItemStack giveManuscript(ServerPlayer p) {
        ItemStack stack = new ItemStack(AddonItems.AWAKENED_MANUSCRIPT.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack;
    }

    private static void send(ServerPlayer p, ResourceLocation spell) {
        LearnAddonSpellPayload.handle(new LearnAddonSpellPayload(spell, InteractionHand.MAIN_HAND), TestSupport.context(p));
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void learnsChosenSpell(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        ItemStack stack = giveManuscript(p);
        send(p, hollowVessel());
        helper.assertTrue(learned(p), "spell learned");
        helper.assertValueEqual(stack.getCount(), 0, "manuscript consumed");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void refusesLearnedSpell(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        MagicData.getPlayerMagicData(p).getSyncedData().learnSpell(AddonSpells.HOLLOW_VESSEL.get());
        ItemStack stack = giveManuscript(p);
        send(p, hollowVessel());
        helper.assertValueEqual(stack.getCount(), 1, "stack unchanged");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void refusesNonAddonSpell(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        ItemStack stack = giveManuscript(p);
        var fireball = SpellRegistry.FIREBALL_SPELL.get();
        boolean before = MagicData.getPlayerMagicData(p).getSyncedData().isSpellLearned(fireball);
        send(p, fireball.getSpellResource());
        helper.assertValueEqual(MagicData.getPlayerMagicData(p).getSyncedData().isSpellLearned(fireball), before, "learned state unchanged");
        helper.assertValueEqual(stack.getCount(), 1, "stack unchanged");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void refusesWithoutManuscript(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        send(p, hollowVessel());
        helper.assertFalse(learned(p), "not learned");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void learnableListsOnlyUnlearned(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        helper.assertTrue(AwakenedManuscriptItem.learnable(p).contains(AddonSpells.HOLLOW_VESSEL.get()), "listed before");
        MagicData.getPlayerMagicData(p).getSyncedData().learnSpell(AddonSpells.HOLLOW_VESSEL.get());
        helper.assertFalse(AwakenedManuscriptItem.learnable(p).contains(AddonSpells.HOLLOW_VESSEL.get()), "not listed after");
        helper.succeed();
    }
}
