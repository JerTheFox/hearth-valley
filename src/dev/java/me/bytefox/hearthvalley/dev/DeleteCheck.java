package me.bytefox.hearthvalley.dev;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Deleting a colony on real MineColonies: the mod gets its word and drops everything it kept for the colony. A friend,
 * a bond, a letter, a known birthday and the calendar are made first with {@code /hvdebug}; then MineColonies deletes
 * the colony (its buildings stay), and each of the mod's saved files is searched for the colony's key: keys {@code key}
 * and {@code key:...}, values {@code key}, {@code key:...} and {@code player:key}. PASS when there was some before and none after.
 */
final class DeleteCheck {
    private static final int STEP = 40;

    private final ServerPlayer player;
    private final IColony colony;
    private final int id;
    private final String key;
    private Map<String, Integer> before;
    private int ticks;

    private DeleteCheck(ServerPlayer player, IColony colony) {
        this.player = player;
        this.colony = colony;
        this.id = colony.getID();
        this.key = ColonyKey.of(colony).toString();
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        LiveRuns.placeColonist(player, colony);
        return new DeleteCheck(player, colony)::tick;
    }

    private void tick() {
        ticks++;
        if (ticks == STEP) {
            int friend = LiveRuns.placed;
            int other = colony.getCitizenManager().getCitizens().stream().mapToInt(c -> c.getId()).filter(c -> c != friend).findFirst()
                    .orElse(friend);
            for (String command : List.of("calendar next", "friendship " + friend + " 70", "bond " + friend + " " + other + " 45",
                    "letter " + friend + " common", "birthday " + friend + " learn")) {
                player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "hvdebug " + command);
            }
        } else if (ticks == 2 * STEP) {
            before = traces();
            LiveRuns.report("before deleting colony {}: {}", id, before);
            IColonyManager.getInstance().deleteColonyByDimension(id, false, colony.getDimension());
        } else if (ticks == 3 * STEP) {
            Map<String, Integer> after = traces();
            LiveRuns.report("after: {}", after);
            boolean some = before.values().stream().mapToInt(Integer::intValue).sum() > 0;
            boolean none = after.values().stream().allMatch(count -> count == 0);
            boolean gone = IColonyManager.getInstance().getColonyByDimension(id, colony.getDimension()) == null;
            LiveRuns.report(some && none && gone ? "PASS, the deleted colony left nothing in the mod's data"
                    : "FAIL, colony gone " + gone + ", traces before " + some + ", left " + after);
            LiveRuns.ongoing = null;
        }
    }

    /** How many traces of the colony each of the mod's saved files holds. */
    private Map<String, Integer> traces() {
        Map<String, Integer> found = new LinkedHashMap<>();
        var storage = player.getServer().overworld().getDataStorage();
        var registries = player.getServer().registryAccess();
        count(found, "afterlife", storage.computeIfAbsent(me.bytefox.hearthvalley.afterlife.AfterlifeData.factory(),
                me.bytefox.hearthvalley.afterlife.AfterlifeData.NAME), registries);
        count(found, "bonds", storage.computeIfAbsent(me.bytefox.hearthvalley.bonds.BondsData.factory(),
                me.bytefox.hearthvalley.bonds.BondsData.NAME), registries);
        count(found, "book_news", storage.computeIfAbsent(me.bytefox.hearthvalley.book.BookNewsData.factory(),
                me.bytefox.hearthvalley.book.BookNewsData.NAME), registries);
        count(found, "handover", storage.computeIfAbsent(me.bytefox.hearthvalley.book.HandoverData.factory(),
                me.bytefox.hearthvalley.book.HandoverData.NAME), registries);
        count(found, "calendar", storage.computeIfAbsent(me.bytefox.hearthvalley.calendar.CalendarData.factory(),
                me.bytefox.hearthvalley.calendar.CalendarData.NAME), registries);
        count(found, "feed", storage.computeIfAbsent(me.bytefox.hearthvalley.feed.FeedData.factory(),
                me.bytefox.hearthvalley.feed.FeedData.NAME), registries);
        count(found, "friendship", storage.computeIfAbsent(me.bytefox.hearthvalley.friendship.FriendshipData.factory(),
                me.bytefox.hearthvalley.friendship.FriendshipData.NAME), registries);
        count(found, "gifts", storage.computeIfAbsent(me.bytefox.hearthvalley.gifts.GiftData.factory(),
                me.bytefox.hearthvalley.gifts.GiftData.NAME), registries);
        count(found, "grief", storage.computeIfAbsent(me.bytefox.hearthvalley.grief.GriefData.factory(),
                me.bytefox.hearthvalley.grief.GriefData.NAME), registries);
        count(found, "growth", storage.computeIfAbsent(me.bytefox.hearthvalley.growth.GrowthData.factory(),
                me.bytefox.hearthvalley.growth.GrowthData.NAME), registries);
        count(found, "letters", storage.computeIfAbsent(me.bytefox.hearthvalley.letters.LetterData.factory(),
                me.bytefox.hearthvalley.letters.LetterData.NAME), registries);
        count(found, "personalities", storage.computeIfAbsent(me.bytefox.hearthvalley.personality.PersonalityData.factory(),
                me.bytefox.hearthvalley.personality.PersonalityData.NAME), registries);
        count(found, "talks", storage.computeIfAbsent(me.bytefox.hearthvalley.talk.TalkData.factory(),
                me.bytefox.hearthvalley.talk.TalkData.NAME), registries);
        count(found, "village", storage.computeIfAbsent(me.bytefox.hearthvalley.village.VillageData.factory(),
                me.bytefox.hearthvalley.village.VillageData.NAME), registries);
        return found;
    }

    private void count(Map<String, Integer> found, String name, SavedData data, net.minecraft.core.HolderLookup.Provider registries) {
        found.put(name, walk(data.save(new CompoundTag(), registries)));
    }

    private int walk(Tag tag) {
        int n = 0;
        if (tag instanceof CompoundTag compound) {
            for (String name : compound.getAllKeys()) {
                Tag value = compound.get(name);
                if (name.equals(key) || name.startsWith(key + ":")) {
                    n++;
                }
                n += walk(value);
            }
        } else if (tag instanceof ListTag list) {
            for (Tag item : list) {
                n += walk(item);
            }
        } else if (tag instanceof StringTag text && (text.getAsString().equals(key) || text.getAsString().startsWith(key + ":")
                || text.getAsString().endsWith(":" + key))) {
            n++;
        }
        return n;
    }
}
