package me.bytefox.hearthvalley.voice;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.ColonistVoice;
import me.bytefox.hearthvalley.api.event.ColonistSpoke;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * A colonist says something: the line is chosen now, the colonist "types" it for a moment (dots over their head), then
 * it shows. One line at a time ({@link Airtime}): a line to a player (a thank-you, a milestone) calls off a remark still
 * being typed or waits for the line on show to go; a remark in passing is let go if the colonist is busy or the player
 * has heard enough of them lately. Server thread only.
 */
public final class Speech {
    /** Length assumed for a line the server can't read in any language: a typical set line. */
    private static final int UNREAD_LENGTH = 50;

    private final ColonistVoice voice;
    private final SpeechOutput output;
    private final Pacer pacer;
    private final ModEvents events;
    private final Airtime airtime = new Airtime();
    /** Who sees the dots over each colonist, by {@code colony:citizen}. */
    private final Map<String, Who> typing = new HashMap<>();

    public Speech(ColonistVoice voice, SpeechOutput output, Pacer pacer, ModEvents events) {
        this.voice = voice;
        this.output = output;
        this.pacer = pacer;
        this.events = events;
    }

    /** The colonist says their line for the occasion to the player, if they are online and there is a line. */
    public void say(ICitizenData citizen, UUID player, String occasion, Object... args) {
        sayThen(citizen, player, () -> {
        }, occasion, args);
    }

    /** The same, and {@code then} once the line shows, or as soon as it is clear that it won't. */
    public void sayThen(ICitizenData citizen, UUID player, Runnable then, String occasion, Object... args) {
        Optional<ServerPlayer> to = online(citizen, player);
        to.flatMap(online -> voice.line(citizen, player, occasion, args))
                .ifPresentOrElse(line -> sayLine(citizen, List.of(to.get()), line, then), then);
    }

    /** A line to the player: now if the colonist is free or only typing a remark, else once the line on show has gone. */
    private void sayLine(ICitizenData citizen, List<ServerPlayer> to, Component line, Runnable then) {
        String key = Citizens.key(citizen);
        long now = pacer.now();
        if (airtime.mayCallOff(key, now)) {
            callOff(key);
        } else if (!airtime.free(key, now)) {
            Who who = Who.of(citizen, to);
            pacer.after(airtime.freeAt(key) - now, () -> who.find().ifPresentOrElse(
                    found -> sayLine(found.citizen(), found.players(), line, then), then));
            return;
        }
        speak(citizen, to, line, true, shown -> then.run());
    }

    /** The remark they are typing won't come: the dots go too, for all who saw them. */
    private void callOff(String key) {
        airtime.callOff(key);
        Optional.ofNullable(typing.remove(key)).flatMap(Who::find).ifPresent(found -> output.typing(found.citizen(), found.players(), false));
    }

    /** A remark in passing to the players nearby, in the voice the first of them would hear; the ticks until it shows, or -1 if it won't. */
    public long remark(ICitizenData citizen, List<ServerPlayer> nearby, String occasion, Object... args) {
        return remarkThen(citizen, nearby, shown -> {
        }, occasion, args);
    }

    /** The same; if they begin to type it, {@code ended} hears whether it shows once it is typed. */
    public long remarkThen(ICitizenData citizen, List<ServerPlayer> nearby, Consumer<Boolean> ended, String occasion, Object... args) {
        return nearby.isEmpty() ? -1 : voice.line(citizen, nearby.get(0).getUUID(), occasion, args)
                .map(line -> remarkLine(citizen, nearby, line, ended)).orElse(-1L);
    }

    /**
     * A remark in passing that is already written (a catchphrase); the ticks until it shows, or -1 if it's let go: the
     * colonist is busy, or nobody near may hear another remark now.
     */
    public long remarkLine(ICitizenData citizen, List<ServerPlayer> nearby, Component line) {
        return remarkLine(citizen, nearby, line, shown -> {
        });
    }

    private long remarkLine(ICitizenData citizen, List<ServerPlayer> nearby, Component line, Consumer<Boolean> ended) {
        long now = pacer.now();
        if (!airtime.free(Citizens.key(citizen), now)) {
            return -1;
        }
        List<UUID> may = airtime.listeners(nearby.stream().map(ServerPlayer::getUUID).toList(), now);
        List<ServerPlayer> audience = nearby.stream().filter(player -> may.contains(player.getUUID())).toList();
        if (audience.isEmpty()) {
            return -1;
        }
        airtime.heard(may, now);
        return speak(citizen, audience, line, false, ended);
    }

    /** A written remark that starts after a while (an answer to a catchphrase), if the colonist and players are still there. */
    public void remarkLineLater(long ticks, ICitizenData citizen, List<ServerPlayer> nearby, Component line) {
        Who who = Who.of(citizen, nearby);
        pacer.after(ticks, () -> who.find().ifPresent(found -> remarkLine(found.citizen(), found.players(), line)));
    }

    /** The ticks until the colonist's words over their head are gone; 0 while nothing shows, though they may be typing a remark. */
    public long untilFree(ICitizenData citizen) {
        String key = Citizens.key(citizen);
        return airtime.mayCallOff(key, pacer.now()) ? 0 : Math.max(0, airtime.freeAt(key) - pacer.now());
    }

    /** Whether the colonist has nothing to say now: neither typing nor with words over their head. */
    public boolean free(ICitizenData citizen) {
        return airtime.free(Citizens.key(citizen), pacer.now());
    }

    /**
     * Said for all to hear, however many remarks they have heard lately: a line for the occasion. The ticks
     * until the words are gone again, or -1 if the colonist is busy with other words or has none for it.
     */
    public long aloud(ICitizenData citizen, List<ServerPlayer> nearby, String occasion, Object... args) {
        String key = Citizens.key(citizen);
        Optional<Component> line = voice.line(citizen, nearby.get(0).getUUID(), occasion, args);
        if (line.isEmpty()) {
            return -1;
        }
        if (airtime.mayCallOff(key, pacer.now())) {
            callOff(key);
        } else if (!airtime.free(key, pacer.now())) {
            return -1;
        }
        return speak(citizen, nearby, line.get(), false, shown -> {
        }) + Pacing.shownTicks(length(line.get()));
    }

    /** The server stopped, or {@code /hvdebug airtime reset}. */
    public void clear() {
        airtime.clear();
        typing.clear();
    }

    public String airtime() {
        return airtime.describe(pacer.now());
    }

    /**
     * The colonist types, then the line shows. Only ids wait for it: the colonist and the players are found again when
     * it's typed, and a colonist who died or left, or players who left, have nothing said.
     *
     * @param ended whether it showed, when it is typed or would have been
     */
    private long speak(ICitizenData citizen, List<ServerPlayer> audience, Component line, boolean personal, Consumer<Boolean> ended) {
        output.typing(citizen, audience, true);
        long ticks = Pacing.typingTicks(length(line));
        String key = Citizens.key(citizen);
        int token = airtime.start(key, pacer.now(), ticks, Pacing.shownTicks(length(line)), personal);
        Who who = Who.of(citizen, audience);
        typing.put(key, who);
        pacer.after(ticks, () -> {
            boolean shown = false;
            try {
                Who.Found found = who.find().filter(one -> airtime.current(key, token)).orElse(null);
                if (found != null) {
                    typing.remove(key, who);
                    output.line(found.citizen(), found.players(), line, personal);
                    shown = true;
                    events.post(new ColonistSpoke(found.citizen(), found.players().stream().map(ServerPlayer::getUUID).toList(), line, personal));
                }
            } finally {
                // Whoever waits for the line hears of it even if it couldn't be shown.
                ended.accept(shown);
            }
        });
        return ticks;
    }

    /** About how long the line reads: in English, which the server knows; a set length if it knows no lines at all. */
    static int length(Component line) {
        String text = line.getString();
        boolean unread = line.getContents() instanceof TranslatableContents translatable && text.equals(translatable.getKey());
        return unread ? UNREAD_LENGTH : text.length();
    }

    /** A colonist and players by id, to find again a few ticks later; the name too, as a dead colonist's number goes to a newcomer. */
    private record Who(MinecraftServer server, ColonyKey colony, int citizenId, String name, List<UUID> players) {
        static Who of(ICitizenData citizen, List<ServerPlayer> players) {
            var level = citizen.getColony().getWorld();
            return new Who(level == null ? null : level.getServer(), ColonyKey.of(citizen.getColony()), citizen.getId(), citizen.getName(),
                    players.stream().map(ServerPlayer::getUUID).toList());
        }

        record Found(ICitizenData citizen, List<ServerPlayer> players) {
        }

        Optional<Found> find() {
            if (server == null) {
                return Optional.empty();
            }
            ICitizenData citizen = Optional.ofNullable(Citizens.colony(colony))
                    .map(home -> home.getCitizenManager().getCivilian(citizenId)).filter(found -> name.equals(found.getName())).orElse(null);
            List<ServerPlayer> online = players.stream().map(id -> server.getPlayerList().getPlayer(id))
                    .filter(java.util.Objects::nonNull).toList();
            return citizen == null || online.isEmpty() ? Optional.empty() : Optional.of(new Found(citizen, online));
        }
    }

    private static Optional<ServerPlayer> online(ICitizenData citizen, UUID player) {
        var level = citizen.getColony().getWorld();
        if (level == null || level.getServer() == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(level.getServer().getPlayerList().getPlayer(player));
    }
}
