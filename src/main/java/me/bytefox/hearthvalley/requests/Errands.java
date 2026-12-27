package me.bytefox.hearthvalley.requests;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** The kinds of requests there are, by id. */
public final class Errands {
    private final Map<String, Errand> all = new LinkedHashMap<>();

    public void add(Errand errand) {
        all.put(errand.id(), errand);
    }

    /** Null for one of another version of the mod. */
    public Errand get(String id) {
        return all.get(id);
    }

    Optional<Errand> of(RequestKind kind) {
        return all.values().stream().filter(errand -> errand.kind().filter(kind::equals).isPresent()).findFirst();
    }

    public Collection<String> ids() {
        return all.keySet();
    }
}
