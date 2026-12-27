package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.calendar.Evenings;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Whether the Guards' Tournament is fair in colonies of 5, 25, 100 and 150, one in five of them a guard: each wins as
 * often as their building's level says, with the mayor's ribbon or without, and a mayor who gives none loses nothing.
 */
@Tag("slow")
class TournamentSimulation {
    @ParameterizedTest
    @ValueSource(ints = {5, 25, 100, 150})
    void theOddsAreTheLevels(int size) throws Exception {
        // The large ones take longer, and the odds are the same dice.
        int evenings = size > 25 ? 1000 : 3000;
        StringBuilder out = new StringBuilder("The tournament in a colony of " + size + ", " + evenings + " evenings each.\n");
        for (boolean ribbon : new boolean[] {false, true}) {
            try (Stage stage = new Stage(IntStream.rangeClosed(1, size).mapToObj(i -> "Colonist " + i).toArray(String[]::new))) {
                long[] time = {0};
                Evenings clock = new Evenings(stage.calendar, stage.events, colony -> time[0], colony -> false);
                Dice.use(new Random(size));
                UUID mayor = stage.player.getUUID();
                // At least two of them, in buildings of levels 1 to 5.
                int guards = Math.max(2, size / 5);
                int[] levels = new int[guards];
                for (int i = 0; i < guards; i++) {
                    levels[i] = 1 + i % 5;
                    IBuilding tower = mock(IBuilding.class);
                    when(tower.getBuildingLevel()).thenReturn(levels[i]);
                    stage.job(stage.citizens.get(i), "knight");
                    when(stage.citizens.get(i).getWorkBuilding()).thenReturn(tower);
                }
                int all = IntStream.of(levels).sum();
                int[] wins = new int[6];
                ICitizenData favorite = stage.citizens.getFirst();
                int favored = 0;
                for (int evening = 0; evening < evenings; evening++) {
                    stage.calendar.set(stage.colony, 1, 20);
                    time[0] = 1000;
                    clock.check(List.of(stage.colony));
                    int before = stage.friendship.rapport(favorite, mayor);
                    if (ribbon) {
                        stage.talk.answer(stage.player, favorite, "ribbon.give");
                    }
                    time[0] = 12000;
                    clock.check(List.of(stage.colony));
                    if (!ribbon) {
                        assertEquals(before, stage.friendship.rapport(favorite, mayor), "nothing is taken from whoever sits it out");
                    }
                    int champion = stage.honors.titles(stage.colony).getFirst().citizen().getId();
                    wins[levels[champion - 1]]++;
                    favored += champion == 1 ? 1 : 0;
                    if (evening % 100 == 0) {
                        org.mockito.Mockito.clearInvocations(stage.colony, stage.colony.getCitizenManager(), stage.colony.getPermissions(), stage.player);
                    }
                }
                for (int level = 1; level <= 5; level++) {
                    int one = level;
                    double share = one * IntStream.of(levels).filter(other -> other == one).count() / (double) all;
                    double won = wins[level] / (double) evenings;
                    out.append(String.format("%s level %d: expected %.3f, won %.3f%n", ribbon ? "ribbon   " : "no ribbon", level, share, won));
                    // Four standard deviations.
                    assertTrue(Math.abs(won - share) <= 4 * Math.sqrt(share * (1 - share) / evenings) + 1e-9, out.toString());
                }
                double share = 1.0 / all;
                assertTrue(Math.abs(favored / (double) evenings - share) <= 4 * Math.sqrt(share * (1 - share) / evenings), "the favorite: " + favored);
            }
        }
        BalanceSimulation.write("tournament-" + size + ".txt", out);
    }
}
