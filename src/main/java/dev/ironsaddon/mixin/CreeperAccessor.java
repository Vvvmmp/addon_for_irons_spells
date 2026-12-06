package dev.ironsaddon.mixin;

import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The creeper's fuse, so Stasis can reset it. */
@Mixin(Creeper.class)
public interface CreeperAccessor {
    @Accessor("swell")
    int irons_addon$getSwell();

    @Accessor("swell")
    void irons_addon$setSwell(int swell);

    @Accessor("oldSwell")
    void irons_addon$setOldSwell(int oldSwell);
}
