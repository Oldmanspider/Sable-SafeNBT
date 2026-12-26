package dev.sablesafe;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@Mod("sable_safenbt")
public final class SableSafeNBT {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue DYNAMIC = BUILDER.push("entities")
            .comment(Messages.comments("config.dynamic", "config.risk", "config.advice"))
            .define("allowDynamicStructures", false);
    private static final ModConfigSpec.BooleanValue OTHER = BUILDER
            .comment(Messages.comments("config.other", "config.other_risk"))
            .define("allowOtherEntities", false);
    private enum NoItemAction { SKIP, DENY }
    private static final ModConfigSpec.EnumValue<NoItemAction> NO_ITEM = BUILDER.pop().push("blocks")
            .comment(Messages.comments("config.no_item"))
            .defineEnum("noItemBlockAction", NoItemAction.SKIP);
    private static final ModConfigSpec CONFIG = BUILDER.pop().build();

    public SableSafeNBT(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CONFIG);
        bus.addListener(SableSafeNBT::setup);
        bus.addListener((ModConfigEvent.Reloading e) -> {
            if (e.getConfig().getSpec() == CONFIG) Guard.invalidate();
        });
        NeoForge.EVENT_BUS.addListener((TagsUpdatedEvent e) -> Guard.invalidate());
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> Guard.invalidate());
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            Costs.register();
            SafeTags.install();
        });
    }

    static int flags() {
        return (DYNAMIC.get() ? Rules.DYNAMIC : 0) | (OTHER.get() ? Rules.OTHER : 0)
                | (NO_ITEM.get() == NoItemAction.SKIP ? Rules.SKIP_NO_ITEM : 0);
    }
}
