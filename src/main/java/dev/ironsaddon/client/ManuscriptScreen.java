package dev.ironsaddon.client;

import dev.ironsaddon.item.AwakenedManuscriptItem;
import dev.ironsaddon.network.LearnAddonSpellPayload;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** Lists the addon spells the player can still learn; a click sends the choice to the server. */
public class ManuscriptScreen extends Screen {
    private static final int ROW_WIDTH = 200;
    private static final int ROW_HEIGHT = 24;

    private final InteractionHand hand;

    public ManuscriptScreen(InteractionHand hand) {
        super(Component.translatable("item.irons_addon.awakened_manuscript"));
        this.hand = hand;
    }

    @Override
    protected void init() {
        List<AbstractSpell> spells = AwakenedManuscriptItem.learnable(Minecraft.getInstance().player);
        int top = Math.max(30, (height - spells.size() * ROW_HEIGHT) / 2);
        for (int i = 0; i < spells.size(); i++) {
            AbstractSpell spell = spells.get(i);
            Button button = new SpellButton((width - ROW_WIDTH) / 2, top + i * ROW_HEIGHT, spell, b -> {
                PacketDistributor.sendToServer(new LearnAddonSpellPayload(spell.getSpellResource(), hand));
                onClose();
            });
            button.setTooltip(Tooltip.create(Component.translatable(spell.getSpellResource().toLanguageKey("spell") + ".guide")));
            addRenderableWidget(button);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 15, 0xFFFFFF);
    }

    private static class SpellButton extends Button {
        private final AbstractSpell spell;

        SpellButton(int x, int y, AbstractSpell spell, OnPress onPress) {
            super(x, y, ROW_WIDTH, ROW_HEIGHT - 2, Component.empty(), onPress, DEFAULT_NARRATION);
            this.spell = spell;
            setMessage(spell.getDisplayName(Minecraft.getInstance().player));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            graphics.blit(spell.getSpellIconResource(), getX() + 3, getY() + 3, 0, 0, 16, 16, 16, 16);
        }

        @Override
        public void renderString(GuiGraphics graphics, net.minecraft.client.gui.Font font, int color) {
            renderScrollingString(graphics, font, 2, color);
        }
    }
}
