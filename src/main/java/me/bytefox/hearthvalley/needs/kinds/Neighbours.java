package me.bytefox.hearthvalley.needs.kinds;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;

/** Who speaks of a colonist: the grown-up neighbour who likes them best, else anyone but those it is about, else nobody. */
final class Neighbours {
    private final ColonistBonds bonds;

    Neighbours(ColonistBonds bonds) {
        this.bonds = bonds;
    }

    /** A need of these colonists, told by a neighbour. */
    Need tell(NeedInput input, NeedKind kind, List<ICitizenData> about) {
        List<Integer> them = about.stream().map(ICitizenData::getId).toList();
        return Need.told(kind, about, speakerFor(input, about.get(0), them, Need.id(kind.key(), them)));
    }

    private int speakerFor(NeedInput input, ICitizenData about, List<Integer> notThem, String need) {
        IColony colony = input.colony();
        Optional<Integer> friend = bonds.relationsOf(about).entrySet().stream()
                .filter(relation -> relation.getValue() > 0 && !notThem.contains(relation.getKey()))
                .filter(relation -> grownUp(colony, relation.getKey()))
                .max(Comparator.comparingInt((Map.Entry<Integer, Integer> relation) -> relation.getValue())
                        .thenComparing(Map.Entry::getKey, Comparator.reverseOrder()))
                .map(Map.Entry::getKey);
        if (friend.isPresent()) {
            return friend.get();
        }
        var others = input.adults().stream().filter(citizen -> !notThem.contains(citizen.id())).toList();
        return others.isEmpty() ? -1 : others.get(Math.floorMod(need.hashCode(), others.size())).id();
    }

    private static boolean grownUp(IColony colony, int id) {
        ICitizenData citizen = colony.getCitizenManager().getCivilian(id);
        return citizen != null && !citizen.isChild();
    }
}
