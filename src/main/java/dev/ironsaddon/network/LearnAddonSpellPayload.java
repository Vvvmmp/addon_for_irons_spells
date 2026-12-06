package dev.ironsaddon.network;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.item.AwakenedManuscriptItem;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.registries.SoundRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: the spell picked on the Awakened Manuscript screen. */
public record LearnAddonSpellPayload(ResourceLocation spell, InteractionHand hand) implements CustomPacketPayload {
    public static final Type<LearnAddonSpellPayload> TYPE = new Type<>(IronsAddon.id("learn_addon_spell"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LearnAddonSpellPayload> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, LearnAddonSpellPayload::spell,
            ByteBufCodecs.idMapper(i -> InteractionHand.values()[i], InteractionHand::ordinal), LearnAddonSpellPayload::hand,
            LearnAddonSpellPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(LearnAddonSpellPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Player player = context.player();
            ItemStack stack = player.getItemInHand(payload.hand());
            if (!(stack.getItem() instanceof AwakenedManuscriptItem)) {
                return;
            }
            AbstractSpell spell = SpellRegistry.getSpell(payload.spell());
            if (!AwakenedManuscriptItem.learnable(player).contains(spell)) {
                return;
            }
            MagicData.getPlayerMagicData(player).getSyncedData().learnSpell(spell);
            player.displayClientMessage(Component.translatable("message.irons_addon.learned_spell", spell.getDisplayName(player)), true);
            player.level().playSound(null, player.blockPosition(), SoundRegistry.LEARN_ELDRITCH_SPELL.get(), SoundSource.PLAYERS, 1f, 1f);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        });
    }
}
