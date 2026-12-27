package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.minecolonies.api.colony.permissions.IPermissions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link BalanceSimulation} with two mayors, and with one who is away for a month. */
@Tag("slow")
class BalanceMayorsSimulation {
    /** One plays 90 days; the other as much, or leaves on day 31 for a month; the first alone for comparison. */
    @Test
    void twoMayorsAndAMonthAway() throws Exception {
        StringBuilder out = new StringBuilder("A colony of 25. Alex plays every day; Sam as much, but is away on days 31-60.\n"
                + "Then a colony where Alex, its only mayor, is away on days 31-60, with the server stopped or somebody else in.\n");
        for (boolean both : new boolean[] {false, true}) {
            try (Stage stage = BalanceSimulation.colony(25, 7)) {
                UUID sam = new UUID(0, 2);
                stage.member(sam, IPermissions.OFFICER_RANK_ID);
                BalanceSimulation.Mayor alex = new BalanceSimulation.Mayor(stage.player.getUUID(), BalanceSimulation.USUAL, 0);
                BalanceSimulation.Mayor other = new BalanceSimulation.Mayor(sam, BalanceSimulation.USUAL, 10);
                out.append(String.format("%n%s%nday cohesion  T  V  alex's over 20/40  sam's over 20/40%n", both ? "Alex and Sam" : "Alex alone"));
                Map<Integer, Integer> kept = new TreeMap<>();
                for (int day = 1; day <= 90; day++) {
                    alex.day(stage, day);
                    boolean here = both && (day <= 30 || day > 60);
                    if (here) {
                        stage.presence.seen(sam);
                        other.day(stage, day);
                    }
                    stage.nextDay();
                    if (both && day == 30) {
                        stage.citizens.forEach(citizen -> kept.put(citizen.getId(), stage.friendship.rapport(citizen, sam)));
                    }
                    if (both && day == 60) {
                        stage.citizens.forEach(citizen -> assertTrue(stage.friendship.rapport(citizen, sam)
                                >= kept.get(citizen.getId()) - 1, "a month away took nothing from " + citizen.getName()));
                    }
                    if (day % 10 == 0) {
                        BalanceSimulation.report(out, stage, day, alex.id, sam);
                    }
                }
            }
        }
        for (boolean stopped : new boolean[] {true, false}) {
            try (Stage stage = BalanceSimulation.colony(25, 7)) {
                BalanceSimulation.Mayor alex = new BalanceSimulation.Mayor(stage.player.getUUID(), BalanceSimulation.USUAL, 0);
                UUID visitor = new UUID(0, 3);
                stage.member(visitor, IPermissions.OFFICER_RANK_ID);
                out.append(String.format("%nAlex away on days 31-60, %s%nday cohesion  T  V  alex's over 20/40  the other's over 20/40%n",
                        stopped ? "nobody in the game" : "the other mayor in the game but talking to nobody"));
                int before = 0;
                for (int day = 1; day <= 90; day++) {
                    stage.offline = day > 30 && day <= 60;
                    if (!stage.offline) {
                        alex.day(stage, day);
                    } else if (!stopped) {
                        stage.presence.seen(visitor);
                    }
                    stage.nextDay();
                    if (day == 30) {
                        before = stage.cohesion.score(stage.colony).value();
                    }
                    if (day == 60 && stopped) {
                        assertTrue(stage.cohesion.score(stage.colony).value() >= before - 1, "the colony waited");
                    }
                    if (day % 10 == 0 || day == 61) {
                        BalanceSimulation.report(out, stage, day, alex.id, visitor);
                    }
                }
            }
        }
        BalanceSimulation.write("balance-two-mayors.txt", out);
    }
}
