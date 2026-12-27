package me.bytefox.hearthvalley.needs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import me.bytefox.hearthvalley.content.ContentLibrary;
import org.junit.jupiter.api.Test;

class NeedsTableTest {
    @Test
    void theBundledFileIsTheDefaults() {
        assertEquals(NeedsTable.DEFAULT, NeedsTable.parse(ContentLibrary.bundled(NeedsTable.FILE)));
    }

    @Test
    void aBrokenFileFallsBackToTheDefaults() {
        assertEquals(NeedsTable.DEFAULT, NeedsTable.parse("{\"requestWaitingDays\": []}"));
    }
}
