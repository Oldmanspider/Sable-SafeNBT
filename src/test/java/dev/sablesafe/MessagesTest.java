package dev.sablesafe;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MessagesTest {
    private Properties language(String name) throws Exception {
        var properties = new Properties();
        try (var in = getClass().getResourceAsStream(name + ".properties")) {
            assertNotNull(in);
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }

    @Test void translationFilesCoverEveryMessage() throws Exception {
        var en = language("en_us");
        var zh = language("zh_cn");
        assertEquals(en.stringPropertyNames(), zh.stringPropertyNames());
        assertEquals(27, en.size());
        for (String key : en.stringPropertyNames()) {
            assertFalse(en.getProperty(key).isBlank(), key);
            assertFalse(zh.getProperty(key).isBlank(), key);
            assertEquals(en.getProperty(key).contains("{0}"), zh.getProperty(key).contains("{0}"), key);
        }
        for (var key : List.of("build.changed", "build.linked", "build.unreadable"))
            assertNotEquals(key, Messages.english(key));
    }

    @Test void rejectionReasonsAreStableAndSpecificToTheRecipient() {
        var unique = new HashSet<String>();
        for (var reason : Rejection.values()) {
            assertTrue(unique.add(reason.text));
            assertTrue(Guard.isRejection(reason.text));
            assertNotEquals(reason.key, reason.text);
            assertEquals(reason.text, Messages.rejection(reason.text, "en_us"));
            assertNotEquals(reason.text, Messages.rejection(reason.text, "zh_cn"));
        }
        assertEquals("未知", Messages.rejection("未知", "zh_cn"));
        assertEquals("禁止打印：蓝图包含没有物品形式的方块", Messages.rejection(Rejection.NO_ITEM.text, "ZH-TW"));
    }

    @Test void sharedNoticeUsesCountsAndOmitsZeroCategories() {
        assertEquals("", Messages.Notice.NONE.render("zh_cn"));
        var counts = new Messages.Notice(2, 0, 1);
        assertEquals("Automatically skipped: 2 blocks with no item form, 1 other entity", counts.render(null));
        for (var language : List.of("zh_cn", "zh_tw", "zh_hk", "ZH-CN", "zh"))
            assertEquals("已自动跳过 2 个无物品形式的方块、1 个其他实体", counts.render(language));
        for (var language : List.of("en_us", "en_gb", "fr_fr", "zhx", "", "ja_jp"))
            assertEquals(counts.render(null), counts.render(language));
        assertEquals("Automatically skipped: 3 contraptions", new Messages.Notice(0, 3, 0).render("en_us"));
    }

    @Test void synchronousToolContextIsRestoredAfterNestedAndFailedCalls() {
        var notice = new Messages.Notice(2, 0, 0);
        assertFalse(Messages.capture(notice));
        assertThrows(IllegalStateException.class, () -> Messages.withToolReport(() -> {
            assertTrue(Messages.withToolReport(() -> Messages.capture(Messages.Notice.NONE)));
            assertTrue(Messages.capture(notice));
            throw new IllegalStateException();
        }));
        assertFalse(Messages.capture(notice));
    }
}
