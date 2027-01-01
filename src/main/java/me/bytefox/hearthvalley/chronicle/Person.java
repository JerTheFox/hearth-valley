package me.bytefox.hearthvalley.chronicle;

import java.util.Optional;
import java.util.UUID;

import me.bytefox.hearthvalley.calendar.CalendarDate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Somebody who lives or lived in the village, by a number that is theirs forever: MineColonies' own goes to a newcomer
 * once they die. Kept with the chronicle and never let go while an entry tells of them.
 */
public final class Person {
    /** Theirs alone in this colony's chronicle, from 1. */
    final int number;
    String name;
    /** False too for one of whom the mod never knew it: who was dead before the chronicle, and those with only a name. */
    boolean female;
    boolean child;
    /** {@link me.bytefox.hearthvalley.colony.Citizens#key} while MineColonies knows them or may bring them back, "" after. */
    String citizen;
    /** The calendar day they died, -1 for the living. */
    int died = -1;
    /** Whether {@link #died} is the day; false for one of whom nobody knows it. */
    private boolean dayKnown = true;
    /** The dead one's birthday as a day of the year, -1 for unknown. */
    private int birthday = -1;
    /** How long a season was when they died: both days go by that. */
    int seasonDays;
    /** Only the name is known, from an old holiday: nobody met later is them, and whether they live nobody can tell. */
    boolean nameOnly;
    /** The translation key of what they worked as when they died, "" for nothing. */
    String job = "";
    /** Who they are among the calendar's departed, null for the living. */
    UUID departed;

    Person(int number, String name, boolean female, boolean child, String citizen) {
        this.number = number;
        this.name = name;
        this.female = female;
        this.child = child;
        this.citizen = citizen;
    }

    /** They died: the day and the birthday are -1 if nobody knows them. */
    void dies(UUID departed, int day, String job, int birthday, int seasonDays) {
        this.departed = departed;
        this.died = Math.max(0, day);
        this.dayKnown = day >= 0;
        this.job = job;
        this.birthday = birthday;
        this.seasonDays = seasonDays;
    }

    /** They live again. */
    void lives() {
        departed = null;
        died = -1;
        dayKnown = true;
        job = "";
        birthday = -1;
    }

    public int number() {
        return number;
    }

    /** As they are called now, or were last. */
    public String name() {
        return name;
    }

    public boolean female() {
        return female;
    }

    public boolean dead() {
        return died >= 0;
    }

    /** The calendar day they died, -1 for the living; to be shown only if {@link #dayKnown}. */
    public int died() {
        return died;
    }

    /** That day as a date; only for the dead. */
    public CalendarDate death() {
        return new CalendarDate(died, seasonDays);
    }

    /** Whether only the name is known, from an old holiday: neither living nor dead, and with no past to tell. */
    public boolean nameOnly() {
        return nameOnly;
    }

    /** Whether it is known when the dead one died; if not, {@link #died} is no day to show. */
    public boolean dayKnown() {
        return !dead() || dayKnown;
    }

    /** The dead one's birthday, whose year means nothing; empty for the living, whose the calendar has, and if it isn't known. */
    public Optional<CalendarDate> birthday() {
        return birthday < 0 ? Optional.empty() : Optional.of(new CalendarDate(birthday, seasonDays));
    }

    /** The translation key of the dead one's last job, "" for none. */
    public String job() {
        return job;
    }

    /** @param length the length of a season everything in the book has that doesn't say another */
    CompoundTag save(int length) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("number", number);
        tag.putString("name", name);
        tag.putBoolean("female", female);
        if (child) {
            tag.putBoolean("child", true);
        }
        if (!citizen.isEmpty()) {
            tag.putString("citizen", citizen);
        }
        if (dead()) {
            tag.putInt("died", died);
            Book.saveLength(tag, seasonDays, length);
            tag.putString("job", job);
            if (!dayKnown) {
                tag.putBoolean("dayUnknown", true);
            }
            if (birthday >= 0) {
                tag.putInt("birthday", birthday);
            }
        }
        if (nameOnly) {
            tag.putBoolean("nameOnly", true);
        }
        if (departed != null) {
            tag.putUUID("departed", departed);
        }
        return tag;
    }

    /** @throws IllegalArgumentException if it doesn't say who they are */
    static Person load(CompoundTag tag, int length) {
        if (tag.getInt("number") < 1 || !tag.contains("name", Tag.TAG_STRING)) {
            throw new IllegalArgumentException("no number or name");
        }
        Person person = new Person(tag.getInt("number"), tag.getString("name"), tag.getBoolean("female"), tag.getBoolean("child"),
                tag.getString("citizen"));
        person.died = tag.contains("died", Tag.TAG_INT) ? tag.getInt("died") : -1;
        person.seasonDays = Book.loadLength(tag, length);
        person.job = tag.getString("job");
        person.dayKnown = !tag.getBoolean("dayUnknown");
        person.birthday = tag.contains("birthday", Tag.TAG_INT) ? tag.getInt("birthday") : -1;
        person.nameOnly = tag.getBoolean("nameOnly");
        person.departed = tag.hasUUID("departed") ? tag.getUUID("departed") : null;
        return person;
    }
}
