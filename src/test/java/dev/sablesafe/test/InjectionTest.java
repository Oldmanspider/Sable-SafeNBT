package dev.sablesafe.test;

import com.google.gson.JsonParser;
import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Type;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.service.MixinService;
import java.io.InputStreamReader;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class InjectionTest {
    @Test void applyToReleaseJar() throws Exception {
        MixinBootstrap.init();
        var service = (OfflineService) MixinService.getService();
        var transformer = service.factory().createTransformer();
        var env = MixinEnvironment.getCurrentEnvironment();
        env.setSide(MixinEnvironment.Side.SERVER);
        MixinExtrasBootstrap.init();
        String file = "sable_safenbt.mixins.json";
        Mixins.addConfiguration(file);
        var targets = new LinkedHashSet<String>();
        try (var reader = new InputStreamReader(service.getResourceAsStream(file))) {
            var config = JsonParser.parseReader(reader).getAsJsonObject();
            for (var item : config.getAsJsonArray("mixins")) {
                var node = service.getClassNode(config.get("package").getAsString() + "." + item.getAsString());
                var annotation = node.invisibleAnnotations.stream().filter(a -> a.desc.equals(Type.getDescriptor(Mixin.class))).findFirst().orElseThrow();
                if (annotation.values.contains("value")) {
                    for (Object target : (List<?>) annotation.values.get(annotation.values.indexOf("value") + 1))
                        targets.add(((Type) target).getClassName());
                } else {
                    for (Object target : (List<?>) annotation.values.get(annotation.values.indexOf("targets") + 1)) {
                        if (getClass().getResource("/" + target.toString().replace('.', '/') + ".class") != null)
                            targets.add(target.toString());
                    }
                }
            }
        }
        boolean premade = Boolean.getBoolean("photomancy.premade");
        assertEquals(premade, targets.contains("dev.rew1nd.sableschematicapi.survival.premade.PremadeFilmPlacement"));
        assertEquals(premade ? 16 : 15, targets.size());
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
