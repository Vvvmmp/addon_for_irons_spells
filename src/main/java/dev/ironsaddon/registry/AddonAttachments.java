package dev.ironsaddon.registry;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.burrow.Burrow;
import dev.ironsaddon.cocoon.Cocoon;
import dev.ironsaddon.ritual.RitualHandler;
import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public final class AddonAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, IronsAddon.MODID);

    /** Kill XP gathered by a ritual, kept on its centre pedestal. */
    public static final Supplier<AttachmentType<RitualHandler.Progress>> RITUAL_PROGRESS = ATTACHMENTS.register("ritual_progress",
            () -> AttachmentType.builder(() -> RitualHandler.Progress.NONE).serialize(RitualHandler.Progress.CODEC).build());
    /** Game time until which the Deepbound wearer is revealed. Not saved, not kept through death. */
    public static final Supplier<AttachmentType<Long>> REVEALED_UNTIL = ATTACHMENTS.register("revealed_until",
            () -> AttachmentType.builder(() -> 0L).build());

    /** Whether the player was dissolved last tick, to catch the dissolved/revealed transitions. Not saved. */
    public static final Supplier<AttachmentType<Boolean>> WAS_DISSOLVED = ATTACHMENTS.register("was_dissolved",
            () -> AttachmentType.builder(() -> false).build());

    /** The caster's live Hollow Vessel, so a new cast replaces it. Not saved. */
    public static final Supplier<AttachmentType<Optional<UUID>>> VESSEL = ATTACHMENTS.register("vessel",
            () -> AttachmentType.<Optional<UUID>>builder(Optional::empty).build());

    /** A mob's noAi / noGravity / invulnerable from before Stasis, restored when it ends. Saved with the mob. */
    public static final Supplier<AttachmentType<Cocoon.StasisPrev>> STASIS_PREV = ATTACHMENTS.register("stasis_prev",
            () -> AttachmentType.builder(() -> new Cocoon.StasisPrev(false, false, false)).serialize(Cocoon.StasisPrev.CODEC).build());

    /** Where the player last stood on the ground (checked each second), for a cocoon released by a void death. Not saved. */
    public static final Supplier<AttachmentType<Optional<Vec3>>> LAST_SAFE_POS = ATTACHMENTS.register("last_safe_pos",
            () -> AttachmentType.<Optional<Vec3>>builder(Optional::empty).build());

    /** Abyssal Discord: the caster of a mob's Madness. Saved with the mob. */
    public static final Supplier<AttachmentType<Optional<UUID>>> MADNESS_CASTER = ATTACHMENTS.register("madness_caster",
            () -> AttachmentType.<Optional<UUID>>builder(Optional::empty)
                    .serialize(UUIDUtil.CODEC.listOf().xmap(list -> list.stream().findFirst(), opt -> opt.stream().toList())).build());
    /** Madness generation: 0 from the cast, 1 from a death-burst infection (which does not infect further). Saved. */
    public static final Supplier<AttachmentType<Integer>> MADNESS_GEN = ATTACHMENTS.register("madness_gen",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).build());
    /** The spell level of a mob's Madness, for its death burst. Saved. */
    public static final Supplier<AttachmentType<Integer>> MADNESS_LEVEL = ATTACHMENTS.register("madness_level",
            () -> AttachmentType.builder(() -> 1).serialize(Codec.INT).build());
    /** A mad brain mob just landed a melee hit: scale its ATTACK_COOLING_DOWN next tick. Not saved. */
    public static final Supplier<AttachmentType<Boolean>> MADNESS_COOLDOWN_PENDING = ATTACHMENTS.register("madness_cooldown_pending",
            () -> AttachmentType.builder(() -> false).build());

    /** Deep Burrow: the live dive. Present = burrowed. Not saved: a logout ends the dive first. */
    public static final Supplier<AttachmentType<Burrow.BurrowState>> BURROW = ATTACHMENTS.register("burrow",
            () -> AttachmentType.builder(() -> new Burrow.BurrowState(0, Vec3.ZERO, 1, 0, false)).build());

    private AddonAttachments() {
    }
}
