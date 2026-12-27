package me.bytefox.hearthvalley.mood;

import java.util.Optional;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.voice.LineBook;

/**
 * What a word in passing is about while the colony feels something: {@code bark.mood.<mood>}, if there are lines for
 * it; joy is about what it came from ({@code bark.mood.joy.birth}). A colonist the mood touched closely (a dead colonist's family) keeps to it after the rest have moved on.
 */
public final class MoodBarks {
    private final ColonyMoods moods;
    private final LineBook lines;

    private final java.util.function.Predicate<ICitizenData> mourning;

    public MoodBarks(ColonyMoods moods, LineBook lines) {
        this(moods, lines, citizen -> false);
    }

    /** @param mourning whether a colonist grieves for one of their own: they keep to grief while the village moves on */
    public MoodBarks(ColonyMoods moods, LineBook lines, java.util.function.Predicate<ICitizenData> mourning) {
        this.moods = moods;
        this.lines = lines;
        this.mourning = mourning;
    }

    public Optional<String> occasion(ICitizenData citizen) {
        ColonyMood.Leading leading = moods.leading(citizen.getColony());
        boolean own = moods.feels(citizen.getColony(), citizen.getId(), Mood.GRIEF) || mourning.test(citizen);
        if (leading.mood() == Mood.CALM && !own) {
            return Optional.empty();
        }
        Mood mood = leading.mood() == Mood.CALM ? Mood.GRIEF : leading.mood();
        return lines.has("bark.mood." + mood.id()) ? Optional.of("bark.mood." + (mood == leading.mood() ? leading.words() : mood.id()))
                : Optional.empty();
    }
}
