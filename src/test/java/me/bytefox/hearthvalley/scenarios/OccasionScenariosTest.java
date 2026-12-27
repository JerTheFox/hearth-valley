package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.colonyEvents.descriptions.ICitizenEventDescription;
import com.minecolonies.api.colony.colonyEvents.descriptions.IColonyEventDescription;
import com.minecolonies.api.colony.workorders.IWorkOrder;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.friendship.OccasionData;
import me.bytefox.hearthvalley.friendship.Occasions;
import me.bytefox.hearthvalley.mood.ColonyWatch;
import me.bytefox.hearthvalley.talk.TalkMenu;
import me.bytefox.hearthvalley.voice.LineBook;
import me.bytefox.hearthvalley.voice.SetLineVoice;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** What a colonist can be praised for: each occasion, how long it waits, once a week, each mayor on their own. */
class OccasionScenariosTest {
    private static final UUID SAM = UUID.randomUUID();
    private Stage stage;
    private ColonyWatch watch;
    private ICitizenData darcy;
    private ICitizenData hunter;
    private UUID alex;
    private final List<IColonyEventDescription> log = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray");
        darcy = stage.citizens.get(0);
        hunter = stage.citizens.get(1);
        alex = stage.player.getUUID();
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        when(stage.colony.getEventDescriptionManager().getEventDescriptions()).thenAnswer(invocation -> List.copyOf(log));
        watch = watch();
        watch.check(stage.colony);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ColonyWatch watch() {
        ColonyWatch watch = new ColonyWatch(stage.moods, stage::now, stage.grief::mourners, stage.feed);
        watch.occasions(stage.occasions::happened);
        return watch;
    }

    private String button(ICitizenData citizen, UUID player) {
        return stage.talk.options(citizen, player).stream().filter(option -> option.startsWith("praise")).findFirst().orElseThrow();
    }

    private String button() {
        return button(darcy, alex);
    }

    private String praise() {
        return stage.talk.answer(stage.player, darcy, "praise").occasion();
    }

    private int rapport() {
        return stage.friendship.rapport(darcy, alex);
    }

    @Test
    void withoutAReasonTheButtonWaitsAndTheServerDoesntTakeThePraise() {
        assertEquals("praise.none", button());
        assertEquals("", praise(), "a client could send anything");
        assertEquals("", stage.talk.answer(stage.player, darcy, "praise:level").occasion());
        assertEquals(0, rapport());
    }

    @Test
    void praiseWarmsTwoClosesEveryReasonAndWaitsAWeek() {
        stage.occasions.happened(darcy, Occasions.WELL);
        stage.occasions.happened(darcy, Occasions.RAID);
        assertEquals("praise:well", button());
        assertEquals("praise.well", praise());
        assertEquals(2, rapport());
        assertEquals("praise.wait:7", button());
        assertEquals("praise.again", praise());
        assertEquals(2, rapport());
        stage.passDays(6);
        assertEquals("praise.wait:1", button());
        stage.passDays(1);
        assertEquals("praise.none", button(), "the raid went with the first praise");
    }

    /** What the colonist says to the praise, by its key without the voice. */
    private String answered() {
        var voice = new SetLineVoice(LineBook.bundled(), stage.personalities, stage.friendship, new java.util.Random(1));
        var line = TalkMenu.said(voice, darcy, alex, stage.talk.answer(stage.player, darcy, "praise"));
        String key = ((net.minecraft.network.chat.contents.TranslatableContents) line.getContents()).getKey();
        return key.substring(LineBook.PREFIX.length(), key.indexOf("." + stage.personalities.archetype(darcy).id() + "."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"help", "child", "well", "raid"})
    void theyAnswerToWhatTheyArePraisedFor(String kind) {
        if (kind.equals("help")) {
            stage.occasions.helped(darcy, alex);
        } else {
            stage.occasions.happened(darcy, kind);
        }
        assertEquals("praise." + kind, answered());
    }

    @ParameterizedTest
    @ValueSource(strings = {"level", "built", "fair", "tournament"})
    void praiseForTheirWorkIsAnsweredAsBefore(String kind) {
        stage.occasions.happened(darcy, kind);
        assertEquals("praise", answered());
    }

    @ParameterizedTest
    @ValueSource(strings = {"help", "child", "well", "raid"})
    void whoeverIsInAQuarrelStaysColdWhateverThePraiseIsFor(String kind) {
        stage.friendship.change(darcy, alex, -40);
        if (kind.equals("help")) {
            stage.occasions.helped(darcy, alex);
        } else {
            stage.occasions.happened(darcy, kind);
        }
        assertEquals("praise.cold", answered());
    }

    @Test
    void whatHappensAfterThePraiseWaitsForTheNextWeek() {
        stage.occasions.happened(darcy, Occasions.WELL);
        praise();
        stage.passDays(3);
        stage.occasions.happened(darcy, Occasions.LEVEL);
        assertEquals("praise.wait:4", button());
        stage.passDays(4);
        assertEquals("praise:level", button());
    }

    @ParameterizedTest
    @ValueSource(strings = {"level", "child", "well", "built", "fair", "tournament", "raid"})
    void aReasonLivesAWeek(String kind) {
        stage.occasions.happened(darcy, kind);
        stage.passDays(6);
        assertEquals("praise:" + kind, button());
        stage.passDays(1);
        assertEquals("praise.none", button());
    }

    @Test
    void praiseGoesPastWhatTalksAloneCanGive() {
        stage.friendship.change(darcy, alex, 50);
        stage.occasions.happened(darcy, Occasions.LEVEL);
        praise();
        assertEquals(52, rapport());
    }

    @Test
    void theMostPersonalReasonThenTheFreshestIsNamed() {
        stage.occasions.happened(darcy, Occasions.RAID);
        assertEquals("praise:raid", button());
        stage.occasions.happened(darcy, Occasions.CHILD);
        assertEquals("praise:child", button());
        stage.occasions.happened(darcy, Occasions.LEVEL);
        stage.occasions.happened(darcy, Occasions.RAID);
        assertEquals("praise:level", button(), "their own before everyone's");
        stage.occasions.helped(darcy, alex);
        assertEquals("praise:help", button());
        assertEquals("praise:level", button(darcy, SAM), "the help was to another");
    }

    @ParameterizedTest
    @ValueSource(strings = {"cure", "bandage", "heal", "potion", "food", "repair", "boost", "defend"})
    void helpIsForTheOneWhoWasHelped(String kind) {
        stage.events.post(new ColonistCared(darcy, alex, kind));
        assertEquals("praise:help", button());
        assertEquals("praise.none", button(darcy, SAM));
        assertEquals("praise.none", button(hunter, alex));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cheer", "sympathy"})
    void aKindWordOrAFriendsCheerIsntAReason(String kind) {
        stage.events.post(new ColonistCared(darcy, alex, kind));
        assertEquals("praise.none", button());
    }

    @Test
    void helpAfterAFightDoesntHideTheFairsPraise() {
        stage.occasions.happened(darcy, Occasions.FAIR);
        stage.events.post(new ColonistCared(darcy, alex, "boost"));
        assertEquals("praise:help", button());
        assertEquals(List.of("help", "fair"), stage.occasions.all(darcy, alex));
        assertEquals("praise:fair", button(darcy, SAM), "the title is everyone's to praise");
        praise();
        assertEquals("praise:fair", button(darcy, SAM));
    }

    @Test
    void twoMayorsPraiseOnTheirOwn() {
        stage.occasions.happened(darcy, Occasions.WELL);
        praise();
        assertEquals("praise:well", button(darcy, SAM));
    }

    @Test
    void aRaidLivedThroughIsAReasonForEveryGrownUp() {
        ICitizenData kid = stage.newcomer(9, "Kid Abbott");
        when(kid.isChild()).thenReturn(true);
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(true);
        watch.check(stage.colony);
        assertEquals("praise.none", button());
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        watch.check(stage.colony);
        assertEquals("praise:raid", button());
        assertEquals("praise:raid", button(hunter, alex));
        assertEquals("praise.none", button(kid, alex));
    }

    @Test
    void aChildBornIsAReasonForItsParents() {
        ICitizenData kid = stage.newcomer(9, "Kid Abbott");
        when(kid.isChild()).thenReturn(true);
        when(kid.getParents()).thenReturn(new com.minecolonies.api.util.Tuple<>("Darcy Abbott", "Old Tom"));
        ICitizenEventDescription born = mock(ICitizenEventDescription.class);
        when(born.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", "citizen_born"));
        when(born.getCitizenName()).thenReturn("Kid Abbott");
        log.add(born);
        watch.check(stage.colony);
        assertEquals("praise:child", button());
        assertEquals("praise.none", button(hunter, alex));
    }

    @Test
    void gettingWellIsAReason() {
        when(darcy.getCitizenDiseaseHandler().isSick()).thenReturn(true);
        watch.check(stage.colony);
        assertEquals("praise.none", button());
        when(darcy.getCitizenDiseaseHandler().isSick()).thenReturn(false);
        watch.check(stage.colony);
        assertEquals("praise:well", button());
        assertEquals("praise.none", button(hunter, alex));
    }

    /** Gives the colonist a job whose main skill is Agility, at this level. */
    private void skill(String job, int level) {
        stage.job(darcy, job);
        WorkerBuildingModule module = mock(WorkerBuildingModule.class);
        when(module.getPrimarySkill()).thenReturn(Skill.Agility);
        var work = darcy.getJob();
        when(work.getWorkModule()).thenReturn(module);
        when(darcy.getCitizenSkillHandler().getLevel(Skill.Agility)).thenReturn(level);
    }

    @Test
    void aLevelGainedInTheirWorkIsAReason() {
        skill("miner", 5);
        watch.check(stage.colony);
        assertEquals("praise.none", button(), "the first look only remembers");
        watch.check(stage.colony);
        assertEquals("praise.none", button());
        skill("miner", 6);
        watch.check(stage.colony);
        assertEquals("praise:level", button());
    }

    @Test
    void anotherJobALevelLostOrARestartIsntANewLevel() {
        skill("miner", 5);
        watch.check(stage.colony);
        skill("farmer", 9);
        watch.check(stage.colony);
        assertEquals("praise.none", button(), "another job");
        skill("farmer", 7);
        watch.check(stage.colony);
        assertEquals("praise.none", button(), "a level lost");
        watch.clear();
        skill("farmer", 12);
        watch.check(stage.colony);
        assertEquals("praise.none", button(), "learned while the mod wasn't looking");
        skill("farmer", 13);
        watch.check(stage.colony);
        assertEquals("praise:level", button());
    }

    private IWorkOrder order(WorkOrderType type, BlockPos hut) {
        IWorkOrder order = mock(IWorkOrder.class);
        when(order.getWorkOrderType()).thenReturn(type);
        when(order.getClaimedBy()).thenReturn(hut);
        return order;
    }

    @ParameterizedTest
    @EnumSource(WorkOrderType.class)
    void aBuildingFinishedOrUpgradedIsAReasonForItsBuilder(WorkOrderType type) {
        BlockPos at = new BlockPos(1, 2, 3);
        IBuilding hut = mock(IBuilding.class);
        when(hut.getAllAssignedCitizen()).thenReturn(Set.of(darcy));
        when(stage.colony.getServerBuildingManager().getBuilding(at)).thenReturn(hut);
        stage.occasions.finished(stage.colony, order(type, at));
        assertEquals(type == WorkOrderType.BUILD || type == WorkOrderType.UPGRADE ? "praise:built" : "praise.none", button());
        assertEquals("praise.none", button(hunter, alex));
    }

    @Test
    void anOrderWithoutABuilderIsNobodysReason() {
        BlockPos gone = new BlockPos(9, 9, 9);
        when(stage.colony.getServerBuildingManager().getBuilding(gone)).thenReturn(null);
        stage.occasions.finished(stage.colony, order(WorkOrderType.BUILD, null));
        stage.occasions.finished(stage.colony, order(WorkOrderType.BUILD, gone));
        assertEquals("praise.none", button());
    }

    @Test
    void fourteenDaysOfWorkAreAReasonThatDoesntGrowOld() {
        stage.job(darcy, "miner");
        stage.passDays(13);
        assertEquals("praise.none", button());
        stage.passDays(1);
        assertEquals("praise:work", button());
        stage.passDays(20);
        assertEquals("praise:work", button());
        assertEquals("praise", praise());
        stage.passDays(13);
        assertEquals("praise.none", button(), "counted anew from the praise");
        assertEquals("praise:work", button(darcy, SAM), "Sam hasn't praised them");
        stage.passDays(1);
        assertEquals("praise:work", button());
    }

    @Test
    void daysNobodyPlayedOrWithoutAJobArentWork() {
        stage.job(darcy, "miner");
        stage.passDays(10);
        stage.offline = true;
        stage.passDays(20);
        stage.offline = false;
        assertEquals("praise.none", button());
        assertEquals("praise.none", button(hunter, alex), "no job");
    }

    @Test
    void reasonsAndPraiseOutliveARestart() {
        OccasionData data = new OccasionData();
        stage.occasions.attach(data);
        stage.job(darcy, "miner");
        stage.passDays(14);
        stage.occasions.happened(hunter, Occasions.WELL);
        stage.occasions.helped(hunter, alex);
        OccasionData read = restart(data);
        assertEquals("praise:work", button());
        assertEquals("praise:help", button(hunter, alex));
        assertEquals("praise:well", button(hunter, SAM));
        praise();
        stage.passDays(7);
        restart(read);
        assertEquals("praise.none", button(), "still thanked for");
    }

    private OccasionData restart(OccasionData data) {
        CompoundTag saved = data.save(new CompoundTag(), RegistryAccess.EMPTY);
        OccasionData read = OccasionData.factory().deserializer().apply(saved, RegistryAccess.EMPTY);
        stage.occasions.attach(read);
        return read;
    }

    @Test
    void aStrangerWithADeadColonistsIdHasNoneOfTheirReasons() {
        stage.occasions.happened(darcy, Occasions.WELL);
        stage.occasions.helped(darcy, alex);
        stage.occasions.helped(hunter, alex);
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        ICitizenData zoe = stage.newcomer(darcy.getId(), "Zoe Lee");
        assertEquals("praise.none", button(zoe, alex));
        assertEquals("praise:help", button(hunter, alex), "the others keep theirs");
    }

    @Test
    void coloniesWithTheSameNumberInTwoDimensionsKeepTheirOwnAndADeletedOneIsForgotten() {
        List<ICitizenData> people = new ArrayList<>();
        IColony nether = stage.another(1, Level.NETHER, people, "Mia Kerr");
        ICitizenData mia = people.get(0);
        assertEquals(darcy.getId(), mia.getId());
        stage.occasions.happened(mia, Occasions.WELL);
        assertEquals("praise.none", button());
        stage.occasions.happened(darcy, Occasions.LEVEL);
        stage.occasions.helped(mia, alex);
        stage.events.post(new me.bytefox.hearthvalley.api.event.ColonyDeleted(me.bytefox.hearthvalley.colony.ColonyKey.of(nether)));
        assertEquals("praise.none", button(mia, alex));
        assertEquals("praise:level", button());
        assertFalse(stage.occasions.all(darcy, alex).contains(Occasions.WELL));
        assertTrue(stage.occasions.all(mia, SAM).isEmpty());
    }
}
