package me.bytefox.hearthvalley.parts;

import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.voice.LineBook;
import me.bytefox.hearthvalley.voice.Pacer;
import me.bytefox.hearthvalley.voice.SetLineVoice;
import me.bytefox.hearthvalley.voice.Speech;

/** How colonists speak: whose words, and when they come. */
public final class VoicePart {
    public final SetLineVoice voice;
    public final Pacer pacer;
    public final Speech speech;

    VoicePart(Outside outside, ModEvents events, FriendshipPart people) {
        voice = new SetLineVoice(LineBook.bundled(), people.personalities, people.friendship, Dice.random());
        pacer = new Pacer(outside::tick);
        speech = new Speech(voice, outside.speech(), pacer, events);
    }
}
