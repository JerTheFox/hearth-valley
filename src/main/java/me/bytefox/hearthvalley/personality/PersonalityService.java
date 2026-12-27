package me.bytefox.hearthvalley.personality;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.util.Tuple;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * Colonists' characters: picked once, mostly by MineColonies skills, sometimes after a parent, and kept with the world.
 * Server thread only.
 */
public final class PersonalityService {
    /** Probability that a child takes a parent's character. */
    static final double INHERIT_CHANCE = 0.3;

    private final Supplier<List<Archetype>> archetypes;
    private final Random random;
    private PersonalityData data = new PersonalityData();

    public PersonalityService(Supplier<List<Archetype>> archetypes, Random random, ModEvents events, Afterlife afterlife) {
        this.archetypes = archetypes;
        this.random = random;
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onForget(key -> data.removeIf(key));
        afterlife.onPark((from, to) -> data.move(from, to));
    }

    /** The world's characters, once the server has loaded it. */
    public void attach(PersonalityData data) {
        this.data = data;
    }

    /** The colonist's character, picked now if they have none yet; one removed from the file reads as ordinary. */
    public Archetype archetype(ICitizenData citizen) {
        String key = Citizens.key(citizen);
        String id = data.get(key);
        if (id == null) {
            id = ArchetypePicker.pick(archetypes.get(), skills(citizen), parentArchetypes(citizen), INHERIT_CHANCE, random).id();
            data.put(key, id);
        }
        String found = id;
        return archetypes.get().stream().filter(a -> a.id().equals(found)).findFirst().orElse(Archetype.ORDINARY);
    }

    /** Gives the colonist a character by hand: for tests and operators. */
    public void setArchetype(ICitizenData citizen, String id) {
        data.put(Citizens.key(citizen), id);
    }

    /** Characters of the colonist's parents who still live in the colony and have one. */
    private List<String> parentArchetypes(ICitizenData citizen) {
        Tuple<String, String> parents = citizen.getParents();
        List<String> result = new ArrayList<>();
        if (parents == null) {
            return result;
        }
        for (ICitizenData other : citizen.getColony().getCitizenManager().getCitizens()) {
            if (other.getName().equals(parents.getA()) || other.getName().equals(parents.getB())) {
                String id = data.get(Citizens.key(other));
                if (id != null) {
                    result.add(id);
                }
            }
        }
        return result;
    }

    static Map<String, Integer> skills(ICitizenData citizen) {
        Map<String, Integer> skills = new LinkedHashMap<>();
        for (Skill skill : Skill.values()) {
            skills.put(skill.name(), citizen.getCitizenSkillHandler().getLevel(skill));
        }
        return skills;
    }
}
