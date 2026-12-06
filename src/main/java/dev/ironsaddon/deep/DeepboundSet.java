package dev.ironsaddon.deep;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.item.DeepboundArmorItem;
import dev.ironsaddon.siphon.UmbralSiphonEntity;
import dev.ironsaddon.registry.AddonItems;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import top.theillusivec4.curios.api.CuriosApi;

/** Deepbound set queries, and the per-piece eldritch power bonus in the dark. */
public final class DeepboundSet {
    public static final ResourceLocation DARK_BONUS = IronsAddon.id("deepbound_dark");
    public static final double DARK_BONUS_PER_PIECE = 0.05;
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private DeepboundSet() {
    }

    public static int armorPieces(LivingEntity entity) {
        int pieces = 0;
        for (EquipmentSlot slot : ARMOR) {
            if (entity.getItemBySlot(slot).getItem() instanceof DeepboundArmorItem) {
                pieces++;
            }
        }
        return pieces;
    }

    public static boolean hasCurio(LivingEntity entity, Item item) {
        return CuriosApi.getCuriosInventory(entity).flatMap(inventory -> inventory.findFirstCurio(stack -> stack.is(item))).isPresent();
    }

    /** All four armor pieces, the Echo of the Deep and the Codex of the Deep. */
    public static boolean hasFullSet(Player player) {
        return armorPieces(player) == ARMOR.length && hasCurio(player, AddonItems.ECHO_AMULET.get()) && hasCurio(player, AddonItems.DEEP_CODEX.get());
    }

    /** Block light 7 or less where the player stands, the Darkness effect, or inside an Umbral Siphon zone. */
    public static boolean inDarkness(Player player) {
        return player.level().getMaxLocalRawBrightness(player.blockPosition()) <= 7 || player.hasEffect(MobEffects.DARKNESS)
                || UmbralSiphonEntity.zoneAt(player.level(), player.position()).isPresent();
    }

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || player.tickCount % 10 != 0) {
            return;
        }
        AttributeInstance power = player.getAttribute(AttributeRegistry.ELDRITCH_SPELL_POWER);
        if (power == null) {
            return;
        }
        int pieces = armorPieces(player);
        double amount = pieces > 0 && inDarkness(player) ? DARK_BONUS_PER_PIECE * pieces : 0;
        AttributeModifier current = power.getModifier(DARK_BONUS);
        if (current != null && current.amount() == amount) {
            return;
        }
        power.removeModifier(DARK_BONUS);
        if (amount > 0) {
            power.addTransientModifier(new AttributeModifier(DARK_BONUS, amount, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }
}
