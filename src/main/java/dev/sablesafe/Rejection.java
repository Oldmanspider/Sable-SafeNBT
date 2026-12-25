package dev.sablesafe;

/** Strings are presentation only, except at upstream APIs which return text instead of a reason. */
enum Rejection {
    INVALID(Rules.INVALID), NO_ITEM(Rules.NO_ITEM), EMPTY(Rules.EMPTY),
    DENIED(Rules.DENIED), LINKED(Rules.LINKED), UNSUPPORTED(Rules.UNSUPPORTED),
    PART("禁止打印：机械连接部件缺失或配对无效"), STALE("蓝图规则已变化，请重新开始打印");

    final String text;
    Rejection(String text) { this.text = text; }
    Failure error() { return new Failure(this); }
    static final class Failure extends IllegalArgumentException {
        final Rejection reason;
        private Failure(Rejection reason) { super(reason.text); this.reason = reason; }
    }
}
