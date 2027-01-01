package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import me.bytefox.hearthvalley.bonus.Effect;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HolidayPictureTest {
    private static final List<String> HOLIDAYS = List.of("founding", "flowers", "fair", "tournament", "harvest", "remembrance", "gift_exchange");

    @Test
    void eachHolidayHasAPictureOfItsOwn() {
        Set<ResourceLocation> pictures = new HashSet<>();
        for (String holiday : HOLIDAYS) {
            pictures.add(drawn(BookStyle.holiday(holiday)));
        }
        assertEquals(HOLIDAYS.size(), pictures.size());
        assertEquals(false, pictures.contains(CalendarTab.HOLIDAY));
    }

    /** A server's calendar.json may name days of its own: they keep the garland, not Minecraft's purple square. */
    @Test
    void aDayWithoutOneKeepsTheGarland() {
        assertEquals(CalendarTab.HOLIDAY, drawn(BookStyle.holiday("picnic")));
    }

    @Test
    void newsOfAHolidayHaveItsPicture() {
        assertEquals(BookStyle.holiday("fair"), VillageTab.newsPicture("holiday.fair.master"));
        assertEquals(BookStyle.holiday("gift_exchange"), VillageTab.newsPicture("holiday.gift_exchange"));
        assertEquals(CalendarTab.HOLIDAY, VillageTab.newsPicture("holiday.picnic"));
    }

    @ParameterizedTest
    @CsvSource({"death, grief", "birth, birth", "birth.many, birth", "newcomer, newcomer", "newcomer.many, newcomer", "building_built, built",
            "building_built.many, built", "building_upgraded, built", "building_upgraded.many, built", "raid, raid", "raid.many, raid", "raid_over, raid"})
    void newsOfTheColonyHaveTheirPictures(String kind, String picture) {
        assertEquals(BookStyle.picture("village_" + picture), drawn(VillageTab.newsPicture(kind)));
    }

    @Test
    void theVillagesBonusesArePicturesWithNumbers() {
        List<BonusRow.Part> parts = BonusRow.parts(new Effect(0.07, 0.15, 0.1));
        assertEquals(List.of("+7%", "+15%", "+10%"), parts.stream().map(BonusRow.Part::share).toList());
        parts.forEach(part -> drawn(part.picture()));
        List<BonusRow.Part> slower = BonusRow.parts(new Effect(-0.03, -0.05, 0));
        assertEquals(List.of("-3%", "-5%"), slower.stream().map(BonusRow.Part::share).toList());
        slower.forEach(part -> assertEquals(BookStyle.URGENT, part.color()));
        assertEquals(BookStyle.BONUS, parts.getFirst().color());
        assertEquals(List.of("+5%"), BonusRow.parts(new Effect(0, 0.05, 0)).stream().map(BonusRow.Part::share).toList());
    }

    private static ResourceLocation drawn(ResourceLocation picture) {
        assertNotNull(HolidayPictureTest.class.getResource("/assets/" + picture.getNamespace() + "/" + picture.getPath()), picture.toString());
        return picture;
    }
}
