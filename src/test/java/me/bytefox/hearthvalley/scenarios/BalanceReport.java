package me.bytefox.hearthvalley.scenarios;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.village.Cohesion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Not a check but a report: how the numbers play out over game days, to tune the balance. Friendship with the mayor by
 * how they play, its cooling, colonists' bonds, cohesion and the feed. Written to {@code build/reports/balance.txt}.
 * Run with {@code ./gradlew test -PwithSlow --tests '*BalanceReport*'}.
 */
@Tag("slow")
class BalanceReport {
    private static final String[] NAMES = {"Darcy Abbott", "Hunter Casey", "Rylee Gray", "Mia Kerr", "Noe Gupta", "Elsa Crawley",
            "Idris Crawley", "Adair Asplin", "Teresa Kumar", "Brooke Kumar", "Landyn Gascoigne", "Janelle Gupta"};
    private final StringBuilder out = new StringBuilder();

    private void line(String format, Object... args) {
        out.append(String.format(format, args)).append('\n');
    }

    /** One of the two things the colonist loves, by turns: what a mayor who knows them brings. */
    private static ItemStack loved(Stage s, com.minecolonies.api.colony.ICitizenData c) {
        java.util.List<String> loves = s.gifts.set(c).of(me.bytefox.hearthvalley.gifts.Taste.LOVE);
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.parse(loves.get((int) (s.day() % loves.size())))));
    }

    @Test
    void report() throws Exception {
        friendshipPace("talks every day", (s, c) -> s.friendship.talked(c, s.player.getUUID()));
        friendshipPace("talks every day, thanks once a week", (s, c) -> {
            s.friendship.talked(c, s.player.getUUID());
            s.friendship.thanked(c, s.player.getUUID());
        });
        friendshipPace("talks, thanks, two loved gifts a week (Mon, Thu)", (s, c) -> {
            s.friendship.talked(c, s.player.getUUID());
            s.friendship.thanked(c, s.player.getUUID());
            if (s.day() % 7 == 0 || s.day() % 7 == 3) {
                s.gifts.gave(c, s.player.getUUID(), Map.of(loved(s, c), 1));
            }
        });
        friendshipPace("talks every third day", (s, c) -> {
            if (s.day() % 3 == 0) {
                s.friendship.talked(c, s.player.getUUID());
            }
        });
        friendshipPace("only gifts, two loved a week", (s, c) -> {
            if (s.day() % 7 == 0 || s.day() % 7 == 3) {
                s.gifts.gave(c, s.player.getUUID(), Map.of(loved(s, c), 1));
            }
        });
        friendshipPace("only gifts, two cakes a week (liked by most, loved by none)", (s, c) -> {
            if (s.day() % 7 == 0 || s.day() % 7 == 3) {
                s.gifts.gave(c, s.player.getUUID(), Map.of(new ItemStack(Items.CAKE), 1));
            }
        });
        friendshipPace("only gifts, a warehouse at random: ten things a day", (s, c) -> {
            for (int i = 0; i < 10; i++) {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.byId((int) ((s.day() * 10 + i) * 7919L % 1000));
                s.gifts.gave(c, s.player.getUUID(), Map.of(new ItemStack(item), 1));
            }
        });
        cooling();
        colony("attentive mayor: talks to everyone daily, thanks them once a week, two gifts a week", (stage, day) -> {
            stage.citizens.forEach(citizen -> {
                stage.friendship.talked(citizen, stage.player.getUUID());
                stage.friendship.thanked(citizen, stage.player.getUUID());
            });
            if (day % 7 == 0 || day % 7 == 3) {
                stage.gifts.gave(stage.citizens.get(day % stage.citizens.size()), stage.player.getUUID(), Map.of(new ItemStack(Items.CAKE), 1));
            }
        });
        colony("attentive mayor with the Strong community research", (stage, day) -> {
            if (day == 0) {
                stage.research.set(stage.colony, me.bytefox.hearthvalley.research.Research.STRONG_COMMUNITY, 1);
            }
            stage.citizens.forEach(citizen -> {
                stage.friendship.talked(citizen, stage.player.getUUID());
                stage.friendship.thanked(citizen, stage.player.getUUID());
            });
        });
        colony("colonists' bonds with the Get-togethers research, usual mayor", (stage, day) -> {
            if (day == 0) {
                stage.research.set(stage.colony, me.bytefox.hearthvalley.research.Research.GET_TOGETHERS, 1);
            }
            for (int i = 0; i < 3; i++) {
                stage.friendship.talked(stage.citizens.get((day * 3 + i) % stage.citizens.size()), stage.player.getUUID());
            }
            stage.friendship.thanked(stage.citizens.get((day * 3) % stage.citizens.size()), stage.player.getUUID());
        });
        colony("usual mayor: talks to three a day, thanks one", (stage, day) -> {
            for (int i = 0; i < 3; i++) {
                stage.friendship.talked(stage.citizens.get((day * 3 + i) % stage.citizens.size()), stage.player.getUUID());
            }
            stage.friendship.thanked(stage.citizens.get((day * 3) % stage.citizens.size()), stage.player.getUUID());
        });
        colony("absent mayor: plays, never drops in", (stage, day) -> {
        });
        UUID officer = new UUID(0, 2);
        colony("two usual mayors: owner and an officer, three a day each", (stage, day) -> {
            if (day == 0) {
                stage.member(officer, com.minecolonies.api.colony.permissions.IPermissions.OFFICER_RANK_ID);
            }
            stage.presence.seen(officer);
            for (int i = 0; i < 3; i++) {
                stage.friendship.talked(stage.citizens.get((day * 3 + i) % stage.citizens.size()), stage.player.getUUID());
                stage.friendship.talked(stage.citizens.get((day * 3 + i + 6) % stage.citizens.size()), officer);
            }
            stage.friendship.thanked(stage.citizens.get((day * 3) % stage.citizens.size()), stage.player.getUUID());
        });
        UUID passive = new UUID(0, 3);
        colony("attentive owner and an officer who plays but never drops in", (stage, day) -> {
            if (day == 0) {
                stage.member(passive, com.minecolonies.api.colony.permissions.IPermissions.OFFICER_RANK_ID);
            }
            stage.presence.seen(passive);
            stage.citizens.forEach(citizen -> {
                stage.friendship.talked(citizen, stage.player.getUUID());
                stage.friendship.thanked(citizen, stage.player.getUUID());
            });
        });
        UUID rude = new UUID(0, 4);
        colony("attentive owner and an officer rude to four colonists on day 10", (stage, day) -> {
            if (day == 0) {
                stage.member(rude, com.minecolonies.api.colony.permissions.IPermissions.OFFICER_RANK_ID);
            }
            stage.presence.seen(rude);
            if (day == 10) {
                stage.citizens.stream().limit(4).forEach(citizen -> stage.friendship.change(citizen, rude, -60));
            }
            stage.citizens.forEach(citizen -> {
                stage.friendship.talked(citizen, stage.player.getUUID());
                stage.friendship.thanked(citizen, stage.player.getUUID());
            });
        });
        colony("holiday: attentive for 20 days, away 20, back attentive", (stage, day) -> {
            stage.offline = day >= 20 && day < 40;
            if (!stage.offline) {
                stage.citizens.forEach(citizen -> {
                    stage.friendship.talked(citizen, stage.player.getUUID());
                    stage.friendship.thanked(citizen, stage.player.getUUID());
                });
            }
        });
        Path file = Path.of("build", "reports", "balance.txt");
        Files.createDirectories(file.getParent());
        Files.writeString(file, out, StandardCharsets.UTF_8);
        System.out.println(out);
    }

    private interface Day {
        void play(Stage stage, ICitizenData citizen);
    }

    /** One colonist, 60 days of the mayor playing one way: the day each level is reached. */
    private void friendshipPace(String how, Day play) throws Exception {
        Stage stage = new Stage(NAMES[0]);
        try {
            ICitizenData darcy = stage.citizens.get(0);
            UUID alex = stage.player.getUUID();
            List<String> reached = new ArrayList<>();
            String level = stage.friendship.level(darcy, alex).id();
            for (int day = 0; day < 60; day++) {
                play.play(stage, darcy);
                String now = stage.friendship.level(darcy, alex).id();
                if (!now.equals(level)) {
                    reached.add(now + " d" + day + " (" + stage.friendship.rapport(darcy, alex) + ")");
                    level = now;
                }
                stage.passDays(1);
            }
            line("Friendship, %s: %s; after 60 days rapport %d, tells %d tastes", how, reached,
                    stage.friendship.rapport(darcy, alex), stage.friendship.tastesTold(darcy, alex));
        } finally {
            stage.close();
        }
    }

    /** From each level, how many days without a visit until it slips a level, and where it stops. */
    private void cooling() throws Exception {
        for (int start : new int[] {90, 65, 45, 25, -45}) {
            Stage stage = new Stage(NAMES[0]);
            try {
                ICitizenData darcy = stage.citizens.get(0);
                UUID alex = stage.player.getUUID();
                stage.friendship.change(darcy, alex, start);
                String level = stage.friendship.level(darcy, alex).id();
                List<String> slipped = new ArrayList<>();
                for (int day = 1; day <= 60; day++) {
                    stage.passDays(1);
                    String now = stage.friendship.level(darcy, alex).id();
                    if (!now.equals(level)) {
                        slipped.add(now + " d" + day);
                        level = now;
                    }
                }
                line("Cooling from %d without visits: %s; after 60 days %d", start, slipped, stage.friendship.rapport(darcy, alex));
            } finally {
                stage.close();
            }
        }
    }

    private interface Plan {
        void play(Stage stage, int day);
    }

    /** Twelve colonists in three workshops and six houses, 60 days of a mayor's way: bonds, loneliness, cohesion, feed. */
    private void colony(String how, Plan plan) throws Exception {
        Stage stage = new Stage(NAMES);
        try {
            List<IBuilding> workshops = List.of(mock(IBuilding.class), mock(IBuilding.class), mock(IBuilding.class));
            List<IBuilding> houses = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                houses.add(mock(IBuilding.class));
            }
            for (int i = 0; i < stage.citizens.size(); i++) {
                when(stage.citizens.get(i).getWorkBuilding()).thenReturn(workshops.get(i % 3));
                when(stage.citizens.get(i).getHomeBuilding()).thenReturn(houses.get(i / 2));
            }
            line("");
            line("Colony, %s:", how);
            line("  day cohesion band  friends quarrels lonely grudges fond talks  feed  bonds min/max");
            for (int day = 0; day < 60; day++) {
                plan.play(stage, day);
                stage.nextDay();
                Cohesion.Score score = stage.cohesion.score(stage.colony);
                int min = Integer.MAX_VALUE;
                int max = Integer.MIN_VALUE;
                for (int a = 0; a < stage.citizens.size(); a++) {
                    for (int b = a + 1; b < stage.citizens.size(); b++) {
                        int rapport = stage.bonds.rapport(stage.citizens.get(a), stage.citizens.get(b));
                        min = Math.min(min, rapport);
                        max = Math.max(max, rapport);
                    }
                }
                if (day < 3 || day % 4 == 3) {
                    line("  %3d %8d %-5s %7d %8d %6d %7d %4d %5d %5d  %6d/%d", day + 1, score.value(), score.band(), score.friends(),
                            score.quarrels(), score.lonely(), score.grudges(), score.fondness(), score.talks(), stage.feed.recent(Stage.COLONY, 100).size(), min, max);
                }
            }
            Map<String, Long> kinds = new java.util.TreeMap<>();
            stage.feed.recent(Stage.COLONY, 100).forEach(entry -> kinds.merge(entry.kind(), 1L, Long::sum));
            line("  feed kinds (last two weeks): %s; friends threshold %d", kinds, Drift.FRIENDS);
            List<String> archetypes = new ArrayList<>();
            stage.citizens.forEach(citizen -> archetypes.add(stage.personalities.archetype(citizen).id()));
            line("  characters: %s", archetypes);
        } finally {
            stage.close();
        }
    }
}
