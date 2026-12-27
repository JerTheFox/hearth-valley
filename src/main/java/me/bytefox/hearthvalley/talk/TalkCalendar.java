package me.bytefox.hearthvalley.talk;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** What the talk menu needs of the colony calendar: birthdays to wish and to tell, and today's holiday. */
public interface TalkCalendar {
    TalkCalendar NONE = new TalkCalendar() {
        @Override
        public boolean mayGreet(ICitizenData citizen, UUID player) {
            return false;
        }

        @Override
        public boolean greet(ICitizenData citizen, UUID player) {
            return false;
        }

        @Override
        public Optional<Component> untold(ICitizenData citizen, UUID player) {
            return Optional.empty();
        }

        @Override
        public void learn(ICitizenData citizen, UUID player) {
        }

        @Override
        public Optional<String> holiday(IColony colony) {
            return Optional.empty();
        }
    };

    /** Whether the player may wish the colonist a happy birthday now. */
    boolean mayGreet(ICitizenData citizen, UUID player);

    /** The player wishes the colonist a happy birthday: whether it counted. */
    boolean greet(ICitizenData citizen, UUID player);

    /** The colonist's birthday in words ("summer, day 14"), if the player doesn't know it yet. */
    Optional<Component> untold(ICitizenData citizen, UUID player);

    /** The player now knows the colonist's birthday. */
    void learn(ICitizenData citizen, UUID player);

    /** Today's holiday in the colony, by id. */
    Optional<String> holiday(IColony colony);

    /** The titles the colonist has from holidays now, by id. */
    default List<String> titles(ICitizenData citizen) {
        return List.of();
    }

    /** What today's holiday lets the player say to the colonist, as menu options. */
    default List<String> festive(ICitizenData citizen, UUID player) {
        return List.of();
    }

    /** What the colonist themselves bring up on a holiday when this player turns to them, as an occasion of a line. */
    default Optional<String> opening(ICitizenData citizen, UUID player) {
        return Optional.empty();
    }

    /** What there is to choose from after a {@link #festive} option, as options too; empty for one that is said at once. */
    default List<String> choices(ICitizenData citizen, UUID player, String option) {
        return List.of();
    }

    /** The player said something festive: the answer, or empty if the menu didn't offer it. */
    default Optional<TalkMenu.Answer> answer(ICitizenData citizen, ServerPlayer player, String option) {
        return Optional.empty();
    }
}
