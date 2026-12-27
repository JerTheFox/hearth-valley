package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class TitlePictureTest {
    @Test
    void theTitlesOfOneColonistHaveAPicture() {
        for (String holiday : new String[] {"fair", "tournament"}) {
            var picture = BookStyle.titlePicture(holiday);
            assertNotNull(getClass().getResource("/assets/" + picture.getNamespace() + "/" + picture.getPath()), holiday);
        }
    }

    /** A title without one must not show Minecraft's purple square. */
    @Test
    void aTitleOfManyHasWordsAlone() {
        assertNull(BookStyle.titlePicture("founding.pupil"));
    }
}
