package me.bytefox.hearthvalley.book;

import java.util.List;
import java.util.function.Function;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Whom a colony's chronicle could be handed to, as the mayor's book shows them. Everyone with a place in the colony may
 * read how each of them writes; who may hand it over is for {@link VillageChronicle#hand} to say. Server thread only.
 */
public final class Chroniclers {
    /**
     * A grown-up of the colony.
     *
     * @param number    theirs in the chronicle
     * @param job       the translation key of what they do, "" for nothing
     * @param character the id of their character
     * @param year      since when they have lived here, 0 if nobody knows
     * @param sample    a line in their own words
     */
    public record Writer(int number, String name, String job, String character, int year, Component sample) {
    }

    /**
     * @param chronicler the number of who writes now, 0 for nobody
     * @param may        whether the reader may hand it over
     * @param writers    whoever has lived here longest first
     */
    public record Page(int chronicler, boolean may, List<Writer> writers) {
    }

    private final VillageChronicle chronicle;
    private final Function<ICitizenData, String> characters;

    /** @param characters the id of a colonist's character */
    public Chroniclers(VillageChronicle chronicle, Function<ICitizenData, String> characters) {
        this.chronicle = chronicle;
        this.characters = characters;
    }

    /** Null if it isn't for this player; {@code colony} is null for one that is gone. */
    public Page page(IColony colony, ServerPlayer player) {
        Colonies.Role role = colony == null ? Colonies.Role.OTHER : Colonies.role(player, colony);
        if (role == Colonies.Role.OTHER) {
            return null;
        }
        List<Writer> writers = chronicle.candidates(colony).stream().map(one -> new Writer(one.person().number(), one.person().name(),
                MayorBook.jobKey(one.citizen()), characters.apply(one.citizen()),
                one.came() == null ? 0 : one.came().year(), chronicle.sample(one.citizen()))).toList();
        return new Page(chronicle.chronicler(ColonyKey.of(colony)).map(Person::number).orElse(0), role.acts(), writers);
    }
}
