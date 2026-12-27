package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.village.Cohesion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What the holidays add over a calendar year in colonies of 5, 25, 100 and 150: a usual mayor who does everything a
 * holiday offers, beside one who lets the holidays pass. Three talks a day in a circle of twenty, praise when there is a
 * reason, two gifts a week to the closest five. Reports go to {@code build/minecraft-junit/build/reports/festivals-<size>.txt}. Run with
 * {@code ./gradlew test -PwithSlow --tests '*FestivalYear*'}: the big colonies are classes of their own, so they run beside the others.
 */
@Tag("slow")
class FestivalYearSimulation {
    private static final int CIRCLE = 20;
    private static final int[] DAYS = {5, 6, 24, 25, 48, 72, 80, 96};

    @ParameterizedTest
    @ValueSource(ints = {5, 25})
    void aYear(int size) throws Exception {
        year(size);
    }

    static void year(int size) throws Exception {
        int runs = size <= 25 ? 6 : 3;
        StringBuilder out = new StringBuilder("A year in a colony of " + size + ", mean of " + runs + " colonies.\n"
                + "friends: pairs of colonists; mayor: the colony's rapport with the mayor, all of it together.\n");
        for (String way : List.of("holidays let pass", "holidays kept but for the harvest's treats", "holidays kept")) {
            double[][] sum = new double[DAYS.length][9];
            for (int run = 0; run < runs; run++) {
                try (Stage stage = BalanceSimulation.colony(size, 300 + run)) {
                    // One in ten has no work.
                    String[] jobs = {"farmer", "miner", "builder", "baker", "fisherman", "knight", "lumberjack", "cook", "florist"};
                    for (int i = 0; i < size; i++) {
                        stage.job(stage.citizens.get(i), i % 10 == 9 ? null : jobs[i % 10]);
                    }
                    int at = 0;
                    for (int day = 1; day <= 96; day++) {
                        stage.calendar.next(stage.colony);
                        usual(stage, day);
                        if (!way.equals("holidays let pass")) {
                            holiday(stage, way.equals("holidays kept"));
                        }
                        if (day == 80) {
                            assertEquals(!way.equals("holidays let pass"), stage.calendarPages.page(stage.colony, stage.player.getUUID()).past().stream()
                                    .anyMatch(past -> past.event().equals("gift_exchange.found")), "the present was opened");
                        }
                        if (day == DAYS[at]) {
                            Cohesion.Score score = stage.cohesion.score(stage.colony);
                            UUID mayor = stage.player.getUUID();
                            double[] row = {score.value(), pairs(stage), stage.citizens.stream().mapToInt(c -> stage.friendship.rapport(c, mayor)).sum(),
                                    BalanceSimulation.rapportOver(stage, mayor, 20), BalanceSimulation.rapportOver(stage, mayor, 40),
                                    BalanceSimulation.rapportOver(stage, mayor, 60), BalanceSimulation.rapportOver(stage, mayor, 80),
                                    100 * stage.citizens.stream().filter(c -> c.getJob() != null).mapToDouble(c -> stage.life.colonist(c, stage.life.effect(stage.colony)).xp()).average().orElse(0),
                                    100 * stage.honors.titles(stage.colony).stream().mapToDouble(title -> stage.life.colonist(title.citizen(), stage.life.effect(stage.colony)).xp()).sum()};
                            for (int i = 0; i < row.length; i++) {
                                sum[at][i] += row[i] / runs;
                            }
                            at = Math.min(at + 1, DAYS.length - 1);
                        }
                        stage.nextDay();
                        // The mocks keep every call made to them: a year of a big colony would not fit in memory.
                        org.mockito.Mockito.clearInvocations(stage.colony, stage.colony.getCitizenManager(), stage.colony.getPermissions(), stage.player);
                    }
                }
            }
            out.append(String.format("%n%s%nday cohesion friends  mayor  over 20/40/60/80, workers learn faster by, the Craftsperson of the Year by%n", way));
            for (int i = 0; i < DAYS.length; i++) {
                double[] s = sum[i];
                out.append(String.format("%3d %8.1f %7.1f %6.0f  %.1f/%.1f/%.1f/%.1f  %5.1f%% %5.1f%%%n", DAYS[i], s[0], s[1], s[2], s[3], s[4], s[5], s[6], s[7], s[8]));
            }
        }
        BalanceSimulation.write("festivals-" + size + ".txt", out);
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 25})
    void aFoundingDay(int size) throws Exception {
        founding(size);
    }

    /** From late autumn over Founding Day to the end of spring, with one newcomer in twenty-five: the newest of them is the one a mayor helps. */
    static void founding(int size) throws Exception {
        int runs = size <= 25 ? 6 : 3;
        int[] days = {95, 96, 97, 108, 119, 120, 143};
        StringBuilder out = new StringBuilder("Founding Day in a colony of " + size + " and its newcomers, mean of " + runs + " colonies.\n"
                + "The newcomer: the one the mayor helps, or would have; learns: how much faster. pairs: friends in the whole colony.\n");
        for (String way : List.of("let pass", "a neighbor", "a master")) {
            double[][] sum = new double[days.length][6];
            for (int run = 0; run < runs; run++) {
                try (Stage stage = BalanceSimulation.colony(size, 500 + run)) {
                    for (int i = 0; i < size; i++) {
                        works(stage, stage.citizens.get(i), i % 2 == 0 ? "farmer" : "miner", 10 + i % 30);
                    }
                    stage.calendar.set(stage.colony, 2, 19);
                    int newcomers = Math.max(1, size / 25);
                    ICitizenData newest = null;
                    int at = 0;
                    for (int day = 67; day <= 143; day++) {
                        if (day == 72) {
                            for (int i = 0; i < newcomers; i++) {
                                newest = stage.newcomer(size + 1 + i, "N" + i + " X");
                                works(stage, newest, "farmer", 5);
                                // They live and work with two of the others, who come one after another.
                                var home = stage.citizens.get(i * 3 % size).getHomeBuilding();
                                var work = stage.citizens.get(i * 3 % size).getWorkBuilding();
                                when(newest.getHomeBuilding()).thenReturn(home);
                                when(newest.getWorkBuilding()).thenReturn(work);
                            }
                        }
                        stage.calendar.next(stage.colony);
                        usual(stage, day);
                        if (day == 96 && !way.equals("let pass")) {
                            help(stage, newest, way.equals("a master"));
                        }
                        if (day == days[at]) {
                            UUID mayor = stage.player.getUUID();
                            var relations = stage.bonds.relationsOf(newest).values();
                            double[] row = {relations.stream().filter(rapport -> rapport >= 30).count(), relations.stream().mapToInt(Integer::intValue).sum(),
                                    100 * stage.life.colonist(newest, stage.life.effect(stage.colony)).xp(), stage.cohesion.score(stage.colony).value(), pairs(stage),
                                    stage.citizens.stream().mapToInt(c -> stage.friendship.rapport(c, mayor)).sum()};
                            for (int i = 0; i < row.length; i++) {
                                sum[at][i] += row[i] / runs;
                            }
                            at = Math.min(at + 1, days.length - 1);
                        }
                        stage.nextDay();
                        org.mockito.Mockito.clearInvocations(stage.colony, stage.colony.getCitizenManager(), stage.colony.getPermissions(), stage.player);
                    }
                }
            }
            out.append(String.format("%n%s%nday: the newcomer's friends, rapport, learns; cohesion  pairs  mayor%n", way));
            for (int i = 0; i < days.length; i++) {
                double[] s = sum[i];
                out.append(String.format("%3d %8.1f %8.1f %6.1f%% %10.1f %6.1f %6.0f%n", days[i], s[0], s[1], s[2], s[3], s[4], s[5]));
            }
        }
        BalanceSimulation.write("founding-" + size + ".txt", out);
    }

    static void works(Stage stage, ICitizenData citizen, String job, int level) {
        stage.job(citizen, job);
        var module = mock(com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule.class);
        when(module.getPrimarySkill()).thenReturn(com.minecolonies.api.entity.citizen.Skill.Strength);
        when(citizen.getJob().getWorkModule()).thenReturn(module);
        when(citizen.getCitizenSkillHandler().getLevel(org.mockito.ArgumentMatchers.any())).thenReturn(level);
    }

    /** The mayor finds the newcomer a master, or a neighbor who introduces them. */
    static void help(Stage stage, ICitizenData newcomer, boolean master) {
        UUID mayor = stage.player.getUUID();
        String ask = stage.talk.choices(newcomer, mayor, "founding.help").stream().filter(option -> option.contains(":craft:") == master).findFirst().orElseThrow();
        stage.talk.answer(stage.player, newcomer, ask);
        ICitizenData helper = stage.citizens.stream().filter(one -> one.getId() == Integer.parseInt(ask.split(":")[1])).findFirst().orElseThrow();
        assertEquals("holiday.founding.agree." + (master ? "craft" : "neighbors"), stage.talk.answer(stage.player, helper,
                stage.talk.options(helper, mayor).stream().filter(option -> option.startsWith("founding.agree:")).findFirst().orElseThrow()).occasion());
    }

    static int pairs(Stage stage) {
        int friends = 0;
        for (ICitizenData citizen : stage.citizens) {
            friends += (int) stage.bonds.relationsOf(citizen).values().stream().filter(rapport -> rapport >= 30).count();
        }
        return friends / 2;
    }

    /** The mayor's day like any other. */
    private static void usual(Stage stage, int day) {
        usual(stage, day, 3);
    }

    /** So many talks a day, praise when there is a reason, two gifts a week to the closest five. */
    static void usual(Stage stage, int day, int talks) {
        UUID mayor = stage.player.getUUID();
        int circle = Math.min(stage.citizens.size(), CIRCLE);
        for (int i = 0; i < Math.min(talks, circle); i++) {
            ICitizenData citizen = stage.citizens.get((day * talks + i) % circle);
            stage.talk.answer(stage.player, citizen, "how");
            stage.talk.options(citizen, mayor).stream().filter(option -> option.startsWith("praise:")).findFirst()
                    .ifPresent(option -> stage.talk.answer(stage.player, citizen, option));
        }
        for (int i = 0; i < Math.min(5, stage.citizens.size()); i++) {
            ICitizenData citizen = stage.citizens.get(i);
            if ((day + i) % 3 == 0 && stage.gifts.nextGiftIn(citizen, mayor) == 0) {
                var liked = stage.gifts.set(citizen).of(me.bytefox.hearthvalley.gifts.Taste.LIKE);
                stage.gifts.gave(citizen, mayor, Map.of(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.parse(liked.stream().sorted().skip(day % liked.size()).findFirst().orElseThrow()))), 1));
            }
        }
    }

    /** Whatever the holiday offers: a bouquet, the Craftsperson of the Year, a ribbon, three treats to share, a present in a box, bread for the circle while it is a treat. */
    static void holiday(Stage stage, boolean treats) {
        UUID mayor = stage.player.getUUID();
        String today = stage.holidays.today(stage.colony).map(Holiday::id).orElse("");
        if (today.equals("flowers")) {
            // Whoever is met first names their three; the mayor sees to a quarrel before anything else.
            for (ICitizenData giver : stage.citizens) {
                List<String> choices = stage.talk.choices(giver, mayor, "bouquet");
                if (!choices.isEmpty()) {
                    stage.talk.answer(stage.player, giver, choices.getFirst());
                    int to = Integer.parseInt(choices.getFirst().split(":")[1]);
                    ICitizenData other = stage.citizens.stream().filter(citizen -> citizen.getId() == to).findFirst().orElseThrow();
                    stage.talk.options(other, mayor).stream().filter(option -> option.startsWith("bouquet.give:")).findFirst()
                            .ifPresent(option -> stage.talk.answer(stage.player, other, option));
                    break;
                }
            }
        }
        if (today.equals("fair")) {
            for (ICitizenData citizen : stage.citizens) {
                stage.talk.options(citizen, mayor).stream().filter(option -> option.startsWith("fair.best:")).findFirst()
                        .ifPresent(option -> stage.talk.answer(stage.player, citizen, option));
            }
        }
        if (today.equals("tournament")) {
            for (ICitizenData citizen : stage.citizens) {
                if (stage.talk.options(citizen, mayor).contains("ribbon.give")) {
                    stage.talk.answer(stage.player, citizen, "ribbon.give");
                    break;
                }
            }
        }
        if (today.equals("harvest") && treats) {
            treats(stage, mayor);
        }
        if (today.equals("gift_exchange")) {
            hides(stage, mayor);
        }
        ItemStack bread = new ItemStack(Items.BREAD);
        for (int i = 0; i < Math.min(stage.citizens.size(), CIRCLE); i++) {
            ICitizenData citizen = stage.citizens.get(i);
            if (favoured(stage, citizen, bread) && stage.gifts.nextGiftIn(citizen, mayor) == 0) {
                stage.gifts.gave(citizen, mayor, Map.of(bread.copy(), 1));
            }
        }
    }

    /** All stand in the square, a block apart; whoever comes first shares with the one nearest to them. */
    private static void treats(Stage stage, UUID mayor) {
        for (int i = 0; i < stage.citizens.size(); i++) {
            AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
            when(body.isAlive()).thenReturn(true);
            when(body.blockPosition()).thenReturn(new BlockPos(i % 12, 0, i / 12));
            when(stage.citizens.get(i).getEntity()).thenReturn(Optional.of(body));
        }
        stage.inventory(mayor).setItem(0, new ItemStack(Items.BREAD, 3));
        for (ICitizenData citizen : stage.citizens) {
            stage.talk.options(citizen, mayor).stream().filter(option -> option.startsWith("harvest:")).findFirst()
                    .flatMap(option -> stage.talk.choices(citizen, mayor, option).stream().findFirst())
                    .ifPresent(option -> stage.talk.answer(stage.player, citizen, option));
        }
        assertEquals(0, stage.inventory(mayor).countItem(Items.BREAD), "all three");
        stage.citizens.forEach(citizen -> when(citizen.getEntity()).thenReturn(Optional.empty()));
    }

    /** For the first one the page names; opened alone when the next day is over, which gives as much as before the mayor's eyes. */
    private static void hides(Stage stage, UUID mayor) {
        int to = stage.exchange.page(stage.colony, mayor).people().getFirst().citizenId();
        ICitizenData citizen = stage.citizens.stream().filter(one -> one.getId() == to).findFirst().orElseThrow();
        BlockPos home = new BlockPos(100, 0, 0);
        when(citizen.getHomeBuilding().getPosition()).thenReturn(home);
        var pockets = stage.inventory(mayor);
        when(stage.player.getInventory()).thenReturn(pockets);
        pockets.clearContent();
        stage.calendarPages.ask(stage.colony, stage.player, ExchangeWords.ask(to));
        HolidayNote note = HolidayItem.read(pockets.getItem(0)).orElseThrow();
        pockets.clearContent();
        String liked = stage.gifts.set(citizen).of(Taste.LIKE).stream().sorted().findFirst().orElseThrow();
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), home, note, stage.player));
        assertEquals("", stage.boxes.put(stage.exchange, stage.level(), home, note, stage.player,
                new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(liked)))));
    }

    private static boolean favoured(Stage stage, ICitizenData citizen, ItemStack stack) {
        return stage.holidays.favoured(citizen, stage.player.getUUID(), stack);
    }
}
