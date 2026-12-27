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
import me.bytefox.hearthvalley.gifts.Taste;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What is new in the mayor's book since they last looked: a taste just learned (a star on the item until the mouse
 * passes over it) and a friendship grown a level (the name stands out until looked at). Each player their own.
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
        news = new BookNews(stage.events, stage.afterlife);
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
