package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.events.raid.barbarianEvent.BarbarianRaidEvent;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.HearthValleyApi;
import me.bytefox.hearthvalley.api.event.ChroniclerChanged;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Handed;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/**
 * Who writes the chronicle in real MineColonies, server side: the first there, only by the owner's or an officer's hand another,
 * no child, the next one after a death, who keeps it when the dead one is brought back and then falls to a raider; and years go by
 * until the end of a season remembers the one before. The client takes a picture of the words in both languages. {@code chronicler-again}: the same after a restart.
 */
final class ChroniclerCheck {
    /** Starts what the client takes a picture of. */
    static final String WORDS = "What the chronicler wrote:";
    private static final String KEPT = "hearthvalley-live-chronicler.txt";
    private static final int STEP = 2 * VillageChronicle.CHECK_TICKS + 20;
    private static final int YEARS = 12;

    private final ServerPlayer player;
    private final IColony colony;
    private final ColonyKey key;
    private final VillageChronicle chronicle = HearthValley.running().parts().chronicles.chronicle;
    private final ColonyCalendar calendar = HearthValley.running().parts().feasts.calendar;
    private final List<String> wrong = new ArrayList<>();
    /** Who other mods hear writes from now on. */
    private final List<String> heard = new ArrayList<>();
    private int ticks;
    private ICitizenData first;
    private ICitizenData second;
    /** Whose death is made up for the years to remember. */
    private ICitizenData other;
    private CompoundTag body;

    private ChroniclerCheck(ServerPlayer player, IColony colony) {
        this.player = player;
        this.colony = colony;
        key = ColonyKey.of(colony);
        HearthValleyApi.events().on(ChroniclerChanged.class, changed -> heard.add(changed.citizen().getName()));
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        ChroniclerCheck check = new ChroniclerCheck(player, colony);
        return LiveRuns.run().endsWith("-again") ? check::again : check::tick;
    }

    private void tick() {
        if (++ticks % STEP != 0) {
            return;
        }
        switch (ticks / STEP) {
            case 1 -> {
                calendar.next(colony);
                theFirst();
            }
            case 2 -> hands();
            case 3 -> {
                // MineColonies' own way: the body dies, and the game tells of it.
                body = (CompoundTag) second.serializeNBT(player.registryAccess());
                LivingEntity dying = second.getEntity().orElseThrow();
                dying.die(dying.damageSources().genericKill());
                check(writes().equals(first.getName()), "after the death " + writes());
                check(kinds().equals(List.of(Kind.HANDED, Kind.DIED, Kind.SUCCESSOR)), "told " + kinds());
            }
            case 4 -> {
                check(kinds().size() == 3, "told more later: " + kinds());
                colony.getCitizenManager().resurrectCivilianData(body, true, colony.getWorld(), player.blockPosition());
            }
            case 5 -> {
                check(writes().equals(first.getName()), "the one brought back took it: " + writes());
                check(kinds().equals(List.of(Kind.HANDED, Kind.DIED, Kind.SUCCESSOR, Kind.RETURNED)), "told " + kinds());
                raid();
            }
            case 6 -> {
                check(kinds().size() == 6, "told more after the raid: " + kinds());
                // Three hands, the next one after a death, and after the raid.
                check(heard.equals(List.of(second.getName(), first.getName(), second.getName(), first.getName(), writes())), "other mods heard " + heard);
                LiveRuns.report("other mods heard {}", heard);
                command("hvdebug chronicle chronicler");
                years();
            }
            case 7 -> {
                keep();
                end();
            }
            default -> {
            }
        }
    }

    private void theFirst() {
        var loneliness = HearthValley.running().parts().village.loneliness;
        List<ICitizenData> all = colony.getCitizenManager().getCitizens().stream()
                .sorted(Comparator.comparingLong(loneliness::since).thenComparingInt(ICitizenData::getId)).toList();
        all.forEach(one -> LiveRuns.report("{} {}: first seen on day {}{}{}", one.getId(), one.getName(), loneliness.since(one),
                one.isChild() ? ", a child" : "", one.getName().equals(writes()) ? ", the chronicler" : ""));
        List<ICitizenData> grown = all.stream().filter(one -> !one.isChild()).toList();
        first = grown.get(0);
        second = grown.stream().filter(one -> one != first && one.getEntity().isPresent()).findFirst().orElseThrow();
        other = grown.stream().filter(one -> one != first && one != second).findFirst().orElseThrow();
        check(writes().equals(first.getName()), "the first is " + writes() + " instead of " + first.getName());
        check(kinds().isEmpty(), "the first one is told of as a change: " + kinds());
    }

    private void hands() {
        ServerPlayer sam = FakePlayerFactory.get(player.serverLevel(), new GameProfile(UUID.nameUUIDFromBytes("sam".getBytes()), "Sam"));
        check(chronicle.hand(sam, colony, second) == Handed.NOT_ALLOWED, "a stranger may");
        var permissions = colony.getPermissions();
        permissions.addPlayer(sam.getGameProfile(), permissions.getRankFriend());
        check(chronicle.hand(sam, colony, second) == Handed.NOT_ALLOWED, "a friend may");
        ICitizenData child = colony.getCitizenManager().spawnOrCreateCitizen(null, colony.getWorld(), player.blockPosition());
        child.setIsChild(true);
        check(chronicle.hand(player, colony, child) == Handed.CHILD, "a child may write");
        check(writes().equals(first.getName()), "refused, and yet " + writes());
        permissions.setPlayerRank(sam.getUUID(), permissions.getRankOfficer(), player.level());
        check(chronicle.hand(sam, colony, second) == Handed.DONE, "an officer may not");
        check(chronicle.hand(player, colony, first) == Handed.DONE, "the owner may not");
        check(chronicle.hand(player, colony, second) == Handed.DONE, "the owner may not twice");
        check(kinds().equals(List.of(Kind.HANDED)), "told " + kinds());
        LiveRuns.report("handed: {}", text(chronicle.season(key, 1, 0).entries().getLast()));
    }

    /** The chronicler falls to a raider: whoever of the others has the lowest number tells of it, and the words so far stay. */
    private void raid() {
        Person fallen = chronicle.chronicler(key).orElseThrow();
        Person next = colony.getCitizenManager().getCitizens().stream().filter(one -> !one.isChild() && one != first).map(chronicle::person)
                .min(Comparator.comparingInt(Person::number)).orElseThrow();
        List<String> before = chronicle.season(key, 1, 0).entries().stream().map(this::text).toList();
        BarbarianRaidEvent raid = ChronicleCheck.begin(player, colony);
        String unhurt = ChronicleCheck.strike(raid, first);
        ChronicleCheck.over(raid);
        if (unhurt != null) {
            check(false, unhurt);
            return;
        }
        check(writes().equals(next.name()), "after the raid " + writes() + " instead of " + next.name());
        List<Entry> all = chronicle.season(key, 1, 0).entries();
        check(all.stream().limit(before.size()).map(this::text).toList().equals(before), "other words after the raid: " + all + " instead of " + before);
        List<Entry> told = all.subList(before.size(), all.size());
        told.forEach(entry -> LiveRuns.report("the raid: {}", text(entry)));
        if (!told.stream().map(Entry::kind).toList().equals(List.of(Kind.DIED_RAID, Kind.SUCCESSOR))) {
            check(false, "told of the raid " + told);
            return;
        }
        check(told.getFirst().people().equals(List.of(fallen.number())) && told.getFirst().number() == raid.getID(), "who fell: " + told.getFirst());
        check(told.getLast().people().equals(List.of(fallen.number(), next.number())), "who follows: " + told.getLast());
        check(told.stream().allMatch(entry -> entry.words() != null && entry.words().author() == next.number()), "not in the words of " + next.name() + ": " + told);
    }

    /** Until a season's end remembers the one of the year before. */
    private void years() {
        for (int year = 1; year <= YEARS; year++) {
            calendar.set(colony, 1, 1);
            Entry end = chronicle.season(key, year, 0).end();
            check(end != null && end.words() != null, "spring of year " + year + " has no end");
            LiveRuns.report("spring of year {}: {}", year, text(end));
            if (end.ago() != null) {
                player.sendSystemMessage(Component.literal(WORDS));
                chronicle.season(key, 1, 0).entries().stream().filter(entry -> entry.kind() == Kind.DIED_RAID || entry.kind() == Kind.SUCCESSOR)
                        .forEach(entry -> chronicle.text(key, entry).forEach(player::sendSystemMessage));
                chronicle.text(key, end).forEach(player::sendSystemMessage);
                return;
            }
            // Something for the next year to remember.
            calendar.set(colony, 2, 1);
            calendar.set(colony, 3, 1);
            calendar.set(colony, 3, 1000);
            calendar.next(colony);
            command("hvdebug chronicle add died " + other.getId());
        }
        check(false, "nothing remembered in " + YEARS + " years");
    }

    private void again() {
        if (++ticks == STEP) {
            try {
                List<String> before = Files.readAllLines(player.getServer().getServerDirectory().resolve(KEPT));
                check(before.equals(all()), "after the restart " + all() + " instead of " + before);
                LiveRuns.report("{} lines kept, the chronicler {}", before.size(), writes());
            } catch (IOException e) {
                check(false, "nothing to compare with: " + e);
            }
            end();
        }
    }

    private void end() {
        LiveRuns.report(wrong.isEmpty() ? "PASS" : "FAIL: " + wrong);
        LiveRuns.ongoing = null;
    }

    private void keep() {
        try {
            Files.write(player.getServer().getServerDirectory().resolve(KEPT), all());
        } catch (IOException e) {
            check(false, "couldn't be kept: " + e);
        }
    }

    private List<String> all() {
        List<String> all = new ArrayList<>(List.of(writes()));
        for (int year = 1; year <= YEARS; year++) {
            for (int season = 0; season < 4; season++) {
                VillageChronicle.Season told = chronicle.season(key, year, season);
                told.entries().forEach(entry -> all.add(entry.kind().id() + " " + entry.words()));
                if (told.end() != null) {
                    all.add(told.end().words() + " " + told.end().ago());
                }
            }
        }
        return all;
    }

    private String writes() {
        return chronicle.chronicler(key).map(Person::name).orElse("nobody");
    }

    /** What the first season has after the words an old village begins with. */
    private List<Kind> kinds() {
        return chronicle.season(key, 1, 0).entries().stream().map(Entry::kind).filter(kind -> kind != Kind.OLD_VILLAGE).toList();
    }

    private String text(Entry entry) {
        return entry.words() + " " + String.join(" ", chronicle.text(key, entry).stream().map(one -> one.getString()).toList());
    }

    private void command(String command) {
        player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
    }

    private void check(boolean good, String what) {
        if (!good) {
            wrong.add(what + " at tick " + ticks);
        }
    }
}
