package me.bytefox.hearthvalley.requests;

import java.util.ArrayList;
import java.util.List;

import me.bytefox.hearthvalley.village.CohesionTable.Outcomes;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** How one colony's requests ended, by day, over the last days that somebody played in it: for its cohesion. Kept in {@link RequestData}. */
final class RequestHistory {
    static final int DAYS = 28;

    /** The ends that count. A request closed because someone died or left is none of them. */
    enum End {
        /** Done and handed in. */
        DONE,
        /** Its days ran out and no player had a word for it. */
        IGNORED,
        /** Its taker let the author down. */
        FAILED,
        /** A player said no, at once or after taking it. */
        ANSWERED
    }

    /** How many ended in each way, by {@link End#ordinal}; today last, and always there. */
    private final List<int[]> days = new ArrayList<>(List.of(new int[End.values().length]));

    void add(End end) {
        days.getLast()[end.ordinal()]++;
    }

    void newDay() {
        days.add(new int[End.values().length]);
        while (days.size() > DAYS) {
            days.removeFirst();
        }
    }

    Outcomes lately() {
        int[] sum = new int[End.values().length];
        int all = 0;
        for (int[] day : days) {
            for (int i = 0; i < sum.length; i++) {
                sum[i] += day[i];
                all += day[i];
            }
        }
        return new Outcomes(sum[End.DONE.ordinal()], sum[End.IGNORED.ordinal()], sum[End.FAILED.ordinal()], all);
    }

    ListTag save() {
        ListTag saved = new ListTag();
        days.forEach(day -> saved.add(new IntArrayTag(day.clone())));
        return saved;
    }

    static RequestHistory load(ListTag saved) {
        RequestHistory history = new RequestHistory();
        if (!saved.isEmpty()) {
            history.days.clear();
            for (Tag day : saved) {
                history.days.add(java.util.Arrays.copyOf(((IntArrayTag) day).getAsIntArray(), End.values().length));
            }
        }
        return history;
    }
}
