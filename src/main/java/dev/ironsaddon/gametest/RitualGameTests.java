package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.registry.AddonItems;
import io.redspace.ironsspellbooks.block.pedestal.PedestalTile;
import io.redspace.ironsspellbooks.registries.BlockRegistry;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class RitualGameTests {
    /** Relative position of the centre pedestal; the catalyst is below it, the sides 2 blocks away along x and z. */
    private static final BlockPos CENTER = new BlockPos(2, 2, 2);
    private static final BlockPos[] SIDES = {CENTER.north(2), CENTER.south(2), CENTER.west(2), CENTER.east(2)};

    private static void buildRitual(GameTestHelper helper, Item center, Item... sides) {
        helper.setBlock(CENTER.below(), Blocks.SCULK_CATALYST);
        place(helper, CENTER, center);
        for (int i = 0; i < SIDES.length; i++) {
            place(helper, SIDES[i], sides[i]);
        }
    }

    private static void place(GameTestHelper helper, BlockPos pos, Item item) {
        helper.setBlock(pos, BlockRegistry.PEDESTAL_BLOCK.get());
        pedestal(helper, pos).setHeldItem(new ItemStack(item));
    }

    private static PedestalTile pedestal(GameTestHelper helper, BlockPos pos) {
        return (PedestalTile) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
    }

    /** A mob dying next to the ritual and dropping {@code xp}. */
    private static int kill(GameTestHelper helper, Player attacker, int xp) {
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, CENTER.offset(1, 0, 1));
        var event = new LivingExperienceDropEvent(zombie, attacker, xp);
        NeoForge.EVENT_BUS.post(event);
        zombie.discard();
        return event.getDroppedExperience();
    }

    private static void deepbone(GameTestHelper helper) {
        buildRitual(helper, Items.NETHERITE_INGOT, Items.BONE_BLOCK, Items.ECHO_SHARD, Items.BONE_BLOCK, Items.ECHO_SHARD);
    }

    private static void assertCenter(GameTestHelper helper, Item item, String message) {
        helper.assertTrue(pedestal(helper, CENTER).getHeldItem().is(item), message + ", centre holds " + pedestal(helper, CENTER).getHeldItem());
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void ritualCompletesWithKillXp(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        deepbone(helper);
        helper.assertValueEqual(kill(helper, p, 100), 0, "the catalyst swallows the XP");
        assertCenter(helper, Items.NETHERITE_INGOT, "not yet");
        kill(helper, p, 50);
        assertCenter(helper, AddonItems.DEEPBONE_INGOT.get(), "completed");
        for (BlockPos side : SIDES) {
            helper.assertTrue(pedestal(helper, side).getHeldItem().isEmpty(), "sides consumed");
        }
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void ritualIgnoresKillsWithoutPlayer(GameTestHelper helper) {
        deepbone(helper);
        helper.assertValueEqual(kill(helper, null, 500), 500, "XP drops normally");
        assertCenter(helper, Items.NETHERITE_INGOT, "nothing happens");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void ritualNeedsCatalystAndMatchingItems(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        buildRitual(helper, Items.NETHERITE_INGOT, Items.BONE_BLOCK, Items.DIRT, Items.BONE_BLOCK, Items.ECHO_SHARD);
        helper.assertValueEqual(kill(helper, p, 500), 500, "no recipe: XP drops normally");
        place(helper, SIDES[1], Items.ECHO_SHARD);
        helper.setBlock(CENTER.below(), Blocks.STONE);
        helper.assertValueEqual(kill(helper, p, 500), 500, "no catalyst: no ritual");
        assertCenter(helper, Items.NETHERITE_INGOT, "nothing happens");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void ritualProgressResetsWhenItemsChange(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        deepbone(helper);
        kill(helper, p, 100);
        // the player takes a side item off and puts it back
        BlockPos side = helper.absolutePos(SIDES[0]);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        p.gameMode.useItemOn(p, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(side), Direction.UP, side, false));
        pedestal(helper, SIDES[0]).setHeldItem(new ItemStack(Items.BONE_BLOCK));
        kill(helper, p, 100);
        assertCenter(helper, Items.NETHERITE_INGOT, "only 100 XP since the reset");
        kill(helper, p, 50);
        assertCenter(helper, AddonItems.DEEPBONE_INGOT.get(), "150 since the reset");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void ritualSidesAreOrderFree(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        Item fragment = BuiltInRegistries.ITEM.get(ResourceLocation.parse("irons_spellbooks:ancient_knowledge_fragment"));
        helper.assertFalse(fragment == Items.AIR, "the recipe's ISS item id exists");
        buildRitual(helper, ItemRegistry.ELDRITCH_PAGE.get(), Items.DISC_FRAGMENT_5, fragment,
                AddonItems.CONDENSED_ECHO.get(), ItemRegistry.CINDER_ESSENCE.get());
        kill(helper, p, 150);
        assertCenter(helper, AddonItems.AWAKENED_MANUSCRIPT.get(), "manuscript awakened");
        helper.succeed();
    }
}
