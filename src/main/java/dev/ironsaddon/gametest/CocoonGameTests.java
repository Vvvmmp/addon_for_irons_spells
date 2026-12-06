package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.cocoon.Cocoon;
import dev.ironsaddon.mixin.CreeperAccessor;
import dev.ironsaddon.registry.AddonAttachments;
import dev.ironsaddon.registry.AddonEffects;
import dev.ironsaddon.registry.AddonSpells;
import dev.ironsaddon.spells.StasisCocoonSpell;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import dev.ironsaddon.cocoon.CocoonCastData;
import dev.ironsaddon.deep.Dissolution;
import io.netty.buffer.Unpooled;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerRecasts;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import io.redspace.ironsspellbooks.capabilities.magic.RecastResult;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import io.redspace.ironsspellbooks.entity.mobs.SummonedPolarBear;
import io.redspace.ironsspellbooks.registries.EntityRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class CocoonGameTests {
    private static final int MANA = 100;

    /** The caster at the floor's corner, looking south (+Z) along the column where the target stands. */
    private static ServerPlayer caster(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        MagicData.getPlayerMagicData(p).setMana(MANA);
        return p;
    }

    /** A mob three blocks in front of the caster. */
    private static <T extends Mob> T target(GameTestHelper helper, EntityType<T> type) {
        T mob = helper.spawn(type, new Vec3(0.5, 2, 3.5));
        mob.setPersistenceRequired();
        if (mob instanceof Zombie) {
            mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // no burning in daylight
        }
        return mob;
    }

    private static StasisCocoonSpell spell() {
        return AddonSpells.STASIS_COCOON.get();
    }

    /** What a real instant cast runs: the pre-cast check, then the cast itself (mana, onCast, cooldown). */
    private static boolean cast(ServerPlayer p, int level) {
        MagicData data = MagicData.getPlayerMagicData(p);
        if (!spell().checkPreCastConditions(p.level(), level, p, data)) {
            return false;
        }
        spell().castSpell(p.level(), level, p, CastSource.SPELLBOOK, true);
        return true;
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_stasisFreezesEnemy")
    public static void stasisFreezesEnemy(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie zombie = target(helper, EntityType.ZOMBIE);
        helper.assertTrue(Cocoon.mode(zombie, p, 1).equals(Optional.of(Cocoon.Mode.STASIS)), "a zombie is put in stasis");
        float mana = MagicData.getPlayerMagicData(p).getMana();
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.assertTrue(zombie.hasEffect(AddonEffects.STASIS), "zombie has STASIS");
        helper.assertTrue(zombie.isNoAi() && zombie.isNoGravity(), "zombie frozen");
        float health = zombie.getHealth();
        TestSupport.hurt(zombie, p.damageSources().playerAttack(p), 5);
        helper.assertTrue(zombie.getHealth() == health, "a player hit does nothing, health " + zombie.getHealth());
        helper.assertTrue(MagicData.getPlayerMagicData(p).getMana() < mana, "mana was spent");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_stasisResetsCreeperFuse")
    public static void stasisResetsCreeperFuse(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Creeper creeper = target(helper, EntityType.CREEPER);
        ((CreeperAccessor) creeper).irons_addon$setSwell(20);
        creeper.setSwellDir(1);
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.assertTrue(((CreeperAccessor) creeper).irons_addon$getSwell() == 0, "fuse reset at once");
        helper.onEachTick(() -> helper.assertTrue(((CreeperAccessor) creeper).irons_addon$getSwell() == 0,
                "fuse stays reset, swell " + ((CreeperAccessor) creeper).irons_addon$getSwell()));
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(creeper.isAlive(), "creeper did not explode");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 200, batch = "cocoon_stasisRestoresAfterTimeout")
    public static void stasisRestoresAfterTimeout(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie zombie = target(helper, EntityType.ZOMBIE);
        helper.assertTrue(!zombie.isNoAi(), "zombie starts with AI");
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.runAfterDelay(Cocoon.stasisTicks(1) + 2, () -> {
            helper.assertTrue(!zombie.hasEffect(AddonEffects.STASIS), "effect over");
            helper.assertTrue(!zombie.isNoAi() && !zombie.isNoGravity() && !zombie.isInvulnerable(), "old state back");
            helper.assertTrue(!zombie.hasData(AddonAttachments.STASIS_PREV), "saved state cleared");
            float health = zombie.getHealth();
            TestSupport.hurt(zombie, p.damageSources().playerAttack(p), 5);
            helper.assertTrue(zombie.getHealth() < health, "takes damage again");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_stasisRestoresOnRemove")
    public static void stasisRestoresOnRemove(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie zombie = target(helper, EntityType.ZOMBIE);
        zombie.setNoGravity(true); // a previous value that differs from the frozen one must survive too
        helper.assertTrue(cast(p, 1), "cast accepted");
        zombie.removeEffect(AddonEffects.STASIS);
        helper.assertTrue(!zombie.isNoAi() && zombie.isNoGravity() && !zombie.isInvulnerable(), "old state back");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_stasisDeniedLeavesMobUntouched")
    public static void stasisDeniedLeavesMobUntouched(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie zombie = target(helper, EntityType.ZOMBIE);
        // Another mod denying the effect for this one mob.
        Consumer<MobEffectEvent.Applicable> deny = event -> {
            if (event.getEntity() == zombie && event.getEffectInstance().is(AddonEffects.STASIS)) {
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            }
        };
        NeoForge.EVENT_BUS.addListener(deny);
        try {
            cast(p, 1);
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
        }
        helper.assertTrue(!zombie.hasEffect(AddonEffects.STASIS), "effect denied");
        helper.assertTrue(!zombie.isNoAi() && !zombie.isNoGravity() && !zombie.isInvulnerable(), "mob not frozen");
        helper.assertTrue(!zombie.hasData(AddonAttachments.STASIS_PREV), "no saved state");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonRefusesBoss")
    public static void cocoonRefusesBoss(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Warden warden = target(helper, EntityType.WARDEN);
        MagicData data = MagicData.getPlayerMagicData(p);
        float mana = data.getMana();
        helper.assertTrue(Cocoon.target(p, 16).orElse(null) == warden, "the warden is aimed at");
        helper.assertTrue(Cocoon.mode(warden, p, 3).isEmpty(), "a boss is refused");
        helper.assertTrue(!spell().checkPreCastConditions(p.level(), 1, p, data), "the pre-cast check refuses");
        spell().attemptInitiateCast(ItemStack.EMPTY, 1, p.level(), p, CastSource.SPELLBOOK, true, "mainhand");
        helper.assertTrue(mana > 0 && data.getMana() == mana, "mana unchanged: " + data.getMana());
        helper.assertTrue(!data.getPlayerCooldowns().isOnCooldown(spell()), "no cooldown");
        helper.assertTrue(!warden.hasEffect(AddonEffects.STASIS), "no stasis");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonRefusesOthersPet")
    public static void cocoonRefusesOthersPet(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Wolf wolf = target(helper, EntityType.WOLF);
        wolf.setTame(true, false);
        wolf.setOwnerUUID(UUID.randomUUID());
        helper.assertTrue(Cocoon.mode(wolf, p, 3).isEmpty(), "another player's pet is refused");
        helper.assertTrue(!spell().checkPreCastConditions(p.level(), 3, p, MagicData.getPlayerMagicData(p)), "the pre-cast check refuses");
        wolf.setOwnerUUID(p.getUUID());
        helper.assertTrue(Cocoon.mode(wolf, p, 3).equals(Optional.of(Cocoon.Mode.CARRY)), "an own pet may be carried");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_carryRefusesTooHeavy")
    public static void carryRefusesTooHeavy(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        IronGolem golem = target(helper, EntityType.IRON_GOLEM);
        helper.assertTrue(golem.getMaxHealth() == 100, "golem 100 HP");
        helper.assertTrue(Cocoon.mode(golem, p, 1).isEmpty(), "too heavy at level 1");
        helper.assertTrue(Cocoon.mode(golem, p, 3).equals(Optional.of(Cocoon.Mode.CARRY)), "carried at level 3");
        helper.assertTrue(Cocoon.carryMaxHealth(1) == 40 && Cocoon.carryMaxHealth(2) == 80 && Cocoon.carryMaxHealth(3) == 140, "40/80/140");
        helper.assertTrue(Cocoon.stasisTicks(1) == 120 && Cocoon.stasisTicks(2) == 160 && Cocoon.stasisTicks(3) == 200, "6/8/10 s");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_shiftCarriesHostile")
    public static void shiftCarriesHostile(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie zombie = target(helper, EntityType.ZOMBIE);
        helper.assertTrue(Cocoon.mode(zombie, p, 1).equals(Optional.of(Cocoon.Mode.STASIS)), "stasis while standing");
        p.setShiftKeyDown(true);
        p.setPose(Pose.CROUCHING);
        helper.assertTrue(Cocoon.mode(zombie, p, 1).equals(Optional.of(Cocoon.Mode.CARRY)), "carry while crouching");
        Mob shulker = target(helper, EntityType.SHULKER);
        p.setShiftKeyDown(false);
        p.setPose(Pose.STANDING);
        helper.assertTrue(Cocoon.mode(shulker, p, 1).equals(Optional.of(Cocoon.Mode.CARRY)), "a shulker is carried (cocoon_carry tag)");
        helper.succeed();
    }
    // ---- Carry (Task 4) ----

    private static MagicData magic(ServerPlayer p) {
        return MagicData.getPlayerMagicData(p);
    }

    @Nullable
    private static RecastInstance recast(ServerPlayer p) {
        return magic(p).getPlayerRecasts().getRecastInstance(spell().getSpellId());
    }

    @Nullable
    private static CocoonCastData carried(ServerPlayer p) {
        RecastInstance instance = recast(p);
        return instance != null && instance.getCastData() instanceof CocoonCastData data ? data : null;
    }

    private static boolean carrying(ServerPlayer p) {
        return magic(p).getPlayerRecasts().hasRecastForSpell(spell());
    }

    /** How many entities with this UUID exist in all levels. */
    private static int count(GameTestHelper helper, UUID uuid) {
        int n = 0;
        for (ServerLevel level : helper.getLevel().getServer().getAllLevels()) {
            if (level.getEntity(uuid) != null) {
                n++;
            }
        }
        return n;
    }

    @Nullable
    private static Entity find(GameTestHelper helper, UUID uuid) {
        for (ServerLevel level : helper.getLevel().getServer().getAllLevels()) {
            Entity entity = level.getEntity(uuid);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }

    /** Casts at the villager in front of the caster and checks it is now carried. */
    private static Villager pickUpVillager(GameTestHelper helper, ServerPlayer p) {
        Villager villager = target(helper, EntityType.VILLAGER);
        helper.assertTrue(Cocoon.mode(villager, p, 1).equals(Optional.of(Cocoon.Mode.CARRY)), "a villager is carried");
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.assertTrue(villager.isRemoved(), "the villager left the level");
        CocoonCastData data = carried(p);
        helper.assertTrue(carrying(p) && data != null && data.mob != null, "the villager is carried as data");
        return villager;
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_carriesVillager")
    public static void carriesVillager(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Villager villager = target(helper, EntityType.VILLAGER);
        villager.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 3), new ItemStack(Items.DIAMOND), 5, 1, 0.05f));
        UUID uuid = villager.getUUID();
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.assertTrue(villager.isRemoved() && count(helper, uuid) == 0, "the villager is gone from the level");
        CocoonCastData data = carried(p);
        helper.assertTrue(carrying(p) && data != null && data.mob != null, "a stasis_cocoon recast with a tag");
        helper.assertTrue(Dissolution.state(p).carrying(), "the client state says carrying");
        helper.assertTrue(cast(p, 1), "recast accepted");
        helper.assertTrue(!carrying(p), "the recast is used up");
        helper.assertTrue(!Dissolution.state(p).carrying(), "no longer carrying");
        helper.assertTrue(find(helper, uuid) instanceof Villager, "the villager is back");
        Villager back = (Villager) find(helper, uuid);
        double ahead = back.getZ() - p.getZ();
        helper.assertTrue(ahead >= 1 && ahead <= 4 && Math.abs(back.getX() - p.getX()) < 1, "1-4 blocks ahead, was " + ahead);
        helper.assertTrue(back.getOffers().size() == 1 && back.getOffers().get(0).getResult().is(Items.DIAMOND), "same offer");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonNeverDuplicates")
    public static void cocoonNeverDuplicates(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        helper.assertTrue(count(helper, uuid) == 0, "no entity has the UUID while carried");
        CocoonCastData data = carried(p);
        helper.assertTrue(cast(p, 1), "recast accepted");
        helper.assertTrue(count(helper, uuid) == 1, "exactly one after release");
        helper.assertTrue(Cocoon.releaseCocoon(p, data, Cocoon.Reason.RECAST, null).isEmpty(), "a second release does nothing");
        helper.assertTrue(count(helper, uuid) == 1, "still exactly one");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_recastIsFreeAndCooldownAfter")
    public static void recastIsFreeAndCooldownAfter(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        pickUpVillager(helper, p);
        float mana = magic(p).getMana();
        helper.assertTrue(mana < MANA, "the first cast cost mana");
        helper.assertTrue(!magic(p).getPlayerCooldowns().isOnCooldown(spell()), "no cooldown while carrying");
        helper.assertTrue(cast(p, 1), "recast accepted");
        helper.assertTrue(magic(p).getMana() == mana, "the recast is free: " + magic(p).getMana());
        helper.assertTrue(magic(p).getPlayerCooldowns().isOnCooldown(spell()), "cooldown after the release");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonReleasesOnTimeout")
    public static void cocoonReleasesOnTimeout(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        magic(p).getPlayerRecasts().removeRecast(recast(p), RecastResult.TIMEOUT);
        Entity back = find(helper, uuid);
        helper.assertTrue(back != null && back.distanceTo(p) <= 2, "spawned next to the player");
        helper.assertTrue(!carrying(p), "recast gone");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonReleasesWhenManaOut")
    public static void cocoonReleasesWhenManaOut(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        helper.assertTrue(Cocoon.upkeep(1) == 6 && Cocoon.upkeep(2) == 5 && Cocoon.upkeep(3) == 4, "6/5/4 mana/s");
        magic(p).setMana(5);
        TestSupport.tick(p, 20);
        helper.assertTrue(!carrying(p), "released after 20 ticks");
        helper.assertTrue(count(helper, uuid) == 1, "the villager is back once");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonUpkeepCostsMana")
    public static void cocoonUpkeepCostsMana(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        pickUpVillager(helper, p);
        magic(p).setMana(50);
        TestSupport.tick(p, 20);
        helper.assertTrue(carrying(p), "still carrying with enough mana");
        helper.assertTrue(magic(p).getMana() == 44, "6 mana taken, mana " + magic(p).getMana());
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonReleasesOnBigHit")
    public static void cocoonReleasesOnBigHit(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        helper.assertTrue(p.getMaxHealth() == 20, "20 max HP");
        TestSupport.hurt(p, p.damageSources().generic(), 4);
        helper.assertTrue(carrying(p), "a 20% hit does not release");
        TestSupport.hurt(p, p.damageSources().generic(), 5);
        helper.assertTrue(!carrying(p), "a 25% hit releases");
        helper.assertTrue(find(helper, uuid) instanceof Villager v && v.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                && v.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier() == 1, "the villager has Slowness II");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonReleasesOnDeath")
    public static void cocoonReleasesOnDeath(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        // FakePlayer.die() is empty; post what LivingEntity.die() posts first.
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(p, p.damageSources().genericKill()));
        helper.assertTrue(!carrying(p), "recast gone");
        Entity back = find(helper, uuid);
        helper.assertTrue(count(helper, uuid) == 1 && back != null && back.distanceTo(p) <= 1.5, "at the death position, once");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonVoidDeathUsesLastSafePos")
    public static void cocoonVoidDeathUsesLastSafePos(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        Vec3 safe = helper.absoluteVec(new Vec3(2.5, 2, 2.5));
        p.setData(AddonAttachments.LAST_SAFE_POS, Optional.of(safe));
        p.teleportTo(p.getX(), helper.getLevel().getMinBuildHeight() - 20, p.getZ());
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(p, p.damageSources().fellOutOfWorld()));
        Entity back = find(helper, uuid);
        helper.assertTrue(back != null && back.position().distanceTo(safe) <= 1, "at the last safe position, was " + (back == null ? null : back.position()));
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonReleasesOnLogout")
    public static void cocoonReleasesOnLogout(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        Cocoon.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(p));
        helper.assertTrue(!carrying(p) && recast(p) == null, "recast gone, nothing left to save");
        helper.assertTrue(count(helper, uuid) == 1, "the villager spawned");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonReleasesOnCommandClear")
    public static void cocoonReleasesOnCommandClear(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        magic(p).getPlayerRecasts().removeAll(RecastResult.COMMAND);
        helper.assertTrue(!carrying(p) && count(helper, uuid) == 1, "released once");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonReleasesOnSpectator")
    public static void cocoonReleasesOnSpectator(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        p.setGameMode(GameType.SPECTATOR);
        helper.assertTrue(!carrying(p) && count(helper, uuid) == 1, "released once");
        helper.succeed();
    }

    /**
     * A real dimension change is impossible here: NeoForge's networking needs a live channel the FakePlayer lacks. A
     * dimension change keeps the same ServerPlayer and its attachments; what the cocoon relies on is checked instead: the
     * recast and its tag survive the player's NBT (relog, End exit), the dimension listener does not release, and the
     * client learns the mob's type.
     */
    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_cocoonSurvivesDimensionChange")
    public static void cocoonSurvivesDimensionChange(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        CocoonCastData data = carried(p);
        HolderLookup.Provider registries = helper.getLevel().registryAccess();
        PlayerRecasts loaded = new PlayerRecasts(p);
        loaded.loadNBTData(magic(p).getPlayerRecasts().saveNBTData(registries), registries);
        RecastInstance reloaded = loaded.getRecastInstance(spell().getSpellId());
        helper.assertTrue(loaded.hasRecastForSpell(spell()) && reloaded.getCastData() instanceof CocoonCastData copy
                && data.mob.equals(copy.mob), "the recast and the tag survive NBT");
        Cocoon.onChangedDimension(new PlayerEvent.PlayerChangedDimensionEvent(p, Level.OVERWORLD, Level.NETHER));
        helper.assertTrue(carrying(p) && carried(p).mob != null && count(helper, uuid) == 0, "a dimension change does not release");
        helper.assertTrue(Dissolution.state(p).carrying(), "the clients are told carrying");
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        data.writeToBuffer(buffer);
        CocoonCastData client = new CocoonCastData();
        client.readFromBuffer(buffer);
        helper.assertTrue(client.mob == null && EntityType.getKey(EntityType.VILLAGER).equals(client.clientType), "the client gets only the type");
        magic(p).getPlayerRecasts().removeAll(RecastResult.COMMAND);
        helper.assertTrue(count(helper, uuid) == 1, "released once");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_releaseInRockUsesAirPocket")
    public static void releaseInRockUsesAirPocket(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        // The player buried in stone, facing north (-Z) so "behind" points at the pocket; a 1x2 air pocket 3 blocks south.
        for (int x = -1; x <= 5; x++) {
            for (int z = -1; z <= 6; z++) {
                for (int y = 1; y <= 6; y++) {
                    boolean pocket = x == 2 && z == 5 && (y == 2 || y == 3);
                    helper.setBlock(x, y, z, pocket ? Blocks.AIR : Blocks.STONE);
                }
            }
        }
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2, 2.5));
        p.moveTo(at.x, at.y, at.z, 180, 0);
        magic(p).getPlayerRecasts().removeRecast(recast(p), RecastResult.TIMEOUT);
        Entity mob = find(helper, uuid);
        helper.assertTrue(mob != null, "released");
        helper.assertTrue(helper.getLevel().noCollision(mob), "not in stone, at " + mob.position());
        helper.assertTrue(mob.blockPosition().equals(helper.absolutePos(new BlockPos(2, 2, 5))), "in the air pocket, at " + mob.blockPosition());
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_shulkerIsCarried")
    public static void shulkerIsCarried(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Shulker shulker = target(helper, EntityType.SHULKER);
        p.setXRot(20); // a shulker is one block tall: aim down at it
        helper.assertTrue(!p.isCrouching(), "not crouching");
        helper.assertTrue(Cocoon.mode(shulker, p, 1).equals(Optional.of(Cocoon.Mode.CARRY)), "CARRY");
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.assertTrue(shulker.isRemoved() && carrying(p), "the shulker is carried");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_carryRefusesUnownedSummon")
    public static void carryRefusesUnownedSummon(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        SummonedPolarBear bear = target(helper, EntityRegistry.SUMMONED_POLAR_BEAR.get());
        helper.assertTrue(bear.getSummoner() == null, "no summoner (an offline or unloaded owner)");
        helper.assertTrue(Cocoon.mode(bear, p, 3).isEmpty(), "a summon with no summoner is refused");
        helper.assertTrue(!cast(p, 3), "the cast is refused");
        helper.assertTrue(!bear.isRemoved(), "the bear stays");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_carryRefusesOwnSummon")
    public static void carryRefusesOwnSummon(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        SummonedPolarBear bear = target(helper, EntityRegistry.SUMMONED_POLAR_BEAR.get());
        SummonManager.setOwner(bear, p);
        helper.assertTrue(p.equals(bear.getSummoner()), "the caster owns the bear");
        helper.assertTrue(Cocoon.mode(bear, p, 3).isEmpty(), "even an own summon is refused");
        helper.assertTrue(!cast(p, 3), "the cast is refused");
        helper.assertTrue(!bear.isRemoved(), "the bear stays");
        helper.assertTrue(!carrying(p), "nothing is carried");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_releaseSkipsTakenUuid")
    public static void releaseSkipsTakenUuid(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        UUID uuid = pickUpVillager(helper, p).getUUID();
        CocoonCastData data = carried(p);
        Entity copy = EntityType.create(data.mob, helper.getLevel()).orElseThrow();
        copy.moveTo(p.getX(), p.getY(), p.getZ() + 2, 0, 0);
        helper.assertTrue(helper.getLevel().addFreshEntity(copy), "another entity takes the UUID");
        helper.assertTrue(Cocoon.releaseCocoon(p, data, Cocoon.Reason.RECAST, null).isEmpty(), "no respawn");
        helper.assertTrue(data.mob == null, "the stored mob is cleared");
        helper.assertTrue(count(helper, uuid) == 1, "only the existing entity has the UUID");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoon_carryTicksAndValues")
    public static void carryTicksAndValues(GameTestHelper helper) {
        helper.assertTrue(Cocoon.carryTicks(1, 1) == 1200 && Cocoon.carryTicks(2, 1) == 1800 && Cocoon.carryTicks(3, 1) == 2400, "60/90/120 s");
        helper.assertTrue(Cocoon.carryTicks(3, 1.25f) == 3000 && Cocoon.carryTicks(3, 2) == 3600, "power extends it, capped at 180 s");
        helper.assertTrue(spell().getRecastCount(1, null) == 2, "2 casts");
        helper.succeed();
    }
}
