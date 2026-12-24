package dev.sablesafe;

import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

import java.util.List;

/**
 * Photomancy 1.0.3 maps Create display links and factory panels through canonical
 * local references. Rebuild only the fields its mapper rewrites, never raw world
 * coordinates from an untrusted blueprint.
 */
final class CreateLinkTags {
    private static final String REF = "sable_schematic_api:link_target";
    private static final String POSITION = "position";
    private static final String COMPONENTS = "components";
    private static final String CLICK_TO_LINK = "create:click_to_link_data";
    private static final List<String> PANELS = List.of("top_left", "top_right", "bottom_left", "bottom_right");
    private static final List<String> CONNECTIONS = List.of("TargetedBy", "TargetedByLinks", "TargetedByExtra");
    private static final List<String> TOPOLOGY = List.of(
            "Targeting", "TargetedBy", "TargetedByLinks", "TargetedByExtra", "PairPos", "PairSlot", REF);

    private CreateLinkTags() {}

    static void merge(CompoundTag raw, CompoundTag safe) {
        // Direct coordinates are only trustworthy after the 1.0.3 mapper maps validated refs.
        safe.remove("TargetOffset");
        safe.remove("TargetDimension");
        safe.remove("LinkedGauges");
        if (safe.contains(COMPONENTS, Tag.TAG_COMPOUND)) {
            CompoundTag components = safe.getCompound(COMPONENTS);
            components.remove(CLICK_TO_LINK);
            if (components.isEmpty()) safe.remove(COMPONENTS);
        }
        for (String name : PANELS) {
            if (!safe.contains(name, Tag.TAG_COMPOUND)) continue;
            CompoundTag panel = safe.getCompound(name);
            for (String key : TOPOLOGY) panel.remove(key);
        }

        if (raw.contains(REF)) {
            safe.put(REF, canonical(raw));
            // Keep the marker so the mapper rewrites TargetDimension to the placed dimension.
            if (raw.contains("TargetDimension")) safe.putString("TargetDimension", "");
            if (raw.contains(COMPONENTS, Tag.TAG_COMPOUND)
                    && raw.getCompound(COMPONENTS).contains(CLICK_TO_LINK, Tag.TAG_COMPOUND)) {
                // Never copy the saved absolute selection; upstream restore replaces both fields.
                CompoundTag click = new CompoundTag();
                click.put("selected_pos", NbtUtils.writeBlockPos(BlockPos.ZERO));
                click.putString("selected_dim", "minecraft:overworld");
                CompoundTag components = safe.getCompound(COMPONENTS);
                components.put(CLICK_TO_LINK, click);
                safe.put(COMPONENTS, components);
            }
        }
        ListTag gauges = positions(raw, "LinkedGauges");
        if (!gauges.isEmpty()) safe.put("LinkedGauges", gauges);

        for (String name : PANELS) {
            if (!raw.contains(name, Tag.TAG_COMPOUND) || !safe.contains(name, Tag.TAG_COMPOUND)) continue;
            CompoundTag rawPanel = raw.getCompound(name);
            CompoundTag safePanel = safe.getCompound(name);
            ListTag targeting = positions(rawPanel, "Targeting");
            if (!targeting.isEmpty()) safePanel.put("Targeting", targeting);
            for (String key : CONNECTIONS) {
                ListTag connections = connections(rawPanel, key);
                if (!connections.isEmpty()) safePanel.put(key, connections);
            }
            if (rawPanel.contains("PairPos") && rawPanel.contains(REF)) {
                safePanel.put(REF, canonical(rawPanel));
                safePanel.put("PairPos", NbtUtils.writeBlockPos(BlockPos.ZERO));
                Tag slot = rawPanel.get("PairSlot");
                if (slot != null && isScalar(slot.getId())) safePanel.put("PairSlot", slot.copy());
            }
        }
    }

    private static ListTag positions(CompoundTag owner, String key) {
        ListTag entries = owner.getList(key, Tag.TAG_COMPOUND);
        ListTag sanitized = new ListTag();
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.contains(REF)) continue;
            CompoundTag safe = new CompoundTag();
            safe.put(REF, canonical(entry));
            copySlot(entry, safe);
            sanitized.add(safe);
        }
        return sanitized;
    }

    private static ListTag connections(CompoundTag owner, String key) {
        ListTag entries = owner.getList(key, Tag.TAG_COMPOUND);
        ListTag sanitized = new ListTag();
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.contains(POSITION, Tag.TAG_COMPOUND)) continue;
            CompoundTag position = entry.getCompound(POSITION);
            if (!position.contains(REF)) continue;
            CompoundTag safePosition = new CompoundTag();
            safePosition.put(REF, canonical(position));
            copySlot(position, safePosition);
            CompoundTag safe = new CompoundTag();
            safe.put(POSITION, safePosition);
            copyInt(entry, safe, "amount");
            copyInt(entry, safe, "arrow_bending");
            sanitized.add(safe);
        }
        return sanitized;
    }

    private static CompoundTag canonical(CompoundTag owner) {
        var target = BlueprintRefTags.read(owner, REF).orElseThrow(Guard::invalid);
        var canonical = BlueprintRefTags.write(target);
        if (!canonical.equals(owner.get(REF))) throw Guard.invalid();
        return canonical;
    }

    private static void copySlot(CompoundTag raw, CompoundTag safe) {
        if (raw.contains("slot", Tag.TAG_STRING)) safe.putString("slot", raw.getString("slot"));
    }

    private static void copyInt(CompoundTag raw, CompoundTag safe, String key) {
        if (raw.contains(key, Tag.TAG_INT)) safe.putInt(key, raw.getInt(key));
    }

    private static boolean isScalar(byte type) {
        return switch (type) {
            case Tag.TAG_BYTE, Tag.TAG_SHORT, Tag.TAG_INT, Tag.TAG_LONG,
                    Tag.TAG_FLOAT, Tag.TAG_DOUBLE, Tag.TAG_STRING -> true;
            default -> false;
        };
    }
}
