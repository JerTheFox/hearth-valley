package me.bytefox.hearthvalley.debug;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.server.level.ServerPlayer;

/** The talk menu without its window, for {@code /hvdebug talk}. Server thread only. */
public final class Debug {
    private final TalkMenu talk;

    public Debug(TalkMenu talk) {
        this.talk = talk;
    }

    /** What the player can say to the colonist now, as the talk menu has it, with what there is to choose from after it. */
    public List<String> options(ICitizenData citizen, UUID player) {
        return talk.options(citizen, player).stream().map(option -> {
            List<String> choices = choices(citizen, player, option);
            return choices.isEmpty() ? option : option + " -> " + String.join(" | ", choices);
        }).toList();
    }

    private List<String> choices(ICitizenData citizen, UUID player, String option) {
        return option.equals("think") ? talk.neighbours(citizen) : talk.choices(citizen, player, option);
    }

    /**
     * The player says it to the colonist from wherever they are, with all that comes of it: comfort, a bouquet, a treat.
     * The occasion of the line the colonist answers with and what the menu notes under it; empty if it can't be said now.
     */
    public Optional<String> say(ServerPlayer player, ICitizenData citizen, String option) {
        TalkMenu.Answer answer = talk.answer(player, citizen, option);
        return answer.occasion().isEmpty() ? Optional.empty()
                : Optional.of(answer.occasion() + (answer.note() == null ? "" : " (" + answer.note().getString() + ")"));
    }
}
