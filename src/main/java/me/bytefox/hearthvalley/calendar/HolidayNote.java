package me.bytefox.hearthvalley.calendar;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * What a holiday's item or block has written on it: {@code id} is the one handed out, the same on every copy of it; the
 * colony as {@link ColonyKey} writes it and its calendar day, that day in words, the mayor it is from, and the people it
 * names, by what they are to it ({@code from}, {@code to}), so it can be kept when they are gone.
 */
public record HolidayNote(UUID id, String colony, int day, int season, int dayOfSeason, int year, UUID mayor, Map<String, String> names) {
    private static final String[] FIELDS = {"id", "colony", "day", "season", "dayOfSeason", "year", "mayor"};

    static HolidayNote of(UUID id, ColonyKey colony, CalendarDate date, UUID mayor, Map<String, String> names) {
        return new HolidayNote(id, colony.toString(), date.day(), date.season(), date.dayOfSeason(), date.year(), mayor, names);
    }

    /** Whose colony's it is; empty for one a command made up. */
    Optional<ColonyKey> from() {
        try {
            return Optional.of(ColonyKey.parse(colony));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** One of those it names; "" for nobody. */
    public String name(String who) {
        return names.getOrDefault(who, "");
    }

    /** The day it is from, with the year. */
    public Component date() {
        return Component.translatable("hearthvalley.book.village.date", Component.translatable("hearthvalley.season."
                + CalendarDate.SEASONS[season]), dayOfSeason, year);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        names.forEach(tag::putString);
        tag.putUUID("id", id);
        tag.putString("colony", colony);
        tag.putInt("day", day);
        tag.putInt("season", season);
        tag.putInt("dayOfSeason", dayOfSeason);
        tag.putInt("year", year);
        tag.putUUID("mayor", mayor);
        return tag;
    }

    /** Empty for a tag that isn't a whole note. */
    static Optional<HolidayNote> load(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.hasUUID("mayor")) {
            return Optional.empty();
        }
        Map<String, String> names = new LinkedHashMap<>();
        for (String key : tag.getAllKeys()) {
            if (tag.contains(key, CompoundTag.TAG_STRING) && !java.util.List.of(FIELDS).contains(key)) {
                names.put(key, tag.getString(key));
            }
        }
        return Optional.of(new HolidayNote(tag.getUUID("id"), tag.getString("colony"), tag.getInt("day"),
                Math.floorMod(tag.getInt("season"), CalendarDate.SEASONS.length), tag.getInt("dayOfSeason"), tag.getInt("year"),
                tag.getUUID("mayor"), Map.copyOf(names)));
    }
}
