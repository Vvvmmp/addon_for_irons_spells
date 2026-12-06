package dev.echoofthedeep.registry;

import com.mojang.serialization.Codec;
import dev.echoofthedeep.EchoOfTheDeep;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public final class AddonAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, EchoOfTheDeep.MODID);

    /** Game time until which the talisman wearer is revealed. Saved, so a relog does not end it; not kept through death. */
    public static final Supplier<AttachmentType<Long>> REVEALED_UNTIL = ATTACHMENTS.register("revealed_until",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build());

    /** Whether the player was dissolved last tick, to catch the dissolved/revealed transitions. Not saved. */
    public static final Supplier<AttachmentType<Boolean>> WAS_DISSOLVED = ATTACHMENTS.register("was_dissolved",
            () -> AttachmentType.builder(() -> false).build());

    private AddonAttachments() {
    }
}
