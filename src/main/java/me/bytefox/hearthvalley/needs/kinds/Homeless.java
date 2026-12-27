package me.bytefox.hearthvalley.needs.kinds;

import java.util.Comparator;
import java.util.List;

import me.bytefox.hearthvalley.needs.Detector;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;
import me.bytefox.hearthvalley.needs.facts.ColonyFacts;

/** Colonists with no home: each says it themselves. */
public final class Homeless implements Detector {
    @Override
    public List<Need> detect(NeedInput input) {
        return input.facts().citizens().stream().filter(citizen -> !citizen.home())
                .sorted(Comparator.comparingInt(ColonyFacts.Citizen::id)).map(citizen -> Need.own(NeedKind.HOMELESS, citizen.id())).toList();
    }
}
