package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import io.netty.buffer.Unpooled;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.letters.LetterData;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A year of the colony calendar and a day of the next, in colonies of sixteen and of a hundred: the owner plays every
 * day but now and then misses one, talks to a few colonists, wishes whoever has a birthday a happy one and brings them
 * something they like. Each holiday comes once and only on a day someone played; each colonist's birthday comes once;
 * a mayor gets no more than two letters in a week besides one from each new friend; a special present comes once; the book with its calendar and letters survives the trip to the
 * client. A short report goes into {@code build/reports/year.txt} and {@code year-100.txt}. Run with
 * {@code ./gradlew test -PwithSlow --tests '*ColonyYear*'}.
 */
@Tag("slow")
class ColonyYearSimulation {
    private Stage stage;
    private final Random random = new Random(7);
    private final StringBuilder out = new StringBuilder();

    @AfterEach
    void tearDown() {
        if (stage != null) {
            stage.close();
        }
    }

    /** The mods of the Bytefox pack that add to presents. */
    private static final List<String> PACK = List.of("farmersdelight", "create", "supplementaries", "quark", "handcrafted", "immersive_melodies",
            "comforts", "tide", "naturalist", "twilightforest", "ars_nouveau", "beautify", "friendsandfoes", "suppsquared", "mynethersdelight");

    @Test
    void aYearInAColonyOfSixteen() throws Exception {
        year(16, 4, "year.txt");
    }

    @Test
    void aYearInAColonyOfAHundred() throws Exception {
        year(100, 10, "year-100.txt");
    }

    /** An old colony: five best friends, five close ones and ten good ones, who stay so all year. */
    @Test
    void aYearAmongOldFriends() throws Exception {
        circle = new int[] {5, 10, 20};
        year(25, 4, "year-friends.txt");
    }

    /** In a colony of old friends, up to which colonist by number they are best, close and good friends; null for a new colony. */
    private int[] circle;

    private void keepTheCircle(UUID player) {
        for (int i = 0; circle != null && i < circle[2]; i++) {
            ICitizenData citizen = stage.citizens.get(i);
            int least = i < circle[0] ? 90 : i < circle[1] ? 65 : 45;
            stage.friendship.change(citizen, player, Math.max(0, least - stage.friendship.rapport(citizen, player)));
        }
    }

    /** What comes with letters, by the month of thirty calendar days: how much, of what kind, and how much of it is raw goods. */
    private void value(List<LetterData.Letter> letters, int days) {
        Map<String, Integer> kinds = new java.util.TreeMap<>();
        Map<String, Integer> things = new java.util.TreeMap<>();
        int pieces = 0;
        int raw = 0;
        for (LetterData.Letter letter : letters) {
            ItemStack stack = stage.letters.present(letter);
            if (stack.isEmpty()) {
                continue;
            }
            String thing = stack.is(net.minecraft.world.item.Items.PAPER) ? stack.getHoverName().getString()
                    : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            pieces += stack.getCount();
            raw += thing.matches(".*(_ore|raw_|ingot|nugget|coal|diamond|emerald|experience_bottle).*") ? stack.getCount() : 0;
            things.merge(thing, stack.getCount(), Integer::sum);
            kinds.merge(letter.author().isEmpty() ? "exchange" : !letter.holiday().isEmpty() ? "holiday"
                    : stack.has(net.minecraft.core.component.DataComponents.LORE) && !stack.get(net.minecraft.core.component.DataComponents.LORE).lines().isEmpty()
                    ? "special" : "common, good and first", 1, Integer::sum);
        }
        double months = days / 30.0;
        out.append(String.format("in 30 days: %.1f presents, %.1f pieces, %.1f of raw goods; in the year by kind %s%nall that came: %s%n",
                kinds.values().stream().mapToInt(Integer::intValue).sum() / months, pieces / months, raw / months, kinds, things));
        assertEquals(0, raw, "no raw goods: " + things);
    }

    /** Members stay in the colony for {@code minutes} of the current game day, checked as the server does. */
    private void stay(int minutes) {
        for (int ticks = 0; ticks < minutes * 60 * 20; ticks += ColonyCalendar.CHECK) {
            stage.calendar.check(stage.onlinePlayers());
        }
    }

    private void year(int size, int visits, String report) throws Exception {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            names.add("Colonist " + i);
        }
        stage = new Stage(names.toArray(String[]::new));
        // Everyone at work, as in a grown colony: the presents come from their trades.
        String[] jobs = {"farmer", "miner", "builder", "baker", "fisherman", "knight", "lumberjack", "cook", "florist", "healer"};
        for (int i = 0; i < size; i++) {
            stage.job(stage.citizens.get(i), jobs[i % jobs.length]);
        }
        UUID alex = stage.player.getUUID();
        int yearDays = stage.calendarTable.yearDays();

        List<String> holidays = new ArrayList<>();
        Map<String, Integer> birthdays = new HashMap<>();
        List<Integer> calendarDays = new ArrayList<>();
        int[] birthdayGifts = new int[1];
        int[] newFriends = new int[1];
        stage.presentMods.addAll(PACK);
        stage.events.on(me.bytefox.hearthvalley.api.event.FriendshipLevelReached.class, reached -> {
            if (reached.level().equals("friend")) {
                newFriends[0]++;
            }
        });
        stage.events.on(CalendarDayStarted.class, started -> calendarDays.add(started.date().day()));
        stage.events.on(GiftGiven.class, given -> {
            if (given.birthday()) {
                birthdayGifts[0]++;
            }
        });
        Map<Integer, LetterData.Letter> all = new java.util.TreeMap<>();
        int greeted = 0;
        int skipped = 0;
        long started = System.nanoTime();
        int day = 0;
        // A year and its first day of the next: Founding Day comes on that one.
        while (calendarDays.size() < yearDays + 1) {
            day++;
            stage.nextDay();
            // One day in ten nobody plays: the calendar waits.
            if (random.nextInt(10) == 0) {
                stage.offline = true;
                stay(30);
                stage.offline = false;
                skipped++;
                continue;
            }
            stay(6);
            keepTheCircle(alex);
            if (day % 30 == 0) {
                // A raid lived through together, and someone better at their work every few days.
                stage.citizens.forEach(citizen -> stage.occasions.happened(citizen, "raid"));
            }
            if (day % 4 == 0) {
                stage.occasions.happened(stage.citizens.get(day % size), "level");
            }
            stage.calendar.today(Stage.COLONY).ifPresent(date -> stage.holidays.today(stage.colony).map(Holiday::id).ifPresent(holidays::add));
            if (calendarDays.size() == yearDays / 2) {
                // Someone dies mid-year: the Night of Remembrance is kept from then on.
                stage.events.post(new ColonistDied(stage.citizens.get(size - 1)));
            }
            for (int i = 0; i < visits; i++) {
                ICitizenData citizen = stage.citizens.get((day * visits + i) % size);
                stage.talk.open(stage.player, citizen);
                stage.talk.answer(stage.player, citizen, i % 2 == 0 ? "how" : "likes");
                stage.talk.answer(stage.player, citizen, "praise");
            }
            for (ICitizenData citizen : stage.citizens) {
                if (stage.birthdays.today(citizen)) {
                    birthdays.merge(citizen.getName(), 1, Integer::sum);
                    if (stage.talk.answer(stage.player, citizen, "birthday").occasion().equals("birthday.thanks")) {
                        greeted++;
                    }
                    String liked = stage.gifts.set(citizen).of(Taste.LIKE).get(0);
                    stage.gifts.gave(citizen, alex, Map.of(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(liked))), 1));
                }
            }
            for (LetterData.Letter letter : stage.letters.of(alex)) {
                all.putIfAbsent(letter.id(), letter);
                if (!letter.read()) {
                    stage.letters.read(alex, letter.id());
                }
                if (!letter.taken()) {
                    stage.letters.take(stage.player, letter.id());
                }
            }
        }
        double seconds = (System.nanoTime() - started) / 1e9;

        // Each holiday once, Founding Day on the first day of the second year; nothing on a day nobody played.
        assertEquals(List.of("flowers", "fair", "tournament", "harvest", "remembrance", "gift_exchange", "founding"), holidays);
        assertEquals(new ArrayList<>(new LinkedHashSet<>(calendarDays)), calendarDays, "a calendar day passes once");
        for (int i = 1; i < calendarDays.size(); i++) {
            assertEquals(calendarDays.get(i - 1) + 1, calendarDays.get(i), "the calendar never skips a day");
        }
        // Each colonist's birthday once in the year (the first day of the next can be someone's second).
        assertTrue(birthdays.values().stream().allMatch(times -> times <= 2), "birthdays " + birthdays);
        assertTrue(birthdays.size() >= size - 1, "most birthdays came: " + birthdays.size());
        assertEquals(greeted, birthdayGifts[0], "every birthday the owner wished well also counted a gift");
        // Letters: two a week at most from the colony, and the present ones carry the trade.
        List<LetterData.Letter> letters = List.copyOf(all.values());
        Map<Integer, Integer> byWeek = new HashMap<>();
        letters.stream().filter(letter -> !letter.author().isEmpty()).forEach(letter -> byWeek.merge(letter.calendarDay() / 7, 1, Integer::sum));
        int counted = byWeek.values().stream().mapToInt(Integer::intValue).sum() - newFriends[0];
        assertTrue(counted <= 2 * (yearDays / 7 + 1), "letters by week " + byWeek + ", new friends " + newFriends[0]);
        assertTrue(byWeek.values().stream().allMatch(count -> count <= 9), "one a day besides the two: " + byWeek);
        List<String> special = letters.stream().filter(letter -> letter.key().matches(".*gift_(special|rare).*"))
                .map(letter -> letter.author() + ": " + stage.letters.present(letter)).toList();
        value(letters, calendarDays.size());
        if (circle != null) {
            assertTrue(special.size() >= 3, "best friends send special presents: " + special);
        }
        assertEquals(new LinkedHashSet<>(special).size(), special.size(), "each special present once: " + special);
        Set<String> kinds = new LinkedHashSet<>();
        letters.forEach(letter -> kinds.add(letter.author().isEmpty() ? "gift_exchange" : letter.key().split("\\.")[3]));
        // The book with the calendar and the letters goes to the client and back whole.
        var contents = stage.book.contents(stage.player);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        MayorBookContents.STREAM_CODEC.encode(buf, new MayorBookContents(contents));
        int bytes = buf.writerIndex();
        assertEquals(contents, MayorBookContents.STREAM_CODEC.decode(buf).contents());

        long close = stage.citizens.stream().filter(citizen -> stage.friendship.rapport(citizen, alex) >= 60).count();
        out.append(String.format("colony of %d, %d visits a day: %d game days for %d calendar days (%d with nobody on), %.1f s%n",
                size, visits, day, calendarDays.size(), skipped, seconds));
        out.append("holidays: ").append(String.join(", ", holidays)).append(System.lineSeparator());
        out.append(String.format("birthdays: %d colonists, %d wished well, %d birthday gifts%n", birthdays.size(), greeted, birthdayGifts[0]));
        long presents = letters.stream().filter(letter -> !letter.present().isEmpty()).count();
        out.append(String.format("letters: %d in the year, %d with a present, kinds %s, weeks with letters %d, most in a week %d; "
                        + "close friends at the end %d%n", letters.size(), presents, kinds, byWeek.size(),
                byWeek.values().stream().mapToInt(Integer::intValue).max().orElse(0), close));
        long ofMods = letters.stream().map(stage.letters::present).filter(stack -> stack.is(net.minecraft.world.item.Items.PAPER)).count();
        out.append(String.format("presents: %d of new friends (%d still on their way), %d special, %d of mods with the Bytefox pack%n",
                newFriends[0], stage.letterData.save(new net.minecraft.nbt.CompoundTag(), null).getList("waiting", 8).size(), special.size(), ofMods));
        // What the calendar costs the server: a calendar day's start (birthdays, holidays, letters), the members' check
        // every twenty seconds, the book with its calendar and letters.
        long t = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            stage.calendar.next(stage.colony);
        }
        double dayMs = (System.nanoTime() - t) / 20 / 1e6;
        t = System.nanoTime();
        for (int i = 0; i < 200; i++) {
            stage.calendar.check(stage.onlinePlayers());
        }
        double checkMs = (System.nanoTime() - t) / 200 / 1e6;
        t = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            stage.book.contents(stage.player);
        }
        double bookMs = (System.nanoTime() - t) / 20 / 1e6;
        out.append(String.format("the book at the end: %d bytes; a calendar day starts in %.2f ms, the members' check %.3f ms, the book %.2f ms "
                + "(mocks included)%n", bytes, dayMs, checkMs, bookMs));
        Path file = Path.of("build", "reports", report);
        Files.createDirectories(file.getParent());
        Files.writeString(file, out, StandardCharsets.UTF_8);
    }
}
