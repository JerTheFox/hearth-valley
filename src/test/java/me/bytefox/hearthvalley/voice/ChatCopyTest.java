package me.bytefox.hearthvalley.voice;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Which colonists' lines a player also gets in the chat: by default only what is said to them. */
class ChatCopyTest {
    @Test
    void byDefaultOnlyWhatIsSaidToThePlayerGoesToTheChat() {
        assertTrue(ChatCopy.PERSONAL.copies(true));
        assertFalse(ChatCopy.PERSONAL.copies(false));
    }

    @Test
    void aPlayerMayWantEveryLineOrNone() {
        assertTrue(ChatCopy.ALL.copies(false));
        assertFalse(ChatCopy.NONE.copies(true));
    }

    @Test
    void withBubblesOffEveryLineGoesToTheChatUnlessThePlayerChoseNone() {
        assertTrue(ChatCopy.PERSONAL.copies(false, false), "a remark in passing would be lost otherwise");
        assertFalse(ChatCopy.PERSONAL.copies(false, true));
        assertFalse(ChatCopy.NONE.copies(true, false));
    }
}
