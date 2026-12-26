package dev.sablesafe;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.BlockData;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.SubLevelData;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** One instance per preflight. Both quotation and placement use the returned bodies. */
final class BlockFilter {
    private static final byte KEEP = 1, SKIP = 2;
    private final int flags;
    private int skipped;
    private Object2IntLinkedOpenHashMap<Block> skippedTypes;
    private final Map<Integer, LongOpenHashSet> removed = new HashMap<>();
    private final Set<Integer> emptyIds = new HashSet<>();
    private final Set<UUID> emptyUuids = new HashSet<>();
    private final MechanicalParts parts = new MechanicalParts();
    private final PlanDigest digest;

    BlockFilter(int flags) { this.flags = flags; digest = new PlanDigest(); }
    int skipped() { return skipped; }

    // Count during the existing pass. Even after reaching the limit, keep counting listed types.
    private void skip(BlockState state) {
        skipped++;
        if (skippedTypes == null) skippedTypes = new Object2IntLinkedOpenHashMap<>(Messages.Notice.LIMIT);
        Block block = state.getBlock();
        if (skippedTypes.size() < Messages.Notice.LIMIT || skippedTypes.containsKey(block)) skippedTypes.addTo(block, 1);
    }

    List<Messages.SkippedBlock> details() {
        if (skippedTypes == null) return List.of();
        var details = new ArrayList<Messages.SkippedBlock>(skippedTypes.size());
        for (var entry : skippedTypes.object2IntEntrySet()) {
            details.add(new Messages.SkippedBlock(entry.getKey(), entry.getIntValue()));
        }
        return details;
    }

    void header(dev.rew1nd.sableschematicapi.blueprint.SableBlueprint bp) { digest.header(bp); }
    MapperLinks mapperLinks(List<SubLevelData> bodies) { return new MapperLinks(digest, bodies, flags); }
    String fingerprint() { return digest.finish(); }
    Set<Integer> deferredBodies() { return parts.deferredBodies(); }

    List<SubLevelData> apply(List<SubLevelData> input, CompoundTag extra, EntityFilter entities,
            BiFunction<SubLevelData, BlockData, CompoundTag> project, Consumer<CompoundTag> dynamic) {
        var output = new ArrayList<SubLevelData>(input.size());
        var ids = new HashSet<Integer>();
        var uuids = new HashSet<UUID>();
        digest.tag(extra);
        for (var body : input) {
            if (!ids.add(body.id()) || !uuids.add(body.sourceUuid())) throw Guard.invalid();
            var palette = body.blockPalette();
            byte[] decisions = new byte[palette.size()];
            var kinds = new MechanicalParts.Kind[palette.size()];
            boolean mechanical = false;
            for (int i = 0; i < palette.size(); i++) {
                kinds[i] = MechanicalParts.kind(palette.get(i));
                mechanical |= kinds[i] != null;
            }
            var seen = mechanical ? new LongOpenHashSet(Math.min(4096, body.blocks().size())) : null;
            var tags = new ArrayList<CompoundTag>(Math.min(256, body.blockEntities().size()));
            var source = body.blocks();
            digest.body(body);
            // Copy only the prefix preceding the first change. Never remove from the middle of a list.
            List<BlockData> edits = null;
            boolean printable = false;
            boolean ordinary = false;
            LongOpenHashSet dropped = null;
            for (int pos = 0; pos < source.size(); pos++) {
                var block = source.get(pos);
                int id = block.paletteId();
                if (id < 0 || id >= decisions.length) throw Guard.invalid();
                if (seen != null) {
                    BlockPos at = block.localPos();
                    long packed = at.asLong();
                    if (BlockPos.getX(packed) != at.getX() || BlockPos.getY(packed) != at.getY()
                            || BlockPos.getZ(packed) != at.getZ() || !seen.add(packed)) throw Guard.invalid();
                }
                if (decisions[id] == 0) {
                    if (!body.isPaletteAvailable(id)) throw Guard.invalid();
                    decisions[id] = Guard.keepBlock(palette.get(id), flags) ? KEEP : SKIP;
                }
                if (decisions[id] == SKIP) {
                    if (edits == null) edits = prefix(source, pos);
                    if (dropped == null) dropped = removed.computeIfAbsent(body.id(), k -> new LongOpenHashSet());
                    dropped.add(block.localPos().asLong());
                    skip(palette.get(id));
                    continue;
                }
                var kind = kinds[id];
                if (!ordinary && !palette.get(id).isAir()) {
                    printable = true;
                    ordinary = kind == null || !kind.auxiliary;
                }
                CompoundTag safe = null;
                if (block.hasBlockEntityData()) {
                    if (block.blockEntityDataId() >= body.blockEntities().size()) throw Guard.invalid();
                    // Simulated's getBoolean/putBoolean round trip otherwise turns missing or nonbinary input into a role.
                    if (kind == MechanicalParts.Kind.SPRING)
                        MechanicalParts.springController(body.blockEntities().get(block.blockEntityDataId()));
                    safe = project.apply(body, block);
                    int index = safe == null ? BlockData.NO_BLOCK_ENTITY_DATA : tags.size();
                    if (safe != null) tags.add(safe);
                    if (index != block.blockEntityDataId()) {
                        if (edits == null) edits = prefix(source, pos);
                        block = new BlockData(block.localPos(), id, index);
                    }
                }
                if (kind != null) parts.record(kind, body.id(), body.sourceUuid(), block.localPos(), palette.get(id), safe);
                digest.block(block, safe);
                if (edits != null) edits.add(block);
            }
            var retained = entities.select(body.entities());
            if (!printable) {
                if (!retained.isEmpty() || !body.extraData().isEmpty()) throw linked();
                emptyIds.add(body.id());
                emptyUuids.add(body.sourceUuid());
                removed.remove(body.id());
                continue;
            }
            if (!ordinary) parts.deferBody(body.id());
            if (edits == null && body.blockEntities().isEmpty() && body.entities().isEmpty()) {
                output.add(body);
                continue;
            }
            // Photomancy deep-copies entity tags in this constructor; only edit the copies.
            var copy = new SubLevelData(body.id(), body.sourceUuid(), body.relativePose(), body.localBounds(),
                    body.anchorBounds(), body.blocksOrigin(), palette, body.rawBlockPalette(), body.unavailablePaletteIds(),
                    edits == null ? source : edits, tags, retained, body.extraData(), body.name());
            for (var entity : copy.entities()) {
                entities.filterPassengers(entity.tag(), 0);
                dynamic.accept(entity.tag());
                digest.entity(entity);
            }
            output.add(copy);
        }
        if (output.isEmpty()) throw Rejection.EMPTY.error();
        parts.verify(extra);
        if (!removed.isEmpty() || !emptyIds.isEmpty()) {
            checkReferences(extra);
            for (var body : output) {
                checkReferences(body.extraData());
                for (var entity : body.entities()) {
                    // Anchor is a transform origin, not necessarily an occupied cell.
                    checkRef(entity.tag().getCompound("Contraption"), "sable_schematic_api:aviate_target");
                }
            }
        }
        return output;
    }

    private static List<BlockData> prefix(List<BlockData> source, int size) {
        var edits = new ArrayList<BlockData>(size);
        for (int i = 0; i < size; i++) edits.add(source.get(i));
        return edits;
    }

    private void checkRef(CompoundTag tag, String key) {
        if (!tag.contains(key)) return;
        var ref = MechanicalParts.reference(tag, key);
        var positions = removed.get(ref.subLevelId());
        if (emptyIds.contains(ref.subLevelId()) || (positions != null && positions.contains(ref.localPos().asLong())))
            throw linked();
    }

    // Only inspect known references, not arbitrary vectors, UUIDs or user-defined names.
    private void checkReferences(CompoundTag extra) {
        if (extra.isEmpty()) return;
        for (Tag t : entries(extra.getCompound("sable_schematic_api:simulated/rope_strand"), "ropes")) {
            var rope = (CompoundTag)t;
            checkRef(rope, "owner_ref");
            for (Tag part : entries(rope, "attachments")) {
                var a = (CompoundTag)part;
                checkRef(a, "block_ref");
                if (a.hasUUID("sub_level_uuid") && emptyUuids.contains(a.getUUID("sub_level_uuid"))) throw linked();
            }
        }
        for (Tag t : entries(extra.getCompound("sable_schematic_api:drivebywire/wires"), "connections")) {
            checkRef((CompoundTag)t, "source_ref"); checkRef((CompoundTag)t, "sink_ref");
        }
        for (Tag t : entries(extra.getCompound("sable_schematic_api:aeronautics/hot_air_balloons"), "balloons"))
            checkRef((CompoundTag)t, "controller_ref");
        for (Tag t : entries(extra.getCompound("sable_schematic_api:create/super_glue"), "glue")) {
            var glue = (CompoundTag)t;
            if (glue.contains("sub_level_id", Tag.TAG_INT) && emptyIds.contains(glue.getInt("sub_level_id"))) throw linked();
        }
        for (Tag t : entries(extra.getCompound("sable_schematic_api:aviate/attachments"), "entries"))
            checkRef((CompoundTag)t, "host");
        for (Tag t : entries(extra.getCompound("sable_schematic_api:aviate/network"), "nodes")) {
            var node = (CompoundTag)t;
            checkRef(node, "host"); checkRef(node, "plate");
            for (Tag split : entries(node, "splits")) checkRef((CompoundTag)split, "ref");
        }
    }

    static ListTag entries(CompoundTag group, String key) {
        if (!group.contains(key)) return new ListTag();
        if (!(group.get(key) instanceof ListTag list) || (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND))
            throw Guard.invalid();
        return list;
    }

    void dynamic(CompoundTag contraption, HolderGetter<Block> lookup,
                 BiFunction<BlockState, CompoundTag, CompoundTag> project) {
        var data = contraption.getCompound("Blocks");
        var palette = data.getList("Palette", Tag.TAG_COMPOUND);
        var list = data.getList("BlockList", Tag.TAG_COMPOUND);
        if (palette.isEmpty() || list.isEmpty()) throw Guard.invalid();
        var states = new BlockState[palette.size()];
        boolean[] denied = new boolean[states.length];
        var positions = new LongOpenHashSet(Math.min(4096, list.size()));
        LongOpenHashSet dropped = null;
        int kept = 0;
        boolean printable = false;
        for (int i = 0; i < list.size(); i++) {
            var block = list.getCompound(i);
            int id = block.getInt("State");
            if (!block.contains("State", Tag.TAG_INT) || id < 0 || id >= states.length
                    || !block.contains("Pos", Tag.TAG_LONG) || !positions.add(block.getLong("Pos"))) throw Guard.invalid();
            if (states[id] == null) {
                var rawState = palette.getCompound(id);
                states[id] = NbtUtils.readBlockState(lookup, rawState);
                if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(states[id].getBlock())
                        .equals(net.minecraft.resources.ResourceLocation.tryParse(rawState.getString("Name")))) throw Guard.invalid();
                denied[id] = !Guard.keepBlock(states[id], flags);
                // There is no parent plot mapper or per-BE material rule in this nested format.
                if (MechanicalParts.auxiliary(states[id])) throw Rejection.PART.error();
            }
            if (denied[id]) {
                if (dropped == null) dropped = new LongOpenHashSet();
                dropped.add(block.getLong("Pos"));
                skip(states[id]);
                continue;
            }
            if (!printable && !states[id].isAir()) printable = true;
            if (block.contains("Data")) {
                CompoundTag safe = project.apply(states[id], block.getCompound("Data"));
                if (safe == null) block.remove("Data"); else block.put("Data", safe);
            }
            if (i != kept) list.set(kept, block);
            kept++;
        }
        if (!printable) throw Rejection.EMPTY.error();
        if (dropped == null) return;
        while (list.size() > kept) list.remove(list.size() - 1);
        // Create itself ignores missing Actors and Interactors. Leave their resolution to Create.
        for (Tag group : entries(contraption, "CapturedMultiblocks")) {
            var multi = (CompoundTag)group;
            required(multi.get("Controller"), dropped);
            for (Tag part : entries(multi, "Parts")) local((CompoundTag)part, dropped);
        }
        for (Tag seat : entries(contraption, "Seats")) local((CompoundTag)seat, dropped);
        for (Tag sub : entries(contraption, "SubContraptions"))
            required(((CompoundTag)sub).getCompound("Location").get("Pos"), dropped);
        for (String key : List.of("items", "fluids", "Storage", "FluidStorage")) {
            String pos = Character.isLowerCase(key.charAt(0)) ? "pos" : "Pos";
            for (Tag storage : entries(contraption, key)) required(((CompoundTag)storage).get(pos), dropped);
        }
        for (Tag entry : entries(contraption, "interactable_positions")) local((CompoundTag)entry, dropped);
    }

    private static void local(CompoundTag entry, LongOpenHashSet dropped) {
        required(entry.contains("Pos") ? entry.get("Pos") : entry, dropped);
    }

    private static void required(Tag value, LongOpenHashSet dropped) {
        if (dropped.contains(position(value))) throw linked();
    }

    private static long position(Tag value) {
        if (value instanceof LongTag pos) return pos.getAsLong();
        if (value instanceof IntArrayTag pos && pos.size() == 3) {
            var a = pos.getAsIntArray();
            return BlockPos.asLong(a[0], a[1], a[2]);
        }
        if (value instanceof CompoundTag pos) {
            if (pos.contains("X", Tag.TAG_INT) && pos.contains("Y", Tag.TAG_INT) && pos.contains("Z", Tag.TAG_INT))
                return BlockPos.asLong(pos.getInt("X"), pos.getInt("Y"), pos.getInt("Z"));
            if (pos.contains("x", Tag.TAG_INT) && pos.contains("y", Tag.TAG_INT) && pos.contains("z", Tag.TAG_INT))
                return BlockPos.asLong(pos.getInt("x"), pos.getInt("y"), pos.getInt("z"));
        }
        throw Guard.invalid();
    }

    private static IllegalArgumentException linked() { return Rejection.LINKED.error(); }
}
