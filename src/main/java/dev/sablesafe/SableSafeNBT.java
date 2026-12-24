package dev.sablesafe;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@Mod("sable_safenbt")
public final class SableSafeNBT {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue DYNAMIC = BUILDER.push("entities")
            .comment("允许保存和打印 Create 动态结构（不是 Sable 船体本身）")
            .define("allowDynamicStructures", false);
    private static final ModConfigSpec.BooleanValue OTHER = BUILDER
            .comment("允许保存和打印其他实体。它们不受 Create 方块实体 SafeNBT 保护。")
            .define("allowOtherEntities", false);
    private static final ModConfigSpec CONFIG;
    private static final ModConfigSpec.BooleanValue DIAGNOSTIC_LOG;

    static {
        BUILDER.pop();
        DIAGNOSTIC_LOG = BUILDER.push("diagnostics")
                .comment("在服务端日志中记录预检异常的堆栈。异常文本来自第三方实现，可能包含玩家输入，仅在排障时开启。")
                .define("logPreflightFailures", false);
        CONFIG = BUILDER.pop().build();
    }

    public SableSafeNBT(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CONFIG);
        bus.addListener(SableSafeNBT::setup);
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
        return (DYNAMIC.get() ? Rules.DYNAMIC : 0) | (OTHER.get() ? Rules.OTHER : 0);
    }

    static boolean diagnosticLogging() {
        return DIAGNOSTIC_LOG.get();
    }
}
