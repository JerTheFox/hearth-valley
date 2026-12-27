package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.colonyEvents.descriptions.ICitizenEventDescription;
import com.minecolonies.api.colony.colonyEvents.descriptions.IColonyEventDescription;
import com.minecolonies.api.colony.permissions.IPermissions;
import io.netty.buffer.Unpooled;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.mood.ColonyWatch;
import me.bytefox.hearthvalley.mood.Mood;
import me.bytefox.hearthvalley.network.MayorBookContents;
import me.bytefox.hearthvalley.research.Research;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Everything at once, as in a real colony: an owner, an officer and a guest, talk, praise and gifts, colonists working
 * and living together, a death and a raid, a researched node. Then the book, the talk menu, the feed and the mood must
 * all make sense together, the book must survive the trip to the client, and nothing may log a warning.
 */
class AllTogetherScenariosTest {
    private Stage stage;
    private ColonyWatch watch;
    private final List<IColonyEventDescription> log = new ArrayList<>();
    private final UUID officer = UUID.randomUUID();
    private final UUID guest = UUID.randomUUID();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray", "Mia Kerr", "Noe Gupta", "Elsa Crawley");
        stage.member(officer, IPermissions.OFFICER_RANK_ID);
        stage.member(guest, IPermissions.FRIEND_RANK_ID);
        IBuilding workshop = mock(IBuilding.class);
        when(workshop.getPosition()).thenReturn(new net.minecraft.core.BlockPos(10, 64, 10));
        IBuilding house = mock(IBuilding.class);
        for (int i = 0; i < 4; i++) {
            when(stage.citizens.get(i).getWorkBuilding()).thenReturn(workshop);
        }
        when(stage.citizens.get(0).getHomeBuilding()).thenReturn(house);
        when(stage.citizens.get(1).getHomeBuilding()).thenReturn(house);
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        when(stage.colony.getEventDescriptionManager().getEventDescriptions()).thenAnswer(invocation -> List.copyOf(log));
        watch = new ColonyWatch(stage.moods, stage::now, stage.grief::mourners, stage.feed);
        watch.occasions(stage.occasions::happened);
        watch.check(stage.colony);
        stage.dice(0);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    @Test
    void aFortnightOfEverything() throws Exception {
        UUID alex = stage.player.getUUID();
        for (int day = 0; day < 14; day++) {
            stage.presence.seen(officer);
            for (ICitizenData citizen : stage.citizens) {
                stage.talk.open(stage.player, citizen);
                stage.talk.answer(stage.player, citizen, "how");
                stage.talk.answer(stage.player, citizen, "praise");
                stage.friendship.talked(citizen, officer);
                stage.friendship.change(citizen, guest, 3);
            }
            if (day % 3 == 0) {
                stage.gifts.gave(stage.citizens.get(day % 6), alex, Map.of(new ItemStack(Items.CAKE), 1));
            }
            if (day == 5) {
                stage.research.set(stage.colony, Research.STRONG_COMMUNITY, 1);
            }
            watch.check(stage.colony);
            stage.runTicks(60);
            stage.nextDay();
        }

        ICitizenEventDescription died = mock(ICitizenEventDescription.class);
        when(died.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", "citizen_died"));
        when(died.getCitizenName()).thenReturn("Old Tom");
        log.add(died);
        watch.check(stage.colony);

        // The mood: mourning after the death, a raid breaks into it at once and its end brings relief.
        assertEquals(Mood.GRIEF, stage.moods.leading(stage.colony).mood());
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(true);
        watch.check(stage.colony);
        assertEquals(Mood.PANIC, stage.moods.leading(stage.colony).mood());
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        watch.check(stage.colony);
        assertTrue(List.of(Mood.RELIEF, Mood.GRIEF).contains(stage.moods.leading(stage.colony).mood()));

        // The book: friends, the album, the village with its effect; and it survives the trip to the client.
        MayorBook.Contents contents = stage.book.contents(stage.player);
        assertEquals(6, contents.friends().size());
        assertFalse(contents.album().isEmpty(), "a fortnight of cakes teaches something");
        MayorBook.Village village = contents.villages().get(0);
        assertTrue(village.cohesion() >= 60, "two attentive mayors after a fortnight, nothing finished for anyone: " + village.cohesion());
        assertTrue(village.steps().open());
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        MayorBookContents.STREAM_CODEC.encode(buf, new MayorBookContents(contents));
        assertEquals(contents, MayorBookContents.STREAM_CODEC.decode(buf).contents(), "the book arrives as it was sent");

        // The guest is a friend of the colonists but not a mayor: it doesn't make the colony theirs.
        assertTrue(stage.cohesion.active(me.bytefox.hearthvalley.colony.Colonies.mayors(stage.colony)).contains(officer));
        assertFalse(me.bytefox.hearthvalley.colony.Colonies.mayors(stage.colony).contains(guest));

        // The talk menu: every choice of a friend answers something.
        ICitizenData darcy = stage.citizens.get(0);
        for (String option : stage.talk.options(darcy, alex)) {
            if (!option.equals("think") && !option.equals("gift")) {
                TalkMenu.Answer answer = stage.talk.answer(stage.player, darcy, option);
                assertFalse(answer.occasion().isEmpty(), option);
            }
        }
        for (String neighbour : stage.talk.neighbours(darcy)) {
            assertFalse(stage.talk.answer(stage.player, darcy, neighbour).occasion().isEmpty(), neighbour);
        }

        // Thanks were said for the cakes, and nothing went wrong on the way.
        assertTrue(stage.chat.stream().anyMatch(line -> line.startsWith("<")), "colonists spoke: " + stage.chat);
        assertEquals(List.of(), stage.warnings);
    }
}
