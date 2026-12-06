package dev.ironsaddon.cocoon;

import io.redspace.ironsspellbooks.api.spells.ICastDataSerializable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * The carried mob, kept on Stasis Cocoon's ISS recast: saved with the player's recasts, so the mob lives as data.
 * The client only gets the mob's entity type.
 */
public class CocoonCastData implements ICastDataSerializable {
    /** The whole mob (with its type id); null once released. Server only. */
    @Nullable
    public CompoundTag mob;
    /** The carried mob's type, as the client knows it. */
    @Nullable
    public ResourceLocation clientType;
    /** Where the recast aimed, set by the recast just before ISS finishes the recast. Not saved. */
    @Nullable
    Vec3 releaseAt;

    @Nullable
    public Vec3 releaseAt() {
        return releaseAt;
    }

    public CocoonCastData() {
    }

    public CocoonCastData(CompoundTag mob) {
        this.mob = mob;
    }

    @Override
    public void reset() {
        mob = null;
    }

    @Override
    public void writeToBuffer(FriendlyByteBuf buffer) {
        ResourceLocation type = mob == null || !mob.contains("id") ? null : ResourceLocation.tryParse(mob.getString("id"));
        buffer.writeBoolean(type != null);
        if (type != null) {
            buffer.writeResourceLocation(type);
        }
    }

    @Override
    public void readFromBuffer(FriendlyByteBuf buffer) {
        clientType = buffer.readBoolean() ? buffer.readResourceLocation() : null;
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        if (mob != null) {
            tag.put("mob", mob);
        }
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
        mob = nbt.contains("mob", CompoundTag.TAG_COMPOUND) ? nbt.getCompound("mob") : null;
    }
}
