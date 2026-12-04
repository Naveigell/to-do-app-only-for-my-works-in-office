package com.example.todo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MessagesTest {

    private static ResourceBundle bundle(String tag) {
        return ResourceBundle.getBundle("messages", Locale.forLanguageTag(tag), ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    @Test
    void englishAndIndonesianHaveSameKeys() {
        Set<String> en = bundle("en").keySet();
        Set<String> id = bundle("id").keySet();

        assertEquals(en, id);
    }

    @Test
    void noBlankValues() {
        for (String tag : new String[] {"en", "id"}) {
            ResourceBundle b = bundle(tag);
            for (String key : b.keySet()) {
                assertFalse(b.getString(key).isBlank(), tag + ":" + key);
            }
        }
    }

    @Test
    void featureKeysExist() {
        for (String key : new String[] {
            "not_yet_done", "pending", "done", "export_confirm", "unfinished_title",
            "deleted_cards", "restore_card", "days_left", "purge_in_days", "in_one_week"
        }) {
            assertFalse(bundle("id").getString(key).isBlank(), key);
        }
    }
}
