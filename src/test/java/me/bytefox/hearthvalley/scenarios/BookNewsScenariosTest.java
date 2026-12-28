package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.afterlife.Graves;
import me.bytefox.hearthvalley.book.BookNews;
import me.bytefox.hearthvalley.book.BookNewsData;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.gifts.Taste;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What is new in the mayor's book since they last looked: a taste just learned and a friendship grown a level, until the
 * player looks or three days they play go by. Each player their own.
 */
class BookNewsScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private UUID alex;
    private BookNews news;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
        alex = stage.player.getUUID();
        news = stage.news;
        news.attach(new BookNewsData());
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private String loved() {
        return stage.gifts.set(darcy).of(Taste.LOVE).get(0);
    }

    @Test
    void aTasteLearnedIsNewUntilSeen() {
        String id = loved();
        stage.gifts.gave(darcy, alex, Map.of(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))), 1));
        assertEquals(Set.of(id), news.newTastes(darcy, alex));
        assertTrue(news.newTastes(darcy, UUID.randomUUID()).isEmpty(), "another player's book");
        news.seen(darcy, alex, id);
        assertTrue(news.newTastes(darcy, alex).isEmpty());
    }

    @Test
    void whatTheyTellIsNewToo() {
        var told = stage.gifts.tellLike(darcy, alex).orElseThrow();
        assertEquals(Set.of(BuiltInRegistries.ITEM.getKey(told.item().getItem()).toString()), news.newTastes(darcy, alex));
    }

    @Test
    void aFriendshipGrownALevelIsNewUntilSeen() {
        assertFalse(news.newLevel(darcy, alex));
        stage.friendship.change(darcy, alex, 25);
        assertTrue(news.newLevel(darcy, alex));
        news.seen(darcy, alex, BookNews.LEVEL);
        assertFalse(news.newLevel(darcy, alex));
    }

    @Test
    void whatIsNewGrowsOldInThreeDaysThePlayerPlayed() {
        stage.friendship.change(darcy, alex, 25);
        String id = loved();
        stage.nextDay();
        stage.gifts.gave(darcy, alex, Map.of(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))), 1));
        stage.nextDay();
        assertTrue(news.newLevel(darcy, alex), "two days");
        stage.offline = true;
        stage.presence.newDay(stage.day());
        for (int day = 0; day < 5; day++) {
            stage.nextDay();
        }
        assertTrue(news.newLevel(darcy, alex), "days without the player don't count");
        stage.offline = false;
        stage.nextDay();
        assertFalse(news.newLevel(darcy, alex), "the third day");
        assertEquals(Set.of(id), news.newTastes(darcy, alex), "a day younger");
        stage.nextDay();
        assertTrue(news.newTastes(darcy, alex).isEmpty());
    }

    @Test
    void theAgeIsSavedAndNewsOfAnOldFileBeginsItsThreeDays() throws Exception {
        CompoundTag old = TagParser.parseTag("{formatVersion: 2, unseen: {\"" + Citizens.key(darcy, alex) + "\": [\"#level\", \"minecraft:cake\"]}}");
        BookNewsData data = load(old);
        news.attach(data);
        assertTrue(news.newLevel(darcy, alex));
        assertEquals(Set.of("minecraft:cake"), news.newTastes(darcy, alex));
        stage.nextDay();
        stage.nextDay();
        news.attach(load(data.save(new CompoundTag(), RegistryAccess.EMPTY)));
        assertTrue(news.newLevel(darcy, alex));
        stage.nextDay();
        assertFalse(news.newLevel(darcy, alex), "a restart doesn't begin the count again");
        assertTrue(news.newTastes(darcy, alex).isEmpty());
    }

    /** Grown once more on a page not opened since: the three days begin again, and the world is saved with it. */
    @Test
    void anotherLevelBeginsTheDaysAgainAndIsSaved() {
        BookNewsData data = new BookNewsData();
        news.attach(data);
        stage.friendship.change(darcy, alex, 25);
        stage.nextDay();
        stage.nextDay();
        data.setDirty(false);
        stage.friendship.change(darcy, alex, 25);
        assertTrue(data.isDirty());
        news.attach(load(data.save(new CompoundTag(), RegistryAccess.EMPTY)));
        stage.nextDay();
        stage.nextDay();
        assertTrue(news.newLevel(darcy, alex));
        stage.nextDay();
        assertFalse(news.newLevel(darcy, alex));
    }

    private static BookNewsData load(CompoundTag tag) {
        return BookNewsData.factory().deserializer().apply(tag, RegistryAccess.EMPTY);
    }

    @Test
    void broughtBackTheNewsStaysGoneForGoodItGoes() {
        stage.friendship.change(darcy, alex, 25);
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        ICitizenData back = stage.newcomer(12, "Darcy Abbott");
        stage.sweep();
        assertTrue(news.newLevel(back, alex));
        stage.afterlife.died(back, stage.now());
        stage.citizens.remove(back);
        stage.skipTime(Graves.KEEP_TICKS);
        stage.sweep();
        assertFalse(news.newLevel(back, alex));
    }
}
