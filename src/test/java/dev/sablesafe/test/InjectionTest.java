package dev.sablesafe.test;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Type;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.service.MixinService;
import java.io.InputStreamReader;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class InjectionTest {
    private static final String PREMADE = "dev.rew1nd.sableschematicapi.survival.premade.PremadeFilmPlacement";

    @Test void applyToReleaseJar() throws Exception {
        var transformer = OfflineService.start();
        var service = (OfflineService) MixinService.getService();
        var env = MixinEnvironment.getCurrentEnvironment();
        var targets = new LinkedHashSet<String>();
        try (var reader = new InputStreamReader(service.getResourceAsStream(OfflineService.CONFIG))) {
            var config = JsonParser.parseReader(reader).getAsJsonObject();
            for (var item : config.getAsJsonArray("mixins")) {
                var node = service.getClassNode(config.get("package").getAsString() + "." + item.getAsString());
                var annotation = node.invisibleAnnotations.stream().filter(a -> a.desc.equals(Type.getDescriptor(Mixin.class))).findFirst().orElseThrow();
                var declared = new LinkedHashSet<String>();
                for (String key : List.of("value", "targets")) {
                    int index = annotation.values.indexOf(key);
                    if (index < 0) continue;
                    for (Object target : (List<?>) annotation.values.get(index + 1))
                        declared.add(target instanceof Type type ? type.getClassName() : target.toString());
                }
                assertFalse(declared.isEmpty(), node.name);
                targets.addAll(declared);
            }
        }
        assertTrue(targets.contains(PREMADE));
        assertNotNull(getClass().getResource("/" + PREMADE.replace('.', '/') + ".class"));
        assertTrue(targets.contains("dev.rew1nd.sableschematicapi.survival.filmprinter.FilmPrinterBlockEntity"));
        assertTrue(targets.contains("dev.rew1nd.sableschematicapi.survival.projector.ProjectorAdmission"));
        assertTrue(targets.contains("dev.rew1nd.sableschematicapi.blueprint.SableBlueprintPlacer"));
        assertTrue(targets.stream().noneMatch(t -> t.endsWith("CameraCaptureService") || t.endsWith("ManuscriptServerSessions")));
        for (String target : targets) {
            var node = service.getClassNode(target);
            assertTrue(transformer.transformClass(env, target, node), target);
            var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            var transformed = new ClassNode();
            new ClassReader(writer.toByteArray()).accept(transformed, 0);
            for (var method : transformed.methods) {
                if (method.instructions.size() > 0) new Analyzer<>(new BasicVerifier()).analyze(transformed.name, method);
            }
        }
    }
}
