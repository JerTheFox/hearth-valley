package me.bytefox.hearthvalley.needs;

import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.needs.facts.ColonyFacts;

/**
 * Someone in the colony needs the mayor: what it is, before it is put into words.
 *
 * @param kind    what it is about
 * @param who     the colonists it is about: one, or the two of a quarrel
 * @param speaker the colonist who says it, -1 when there is nobody to
 * @param args    the names in the line
 * @param hut     the building it is about, or null
 * @param days    whole game days it has been waiting, 0 when not counted
 * @param item    the id of the thing it is about ({@code minecraft:iron_pickaxe}), "" for none
 */
public record Need(NeedKind kind, List<Integer> who, int speaker, List<String> args, ColonyFacts.Pos hut, int days, String item) {
    public Need {
        who = List.copyOf(who);
        args = List.copyOf(args);
    }

    /** What tells the need from others while it lasts, and the seed of its line: {@code homeless|citizen:5}. */
    public String id() {
        return id(kind.key(), who);
    }

    /** The id of a need of a kind about these colonists: the book says it back to put the need aside. */
    public static String id(String kind, List<Integer> who) {
        return kind + "|" + (who.size() > 1 ? "pair:" + who.get(0) + "," + who.get(1) : "citizen:" + who.get(0));
    }

    /** Whether it is about this colonist. */
    static boolean about(String id, int citizen) {
        String subject = id.substring(id.indexOf(':') + 1);
        return List.of(subject.split(",")).contains(Integer.toString(citizen));
    }

    /** The first it is about. */
    public int citizen() {
        return who.get(0);
    }

    /** A colonist's own need, in their own words. */
    public static Need own(NeedKind kind, int citizen) {
        return new Need(kind, List.of(citizen), citizen, List.of(), null, 0, "");
    }

    /** A need another speaks of, by the names of those it is about. */
    public static Need told(NeedKind kind, List<ICitizenData> about, int speaker) {
        return new Need(kind, about.stream().map(ICitizenData::getId).toList(), speaker, about.stream().map(ICitizenData::getName).toList(), null, 0, "");
    }

    public Need at(ColonyFacts.Pos building) {
        return new Need(kind, who, speaker, args, building, days, item);
    }

    public Need waiting(int howLong) {
        return new Need(kind, who, speaker, args, hut, howLong, item);
    }

    public Need showing(String thing) {
        return new Need(kind, who, speaker, args, hut, days, thing);
    }
}
