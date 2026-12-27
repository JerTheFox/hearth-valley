package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.Candles;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.calendar.HolidayBase;
import me.bytefox.hearthvalley.calendar.HolidayDeeds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Calendars saved by 0.5.0 in the middle of a holiday ({@code world-0.5.0/}, written by its own code), after Alex has done
 * their part: it is read as it was, and once Sam does theirs, and the holiday writes all it keeps, Alex's is still the same.
 */
class HolidayDataScenariosTest {
    private static final String BREAD = "harvest:item.minecraft.bread";
    private Stage stage;
    private ServerPlayer alex;
    private ServerPlayer sam;
    private CalendarData data;

    /** Two knights, six farmers, the last two of them new. */
    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, 6).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        stage.bornToday();
        for (int id = 7; id <= 8; id++) {
            stage.newcomer(id, "Colonist " + id);
        }
        for (int id = 1; id <= 8; id++) {
            FestivalYearSimulation.works(stage, who(id), id <= 2 ? "knight" : "farmer", id > 6 ? 1 : id);
            IBuilding building = mock(IBuilding.class);
            when(building.getPosition()).thenReturn(new BlockPos(100, 0, 0));
            when(building.getBuildingLevel()).thenReturn(1);
            when(who(id).getHomeBuilding()).thenReturn(building);
            when(who(id).getWorkBuilding()).thenReturn(building);
            AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
            when(body.isAlive()).thenReturn(true);
            when(body.blockPosition()).thenReturn(new BlockPos(id, 0, 0));
            when(who(id).getEntity()).thenReturn(Optional.of(body));
        }
        alex = stage.player;
        Inventory pockets = stage.inventory(alex.getUUID());
        when(alex.getInventory()).thenReturn(pockets);
        sam = mock(ServerPlayer.class);
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000005");
        when(sam.getUUID()).thenReturn(id);
        when(sam.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        var level = stage.level();
        when(sam.level()).thenReturn(level);
        when(sam.blockPosition()).thenReturn(BlockPos.ZERO);
        Inventory sams = stage.inventory(id);
        when(sam.getInventory()).thenReturn(sams);
        stage.member(id, IPermissions.OFFICER_RANK_ID);
        stage.others.add(sam);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(one -> one.getId() == id).findFirst().orElseThrow();
    }

    private void say(ServerPlayer player, int id, String option) {
        assertFalse(stage.talk.answer(player, who(id), option).occasion().isEmpty(), option);
    }

    private String choice(ServerPlayer player, int id, String option) {
        return stage.talk.choices(who(id), player.getUUID(), option).getFirst();
    }

    private void treat(ServerPlayer player, int id) {
        stage.inventory(player.getUUID()).setItem(0, new ItemStack(Items.BREAD, 4));
        say(player, id, choice(player, id, BREAD));
    }

    private void load(String holiday) throws Exception {
        try (var in = HolidayDataScenariosTest.class.getResourceAsStream("/world-0.5.0/" + holiday + ".snbt")) {
            data = CalendarData.factory().deserializer().apply(TagParser.parseTag(new String(in.readAllBytes(), StandardCharsets.UTF_8)), RegistryAccess.EMPTY);
        }
        stage.calendar.attach(data);
    }

    /** What the holiday keeps of the mayors. */
    private CompoundTag kept(String what) {
        CompoundTag saved = data.save(new CompoundTag(), RegistryAccess.EMPTY).getCompound("colonies").getCompound(Stage.COLONY.toString());
        return saved.getCompound("festival").getCompound("own").getCompound("data").getCompound(what);
    }

    private void staysWhen(String what, Runnable sams) {
        CompoundTag before = kept(what);
        assertEquals(1, before.size(), before.toString());
        sams.run();
        CompoundTag after = kept(what);
        assertEquals(2, after.size(), after.toString());
        assertEquals(before.get(alex.getUUID().toString()), after.get(alex.getUUID().toString()));
    }

    @Test
    void theRibbonsStay() throws Exception {
        load("tournament");
        assertEquals("tournament: evening at -1, guards Colonist 1=1 Colonist 2=1, ribbon with Colonist 1 1@minecraft/overworld:1 before the evening",
                stage.tournament.state(stage.colony, alex.getUUID()));
        staysWhen("ribbons", () -> say(sam, 2, "ribbon.give"));
    }

    @Test
    void theTreatsStay() throws Exception {
        load("harvest");
        assertEquals("treats 2 of 3: 1@minecraft/overworld:3 with 1@minecraft/overworld:2, 1@minecraft/overworld:5 with 1@minecraft/overworld:4",
                stage.harvest.state(stage.colony, alex.getUUID()));
        staysWhen("treats", () -> treat(sam, 3));
    }

    @Test
    void theBoxesAndWhatIsInThemStay() throws Exception {
        load("gift_exchange");
        assertEquals("box for Colonist 3 at 105, 0, 0 with 1 minecraft:diamond", stage.exchange.state(stage.colony, alex.getUUID()));
        staysWhen("boxes", () -> assertTrue(stage.calendarPages.ask(stage.colony, sam, ExchangeWords.ask(4))));
    }

    @Test
    void thePairsOfFoundingDayStay() throws Exception {
        load("founding");
        assertEquals("founding: evening at -1, listed [Colonist 8=came.summer], agreed: Colonist 6 for Colonist 7, craft, 1 helped in all",
                stage.founding.state(stage.colony, alex.getUUID()));
        staysWhen("helps", () -> say(sam, 8, choice(sam, 8, "founding.help")));
    }

    @Test
    void theCandlesStay() throws Exception {
        load("remembrance");
        assertEquals("candle for Colonist 6 at 10, 0, 0, 1 candles stand", stage.remembrance.state(stage.colony, alex.getUUID()));
        staysWhen("candles", () -> assertTrue(stage.calendarPages.ask(stage.colony, sam,
                "candle:" + Candles.id(stage.calendar, stage.colony, "Colonist 6"))));
    }

    /** Whoever logs in is asked about the last holiday, whichever it was, and so is everyone they talk to. */
    private void askedOfTheLastHoliday() {
        new HolidayDeeds(stage.calendar).seasons(Stage.COLONY, alex.getUUID(), "Alex");
        stage.citizens.forEach(citizen -> stage.talk.options(citizen, alex.getUUID()));
    }

    @Test
    void anotherHolidaysRecordIsNoBrokenRibbonOrBox() throws Exception {
        for (String holiday : List.of("tournament", "harvest", "gift_exchange", "founding", "remembrance")) {
            load(holiday);
            askedOfTheLastHoliday();
            assertEquals(List.of(), stage.warnings, holiday);
        }
    }

    @Test
    void aBrokenRecordOfItsOwnIsStillTold() throws Exception {
        for (var one : Map.of("tournament", "ribbons", "gift_exchange", "boxes").entrySet()) {
            load(one.getKey());
            CompoundTag nobody = new CompoundTag();
            nobody.put("nobody", new CompoundTag());
            CompoundTag broken = new CompoundTag();
            broken.put(one.getValue(), nobody);
            HolidayBase.keep(stage.calendar, stage.colony, one.getKey(), 1, broken);
            stage.warnings.clear();
            askedOfTheLastHoliday();
            assertEquals(1, stage.warnings.size(), stage.warnings.toString());
            assertTrue(stage.warnings.getFirst().contains("What " + one.getKey() + " kept on calendar day"), stage.warnings.toString());
        }
    }
}
