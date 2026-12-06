package dev.ironsaddon.mixin;

import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The melee cooldown, so Madness can shorten it (vanilla melee ignores the attack-speed attribute). */
@Mixin(MeleeAttackGoal.class)
public interface MeleeAttackGoalAccessor {
    @Accessor("ticksUntilNextAttack")
    int irons_addon$getTicksUntilNextAttack();

    @Accessor("ticksUntilNextAttack")
    void irons_addon$setTicksUntilNextAttack(int ticks);

    @Invoker("getAttackInterval")
    int irons_addon$getAttackInterval();
}
