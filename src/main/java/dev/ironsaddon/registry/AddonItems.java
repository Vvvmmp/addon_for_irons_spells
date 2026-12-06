package dev.ironsaddon.registry;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.item.AwakenedManuscriptItem;
import dev.ironsaddon.item.DeepCodexItem;
import dev.ironsaddon.item.EchoOfTheDeepAmulet;
import dev.ironsaddon.item.DeepboundArmorItem;
import io.redspace.ironsspellbooks.item.UpgradeOrbItem;
import io.redspace.ironsspellbooks.item.armor.UpgradeOrbType;
import io.redspace.ironsspellbooks.registries.ComponentRegistry;
import io.redspace.ironsspellbooks.registries.UpgradeOrbTypeRegistry;
import net.minecraft.resources.ResourceKey;
import dev.ironsaddon.item.SculkSyphonItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class AddonItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(IronsAddon.MODID);

    public static final DeferredItem<DeepboundArmorItem> DEEPBOUND_MASK = armor("deepbound_mask", ArmorItem.Type.HELMET);
    public static final DeferredItem<DeepboundArmorItem> DEEPBOUND_ROBE = armor("deepbound_robe", ArmorItem.Type.CHESTPLATE);
    public static final DeferredItem<DeepboundArmorItem> DEEPBOUND_LEGGINGS = armor("deepbound_leggings", ArmorItem.Type.LEGGINGS);
    public static final DeferredItem<DeepboundArmorItem> DEEPBOUND_BOOTS = armor("deepbound_boots", ArmorItem.Type.BOOTS);

    public static final DeferredItem<SculkSyphonItem> SCULK_SYPHON = ITEMS.register("sculk_syphon",
            () -> new SculkSyphonItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));
    public static final DeferredItem<Item> CONDENSED_ECHO = ITEMS.registerSimpleItem("condensed_echo", new Item.Properties().rarity(Rarity.EPIC));
    public static final DeferredItem<Item> DEEPBOUND_WEAVE = ITEMS.registerSimpleItem("deepbound_weave", new Item.Properties().rarity(Rarity.EPIC));
    public static final DeferredItem<Item> DEEPBONE_INGOT = ITEMS.registerSimpleItem("deepbone_ingot", new Item.Properties().rarity(Rarity.EPIC).fireResistant());
    public static final DeferredItem<AwakenedManuscriptItem> AWAKENED_MANUSCRIPT = ITEMS.register("awakened_manuscript",
            () -> new AwakenedManuscriptItem(new Item.Properties().stacksTo(16).rarity(Rarity.EPIC)));
    public static final DeferredItem<DeepCodexItem> DEEP_CODEX = ITEMS.register("deep_codex", DeepCodexItem::new);
    public static final ResourceKey<UpgradeOrbType> ELDRITCH_POWER_ORB = ResourceKey.create(UpgradeOrbTypeRegistry.UPGRADE_ORB_REGISTRY_KEY, IronsAddon.id("eldritch_power"));
    public static final DeferredItem<UpgradeOrbItem> CORRUPTED_UPGRADE_ORB = ITEMS.register("corrupted_upgrade_orb",
            () -> new UpgradeOrbItem(new Item.Properties().rarity(Rarity.EPIC).fireResistant().component(ComponentRegistry.UPGRADE_ORB_TYPE, ELDRITCH_POWER_ORB)));
    public static final DeferredItem<EchoOfTheDeepAmulet> ECHO_AMULET = ITEMS.register("echo_of_the_deep", EchoOfTheDeepAmulet::new);

    private AddonItems() {
    }

    private static DeferredItem<DeepboundArmorItem> armor(String name, ArmorItem.Type type) {
        return ITEMS.register(name, () -> new DeepboundArmorItem(type,
                new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC).durability(type.getDurability(37))));
    }

    public static void addToTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(DEEPBOUND_MASK.get());
            event.accept(DEEPBOUND_ROBE.get());
            event.accept(DEEPBOUND_LEGGINGS.get());
            event.accept(DEEPBOUND_BOOTS.get());
            event.accept(DEEP_CODEX.get());
            event.accept(ECHO_AMULET.get());
        }
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(SCULK_SYPHON.get());
            event.accept(CONDENSED_ECHO.get());
            event.accept(DEEPBOUND_WEAVE.get());
            event.accept(DEEPBONE_INGOT.get());
            event.accept(AWAKENED_MANUSCRIPT.get());
            event.accept(CORRUPTED_UPGRADE_ORB.get());
        }
    }
}
