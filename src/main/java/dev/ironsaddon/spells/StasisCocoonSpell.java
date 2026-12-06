package dev.ironsaddon.spells;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.burrow.Burrow;
import dev.ironsaddon.cocoon.Cocoon;
import dev.ironsaddon.cocoon.CocoonCastData;
import dev.ironsaddon.deep.Dissolution;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import io.redspace.ironsspellbooks.api.spells.ICastDataSerializable;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import io.redspace.ironsspellbooks.capabilities.magic.RecastResult;
import io.redspace.ironsspellbooks.capabilities.magic.TargetEntityCastData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * Stasis Cocoon: wraps the aimed mob in sculk. A hostile mob is frozen in place (stasis); others are carried as data on
 * an ISS recast and released by the recast (or by any other end of the recast).
 */
public class StasisCocoonSpell extends AbstractSpell {
    public static final double RANGE = 16;

    private final ResourceLocation spellId = IronsAddon.id("stasis_cocoon");

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.EPIC)
            .setSchoolResource(SchoolRegistry.ELDRITCH_RESOURCE)
            .setMaxLevel(3)
            .setCooldownSeconds(20)
            .build();

    public StasisCocoonSpell() {
        this.baseManaCost = 50;
        this.manaCostPerLevel = 10;
        this.baseSpellPower = 1;
        this.spellPowerPerLevel = 1;
        this.castTime = 0;
    }

    @Override
    public ResourceLocation getSpellResource() {
        return spellId;
    }

    @Override
    public DefaultConfig getDefaultConfig() {
        return defaultConfig;
    }

    @Override
    public CastType getCastType() {
        return CastType.INSTANT;
    }

    /** A refusal here costs no mana and starts no cooldown. */
    @Override
    public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity entity, MagicData playerMagicData) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        if (playerMagicData.getPlayerRecasts().hasRecastForSpell(this)) {
            return true; // the recast releases the carried mob: no target needed
        }
        if (Burrow.isBurrowed(player)) {
            // No aiming through the rock (the burrow's pre-cast refusal comes only after this check).
            player.displayClientMessage(Component.translatable("message.irons_addon.burrow_no_cast").withStyle(ChatFormatting.RED), true);
            return false;
        }
        Optional<Mob> target = Cocoon.target(player, RANGE);
        if (target.isEmpty()) {
            player.displayClientMessage(Component.translatable("ui.irons_spellbooks.cast_error_target").withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (Cocoon.mode(target.get(), player, spellLevel).isEmpty()) {
            player.displayClientMessage(Component.translatable("message.irons_addon.cocoon_refused", target.get().getDisplayName())
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        playerMagicData.setAdditionalCastData(new TargetEntityCastData(target.get()));
        return true;
    }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity entity, CastSource castSource, MagicData playerMagicData) {
        if (level instanceof ServerLevel serverLevel && entity instanceof ServerPlayer player) {
            RecastInstance recast = playerMagicData.getPlayerRecasts().getRecastInstance(getSpellId());
            if (playerMagicData.getPlayerRecasts().hasRecastForSpell(this)) {
                // The recast: aim the release; ISS then ends the recast (USED_ALL_RECASTS) and onRecastFinished releases.
                if (recast.getCastData() instanceof CocoonCastData data) {
                    Cocoon.aimRecast(player, data);
                }
            } else if (playerMagicData.getAdditionalCastData() instanceof TargetEntityCastData data
                    && data.getTarget(serverLevel) instanceof Mob mob && mob.isAlive()) {
                switch (Cocoon.mode(mob, player, spellLevel).orElse(null)) {
                    case STASIS -> Cocoon.applyStasis(mob, spellLevel);
                    case CARRY -> Cocoon.pickUp(player, mob, spellLevel, castSource, playerMagicData);
                    case null -> {
                    }
                }
            }
        }
        super.onCast(level, spellLevel, entity, castSource, playerMagicData);
    }

    /** The pick-up and the release. */
    @Override
    public int getRecastCount(int spellLevel, @Nullable LivingEntity entity) {
        return 2;
    }

    /** ISS rebuilds the recast's data from this when loading the player or syncing the client. */
    @Override
    public ICastDataSerializable getEmptyCastData() {
        return new CocoonCastData();
    }

    /** Every end of a carry (recast, timeout, death, counterspell, command...) releases the mob, then the cooldown starts. */
    @Override
    public void onRecastFinished(ServerPlayer serverPlayer, RecastInstance recastInstance, RecastResult recastResult, ICastDataSerializable castData) {
        if (castData instanceof CocoonCastData data) {
            Cocoon.releaseCocoon(serverPlayer, data, Cocoon.reason(recastResult, serverPlayer),
                    recastResult == RecastResult.USED_ALL_RECASTS ? data.releaseAt() : null);
        }
        super.onRecastFinished(serverPlayer, recastInstance, recastResult, castData);
        Dissolution.broadcastState(serverPlayer);
    }

    /** Only the Awakened Manuscript teaches it. */
    @Override
    public boolean requiresLearning() {
        return true;
    }

    @Override
    public boolean allowLooting() {
        return false;
    }
}
