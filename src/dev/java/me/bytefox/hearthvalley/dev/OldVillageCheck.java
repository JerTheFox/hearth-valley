package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The chronicle of a village older than it. {@code old-village}: a world {@link OldVillagePast} left behind on 0.6.1 has in its chronicle
 * what really happened there, once, and the introduction after it; {@code old-village-again}: the same after a restart, as often as
 * wanted; {@code old-village-lost}: the same once more when only the chronicle wasn't saved; {@code old-village-new}: where the mod never
 * was there is only the introduction.
 */
final class OldVillageCheck {
    private static final String KEPT = "hearthvalley-live-restored.txt";
    private static final int STEP = 2 * VillageChronicle.CHECK_TICKS + 20;

    /** The client takes them meanwhile. */
    private static final int PICTURES = 100;

    private final ServerPlayer player;
    private final IColony colony;
    private final ColonyKey key;
    private final VillageChronicle chronicle = HearthValley.running().parts().chronicles.chronicle;
    private final List<String> wrong = new ArrayList<>();
    private int ticks;

    private OldVillageCheck(ServerPlayer player, IColony colony) {
        this.player = player;
        this.colony = colony;
        key = ColonyKey.of(colony);
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        return new OldVillageCheck(player, colony)::tick;
    }

    private void tick() {
        ticks++;
        if (ticks == STEP + PICTURES) {
            LiveRuns.report(wrong.isEmpty() ? "PASS, " + chronicle.restored(key).size() + " restored" : "FAIL: " + wrong);
            LiveRuns.ongoing = null;
        }
        if (ticks != STEP) {
            return;
        }
        List<String> restored = chronicle.restored(key).stream().map(this::told).toList();
        restored.forEach(one -> LiveRuns.report("restored: {}", one));
        Entry introduction = chronicle.introduction(key).orElse(null);
        check(introduction != null && introduction.words() != null && introduction.words().occasion().equals("old_village"), "no introduction: " + introduction);
        try {
            switch (LiveRuns.run()) {
                case "old-village" -> {
                    truth(restored);
                    write(restored);
                }
                case "old-village-new" -> {
                    check(restored.isEmpty(), "the mod was never here, and yet " + restored);
                    check(chronicle.dead(key).isEmpty(), "dead " + chronicle.dead(key).size());
                    write(restored);
                }
                default -> {
                    List<String> before = Files.readAllLines(kept());
                    List<String> now = lines(restored, !LiveRuns.run().endsWith("-lost"));
                    check(before.subList(LiveRuns.run().endsWith("-lost") ? 1 : 0, before.size()).equals(now), now + " instead of " + before);
                }
            }
        } catch (IOException e) {
            check(false, "the file: " + e);
        }
        check(introductions() == 1, introductions() + " introductions");
        player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "hvdebug chronicle restored");
        player.sendSystemMessage(Component.literal(ChroniclerCheck.WORDS));
        if (introduction != null) {
            chronicle.text(key, introduction).forEach(player::sendSystemMessage);
        }
    }

    /** Everything that happened, and nothing else. */
    private void truth(List<String> restored) throws IOException {
        List<String> expected = new ArrayList<>();
        for (String line : Files.readAllLines(OldVillagePast.file(player.getServer(), OldVillagePast.PAST))) {
            String[] one = line.split(" ", 3);
            switch (one[0]) {
                case "came" -> {
                    // The calendar meets them in the next morning, unless somebody asks for their birthday before.
                    String next = Integer.parseInt(one[1]) + 1 + " arrived " + one[2];
                    expected.add(restored.contains(next) ? next : one[1] + " arrived " + one[2]);
                }
                case "grew" -> expected.add(one[1] + " grew_up " + one[2]);
                case "died" -> {
                    expected.add(one[1] + " died " + one[2]);
                    check(chronicle.dead(key).stream().anyMatch(dead -> dead.name().equals(one[2]) && dead.dayKnown() && dead.birthday().isPresent()),
                            one[2] + " isn't among the former");
                }
                case "lives" -> check(chronicle.dead(key).stream().noneMatch(dead -> dead.name().equals(one[2])), one[2] + " is taken for dead");
                case "there" -> check(restored.stream().noneMatch(told -> told.endsWith(" arrived " + line.substring(6))), line + " from the start, and came");
                case "page" -> page(one[2], (Integer.parseInt(one[1]) - 1) * 96, expected);
                default -> check(false, line);
            }
        }
        check(expected.stream().sorted().toList().equals(restored.stream().sorted().toList()), restored + " instead of " + expected);
        ICitizenData eldest = colony.getCitizenManager().getCitizens().stream().filter(one -> !one.isChild())
                .min(java.util.Comparator.comparingLong(HearthValley.running().parts().village.loneliness::since).thenComparingInt(ICitizenData::getId)).orElseThrow();
        check(chronicle.chronicler(key).map(Person::name).orElse("nobody").equals(eldest.getName()), "the eldest is " + eldest.getName());
    }

    /** As the page of a holiday has it, {@code fair fair.won Darcy Abbott|...}. */
    private static void page(String line, int year, List<String> expected) {
        String[] one = line.split(" ", 3);
        String[] names = one[2].split("\\|");
        switch (one[1]) {
            case "fair.won", "fair.alone", "fair.master" -> expected.add(year + 24 + " fair " + names[0]);
            case "tournament.winner" -> expected.add(year + 43 + " tournament " + names[0]);
            default -> LiveRuns.report("the holiday's page alone has {}", line);
        }
    }

    private void write(List<String> restored) throws IOException {
        Files.write(kept(), lines(restored, true));
    }

    /** The introduction's words first, then the rest. */
    private List<String> lines(List<String> restored, boolean introduction) {
        return Stream.concat(introduction ? chronicle.introduction(key).stream().map(one -> one.day() + " " + one.words()) : Stream.of(), restored.stream()).toList();
    }

    private Path kept() {
        return OldVillagePast.file(player.getServer(), KEPT);
    }

    private long introductions() {
        long all = 0;
        for (int year = 1; year <= 3; year++) {
            for (int season = 0; season < 4; season++) {
                all += chronicle.season(key, year, season).entries().stream().filter(one -> one.kind() == Kind.OLD_VILLAGE).count();
            }
        }
        return all;
    }

    private String told(Entry entry) {
        check(entry.words() == null, "words to " + entry);
        return entry.day() + " " + entry.kind().id() + " " + String.join(", ", entry.people().stream()
                .map(number -> chronicle.person(key, number).orElseThrow().name()).toList());
    }

    private void check(boolean good, String what) {
        if (!good) {
            wrong.add(what);
        }
    }
}
