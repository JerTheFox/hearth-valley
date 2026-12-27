package me.bytefox.hearthvalley.voice;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who may speak now, for what colonists say unasked: each colonist one line at a time (typing, then shown, then a
 * short pause), and each player hears only so many remarks in passing a minute. Different colonists may talk at once.
 * Answers in the talk menu don't go through here. Server thread only.
 */
public final class Airtime {
    /** Ticks a colonist waits after a line has gone before the next: 2 seconds. */
    public static final long PAUSE = 40;
    /** Remarks in passing a player hears at most within {@link #WINDOW}. */
    public static final int REMARKS = 3;
    /** A minute, in ticks. */
    public static final long WINDOW = 1200;

    /** @param personal said to a player: it isn't called off for another */
    private record Turn(int token, long shownAt, long freeAt, boolean personal) {
    }

    /** Each colonist's current line, by {@code colony:citizen}. */
    private final Map<String, Turn> turns = new HashMap<>();
    private final Map<String, Integer> tokens = new HashMap<>();
    /** When each player heard their latest remarks. */
    private final Map<UUID, Deque<Long>> heard = new HashMap<>();

    public boolean free(String colonist, long now) {
        Turn turn = turns.get(colonist);
        return turn == null || now >= turn.freeAt();
    }

    /** The colonist is still typing their line: it hasn't shown yet. */
    public boolean typing(String colonist, long now) {
        Turn turn = turns.get(colonist);
        return turn != null && now < turn.shownAt();
    }

    /** The colonist is still typing a remark in passing, which gives way to something more important. */
    public boolean mayCallOff(String colonist, long now) {
        return typing(colonist, now) && !turns.get(colonist).personal();
    }

    /** When the colonist is free again. */
    public long freeAt(String colonist) {
        Turn turn = turns.get(colonist);
        return turn == null ? 0 : turn.freeAt();
    }

    /** The colonist starts a line; the token tells later whether it is still theirs to show. */
    public int start(String colonist, long now, long typingTicks, long shownTicks, boolean personal) {
        int token = tokens.merge(colonist, 1, Integer::sum);
        turns.put(colonist, new Turn(token, now + typingTicks, now + typingTicks + shownTicks + PAUSE, personal));
        return token;
    }

    public boolean current(String colonist, int token) {
        Turn turn = turns.get(colonist);
        return turn != null && turn.token() == token;
    }

    /** The line being typed won't show: something more important comes instead. */
    public void callOff(String colonist) {
        turns.remove(colonist);
    }

    /** Of these players, those who may hear another remark in passing now. */
    public List<UUID> listeners(List<UUID> players, long now) {
        return players.stream().filter(player -> recent(player, now).size() < REMARKS).toList();
    }

    public void heard(List<UUID> players, long now) {
        players.forEach(player -> recent(player, now).addLast(now));
    }

    private Deque<Long> recent(UUID player, long now) {
        Deque<Long> times = heard.computeIfAbsent(player, id -> new ArrayDeque<>());
        while (!times.isEmpty() && now - times.peekFirst() >= WINDOW) {
            times.pollFirst();
        }
        return times;
    }

    /** Who is busy and who has heard how many remarks lately, for {@code /hvdebug airtime}. */
    public String describe(long now) {
        StringBuilder out = new StringBuilder("busy:");
        turns.forEach((colonist, turn) -> {
            if (now < turn.freeAt()) {
                out.append(' ').append(colonist).append(now < turn.shownAt() ? " (typing)" : "");
            }
        });
        out.append("; remarks heard this minute:");
        heard.keySet().forEach(player -> out.append(' ').append(recent(player, now).size()));
        return out.toString();
    }

    /** The server stopped. */
    public void clear() {
        turns.clear();
        tokens.clear();
        heard.clear();
    }
}
