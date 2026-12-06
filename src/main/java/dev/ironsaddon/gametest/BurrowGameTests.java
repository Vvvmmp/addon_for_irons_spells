package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.burrow.Burrow;
import dev.ironsaddon.cocoon.Cocoon;
import dev.ironsaddon.cocoon.CocoonCastData;
import dev.ironsaddon.deep.Dissolution;
import dev.ironsaddon.discord.Madness;
import dev.ironsaddon.registry.AddonEffects;
import dev.ironsaddon.registry.AddonAttachments;
import dev.ironsaddon.registry.AddonEntities;
import dev.ironsaddon.registry.AddonSpells;
import dev.ironsaddon.spells.DeepBurrowSpell;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.capabilities.magic.CooldownInstance;
import io.redspace.ironsspellbooks.capabilities.magic.RecastResult;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class BurrowGameTests {
    private static final int MANA = 100;

    private static DeepBurrowSpell spell() {
        return AddonSpells.DEEP_BURROW.get();
    }

    private static MagicData magic(ServerPlayer p) {
        return MagicData.getPlayerMagicData(p);
    }

    private static ServerPlayer caster(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        magic(p).setMana(MANA);
        return p;
    }

    /** What a real instant cast runs: the pre-cast check, then the cast itself (mana, onCast, cooldown). */
    private static boolean cast(ServerPlayer p, int level) {
        if (!spell().checkPreCastConditions(p.level(), level, p, magic(p))) {
            return false;
        }
        spell().castSpell(p.level(), level, p, CastSource.SPELLBOOK, true);
        return true;
    }

    /** Relative x -1..5, z -1..5, y 0..top filled with {@code block}. */
    private static void fill(GameTestHelper helper, int top, Block block) {
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 5; z++) {
                for (int y = 0; y <= top; y++) {
                    helper.setBlock(x, y, z, block);
                }
            }
        }
    }

    private static void moveTo(GameTestHelper helper, ServerPlayer p, double x, double y, double z) {
        Vec3 at = helper.absoluteVec(new Vec3(x, y, z));
        p.moveTo(at.x, at.y, at.z, 0, 0);
    }

    /**
     * Stone from y 0 to {@code top}, an air cave at relative (0, 3..4, 0) to cast from (entry), then the player is
     * moved inside the stone at (2.5, 3, 2.5), the cave is filled back in (no air within 2 blocks) and the player is
     * ticked once.
     */
    private static ServerPlayer buried(GameTestHelper helper, int top, int level) {
        fill(helper, top, Blocks.STONE);
        helper.setBlock(0, 3, 0, Blocks.AIR);
        helper.setBlock(0, 4, 0, Blocks.AIR);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 0.5, 3, 0.5);
        helper.assertTrue(cast(p, level), "cast accepted on stone");
        helper.assertTrue(Burrow.isBurrowed(p), "burrowed");
        moveTo(helper, p, 2.5, 3, 2.5);
        p.setDeltaMovement(Vec3.ZERO); // no leftover dive pull: the player stays at y 3
        helper.setBlock(0, 3, 0, Blocks.STONE);
        helper.setBlock(0, 4, 0, Blocks.STONE);
        TestSupport.tick(p, 1);
        helper.assertTrue(Burrow.isBurrowed(p) && Burrow.inRock(p), "in rock");
        return p;
    }

    private static int count(GameTestHelper helper, Block block, int top) {
        int n = 0;
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 5; z++) {
                for (int y = 0; y <= top; y++) {
                    if (helper.getBlockState(new BlockPos(x, y, z)).is(block)) {
                        n++;
                    }
                }
            }
        }
        return n;
    }

    private static BlockPos relative(GameTestHelper helper, Entity e) {
        // Not helper.relativePos: in 1.21.1 it rotates by 180 degrees even for unrotated tests.
        return e.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO));
    }

    private static Burrow.BurrowState state(ServerPlayer p) {
        return p.getData(AddonAttachments.BURROW);
    }

    /** Ends the timer: the next tick ends the dive. */
    private static void expire(ServerPlayer p) {
        Burrow.BurrowState s = state(p);
        p.setData(AddonAttachments.BURROW, new Burrow.BurrowState(p.level().getGameTime(), s.entry(), s.level(), s.outOfRockTicks(), s.enteredRock()));
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_values")
    public static void burrowValues(GameTestHelper helper) {
        TestSupport.ensureIronsSpellConfig(helper);
        DeepBurrowSpell s = spell();
        helper.assertTrue(s.getManaCost(1) == 35 && s.getManaCost(2) == 45 && s.getManaCost(3) == 55, "mana 35/45/55");
        helper.assertTrue(DeepBurrowSpell.upkeep(1) == 18 && DeepBurrowSpell.upkeep(2) == 15 && DeepBurrowSpell.upkeep(3) == 12, "upkeep");
        helper.assertTrue(DeepBurrowSpell.maxTicks(1) == 100 && DeepBurrowSpell.maxTicks(2) == 140 && DeepBurrowSpell.maxTicks(3) == 200, "max ticks");
        helper.assertTrue(DeepBurrowSpell.speed(1) == 0.45 && DeepBurrowSpell.speed(2) == 0.55 && DeepBurrowSpell.speed(3) == 0.65, "speed");
        helper.assertTrue(s.getRecastCount(1, null) == 2, "2 casts");
        helper.assertTrue(s.getSpellCooldown() == 400, "cooldown 20 s: " + s.getSpellCooldown());
        helper.assertTrue(Burrow.CRACK_BUFFER == 10, "crack buffer");
        helper.assertTrue(s.requiresLearning(), "taught by the manuscript only");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowNeedsBurrowableFloor")
    public static void burrowNeedsBurrowableFloor(GameTestHelper helper) {
        fill(helper, 1, Blocks.OBSIDIAN);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 2.5, 2, 2.5);
        helper.assertTrue(!spell().checkPreCastConditions(p.level(), 1, p, magic(p)), "refused on obsidian");
        spell().attemptInitiateCast(ItemStack.EMPTY, 1, p.level(), p, CastSource.SPELLBOOK, true, "mainhand");
        helper.assertTrue(magic(p).getMana() == MANA, "no mana spent: " + magic(p).getMana());
        helper.assertTrue(!magic(p).getPlayerCooldowns().isOnCooldown(spell()), "no cooldown");
        helper.assertTrue(!Burrow.isBurrowed(p), "not burrowed");
        helper.setBlock(2, 1, 2, Blocks.STONE);
        helper.assertTrue(cast(p, 1), "accepted on stone");
        helper.assertTrue(Burrow.isBurrowed(p), "burrowed");
        helper.assertTrue(magic(p).getMana() == MANA - 35, "35 mana: " + magic(p).getMana());
        helper.assertTrue(p.mayFly() && p.getAbilities().flying, "flying");
        helper.assertTrue(Dissolution.state(p).burrowed(), "the clients are told burrowed");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowedPassesStone")
    public static void burrowedPassesStone(GameTestHelper helper) {
        helper.setBlock(2, 1, 2, Blocks.STONE);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 2.5, 2, 2.5);
        BlockPos stone = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockState state = helper.getLevel().getBlockState(stone);
        helper.assertTrue(!state.getCollisionShape(helper.getLevel(), stone, CollisionContext.of(p)).isEmpty(), "solid before");
        helper.assertTrue(cast(p, 1), "cast");
        helper.assertTrue(state.getCollisionShape(helper.getLevel(), stone, CollisionContext.of(p)).isEmpty(), "empty while burrowed");
        helper.assertTrue(!state.getCollisionShape(helper.getLevel(), stone, CollisionContext.empty()).isEmpty(), "solid for everyone else");
        Burrow.end(p, Burrow.End.SURFACED);
        helper.assertTrue(!state.getCollisionShape(helper.getLevel(), stone, CollisionContext.of(p)).isEmpty(), "solid after");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowKeepsObsidianSolid")
    public static void burrowKeepsObsidianSolid(GameTestHelper helper) {
        helper.setBlock(2, 1, 2, Blocks.STONE);
        helper.setBlock(0, 1, 0, Blocks.OBSIDIAN);
        helper.setBlock(1, 1, 0, Blocks.BEDROCK);
        helper.setBlock(2, 1, 0, Blocks.CHEST);
        helper.setBlock(3, 1, 0, Blocks.CRYING_OBSIDIAN);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 2.5, 2, 2.5);
        helper.assertTrue(cast(p, 1), "cast");
        for (int x = 0; x <= 3; x++) {
            BlockPos pos = helper.absolutePos(new BlockPos(x, 1, 0));
            BlockState state = helper.getLevel().getBlockState(pos);
            helper.assertTrue(!Burrow.passable(state), state + " not passable");
            helper.assertTrue(!state.getCollisionShape(helper.getLevel(), pos, CollisionContext.of(p)).isEmpty(), state + " keeps collision");
        }
        // The hard rules hold even if a pack tags these blocks.
        for (BlockState state : new BlockState[]{Blocks.OBSIDIAN.defaultBlockState(), Blocks.BEDROCK.defaultBlockState(),
                Blocks.CRYING_OBSIDIAN.defaultBlockState(), Blocks.CHEST.defaultBlockState(), Blocks.WATER.defaultBlockState(),
                Blocks.SCULK_SENSOR.defaultBlockState()}) {
            helper.assertTrue(Burrow.neverPassable(state), state + " is never passable");
        }
        helper.assertTrue(Burrow.passable(Blocks.STONE.defaultBlockState()) && Burrow.passable(Blocks.DIRT.defaultBlockState())
                && Burrow.passable(Blocks.SANDSTONE.defaultBlockState()) && Burrow.passable(Blocks.TERRACOTTA.defaultBlockState())
                && Burrow.passable(Blocks.DIAMOND_ORE.defaultBlockState()) && Burrow.passable(Blocks.NETHERRACK.defaultBlockState()),
                "stone, dirt, sandstone, terracotta, ores, netherrack are passable");
        helper.assertTrue(!Burrow.passable(Blocks.STONE_BRICKS.defaultBlockState()) && !Burrow.passable(Blocks.OAK_PLANKS.defaultBlockState())
                && !Burrow.passable(Blocks.IRON_BLOCK.defaultBlockState()), "building blocks are not");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowDrainsMana")
    public static void burrowDrainsMana(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        float mana = magic(p).getMana();
        TestSupport.tick(p, 20);
        float spent = mana - magic(p).getMana();
        helper.assertTrue(Math.abs(spent - 18) <= 1, "18 mana per second: " + spent);
        helper.assertTrue(Burrow.isBurrowed(p), "still burrowed");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_crackBufferKeepsDive")
    public static void crackBufferKeepsDive(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        // A crack: air from y 9 up (above the stone).
        moveTo(helper, p, 2.5, 9, 2.5);
        TestSupport.tick(p, 5);
        helper.assertTrue(Burrow.isBurrowed(p), "5 ticks in air: still burrowed");
        moveTo(helper, p, 2.5, 3, 2.5);
        TestSupport.tick(p, 1);
        helper.assertTrue(Burrow.isBurrowed(p) && state(p).outOfRockTicks() == 0, "back in rock, the count resets");
        moveTo(helper, p, 2.5, 9, 2.5);
        float mana = magic(p).getMana();
        TestSupport.tick(p, Burrow.CRACK_BUFFER - 1);
        helper.assertTrue(Burrow.isBurrowed(p), "9 ticks in air: still burrowed");
        TestSupport.tick(p, 1);
        helper.assertTrue(!Burrow.isBurrowed(p), "10 ticks in air: surfaced");
        // SURFACED: no pocket or eject penalty.
        helper.assertTrue(!p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && !p.hasEffect(MobEffects.DARKNESS), "no penalty effects");
        helper.assertTrue(mana - magic(p).getMana() < 10, "no +30 mana penalty");
        helper.assertTrue(!p.mayFly() && !p.getAbilities().flying, "flight removed");
        helper.assertTrue(!Dissolution.state(p).burrowed(), "the clients are told");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_surfacePushes")
    public static void surfacePushes(GameTestHelper helper) {
        helper.setBlock(0, 1, 0, Blocks.STONE);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 0.5, 2, 0.5);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(2.5, 2, 1.5)); // no armour: exact damage
        zombie.setDeltaMovement(Vec3.ZERO);
        float health = zombie.getHealth();
        helper.assertTrue(cast(p, 1), "cast");
        TestSupport.tick(p, 3); // the entry pull sinks the player into the stone (a push needs a dive that reached rock)
        helper.assertTrue(Burrow.inRock(p), "in rock");
        helper.assertTrue(Burrow.end(p, Burrow.End.SURFACED) == Burrow.End.SURFACED, "surfaced");
        helper.assertTrue(Math.abs(health - zombie.getHealth() - 3) < 0.01, "3 damage: " + (health - zombie.getHealth()));
        Vec3 away = zombie.position().subtract(p.position()).multiply(1, 0, 1);
        helper.assertTrue(zombie.getDeltaMovement().multiply(1, 0, 1).dot(away) > 0, "pushed away: " + zombie.getDeltaMovement());
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_timerEndPushesIntoNearbyAir")
    public static void timerEndPushesIntoNearbyAir(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        helper.setBlock(4, 3, 2, Blocks.AIR);
        helper.setBlock(4, 4, 2, Blocks.AIR);
        int stone = count(helper, Blocks.STONE, 8);
        expire(p);
        TestSupport.tick(p, 1);
        helper.assertTrue(!Burrow.isBurrowed(p), "ended");
        helper.assertTrue(relative(helper, p).equals(new BlockPos(4, 3, 2)), "in the air 2 blocks away: " + relative(helper, p));
        helper.assertTrue(count(helper, Blocks.STONE, 8) == stone, "no block removed");
        helper.assertTrue(helper.getLevel().noCollision(p), "not in a wall");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowPocketOnlyBurrowable")
    public static void burrowPocketOnlyBurrowable(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 3);
        helper.setBlock(1, 3, 1, Blocks.CHEST);
        helper.setBlock(3, 4, 3, Blocks.OBSIDIAN);
        float mana = magic(p).getMana();
        helper.assertTrue(Burrow.end(p, Burrow.End.POCKET) == Burrow.End.POCKET, "a pocket");
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                for (int y = 3; y <= 4; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (pos.equals(new BlockPos(1, 3, 1))) {
                        helper.assertBlockPresent(Blocks.CHEST, pos);
                    } else if (pos.equals(new BlockPos(3, 4, 3))) {
                        helper.assertBlockPresent(Blocks.OBSIDIAN, pos);
                    } else {
                        helper.assertBlockPresent(Blocks.AIR, pos);
                    }
                }
            }
        }
        helper.assertBlockPresent(Blocks.STONE, new BlockPos(2, 2, 2));
        helper.assertBlockPresent(Blocks.STONE, new BlockPos(2, 5, 2));
        helper.assertBlockPresent(Blocks.STONE, new BlockPos(0, 3, 2));
        AABB area = new AABB(helper.absolutePos(new BlockPos(-2, -1, -2)).getCenter(), helper.absolutePos(new BlockPos(6, 10, 6)).getCenter());
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).isEmpty(), "no drops");
        helper.assertTrue(Math.abs(mana - magic(p).getMana() - 30) < 0.01, "30 mana: " + (mana - magic(p).getMana()));
        helper.assertTrue(p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "slowness");
        helper.assertTrue(helper.getLevel().noCollision(p), "not in a wall");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowPocketRespectsCancelledBreak")
    public static void burrowPocketRespectsCancelledBreak(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        int stone = count(helper, Blocks.STONE, 8);
        Consumer<BlockEvent.BreakEvent> deny = event -> {
            if (event.getPlayer() == p) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(deny);
        Burrow.End end;
        try {
            end = Burrow.end(p, Burrow.End.POCKET);
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
        }
        helper.assertTrue(end == Burrow.End.EJECT, "ejected: " + end);
        helper.assertTrue(count(helper, Blocks.STONE, 8) == stone, "no block removed");
        helper.assertTrue(helper.getLevel().noCollision(p), "not in a wall");
        helper.assertTrue(p.hasEffect(MobEffects.DARKNESS), "eject penalty");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_ejectGoesUp")
    public static void ejectGoesUp(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        magic(p).setMana(0);
        TestSupport.tick(p, 5);
        helper.assertTrue(!Burrow.isBurrowed(p), "ejected");
        helper.assertTrue(relative(helper, p).equals(new BlockPos(2, 9, 2)), "in the air above: " + relative(helper, p));
        assertEjectPenalty(helper, p);
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_ejectGoesBack")
    public static void ejectGoesBack(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 16, 1);
        helper.setBlock(0, 3, 0, Blocks.AIR); // the entry is open again
        helper.setBlock(0, 4, 0, Blocks.AIR);
        magic(p).setMana(0);
        TestSupport.tick(p, 5);
        helper.assertTrue(!Burrow.isBurrowed(p), "ejected");
        helper.assertTrue(relative(helper, p).equals(new BlockPos(0, 3, 0)), "back at the entry: " + relative(helper, p));
        assertEjectPenalty(helper, p);
        helper.succeed();
    }

    private static void assertEjectPenalty(GameTestHelper helper, ServerPlayer p) {
        helper.assertTrue(Math.abs(p.getMaxHealth() - p.getHealth() - 4) < 0.01, "4 crushing damage: " + (p.getMaxHealth() - p.getHealth()));
        helper.assertTrue(p.hasEffect(MobEffects.DARKNESS) && p.getEffect(MobEffects.DARKNESS).getDuration() >= 79, "darkness 4 s");
        helper.assertTrue(p.hasEffect(MobEffects.WEAKNESS) && p.getEffect(MobEffects.WEAKNESS).getDuration() >= 79, "weakness 4 s");
        CooldownInstance cd = magic(p).getPlayerCooldowns().getSpellCooldowns().get(spell().getSpellId());
        helper.assertTrue(cd != null && cd.getSpellCooldown() == 520, "cooldown 26 s: " + (cd == null ? null : cd.getSpellCooldown()));
        helper.assertTrue(helper.getLevel().noCollision(p), "not in a wall");
        helper.assertTrue(!p.mayFly() && !p.getAbilities().flying, "flight removed");
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowNoSuffocation")
    public static void burrowNoSuffocation(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        float health = p.getHealth();
        TestSupport.hurt(p, p.damageSources().inWall(), 2);
        helper.assertTrue(p.getHealth() == health, "no in-wall damage while burrowed");
        TestSupport.tick(p, 10);
        helper.assertTrue(p.getHealth() == health, "no suffocation ticking either");
        Burrow.end(p, Burrow.End.SURFACED);
        TestSupport.hurt(p, p.damageSources().inWall(), 2);
        helper.assertTrue(p.getHealth() < health, "in-wall damage again after the dive");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowDropsAggro")
    public static void burrowDropsAggro(GameTestHelper helper) {
        fill(helper, 8, Blocks.STONE);
        for (int y = 9; y <= 10; y++) {
            helper.setBlock(0, y, 4, Blocks.AIR);
        }
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 2.5, 9, 2.5);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(0.5, 9, 4.5));
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.setTarget(p);
        helper.assertTrue(zombie.getTarget() == p, "setup: targeting");
        helper.assertTrue(cast(p, 1), "cast");
        helper.assertTrue(zombie.getTarget() == null, "target dropped on entry");
        moveTo(helper, p, 2.5, 3, 2.5);
        TestSupport.tick(p, 1);
        zombie.setTarget(p);
        helper.assertTrue(zombie.getTarget() == null, "cannot re-target while in rock");
        // The shared listener only cancels.
        LivingChangeTargetEvent event = new LivingChangeTargetEvent(zombie, p, LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        AddonEntities.onChangeTarget(event);
        helper.assertTrue(event.isCanceled(), "the target listener refuses a burrowed player");
        Burrow.end(p, Burrow.End.POCKET);
        zombie.setTarget(p);
        helper.assertTrue(zombie.getTarget() == p, "targetable again after the dive");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_recastCancels")
    public static void recastCancels(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        helper.setBlock(2, 3, 4, Blocks.AIR);
        helper.setBlock(2, 4, 4, Blocks.AIR);
        int stone = count(helper, Blocks.STONE, 8);
        float mana = magic(p).getMana();
        helper.assertTrue(magic(p).getPlayerRecasts().hasRecastForSpell(spell()), "a recast is waiting");
        helper.assertTrue(cast(p, 1), "recast accepted");
        helper.assertTrue(!Burrow.isBurrowed(p), "ended");
        helper.assertTrue(!magic(p).getPlayerRecasts().hasRecastForSpell(spell()), "recast used");
        helper.assertTrue(relative(helper, p).equals(new BlockPos(2, 3, 4)), "pushed into the air: " + relative(helper, p));
        helper.assertTrue(count(helper, Blocks.STONE, 8) == stone, "no block removed");
        helper.assertTrue(Math.abs(mana - magic(p).getMana()) < 0.01, "no pocket penalty: " + (mana - magic(p).getMana()));
        helper.assertTrue(!p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "no slowness");
        CooldownInstance cd = magic(p).getPlayerCooldowns().getSpellCooldowns().get(spell().getSpellId());
        helper.assertTrue(cd != null && cd.getSpellCooldown() == 400, "cooldown 20 s");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_recastEndsOnCommandClear")
    public static void recastEndsOnCommandClear(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        magic(p).getPlayerRecasts().removeAll(RecastResult.COMMAND);
        helper.assertTrue(!Burrow.isBurrowed(p), "ended");
        helper.assertTrue(helper.getLevel().noCollision(p), "not left in a wall: " + relative(helper, p));
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowEndsOnDeath")
    public static void burrowEndsOnDeath(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        magic(p).getPlayerRecasts().removeAll(RecastResult.DEATH);
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(p, p.damageSources().generic()));
        helper.assertTrue(!Burrow.isBurrowed(p), "ended");
        helper.assertTrue(!p.mayFly() && !p.getAbilities().flying, "flight removed");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_flightSharedWithDissolution")
    public static void flightSharedWithDissolution(GameTestHelper helper) {
        helper.setBlock(2, 1, 2, Blocks.STONE);
        ServerPlayer p = caster(helper);
        TestSupport.equipFullSet(p);
        moveTo(helper, p, 2.5, 2, 2.5);
        helper.assertTrue(cast(p, 1), "cast"); // the cast reveals: Dissolution's flight goes
        TestSupport.tick(p, 1);
        helper.assertTrue(!Dissolution.isDissolved(p), "revealed by the cast");
        helper.assertTrue(p.mayFly() && p.getAbilities().flying, "burrow flight survives Dissolution's removal");
        helper.assertTrue(p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(Burrow.FLIGHT_ID), "burrow modifier kept");
        helper.assertTrue(p.getAbilities().getFlyingSpeed() == Burrow.flySpeed(1), "burrow speed: " + p.getAbilities().getFlyingSpeed());
        // Dissolved again while burrowed: both modifiers; ending the dive keeps Dissolution's flight.
        p.setData(AddonAttachments.REVEALED_UNTIL, 0L);
        TestSupport.tick(p, 1);
        helper.assertTrue(Dissolution.isDissolved(p), "dissolved again");
        helper.assertTrue(p.getAbilities().getFlyingSpeed() == Burrow.flySpeed(1), "the dive's speed wins while burrowed");
        Burrow.end(p, Burrow.End.SURFACED);
        helper.assertTrue(p.mayFly() && p.getAbilities().flying, "Dissolution keeps flying");
        helper.assertTrue(p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(Dissolution.FLIGHT_ID), "Dissolution modifier kept");
        helper.assertTrue(!p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(Burrow.FLIGHT_ID), "burrow modifier gone");
        TestSupport.tick(p, 1);
        helper.assertTrue(p.getAbilities().getFlyingSpeed() == Dissolution.FLY_SPEED, "Dissolution speed back");
        helper.succeed();
    }

    /**
     * A cocoon released underground with no room within 5 blocks goes to the burrow entry. A giant (3.6 x 12) fits
     * nowhere in a stone block that fills the whole cleared test area (x -2..7, z -3..7, y 0..20; stone below).
     */
    @GameTest(template = TestSupport.FLOOR, batch = "burrow_cocoonReleaseUsesBurrowEntry")
    public static void cocoonReleaseUsesBurrowEntry(GameTestHelper helper) {
        for (int x = -2; x <= 7; x++) {
            for (int z = -3; z <= 7; z++) {
                for (int y = 0; y <= 20; y++) {
                    helper.setBlock(x, y, z, Blocks.STONE);
                }
            }
        }
        helper.setBlock(0, 3, 0, Blocks.AIR);
        helper.setBlock(0, 4, 0, Blocks.AIR);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 0.5, 3, 0.5);
        helper.assertTrue(cast(p, 1), "cast");
        moveTo(helper, p, 2.5, 3, 2.5);
        TestSupport.tick(p, 1);
        helper.assertTrue(Burrow.entry(p).isPresent(), "entry known while burrowed");
        Entity giant = EntityType.GIANT.create(helper.getLevel());
        UUID uuid = giant.getUUID();
        CocoonCastData data = new CocoonCastData(new net.minecraft.nbt.CompoundTag());
        helper.assertTrue(giant.save(data.mob), "saved");
        Entity mob = Cocoon.releaseCocoon(p, data, Cocoon.Reason.TIMEOUT, null).orElse(null);
        helper.assertTrue(mob != null && mob.getUUID().equals(uuid), "released");
        helper.assertTrue(relative(helper, mob).equals(new BlockPos(0, 3, 0)), "at the burrow entry: " + relative(helper, mob));
        mob.discard();
        helper.succeed();
    }

    // ---- Fix round 1: physics-driven endings (C1), exit paths (I1), carving rules (I2, I3), M1, M4, M5 ----

    /** One tick of holding jump in flight, as the client does it: +flySpeed x 3 upward, then real travel. */
    private static void rise(ServerPlayer p, int level) {
        p.setDeltaMovement(p.getDeltaMovement().add(0, Burrow.flySpeed(level) * 3, 0));
        TestSupport.tick(p, 1);
    }

    private static double relY(GameTestHelper helper, Entity e) {
        return e.getY() - helper.absolutePos(BlockPos.ZERO).getY();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_risesThroughFloor")
    public static void risesThroughFloor(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 5, 1); // stone to y 5, air from y 6
        for (int i = 0; i < 90 && Burrow.isBurrowed(p); i++) {
            rise(p, 1);
        }
        helper.assertTrue(!Burrow.isBurrowed(p), "surfaced: y " + relY(helper, p));
        helper.assertTrue(helper.getLevel().noCollision(p), "the whole body is out of the floor: y " + relY(helper, p));
        helper.assertTrue(!p.hasEffect(MobEffects.DARKNESS) && !p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "a plain surfacing");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_verticalCrackKeepsDive")
    public static void verticalCrackKeepsDive(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 5; z++) {
                helper.setBlock(x, 5, z, Blocks.AIR); // a 1-block horizontal crack
            }
        }
        for (int i = 0; i < 60; i++) {
            rise(p, 1);
            helper.assertTrue(Burrow.isBurrowed(p), "still burrowed at tick " + i + ", y " + relY(helper, p));
        }
        helper.assertTrue(relY(helper, p) > 6, "crossed the crack: y " + relY(helper, p));
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_shallowDipEndsOnTop")
    public static void shallowDipEndsOnTop(GameTestHelper helper) {
        fill(helper, 7, Blocks.AIR); // the template has a barrier at y 5
        fill(helper, 4, Blocks.STONE);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 2.5, 5, 2.5);
        helper.assertTrue(cast(p, 1), "cast");
        TestSupport.tick(p, 40); // no Shift: only the entry pull
        helper.assertTrue(relY(helper, p) < 4.5, "sank into the floor: y " + relY(helper, p));
        helper.assertTrue(Burrow.isBurrowed(p), "a shallow dip is still in rock");
        expire(p);
        TestSupport.tick(p, 1);
        helper.assertTrue(!Burrow.isBurrowed(p), "ended");
        helper.assertTrue(helper.getLevel().noCollision(p), "not left in the floor: y " + relY(helper, p));
        helper.assertTrue(relative(helper, p).equals(new BlockPos(2, 5, 2)), "on top of the floor: " + relative(helper, p));
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_ejectStopsAtBedrock")
    public static void ejectStopsAtBedrock(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 12, 1);
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 5; z++) {
                helper.setBlock(x, 6, z, Blocks.BEDROCK); // a roof, stone above it, air from y 13
            }
        }
        helper.setBlock(0, 3, 0, Blocks.AIR); // the entry is open
        helper.setBlock(0, 4, 0, Blocks.AIR);
        magic(p).setMana(0);
        TestSupport.tick(p, 5);
        helper.assertTrue(!Burrow.isBurrowed(p), "ejected");
        helper.assertTrue(relative(helper, p).equals(new BlockPos(0, 3, 0)), "back at the entry, under the roof: " + relative(helper, p));
        helper.assertTrue(helper.getLevel().noCollision(p), "not in a wall");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_pushNeedsPassablePath")
    public static void pushNeedsPassablePath(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        helper.setBlock(4, 3, 2, Blocks.AIR); // a room 2 blocks away, sealed in obsidian
        helper.setBlock(4, 4, 2, Blocks.AIR);
        for (BlockPos pos : new BlockPos[]{new BlockPos(3, 3, 2), new BlockPos(3, 4, 2), new BlockPos(5, 3, 2), new BlockPos(5, 4, 2),
                new BlockPos(4, 3, 1), new BlockPos(4, 4, 1), new BlockPos(4, 3, 3), new BlockPos(4, 4, 3), new BlockPos(4, 2, 2), new BlockPos(4, 5, 2)}) {
            helper.setBlock(pos, Blocks.OBSIDIAN);
        }
        expire(p);
        TestSupport.tick(p, 1);
        helper.assertTrue(!Burrow.isBurrowed(p), "ended");
        helper.assertTrue(!relative(helper, p).equals(new BlockPos(4, 3, 2)), "not pushed through obsidian");
        helper.assertTrue(helper.getLevel().noCollision(p), "not in a wall: " + relative(helper, p));
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_pocketRefusedInAdventure")
    public static void pocketRefusedInAdventure(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        p.setGameMode(GameType.ADVENTURE);
        int stone = count(helper, Blocks.STONE, 8);
        Burrow.End end = Burrow.end(p, Burrow.End.POCKET);
        helper.assertTrue(end == Burrow.End.EJECT, "ejected: " + end);
        helper.assertTrue(count(helper, Blocks.STONE, 8) == stone, "no block removed");
        helper.assertTrue(helper.getLevel().noCollision(p), "not in a wall");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_pocketRefusedUnderSand")
    public static void pocketRefusedUnderSand(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        helper.setBlock(2, 5, 2, Blocks.SAND); // the pocket's ceiling would fall in
        int stone = count(helper, Blocks.STONE, 8);
        Burrow.End end = Burrow.end(p, Burrow.End.POCKET);
        helper.assertTrue(end == Burrow.End.EJECT, "ejected: " + end);
        helper.assertTrue(count(helper, Blocks.STONE, 8) == stone, "no block removed");
        helper.assertBlockPresent(Blocks.SAND, new BlockPos(2, 5, 2));
        helper.assertTrue(helper.getLevel().noCollision(p), "not in a wall");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_hoverNeverInRockNoPush")
    public static void hoverNeverInRockNoPush(GameTestHelper helper) {
        helper.setBlock(2, 1, 2, Blocks.STONE);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 2.5, 2, 2.5);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(3.5, 2, 2.5));
        zombie.setNoAi(true);
        float health = zombie.getHealth();
        helper.assertTrue(cast(p, 1), "cast");
        moveTo(helper, p, 2.5, 2.5, 2.5); // hovering above the floor: never in rock
        p.setDeltaMovement(Vec3.ZERO);
        for (int i = 0; i < 40 && Burrow.isBurrowed(p); i++) {
            TestSupport.tick(p, 1);
        }
        helper.assertTrue(!Burrow.isBurrowed(p), "ended");
        helper.assertTrue(zombie.getHealth() == health, "no sonic push: " + (health - zombie.getHealth()));
        helper.succeed();
    }

    /** Flies forward through stone for 15 ticks from rest and returns the distance. */
    private static double glide(GameTestHelper helper, ServerPlayer p, boolean sprint) {
        moveTo(helper, p, 2.5, 3, 0.5);
        p.setDeltaMovement(Vec3.ZERO);
        p.setSprinting(sprint);
        double start = p.getZ();
        for (int i = 0; i < 15; i++) {
            p.zza = 1;
            TestSupport.tick(p, 1);
        }
        return p.getZ() - start;
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_sprintKeepsBurrowSpeed")
    public static void sprintKeepsBurrowSpeed(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        double walk = glide(helper, p, false);
        double sprint = glide(helper, p, true);
        helper.assertTrue(Burrow.isBurrowed(p), "still burrowed");
        helper.assertTrue(walk > 0.2, "moved: " + walk);
        helper.assertTrue(Math.abs(sprint - walk) < 0.01, "sprinting is not faster: walk " + walk + ", sprint " + sprint);
        helper.succeed();
    }

    /** The client needs mayFly() for the whole dive: the burrow flight modifier is on a client-synced attribute. */
    @GameTest(template = TestSupport.FLOOR, batch = "burrow_burrowFlightSynced")
    public static void burrowFlightSynced(GameTestHelper helper) {
        helper.setBlock(2, 1, 2, Blocks.STONE);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 2.5, 2, 2.5);
        helper.assertTrue(cast(p, 1), "cast");
        AttributeInstance flight = p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        helper.assertTrue(flight.getAttribute().value().isClientSyncable(), "creative_flight is synced to the client");
        helper.assertTrue(flight.hasModifier(Burrow.FLIGHT_ID) && p.mayFly(), "the modifier gives mayFly");
        helper.assertTrue(p.getAttributes().getAttributesToSync().contains(flight), "queued for the client");
        helper.succeed();
    }

    // ---- Fix round 2: the last-resort eject never climbs; it falls back to the respawn point ----

    /** Under a bedrock roof (stone above it, air from y 13), entry filled in, forced respawn point at (5, 3, 5). */
    private static ServerPlayer underSealedRoof(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 12, 1); // buried() leaves the entry cave filled: the entry is blocked
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 5; z++) {
                helper.setBlock(x, 6, z, Blocks.BEDROCK);
            }
        }
        helper.setBlock(5, 3, 5, Blocks.AIR);
        helper.setBlock(5, 4, 5, Blocks.AIR);
        p.setRespawnPosition(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(5, 3, 5)), 0, true, false);
        return p;
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_ejectBlockedEntryUsesRespawn")
    public static void ejectBlockedEntryUsesRespawn(GameTestHelper helper) {
        ServerPlayer p = underSealedRoof(helper);
        magic(p).setMana(0);
        TestSupport.tick(p, 5);
        helper.assertTrue(!Burrow.isBurrowed(p), "ejected");
        helper.assertTrue(relY(helper, p) < 6, "not above the bedrock: " + relative(helper, p));
        helper.assertTrue(relative(helper, p).equals(new BlockPos(5, 3, 5)), "at the respawn point: " + relative(helper, p));
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_logoutEjectUsesRespawn")
    public static void logoutEjectUsesRespawn(GameTestHelper helper) {
        ServerPlayer p = underSealedRoof(helper);
        Burrow.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(p));
        helper.assertTrue(!Burrow.isBurrowed(p), "ended on logout");
        helper.assertTrue(relY(helper, p) < 6, "not above the bedrock: " + relative(helper, p));
        helper.assertTrue(relative(helper, p).equals(new BlockPos(5, 3, 5)), "at the respawn point: " + relative(helper, p));
        helper.assertTrue(p.getHealth() == p.getMaxHealth() && !p.hasEffect(MobEffects.DARKNESS), "no penalty on logout");
        helper.succeed();
    }

    // ---- Final fix wave: no casting from the rock (I1), own mad mobs (I2), eject keeps the cocoon (M1), login safety ----

    /** Buried, facing +Z: stone in between, then an air cave at (2, 3..4, 5) holding a frozen zombie. */
    @GameTest(template = TestSupport.FLOOR, batch = "burrow_noCastingWhileBurrowed")
    public static void noCastingWhileBurrowed(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 1);
        helper.setBlock(2, 3, 5, Blocks.AIR);
        helper.setBlock(2, 4, 5, Blocks.AIR);
        helper.setBlock(4, 3, 2, Blocks.AIR); // a free exit for the recast (no pocket and its mana cost)
        helper.setBlock(4, 4, 2, Blocks.AIR);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(2.5, 3, 5.5));
        zombie.setNoAi(true);
        var cocoon = AddonSpells.STASIS_COCOON.get();
        magic(p).getSyncedData().learnSpell(cocoon);
        magic(p).getSyncedData().learnSpell(spell());
        float mana = magic(p).getMana();
        boolean accepted = cocoon.attemptInitiateCast(ItemStack.EMPTY, 1, p.level(), p, CastSource.SPELLBOOK, true, "mainhand");
        helper.assertTrue(!accepted && !magic(p).isCasting(), "a cocoon cast from inside the rock is refused");
        boolean heal = io.redspace.ironsspellbooks.api.registry.SpellRegistry.HEAL_SPELL.get()
                .attemptInitiateCast(ItemStack.EMPTY, 1, p.level(), p, CastSource.SPELLBOOK, true, "mainhand");
        helper.assertTrue(!heal && !magic(p).isCasting(), "any other spell is refused too (the pre-cast event)");
        helper.assertTrue(spell().attemptInitiateCast(ItemStack.EMPTY, 1, p.level(), p, CastSource.SPELLBOOK, true, "mainhand"),
                "the burrow recast (the manual cancel) is still accepted");
        helper.succeedWhen(() -> {
            helper.assertTrue(!Burrow.isBurrowed(p), "the recast ended the dive");
            helper.assertTrue(!zombie.hasEffect(AddonEffects.STASIS) && !zombie.isRemoved(), "the zombie is untouched");
            helper.assertTrue(!magic(p).getPlayerCooldowns().isOnCooldown(cocoon), "no cocoon cooldown");
            helper.assertTrue(magic(p).getMana() >= mana, "no mana spent on the refused cast: " + mana + " -> " + magic(p).getMana());
        });
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_surfaceKeepsOwnMadMob")
    public static void surfaceKeepsOwnMadMob(GameTestHelper helper) {
        helper.setBlock(0, 1, 0, Blocks.STONE);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 0.5, 2, 0.5);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(2.5, 2, 1.5));
        zombie.setPersistenceRequired();
        zombie.setDeltaMovement(Vec3.ZERO);
        helper.assertTrue(Madness.apply(zombie, p, 1, 0, 160), "maddened");
        float health = zombie.getHealth();
        helper.assertTrue(cast(p, 1), "cast");
        TestSupport.tick(p, 3);
        helper.assertTrue(Burrow.inRock(p), "in rock");
        helper.assertTrue(Burrow.end(p, Burrow.End.SURFACED) == Burrow.End.SURFACED, "surfaced");
        helper.assertTrue(Math.abs(health - zombie.getHealth() - 3) < 0.01, "still pushed for 3: " + (health - zombie.getHealth()));
        helper.assertTrue(zombie.hasEffect(AddonEffects.MADNESS), "still mad");
        helper.assertTrue(zombie.getTarget() != p, "does not target the caster");
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(zombie.hasEffect(AddonEffects.MADNESS), "still mad later");
            helper.assertTrue(zombie.getTarget() != p, "still does not target the caster");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, batch = "burrow_ejectKeepsCarriedCocoon")
    public static void ejectKeepsCarriedCocoon(GameTestHelper helper) {
        ServerPlayer p = buried(helper, 8, 3);
        Villager villager = EntityType.VILLAGER.create(helper.getLevel());
        villager.moveTo(p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(villager);
        helper.assertTrue(Cocoon.pickUp(p, villager, 3, CastSource.SPELLBOOK, magic(p)), "picked up");
        helper.assertTrue(p.getMaxHealth() == 20, "20 max HP");
        helper.assertTrue(Burrow.end(p, Burrow.End.EJECT) == Burrow.End.EJECT, "ejected");
        helper.assertTrue(Math.abs(p.getMaxHealth() - p.getHealth() - 6) < 0.01, "6 penalty damage: " + (p.getMaxHealth() - p.getHealth()));
        helper.assertTrue(Cocoon.isCarrying(p), "the eject's own damage does not shake the cocoon loose");
        helper.succeed();
    }

    /** A crash mid-dive: no burrow state, but the abilities and modifier are left over and the player is in stone. */
    @GameTest(template = TestSupport.FLOOR, batch = "burrow_loginFreesLeftoverBurrow")
    public static void loginFreesLeftoverBurrow(GameTestHelper helper) {
        fill(helper, 8, Blocks.STONE);
        ServerPlayer p = caster(helper);
        moveTo(helper, p, 2.5, 3, 2.5);
        p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).addTransientModifier(
                new net.minecraft.world.entity.ai.attributes.AttributeModifier(Burrow.FLIGHT_ID, 1,
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        p.getAbilities().flying = true;
        p.getAbilities().setFlyingSpeed(Burrow.flySpeed(1));
        helper.assertTrue(!Burrow.isBurrowed(p) && Burrow.inRock(p), "in stone without a dive");
        Burrow.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(p));
        helper.assertTrue(helper.getLevel().noCollision(p), "out of the stone: " + relative(helper, p));
        helper.assertTrue(!p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(Burrow.FLIGHT_ID), "modifier removed");
        helper.assertTrue(!p.mayFly() && !p.getAbilities().flying, "not flying");
        helper.assertTrue(p.getAbilities().getFlyingSpeed() == 0.05f, "default fly speed: " + p.getAbilities().getFlyingSpeed());
        helper.assertTrue(p.getHealth() == p.getMaxHealth() && !p.hasEffect(MobEffects.DARKNESS), "no penalty");
        helper.succeed();
    }
}
