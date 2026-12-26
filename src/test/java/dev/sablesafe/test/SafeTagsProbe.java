package dev.sablesafe.test;

import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtSanitizer;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import org.objenesis.ObjenesisStd;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** One disposable JVM per release: Create's writer registration is process-wide. No game or server is started. */
class SafeTagsProbe {
    private static final String SURVIVAL = "dev.rew1nd.sableschematicapi.survival.";
    private static final String REGISTRY = SURVIVAL + "BlueprintNbtSanitizers";

    @Test void installedFallbackUsesCreateWriterOnceAndPreservesSource() throws Exception {
        assertEquals(Path.of(System.getProperty("probe.photomancy")).toRealPath(),
                Path.of(SableBlueprint.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath());
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var transformer = OfflineService.start();
        var loader = offlineLoader(transformer, false);
        var registry = Class.forName(REGISTRY, true, loader);
        var fallback = registry.getDeclaredField("fallback");
        fallback.setAccessible(true);
        var previous = fallback.get(null);
        var tags = loader.loadClass("dev.sablesafe.SafeTags");
        var install = tags.getDeclaredMethod("install");
        install.setAccessible(true);
        install.invoke(null);
        var installed = assertInstanceOf(BlueprintNbtSanitizer.class, fallback.get(null));
        assertNotSame(previous, installed);
        assertEquals("sable_safenbt:create", installed.id().toString());

        // Bypass ServerLevel construction entirely. The detached chest needs only the vanilla registries.
        var level = new ObjenesisStd().newInstance(ServerLevel.class);
        var access = Level.class.getDeclaredField("registryAccess");
        access.setAccessible(true);
        access.set(level, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var nbt = new CompoundTag();
        nbt.putString("id", "minecraft:chest");
        nbt.putString("TestOnly", "not approved");
        var items = new ListTag();
        items.add(new CompoundTag());
        nbt.put("Items", items);
        var original = nbt.copy();
        var block = new SableBlueprint.BlockData(BlockPos.ZERO, 0, 0);
        var body = new SableBlueprint.SubLevelData(0, new UUID(0, 1), new Pose3d(),
                new BoundingBox3i(0, 0, 0, 0, 0, 0), BlockPos.ZERO, List.of(Blocks.CHEST.defaultBlockState()),
                List.of(block), List.of(nbt), List.of(), new CompoundTag(), "probe");
        var blueprint = new SableBlueprint(new Vector3d(), new BoundingBox3d(), List.of(body), new CompoundTag());

        // The projection's per-blueprint context belongs to the isolated mod, not the test classpath.
        var project = Arrays.stream(tags.getDeclaredMethods()).filter(m -> m.getName().equals("project"))
                .findFirst().orElseThrow();
        project.setAccessible(true);
        var context = project.getParameterTypes()[4].getDeclaredConstructor();
        context.setAccessible(true);
        assertNull(project.invoke(null, level, blueprint, body, block, context.newInstance()));
        assertEquals(original, body.blockEntities().getFirst());

        var calls = new AtomicInteger();
        SafeNbtWriterRegistry.REGISTRY.register(BlockEntityType.CHEST, (be, out, registries) -> {
            calls.incrementAndGet();
            out.putString("Approved", "yes");
        });
        var filtered = assertInstanceOf(CompoundTag.class,
                project.invoke(null, level, blueprint, body, block, context.newInstance()));
        assertEquals(1, calls.get());
        assertEquals("minecraft:chest", filtered.getString("id"));
        assertEquals("yes", filtered.getString("Approved"));
        assertFalse(filtered.contains("Items"));
        assertFalse(filtered.contains("TestOnly"));
        assertEquals(original, body.blockEntities().getFirst());

        // Run in a second loader with the actual PlanCache/BlueprintFactory target transformed too.
        var snapshot = offlineLoader(transformer, true).loadClass("dev.sablesafe.test.SnapshotFixture");
        snapshot.getMethod("exercise", ServerLevel.class).invoke(null, level);
    }

    private static ClassLoader offlineLoader(org.spongepowered.asm.mixin.transformer.IMixinTransformer transformer, boolean full) {
        return new ClassLoader(SafeTagsProbe.class.getClassLoader()) {
            @Override protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.startsWith(full ? "dev.rew1nd.sableschematicapi." : SURVIVAL) && !name.startsWith("dev.sablesafe."))
                    return super.loadClass(name, resolve);
                Class<?> type = findLoadedClass(name);
                if (type == null) {
                    try (var in = getResourceAsStream(name.replace('.', '/') + ".class")) {
                        if (in == null) throw new ClassNotFoundException(name);
                        byte[] bytes = in.readAllBytes();
                        if (name.equals("dev.rew1nd.sableschematicapi.blueprint.SableBlueprint")
                                || name.equals(SURVIVAL + "BlueprintBuildProgress") || name.equals(REGISTRY)
                                || name.equals(SURVIVAL + "BlueprintPayloads") || name.startsWith("dev.sablesafe.mixin."))
                            bytes = transformer.transformClassBytes(name, name, bytes);
                        type = defineClass(name, bytes, 0, bytes.length);
                    } catch (IOException e) { throw new ClassNotFoundException(name, e); }
                }
                if (resolve) resolveClass(type);
                return type;
            }
        };
    }

}
