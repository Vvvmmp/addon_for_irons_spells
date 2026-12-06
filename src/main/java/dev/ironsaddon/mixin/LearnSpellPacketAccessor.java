package dev.ironsaddon.mixin;

import io.redspace.ironsspellbooks.network.spells.LearnSpellPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = LearnSpellPacket.class, remap = false)
public interface LearnSpellPacketAccessor {
    @Accessor("spell")
    String irons_addon$spell();
}
