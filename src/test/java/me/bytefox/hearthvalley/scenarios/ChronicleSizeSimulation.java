package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import io.netty.buffer.Unpooled;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.ChroniclePages.Ask;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Season;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.network.ChronicleAnswer;
import me.bytefox.hearthvalley.network.ChronicleRequest;
import me.bytefox.hearthvalley.voice.LineBook;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * How much twelve calendar years of a village of 150 take, on the disk and in the mayor's book: more of everything than a lively village has. Every ten days a
 * colonist dies and is brought back or another comes; every four days a child is born and grows up and somebody dies;
 * each day two of the village fall out and make up, and a mayor is defended and brings a hard request.
 */
@Tag("slow")
class ChronicleSizeSimulation {
    private static final int PEOPLE = 150;
    private static final int YEARS = 12;
    /** Told of however many there are: a season has room for six others. */
    private static final Set<Kind> WITHOUT_LIMIT = Set.of(Kind.DIED, Kind.DIED_RAID, Kind.RETURNED, Kind.OLD_VILLAGE);

    /** As long as MineColonies' own, and no two alike. */
    private static String name(Random dice) {
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            name.append(i == 7 ? ' ' : (char) ('a' + dice.nextInt(26)));
        }
        return name.toString();
    }

    /** Anyone but the chronicler. */
    private static ICitizenData any(Stage stage, Random dice) {
        return stage.citizens.get(1 + dice.nextInt(stage.citizens.size() - 1));
    }

    /** The largest page of each kind, and how long the server is at it. */
    private static void inTheBook(Stage stage, ChroniclePages pages, VillageChronicle chronicle) {
        int people = chronicle.dead(Stage.COLONY).stream().mapToInt(Person::number).max().orElseThrow();
        for (Ask what : List.of(Ask.YEAR, Ask.FORMER, Ask.PAST)) {
            int last = what == Ask.YEAR ? YEARS : what == Ask.PAST ? people : 1;
            int largest = 0;
            double longest = 0;
            for (int number = 1; number <= last; number++) {
                long from = System.nanoTime();
                ChroniclePages.Page page = pages.page(stage.colony, stage.player, what, number);
                longest = Math.max(longest, (System.nanoTime() - from) / 1e6);
                var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
                ChronicleAnswer.STREAM_CODEC.encode(buf, new ChronicleAnswer(new ChronicleRequest(1, what, number), page));
                largest = Math.max(largest, buf.writerIndex());
            }
            System.out.printf("%s: at most %d bytes, %.1f ms%n", what, largest, longest);
            // Minecraft takes a megabyte from the server.
            assertTrue(largest < 256 * 1024, what + ": " + largest);
        }
    }

    @Test
    void twelveYearsOfAHundredAndFifty() throws Exception {
        Random dice = new Random(7);
        String[] names = new String[PEOPLE];
        for (int i = 0; i < PEOPLE; i++) {
            names[i] = name(dice);
        }
        try (Stage stage = new Stage(names)) {
            // The chronicle alone: so many years of the whole mod take a quarter of an hour.
            ModEvents events = new ModEvents();
            ColonyCalendar calendar = new ColonyCalendar(stage.calendar::table, stage::day, events);
            Afterlife afterlife = new Afterlife(events);
            VillageChronicle chronicle = new VillageChronicle(calendar, citizen -> "grumbler", citizen -> 0, LineBook.bundled(), events, afterlife);
            ChronicleData data = new ChronicleData();
            chronicle.attach(data);
            chronicle.look(stage.colony);
            UUID alex = stage.player.getUUID();
            int id = PEOPLE;
            long longest = 0;
            int days = YEARS * 4 * 24;
            for (int day = 0; day < days; day++) {
                calendar.next(stage.colony);
                ICitizenData one = any(stage, dice);
                ICitizenData other = any(stage, dice);
                int first = chronicle.person(one).number();
                int second = chronicle.person(other).number();
                if (one != other) {
                    chronicle.write(stage.colony, Kind.QUARREL, List.of(first, second), null, 0);
                    chronicle.write(stage.colony, Kind.RECONCILED, List.of(first, second), alex, 0);
                }
                chronicle.write(stage.colony, Kind.DEFENDED, List.of(first), alex, 0);
                chronicle.write(stage.colony, Kind.BEST_FRIEND, List.of(second), alex, 0);
                chronicle.write(stage.colony, Kind.HARD_REQUEST, List.of(first), alex, 0);
                if (day % 96 == 0) {
                    chronicle.write(stage.colony, Kind.FAIR, List.of(first), alex, 0);
                    chronicle.write(stage.colony, Kind.TOURNAMENT, List.of(second), alex, 0);
                }
                if (day % 10 == 0) {
                    stage.citizens.remove(one);
                    chronicle.struck(one, day % 30 == 0 ? OptionalInt.of(day + 1) : OptionalInt.empty());
                    events.post(new ColonistDied(one, "com.minecolonies.job.farmer"));
                    if (day % 20 == 0) {
                        ICitizenData back = stage.newcomer(++id, one.getName());
                        events.post(new CitizenCameBack(Citizens.key(one), Citizens.key(back), back));
                    } else {
                        chronicle.arrived(stage.newcomer(++id, name(dice)), CitizenAddedSource.HIRED);
                    }
                }
                if (day % 4 == 0) {
                    ICitizenData child = stage.newcomer(++id, name(dice));
                    when(child.isChild()).thenReturn(true);
                    chronicle.born(stage.colony, child.getName());
                    when(child.isChild()).thenReturn(false);
                    // The village stays of a size.
                    ICitizenData old = any(stage, dice);
                    stage.citizens.remove(old);
                    events.post(new ColonistDied(old, ""));
                }
                long from = System.nanoTime();
                chronicle.look(stage.colony);
                longest = Math.max(longest, System.nanoTime() - from);
            }
            CompoundTag saved = data.save(new CompoundTag(), RegistryAccess.EMPTY);
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            NbtIo.write(saved, new java.io.DataOutputStream(raw));
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            NbtIo.writeCompressed(saved, packed);
            CompoundTag book = saved.getCompound("colonies").getCompound(Stage.COLONY.toString());
            int most = 0;
            long from = System.nanoTime();
            for (int year = 1; year <= YEARS; year++) {
                for (int season = 0; season < 4; season++) {
                    Season told = chronicle.season(Stage.COLONY, year, season);
                    long ruled = told.entries().stream().filter(entry -> !WITHOUT_LIMIT.contains(entry.kind())).count();
                    assertTrue(ruled <= 6, "year " + year + " season " + season + ": " + ruled);
                    most = Math.max(most, told.entries().size());
                }
            }
            System.out.printf("%d years of %d: %d entries, %d people, %d KB raw, %d KB on the disk; the longest look %.1f ms, a season read in %.2f ms, at most %d entries of one%n",
                    YEARS, stage.citizens.size(), book.getList("entries", 10).size(), book.getList("people", 10).size(), raw.size() / 1024, packed.size() / 1024,
                    longest / 1e6, (System.nanoTime() - from) / 1e6 / (4 * YEARS), most);
            assertTrue(packed.size() < 1024 * 1024, "over a megabyte");
            inTheBook(stage, new ChroniclePages(chronicle, stage.news), chronicle);
        }
    }
}
