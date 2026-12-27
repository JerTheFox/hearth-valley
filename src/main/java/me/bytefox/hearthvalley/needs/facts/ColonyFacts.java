package me.bytefox.hearthvalley.needs.facts;

import java.util.List;

/**
 * What {@link me.bytefox.hearthvalley.needs.Needs} looks at in a colony, read from MineColonies once and kept in our own
 * plain records, so tests build them by hand.
 *
 * @param citizens everyone living in the colony
 * @param huts     every building, built or not
 */
public record ColonyFacts(List<Citizen> citizens, List<Hut> huts) {
    /**
     * A colonist: their id and name, whether a child, their job's lang key ("" for none), whether they have a home and
     * are sick, the position of the hut they work at (null for none), their open requests (ids, as text) and the item
     * each asks for (its id, "" when it shows none), in the same order.
     */
    public record Citizen(int id, String name, boolean child, String job, boolean home, boolean sick, Pos work,
                          List<String> requests, List<String> items) {
        public Citizen(int id, String name, boolean child, String job, boolean home, boolean sick, Pos work, List<String> requests) {
            this(id, name, child, job, home, sick, work, requests, requests.stream().map(request -> "").toList());
        }

        /** The item of a request, "" if it shows none. */
        public String item(String request) {
            int at = requests.indexOf(request);
            return at < 0 || at >= items.size() ? "" : items.get(at);
        }
    }

    /**
     * A building: where it is, its kind ({@code minecolonies:bakery}) and the lang key of its name, its level (0 not
     * built yet) and its workers' citizen ids.
     */
    public record Hut(Pos pos, String type, String nameKey, int level, List<Integer> workers) {
        public boolean built() {
            return level > 0;
        }
    }

    /** A block position, without Minecraft's class so the records stay plain. */
    public record Pos(int x, int y, int z) {
    }

    public List<Hut> huts(String type) {
        return huts.stream().filter(hut -> hut.type().equals(type)).toList();
    }
}
