package me.bytefox.hearthvalley.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** What is kept of a day's holiday. */
class FestivalTest {
    /** The dead one's place is taken, then they come back: the same person all along. */
    @Test
    void whatAHolidayKeepsFollowsAColonistThroughTheGrave() {
        Festival festival = new Festival(43);
        String home = "1@minecraft/overworld:";
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("neighbor", home + "5");
        festival.own("harvest", 1, tag);
        festival.move(home + "5", home + "-1");
        festival.move(home + "-1", home + "9");
        assertEquals(home + "9", festival.own("harvest", 1, (version, data) -> data.getString("neighbor")).orElseThrow());
    }
}
