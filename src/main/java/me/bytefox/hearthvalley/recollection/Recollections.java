package me.bytefox.hearthvalley.recollection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.memory.HelpMemory;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.voice.Telling;

/**
 * Colonists remember aloud what the chronicle has of them: a year after it happened, or when the same has just happened to
 * somebody else; and in a talk on a holiday, what the last one was like. One a day in a village, one of a kind in a season, each
 * thing once a year, what is between a colonist and a mayor to that mayor alone, and nothing while there is trouble. Server
 * thread only.
 */
public final class Recollections {
    /** The chance that a word in passing, or the first talk of a day with a colonist, is one if there is anything to remember. */
    public static final double IN_PASSING = 0.1;
    public static final double IN_TALK = 0.2;
    /** The same for a talk on a holiday that was kept a year ago too: there is but one day for it. */
    public static final double ON_HOLIDAY = 0.5;
    /** Calendar days from a year after something in which it still is "a year ago". */
    static final int YEAR_AGO = 7;
    /** Calendar days, today among them, in which something has just happened to somebody else. */
    static final int JUST_NOW = 2;
    /** Words in passing that make way for it; a trouble, a holiday, a birthday or a grudge doesn't. */
    private static final Set<String> IDLE = Set.of("bark.friend", "bark.rain", "bark.morning", "bark.day", "bark.evening", "bark.night",
            "bark.mood.pride", "bark.mood.relief");
    private static final String JOY = "bark.mood.joy";

    private final VillageChronicle chronicle;
    private final ColonyCalendar calendar;
    private final Function<ColonyKey, List<MayorBook.Past>> holidays;
    private final HelpMemory help;
    private final BiPredicate<ICitizenData, UUID> best;
    private final BiPredicate<ICitizenData, UUID> troubled;
    private final LongSupplier today;
    private Predicate<String> lines;
    private RecollectionData data = new RecollectionData();
    /** Whose next talk opens with one whatever the dice say (a debug command), by number in the chronicle. */
    private final Set<String> forced = new HashSet<>();
    /** What is being said in a village: nobody begins another, and it isn't told until it shows. */
    private final Map<ColonyKey, Recollection> coming = new HashMap<>();

    /**
     * @param holidays what a colony's past holidays are remembered for
     * @param best     whether the player is the colonist's best friend now
     * @param troubled whether now isn't the time: a raid, mourning, a grudge against the player, or another matter that comes first
     * @param lines    the occasions there are lines for
     */
    public Recollections(VillageChronicle chronicle, ColonyCalendar calendar,
                         Function<ColonyKey, List<MayorBook.Past>> holidays, HelpMemory help, BiPredicate<ICitizenData, UUID> best,
                         BiPredicate<ICitizenData, UUID> troubled, Predicate<String> lines, LongSupplier today, ModEvents events) {
        this.chronicle = chronicle;
        this.calendar = calendar;
        this.holidays = holidays;
        this.help = help;
        this.best = best;
        this.troubled = troubled;
        this.lines = lines;
        this.today = today;
        events.on(ColonyDeleted.class, deleted -> {
            coming.remove(deleted.colony());
            if (data.villages.remove(deleted.colony()) != null) {
                data.setDirty();
            }
        });
    }

    public void attach(RecollectionData data) {
        this.data = data;
        forced.clear();
        coming.clear();
    }

    /** The occasions there are lines for, instead of the mod's own. */
    public void lines(Predicate<String> lines) {
        this.lines = lines;
    }

    // When

    /** What the colonist says to the player instead of the word in passing they had, if anything; it counts by {@link #telling}. */
    public Optional<Recollection> inPassing(ICitizenData citizen, UUID player, String occasion) {
        boolean idle = IDLE.contains(occasion) || occasion.startsWith(JOY);
        return idle && may(citizen, player) && Dice.random().nextDouble() < IN_PASSING ? pick(fresh(citizen, own(citizen, player))) : Optional.empty();
    }

    /** What the colonist opens the first talk of the day with, if anything; it counts by {@link #telling}. */
    public Optional<Recollection> inTalk(ICitizenData citizen, UUID player) {
        boolean forced = this.forced.remove(teller(citizen));
        if (!forced && !may(citizen, player)) {
            return Optional.empty();
        }
        double roll = forced ? 0 : Dice.random().nextDouble();
        List<Recollection> holiday = roll < ON_HOLIDAY ? holiday(citizen) : List.of();
        List<Recollection> own = holiday.isEmpty() && roll < IN_TALK ? own(citizen, player) : List.of();
        return pick(!holiday.isEmpty() ? holiday : forced ? own : fresh(citizen, own));
    }

    /** All the colonist could tell the player now, whatever the dice and today's limits say (a debug command). */
    public List<Recollection> all(ICitizenData citizen, UUID player) {
        List<Recollection> all = new ArrayList<>(holiday(citizen));
        all.addAll(own(citizen, player));
        return all;
    }

    /** The colonist's next talk opens with one, if there is anything (a debug command). */
    public void force(ICitizenData citizen) {
        forced.add(teller(citizen));
    }

    /** Keeps count of it: while the colonist types it nobody else in the village begins another; it is told once it shows. */
    public Telling telling(ICitizenData citizen, Recollection one) {
        ColonyKey colony = ColonyKey.of(citizen.getColony());
        return new Telling() {
            @Override
            public void begins() {
                coming.put(colony, one);
            }

            @Override
            public void ended(boolean shown) {
                // The village may be gone by now, and its account with it.
                if (coming.remove(colony, one) && shown) {
                    told(colony, one);
                }
            }
        };
    }

    /** The colonist has said it: nobody in the village remembers anything else today. */
    private void told(ColonyKey colony, Recollection one) {
        int day = day(colony);
        RecollectionData.Village village = data.villages.computeIfAbsent(colony, key -> new RecollectionData.Village());
        village.last = today.getAsLong();
        village.told.values().removeIf(before -> before > day || day - before >= year());
        village.told.put(one.mark(), day);
        data.setDirty();
    }

    private boolean may(ICitizenData citizen, UUID player) {
        ColonyKey colony = ColonyKey.of(citizen.getColony());
        RecollectionData.Village village = data.villages.get(colony);
        if (citizen.isChild() || calendar.date(colony).isEmpty() || coming.containsKey(colony)
                || village != null && village.last == today.getAsLong()
                || !Colonies.member(citizen.getColony(), player) || troubled.test(citizen, player)) {
            return false;
        }
        // One who has told something says no more of the past for a season.
        String teller = chronicle.person(citizen).number() + ":";
        return lately(colony).stream().noneMatch(one -> one.startsWith(teller));
    }

    /** Without what somebody else spoke of this season: there are but a few lines for each, and a big village has a newcomer every week. */
    private List<Recollection> fresh(ICitizenData citizen, List<Recollection> all) {
        Set<String> kinds = lately(ColonyKey.of(citizen.getColony())).stream().map(Recollections::kind).collect(Collectors.toSet());
        return all.stream().filter(one -> !kinds.contains(kind(one.mark()))).toList();
    }

    private static String kind(String mark) {
        return mark.split(":")[1];
    }

    /** The marks of what was told in the village within a season. */
    private List<String> lately(ColonyKey colony) {
        RecollectionData.Village village = data.villages.get(colony);
        int from = day(colony) - calendar.table().seasonDays();
        return village == null ? List.of() : village.told.entrySet().stream().filter(one -> one.getValue() > from).map(Map.Entry::getKey).toList();
    }

    private static Optional<Recollection> pick(List<Recollection> all) {
        return all.isEmpty() ? Optional.empty() : Optional.of(all.get(Dice.random().nextInt(all.size())));
    }

    // What of their own

    private List<Recollection> own(ICitizenData citizen, UUID player) {
        IColony colony = citizen.getColony();
        ColonyKey key = ColonyKey.of(colony);
        int me = chronicle.person(citizen).number();
        int day = day(key);
        List<Entry> past = chronicle.past(key, me, player).stream().map(VillageChronicle.Past::entry).toList();
        int season = calendar.table().seasonDays();
        // A date set back leaves entries of days yet to come.
        List<Entry> lately = chronicle.since(key, day - JUST_NOW + 1).stream().filter(entry -> entry.day() <= day).toList();
        List<Recollection> all = new ArrayList<>();
        for (Entry entry : past) {
            int ago = day - entry.day();
            // By the days only while the seasons stay as long as they were: the chronicle has it in another year otherwise.
            boolean year = ago >= year() && ago < year() + YEAR_AGO && entry.date().seasonDays() == season;
            boolean like = ago >= season && lately.stream().anyMatch(now -> !now.about(me) && like(entry.kind(), now.kind()));
            String what = year || like ? what(entry, me, past, year, citizen, player) : "";
            List<String> names = what.isEmpty() ? null : others(colony, entry, me);
            if (names != null) {
                add(all, key, "past." + (year ? "year." : "like.") + what, names, me + ":" + entry.kind().id() + ":" + entry.day());
            }
        }
        return all;
    }

    /** Whether what has happened to another is what happened to them. */
    private static boolean like(Kind own, Kind now) {
        return switch (own) {
            case BORN, BORN_FIRST -> now == Kind.BORN || now == Kind.BORN_FIRST;
            case ARRIVED, GREW_UP, RETURNED, RECONCILED -> now == own;
            default -> false;
        };
    }

    /** What the lines about it are called, "" for what isn't told. */
    private String what(Entry entry, int me, List<Entry> past, boolean year, ICitizenData citizen, UUID player) {
        return switch (entry.kind()) {
            case FOUNDED, GREW_UP, RETURNED, FAIR, TOURNAMENT, DEFENDED -> entry.kind().id();
            // They speak of it as of what still is.
            case BEST_FRIEND -> best.test(citizen, player) ? "best_friend" : "";
            // The first settlers founded the village on the day they came.
            case ARRIVED -> year && past.stream().anyMatch(one -> one.kind() == Kind.FOUNDED) ? "" : "arrived";
            // Nobody remembers their own birth.
            case BORN, BORN_FIRST -> entry.people().getFirst() == me ? "" : "born";
            case HELPED -> entry.people().size() < 2 ? "" : entry.people().getFirst() == me ? "helped" : "was_helped";
            // Not if they have fallen out since, nor what they still thank the mayor for.
            case RECONCILED -> entry.people().size() < 2 || help.of(citizen, player).containsKey(RequestKind.RECONCILE)
                    || past.stream().anyMatch(one -> one.kind() == Kind.QUARREL && one.day() >= entry.day() && past.indexOf(one) > past.indexOf(entry)
                            && one.people().containsAll(entry.people())) ? "" : "reconciled";
            case HARD_REQUEST -> help.of(citizen, player).isEmpty() ? "hard_request" : "";
            default -> "";
        };
    }

    /** The name of the other one it was with, or none if it wasn't with anybody; null if they don't live here any more. */
    private List<String> others(IColony colony, Entry entry, int me) {
        int other = switch (entry.kind()) {
            case BORN, BORN_FIRST -> entry.people().getFirst();
            case HELPED, RECONCILED -> entry.people().stream().filter(one -> one != me).findFirst().orElse(0);
            default -> 0;
        };
        return other == 0 ? List.of() : chronicle.person(ColonyKey.of(colony), other)
                .filter(person -> living(colony, person.name()).anyMatch(one -> chronicle.person(one).number() == other))
                .map(person -> List.of(person.name())).orElse(null);
    }

    private static java.util.stream.Stream<ICitizenData> living(IColony colony, String name) {
        return colony.getCitizenManager().getCitizens().stream().filter(one -> one.getName().equals(name));
    }

    // What of the last holiday

    private List<Recollection> holiday(ICitizenData citizen) {
        IColony colony = citizen.getColony();
        ColonyKey key = ColonyKey.of(colony);
        Holiday holiday = calendar.festive() ? calendar.holiday(key).orElse(null) : null;
        int then = day(key) - year();
        int me = chronicle.person(citizen).number();
        if (holiday == null || then < 0 || !chronicle.sameLengthSince(key, then) || !livedHere(key, me, then)) {
            return List.of();
        }
        int year = new CalendarDate(then, calendar.table().seasonDays()).year();
        List<Recollection> all = new ArrayList<>();
        for (MayorBook.Past past : holidays.apply(key)) {
            // Who took part tells of it as their own; the one a candle was for must still be missed.
            List<String> names = !past.holiday().equals(holiday.id()) || past.year() != year ? List.of() : heroes(past);
            boolean candle = past.event().equals("remembrance.lit");
            if (!names.isEmpty() && !names.contains(citizen.getName()) && names.stream().allMatch(name -> candle
                    ? living(colony, name).findAny().isEmpty() : stillHere(colony, name, then))) {
                add(all, key, "past.holiday." + holiday.id(), names, me + ":" + holiday.id() + ":" + then);
            }
        }
        return all;
    }

    /** Whom it is told of, none for what isn't told; the rest of the names are a mayor's, a trade's or a thing's. */
    private static List<String> heroes(MayorBook.Past past) {
        String event = past.event();
        int count = event.startsWith("flowers.") || event.equals("harvest.shared") || event.equals("founding.craft") || event.equals("founding.neighbors") ? 2
                : event.startsWith("fair.") || event.equals("tournament.winner") || event.equals("remembrance.lit")
                || event.equals("gift_exchange.found") ? 1 : 0;
        return past.names().size() < count ? List.of() : past.names().subList(0, count);
    }

    /** Whether whoever had the name on that day is the one who has it now: a holiday's page keeps no more than names. */
    private boolean stillHere(IColony colony, String name, int day) {
        ColonyKey key = ColonyKey.of(colony);
        return !calendar.departed(key).contains(name)
                && living(colony, name).map(one -> chronicle.person(one).number()).filter(one -> livedHere(key, one, day)).count() == 1;
    }

    /** Whether they lived in the village on that day: something had happened to them there by then, or they were there before the chronicle was. */
    private boolean livedHere(ColonyKey colony, int person, int day) {
        List<Entry> theirs = chronicle.past(colony, person, null).stream().map(VillageChronicle.Past::entry).toList();
        return theirs.stream().anyMatch(entry -> entry.day() <= day)
                || theirs.stream().noneMatch(entry -> entry.kind() == Kind.ARRIVED || (entry.kind() == Kind.BORN || entry.kind() == Kind.BORN_FIRST) && entry.people().getFirst() == person)
                && chronicle.begins(colony).filter(begins -> begins.getKey().day() <= day).isPresent();
    }

    /** Unless it was told within a year, or there are no lines for it. */
    private void add(List<Recollection> all, ColonyKey colony, String occasion, List<String> names, String mark) {
        RecollectionData.Village village = data.villages.get(colony);
        Integer told = village == null ? null : village.told.get(mark);
        if ((told == null || told > day(colony) || day(colony) - told >= year()) && lines.test(occasion)) {
            all.add(new Recollection(occasion, names, mark));
        }
    }

    private String teller(ICitizenData citizen) {
        return ColonyKey.of(citizen.getColony()) + ":" + chronicle.person(citizen).number();
    }

    /** The colony's calendar day; before its calendar begins, the first. */
    private int day(ColonyKey colony) {
        return calendar.date(colony).map(CalendarDate::day).orElse(0);
    }

    private int year() {
        return 4 * calendar.table().seasonDays();
    }
}
