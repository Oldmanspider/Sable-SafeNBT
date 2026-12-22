package dev.sablesafe;

import java.util.Set;

final class Rules {
    static final int DYNAMIC = 1, OTHER = 2;
    static final String NO_ITEM = "禁止打印：蓝图包含没有物品形式的方块";
    static final String INVALID = "禁止打印：蓝图数据无效或不支持";
    static final String BAD_ENTITY = "禁止保存：无法识别蓝图中的实体";
    static final String DENIED = "禁止打印：蓝图包含服务器禁止的方块";
    static final String UNSUPPORTED = "禁止打印：无法核算附加材料";
    private static final String SAVE_DYNAMIC = "禁止保存：蓝图包含动态结构";
    private static final String SAVE_OTHER = "禁止保存：蓝图包含其他实体";
    private static final String PRINT_DYNAMIC = "禁止打印：蓝图包含动态结构";
    private static final String PRINT_OTHER = "禁止打印：蓝图包含其他实体";
    static final Set<String> MESSAGES = Set.of(NO_ITEM, INVALID, BAD_ENTITY, DENIED, UNSUPPORTED,
            SAVE_DYNAMIC, SAVE_OTHER, PRINT_DYNAMIC, PRINT_OTHER);

    static String reject(int flags, boolean dynamic, boolean saving) {
        if ((flags & (dynamic ? DYNAMIC : OTHER)) != 0) return null;
        if (saving) return dynamic ? SAVE_DYNAMIC : SAVE_OTHER;
        return dynamic ? PRINT_DYNAMIC : PRINT_OTHER;
    }

    private Rules() {}
}
