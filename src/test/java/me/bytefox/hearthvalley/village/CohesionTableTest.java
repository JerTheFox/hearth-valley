package me.bytefox.hearthvalley.village;

import static org.junit.jupiter.api.Assertions.assertEquals;

import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.village.CohesionTable.Outcomes;
import org.junit.jupiter.api.Test;

/** The cohesion formula, as the balance has it: each part up to its weight, whatever the size of the colony. */
class CohesionTableTest {
    private static final CohesionTable TABLE = CohesionTable.parse(ContentLibrary.bundled(CohesionTable.FILE));

    private static long value(int grownUps, double fondness, int talks, int friends, int grudges) {
        return value(grownUps, fondness, talks, friends, grudges, Outcomes.NONE);
    }

    private static long value(int grownUps, double fondness, int talks, int friends, int grudges, Outcomes requests) {
        return Math.round(TABLE.points(grownUps, fondness, talks, friends, requests, grudges).value());
    }

    @Test
    void theBundledFileIsTheDefault() {
        assertEquals(CohesionTable.DEFAULT, TABLE);
    }

    @Test
    void aNewColonyStartsAt45WhateverItsSize() {
        for (int grownUps : new int[] {0, 1, 5, 25, 100, 150}) {
            assertEquals(45, value(grownUps, 0, 0, 0, 0), grownUps + " grown-ups");
        }
    }

    @Test
    void eachPartGrowsToItsWeightAndNoFurther() {
        assertEquals(55, value(25, 30, 0, 0, 0), "half way to close friends");
        assertEquals(65, value(25, 60, 0, 0, 0));
        assertEquals(65, value(25, 100, 0, 0, 0));
        assertEquals(50, value(25, 0, 28, 0, 0));
        assertEquals(55, value(25, 0, 56, 0, 0));
        assertEquals(55, value(25, 0, 140, 0, 0));
        assertEquals(55, value(24, 0, 0, 12, 0), "a pair of friends for every two grown-ups");
        assertEquals(55, value(24, 0, 0, 100, 0));
        assertEquals(100, value(25, 100, 56, 25, 0, new Outcomes(5, 0, 0, 5)));
    }

    @Test
    void aSmallColonyNeedsFewerTalks() {
        assertEquals(55, value(5, 0, 40, 0, 0), "eight for each of five");
        assertEquals(55, value(1, 0, 8, 0, 0));
        assertEquals(50, value(100, 0, 28, 0, 0), "never more than 56");
    }

    @Test
    void grudgesWeighFromAQuarterOfTheGrownUps() {
        assertEquals(30, value(100, 0, 0, 0, 25));
        assertEquals(30, value(100, 0, 0, 0, 100));
        assertEquals(33, value(100, 0, 0, 50, 40, new Outcomes(0, 15, 5, 20)), "the worst mayor of a colony that gets along with itself");
    }

    @Test
    void theBandsFollowTheSteps() {
        assertEquals("warm", TABLE.band(65));
        assertEquals("calm", TABLE.band(64));
        assertEquals("calm", TABLE.band(45));
        assertEquals("cool", TABLE.band(44));
        assertEquals("apart", TABLE.band(29));
    }

    @Test
    void aFileOfTheOldFormulaDoesntBendTheNewOne() {
        String old = """
                {"base": 20, "weights": {"mayor": 30, "mayorResearched": 40, "attention": 5, "friends": 10, "neglect": 50,
                "quarrels": 15, "lonely": 20, "grudges": 20}, "bands": {"warm": 70, "calm": 45, "cool": 30}}""";
        assertEquals(CohesionTable.DEFAULT, CohesionTable.parse(old));
        assertEquals(CohesionTable.DEFAULT, CohesionTable.parse("not json"));
    }

    @Test
    void aChangedNumberOfTheNewFormatCounts() {
        String own = ContentLibrary.bundled(CohesionTable.FILE).replace("\"base\": 45", "\"base\": 50");
        assertEquals(50, CohesionTable.parse(own).points(25, 0, 0, 0, Outcomes.NONE, 0).value(), 1e-9);
    }

    private static double requests(int done, int ignored, int failed, int all) {
        return TABLE.points(25, 0, 0, 0, new Outcomes(done, ignored, failed, all), 0).value() - 45;
    }

    @Test
    void requestsDoneAddFifteenAtHalfOfThem() {
        assertEquals(3, requests(1, 0, 0, 1), 1e-9, "counted as if there were ten");
        assertEquals(6, requests(2, 0, 0, 4), 1e-9);
        assertEquals(15, requests(5, 0, 0, 5), 1e-9);
        assertEquals(15, requests(10, 0, 0, 20), 1e-9);
        assertEquals(15, requests(20, 0, 0, 20), 1e-9);
        assertEquals(7.5, requests(5, 0, 0, 20), 1e-9);
    }

    @Test
    void requestsIgnoredTakeFiveOnlyPastHalfOfThem() {
        assertEquals(0, requests(0, 5, 0, 5), 1e-9);
        assertEquals(0, requests(0, 10, 0, 20), 1e-9);
        assertEquals(-2.5, requests(0, 15, 0, 20), 1e-9);
        assertEquals(-5, requests(0, 20, 0, 20), 1e-9);
    }

    @Test
    void requestsFailedTakeFiveAtAQuarterOfThem() {
        assertEquals(-2, requests(0, 0, 1, 1), 1e-9);
        assertEquals(-2.5, requests(0, 0, 5, 40), 1e-9);
        assertEquals(-5, requests(0, 0, 10, 40), 1e-9);
        assertEquals(-5, requests(0, 0, 40, 40), 1e-9);
    }

    /** The file as 0.5.0 laid it out, with numbers a server changed: requests were weighed by the piece then. */
    @Test
    void aFileOf050KeepsItsOwnNumbersAndTakesTheNewOnesForRequests() {
        String old = """
                {"format": 2, "base": 50,
                "fondness": {"weight": 25, "circle": 20, "full": 60},
                "talks": {"weight": 10, "days": 28, "aDay": 5, "aWeekWithOne": 2, "goal": 56, "goalPerGrownUp": 8},
                "friends": {"weight": 10, "grownUpsPerPair": 2}, "requests": {"weight": 8, "most": 3},
                "grudges": {"weight": 15, "from": -20, "share": 0.25}, "troubles": {"weight": 10, "share": 0.25},
                "bands": {"warm": 65, "calm": 45, "cool": 30}}""";
        CohesionTable table = CohesionTable.parse(old);
        assertEquals(50, table.base());
        assertEquals(25, table.fondness().weight());
        assertEquals(CohesionTable.DEFAULT.requests(), table.requests());
    }
}
