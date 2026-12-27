package me.bytefox.hearthvalley.voice;

import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.ColonistVoice;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.personality.PersonalityService;
import net.minecraft.network.chat.Component;

/** The colonist's voice from set lines: their character and family, a child's voice, the tone of their friendship. */
public final class SetLineVoice implements ColonistVoice {
    private final LineBook lines;
    private final PersonalityService personalities;
    private final FriendshipService friendship;
    private final Random random;

    public SetLineVoice(LineBook lines, PersonalityService personalities, FriendshipService friendship, Random random) {
        this.lines = lines;
        this.personalities = personalities;
        this.friendship = friendship;
        this.random = random;
    }

    @Override
    public Optional<Component> line(ICitizenData citizen, UUID listener, String occasion, Object... args) {
        Archetype archetype = personalities.archetype(citizen);
        Voice voice = Voice.of(citizen, archetype);
        Tone tone = Tone.of(friendship.rapport(citizen, listener));
        return lines.pick(Citizens.key(citizen), occasion, voice, tone, random)
                .map(key -> lines.words(key, args));
    }
}
