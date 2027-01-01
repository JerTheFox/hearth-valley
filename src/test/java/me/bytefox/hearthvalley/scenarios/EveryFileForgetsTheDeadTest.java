package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.SavedFiles;
import me.bytefox.hearthvalley.afterlife.AfterlifeData;
import me.bytefox.hearthvalley.book.HandoverData;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.care.CareTable;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.colony.GameDaysData;
import me.bytefox.hearthvalley.feed.FeedData;
import me.bytefox.hearthvalley.friendship.OccasionData;
import me.bytefox.hearthvalley.friendship.Occasions;
import me.bytefox.hearthvalley.growth.GrowthData;
import me.bytefox.hearthvalley.needs.NeedsData;
import me.bytefox.hearthvalley.recollection.RecollectionData;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestKind;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * MineColonies gives a dead colonist's number to the next newcomer, so whatever the mod keeps by a number must follow the
 * dead one, not wait for the stranger. All the files are looked through at once, for a number no other thing can have: a new
 * file that keeps colonists has to be filled in here and has to follow them, or this fails.
 */
class EveryFileForgetsTheDeadTest {
    private static final int TOM = 77_003;
    private static final int BACK = 88_004;
    /** These keep nobody by number. */
    private static final Set<String> NOBODY = Set.of(HandoverData.NAME, GameDaysData.NAME, RecollectionData.NAME);
    /** News stays as it was, with the names it was told with; whoever reads it compares them. */
    private static final Set<String> BY_NAME_TOO = Set.of(FeedData.NAME);
    /** What was put aside about the dead, how they grew up and what to thank them for is let go at once: nothing waits for them. */
    private static final Set<String> LET_GO = Set.of(NeedsData.NAME, GrowthData.NAME, OccasionData.NAME, AfterlifeData.NAME);

    private Stage stage;
    private ICitizenData anna;
    private ICitizenData bert;
    private ICitizenData tom;
    private UUID alex;

    /** Tom has a part in everything the mod remembers. */
    @BeforeEach
    void open() throws ReflectiveOperationException {
        stage = new Stage("Anna Reed", "Bert Cole");
        anna = stage.citizens.get(0);
        bert = stage.citizens.get(1);
        tom = stage.newcomer(TOM, "Tom Abbott");
        alex = stage.player.getUUID();
        stage.personalities.setArchetype(tom, "optimist");
        requests();
        when(tom.isChild()).thenReturn(true);
        stage.growing.check(stage.colony);
        when(tom.isChild()).thenReturn(false);
        stage.growing.check(stage.colony);
        stage.bornToday();
        stage.birthdays.learn(tom, alex);
        stage.birthdays.greet(tom, alex);
        stage.friendship.talked(tom, alex);
        // A close friend's first present is on its way, and the book has news of it.
        for (int i = 0; i < 9; i++) {
            stage.friendship.change(tom, alex, 10);
        }
        stage.gifts.set(tom);
        stage.bonds.nudge(tom, anna, 45);
        stage.talk.answer(stage.player, tom, stage.talk.neighbours(tom).getFirst());
        stage.occasions.happened(tom, Occasions.CHILD);
        stage.grief.mourn(tom, anna, 3);
        stage.grief.mourn(bert, tom, 3);
        stage.loneliness.since(tom);
        kindWords();
        when(tom.getHomeBuilding()).thenReturn(null);
        stage.needs.cards(stage.colony, alex);
        assertTrue(stage.needs.snooze(stage.colony, alex, "homeless|citizen:" + TOM));
        stage.requests.memory.set(tom, alex, RequestKind.BRING, 2);
        stage.chronicle.look(stage.colony);
    }

    /** Tom asked for one himself and was let down; Anna's about him is done, and only her thanks are to come. */
    private void requests() {
        // Whom a player has met today nobody asks about.
        stage.friendship.change(bert, new UUID(0, 9), 1);
        Request own = stage.requests.requests.ask(tom, stage.requests.errands.get("practice"), Difficulty.EASY).orElseThrow();
        stage.requests.talk.answer(stage.player, own.id(), Answer.TAKE);
        stage.requests.requests.fail(own);
        Request visit = stage.requests.requests.ask(anna, stage.requests.errands.get("check_on"), Difficulty.EASY).orElseThrow();
        assertEquals(Set.of(TOM), stage.requests.requests.errand(visit).needed(visit));
        stage.requests.talk.answer(stage.player, visit.id(), Answer.TAKE);
        stage.requests.requests.done(visit);
    }

    /** The player comes out of a fight, and Tom is the friend beside them. */
    private void kindWords() {
        stage.near.add(new Care.Near(tom, 2));
        when(stage.player.getHealth()).thenReturn(14F);
        when(stage.player.getMaxHealth()).thenReturn(20F);
        stage.care.hurt(stage.player, Care.Blow.MONSTER, 6);
        stage.skipTime(CareTable.DEFAULT.calmTicks());
        stage.care.check(stage.player);
        stage.near.clear();
    }

    @AfterEach
    void close() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    /** The files that name this number, and where. */
    private Map<String, List<String>> naming(int number) {
        return stage.saved().entrySet().stream().map(file -> Map.entry(file.getKey(), places(file.getValue(), Integer.toString(number), "")))
                .filter(file -> !file.getValue().isEmpty()).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static List<String> places(Tag tag, String number, String at) {
        List<String> places = new ArrayList<>();
        if (tag instanceof CompoundTag compound) {
            for (String key : compound.getAllKeys()) {
                if (key.contains(number)) {
                    places.add(at + "/" + key);
                }
                places.addAll(places(compound.get(key), number, at + "/" + key));
            }
        } else if (tag instanceof CollectionTag<?> list) {
            list.forEach(one -> places.addAll(places(one, number, at + "[]")));
        } else if (tag instanceof NumericTag value ? value.getAsNumber().toString().equals(number) : tag.getAsString().contains(number)) {
            places.add(at);
        }
        return places;
    }

    private ICitizenData strangerTakesTomsNumber() {
        stage.afterlife.died(tom, stage.now());
        stage.citizens.remove(tom);
        ICitizenData rowan = stage.newcomer(TOM, "Rowan Hale");
        stage.sweep();
        return rowan;
    }

    @Test
    void everyFileIsLookedThrough() throws Exception {
        Set<String> files = new TreeSet<>(stage.saved().keySet());
        files.add(GameDaysData.NAME);
        assertEquals(new TreeSet<>(SavedFiles.names()), files, "a file the stage doesn't open");
        Set<String> naming = new TreeSet<>(naming(TOM).keySet());
        naming.addAll(NOBODY);
        naming.add(AfterlifeData.NAME);
        assertEquals(files, naming, "a file that says nothing of Tom: fill it in above, or say that it keeps nobody");
    }

    @Test
    void nothingOfTheDeadSticksToWhoeverGetsTheirNumber() {
        strangerTakesTomsNumber();
        Map<String, List<String>> left = naming(TOM);
        left.keySet().removeAll(BY_NAME_TOO);
        assertEquals(Map.of(), left);
    }

    @Test
    void allOfItComesBackWithThem() {
        Set<String> before = new TreeSet<>(naming(TOM).keySet());
        strangerTakesTomsNumber();
        stage.resurrected(BACK, "Tom Abbott");
        before.removeAll(LET_GO);
        before.removeAll(BY_NAME_TOO);
        assertEquals(before, new TreeSet<>(naming(BACK).keySet()));
    }

    /** Nobody told of Tom's death: the mod was taken out then, and its files are as they were. */
    @Test
    void nothingSticksToWhoeverGotANumberWhileTheModWasAway() {
        stage.citizens.remove(tom);
        stage.newcomer(TOM, "Rowan Hale");
        stage.chronicle.attach(ChronicleData.factory().deserializer().apply(stage.saved().get(ChronicleData.NAME), RegistryAccess.EMPTY));
        stage.chronicle.look(stage.colony);
        Map<String, List<String>> left = naming(TOM);
        left.keySet().removeAll(BY_NAME_TOO);
        // Rowan is written down there by now, and nothing is told of them.
        left.remove(ChronicleData.NAME);
        // A need put aside is back the next day by itself.
        left.remove(NeedsData.NAME);
        assertEquals(Map.of(), left);
    }

    /** The grave was given up before anybody new came. */
    @Test
    void nothingWaitsForWhoeverComesLongAfter() {
        stage.afterlife.died(tom, stage.now());
        stage.citizens.remove(tom);
        for (int day = 0; day < 6; day++) {
            stage.nextDay();
            stage.sweep();
        }
        Map<String, List<String>> left = naming(TOM);
        left.keySet().removeAll(BY_NAME_TOO);
        assertEquals(Map.of(), left);
    }
}
