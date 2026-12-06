package dev.ironsaddon.spells;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.burrow.Burrow;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ICastDataSerializable;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import io.redspace.ironsspellbooks.capabilities.magic.RecastResult;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Deep Burrow: dive into the rock under your feet and move through it. The recast is the manual cancel; the dive
 * itself lives in {@link Burrow}.
 */
public class DeepBurrowSpell extends AbstractSpell {
    private final ResourceLocation spellId = IronsAddon.id("deep_burrow");

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.EPIC)
            .setSchoolResource(SchoolRegistry.ELDRITCH_RESOURCE)
            .setMaxLevel(3)
            .setCooldownSeconds(20)
            .build();

    public DeepBurrowSpell() {
        this.baseManaCost = 35;
        this.manaCostPerLevel = 10;
        this.baseSpellPower = 1;
        this.spellPowerPerLevel = 1;
        this.castTime = 0;
    }

    /** Upkeep in mana per second: 18 / 15 / 12. */
    public static int upkeep(int level) {
        return switch (level) {
            case 1 -> 18;
            case 2 -> 15;
            default -> 12;
        };
    }

    /** Hard limit: 5 / 7 / 10 s. */
    public static int maxTicks(int level) {
        return switch (level) {
            case 1 -> 100;
            case 2 -> 140;
            default -> 200;
        };
    }

    /** Speed in rock as a share of walking speed: 0.45 / 0.55 / 0.65. */
    public static double speed(int level) {
        return switch (level) {
            case 1 -> 0.45;
            case 2 -> 0.55;
            default -> 0.65;
        };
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

    @Override
    public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        return List.of(
                Component.translatable("ui.irons_spellbooks.effect_length", Utils.timeFromTicks(maxTicks(spellLevel), 1)),
                Component.translatable("ui.irons_addon.upkeep", upkeep(spellLevel)));
    }

    /** The recast (manual cancel) always goes through; a new dive needs burrowable ground. A refusal costs nothing. */
    @Override
    public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity entity, MagicData playerMagicData) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        if (playerMagicData.getPlayerRecasts().hasRecastForSpell(this)) {
            return true;
        }
        if (Burrow.isBurrowed(player)) {
            return false;
        }
        if (!Burrow.standsOnBurrowable(player)) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.irons_addon.burrow_refused").withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        return true;
    }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity entity, CastSource castSource, MagicData playerMagicData) {
        // The recast does nothing here: ISS then ends the recast (USED_ALL_RECASTS) and onRecastFinished ends the dive.
        if (!level.isClientSide && entity instanceof ServerPlayer player && !playerMagicData.getPlayerRecasts().hasRecastForSpell(this)) {
            Burrow.start(player, spellLevel, castSource, playerMagicData);
        }
        super.onCast(level, spellLevel, entity, castSource, playerMagicData);
    }

    /** The dive and the manual cancel. */
    @Override
    public int getRecastCount(int spellLevel, @Nullable LivingEntity entity) {
        return 2;
    }

    /**
     * Any end of the recast other than our own (USER_CANCEL) or death (handled after ISS's death handling) ends the dive:
     * in rock with a forced exit, otherwise by surfacing. The cooldown starts first, so an eject can lengthen it.
     */
    @Override
    public void onRecastFinished(ServerPlayer serverPlayer, RecastInstance recastInstance, RecastResult recastResult, ICastDataSerializable castData) {
        super.onRecastFinished(serverPlayer, recastInstance, recastResult, castData);
        if (recastResult != RecastResult.USER_CANCEL && recastResult != RecastResult.DEATH && Burrow.isBurrowed(serverPlayer)) {
            Burrow.end(serverPlayer, Burrow.inRock(serverPlayer) ? Burrow.End.POCKET : Burrow.End.SURFACED);
        }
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
