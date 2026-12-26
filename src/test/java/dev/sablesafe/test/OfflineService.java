package dev.sablesafe.test;

import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import java.io.*;
import java.net.URL;
import java.util.*;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.platform.container.*;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.*;

/** Test-only Mixin host. Reads actual bytecode; no game, world, or network initialization. */
public final class OfflineService extends MixinServiceAbstract implements IClassProvider, IClassBytecodeProvider,
        IGlobalPropertyService, ITransformerProvider, IClassTracker {
    private static final Map<IPropertyKey, Object> props = new HashMap<>();
    private record Key(String name) implements IPropertyKey {}
    public String getName() { return "Offline"; }
    public boolean isValid() { return true; }
    public MixinEnvironment.Phase getInitialPhase() { return MixinEnvironment.Phase.DEFAULT; }
    public IClassProvider getClassProvider() { return this; }
    public IClassBytecodeProvider getBytecodeProvider() { return this; }
    public ITransformerProvider getTransformerProvider() { return this; }
    public IClassTracker getClassTracker() { return this; }
    public IMixinAuditTrail getAuditTrail() { return null; }
    public Collection<String> getPlatformAgents() { return List.of(); }
    public IContainerHandle getPrimaryContainer() { return new ContainerHandleVirtual("offline"); }
    public InputStream getResourceAsStream(String path) { return getClass().getClassLoader().getResourceAsStream(path); }
    public URL[] getClassPath() { return new URL[0]; }
    public Class<?> findClass(String name) throws ClassNotFoundException { return findClass(name, false); }
    public Class<?> findClass(String name, boolean init) throws ClassNotFoundException {
        return Class.forName(name, init, getClass().getClassLoader());
    }
    public Class<?> findAgentClass(String name, boolean init) throws ClassNotFoundException { return findClass(name, init); }
    public ClassNode getClassNode(String name) throws IOException, ClassNotFoundException { return getClassNode(name, true); }
    public ClassNode getClassNode(String name, boolean run) throws IOException, ClassNotFoundException {
        return getClassNode(name, run, ClassReader.EXPAND_FRAMES);
    }
    public ClassNode getClassNode(String name, boolean run, int flags) throws IOException, ClassNotFoundException {
        try (var in = getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (in == null) throw new ClassNotFoundException(name);
            var node = new ClassNode();
            new ClassReader(in).accept(node, flags);
            return node;
        }
    }
    public IPropertyKey resolveKey(String name) { return new Key(name); }
    @SuppressWarnings("unchecked") public <T> T getProperty(IPropertyKey key) { return (T) props.get(key); }
    public void setProperty(IPropertyKey key, Object value) { props.put(key, value); }
    @SuppressWarnings("unchecked") public <T> T getProperty(IPropertyKey key, T fallback) { return (T) props.getOrDefault(key, fallback); }
    public String getPropertyString(IPropertyKey key, String fallback) { return Objects.toString(props.get(key), fallback); }
    public Collection<ITransformer> getTransformers() { return List.of(); }
    public Collection<ITransformer> getDelegatedTransformers() { return List.of(); }
    public void addTransformerExclusion(String name) {}
    public void registerInvalidClass(String name) {}
    public boolean isClassLoaded(String name) { return false; }
    public String getClassRestrictions(String name) { return ""; }
    static final String CONFIG = "sable_safenbt.mixins.json";

    static IMixinTransformer start() {
        MixinBootstrap.init();
        var service = (OfflineService) MixinService.getService();
        var transformer = service.getInternal(IMixinTransformerFactory.class).createTransformer();
        MixinEnvironment.getCurrentEnvironment().setSide(MixinEnvironment.Side.SERVER);
        MixinExtrasBootstrap.init();
        Mixins.addConfiguration(CONFIG);
        return transformer;
    }
}
