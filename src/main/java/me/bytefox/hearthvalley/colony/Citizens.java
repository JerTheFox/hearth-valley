package me.bytefox.hearthvalley.colony;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;

/**
 * Colonists as the mod's saved data refers to them: keys starting with
 * {@code colony:citizen}, the colony as {@link ColonyKey} writes it. Such keys are made and taken apart here and nowhere
 * else: the worlds' files are full of them.
 *
 * <p>MineColonies gives a new colonist the lowest free citizen id, so the id of one who died soon belongs to somebody
 * else. Data of a gone colonist has to be dropped before that, or the newcomer inherits it.</p>
 */
public final class Citizens {
    private Citizens() {
    }

    private static final java.util.regex.Pattern KEY = java.util.regex.Pattern.compile("\\d+@[^:]+:-?\\d+");

    public static String key(ICitizenData citizen) {
        return key(ColonyKey.of(citizen.getColony()), citizen.getId());
    }

    public static String key(ColonyKey colony, int citizen) {
        return key(colony.toString(), citizen);
    }

    /** The same by the colony's piece of a key. */
    public static String key(String colony, int citizen) {
        return colony + ":" + citizen;
    }

    /** A colonist as the open book knows them: the client has the colony's number alone. Never saved. */
    public static String inBook(int colony, int citizen) {
        return colony + ":" + citizen;
    }

    /** What is kept for the colonist and one player: {@code colony:citizen:player}. */
    public static String key(ICitizenData citizen, UUID player) {
        return key(key(citizen), player);
    }

    /** The same by the colonist's key; by a colony's, what is kept for the player there. */
    public static String key(String of, UUID player) {
        return of + ":" + player;
    }

    /** The colonist with their name, for what isn't saved: an id that goes to somebody else doesn't bring it along. */
    public static String named(ICitizenData citizen) {
        return key(citizen) + ":" + citizen.getName();
    }

    /** Two colonists of a colony, whichever is named first: {@code colony:lower:higher}. */
    public record Pair(String colony, int first, int second) {
        public Pair {
            if (first > second) {
                int lower = second;
                second = first;
                first = lower;
            }
        }

        public static Pair of(ColonyKey colony, int one, int other) {
            return new Pair(colony.toString(), one, other);
        }

        public static Pair parse(String key) {
            String[] parts = key.split(":");
            return new Pair(parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }

        public String firstKey() {
            return key(colony, first);
        }

        public String secondKey() {
            return key(colony, second);
        }

        /** The key the pair is kept under. */
        @Override
        public String toString() {
            return firstKey() + ":" + second;
        }
    }

    /** The colony's piece of a key, as {@link ColonyKey} writes it. */
    public static String colonyOf(String key) {
        int cut = key.indexOf(':');
        return cut < 0 ? key : key.substring(0, cut);
    }

    /** The colonist's key in a longer one, kept with a player. */
    public static String citizenOf(String withPlayer) {
        return withPlayer.substring(0, withPlayer.lastIndexOf(':'));
    }

    /** The player in a key, as text. */
    public static String playerOf(String key) {
        return key.substring(key.lastIndexOf(':') + 1);
    }

    /** The colony and the player of a key with both: what is kept for the player in the colony. */
    public static String withoutCitizen(String withPlayer) {
        return colonyOf(withPlayer) + ":" + playerOf(withPlayer);
    }

    /** The colonist's number in their key. */
    public static int numberOf(String citizen) {
        return Integer.parseInt(citizen.substring(citizen.lastIndexOf(':') + 1));
    }

    /** Whether the key is of somebody or something in the colony. */
    public static boolean isIn(String key, ColonyKey colony) {
        return key.startsWith(colony.prefix());
    }

    /** Whether the key is of something kept for the player. */
    public static boolean isFor(String key, UUID player) {
        return key.endsWith(":" + player);
    }

    /** Whether the key is the colonist's own, or that and more after a colon, like a player. */
    public static boolean isAbout(String key, String citizen) {
        return key.equals(citizen) || key.startsWith(citizen + ":");
    }

    /** The key with one colonist's in the place of another's; one about somebody else stays as it is. */
    public static String moved(String key, String from, String to) {
        return isAbout(key, from) ? to + key.substring(from.length()) : key;
    }

    /** The key with another colony in the place of its own. */
    public static String inColony(String key, ColonyKey colony) {
        return colony + key.substring(colonyOf(key).length());
    }

    /**
     * What is rolled once for a colonist or a pair ({@code 1:12}, {@code 1:12:15}), as before 0.4.1: the key without the
     * dimension. With it, everyone living would get other tastes and other friends.
     */
    public static String seed(String key) {
        int at = key.indexOf('@');
        return at < 0 ? key : key.substring(0, at) + key.substring(key.indexOf(':', at));
    }

    /** A loaded colony, or null. */
    public static IColony colony(ColonyKey key) {
        for (IColony colony : IColonyManager.getInstance().getAllColonies()) {
            if (colony.getID() == key.id() && colony.getDimension().equals(key.dimension()) && colony.getWorld() != null) {
                return colony;
            }
        }
        return null;
    }

    /**
     * Moves what a map keeps for one colonist ({@code colony:citizen}, or that and more after a colon, like a player)
     * to another key: a colonist brought back from the dead gets a new id. Returns whether anything moved.
     */
    public static <V> boolean move(Map<String, V> map, String from, String to) {
        boolean moved = false;
        for (String key : List.copyOf(map.keySet())) {
            if (isAbout(key, from)) {
                map.put(moved(key, from, to), map.remove(key));
                moved = true;
            }
        }
        return moved;
    }

    /** The colony's colonist of a key, or null if there is none. */
    public static ICitizenData of(IColony colony, String key) {
        try {
            return colony.getCitizenManager().getCivilian(numberOf(key));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Whether the text is a colonist's {@link #key}, and can be taken apart again. */
    public static boolean isKey(String text) {
        if (!KEY.matcher(text).matches()) {
            return false;
        }
        try {
            ColonyKey.parse(colonyOf(text));
            numberOf(text);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The colonist's job as MineColonies names it ("lumberjack"); "" without one. */
    public static String jobOf(ICitizenData citizen) {
        return citizen.getJob() == null ? "" : citizen.getJob().getJobRegistryEntry().getKey().getPath();
    }

    /** A grown-up in good health: who takes part in what a holiday asks. */
    public static boolean fit(ICitizenData citizen) {
        return !citizen.isChild() && (citizen.getCitizenDiseaseHandler() == null || !citizen.getCitizenDiseaseHandler().isSick());
    }

    /** Whether the colonist is in the world now, where a player can walk up to them. */
    public static boolean here(ICitizenData citizen) {
        return citizen.getEntity().filter(body -> body.isAlive()).isPresent();
    }

    /** Whether the key's colonist no longer lives in a loaded colony. A colony that isn't loaded counts as still there. */
    public static boolean isGone(String key) {
        String[] parts = key.split(":");
        try {
            IColony colony = colony(ColonyKey.parse(parts[0]));
            return colony != null && colony.getCitizenManager().getCivilian(Integer.parseInt(parts[1])) == null;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
