package me.bytefox.hearthvalley.needs.kinds;

import java.util.List;

import me.bytefox.hearthvalley.needs.Detector;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;
import me.bytefox.hearthvalley.needs.facts.ColonyFacts;

/** A colonist is sick and nobody can treat them: no hospital stands, or nobody works in it. The sick say it. */
public final class SickNoHealer implements Detector {
    private static final String HOSPITAL = "minecolonies:hospital";

    @Override
    public List<Need> detect(NeedInput input) {
        boolean healer = input.facts().huts(HOSPITAL).stream().anyMatch(hut -> hut.built() && !hut.workers().isEmpty());
        if (healer) {
            return List.of();
        }
        return input.facts().citizens().stream().filter(ColonyFacts.Citizen::sick)
                .map(sick -> Need.own(NeedKind.SICK_NO_HEALER, sick.id()).at(input.built(HOSPITAL)))
                .toList();
    }
}
