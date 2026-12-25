package dev.sablesafe;

import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.StringJoiner;
import java.util.function.Supplier;

/** Server-side rendering: vanilla clients need neither the addon nor a resource pack. */
public final class Messages {
    private static final Properties EN = load("en_us");
    private static final Properties ZH = load("zh_cn");
    private static final ThreadLocal<String> TOOL_LANGUAGE = new ThreadLocal<>();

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

    // The synchronous tool call returns plain-text diagnostics, not a player or message key.
    public static <T> T withToolLanguage(String language, Supplier<T> action) {
        String previous = TOOL_LANGUAGE.get();
        TOOL_LANGUAGE.set(language);
        try { return action.get(); }
        finally {
            if (previous == null) TOOL_LANGUAGE.remove(); else TOOL_LANGUAGE.set(previous);
        }
    }

    public static String toolLanguage() { return TOOL_LANGUAGE.get(); }

    public static String rejection(String message, ServerPlayer player) {
        return rejection(message, player.getLanguage());
    }

    static String rejection(String message, String language) {
        for (var reason : Rejection.values()) {
            if (reason.text.equals(message)) return text(reason.key, language);
        }
        return message;
    }

    /** Shared plans keep counts, never the language of the first player to use them. */
    public record Notice(int blocks, int structures, int others) {
        public static final Notice NONE = new Notice(0, 0, 0);

        public String render(String language) {
            if (blocks == 0 && structures == 0 && others == 0) return "";
            var parts = new StringJoiner(text("skip.separator", language), text("skip.prefix", language), "");
            add(parts, "skip.block", blocks, language);
            add(parts, "skip.structure", structures, language);
            add(parts, "skip.entity", others, language);
            return parts.toString();
        }

        private static void add(StringJoiner parts, String key, int count, String language) {
            if (count > 0) parts.add(text(key + (count == 1 ? ".one" : ".many"), language)
                    .replace("{0}", Integer.toString(count)));
        }
    }
}
