package dev.sablesafe;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RulesTest {
    @Test void publicMessages() {
        assertEquals("禁止打印：蓝图包含没有物品形式的方块", Rules.NO_ITEM);
        assertFalse(Guard.isRejection("untrusted error"));
        assertFalse(Guard.isRejection(null));
        assertTrue(Guard.isRejection(Rules.NO_ITEM));
    }
    @Test void cacheKeyIncludesPolicyAndDimension() {
        Object world = new Object();
        var plan = new Guard.Plan(2, 1, world, null, Rejection.NO_ITEM, "", false, null, java.util.Set.of());
        assertFalse(plan.matches(2, 1 | Rules.SKIP_NO_ITEM, world));
        assertTrue(plan.matches(2, 1, world));
        assertFalse(plan.matches(2, 1, new Object()));
        assertFalse(plan.matches(2, 3, world));
        assertFalse(plan.matches(3, 1, world));
    }
}
