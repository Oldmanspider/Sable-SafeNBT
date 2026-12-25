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
            .comment("允许打印 Create 动态结构。关闭时跳过，不影响保存和普通 Sable 船体。",
                    "警告：动态结构沿用上游的材料核算，挂载库存、流体和附加材料可能未完整计费，存在刷物风险。",
                    "建议生存服务器保持关闭。开启后风险由服主自行承担。")
            .define("allowDynamicStructures", false);
    private static final ModConfigSpec.BooleanValue OTHER = BUILDER
            .comment("允许打印其他实体。关闭时仅豁免强力胶和蜂蜜胶，不影响保存。",
                    "普通实体不受 Create 方块实体 SafeNBT 保护，开启后不保证扣除对应材料。")
            .define("allowOtherEntities", false);
    private enum NoItemAction { SKIP, DENY }
    private static final ModConfigSpec.EnumValue<NoItemAction> NO_ITEM = BUILDER.pop().push("blocks")
            .comment("无物品形式方块：SKIP 仅跳过该方块，DENY 拒绝整张蓝图。服务器禁建标签始终生效。")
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
