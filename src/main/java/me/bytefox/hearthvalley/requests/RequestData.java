package me.bytefox.hearthvalley.requests;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The colonies' requests, the schedule they come by and how they ended lately, saved with the world in {@code data/hearthvalley_requests.dat}. What
 * is over stays a day more, for the book. A world from before requests has no such file and starts with none.
 */
public final class RequestData extends SavedData {
    public static final String NAME = "hearthvalley_requests";
    static final int VERSION = 1;

    /** When requests come in one colony. */
    static final class Colony {
        RequestSchedule schedule = new RequestSchedule();
        /** Ticks each player has been in the colony today. */
        final Map<UUID, Integer> near = new HashMap<>();
        /** Those who played on the day that ended, while its requests wait for the colonists to get up; empty when nothing waits. */
        final Set<UUID> due = new HashSet<>();
        RequestHistory history = new RequestHistory();
        /** By item, the day from which the colony asks for it again. */
        final Map<String, Long> resting = new HashMap<>();
    }

    /** By id, in the order they were asked. */
    final Map<UUID, Request> requests = new LinkedHashMap<>();
    private final Map<String, Colony> colonies = new HashMap<>();

    public static Factory<RequestData> factory() {
        return DataVersions.factory(NAME, VERSION, RequestData::new, RequestData::load);
    }

    Colony colony(ColonyKey key) {
        return colonies.computeIfAbsent(key.toString(), colony -> new Colony());
    }

    void forget(ColonyKey colony) {
        if (colonies.remove(colony.toString()) != null | requests.values().removeIf(request -> request.isIn(colony))) {
            setDirty();
        }
    }

    /** The schedules drop colonists who are gone for good; true if there were any. */
    boolean forgetCitizens(Predicate<String> gone) {
        boolean any = false;
        for (var colony : colonies.entrySet()) {
            for (int citizen : colony.getValue().schedule.citizens()) {
                if (gone.test(Citizens.key(colony.getKey(), citizen))) {
                    colony.getValue().schedule.forget(citizen);
                    any = true;
                }
            }
        }
        return any;
    }

    private static RequestData load(CompoundTag tag) {
        RequestData data = new RequestData();
        for (Tag each : DataVersions.list(NAME, tag, "requests", Tag.TAG_COMPOUND)) {
            DataVersions.piece(NAME, "A request", () -> {
                Request request = Request.load((CompoundTag) each);
                data.requests.put(request.id(), request);
            });
        }
        CompoundTag colonies = DataVersions.compound(NAME, tag, "colonies");
        for (String key : colonies.getAllKeys()) {
            DataVersions.piece(NAME, "Colony " + key, () -> {
                String colony = ColonyKey.parse(key).toString();
                data.colonies.put(colony, load(colony, DataVersions.compound(NAME, colonies, key)));
            });
        }
        return data;
    }

    private static Colony load(String key, CompoundTag saved) {
        Colony colony = new Colony();
        DataVersions.piece(NAME, "When requests come in colony " + key, () ->
                colony.schedule = RequestSchedule.load(NAME, DataVersions.compound(NAME, saved, "schedule")));
        CompoundTag near = DataVersions.compound(NAME, saved, "near");
        near.getAllKeys().forEach(id -> DataVersions.piece(NAME, "A player near colony " + key, () -> colony.near.put(UUID.fromString(id), near.getInt(id))));
        DataVersions.list(NAME, saved, "due", Tag.TAG_INT_ARRAY).forEach(id ->
                DataVersions.piece(NAME, "Who played in colony " + key, () -> colony.due.add(NbtUtils.loadUUID(id))));
        colony.history = RequestHistory.load(DataVersions.list(NAME, saved, "history", Tag.TAG_INT_ARRAY));
        CompoundTag resting = DataVersions.compound(NAME, saved, "resting");
        resting.getAllKeys().forEach(item -> colony.resting.put(item, resting.getLong(item)));
        return colony;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag all = new ListTag();
        requests.values().forEach(request -> all.add(request.save()));
        tag.put("requests", all);
        CompoundTag byColony = new CompoundTag();
        colonies.forEach((key, colony) -> {
            CompoundTag saved = new CompoundTag();
            saved.put("schedule", colony.schedule.save());
            CompoundTag near = new CompoundTag();
            colony.near.forEach((player, ticks) -> near.putInt(player.toString(), ticks));
            saved.put("near", near);
            ListTag due = new ListTag();
            colony.due.stream().sorted().forEach(player -> due.add(NbtUtils.createUUID(player)));
            saved.put("due", due);
            saved.put("history", colony.history.save());
            CompoundTag resting = new CompoundTag();
            colony.resting.forEach(resting::putLong);
            saved.put("resting", resting);
            byColony.put(key, saved);
        });
        tag.put("colonies", byColony);
        return DataVersions.stamp(tag, VERSION);
    }
}
