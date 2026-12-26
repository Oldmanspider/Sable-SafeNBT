package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostQuote;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostTiming;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.loading.LoadingModList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FluidCostTest {
    @BeforeAll static void setup() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Costs.registerFluids();
    }

    @Test void waterloggedBlocksKeepTheirOwnCostAndState() {
        var stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        assertTrue(Guard.keepBlock(stairs, 0));
        var quote = BlueprintBlockCostRules.quotePlacementForState(stairs, null);
        assertEquals(1, quote.lines().size());
        assertTrue(quote.lines().getFirst().stack().is(Items.OAK_STAIRS));
        assertTrue(stairs.getValue(BlockStateProperties.WATERLOGGED));
    }

    @Test void onlyLavaSourcesCostBucketsEvenWithWarmRuleCache() {
        CostQuote total = CostQuote.empty(CostTiming.IMMEDIATE_BLOCK);
        for (int pass = 0; pass < 2; pass++) {
            for (int level = 0; level <= 15; level++) {
                for (var block : List.of(Blocks.WATER, Blocks.LAVA)) {
                    var state = block.defaultBlockState().setValue(LiquidBlock.LEVEL, level);
                    assertTrue(Guard.keepBlock(state, 0));
                    assertTrue(Guard.keepBlock(state, Rules.SKIP_NO_ITEM));
                    var quote = BlueprintBlockCostRules.quotePlacementForState(state, null);
                    if (block == Blocks.LAVA && level == 0) {
                        assertEquals(1, quote.lines().size());
                        var stack = quote.lines().getFirst().stack();
                        assertTrue(stack.is(Items.LAVA_BUCKET));
                        assertEquals(1, stack.getCount());
                    } else assertTrue(quote.isEmpty(), state::toString);
                    total = total.merge(quote);
                }
            }
        }
        assertEquals(1, total.compact().lines().size());
        assertEquals(2, total.compact().lines().getFirst().stack().getCount());
    }
}
