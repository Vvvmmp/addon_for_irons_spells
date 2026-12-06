package dev.ironsaddon.gametest;

import com.mojang.authlib.GameProfile;
import dev.ironsaddon.registry.AddonItems;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.network.ConfigurationTask;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraft.world.Difficulty;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;

import top.theillusivec4.curios.api.CuriosApi;

import java.lang.reflect.Field;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Shared game test helpers. */
public final class TestSupport {
    public static final String FLOOR = "floor_5x5";

    private TestSupport() {
    }

    /**
     * Iron's builds its spell config (school, max level, cooldown...) only on OnDatapackSyncEvent, i.e. when the first
     * player joins or on /reload. Nobody joins a game test server, so do what /reload does.
     */
    /** A fake player that takes damage like a real one (FakePlayer is invulnerable to everything). */
    public static final class TestPlayer extends FakePlayer {
        TestPlayer(ServerLevel level, GameProfile profile) {
            super(level, profile);
        }

        @Override
        public boolean isInvulnerableTo(DamageSource source) {
            boolean vanilla = isRemoved() || isInvulnerable() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
            return CommonHooks.isEntityInvulnerableTo(this, source, vanilla);
        }

        /** A real connection moves the player on teleport; the fake one does nothing, so move here like it would. */
        @Override
        public void teleportTo(double x, double y, double z) {
            absMoveTo(x, y, z, getYRot(), getXRot());
        }
    }

    /** Clears the post-hit invulnerability so the next hurt() lands. */
    public static boolean hurt(LivingEntity entity, DamageSource source, float amount) {
        entity.invulnerableTime = 0;
        return entity.hurt(source, amount);
    }

    public static void ensureIronsSpellConfig(GameTestHelper helper) {
        if (SpellRegistry.FIREBALL_SPELL.get().getSchoolType() != SchoolRegistry.FIRE.get()) {
            NeoForge.EVENT_BUS.post(new OnDatapackSyncEvent(helper.getLevel().getServer().getPlayerList(), null));
        }
    }

    /**
     * A FakePlayer added to the level: its net handler swallows packets, and being in {@code level.players()} lets
     * Iron's MagicManager treat it like a real player.
     */
    public static ServerPlayer fakePlayer(GameTestHelper helper) {
        ensureIronsSpellConfig(helper);
        helper.getLevel().getServer().setDifficulty(Difficulty.NORMAL, true); // peaceful zeroes mob damage to players
        ServerPlayer player = new TestPlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "addon-tester"));
        try {
            Field spawnGrace = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            spawnGrace.setAccessible(true);
            spawnGrace.setInt(player, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        helper.getLevel().addNewPlayer(player);
        Vec3 pos = helper.absoluteVec(new Vec3(0.5, 2, 0.5));
        player.moveTo(pos.x, pos.y, pos.z, 0, 0);
        return player;
    }

    /**
     * Runs what a real player's server tick runs {@code times} times: the level's entity tick events (Curios updates
     * there) around the connection-driven {@code doTick} (equipment attributes, PlayerTickEvent...).
     */
    public static void tick(ServerPlayer player, int times) {
        for (int i = 0; i < times; i++) {
            player.tickCount++; // the level does this before ticking an entity
            EventHooks.fireEntityTickPre(player);
            player.doTick();
            EventHooks.fireEntityTickPost(player);
        }
    }

    /** Puts {@code stack} into the first {@code slot} curio slot ("necklace", "spellbook"...); empty clears it. */
    public static void equipCurio(Player player, String slot, ItemStack stack) {
        var handler = CuriosApi.getCuriosInventory(player).flatMap(inventory -> inventory.getStacksHandler(slot))
                .orElseThrow(() -> new IllegalStateException("no curio slot " + slot));
        handler.getStacks().setStackInSlot(0, stack);
    }

    /** Puts the talisman in the necklace slot and ticks once. */
    public static void equipTalisman(ServerPlayer player) {
        equipCurio(player, "necklace", new ItemStack(AddonItems.ECHO_AMULET.get()));
        tick(player, 1);
    }

    /** The four Deepbound pieces, the Echo of the Deep and the Codex of the Deep, applied with one tick. */
    public static void equipFullSet(ServerPlayer player) {
        equipFullArmor(player);
        equipCurio(player, "necklace", new ItemStack(AddonItems.ECHO_AMULET.get()));
        equipCurio(player, "spellbook", new ItemStack(AddonItems.DEEP_CODEX.get()));
        tick(player, 1);
    }

    public static void equipFullArmor(Player player) {
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(AddonItems.DEEPBOUND_MASK.get()));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(AddonItems.DEEPBOUND_ROBE.get()));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(AddonItems.DEEPBOUND_LEGGINGS.get()));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(AddonItems.DEEPBOUND_BOOTS.get()));
    }

    /** A server-side payload context for {@code player} that runs queued work at once. */
    public static IPayloadContext context(ServerPlayer player) {
        return new IPayloadContext() {
            @Override
            public ICommonPacketListener listener() {
                return player.connection;
            }

            @Override
            public Player player() {
                return player;
            }

            @Override
            public CompletableFuture<Void> enqueueWork(Runnable task) {
                task.run();
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public <T> CompletableFuture<T> enqueueWork(Supplier<T> task) {
                return CompletableFuture.completedFuture(task.get());
            }

            @Override
            public PacketFlow flow() {
                return PacketFlow.SERVERBOUND;
            }

            @Override
            public void handle(CustomPacketPayload payload) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void finishCurrentTask(ConfigurationTask.Type type) {
                throw new UnsupportedOperationException();
            }
        };
    }
}
