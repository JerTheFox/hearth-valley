package me.bytefox.hearthvalley.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.grief.Grief;
import org.junit.jupiter.api.Test;

/** Some lines spell a number of the rules out in words. Change the rule, and this test names the lines to change. */
class NumbersInWordsTest {
    private static void says(String key, String english, String russian) {
        assertTrue(line("en_us", key).contains(english), key);
        assertTrue(line("ru_ru", key).contains(russian), key);
    }

    private static String line(String code, String key) {
        var in = NumbersInWordsTest.class.getResourceAsStream("/assets/hearthvalley/lang/" + code + ".json");
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        return lang.get("hearthvalley." + key).getAsString();
    }

    @Test
    void theClosestFriendsInMourning() {
        assertEquals(5, Grief.CLOSEST_FRIENDS);
        says("help.people.grief", "five closest friends", "пяти самых близких друзей");
    }

    @Test
    void theTreatsOfTheHarvest() {
        assertEquals(3, HarvestDay.TREATS);
        says("holiday.harvest.todo", "treat three adults", "угости троих взрослых");
        says("menu.harvest.tip.more", "three", "троих");
    }

    @Test
    void theGiftsOfAHoliday() {
        assertEquals(5, Holidays.TREATS);
        says("gift.treats.tooltip", "first five citizens", "первых пятерых жителей");
    }
}
