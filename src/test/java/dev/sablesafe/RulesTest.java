package dev.sablesafe;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RulesTest {
    @Test void independentSwitchesOnSaveAndPrint() {
        for (boolean saving : new boolean[]{true,false}) {
            for (int flags = 0; flags <= 3; flags++) {
                for (boolean dynamic : new boolean[]{true,false}) {
                    String message = Rules.reject(flags, dynamic, saving);
                    boolean allowed = dynamic ? flags == 1 || flags == 3 : flags >= 2;
                    if (allowed) assertNull(message);
                    else assertEquals("禁止" + (saving ? "保存" : "打印") + "：蓝图包含" +
                            (dynamic ? "动态结构" : "其他实体"), message);
                }
            }
        }
    }
    @Test void publicMessages() {
        assertEquals("禁止打印：蓝图包含没有物品形式的方块", Rules.NO_ITEM);
        assertFalse(Guard.isRejection("untrusted error"));
        assertFalse(Guard.isRejection(null));
        assertTrue(Guard.isRejection(Rules.NO_ITEM));
    }
    @Test void cacheKeyIncludesPolicyAndDimension() {
        Object world = new Object();
        var plan = new Guard.Plan(2, 1, world, null, Rules.NO_ITEM);
        assertTrue(plan.matches(2, 1, world));
        assertFalse(plan.matches(2, 1, new Object()));
        assertFalse(plan.matches(2, 3, world));
        assertFalse(plan.matches(3, 1, world));
    }
}
