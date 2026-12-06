package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.item.AwakenedManuscriptItem;
import dev.ironsaddon.item.DeepCodexItem;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import io.redspace.ironsspellbooks.item.SpellBook;
import io.redspace.ironsspellbooks.registries.ComponentRegistry;
import io.redspace.ironsspellbooks.registries.UpgradeOrbTypeRegistry;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import java.util.List;
import dev.ironsaddon.registry.AddonItems;
import dev.ironsaddon.registry.AddonSpells;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.network.spells.LearnSpellPacket;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.world.InteractionHand;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class DeepItemsGameTests {

    @GameTest(template = TestSupport.FLOOR)
    public static void armorPieceStats(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        double toughness = p.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        double mana = p.getAttributeValue(AttributeRegistry.MAX_MANA);
        double power = p.getAttributeValue(AttributeRegistry.ELDRITCH_SPELL_POWER);
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(AddonItems.DEEPBOUND_ROBE.get()));
        TestSupport.tick(p, 1);
        helper.assertValueEqual(p.getAttributeValue(Attributes.ARMOR_TOUGHNESS) - toughness, 5.0, "toughness (material 3 + 2)");
        helper.assertValueEqual(p.getAttributeValue(AttributeRegistry.MAX_MANA) - mana, 150.0, "mana");
        helper.assertTrue(Math.abs(p.getAttributeValue(AttributeRegistry.ELDRITCH_SPELL_POWER) - power - 0.05) < 1e-6, "power");
        helper.succeed();
    }

    private static int count(ServerPlayer p, net.minecraft.world.item.Item item) {
        return p.getInventory().countItem(item);
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void syphonCatchesSonicBoom(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(AddonItems.SCULK_SYPHON.get()));
        Warden warden = helper.spawnWithNoFreeWill(EntityType.WARDEN, 2, 2, 2);
        helper.assertTrue(TestSupport.hurt(p, p.damageSources().sonicBoom(warden), 1f), "the boom lands");
        helper.assertValueEqual(count(p, AddonItems.CONDENSED_ECHO.get()), 1, "echo");
        helper.assertTrue(p.getOffhandItem().is(AddonItems.SCULK_SYPHON.get()), "syphon kept");
        TestSupport.hurt(p, p.damageSources().sonicBoom(warden), 1f);
        helper.assertValueEqual(count(p, AddonItems.CONDENSED_ECHO.get()), 2, "one echo per hit");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void syphonNeedsOffhand(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        Warden warden = helper.spawnWithNoFreeWill(EntityType.WARDEN, 2, 2, 2);
        p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(AddonItems.SCULK_SYPHON.get()));
        TestSupport.hurt(p, p.damageSources().sonicBoom(warden), 1f);
        helper.assertValueEqual(count(p, AddonItems.CONDENSED_ECHO.get()), 0, "main hand does not catch");

        p.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(AddonItems.SCULK_SYPHON.get()));
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
        TestSupport.hurt(p, p.damageSources().sonicBoom(zombie), 1f);
        helper.assertValueEqual(count(p, AddonItems.CONDENSED_ECHO.get()), 0, "only a Warden's boom");
        TestSupport.hurt(p, p.damageSources().mobAttack(warden), 1f);
        helper.assertValueEqual(count(p, AddonItems.CONDENSED_ECHO.get()), 0, "only the boom");
        helper.succeed();
    }

    private static boolean learned(ServerPlayer p) {
        return MagicData.getPlayerMagicData(p).getSyncedData().isSpellLearned(AddonSpells.HOLLOW_VESSEL.get());
    }

    /** Learning now goes through the choice screen's payload (ManuscriptGameTests); server-side use() teaches nothing. */
    @GameTest(template = TestSupport.FLOOR)
    public static void awakenedManuscriptServerUseLearnsNothing(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AddonItems.AWAKENED_MANUSCRIPT.get(), 2));
        var result = p.getMainHandItem().use(helper.getLevel(), p, InteractionHand.MAIN_HAND);
        helper.assertTrue(result.getResult().consumesAction(), "used");
        helper.assertFalse(learned(p), "not learned");
        helper.assertValueEqual(p.getMainHandItem().getCount(), 2, "nothing consumed");
        helper.succeed();
    }

    /** A modified client asking Iron's Eldritch Manuscript for an addon spell is refused; Iron's own spells still work. */
    @GameTest(template = TestSupport.FLOOR)
    public static void eldritchManuscriptRefusesAddonSpells(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ItemRegistry.ELDRITCH_PAGE.get(), 2));
        LearnSpellPacket.handle(new LearnSpellPacket(InteractionHand.MAIN_HAND, AddonSpells.HOLLOW_VESSEL.getId().toString()), TestSupport.context(p));
        helper.assertFalse(learned(p), "addon spell refused");
        helper.assertValueEqual(p.getMainHandItem().getCount(), 2, "no page consumed");

        AbstractSpell iron = SpellRegistry.getEnabledSpells().stream()
                .filter(spell -> spell.getSchoolType() == SchoolRegistry.ELDRITCH.get() && !AwakenedManuscriptItem.isAddonSpell(spell))
                .findFirst().orElseThrow();
        LearnSpellPacket.handle(new LearnSpellPacket(InteractionHand.MAIN_HAND, iron.getSpellId()), TestSupport.context(p));
        helper.assertTrue(MagicData.getPlayerMagicData(p).getSyncedData().isSpellLearned(iron), "Iron's spell still learnable");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void codexUpgradeKeepsSpells(GameTestHelper helper) {
        TestSupport.ensureIronsSpellConfig(helper);
        ItemStack book = new ItemStack(ItemRegistry.NETHERITE_SPELL_BOOK.get());
        ((SpellBook) book.getItem()).initializeSpellContainer(book);
        ISpellContainerMutable spells = ISpellContainer.get(book).mutableCopy();
        spells.addSpell(SpellRegistry.FIREBALL_SPELL.get(), 3, false);
        ISpellContainer.set(book, spells.toImmutable());

        ItemStack w = new ItemStack(AddonItems.DEEPBOUND_WEAVE.get()), e = new ItemStack(AddonItems.CONDENSED_ECHO.get()),
                d = new ItemStack(AddonItems.DEEPBONE_INGOT.get()), f = new ItemStack(Items.DISC_FRAGMENT_5);
        CraftingInput input = CraftingInput.of(3, 3, List.of(w, e, w, d, book, d, w, f, w));
        var level = helper.getLevel();
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        ItemStack result = recipe.value().assemble(input, level.registryAccess());
        helper.assertTrue(result.is(AddonItems.DEEP_CODEX.get()), "result is the codex, got " + result);
        ISpellContainer copied = ISpellContainer.get(result);
        helper.assertValueEqual(copied.getMaxSpellCount(), 12, "slots");
        int index = copied.getIndexForSpell(SpellRegistry.FIREBALL_SPELL.get());
        helper.assertTrue(index >= 0, "fireball kept");
        helper.assertValueEqual(copied.getSpellAtIndex(index).getLevel(), 3, "fireball level");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void codexStats(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        double mana = p.getAttributeValue(AttributeRegistry.MAX_MANA);
        double cdr = p.getAttributeValue(AttributeRegistry.COOLDOWN_REDUCTION);
        double power = p.getAttributeValue(AttributeRegistry.ELDRITCH_SPELL_POWER);
        TestSupport.equipCurio(p, "spellbook", new ItemStack(AddonItems.DEEP_CODEX.get()));
        TestSupport.tick(p, 1);
        helper.assertTrue(Math.abs(p.getAttributeValue(AttributeRegistry.MAX_MANA) - mana - 200) < 1e-6, "mana");
        helper.assertTrue(Math.abs(p.getAttributeValue(AttributeRegistry.COOLDOWN_REDUCTION) - cdr - 0.20) < 1e-6, "cdr");
        helper.assertTrue(Math.abs(p.getAttributeValue(AttributeRegistry.ELDRITCH_SPELL_POWER) - power - 0.10) < 1e-6, "power");
        helper.assertValueEqual(AddonItems.DEEP_CODEX.get().getMaxSpellSlots(), 12, "slots");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void corruptedOrbType(GameTestHelper helper) {
        var type = UpgradeOrbTypeRegistry.upgradeTypeRegistry(helper.getLevel().registryAccess()).get(AddonItems.ELDRITCH_POWER_ORB);
        helper.assertTrue(type != null, "orb type loaded");
        helper.assertTrue(type.attribute().is(AttributeRegistry.ELDRITCH_SPELL_POWER.getKey()), "attribute");
        helper.assertValueEqual(type.amount(), 0.05, "amount");
        helper.assertTrue(new ItemStack(AddonItems.CORRUPTED_UPGRADE_ORB.get()).get(ComponentRegistry.UPGRADE_ORB_TYPE.get()) == AddonItems.ELDRITCH_POWER_ORB, "item carries the type");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void amuletPreventsInterruption(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        var spell = io.redspace.ironsspellbooks.api.registry.SpellRegistry.getEnabledSpells().stream()
                .filter(s -> s.getCastType() == io.redspace.ironsspellbooks.api.spells.CastType.LONG).findFirst().orElseThrow();
        helper.assertTrue(spell.canBeInterrupted(p), "setup: " + spell.getSpellId() + " interruptible without the amulet");
        TestSupport.equipCurio(p, "necklace", new ItemStack(AddonItems.ECHO_AMULET.get()));
        helper.assertFalse(spell.canBeInterrupted(p), "amulet grants concentration");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void amuletSilencesSteps(GameTestHelper helper) {
        ServerPlayer wearer = TestSupport.fakePlayer(helper);
        TestSupport.equipCurio(wearer, "necklace", new ItemStack(AddonItems.ECHO_AMULET.get()));
        ServerPlayer other = TestSupport.fakePlayer(helper);
        for (var type : java.util.List.of(net.minecraft.world.level.gameevent.GameEvent.STEP, net.minecraft.world.level.gameevent.GameEvent.HIT_GROUND,
                net.minecraft.world.level.gameevent.GameEvent.SWIM, net.minecraft.world.level.gameevent.GameEvent.SPLASH)) {
            helper.assertTrue(postGameEvent(wearer, type).isCanceled(), "wearer silent: " + type.getRegisteredName());
            helper.assertFalse(postGameEvent(other, type).isCanceled(), "others audible: " + type.getRegisteredName());
        }
        helper.assertFalse(postGameEvent(wearer, net.minecraft.world.level.gameevent.GameEvent.BLOCK_PLACE).isCanceled(), "only movement is silenced");
        helper.succeed();
    }

    private static net.neoforged.neoforge.event.VanillaGameEvent postGameEvent(ServerPlayer cause, net.minecraft.core.Holder<net.minecraft.world.level.gameevent.GameEvent> type) {
        return net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.VanillaGameEvent(
                cause.level(), type, cause.position(), net.minecraft.world.level.gameevent.GameEvent.Context.of(cause)));
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void amuletTurnsDarknessIntoEchoVision(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        TestSupport.equipCurio(p, "necklace", new ItemStack(AddonItems.ECHO_AMULET.get()));
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 200));
        TestSupport.tick(p, 10);
        helper.assertFalse(p.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS), "darkness removed");
        helper.assertTrue(p.hasEffect(io.redspace.ironsspellbooks.registries.MobEffectRegistry.PLANAR_SIGHT), "echo vision granted");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void deepboundArmorRecipes(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        for (String piece : java.util.List.of("deepbound_mask", "deepbound_robe", "deepbound_leggings", "deepbound_boots")) {
            var holder = recipes.byKey(IronsAddon.id(piece)).orElse(null);
            helper.assertTrue(holder != null, "recipe for " + piece);
            var result = holder.value().getResultItem(helper.getLevel().registryAccess());
            helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(result.getItem()).equals(IronsAddon.id(piece)), "result " + piece);
            var ingredients = holder.value().getIngredients();
            helper.assertTrue(ingredients.stream().anyMatch(i -> i.test(new ItemStack(AddonItems.DEEPBOUND_WEAVE.get())))
                    && ingredients.stream().anyMatch(i -> i.test(new ItemStack(AddonItems.DEEPBONE_INGOT.get()))), piece + " uses Weave and Deepbone");
        }
        var mask = recipes.byKey(IronsAddon.id("deepbound_mask")).orElseThrow().value().getIngredients();
        helper.assertTrue(mask.stream().anyMatch(i -> i.test(new ItemStack(io.redspace.ironsspellbooks.registries.ItemRegistry.DEAD_KING_PHYLACTERY_SHARD.get()))), "mask takes a phylactery shard");
        helper.succeed();
    }
}
