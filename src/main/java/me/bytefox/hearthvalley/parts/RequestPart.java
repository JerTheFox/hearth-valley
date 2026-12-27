package me.bytefox.hearthvalley.parts;

import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.letters.LetterPresents;
import me.bytefox.hearthvalley.memory.HelpMemory;
import me.bytefox.hearthvalley.requests.BringErrand;
import me.bytefox.hearthvalley.requests.CheckOnErrand;
import me.bytefox.hearthvalley.requests.DeliverErrand;
import me.bytefox.hearthvalley.requests.Errands;
import me.bytefox.hearthvalley.requests.HuntErrand;
import me.bytefox.hearthvalley.requests.PracticeErrand;
import me.bytefox.hearthvalley.requests.ReconcileErrand;
import me.bytefox.hearthvalley.requests.RequestDays;
import me.bytefox.hearthvalley.requests.RequestTalk;
import me.bytefox.hearthvalley.requests.RequestWorld;
import me.bytefox.hearthvalley.requests.Requests;
import me.bytefox.hearthvalley.requests.TradeRewards;
import me.bytefox.hearthvalley.voice.LineBook;

/** What colonists ask of the players. A new kind is one more {@link me.bytefox.hearthvalley.requests.Errand} added here. */
public final class RequestPart {
    public final Errands errands = new Errands();
    public final Requests requests;
    public final TradeRewards rewards;
    public final RequestTalk talk;
    public final RequestDays days;
    /** Hears of every kill. */
    public final HuntErrand hunt;
    /** What colonists remember of the help. */
    public final HelpMemory memory;

    RequestPart(Outside outside, ModEvents events, FriendshipPart people, VillagePart village) {
        Tables tables = outside.tables();
        RequestWorld world = outside.requestWorld();
        errands.add(new PracticeErrand());
        requests = new Requests(tables::requests, errands, people.friendship, world, outside::today, events, people.afterlife);
        rewards = new TradeRewards(tables::requests, errands, new LetterPresents(tables::calendar, outside.presents(),
                citizen -> people.personalities.archetype(citizen).id(), outside::registries), outside.rewardWorld(), outside::registries);
        requests.rewards(rewards);
        errands.add(new CheckOnErrand(requests, world, people.friendship, village.grief, village.loneliness, village.bonds, outside::today,
                events));
        errands.add(new DeliverErrand(requests, tables::requestThings, people.gifts, village.grief, village.loneliness, village.bonds));
        errands.add(new BringErrand(requests, tables::requestThings, people.gifts, people.personalities, world, outside::players, events));
        hunt = new HuntErrand(requests, tables::huntTargets, people.gifts, people.personalities, world, outside::players, events);
        errands.add(hunt);
        errands.add(new ReconcileErrand(requests, tables::requests, people.personalities, village.bonds, outside::today));
        talk = new RequestTalk(requests, world, people.personalities, LineBook.bundled());
        days = new RequestDays(requests, errands, people.friendship, village.loneliness, world, tables::calendar, outside::players, outside::today);
        memory = new HelpMemory(requests, outside::today, events, people.afterlife);
    }
}
