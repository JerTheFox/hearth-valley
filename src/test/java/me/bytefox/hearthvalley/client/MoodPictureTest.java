package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import me.bytefox.hearthvalley.mood.Mood;
import org.junit.jupiter.api.Test;

class MoodPictureTest {
    @Test
    void everyMoodHasAPicture() {
        for (Mood mood : Mood.values()) {
            var picture = BookStyle.mood(mood.id());
            assertNotNull(getClass().getResource("/assets/" + picture.getNamespace() + "/" + picture.getPath()), mood.id());
        }
    }

    @Test
    void moodsMuchAlikeShareAFire() {
        assertEquals(BookStyle.mood("joy"), BookStyle.mood("pride"));
        assertEquals(BookStyle.mood("calm"), BookStyle.mood("relief"));
    }
}
