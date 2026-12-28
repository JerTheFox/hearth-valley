package me.bytefox.hearthvalley.requests.window;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.interactionhandling.ChatPriority;
import com.minecolonies.api.colony.interactionhandling.IInteractionResponseHandler;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.WindowEntry;
import me.bytefox.hearthvalley.requests.WindowEntry.Mark;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What MineColonies makes of a request on the player's side: it goes through what a colonist has to say by priority, skips
 * the hidden after the first, and puts its question over the head for anything else that has no picture of its own.
 */
class RequestInteractionTest {
    private static final UUID ALEX = new UUID(0, 1);
    private static final ResourceLocation QUEST = ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/icons/queststart.png");
    private static final RegistryAccess REGISTRIES = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    private final ICitizenDataView view = mock(ICitizenDataView.class);

    @BeforeAll
    static void game() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @BeforeEach
    void looks() {
        RequestInteraction.client(() -> ALEX, citizen -> { });
    }

    @AfterEach
    void nobody() {
        RequestInteraction.source = citizen -> List.of();
        RequestInteraction.client(() -> null, citizen -> { });
    }

    /** As it comes from the server. */
    private RequestInteraction sent(Mark mark, UUID... to) {
        RequestInteraction.source = citizen -> List.of(new WindowEntry(new UUID(1, 1), mark, List.of(to), Component.literal("..."), Optional.empty(),
                List.of(Answer.OK), mark == Mark.NONE));
        CompoundTag tag = new RequestInteraction(mock(ICitizenData.class)).serializeNBT(REGISTRIES);
        RequestInteraction read = new RequestInteraction(view);
        read.deserializeNBT(REGISTRIES, tag);
        return read;
    }

    private void says(IInteractionResponseHandler... all) {
        when(view.getOrderedInteractions()).thenReturn(List.of(all));
    }

    private static IInteractionResponseHandler other(ResourceLocation icon) {
        IInteractionResponseHandler other = mock(IInteractionResponseHandler.class);
        when(other.getInteractionIcon()).thenReturn(icon);
        when(other.getPriority()).thenReturn(ChatPriority.BLOCKING);
        return other;
    }

    @Test
    void theReproachAloneHasNoMark() {
        RequestInteraction reproach = sent(Mark.NONE, ALEX);
        says(reproach);
        assertEquals(ChatPriority.HIDDEN, reproach.getPriority());
        assertNull(reproach.getInteractionIcon());
    }

    @Test
    void besideATroubleOfTheirOwnTheReproachIsHeard() {
        RequestInteraction reproach = sent(Mark.NONE, ALEX);
        says(other(null), reproach);
        assertEquals(ChatPriority.PENDING, reproach.getPriority());
    }

    /** Colonists are sent again and again, and the window keeps what they had to say as it opened. */
    @Test
    void theReproachStaysInAWindowThatIsOpen() {
        RequestInteraction reproach = sent(Mark.NONE, ALEX);
        says(other(null), reproach);
        says(sent(Mark.NONE, ALEX));
        assertEquals(ChatPriority.PENDING, reproach.getPriority());
    }

    @Test
    void theReproachTakesNobodysMarkAway() {
        RequestInteraction reproach = sent(Mark.NONE, ALEX);
        says(reproach, other(QUEST));
        assertEquals(QUEST, reproach.getInteractionIcon());
    }

    @Test
    void aRequestHasItsMarkForWhomItIs() {
        RequestInteraction offer = sent(Mark.OFFER, ALEX);
        says(offer);
        assertEquals(ChatPriority.PENDING, offer.getPriority());
        assertEquals(QUEST, offer.getInteractionIcon());
        assertNull(sent(Mark.OFFER, new UUID(0, 2)).entry());
    }

    private static ResourceLocation icon(String name) {
        return ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/icons/" + name + ".png");
    }

    /** Their own state or trouble goes before the request, and MineColonies draws one picture only. */
    @ParameterizedTest
    @ValueSource(strings = {"house_big", "hungry", "bad_weather", "small_sick_icon", "blocking"})
    void behindAnotherPictureTheMarkIsDrawnByTheMod(String theirs) {
        says(sent(Mark.OFFER, ALEX));
        when(view.getStatusIcon()).thenReturn(icon(theirs));
        assertEquals(QUEST, RequestMarks.left(view, mock(Level.class)));
        says(other(icon(theirs)), sent(Mark.READY, ALEX));
        assertEquals(icon("nexttask"), RequestMarks.left(view, mock(Level.class)), "second to a trouble");
    }

    @Test
    void theSameMarkIsNeverThereTwice() {
        says(sent(Mark.OFFER, ALEX));
        when(view.getStatusIcon()).thenReturn(QUEST);
        assertNull(RequestMarks.left(view, mock(Level.class)));
    }

    @Test
    void aBubbleLeavesRoomForTheMarkWhoeverDrawsIt() {
        Level level = mock(Level.class);
        says();
        when(view.getStatusIcon()).thenReturn(icon("house_big"));
        assertEquals(0, RequestMarks.room(view, level));
        says(sent(Mark.OFFER, ALEX));
        double above = RequestMarks.room(view, level);
        when(view.getStatusIcon()).thenReturn(QUEST);
        double alone = RequestMarks.room(view, level);
        assertTrue(alone > 0, "MineColonies shows the mark itself, and it is covered");
        assertTrue(above > alone, "two pictures need more room than one");
    }

    @Test
    void whoNeedsNothingFromThePlayerHasNoMark() {
        when(view.getStatusIcon()).thenReturn(icon("house_big"));
        says();
        assertNull(RequestMarks.left(view, mock(Level.class)));
        says(sent(Mark.OFFER, new UUID(0, 2)));
        assertNull(RequestMarks.left(view, mock(Level.class)), "it is for somebody else");
        says(sent(Mark.NONE, ALEX));
        assertNull(RequestMarks.left(view, mock(Level.class)), "a reproach has none");
    }

    @Test
    void whoSleepsHasNoMarkUnlessTheyAreIll() {
        AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
        SynchedEntityData data = mock(SynchedEntityData.class);
        when(data.get(AbstractEntityCitizen.DATA_IS_ASLEEP)).thenReturn(true);
        when(body.getEntityData()).thenReturn(data);
        Level level = mock(Level.class);
        when(level.getEntity(5)).thenReturn(body);
        when(view.getEntityId()).thenReturn(5);
        when(view.getStatusIcon()).thenReturn(icon("bed_icon"));
        says(sent(Mark.OFFER, ALEX));
        assertNull(RequestMarks.left(view, level));
        when(view.isSick()).thenReturn(true);
        assertEquals(QUEST, RequestMarks.left(view, level), "thankful for a visit");
    }
}
