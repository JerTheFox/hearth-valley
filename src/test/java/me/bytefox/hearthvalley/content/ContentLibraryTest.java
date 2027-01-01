package me.bytefox.hearthvalley.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Content files are laid out in the config folder; ones nobody edited follow the mod's updates. */
class ContentLibraryTest {
    @TempDir
    Path config;

    private final Map<String, String> bundled = new HashMap<>(Map.of("gifts.json", "v1"));

    private ContentLibrary library() {
        return new ContentLibrary(config, List.of("gifts.json"), bundled::get);
    }

    private Path file() {
        return config.resolve("hearthvalley").resolve("content").resolve("gifts.json");
    }

    @Test
    void aMissingFileIsWrittenFromTheMod() throws Exception {
        ContentLibrary library = library();
        library.reload();
        assertEquals("v1", Files.readString(file()));
        assertEquals("v1", library.text("gifts.json"));
    }

    @Test
    void anUneditedFileFollowsTheModsNewVersion() throws Exception {
        library().reload();
        bundled.put("gifts.json", "v2");
        ContentLibrary library = library();
        library.reload();
        assertEquals("v2", Files.readString(file()));
        assertEquals("v2", library.text("gifts.json"));
    }

    @Test
    void anEditedFileIsKept() throws Exception {
        library().reload();
        Files.writeString(file(), "mine");
        bundled.put("gifts.json", "v2");
        ContentLibrary library = library();
        library.reload();
        assertEquals("mine", library.text("gifts.json"));
    }

    /** Saved by an editor in another encoding: the mod's own stands in for it, and whoever must not guess can tell. */
    @Test
    void aFileThatCantBeReadIsSaidToBe() throws Exception {
        ContentLibrary library = library();
        library.reload();
        assertFalse(library.unread("gifts.json"));
        Files.write(file(), new byte[] {'{', (byte) 0xC3, (byte) 0x28});
        library.reload();
        assertEquals("v1", library.text("gifts.json"));
        assertTrue(library.unread("gifts.json"));
        Files.writeString(file(), "mine");
        library.reload();
        assertFalse(library.unread("gifts.json"));
    }

    @Test
    void listenersHearEveryReload() {
        ContentLibrary library = library();
        int[] heard = {0};
        library.onReload(() -> heard[0]++);
        library.reload();
        library.reload();
        assertEquals(2, heard[0]);
    }
}
