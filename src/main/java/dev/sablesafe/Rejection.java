package dev.sablesafe;

/** Strings are presentation only, except at upstream APIs which return text instead of a reason. */
enum Rejection {
    INVALID, NO_ITEM, EMPTY, DENIED, LINKED, UNSUPPORTED, PART, STALE;

    final String key = "error." + name().toLowerCase(java.util.Locale.ROOT);
    final String text = Messages.english(key);
    Failure error() { return new Failure(this); }
    static final class Failure extends IllegalArgumentException {
        final Rejection reason;
        private Failure(Rejection reason) { super(reason.text); this.reason = reason; }
    }
}
