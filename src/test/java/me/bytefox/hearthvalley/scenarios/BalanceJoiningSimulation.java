package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.api.event.FeedEntryAdded;
import me.bytefox.hearthvalley.village.Cohesion;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link BalanceSimulation} for the mod's first month in a big colony that was there before it. */
@Tag("slow")
class BalanceJoiningSimulation {
    /** The mod comes to a colony that already lives: what the first days say and take. */
    @Test
    void joiningABigColony() throws Exception {
        StringBuilder out = new StringBuilder("The mod's first 30 days in a colony that was there before it: the feed's new entries by day.\n");
        for (int size : new int[] {100, 150}) {
            for (BalanceSimulation.Way way : List.of(BalanceSimulation.ABSENT, BalanceSimulation.TALKS)) {
                try (Stage stage = BalanceSimulation.colony(size, 3)) {
                    List<FeedEntry> added = new ArrayList<>();
                    stage.events.on(FeedEntryAdded.class, entry -> added.add(entry.entry()));
                    BalanceSimulation.Mayor mayor = new BalanceSimulation.Mayor(stage.player.getUUID(), way, 0);
                    out.append(String.format("%n%d colonists, %s%nday cohesion grudges bonus-walk  new entries%n", size, way.name()));
                    int first = stage.cohesion.score(stage.colony).value();
                    out.append(String.format("%3d %8d%n", 0, first));
                    assertEquals(45, first, "nothing taken for the days before the mod");
                    int most = 0;
                    for (int day = 1; day <= 30; day++) {
                        added.clear();
                        mayor.day(stage, day);
                        stage.nextDay();
                        Cohesion.Score score = stage.cohesion.score(stage.colony);
                        Map<String, Integer> kinds = new TreeMap<>();
                        added.forEach(entry -> kinds.merge(entry.kind(), 1, Integer::sum));
                        out.append(String.format("%3d %8d %7d %10.2f  %s%n", day, score.value(), score.grudges(),
                                stage.village.report(stage.colony, stage.player.getUUID()).effect().walk(), kinds));
                        most = Math.max(most, kinds.getOrDefault("lonely", 0));
                        assertTrue(score.value() >= 45 && score.grudges() == 0, "a penalty on day " + day + ": " + score);
                    }
                    assertTrue(most <= 3, "lonely news in a day: " + most);
                }
            }
        }
        BalanceSimulation.write("balance-joining.txt", out);
    }
}
