package me.bytefox.hearthvalley.voice;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.SettingNames;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.TranslatableEnum;

/**
 * A word in passing, as villagers in Stardew Valley say: walking past a colonist, now and then they say something to
 * the player in a bubble over their head: how they are, a hello to a friend, the weather, the time of day. Rare and
 * unpredictable, so set lines don't wear thin: a small chance every two seconds, so one walk through the village brings
 * a few remarks and the next none; then the player hears nothing for a few seconds, and the colonist keeps quiet for
 * five to fifteen minutes. The server may make it all rarer or more often. What a colonist says to the player directly
 * (thanks, milestones) never waits for these. Now and then a word in passing is a catchphrase ({@link Catchphrases}).
 * Server thread only.
 */
public final class Barks {
    /** How often players are looked at, in server ticks (two seconds). */
    private static final int CHECK = 40;
    /** How near a colonist must be, in blocks. */
    private static final int NEAR = 6;
    /** Saturation under which a colonist is hungry, as in the talk menu. */
    private static final double HUNGRY = 6;
    private static final int FRIEND = 20;
    /** How many of their words in passing a colonist still says where they keep their voice down. */
    private static final double HUSHED = 1.0 / 3;
    /** A moment between a catchphrase showing and the answer starting, in ticks. */
    private static final long REPLY_PAUSE = 30;

    /** How often colonists speak in passing, set by the server. */
    public enum Frequency implements TranslatableEnum {
        OFF(0),
        RARE(2),
        NORMAL(1),
        OFTEN(0.5);

        private final double gaps;

        Frequency(double gaps) {
            this.gaps = gaps;
        }

        @Override
        public Component getTranslatedName() {
            return SettingNames.of("barks", this);
        }

        /** The chance of a remark at each look: about one a minute on average as usual, in bursts and lulls. */
        double chance() {
            return gaps == 0 ? 0 : 0.035 / gaps;
        }

        /** Ticks a player hears nothing after a remark: ten seconds as usual. */
        long playerGap() {
            return Math.round(10 * 20 * gaps);
        }

        /** Ticks one colonist keeps quiet after a remark: five to fifteen minutes as usual, once or twice a game day. */
        long colonistGap(java.util.Random random) {
            return Math.round((5 * 60 * 20 + random.nextInt(10 * 60 * 20 + 1)) * gaps);
        }
    }

    /** Something of the past to say instead: the occasion of its line, what goes into it, and who keeps count of it. */
    public record Past(String occasion, Object[] args, Telling telling) {
    }

    /** What of the past comes to a colonist's mind instead of the word in passing they had for the player, if anything. */
    @FunctionalInterface
    public interface Pasts {
        Optional<Past> of(ICitizenData citizen, UUID player, String occasion);
    }

    private final Speech speech;
    private final FriendshipService friendship;
    private final Supplier<Frequency> frequency;
    private final Function<ICitizenData, Optional<String>> mood;
    private final Supplier<Catchphrases> catchphrases;
    /** Whether the colonist keeps their voice down where they are. */
    private java.util.function.Predicate<ICitizenData> hush = citizen -> false;
    private Pasts past = (citizen, player, occasion) -> Optional.empty();
    /** When each catchphrase was last said in a colony, in game time, by colony id and phrase. */
    private final Map<String, Long> phraseSaid = new HashMap<>();
    /** When each colonist may speak in passing again, by {@link Citizens#key}. */
    private final Map<String, Long> colonistQuietUntil = new HashMap<>();
    private final Map<UUID, Long> playerHeard = new HashMap<>();

    public Barks(Speech speech, FriendshipService friendship, Supplier<Frequency> frequency, Supplier<Catchphrases> catchphrases) {
        this(speech, friendship, frequency, catchphrases, citizen -> Optional.empty());
    }

    /** @param mood what a word in passing is about while the colony feels something ({@code bark.mood.grief}), if anything */
    public Barks(Speech speech, FriendshipService friendship, Supplier<Frequency> frequency, Supplier<Catchphrases> catchphrases,
                 Function<ICitizenData, Optional<String>> mood) {
        this.speech = speech;
        this.friendship = friendship;
        this.frequency = frequency;
        this.catchphrases = catchphrases;
        this.mood = mood;
    }

    /** Where a colonist keeps their voice down: they speak less often, and in nothing but earnest. */
    public void hush(java.util.function.Predicate<ICitizenData> hush) {
        this.hush = hush;
    }

    /** What of the past they may speak of instead; not where they keep their voice down. */
    public void past(Pasts past) {
        this.past = past;
    }

    /** Whether they hold back this time; the sick and the hungry speak of it as ever. */
    private boolean quiet(ICitizenData citizen, String occasion) {
        return !occasion.equals("bark.sick") && !occasion.equals("bark.hungry") && hush.test(citizen);
    }

    /** Every server tick. */
    public void tick(MinecraftServer server) {
        long now = server.getTickCount();
        Frequency often = frequency.get();
        if (now % CHECK != 0 || often == Frequency.OFF) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (now - playerHeard.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < often.playerGap()) {
                continue;
            }
            IColony colony = Colonies.at(player);
            if (colony == null || Dice.random().nextDouble() >= often.chance()) {
                continue;
            }
            nearest(colony, player, now).ifPresent(citizen -> {
                String occasion = occasion(colony, citizen, player);
                boolean quiet = quiet(citizen, occasion);
                if (quiet && Dice.random().nextDouble() >= HUSHED) {
                    return;
                }
                if (quiet || !past.of(citizen, player.getUUID(), occasion).map(one -> say(citizen, player, one)).orElse(false)
                        && !catchphrase(colony, citizen, player, occasion, now, often, false)) {
                    speech.remark(citizen, List.of(player), occasion);
                }
                colonistQuietUntil.put(Citizens.key(citizen), now + often.colonistGap(Dice.random()));
                playerHeard.put(player.getUUID(), now);
            });
        }
    }

    /** A word in passing from the colonist to the player now, past the dice and the gaps (a debug command). */
    public void remarkNow(ICitizenData citizen, ServerPlayer player) {
        speech.remark(citizen, List.of(player), occasion(citizen.getColony(), citizen, player));
    }

    /** The colonist begins to say this of the past to the player; false if they are busy or the player has heard enough. */
    public boolean say(ICitizenData citizen, ServerPlayer player, Past one) {
        boolean begun = speech.remarkThen(citizen, List.of(player), one.telling()::ended, one.occasion(), one.args()) >= 0;
        if (begun) {
            one.telling().begins();
        }
        return begun;
    }

    /** A catchphrase from the colonist now, past the dice; false if none fits or all wait their week (a debug command). */
    public boolean catchphraseNow(ICitizenData citizen, ServerPlayer player) {
        return catchphrase(citizen.getColony(), citizen, player, occasion(citizen.getColony(), citizen, player),
                player.server.getTickCount(), frequency.get(), true);
    }

    /** The server stopped. */
    public void clear() {
        colonistQuietUntil.clear();
        playerHeard.clear();
        phraseSaid.clear();
    }

    /**
     * Now and then the word in passing is a catchphrase, one not said in this colony for a while; another colonist near
     * the player may answer it once it shows. False if it's a plain remark this time.
     */
    private boolean catchphrase(IColony colony, ICitizenData citizen, ServerPlayer player, String occasion, long now,
                                Frequency often, boolean forced) {
        Catchphrases phrases = catchphrases.get();
        if (!forced && Dice.random().nextDouble() >= phrases.chance()) {
            return false;
        }
        String language = player.clientInformation().language();
        long gameTime = colony.getWorld() == null ? 0 : colony.getWorld().getGameTime();
        Optional<ICitizenData> neighbour = neighbour(colony, citizen, player);
        List<Catchphrases.Pair> fitting = phrases.fitting(language, occasion, neighbour.isPresent()).stream()
                .filter(pair -> gameTime - phraseSaid.getOrDefault(ColonyKey.of(colony).prefix() + pair.line(), Long.MIN_VALUE / 2)
                        >= phrases.phraseCooldownTicks())
                .toList();
        if (fitting.isEmpty()) {
            return false;
        }
        Catchphrases.Pair pair = fitting.get(Dice.random().nextInt(fitting.size()));
        String line = neighbour.map(other -> pair.line().replace(Catchphrases.NEIGHBOUR, firstName(other))).orElse(pair.line());
        long shown = speech.remarkLine(citizen, List.of(player), Component.literal(line));
        if (shown < 0) {
            // Let go, not said: the phrase keeps for another time.
            return true;
        }
        phraseSaid.put(ColonyKey.of(colony).prefix() + pair.line(), gameTime);
        neighbour.ifPresent(other -> phrases.answer(pair, language, Dice.random()).ifPresent(reply -> {
            // Who answers has had their say too.
            colonistQuietUntil.put(Citizens.key(other), now + often.colonistGap(Dice.random()));
            speech.remarkLineLater(shown + REPLY_PAUSE, other, List.of(player), Component.literal(reply));
        }));
        return true;
    }

    /** "Hunter" of "Hunter Casey": how colonists call each other. */
    private static String firstName(ICitizenData citizen) {
        String name = citizen.getName().strip();
        int space = name.indexOf(' ');
        return space > 0 ? name.substring(0, space) : name;
    }

    /** Another colonist up and about near the player, who may answer a catchphrase. */
    private static Optional<ICitizenData> neighbour(IColony colony, ICitizenData speaker, ServerPlayer player) {
        ICitizenData best = null;
        double bestDistance = (double) NEAR * NEAR;
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            var body = citizen.getEntity();
            if (citizen.getId() == speaker.getId() || body.isEmpty() || !body.get().isAlive() || body.get().isSleeping()) {
                continue;
            }
            double distance = body.get().blockPosition().distSqr(player.blockPosition());
            if (distance <= bestDistance) {
                best = citizen;
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(best);
    }

    /** The nearest colonist up and about who hasn't said anything in passing for a while. */
    private Optional<ICitizenData> nearest(IColony colony, ServerPlayer player, long now) {
        ICitizenData best = null;
        double bestDistance = (double) NEAR * NEAR;
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            var body = citizen.getEntity();
            if (body.isEmpty() || !body.get().isAlive() || body.get().isSleeping()
                    || now < colonistQuietUntil.getOrDefault(Citizens.key(citizen), Long.MIN_VALUE)) {
                continue;
            }
            double distance = body.get().blockPosition().distSqr(player.blockPosition());
            if (distance <= bestDistance) {
                best = citizen;
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(best);
    }

    private String occasion(IColony colony, ICitizenData citizen, ServerPlayer player) {
        boolean sick = false;
        try {
            sick = citizen.getCitizenDiseaseHandler() != null && citizen.getCitizenDiseaseHandler().isSick();
        } catch (RuntimeException | LinkageError e) {
            // Unknown is well.
        }
        var world = colony.getWorld();
        String own = occasion(sick, citizen.getSaturation() < HUNGRY, citizen.getHomeBuilding() == null && !citizen.isChild(),
                friendship.rapport(citizen, player.getUUID()), world != null && world.isRaining(),
                world == null ? 6000 : world.getDayTime());
        // Their own trouble first; otherwise the colony's mood, if it feels something, before the player and the weather.
        boolean trouble = own.equals("bark.sick") || own.equals("bark.hungry") || own.equals("bark.homeless");
        return trouble ? own : mood.apply(citizen).orElse(own);
    }

    /** What it is about, the most pressing first: their own trouble, the player, then the weather and the time of day. */
    static String occasion(boolean sick, boolean hungry, boolean homeless, int rapport, boolean rain, long dayTime) {
        if (sick) {
            return "bark.sick";
        }
        if (hungry) {
            return "bark.hungry";
        }
        if (homeless) {
            return "bark.homeless";
        }
        if (rapport >= FRIEND) {
            return "bark.friend";
        }
        if (rapport <= -FRIEND) {
            return "bark.cold";
        }
        if (rain) {
            return "bark.rain";
        }
        long time = Math.floorMod(dayTime, 24000L);
        return time < 3000 ? "bark.morning" : time >= 12000 && time < 13500 ? "bark.evening" : time >= 13500 ? "bark.night" : "bark.day";
    }
}
