package me.bytefox.hearthvalley.letters;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/** The letters each player has had from colonists and what presents came with them, saved with the world in {@code data/hearthvalley_letters.dat}. */
public final class LetterData extends SavedData {
    public static final String NAME = "hearthvalley_letters";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 3;

    /**
     * A letter.
     *
     * @param colony      the author's colony
     * @param author      the author's name; "" for a gift with no name on it
     * @param key         the lang key of the text
     * @param holiday     the holiday it speaks of, by id, or ""; in one that brings a present back ({@link Letters#BACK}), whom it was for
     * @param present     what came with it, as SNBT (enchantments and all), or ""
     * @param calendarDay the colony's calendar day it was written on
     */
    public record Letter(int id, ColonyKey colony, String author, String key, String holiday, String present, int calendarDay,
                         boolean read, boolean taken) {
        /** Something of the player's own came back with it and they haven't taken it. */
        boolean owed() {
            return key.equals(Letters.BACK) && !taken;
        }

        Letter opened() {
            return new Letter(id, colony, author, key, holiday, present, calendarDay, true, taken);
        }

        /** Friends don't add to these past {@link Letters#PILE}: not read, or with something left inside. */
        boolean piled() {
            return !read || !taken;
        }

        Letter numbered(int id) {
            return new Letter(id, colony, author, key, holiday, present, calendarDay, read, taken);
        }

        Letter emptied() {
            return new Letter(id, colony, author, key, holiday, present, calendarDay, true, true);
        }
    }

    private final Map<UUID, List<Letter>> letters = new HashMap<>();
    /** The calendar day of the last special present each player had from each colony. */
    private final Map<UUID, Map<ColonyKey, Integer>> special = new HashMap<>();
    /** The calendar days signed letters of the last week came to each player from each colony, whatever became of them. */
    private final Map<UUID, Map<ColonyKey, List<Integer>>> written = new HashMap<>();
    /** By {@code colony:citizen:player}, how many of their three special presents the colonist has given the player. */
    private final Map<String, Integer> specials = new HashMap<>();
    /** By {@code colony:citizen:player}, the last occasion of each kind a present was for: the game day it happened. */
    private final Map<String, Map<String, Long>> marked = new HashMap<>();
    /** New friends whose first present is on its way, as {@code colony:citizen:player}, the longest waiting first. */
    private final List<String> waiting = new ArrayList<>();
    /** Calendar days friends' letters are counted over. */
    private static final int WEEK = 7;
    /** Characters of a present saved as one text, three bytes each at most. */
    private static final int PIECE = 20000;
    private int next = 1;

    public static Factory<LetterData> factory() {
        return DataVersions.factory(NAME, VERSION, LetterData::new, LetterData::load,
                // 2: colonies are known by their dimension too.
                LetterData::withDimensions,
                // 3: special presents given, new friends' first presents and presents for occasions: none in an older world.
                tag -> {
                });
    }

    /** The player's letters, newest last. */
    List<Letter> of(UUID player) {
        return letters.getOrDefault(player, List.of());
    }

    Integer special(UUID player, ColonyKey colony) {
        return special.getOrDefault(player, Map.of()).get(colony);
    }

    void special(UUID player, ColonyKey colony, int calendarDay) {
        special.computeIfAbsent(player, id -> new HashMap<>()).put(colony, calendarDay);
        setDirty();
    }

    /** How many of their special presents the colonist has given the player, by {@code colony:citizen:player}. */
    int specials(String bond) {
        return specials.getOrDefault(bond, 0);
    }

    void specials(String bond, int given) {
        specials.put(bond, given);
        setDirty();
    }

    /** Whether a present for what happened that game day has come. */
    boolean isMarked(String bond, String kind, long day) {
        return marked.getOrDefault(bond, Map.of()).getOrDefault(kind, -1L) >= day;
    }

    void marked(String bond, String kind, long day) {
        marked.computeIfAbsent(bond, id -> new HashMap<>()).put(kind, day);
        setDirty();
    }

    /** New friends whose first present is on its way. */
    List<String> waiting() {
        return List.copyOf(waiting);
    }

    void waits(String bond) {
        if (!waiting.contains(bond)) {
            waiting.add(bond);
            setDirty();
        }
    }

    void waitsNoMore(String bond) {
        if (waiting.remove(bond)) {
            setDirty();
        }
    }

    /** A colonist brought back has a new key. */
    void move(String from, String to) {
        UnaryOperator<String> moved = bond -> Citizens.moved(bond, from, to);
        boolean queued = waiting.stream().anyMatch(bond -> !moved.apply(bond).equals(bond));
        waiting.replaceAll(moved);
        if (Citizens.move(specials, from, to) | Citizens.move(marked, from, to) | queued) {
            setDirty();
        }
    }

    void removeIf(Predicate<String> citizen) {
        Predicate<String> gone = bond -> citizen.test(Citizens.citizenOf(bond));
        if (specials.keySet().removeIf(gone) | marked.keySet().removeIf(gone) | waiting.removeIf(gone)) {
            setDirty();
        }
    }

    /** How many signed letters the player had from the colony in the seven calendar days up to this one. */
    long thisWeek(UUID player, ColonyKey colony, int calendarDay) {
        return written.getOrDefault(player, Map.of()).getOrDefault(colony, List.of()).stream()
                .filter(day -> calendarDay - day < WEEK && day <= calendarDay).count();
    }

    /** @param counts whether the letter is one of the few a week */
    Letter add(UUID player, ColonyKey colony, String author, String key, String holiday, String present, int calendarDay, boolean counts) {
        Letter letter = new Letter(next++, colony, author, key, holiday, present, calendarDay, false, present.isEmpty());
        letters.computeIfAbsent(player, id -> new ArrayList<>()).add(letter);
        if (counts) {
            List<Integer> days = written.computeIfAbsent(player, id -> new HashMap<>()).computeIfAbsent(colony, id -> new ArrayList<>());
            days.removeIf(day -> calendarDay - day >= WEEK);
            days.add(calendarDay);
        }
        setDirty();
        return letter;
    }

    void replace(UUID player, Letter letter) {
        List<Letter> list = letters.get(player);
        if (list != null) {
            list.replaceAll(old -> old.id() == letter.id() ? letter : old);
            setDirty();
        }
    }

    /** The player throws away the colony's read letters with nothing left to take; how many. */
    int clearRead(UUID player, ColonyKey colony) {
        List<Letter> list = letters.get(player);
        int before = list == null ? 0 : list.size();
        if (list != null && list.removeIf(letter -> letter.colony().equals(colony) && letter.read() && letter.taken())) {
            setDirty();
        }
        return list == null ? 0 : before - list.size();
    }

    /**
     * A deleted colony's letters go, as its id may go to a new colony. Those with something of the player's own that came
     * back and is still inside stay.
     */
    void forget(ColonyKey colony) {
        boolean gone = false;
        for (List<Letter> list : letters.values()) {
            gone |= list.removeIf(letter -> letter.colony().equals(colony) && !letter.owed());
        }
        for (Map<ColonyKey, Integer> last : special.values()) {
            gone |= last.remove(colony) != null;
        }
        for (Map<ColonyKey, List<Integer>> days : written.values()) {
            gone |= days.remove(colony) != null;
        }
        if (gone) {
            setDirty();
        }
    }

    /** Read letters with nothing left to take beyond the newest {@code kept} are thrown away. */
    void prune(UUID player, int kept) {
        List<Letter> list = letters.get(player);
        if (list == null) {
            return;
        }
        long done = list.stream().filter(letter -> letter.read() && letter.taken()).count();
        for (int i = 0; i < list.size() && done > kept; ) {
            Letter letter = list.get(i);
            if (letter.read() && letter.taken()) {
                list.remove(i);
                done--;
                setDirty();
            } else {
                i++;
            }
        }
    }

    /**
     * Colonies are known by their dimension too; the week's letters are counted apart from the box, from those still in
     * it; the day of the last special present is each colony's own: of the colony whose present came that day, or of
     * every one if that letter is gone, as it held for every one before.
     */
    private static void withDimensions(CompoundTag tag) {
        OldKeys keys = OldKeys.current();
        CompoundTag players = tag.getCompound("players");
        CompoundTag special = tag.getCompound("special");
        CompoundTag written = new CompoundTag();
        CompoundTag specialByColony = new CompoundTag();
        Set<String> all = new HashSet<>(players.getAllKeys());
        all.addAll(special.getAllKeys());
        for (String player : all) {
            Map<String, List<Integer>> days = new HashMap<>();
            Set<String> from = new HashSet<>();
            for (Tag one : players.getList(player, Tag.TAG_COMPOUND)) {
                CompoundTag letter = (CompoundTag) one;
                String colony = keys.colony(letter.getInt("colony")).toString();
                letter.putString("colony", colony);
                if (letter.getString("author").isEmpty()) {
                    continue;
                }
                days.computeIfAbsent(colony, id -> new ArrayList<>()).add(letter.getInt("day"));
                if (!letter.getString("present").isEmpty() && special.contains(player) && letter.getInt("day") == special.getInt(player)) {
                    from.add(colony);
                }
            }
            CompoundTag daysTag = new CompoundTag();
            days.forEach(daysTag::putIntArray);
            written.put(player, daysTag);
            if (special.contains(player)) {
                if (from.isEmpty()) {
                    keys.all().forEach(colony -> from.add(colony.toString()));
                }
                CompoundTag last = new CompoundTag();
                from.forEach(colony -> last.putInt(colony, special.getInt(player)));
                specialByColony.put(player, last);
            }
        }
        tag.put("special", specialByColony);
        tag.put("written", written);
    }

    private static LetterData load(CompoundTag tag) {
        LetterData data = new LetterData();
        CompoundTag players = tag.getCompound("players");
        for (String key : players.getAllKeys()) {
            try {
                List<Letter> list = new ArrayList<>();
                for (Tag one : players.getList(key, Tag.TAG_COMPOUND)) {
                    CompoundTag l = (CompoundTag) one;
                    list.add(new Letter(l.getInt("id"), ColonyKey.parse(l.getString("colony")), l.getString("author"), l.getString("key"), l.getString("holiday"),
                            present(l), l.getInt("day"), l.getBoolean("read"), l.getBoolean("taken")));
                }
                data.letters.put(UUID.fromString(key), list);
            } catch (RuntimeException e) {
                // One player's box: the others keep theirs.
                HearthValley.LOGGER.error("The letters of {} can't be read", key, e);
                DataVersions.damaged(NAME);
            }
        }
        data.number(tag.getInt("next"));
        CompoundTag special = tag.getCompound("special");
        for (String player : special.getAllKeys()) {
            CompoundTag last = special.getCompound(player);
            Map<ColonyKey, Integer> read = data.special.computeIfAbsent(UUID.fromString(player), id -> new HashMap<>());
            last.getAllKeys().forEach(colony -> read.put(ColonyKey.parse(colony), last.getInt(colony)));
        }
        CompoundTag written = tag.getCompound("written");
        for (String player : written.getAllKeys()) {
            CompoundTag days = written.getCompound(player);
            Map<ColonyKey, List<Integer>> read = data.written.computeIfAbsent(UUID.fromString(player), id -> new HashMap<>());
            for (String colony : days.getAllKeys()) {
                List<Integer> list = new ArrayList<>();
                for (int day : days.getIntArray(colony)) {
                    list.add(day);
                }
                read.put(ColonyKey.parse(colony), list);
            }
        }
        CompoundTag given = tag.getCompound("specials");
        given.getAllKeys().forEach(bond -> data.specials.put(bond, given.getInt(bond)));
        CompoundTag marked = tag.getCompound("marked");
        for (String bond : marked.getAllKeys()) {
            CompoundTag kinds = marked.getCompound(bond);
            kinds.getAllKeys().forEach(kind -> data.marked.computeIfAbsent(bond, id -> new HashMap<>()).put(kind, kinds.getLong(kind)));
        }
        tag.getList("waiting", Tag.TAG_STRING).forEach(bond -> data.waiting.add(bond.getAsString()));
        return data;
    }

    /** No two letters have one number, whatever became of the count of them in the file. */
    private void number(int next) {
        this.next = Math.max(next, 1 + letters.values().stream().flatMap(List::stream).mapToInt(Letter::id).max().orElse(0));
        for (List<Letter> list : letters.values()) {
            Set<Integer> taken = new HashSet<>();
            list.replaceAll(letter -> taken.add(letter.id()) ? letter : letter.numbered(this.next++));
        }
    }

    /** The game writes a text of 65,535 bytes at most: a longer present is kept in pieces. */
    private static Tag present(String present) {
        if (present.length() <= PIECE) {
            return StringTag.valueOf(present);
        }
        ListTag pieces = new ListTag();
        for (int from = 0; from < present.length(); from += PIECE) {
            pieces.add(StringTag.valueOf(present.substring(from, Math.min(present.length(), from + PIECE))));
        }
        return pieces;
    }

    private static String present(CompoundTag letter) {
        return letter.get("present") instanceof ListTag pieces ? pieces.stream().map(Tag::getAsString).collect(Collectors.joining())
                : letter.getString("present");
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("next", next);
        CompoundTag players = new CompoundTag();
        letters.forEach((player, list) -> {
            ListTag saved = new ListTag();
            for (Letter letter : list) {
                CompoundTag l = new CompoundTag();
                l.putInt("id", letter.id());
                l.putString("colony", letter.colony().toString());
                l.putString("author", letter.author());
                l.putString("key", letter.key());
                l.putString("holiday", letter.holiday());
                l.put("present", present(letter.present()));
                l.putInt("day", letter.calendarDay());
                l.putBoolean("read", letter.read());
                l.putBoolean("taken", letter.taken());
                saved.add(l);
            }
            players.put(player.toString(), saved);
        });
        tag.put("players", players);
        CompoundTag specialTag = new CompoundTag();
        special.forEach((player, last) -> {
            CompoundTag saved = new CompoundTag();
            last.forEach((colony, day) -> saved.putInt(colony.toString(), day));
            specialTag.put(player.toString(), saved);
        });
        tag.put("special", specialTag);
        CompoundTag writtenTag = new CompoundTag();
        written.forEach((player, days) -> {
            CompoundTag saved = new CompoundTag();
            days.forEach((colony, list) -> saved.putIntArray(colony.toString(), list));
            writtenTag.put(player.toString(), saved);
        });
        tag.put("written", writtenTag);
        CompoundTag specialsTag = new CompoundTag();
        specials.forEach(specialsTag::putInt);
        tag.put("specials", specialsTag);
        CompoundTag markedTag = new CompoundTag();
        marked.forEach((bond, kinds) -> {
            CompoundTag saved = new CompoundTag();
            kinds.forEach(saved::putLong);
            markedTag.put(bond, saved);
        });
        tag.put("marked", markedTag);
        ListTag waitingTag = new ListTag();
        waiting.forEach(bond -> waitingTag.add(StringTag.valueOf(bond)));
        tag.put("waiting", waitingTag);
        return DataVersions.stamp(tag, VERSION);
    }
}
