package me.bytefox.hearthvalley.chronicle;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import me.bytefox.hearthvalley.calendar.CalendarDate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * One thing that happened, kept once and shown both in the village's chronicle and in the past of its people.
 *
 * @param date   the day of the colony's calendar, by the length its seasons had then: an administrator may give them another
 * @param people the numbers of those it happened to, see {@link Person}, in the order {@link Kind} names them
 * @param mayor  the player who had a part in it, null for nobody
 * @param number how many colonists for {@link Kind#PEOPLE}, MineColonies' number of the raid for {@link Kind#DIED_RAID}
 * @param words  null until there is somebody to write them
 * @param ago    for {@link Kind#SEASON}, what the chronicler remembers of the same season a year before, and {@code people}
 *               are those it is about; null for nothing
 * @param restored from before there was a chronicle, as the calendar knew it: nobody wrote then, so it never gets words
 */
public record Entry(CalendarDate date, Kind kind, List<Integer> people, UUID mayor, int number, Words words, Words ago, boolean restored) {
    public Entry {
        people = List.copyOf(people);
    }

    Entry(CalendarDate date, Kind kind, List<Integer> people, UUID mayor, int number, Words words) {
        this(date, kind, people, mayor, number, words, null);
    }

    Entry(CalendarDate date, Kind kind, List<Integer> people, UUID mayor, int number, Words words, Words ago) {
        this(date, kind, people, mayor, number, words, ago, false);
    }

    /** The day, counted from the calendar's first. */
    public int day() {
        return date.day();
    }

    /** The season it is told in, counted from the first spring. */
    int season() {
        return date.seasons();
    }

    public boolean about(int person) {
        return people.contains(person);
    }

    Entry with(List<Integer> people) {
        return with(people, words);
    }

    Entry with(List<Integer> people, Words words) {
        return with(people, words, ago);
    }

    Entry with(List<Integer> people, Words words, Words ago) {
        return new Entry(date, kind, people, mayor, number, words, ago, restored);
    }

    /** @param seasonDays the length of a season everything in the book has that doesn't say another */
    CompoundTag save(int seasonDays) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("day", date.day());
        Book.saveLength(tag, date.seasonDays(), seasonDays);
        tag.putString("kind", kind.id());
        tag.putIntArray("people", people);
        if (mayor != null) {
            tag.putUUID("mayor", mayor);
        }
        if (number != 0) {
            tag.putInt("number", number);
        }
        if (words != null) {
            tag.put("words", words.save());
        }
        if (ago != null) {
            tag.put("ago", ago.save());
        }
        if (restored) {
            tag.putBoolean("restored", true);
        }
        return tag;
    }

    /** How many people there have to be in one: the book and the chronicler name them by their place in it. */
    private static int needed(Kind kind) {
        return switch (kind) {
            case FOUNDED, OLD_VILLAGE, PEOPLE, SEASON -> 0;
            case HELPED, QUARREL, RECONCILED, HANDED, SUCCESSOR -> 2;
            default -> 1;
        };
    }

    /** @throws IllegalArgumentException if it doesn't say what happened, when, or to whom */
    static Entry load(CompoundTag tag, int seasonDays) {
        Kind kind = Kind.of(tag.getString("kind")).orElseThrow(() -> new IllegalArgumentException("no kind " + tag.getString("kind")));
        if (!tag.contains("day", Tag.TAG_INT) || !tag.contains("people", Tag.TAG_INT_ARRAY)) {
            throw new IllegalArgumentException("no day or people");
        }
        if (tag.getInt("day") < 0) {
            throw new IllegalArgumentException(kind.id() + " on day " + tag.getInt("day"));
        }
        if (tag.getIntArray("people").length < needed(kind)) {
            throw new IllegalArgumentException(kind.id() + " of too few people");
        }
        if (kind.place == Kind.Place.PRIVATE && !tag.hasUUID("mayor")) {
            throw new IllegalArgumentException(kind.id() + " of no mayor");
        }
        return new Entry(new CalendarDate(tag.getInt("day"), Book.loadLength(tag, seasonDays)), kind, Arrays.stream(tag.getIntArray("people")).boxed().toList(),
                tag.hasUUID("mayor") ? tag.getUUID("mayor") : null, tag.getInt("number"),
                tag.contains("words", Tag.TAG_COMPOUND) ? Words.load(tag.getCompound("words")) : null,
                tag.contains("ago", Tag.TAG_COMPOUND) ? Words.load(tag.getCompound("ago")) : null,
                tag.getBoolean("restored"));
    }
}
