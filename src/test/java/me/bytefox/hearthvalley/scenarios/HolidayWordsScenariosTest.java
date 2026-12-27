package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.voice.LineBook;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What there is to do on a holiday is said in the chat with the bell and by the colonists themselves. */
class HolidayWordsScenariosTest {
    private Stage stage;

    private void village(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
    }

    /** On the morning of the Flower Festival, everyone a stranger to everyone. */
    private void flowers(int people) throws Exception {
        village(people);
        stage.calendar.set(stage.colony, 0, 6);
    }

    /** On the morning of the Summer Fair. */
    private void fair(int people) throws Exception {
        village(people);
        stage.calendar.set(stage.colony, 1, 1);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    /** What the colonist says when the player turns to them, without the reason they are at the fair for. */
    private String greets(ServerPlayer player, int id) {
        return stage.talk.open(player, who(id)).occasion().replaceFirst("(fair\\.nominee)\\..*", "$1");
    }

    private String greets(int id) {
        return greets(stage.player, id);
    }

    private List<String> all(ServerPlayer player, int people) {
        return IntStream.rangeClosed(1, people).mapToObj(id -> greets(player, id)).toList();
    }

    private String say(int id, String option) {
        return stage.talk.answer(stage.player, who(id), option).occasion();
    }

    private ServerPlayer officer() {
        ServerPlayer second = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(second.getUUID()).thenReturn(id);
        when(second.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        stage.member(id, IPermissions.OFFICER_RANK_ID);
        return second;
    }

    /** The last words in the chat. */
    private String chat() {
        return stage.chat.getLast();
    }

    private String rung() {
        stage.chat.clear();
        stage.morning.bell(stage.colony);
        assertEquals(1, stage.chat.size());
        return chat();
    }

    private static String words(String key, Object... args) {
        return net.minecraft.network.chat.Component.translatable("hearthvalley." + key, args).getString();
    }

    @Test
    void theFairsBellSaysHowManyAreNominated() throws Exception {
        for (int people : new int[] {5, 3, 2}) {
            fair(people);
            assertEquals(words("holiday.fair.chat.choose." + Math.min(3, people)), chat());
            tearDown();
        }
        fair(1);
        assertEquals(words("holiday.fair.chat.choose.1", "Colonist 1"), chat());
        tearDown();
        fair(0);
        assertEquals(words("holiday.fair.chat.nobody"), chat());
    }

    @Test
    void theFairsBellKnowsWhoHasChosenAndWhoOnlyLooksOn() throws Exception {
        fair(3);
        say(2, "fair.best:15");
        assertEquals(words("holiday.fair.chat.done", "Colonist 2"), rung());
        ServerPlayer second = officer();
        assertEquals("done", stage.calendarPages.page(stage.colony, second.getUUID()).festivity().state());
        stage.rank(IPermissions.FRIEND_RANK_ID);
        stage.calendar.set(stage.colony, 0, 5);
        stage.calendar.set(stage.colony, 1, 1);
        assertEquals(words("holiday.fair.chat.guest"), rung());
    }

    @Test
    void theFlowerFestivalsBellSaysWhereTheBouquetIs() throws Exception {
        flowers(4);
        assertEquals(words("holiday.flowers.chat.choose.3", "Colonist 1", "Colonist 2", "Colonist 3"), chat());
        say(1, "bouquet.for:4:stranger:Colonist 4");
        assertEquals(words("holiday.flowers.chat.carry", "Colonist 4"), rung());
        say(4, "bouquet.give:Colonist 1");
        assertEquals(words("holiday.flowers.chat.done"), rung());
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals(words("holiday.flowers.chat.guest"), rung());
        tearDown();
        flowers(1);
        assertEquals(words("holiday.flowers.chat.nobody"), chat());
    }

    @Test
    void everyOtherHolidayHasWordsOfItsOwnAndNoneIsPromisedWhenTheyAreOff() throws Exception {
        village(3);
        var english = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(java.util.Objects.requireNonNull(
                LineBook.class.getResourceAsStream("/assets/hearthvalley/lang/en_us.json")), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        for (var holiday : stage.calendarTable.holidays()) {
            boolean asks = List.of("fair", "flowers", "tournament", "harvest", "founding", "remembrance", "gift_exchange").contains(holiday.id());
            assertTrue(english.has("hearthvalley.holiday." + holiday.id() + ".chat" + (asks ? ".guest" : "")), holiday.id());
        }
        stage.calendar.set(stage.colony, 3, 6);
        assertEquals(words("holiday.gift_exchange.chat.choose"), chat());
        stage.morning.on(() -> false);
        assertEquals(words("feed.holiday.gift_exchange"), rung());
        stage.calendar.festive(() -> false);
        stage.calendar.set(stage.colony, 1, 1);
        assertEquals(words("feed.holiday.fair"), chat());
    }

    @Test
    void theDebugBellForADayAheadRingsAsOnItsMorning() throws Exception {
        village(3);
        stage.calendar.set(stage.colony, 0, 5);
        assertEquals(words("holiday.flowers.chat.choose"), rung());
        stage.calendar.set(stage.colony, 0, 7);
        assertEquals(words("holiday.fair.chat.choose.3"), rung());
    }

    /** The book and the bell tell of what there is to do. */
    @Test
    void nobodyBringsUpTheHolidayThemselves() throws Exception {
        fair(5);
        for (int time = 0; time < 2; time++) {
            assertEquals(List.of("greet", "greet", "greet", "greet", "greet"), all(stage.player, 5));
        }
        stage.calendar.set(stage.colony, 0, 6);
        for (int time = 0; time < 2; time++) {
            assertEquals(List.of("greet", "greet", "greet", "greet", "greet"), all(stage.player, 5));
        }
        IntStream.rangeClosed(1, 5).forEach(id -> assertTrue(stage.talk.options(who(id), stage.player.getUUID()).contains("bouquet"), "the button stays"));
    }

    @Test
    void onceTheMayorHasABouquetOnlyWhomItIsForSpeaksOfIt() throws Exception {
        flowers(6);
        say(1, "bouquet.for:6:stranger:Colonist 6");
        assertEquals(List.of("greet", "greet", "greet", "greet", "greet", "holiday.flowers.meet"), all(stage.player, 6));
        assertEquals("holiday.flowers.meet", greets(6), "until it is given");
        say(6, "bouquet.give:Colonist 1");
        assertEquals(List.of("greet", "greet", "greet", "greet", "greet", "greet"), all(stage.player, 6));
    }

    @Test
    void troublesComeBeforeTheHolidayAndTheButtonStays() throws Exception {
        flowers(8);
        UUID mayor = stage.player.getUUID();
        when(who(1).getCitizenDiseaseHandler().isSick()).thenReturn(true);
        when(who(2).getSaturation()).thenReturn(2.0);
        stage.friendship.change(who(3), mayor, -60);
        var mourning = mock(com.minecolonies.api.entity.citizen.citizenhandlers.ICitizenMournHandler.class);
        when(mourning.isMourning()).thenReturn(true);
        when(mourning.getDeceasedCitizens()).thenReturn(java.util.Set.of("Rowan Ellis"));
        when(who(4).getCitizenMournHandler()).thenReturn(mourning);
        for (int id : new int[] {2, 3, 4}) {
            assertTrue(stage.talk.options(who(id), mayor).contains("bouquet"));
        }
        say(5, "bouquet.for:" + stage.talk.choices(who(5), mayor, "bouquet").getFirst().substring(12));
        int to = stage.calendarPages.page(stage.colony, mayor).festivity().people().getFirst().citizenId();
        assertEquals("holiday.flowers.meet", greets(to));
        when(who(to).getSaturation()).thenReturn(2.0);
        assertEquals("greet", greets(to));
        assertTrue(stage.talk.options(who(to), mayor).stream().anyMatch(option -> option.startsWith("bouquet.give:")));
    }

    @Test
    void aGuestIsGreetedAsOnAnyDay() throws Exception {
        flowers(3);
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals(List.of("greet", "greet", "greet"), all(stage.player, 3));
        stage.calendar.set(stage.colony, 1, 1);
        assertEquals(List.of("greet", "greet", "greet"), all(stage.player, 3));
    }
}
