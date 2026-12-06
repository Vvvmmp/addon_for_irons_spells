package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.registry.AddonSpells;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.network.spells.LearnSpellPacket;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class EldritchTreeGameTests {
    @GameTest(template = TestSupport.FLOOR)
    public static void learnsAddonSpellThroughIronsPacket(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ItemRegistry.ELDRITCH_PAGE.get()));
        LearnSpellPacket.handle(new LearnSpellPacket(InteractionHand.MAIN_HAND, AddonSpells.UMBRAL_SIPHON.getId().toString()), TestSupport.context(p));
        helper.assertTrue(MagicData.getPlayerMagicData(p).getSyncedData().isSpellLearned(AddonSpells.UMBRAL_SIPHON.get()), "addon spell learned");
        helper.succeed();
    }
}
