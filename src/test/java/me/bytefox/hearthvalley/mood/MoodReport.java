package me.bytefox.hearthvalley.mood;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.content.ContentLibrary;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Not a check but a report: a week of play in a few colonies, looked at every five seconds as {@link ColonyWatch} does,
 * to see how long each mood leads and how often it changes. Written to {@code build/reports/moods.txt}. Run with
 * {@code ./gradlew test -PwithSlow --tests '*MoodReport*'}.
 */
@Tag("slow")
class MoodReport {
    private static final long DAY = MoodTable.DAY;
    private static final long STEP = ColonyWatch.CHECK_TICKS;
    private final StringBuilder out = new StringBuilder();

    /** What happens at a moment of the week, as the watch would tell the moods. */
    private interface Week {
        void at(long day, long time, ColonyMoods moods, IColony colony);
    }

    @Test
    void report() throws Exception {
        colony("growing colony: 3 buildings and a newcomer a day, a raid every third night, a birth on day 3, an outbreak "
                + "on day 4, a death on day 5", (day, time, moods, colony) -> {
            for (long at : new long[] {2000, 9000, 15000}) {
                if (time == at) {
                    moods.raise(colony, day % 2 == 0 ? "building_built" : "building_upgraded", List.of(), Set.of());
                }
            }
            if (time == 6000) {
                moods.raise(colony, "newcomer", List.of(), Set.of());
            }
            if (day % 3 == 2 && time >= 14000 && time < 18000) {
                moods.hold(colony, "raid", List.of());
            }
            if (day % 3 == 2 && time == 18000) {
                moods.end(colony, Mood.PANIC);
                moods.raise(colony, "raid_over", List.of(), Set.of());
            }
            if (day == 2 && time == 11000) {
                moods.raise(colony, "birth", List.of(), Set.of());
            }
            if (day == 3 && time >= 3000 && time < 3000 + DAY / 2) {
                moods.hold(colony, "illness", List.of());
            }
            if (day == 4 && time == 10000) {
                moods.raise(colony, "death", List.of("Old Tom"), Set.of());
            }
        });
        colony("quiet colony: an upgrade a day, a child grows up every third day", (day, time, moods, colony) -> {
            if (time == 8000) {
                moods.raise(colony, "building_upgraded", List.of(), Set.of());
            }
            if (day % 3 == 1 && time == 12000) {
                moods.raise(colony, "grown_up", List.of(), Set.of());
            }
        });
        colony("long building, newcomers with nowhere to live all week: happiness stays above 5", (day, time, moods, colony) -> {
            if (time == 6000) {
                moods.raise(colony, "newcomer", List.of(), Set.of());
            }
            if (time == 12000 && day % 2 == 1) {
                moods.raise(colony, "building_upgraded", List.of(), Set.of());
            }
        });
        colony("unhappy colony: MineColonies' happiness under 5 from day 2 to day 5 (glum from half a day in)",
                (day, time, moods, colony) -> {
            if ((day == 2 && time >= DAY / 2) || day == 3 || day == 4) {
                moods.hold(colony, "unhappy", List.of());
            }
        });
        colony("one death on day 1, nothing else", (day, time, moods, colony) -> {
            if (day == 1 && time == 6000) {
                moods.raise(colony, "death", List.of("Old Tom"), Set.of());
            }
        });
        Path file = Path.of("build", "reports", "moods.txt");
        Files.createDirectories(file.getParent());
        Files.writeString(file, out, StandardCharsets.UTF_8);
        System.out.println(out);
    }

    private void colony(String how, Week week) {
        long[] now = {0};
        ColonyMoods moods = new ColonyMoods(() -> MoodTable.parse(ContentLibrary.bundled(MoodTable.FILE)), () -> now[0], new me.bytefox.hearthvalley.events.ModEvents());
        IColony colony = mock(IColony.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(colony.getID()).thenReturn(1);
        Map<Mood, Long> led = new EnumMap<>(Mood.class);
        Map<Mood, Long> longest = new EnumMap<>(Mood.class);
        List<String> timeline = new ArrayList<>();
        Mood before = Mood.CALM;
        long since = 0;
        int changes = 0;
        for (now[0] = 0; now[0] < 7 * DAY; now[0] += STEP) {
            week.at(now[0] / DAY, now[0] % DAY, moods, colony);
            Mood mood = moods.leading(colony).mood();
            led.merge(mood, STEP, Long::sum);
            if (mood != before) {
                longest.merge(before, now[0] - since, Math::max);
                timeline.add(String.format("d%.1f %s", now[0] / (double) DAY, mood.id()));
                before = mood;
                since = now[0];
                changes++;
            }
        }
        longest.merge(before, now[0] - since, Math::max);
        out.append("\n").append(how).append(":\n");
        led.forEach((mood, ticks) -> out.append(String.format("  %-6s %5.1f%% of the week, longest %4.2f days%n", mood.id(),
                100.0 * ticks / (7 * DAY), longest.getOrDefault(mood, 0L) / (double) DAY)));
        out.append(String.format("  changes: %d (%.1f a day): %s%n", changes, changes / 7.0, timeline));
    }
}
