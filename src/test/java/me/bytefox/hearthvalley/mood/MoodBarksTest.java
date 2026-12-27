package me.bytefox.hearthvalley.mood;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.voice.LineBook;
import org.junit.jupiter.api.Test;

/** A word in passing takes the colony's mood: mourning, panic, pride; the family grieves after the rest have moved on. */
class MoodBarksTest {
    private long now;
    private final ColonyMoods moods = new ColonyMoods(() -> MoodTable.parse(ContentLibrary.bundled(MoodTable.FILE)), () -> now, new me.bytefox.hearthvalley.events.ModEvents());
    private final IColony colony = mock(IColony.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
    private final ICitizenData widow = mock(ICitizenData.class);
    private final ICitizenData neighbour = mock(ICitizenData.class);

    private MoodBarks barks(String... keys) {
        when(colony.getID()).thenReturn(1);
        when(widow.getColony()).thenReturn(colony);
        when(widow.getId()).thenReturn(7);
        when(neighbour.getColony()).thenReturn(colony);
        when(neighbour.getId()).thenReturn(8);
        return new MoodBarks(moods, new LineBook(Set.of(keys)));
    }

    @Test
    void aCalmColonyHasNoMoodToSpeakOf() {
        assertEquals(Optional.empty(), barks("hearthvalley.line.bark.mood.grief.1").occasion(widow));
    }

    @Test
    void inMourningTheyTalkOfIt() {
        MoodBarks barks = barks("hearthvalley.line.bark.mood.grief.1");
        moods.raise(colony, "death", List.of("Old Tom"), Set.of(7));
        assertEquals(Optional.of("bark.mood.grief"), barks.occasion(neighbour));
    }

    @Test
    void joyIsAboutWhatItCameFrom() {
        MoodBarks barks = barks("hearthvalley.line.bark.mood.joy.grown_up.1");
        moods.raise(colony, "grown_up", List.of("Tim"), Set.of());
        assertEquals(Optional.of("bark.mood.joy.grown_up"), barks.occasion(neighbour));
    }

    @Test
    void withoutLinesForTheMoodTheyTalkAsUsual() {
        MoodBarks barks = barks("hearthvalley.line.bark.mood.grief.1");
        moods.hold(colony, "raid", List.of());
        assertEquals(Optional.empty(), barks.occasion(neighbour));
    }

    @Test
    void theFamilyGrievesLonger() {
        MoodBarks barks = barks("hearthvalley.line.bark.mood.grief.1");
        moods.raise(colony, "death", List.of("Old Tom"), Set.of(7));
        now = MoodTable.DAY;
        assertEquals(Optional.empty(), barks.occasion(neighbour));
        assertEquals(Optional.of("bark.mood.grief"), barks.occasion(widow));
    }
}
