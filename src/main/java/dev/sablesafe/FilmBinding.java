package dev.sablesafe;

import net.minecraft.nbt.CompoundTag;

import java.util.HexFormat;

/** Bind the original frozen manuscript to its approved projection, not to a mutable world reference. */
public final class FilmBinding implements AutoCloseable {
    private static final ThreadLocal<FilmBinding> ACTIVE = new ThreadLocal<>();
    private static final String KEY = "sable_safenbt:projection_v1";
    private final FilmBinding previous = ACTIVE.get();
    private final String source;
    private final String plan;

    public FilmBinding(String source, String plan) {
        if (source == null || source.isBlank() || plan == null || plan.isBlank()) throw Rejection.STALE.error();
        this.source = source;
        this.plan = plan;
        ACTIVE.set(this);
    }

    public static void stamp(CompoundTag root, String source) {
        FilmBinding binding = ACTIVE.get();
        if (binding == null) return;
        if (!binding.source.equals(source)) throw Rejection.STALE.error();
        root.putString(KEY, binding.plan);
    }

    public static String expected(CompoundTag root) {
        // Uploads share this decoder. Missing = legacy; wrong type or length = invalid at print time.
        if (!root.contains(KEY)) return null;
        String value = root.getString(KEY);
        return value.length() == 64 ? value : "";
    }

    static void checkMarker(String expected) {
        if (expected == null) return;
        if (expected.length() != 64) throw Guard.invalid();
        for (int i = 0; i < expected.length(); i++)
            if (!HexFormat.isHexDigit(expected.charAt(i))) throw Guard.invalid();
    }

    static void verify(String expected, String actual) {
        if (expected != null && !expected.equals(actual)) throw Rejection.STALE.error();
    }

    @Override public void close() {
        if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous);
    }
}
