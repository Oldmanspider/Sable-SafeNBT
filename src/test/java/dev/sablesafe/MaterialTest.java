package dev.sablesafe;

import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import dev.rew1nd.sableschematicapi.survival.BlueprintCannonMaterialSource;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class MaterialTest {
    @BeforeAll static void init() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
    }

    @Test void strictQuoteUsesSameComponentsWhenActuallyExtracted() throws Exception {
        var stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("test"));
        var req = new ItemRequirement(new ItemRequirement.StrictNbtStackRequirement(stack, ItemRequirement.ItemUseType.CONSUME));
        var quote = Costs.convert(req.union(req));
        assertEquals(1, quote.lines().size());
        var required = quote.lines().getFirst().stack();
        assertEquals(2, required.getCount());
        var inventory = new ItemStackHandler(2);
        inventory.setStackInSlot(0, new ItemStack(Items.PAPER, 5));
        var ctor = Class.forName("dev.rew1nd.sableschematicapi.survival.BlueprintCannonMaterialSources$ItemHandlerMaterialSource")
                .getDeclaredConstructor(IItemHandler.class);
        ctor.setAccessible(true);
        var source = (BlueprintCannonMaterialSource)ctor.newInstance(inventory);
        assertEquals(0, source.available(required));
        inventory.setStackInSlot(1, stack.copyWithCount(3));
        assertEquals(3, source.available(required));
        assertEquals(2, source.consume(required, required.getCount()));
        assertEquals(5, inventory.getStackInSlot(0).getCount());
        assertEquals(1, inventory.getStackInSlot(1).getCount());
    }

    @Test void unsupportedRequirementCannotBecomeFree() {
        assertThrows(Rejection.Failure.class, () -> Costs.convert(ItemRequirement.INVALID));
        assertThrows(Rejection.Failure.class, () -> Costs.convert(new ItemRequirement(ItemRequirement.ItemUseType.DAMAGE, Items.SHEARS)));
        assertTrue(Costs.convert(ItemRequirement.NONE).isEmpty());
    }
}
