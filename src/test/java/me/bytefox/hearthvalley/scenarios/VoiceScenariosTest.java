package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Colonists answer what happens between them and the player in their own voice. */
class VoiceScenariosTest {
    private Stage stage;
    private ICitizenData darcy;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
        stage.personalities.setArchetype(darcy, "grumbler");
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    /** Something Darcy loves, from their set of tastes as they are now. */
    private ItemStack loved() {
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(
                stage.gifts.set(darcy).of(me.bytefox.hearthvalley.gifts.Taste.LOVE).get(0))));
    }

    /** The last line said, once the colonist has typed it. */
    private String lastSaid() {
        int before = stage.chat.size();
        try {
            stage.runTicks(220);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        return stage.chat.size() == before && before == 0 ? "" : stage.chat.get(stage.chat.size() - 1);
    }

    @Test
    void aColonistTypesForAMomentBeforeTheLineShows() throws InterruptedException {
        stage.gifts.gave(darcy, stage.player.getUUID(), Map.of(new ItemStack(Items.CAKE), 1));
        assertEquals(java.util.List.of("Darcy Abbott"), stage.typing);
        assertTrue(stage.chat.isEmpty(), "shown before it was typed: " + stage.chat);
        stage.runTicks(39);
        assertTrue(stage.chat.isEmpty(), "shown sooner than two seconds: " + stage.chat);
        assertTrue(stage.runUntil(() -> !stage.chat.isEmpty(), java.time.Duration.ofSeconds(5)), "never shown");
    }

    @Test
    void aColonistThanksForAGiftInTheirVoice() {
        stage.gifts.gave(darcy, stage.player.getUUID(), Map.of(loved(), 1));
        assertTrue(lastSaid().contains("hearthvalley.line.gift.love.grumbler."), "said: " + stage.chat);
        assertTrue(lastSaid().contains("Darcy Abbott"), "who says it isn't shown: " + lastSaid());
    }

    @Test
    void aColonistGoneWhileTypingSaysNothing() throws InterruptedException {
        stage.gifts.gave(darcy, stage.player.getUUID(), Map.of(new ItemStack(Items.CAKE), 1));
        stage.citizens.remove(darcy);
        stage.runTicks(220);
        assertTrue(stage.chat.isEmpty(), "said after leaving the colony: " + stage.chat);
    }

    @Test
    void becomingFriendsIsSaid() {
        stage.friendship.change(darcy, stage.player.getUUID(), 25);
        assertTrue(lastSaid().contains("hearthvalley.line.milestone.friend.grumbler."), "said: " + stage.chat);
    }

    @Test
    void aChildThanksLikeAChild() {
        org.mockito.Mockito.when(darcy.isChild()).thenReturn(true);
        stage.gifts.gave(darcy, stage.player.getUUID(), Map.of(loved(), 1));
        assertTrue(lastSaid().contains("hearthvalley.line.gift.love.child."), "said: " + lastSaid());
    }

    @Test
    void aWomanSpeaksOfHerselfAsAWoman() {
        stage.personalities.setArchetype(darcy, "thinker");
        stage.friendship.change(darcy, stage.player.getUUID(), 65);
        org.mockito.Mockito.when(darcy.isFemale()).thenReturn(false);
        assertEquals("hearthvalley.line.greet.warm.thinker.1", greeting());
        org.mockito.Mockito.when(darcy.isFemale()).thenReturn(true);
        assertEquals("hearthvalley.line.greet.warm.thinker.1.f", greeting());
    }

    private String greeting() {
        var voice = new me.bytefox.hearthvalley.voice.SetLineVoice(me.bytefox.hearthvalley.voice.LineBook.bundled(), stage.personalities,
                stage.friendship, new java.util.Random(1));
        var line = voice.line(darcy, stage.player.getUUID(), "greet").orElseThrow();
        return ((net.minecraft.network.chat.contents.TranslatableContents) line.getContents()).getKey();
    }
}
