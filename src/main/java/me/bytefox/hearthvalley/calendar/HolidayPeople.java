package me.bytefox.hearthvalley.calendar;

import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.Skill;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Citizens;

/** What more than one holiday asks about the colonists. */
final class HolidayPeople {
    /** From this rapport, either way, two colonists know each other, as everywhere in the mod. */
    static final int ACQUAINTED = 10;
    /** How two colonists get along, see {@link #along}. */
    static final String QUARREL = "quarrel";
    static final String STRANGER = "stranger";
    static final String WARM = "warm";
    static final String FRIENDS = "friends";

    private HolidayPeople() {
    }

    /** The colonist's name by their key, for a reply to a command. */
    static String name(IColony colony, String key) {
        ICitizenData citizen = Citizens.of(colony, key);
        return citizen == null ? "somebody who is gone" : citizen.getName();
    }

    /** All their names in a row. */
    static String names(Stream<ICitizenData> citizens) {
        String names = citizens.map(ICitizenData::getName).collect(Collectors.joining(", "));
        return names.isEmpty() ? "nobody" : names;
    }

    /** How two with this rapport get along. */
    static String along(int rapport) {
        return rapport <= -ACQUAINTED ? QUARREL : rapport < ACQUAINTED ? STRANGER : rapport < Drift.FRIENDS ? WARM : FRIENDS;
    }

    /** Those in the colony the colonist has at least this rapport with, the best first. */
    static Stream<ICitizenData> closest(ColonistBonds bonds, ICitizenData citizen, int least) {
        return bonds.relationsOf(citizen).entrySet().stream().filter(one -> one.getValue() >= least)
                .sorted(Map.Entry.<Integer, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .map(one -> citizen.getColony().getCitizenManager().getCivilian(one.getKey())).filter(Objects::nonNull);
    }

    /** The level of the main skill of the colonist's job, 0 without one. */
    static int skill(ICitizenData citizen) {
        Skill skill = ColonyLife.mainSkill(citizen);
        return skill == null ? 0 : citizen.getCitizenSkillHandler().getLevel(skill);
    }

    /** The colonist on the holiday's page, with a note for its {@link HolidayWords#note}. */
    static MayorBook.Somebody somebody(ICitizenData citizen, String note) {
        return new MayorBook.Somebody(citizen.getId(), citizen.getName(), note);
    }
}
