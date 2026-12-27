package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.Celebrations;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The Craftsperson of the Year: one for the colony, whoever of its mayors names them first; the whole colony hears of it,
 * and the title with its experience stays until the next Summer Fair. And what the Flower Festival's bouquet looks like
 * in the world.
 */
class CraftspersonScenariosTest {
    private Stage stage;

    private void village(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        IntStream.rangeClosed(1, people).forEach(id -> stage.job(who(id), "farmer"));
    }

    private void fair(int people) throws Exception {
        village(people);
        stage.calendar.set(stage.colony, 1, 1);
        stage.chat.clear();
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    private String name(ServerPlayer mayor, int id) {
        return stage.talk.options(who(id), mayor.getUUID()).stream().filter(one -> one.startsWith("fair.best:")).findFirst()
                .map(option -> stage.talk.answer(mayor, who(id), option).occasion()).orElse("");
    }

    private String name(int id) {
        return name(stage.player, id);
    }

    private ServerPlayer officer() {
        ServerPlayer second = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(second.getUUID()).thenReturn(id);
        when(second.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        stage.member(id, IPermissions.OFFICER_RANK_ID);
        return second;
    }

    private MayorBook.Calendar page(ServerPlayer player) {
        return stage.calendarPages.page(stage.colony, player.getUUID());
    }

    /** What the colonist learns faster by, apart from the colony's share. */
    private double learns(int id) {
        return stage.life.colonist(who(id), Effect.NONE).xp();
    }

    private void stand(int id, int x) {
        AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
        when(body.isAlive()).thenReturn(true);
        when(body.blockPosition()).thenReturn(new BlockPos(x, 0, 0));
        when(who(id).getEntity()).thenReturn(Optional.of(body));
    }

    private static String words(String key, Object... args) {
        return Component.translatable("hearthvalley." + key, args).getString();
    }

    private void days(int days) {
        IntStream.range(0, days).forEach(day -> stage.calendar.next(stage.colony));
    }

    /** The calendar saved and read again, as over a restart. */
    private void restart() {
        stage.calendar.attach(CalendarData.factory().deserializer().apply(stage.calendarData.save(new CompoundTag(), null), null));
    }

    @Test
    void thereIsOneForTheColonyAndTheFirstMayorDecides() throws Exception {
        fair(3);
        ServerPlayer second = officer();
        assertEquals("choose", page(second).festivity().state());
        assertEquals("praise.fair", name(2));
        for (int id = 1; id <= 3; id++) {
            assertEquals("", name(second, id));
            assertTrue(stage.talk.options(who(id), second.getUUID()).stream().noneMatch(one -> one.startsWith("fair.best")));
        }
        assertEquals("done", page(second).festivity().state());
        assertEquals("Colonist 2", page(second).festivity().people().getFirst().name());
        assertTrue(stage.talk.options(who(2), second.getUUID()).contains("praise:fair"), "the other mayor may praise them the usual way");
        assertEquals(1, page(second).past().size());
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals("done", page(stage.player).festivity().state(), "guests see who it is");
    }

    @Test
    void theWholeColonyHearsOfIt() throws Exception {
        fair(3);
        name(2);
        assertEquals(1, stage.chat.stream().filter(words("holiday.fair.announce", "Alex",
                Component.translatable("com.minecolonies.job.farmer"), "Colonist 2")::equals).count(), stage.chat.toString());
        tearDown();
        fair(3);
        stage.playerAway(true);
        name(2);
        assertEquals(1, stage.chat.size(), "wherever they are on the server");
        tearDown();
        fair(3);
        stage.rank(IPermissions.NEUTRAL_RANK_ID);
        ServerPlayer second = officer();
        name(second, 2);
        assertEquals(List.of(), stage.chat, "but not strangers to the colony");
    }

    @Test
    void oneWithoutAJobIsAnnouncedByNameAlone() throws Exception {
        fair(1);
        stage.job(who(1), null);
        name(1);
        assertEquals(words("holiday.fair.announce.jobless", "Alex", "Colonist 1"), stage.chat.getFirst());
        assertEquals(0, learns(1), 1e-9, "nothing to learn faster");
        stage.job(who(1), "baker");
        assertEquals(0.15, learns(1), 1e-9, "until they find work");
    }

    @Test
    void theSkyLightsUpOverThemOnce() throws Exception {
        fair(3);
        name(2);
        assertEquals(List.of("craft 2", "salute 2"), stage.sights);
        name(1);
        assertEquals(2, stage.sights.size());
    }

    @Test
    void theCelebrationWaitsForTheMenuToCloseButNotForever() throws Exception {
        fair(3);
        boolean[] open = {true};
        stage.celebrations.busy(player -> open[0]);
        name(2);
        assertEquals(1, stage.chat.size(), "the colony hears at once");
        stage.runTicks(60);
        assertEquals(List.of(), stage.sights);
        open[0] = false;
        stage.runTicks(20);
        assertEquals(List.of("craft 2", "salute 2"), stage.sights);
        tearDown();
        fair(3);
        stage.celebrations.busy(player -> true);
        name(2);
        stage.runTicks(400);
        assertEquals(List.of("craft 2", "salute 2"), stage.sights);
    }

    @Test
    void theOtherTwoAndTheNeighborsCongratulateThemInTurn() throws Exception {
        fair(9);
        IntStream.rangeClosed(1, 7).forEach(id -> stand(id, id));
        stand(8, 20);
        List<Integer> three = page(stage.player).festivity().people().stream().map(MayorBook.Somebody::citizenId).toList();
        int master = three.getFirst();
        name(master);
        stage.chat.clear();
        stage.typing.clear();
        // One at a time: the next begins once the last one's words are gone.
        int most = 0;
        for (int tick = 0; tick < 1500; tick++) {
            int before = stage.chat.size();
            stage.runTicks(1);
            most = Math.max(most, stage.chat.size() - before);
        }
        assertEquals(1, most);
        assertEquals(4, stage.chat.size(), stage.chat.toString());
        assertTrue(stage.chat.stream().allMatch(line -> line.matches("<.+> hearthvalley\\.line\\.holiday\\.fair\\.cheer\\.[a-z]+\\.1(\\.f)?")), stage.chat.toString());
        List<String> speakers = stage.chat.stream().map(line -> line.substring(1, line.indexOf('>'))).toList();
        assertEquals(4, speakers.stream().distinct().count());
        assertFalse(speakers.contains("Colonist " + master));
        assertFalse(speakers.contains("Colonist 8"), "too far from them");
        assertEquals(three.subList(1, 3).stream().map(id -> "Colonist " + id).toList(), speakers.subList(0, 2), "the other two first");
    }

    @Test
    void theirWordsNeverRunInParallel() throws Exception {
        fair(5);
        IntStream.rangeClosed(1, 5).forEach(id -> stand(id, id));
        name(page(stage.player).festivity().people().getFirst().citizenId());
        stage.chat.clear();
        // Typed in two seconds at least, on show four and a half: nobody else says a word meanwhile.
        int first = 0;
        while (stage.chat.isEmpty() && first++ < 300) {
            stage.runTicks(1);
        }
        assertEquals(1, stage.chat.size());
        stage.runTicks(90 + 39);
        assertEquals(1, stage.chat.size());
    }

    @Test
    void untilTheNextFairTheyHaveTheTitleAndLearnFaster() throws Exception {
        fair(5);
        name(2);
        assertEquals(List.of("fair"), stage.honors.titles(who(2)));
        assertEquals(List.of("fair"), stage.talk.titles(who(2)));
        assertEquals(List.of(), stage.honors.titles(who(1)));
        assertEquals(List.of(new MayorBook.Title(2, "fair", 15)), page(stage.player).titles());
        assertEquals(0.15, learns(2), 1e-9);
        assertEquals(0, learns(1), 1e-9);
        restart();
        days(95);
        assertEquals(List.of("fair"), stage.honors.titles(who(2)), "the last day before the fair");
        assertEquals(0.15, learns(2), 1e-9);
        days(1);
        assertEquals(List.of(), stage.honors.titles(who(2)), "the next fair");
        assertEquals(0, learns(2), 1e-9);
        assertEquals(List.of(), page(stage.player).titles());
    }

    @Test
    void daysNobodySpendsInTheColonyDontCount() throws Exception {
        fair(3);
        name(2);
        // The mod's days go by, the colony's calendar doesn't.
        IntStream.range(0, 200).forEach(day -> stage.nextDay());
        assertEquals(List.of("fair"), stage.honors.titles(who(2)));
    }

    @Test
    void itAddsToTheMostAnybodyLearns() throws Exception {
        fair(3);
        stage.friendship.change(who(2), stage.player.getUUID(), 100);
        Effect best = new Effect(0.08, 0.20, 0.10);
        name(2);
        assertEquals(0.55, stage.life.colonist(who(2), best).xp(), 1e-9);
        assertEquals(0.14, stage.life.colonist(who(2), best).walk(), 1e-9, "only experience");
        stage.bonuses = new ColonyLife.Settings(true, 0.5);
        assertEquals(0.075 + 0.10, learns(2), 1e-9, "by the server's strength");
        assertEquals(8, page(stage.player).titles().getFirst().percent());
        stage.bonuses = new ColonyLife.Settings(false, 1);
        assertEquals(0, learns(2), 1e-9);
        assertEquals(0, page(stage.player).titles().getFirst().percent(), "the title stays");
    }

    @Test
    void theChoiceSaysWhatItGives() throws Exception {
        fair(3);
        assertTrue(stage.talk.options(who(2), stage.player.getUUID()).contains("fair.best:15"));
        stage.job(who(2), null);
        assertTrue(stage.talk.options(who(2), stage.player.getUUID()).contains("fair.best:15:jobless"));
        stage.bonuses = new ColonyLife.Settings(false, 1);
        assertTrue(stage.talk.options(who(2), stage.player.getUUID()).contains("fair.best:0:jobless"));
    }

    @Test
    void anotherJobKeepsBoth() throws Exception {
        fair(3);
        name(2);
        stage.job(who(2), "baker");
        assertEquals(0.15, learns(2), 1e-9);
        assertEquals(List.of("fair"), stage.honors.titles(who(2)));
    }

    @Test
    void whoeverGetsTheirNumberAfterThemHasNoTitle() throws Exception {
        fair(3);
        name(2);
        ICitizenData master = who(2);
        stage.afterlife.died(master, stage.now());
        stage.citizens.remove(master);
        ICitizenData next = stage.newcomer(2, "Rowan Ellis");
        stage.job(next, "farmer");
        stage.sweep();
        assertEquals(List.of(), stage.honors.titles(next));
        assertEquals(0, learns(2), 1e-9);
        assertEquals("Colonist 2", page(stage.player).festivity().people().getFirst().name(), "the fair remembers whom it was");
        assertEquals(List.of(), page(stage.player).titles());
    }

    @Test
    void theTitleOfSomebodyLongGoneIsNobodys() throws Exception {
        fair(3);
        name(2);
        ICitizenData master = who(2);
        stage.afterlife.died(master, stage.now());
        stage.citizens.remove(master);
        stage.skipTime(me.bytefox.hearthvalley.afterlife.Graves.KEEP_TICKS + 1);
        stage.sweep();
        stage.afterlife.forgetGone(stage.now());
        ICitizenData next = stage.newcomer(2, "Rowan Ellis");
        assertEquals(List.of(), stage.honors.titles(next), "their grave was forgotten before the newcomer came");
    }

    @Test
    void broughtBackUnderAnotherNumberTheyAreStillTheOne() throws Exception {
        fair(3);
        name(2);
        stage.calendarMove(2, 7);
        ICitizenData back = stage.newcomer(7, "Colonist 2");
        stage.job(back, "farmer");
        assertEquals(List.of("fair"), stage.honors.titles(back));
        assertEquals(0.15, learns(7), 1e-9);
        assertEquals(List.of(), stage.honors.titles(who(2)));
    }

    @Test
    void withHolidaysOffThereIsNeitherTitleNorExperience() throws Exception {
        fair(3);
        name(2);
        stage.honors.on(() -> false);
        assertEquals(List.of(), stage.honors.titles(who(2)));
        assertEquals(0, learns(2), 1e-9);
        assertEquals(List.of(), page(stage.player).titles());
    }

    @Test
    void theSameFairAnewTakesTheTitleBack() throws Exception {
        fair(3);
        name(2);
        stage.calendar.resetFestival(stage.colony);
        assertEquals(List.of(), stage.honors.titles(who(2)));
        name(1);
        stage.calendar.set(stage.colony, 1, 1);
        assertEquals(List.of(), stage.honors.titles(who(1)));
    }

    @Test
    void theVillagesOwnChoiceHasTheTitleTooButNoSalute() throws Exception {
        fair(3);
        days(1);
        assertEquals("fair.master", page(stage.player).past().getFirst().event());
        MayorBook.Title title = page(stage.player).titles().getFirst();
        assertEquals("fair", title.holiday());
        assertEquals(0.15, learns(title.citizenId()), 1e-9);
        assertEquals(List.of(), stage.sights);
        assertEquals(List.of(words("holiday.fair.announce.village", Component.translatable("com.minecolonies.job.farmer"),
                "Colonist " + title.citizenId())), stage.chat);
        days(94);
        assertEquals(1, page(stage.player).titles().size());
        days(1);
        assertEquals(0, page(stage.player).titles().size(), "a year from the fair, not from the day after");
    }

    private void flowers() throws Exception {
        village(4);
        stage.calendar.set(stage.colony, 0, 6);
    }

    /** Who said something for which occasion: the line is one of several. */
    private List<String> said() {
        return stage.chat.stream().map(line -> line.replaceAll("hearthvalley\\.line\\.(.+?)\\.\\d+(\\.f)?$", "$1")).toList();
    }

    private void bring() {
        stage.talk.answer(stage.player, who(1), "bouquet.for:4:stranger:Colonist 4");
        assertTrue(stage.talk.answer(stage.player, who(4), "bouquet.give:Colonist 1").occasion().startsWith("holiday.flowers.receive"));
        stage.chat.clear();
    }

    @Test
    void whoeverIsStillSayingSomethingElseThanksThemAfterIt() throws Exception {
        flowers();
        stand(1, 30);
        stand(4, 6);
        stage.chat.clear();
        // Their answer in the menu is out, and over their head it still shows.
        stage.speech.aloud(who(4), List.of(stage.player), "greet");
        while (stage.chat.isEmpty()) {
            stage.runTicks(1);
        }
        bring();
        stage.runTicks(30);
        assertEquals(List.of(), stage.chat, "not over their own words");
        stage.runTicks(300);
        assertEquals(List.of("<Colonist 4> holiday.flowers.thanks"), said());
    }

    @Test
    void theCongratulationsComeOnceTheSaluteIsOver() throws Exception {
        fair(3);
        IntStream.rangeClosed(1, 3).forEach(id -> stand(id, id));
        name(page(stage.player).festivity().people().getFirst().citizenId());
        stage.typing.clear();
        stage.runTicks(Celebrations.SALUTE - 1);
        assertEquals(0, stage.typing.size(), "everyone is looking up");
        stage.runTicks(2);
        assertEquals(1, stage.typing.size());
    }

    @Test
    void theBouquetIsSeenByWhoeverGetsItAndByItsSenderNearby() throws Exception {
        flowers();
        stand(1, 3);
        stand(4, 6);
        bring();
        assertEquals(List.of("petals 4", "petals 1"), stage.sights);
        stage.runTicks(1500);
        assertEquals(List.of("<Colonist 4> holiday.flowers.thanks", "<Colonist 1> holiday.flowers.sent"), said());
        tearDown();
        flowers();
        stand(1, 30);
        stand(4, 6);
        bring();
        assertEquals(List.of("petals 4"), stage.sights, "the sender is elsewhere");
        stage.runTicks(1500);
        assertEquals(1, stage.chat.size());
    }
}
