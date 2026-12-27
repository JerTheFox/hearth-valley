package me.bytefox.hearthvalley.feed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ImportanceTest {
    @ParameterizedTest
    @ValueSource(strings = {"milestone.friend", "milestone.good", "milestone.close", "milestone.best", "birth", "newcomer", "building_built", "building_upgraded"})
    void severalOnOneDayMatterAsMuchAsOne(String kind) {
        assertEquals(Importance.of(kind), Importance.of(kind + Feed.MANY));
    }

    @Test
    void whatStandsOut() {
        assertTrue(Importance.important("milestone.best"));
        assertFalse(Importance.important("birthday"));
    }
}
