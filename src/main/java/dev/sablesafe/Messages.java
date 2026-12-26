package dev.sablesafe;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import dev.rew1nd.sableschematicapi.blueprint.tool.BlueprintToolResult;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;
import java.util.StringJoiner;
import java.util.function.Supplier;

/** Server-side rendering: vanilla clients need neither the addon nor a resource pack. */
public final class Messages {
    private static final Properties EN = load("en_us");
    private static final Properties ZH = load("zh_cn");
    private static final ThreadLocal<ToolReport> TOOL = new ThreadLocal<>();

    private Messages() {}

    private static Properties load(String name) {
        var values = new Properties();
        try (var stream = Messages.class.getResourceAsStream(name + ".properties")) {
            if (stream != null) values.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        return values;
    }

    static String english(String key) { return EN.getProperty(key, key); }

    static String text(String key, String language) {
        boolean chinese = language != null && (language.equalsIgnoreCase("zh")
                || language.regionMatches(true, 0, "zh_", 0, 3) || language.regionMatches(true, 0, "zh-", 0, 3));
        return chinese ? ZH.getProperty(key, english(key)) : english(key);
    }

    static String[] comments(String... keys) {
        var lines = new String[keys.length * 2];
        for (int i = 0; i < keys.length; i++) {
            lines[i] = english(keys[i]);
            lines[i + keys.length] = text(keys[i], "zh_cn");
        }
        return lines;
    }

    // Upstream tool diagnostics only accept Strings. Keep the rich notice until a successful return.
    private static final class ToolReport {
        Notice notice = Notice.NONE;
    }

    public static BlueprintToolResult reportTo(ServerPlayer player, Supplier<BlueprintToolResult> action) {
        var report = new ToolReport();
        var result = withToolReport(report, action);
        if (result.success()) report.notice.send(player, false);
        return result;
    }

    static <T> T withToolReport(Supplier<T> action) { return withToolReport(new ToolReport(), action); }

    private static <T> T withToolReport(ToolReport report, Supplier<T> action) {
        ToolReport previous = TOOL.get();
        TOOL.set(report);
        try { return action.get(); }
        finally {
            if (previous == null) TOOL.remove(); else TOOL.set(previous);
        }
    }

    public static boolean capture(Notice notice) {
        var report = TOOL.get();
        if (report == null) return false;
        report.notice = notice;
        return true;
    }

    public static String rejection(String message, ServerPlayer player) {
        return rejection(message, player.getLanguage());
    }

    static String rejection(String message, String language) {
        for (var reason : Rejection.values()) {
            if (reason.text.equals(message)) return text(reason.key, language);
        }
        return message;
    }

    public record SkippedBlock(Block block, int count) {
        String id() { return BuiltInRegistries.BLOCK.getKey(block).toString(); }

        Component name() {
            String id = id();
            return Component.translatableWithFallback(block.getDescriptionId(), id)
                    .withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(id))));
        }
    }

    /** Only retain bounded counts, never coordinates, block NBT or a particular viewer's language. */
    public record Notice(int blocks, int structures, int others, List<SkippedBlock> details) {
        static final int LIMIT = 5;
        public static final Notice NONE = new Notice(0, 0, 0);

        public Notice { details = List.copyOf(details); }
        public Notice(int blocks, int structures, int others) { this(blocks, structures, others, List.of()); }

        private String summary(String language) {
            if (blocks == 0 && structures == 0 && others == 0) return "";
            var parts = new StringJoiner(text("skip.separator", language), text("skip.prefix", language), "");
            add(parts, "skip.block", blocks, language);
            add(parts, "skip.structure", structures, language);
            add(parts, "skip.entity", others, language);
            return parts.toString();
        }

        // Machine status, log and upstream diagnostic fields only accept plain strings.
        public String render(String language) {
            var summary = summary(language);
            if (details.isEmpty()) return summary;
            var names = new StringJoiner(text("skip.separator", language));
            int remaining = blocks;
            for (var entry : details) {
                names.add(entry.id() + " ×" + entry.count());
                remaining -= entry.count();
            }
            if (remaining > 0) add(names, "skip.more", remaining, language);
            return summary + " (" + names + ")";
        }

        public Component component(String language) {
            var message = Component.literal(summary(language));
            if (details.isEmpty()) return message;
            message.append(" (");
            int remaining = blocks;
            for (var entry : details) {
                if (remaining != blocks) message.append(text("skip.separator", language));
                message.append(entry.name()).append(" ×" + entry.count());
                remaining -= entry.count();
            }
            if (remaining > 0) message.append(text("skip.separator", language)).append(countText("skip.more", remaining, language));
            return message.append(")");
        }

        public void send(ServerPlayer player, boolean overlay) {
            if (blocks == 0 && structures == 0 && others == 0) return;
            player.displayClientMessage(component(player.getLanguage()), overlay);
        }

        private static void add(StringJoiner parts, String key, int count, String language) {
            if (count > 0) parts.add(countText(key, count, language));
        }

        private static String countText(String key, int count, String language) {
            return text(key + (count == 1 ? ".one" : ".many"), language).replace("{0}", Integer.toString(count));
        }
    }
}
