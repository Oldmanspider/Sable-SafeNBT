package dev.sablesafe;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import net.minecraft.server.level.ServerLevel;

/** Only active for a synchronous upload, never for ordinary inspection, previews or film freezing. */
public final class EntryUploadContext implements AutoCloseable {
    private static final ThreadLocal<EntryUploadContext> CURRENT = new ThreadLocal<>();
    private final EntryUploadContext previous = CURRENT.get();
    private final ServerLevel level;
    private String acceptedHash;
    private String error;

    public EntryUploadContext(ServerLevel level) {
        this.level = level;
        CURRENT.set(this);
    }

    public static void checkManuscript(String hash, SableBlueprint blueprint) {
        EntryUploadContext upload = CURRENT.get();
        // finishUpload and commit both inspect the same file in the no-overwrite path.
        if (upload == null || hash.equals(upload.acceptedHash)) return;
        upload.error = Guard.check(upload.level, blueprint, true);
        if (upload.error != null) throw new IllegalArgumentException(upload.error);
        upload.acceptedHash = hash;
    }

    public static void rejectTable(String error) {
        EntryUploadContext upload = CURRENT.get();
        if (upload != null) upload.error = error;
    }

    public static String reasonOr(String fallback) {
        EntryUploadContext upload = CURRENT.get();
        return upload != null && upload.error != null ? upload.error : fallback;
    }

    @Override
    public void close() {
        if (previous == null) CURRENT.remove();
        else CURRENT.set(previous);
    }
}
