package dev.sablesafe;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import net.minecraft.nbt.*;
import org.joml.Vector3dc;
import java.io.*;
import java.security.*;
import java.util.*;

/** Stable resume key assembled in the filter pass, not a copy or serialization of the entire blueprint. */
final class PlanDigest {
    private final MessageDigest hash;
    private final DataOutputStream stream;
    private String result;

    PlanDigest() {
        try { hash = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        stream = new DataOutputStream(new BufferedOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), hash)));
        number(3); // material policy / layout schema version
        // Flags are admission policy, not content. A harmless change must not invalidate paid film.
        // Changed effective projections already differ in the records below.
    }

    private void number(long n) {
        try { stream.writeLong(n); } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private void vector(Vector3dc v) {
        number(Double.doubleToLongBits(v.x())); number(Double.doubleToLongBits(v.y())); number(Double.doubleToLongBits(v.z()));
    }
    void header(SableBlueprint bp) {
        vector(bp.origin()); number(bp.hasCanonicalBounds() ? 1 : 0); bounds(bp.rootBounds());
    }
    private void bounds(BoundingBox3d b) {
        number(Double.doubleToLongBits(b.minX())); number(Double.doubleToLongBits(b.minY())); number(Double.doubleToLongBits(b.minZ()));
        number(Double.doubleToLongBits(b.maxX())); number(Double.doubleToLongBits(b.maxY())); number(Double.doubleToLongBits(b.maxZ()));
    }
    void body(SubLevelData body) {
        number(-1); number(body.id()); number(body.sourceUuid().getMostSignificantBits()); number(body.sourceUuid().getLeastSignificantBits());
        var pose = body.relativePose();
        vector(pose.position()); vector(pose.rotationPoint()); vector(pose.scale());
        var q = pose.orientation();
        number(Double.doubleToLongBits(q.x())); number(Double.doubleToLongBits(q.y()));
        number(Double.doubleToLongBits(q.z())); number(Double.doubleToLongBits(q.w()));
        var bounds = body.localBounds();
        number(bounds.minX()); number(bounds.minY()); number(bounds.minZ());
        number(bounds.maxX()); number(bounds.maxY()); number(bounds.maxZ());
        bounds(body.anchorBounds());
        number(body.blocksOrigin().asLong());
        tag(body.extraData());
        number(body.blockPalette().size());
        for (var state : body.blockPalette()) tag(NbtUtils.writeBlockState(state));
    }
    void block(BlockData block, CompoundTag tag) {
        number(1); number(block.localPos().asLong()); number(block.paletteId());
        if (tag == null) number(0); else { number(1); tag(tag); }
    }
    void entity(EntityData entity) { number(2); vector(entity.localPos()); tag(entity.tag()); }
    void cost(dev.rew1nd.sableschematicapi.api.blueprint.survival.CostQuote quote,
              net.minecraft.core.HolderLookup.Provider registries) {
        number(3); number(quote.lines().size());
        for (var line : quote.lines()) {
            var stack = line.stack();
            number(stack.getCount());
            tag(stack.copyWithCount(1).save(registries));
        }
    }
    void tag(Tag tag) {
        try { write(tag, 0); } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private void write(Tag tag, int depth) throws IOException {
        if (depth > 128) throw Guard.invalid();
        stream.writeByte(tag.getId());
        if (tag instanceof CompoundTag c) {
            stream.writeInt(c.size());
            if (c.isEmpty()) return;
            var keys = c.getAllKeys().toArray(String[]::new);
            Arrays.sort(keys);
            for (String key : keys) { stream.writeUTF(key); write(c.get(key), depth + 1); }
        } else if (tag instanceof ListTag list) {
            stream.writeInt(list.size());
            for (Tag element : list) write(element, depth + 1);
        } else tag.write(stream);
    }
    String finish() {
        if (result != null) return result;
        try { stream.flush(); } catch (IOException e) { throw new UncheckedIOException(e); }
        return result = HexFormat.of().formatHex(hash.digest());
    }
}
