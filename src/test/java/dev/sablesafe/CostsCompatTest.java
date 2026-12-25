package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBlockCostRule;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostQuote;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostSeverity;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostTiming;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CostsCompatTest {
    private static List<BlueprintBlockCostRule> rules() throws Exception {
        Class<?> type = Class.forName("dev.sablesafe.Costs$Rule");
        return Arrays.stream(type.getEnumConstants()).map(BlueprintBlockCostRule.class::cast).toList();
    }

    @Test void sableRulesDoNotChargeNbtAgainOrDowngradeAnUpstreamDenial() throws Exception {
        var rules = rules();
        assertFalse(rules.isEmpty());
        for (BlueprintBlockCostRule rule : rules) {
            CostQuote nbt = rule.quoteNbtLoad(null, null);
            assertTrue(nbt.isEmpty(), rule.id().toString());
            assertEquals(CostTiming.COMMIT, nbt.timing(), rule.id().toString());
            assertEquals(CostSeverity.NORMAL, nbt.severity(), rule.id().toString());
        }

        Method deniedFactory;
        try {
            deniedFactory = CostQuote.class.getMethod("denied", CostTiming.class);
        } catch (NoSuchMethodException unavailableBeforeOneZeroThree) {
            return;
        }
        CostQuote denied = (CostQuote) deniedFactory.invoke(null, CostTiming.COMMIT);
        assertTrue(denied.isEmpty());
        assertEquals(CostSeverity.DENY, denied.severity());
        for (BlueprintBlockCostRule rule : rules) {
            CostQuote combined = denied.merge(rule.quoteNbtLoad(null, null));
            assertEquals(CostSeverity.DENY, combined.severity(), rule.id().toString());
            assertTrue(combined.isEmpty(), rule.id().toString());
        }
    }
}
