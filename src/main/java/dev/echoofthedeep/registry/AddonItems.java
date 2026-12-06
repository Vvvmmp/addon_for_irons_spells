package dev.echoofthedeep.registry;

import dev.echoofthedeep.EchoOfTheDeep;
import dev.echoofthedeep.item.EchoOfTheDeepAmulet;
import io.redspace.ironsspellbooks.registries.CreativeTabRegistry;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class AddonItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(EchoOfTheDeep.MODID);

    public static final DeferredItem<EchoOfTheDeepAmulet> ECHO_AMULET = ITEMS.register("echo_of_the_deep", EchoOfTheDeepAmulet::new);

    private AddonItems() {
    }

    public static void addToTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT
                || event.getTabKey() == CreativeTabRegistry.EQUIPMENT_TAB.getKey()) {
            event.accept(ECHO_AMULET.get());
        }
    }
}
