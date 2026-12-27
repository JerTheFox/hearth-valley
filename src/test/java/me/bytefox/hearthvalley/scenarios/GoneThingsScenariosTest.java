package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.gifts.GiftData;
import me.bytefox.hearthvalley.gifts.GiftSet;
import me.bytefox.hearthvalley.gifts.GiftTastes;
import me.bytefox.hearthvalley.gifts.Taste;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A mod is removed, and with it a thing in a colonist's kept set: another takes its place for good, the rest stays. */
class GoneThingsScenariosTest {
    private static final String GONE = "gonemod:thing";
    private Stage stage;
    private ICitizenData darcy;
    private UUID alex;
    private GiftTastes table = GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE));
    private GiftData data;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott");
        stage.tastes = () -> table;
        darcy = stage.citizens.get(0);
        alex = stage.player.getUUID();
        stage.personalities.setArchetype(darcy, "optimist");
        stage.job(darcy, "miner");
        data = stage.giftData;
        stage.gifts.set(darcy);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private CompoundTag saved() {
        return data.save(new CompoundTag(), RegistryAccess.EMPTY);
    }

    private void load(CompoundTag saved) {
        data = GiftData.factory().deserializer().apply(saved.copy(), RegistryAccess.EMPTY);
        stage.gifts.attach(data);
    }

    private static CompoundTag set(CompoundTag saved) {
        CompoundTag sets = saved.getCompound("sets");
        return sets.getCompound(sets.getAllKeys().iterator().next());
    }

    private static List<String> half(CompoundTag saved, String half, Taste taste) {
        return set(saved).getCompound(half).getList(taste.name(), Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
    }

    /** The world with this thing of Darcy's set, and all that was learned of it, belonging to a mod that is gone. */
    private static CompoundTag without(CompoundTag saved, String half, Taste taste, int index) {
        ListTag list = set(saved).getCompound(half).getList(taste.name(), Tag.TAG_STRING);
        String was = list.getString(index);
        list.set(index, StringTag.valueOf(GONE));
        CompoundTag known = saved.getCompound("known");
        for (String key : known.getAllKeys()) {
            CompoundTag items = known.getCompound(key);
            if (items.contains(was)) {
                items.put(GONE, items.get(was));
                items.remove(was);
            }
        }
        return saved;
    }

    private static List<String> odd() {
        return JsonParser.parseString(ContentLibrary.bundled(GiftTastes.FILE)).getAsJsonObject().getAsJsonArray("oddLoves")
                .asList().stream().map(com.google.gson.JsonElement::getAsString).toList();
    }

    private static List<String> list(String group, String who, Taste taste) {
        var root = JsonParser.parseString(ContentLibrary.bundled(GiftTastes.FILE)).getAsJsonObject();
        List<String> ids = new ArrayList<>();
        for (var lists : List.of(root.getAsJsonObject(group).getAsJsonObject(who), root.getAsJsonObject("everyone"))) {
            var list = lists.getAsJsonArray(taste.name().toLowerCase(java.util.Locale.ROOT));
            if (list != null) {
                list.forEach(id -> ids.add(id.getAsString()));
            }
        }
        return ids;
    }

    private static void whole(GiftSet set) {
        assertEquals(24, set.size());
        assertEquals(24, new HashSet<>(set.all()).size(), "nothing twice: " + set.all());
        set.all().forEach(id -> assertTrue(BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)), id));
        assertEquals(List.of(3, 5, 9, 5, 2), java.util.Arrays.stream(Taste.values()).map(taste -> set.of(taste).size()).toList());
    }

    /** Takes the thing away, and checks that another of these stands in its very place and nothing else changed. */
    private String replaced(String half, Taste taste, int index, List<String> from) {
        CompoundTag before = saved();
        load(without(before.copy(), half, taste, index));
        whole(stage.gifts.set(darcy));
        CompoundTag after = saved();
        String now = half(after, half, taste).get(index);
        assertTrue(from.contains(now), now + " is not from " + from);
        for (String each : List.of("own", "work")) {
            for (Taste one : Taste.values()) {
                List<String> expected = new ArrayList<>(half(before, each, one));
                if (each.equals(half) && one == taste) {
                    expected.set(index, now);
                }
                assertEquals(expected, half(after, each, one), each + " " + one);
            }
        }
        assertTrue(data.isDirty(), "saved with the world");
        return now;
    }

    @Test
    void aThingOfTheirTradeGivesWayToAnotherOfTheTrade() {
        for (Taste taste : List.of(Taste.LIKE, Taste.NEUTRAL, Taste.DISLIKE, Taste.HATE)) {
            replaced("work", taste, 0, list("jobs", "miner", taste));
        }
    }

    @Test
    void aThingOfTheirOwnGivesWayToAnotherOfTheirOwn() {
        replaced("own", Taste.LOVE, 1, list("characters", "optimist", Taste.LOVE));
        replaced("own", Taste.LIKE, 1, list("characters", "optimist", Taste.LIKE));
        replaced("own", Taste.HATE, 0, list("characters", "optimist", Taste.HATE));
    }

    @Test
    void anOddLoveGivesWayToAnotherOddLoveAndStaysTheSecret() {
        String was = half(saved(), "own", Taste.LOVE).get(0);
        String now = replaced("own", Taste.LOVE, 0, odd());
        assertEquals(now, BuiltInRegistries.ITEM.getKey(stage.gifts.oddLove(darcy).getItem()).toString());
        var likes = stage.gifts.likes(darcy);
        assertEquals(8, likes.size());
        assertEquals(now, BuiltInRegistries.ITEM.getKey(likes.get(7).item().getItem()).toString(), "told last");
        assertTrue(odd().contains(was));
    }

    @Test
    void theOddLoveOfOneWhoseOwnLoveIsGoneStays() {
        String odd = half(saved(), "own", Taste.LOVE).get(0);
        replaced("own", Taste.LOVE, 1, list("characters", "optimist", Taste.LOVE));
        assertEquals(odd, BuiltInRegistries.ITEM.getKey(stage.gifts.oddLove(darcy).getItem()).toString());
    }

    @Test
    void theSameThingIsPickedEveryTimeAndTheModComingBackChangesNothing() {
        CompoundTag broken = without(saved(), "work", Taste.LIKE, 0);
        load(broken);
        List<String> first = stage.gifts.set(darcy).all();
        CompoundTag mended = saved();
        load(broken);
        assertEquals(first, stage.gifts.set(darcy).all(), "from the same world, the same");
        load(mended);
        assertEquals(first, stage.gifts.set(darcy).all());
        assertFalse(data.isDirty(), "mended once");
        assertFalse(saved().getCompound("sets").toString().contains(GONE));
    }

    private MayorBook.Known page() {
        return stage.book.contents(stage.player, stage.colony).album().get(0);
    }

    @Test
    void whatThePlayerKnewOfAGoneThingIsForgottenAndTheNewOneIsLearnedAnew() {
        for (Taste taste : Taste.values()) {
            for (String id : stage.gifts.set(darcy).of(taste)) {
                stage.gifts.gave(darcy, alex, Map.of(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))), 1));
            }
        }
        assertEquals(24, page().known());
        CompoundTag world = without(saved(), "work", Taste.LIKE, 0);
        // The player once learned what Darcy thought of everything there is, in some other job.
        CompoundTag known = world.getCompound("known");
        CompoundTag items = known.getCompound(known.getAllKeys().iterator().next());
        list("jobs", "miner", Taste.LIKE).stream().filter(id -> !items.contains(id)).forEach(id -> items.putString(id, "HATE"));
        load(world);
        stage.news.attach(new me.bytefox.hearthvalley.book.BookNewsData());
        stage.events.post(new me.bytefox.hearthvalley.api.event.TasteLearned(darcy, alex, GONE, Taste.LIKE));

        assertFalse(stage.gifts.known(darcy, alex).containsKey(GONE), "asked first of all, before the set");
        assertEquals(24, page().size());
        assertEquals(23, page().known(), "one question mark");
        assertEquals(List.of(), page().newTastes(), "no mark for what isn't in the book");
        String now = half(saved(), "work", Taste.LIKE).get(0);
        var told = stage.gifts.tellLike(darcy, alex).orElseThrow();
        assertEquals(now, BuiltInRegistries.ITEM.getKey(told.item().getItem()).toString());
        assertEquals(24, page().known(), "all of it again");
        assertEquals(List.of(now), page().newTastes());
    }

    @Test
    void nothingGoneNothingChanges() {
        load(saved());
        GiftSet before = stage.gifts.set(darcy);
        assertFalse(data.isDirty());
        whole(before);
    }

    @Test
    void aNewJobAndAGoneThingAtOnce() {
        for (String half : List.of("own", "work")) {
            CompoundTag world = without(without(saved(), half, Taste.LOVE, 0), "own", Taste.NEUTRAL, 1);
            load(world);
            stage.job(darcy, half.equals("own") ? "farmer" : "baker");
            whole(stage.gifts.set(darcy));
            assertTrue(odd().contains(BuiltInRegistries.ITEM.getKey(stage.gifts.oddLove(darcy).getItem()).toString()));
        }
    }

    @Test
    void growingUpWithTheOddLoveGone() {
        ICitizenData tim = stage.newcomer(7, "Tim Abbott");
        stage.personalities.setArchetype(tim, "grumbler");
        when(tim.isChild()).thenReturn(true);
        stage.gifts.set(tim);
        CompoundTag world = saved();
        CompoundTag sets = world.getCompound("sets");
        String key = sets.getAllKeys().stream().filter(k -> k.endsWith(":7")).findFirst().orElseThrow();
        sets.getCompound(key).getCompound("own").getList("LOVE", Tag.TAG_STRING).set(0, StringTag.valueOf(GONE));
        load(world);
        when(tim.isChild()).thenReturn(false);
        whole(stage.gifts.set(tim));
        String now = BuiltInRegistries.ITEM.getKey(stage.gifts.oddLove(tim).getItem()).toString();
        assertTrue(odd().contains(now), now);
        assertTrue(stage.gifts.set(tim).of(Taste.LOVE).stream().anyMatch(list("characters", "grumbler", Taste.LOVE)::contains));
    }

    @Test
    void withNothingToPutThereThePlaceGoes() {
        CompoundTag world = without(saved(), "work", Taste.HATE, 0);
        List<String> before = stage.gifts.set(darcy).of(Taste.HATE);
        table = GiftTastes.parse("{\"sizes\": {\"love\": 3, \"like\": 5, \"neutral\": 9, \"dislike\": 5, \"hate\": 2}, \"everyone\": {}, "
                + "\"oddLoves\": [\"minecraft:feather\"]}");
        load(world);
        assertEquals(23, stage.gifts.set(darcy).size());
        assertEquals(1, stage.gifts.set(darcy).of(Taste.HATE).size());
        assertEquals(23, page().size(), "the book counts honestly");
        assertNotEquals(before, stage.gifts.set(darcy).of(Taste.HATE));
    }

    @Test
    void aTableThatCantBeReadTakesNothingAway() {
        CompoundTag world = without(saved(), "work", Taste.LIKE, 0);
        GiftTastes good = table;
        table = GiftTastes.NONE;
        load(world);
        stage.gifts.set(darcy);
        table = good;
        whole(stage.gifts.set(darcy));
    }

    @Test
    void everyoneOfAVillageStaysWhole() {
        List<ICitizenData> people = new ArrayList<>();
        for (int id = 20; id < 60; id++) {
            people.add(stage.newcomer(id, "Guest " + id));
        }
        people.forEach(stage.gifts::set);
        CompoundTag world = saved();
        CompoundTag sets = world.getCompound("sets");
        for (String key : sets.getAllKeys()) {
            for (String half : List.of("own", "work")) {
                for (Taste taste : Taste.values()) {
                    ListTag list = sets.getCompound(key).getCompound(half).getList(taste.name(), Tag.TAG_STRING);
                    if (!list.isEmpty()) {
                        list.set(0, StringTag.valueOf("gonemod:" + half + "_" + taste.name().toLowerCase(java.util.Locale.ROOT)));
                    }
                }
            }
        }
        load(world);
        for (ICitizenData one : people) {
            whole(stage.gifts.set(one));
            assertTrue(Set.copyOf(odd()).contains(BuiltInRegistries.ITEM.getKey(stage.gifts.oddLove(one).getItem()).toString()));
        }
    }
}
