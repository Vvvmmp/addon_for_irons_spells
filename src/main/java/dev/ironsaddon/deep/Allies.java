package dev.ironsaddon.deep;

import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.Tags;

import java.util.UUID;

/** Who sides with a player, who is a boss and whose creature belongs to someone else. */
public final class Allies {
    private Allies() {
    }

    /** The player's own summons, pets and teammates. */
    public static boolean sidesWith(Mob mob, Player owner) {
        return mob.isAlliedTo(owner)
                || mob instanceof IMagicSummon summon && owner.equals(summon.getSummoner())
                || mob instanceof OwnableEntity pet && owner.equals(pet.getOwner());
    }

    /** {@code c:bosses}, the Warden, the Ender Dragon, the Wither and the Elder Guardian. */
    public static boolean isBoss(Entity entity) {
        EntityType<?> type = entity.getType();
        return type.is(Tags.EntityTypes.BOSSES) || type == EntityType.WARDEN || type == EntityType.ENDER_DRAGON
                || type == EntityType.WITHER || type == EntityType.ELDER_GUARDIAN;
    }

    /** An ISS summon of another summoner, or a pet with an owner (online or not) other than {@code player}. */
    public static boolean isOwnedByOther(Entity entity, Player player) {
        if (entity instanceof IMagicSummon summon) {
            Entity summoner = summon.getSummoner();
            if (summoner != null && !summoner.equals(player)) {
                return true;
            }
        }
        if (entity instanceof OwnableEntity pet) {
            UUID owner = pet.getOwnerUUID();
            return owner != null && !owner.equals(player.getUUID());
        }
        return false;
    }
}
