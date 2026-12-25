package dev.sablesafe;

final class Rules {
    static final int DYNAMIC = 1, OTHER = 2, SKIP_NO_ITEM = 4;
    static final String EMPTY = "禁止打印：过滤后没有可打印的结构";
    static final String LINKED = "禁止打印：跳过方块会破坏结构连接";
    static final String NO_ITEM = "禁止打印：蓝图包含没有物品形式的方块";
    static final String INVALID = "禁止打印：蓝图数据无效或不支持";
    static final String DENIED = "禁止打印：蓝图包含服务器禁止的方块";
    static final String UNSUPPORTED = "禁止打印：无法核算附加材料";

    private Rules() {}
}
