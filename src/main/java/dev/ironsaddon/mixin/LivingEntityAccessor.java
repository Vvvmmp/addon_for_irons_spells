package dev.ironsaddon.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The last damage source, so a Madness burst does not keep refilling a brain mob's HURT_BY memories. */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
    @Accessor("lastDamageSource")
    void irons_addon$setLastDamageSource(DamageSource source);
}
