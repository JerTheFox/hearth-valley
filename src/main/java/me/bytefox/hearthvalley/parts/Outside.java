package me.bytefox.hearthvalley.parts;

import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.advancements.Awards;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.calendar.Celebrations;
import me.bytefox.hearthvalley.calendar.HolidayWorld;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.letters.PresentLists;
import me.bytefox.hearthvalley.requests.RequestWorld;
import me.bytefox.hearthvalley.requests.RewardWorld;
import me.bytefox.hearthvalley.voice.Barks;
import me.bytefox.hearthvalley.voice.Pacer;
import me.bytefox.hearthvalley.voice.SpeechOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerPlayer;

/**
 * What the mod's parts have from outside: the game and the server's settings. {@link Game} is the real one; the tests'
 * stage stands in for it, and everything else of the mod is made the same way in both, by {@link Parts}.
 */
public interface Outside {
    Tables tables();

    /** The mod's day count: friendships and the week's gifts go by it, and it never goes back. */
    long today();

    /** The server's ticks since it started. */
    int tick();

    /** The clock the colonies' moods last by, in ticks. */
    default long moodTick() {
        return tick();
    }

    /** The overworld's game time. */
    long gameTime();

    /** The players in the game. */
    List<ServerPlayer> players();

    HolderLookup.Provider registries();

    /** Where what colonists say goes. */
    SpeechOutput speech();

    /** What the world shows of a holiday. */
    Celebrations.Sights sights(Pacer pacer);

    /** The things and places the holidays' activities need. */
    HolidayWorld holidays();

    /** The presents letters come with. */
    PresentLists presents();

    List<Care.Near> nearby(IColony colony, ServerPlayer player);

    Care.Hands hands();

    /** A colonist hands the player the colony's book. */
    void handBook(ServerPlayer player, IColony colony);

    /** The colonists as requests meet them. */
    RequestWorld requestWorld();

    /** What their rewards need. */
    RewardWorld rewardWorld();

    /** The players' advancements. */
    Awards awards();

    /** The server's switches. */
    boolean holidaysOn();

    boolean lettersOn();

    boolean careOn();

    Barks.Frequency barks();

    ColonyLife.Settings life();
}
