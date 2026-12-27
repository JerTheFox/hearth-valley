package me.bytefox.hearthvalley.needs.facts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.common.collect.ImmutableList;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.modules.IAssignsJob;
import com.minecolonies.api.colony.buildings.modules.IBuildingModule;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What is read of a colony, from stand-ins of MineColonies' own classes. */
class MineColoniesFactsTest {
    private static final BlockPos BAKERY = new BlockPos(3, 64, 5);
    private static final UUID REQUEST = new UUID(1, 2);

    private final IColony colony = mock(IColony.class, RETURNS_DEEP_STUBS);
    private final ICitizenData baker = citizen(1, "Darcy Abbott");
    private final ICitizenData child = citizen(2, "Ann Lowe");
    private final AbstractBuilding bakery = mock(AbstractBuilding.class, RETURNS_DEEP_STUBS);

    private static ICitizenData citizen(int id, String name) {
        ICitizenData citizen = mock(ICitizenData.class, RETURNS_DEEP_STUBS);
        when(citizen.getId()).thenReturn(id);
        when(citizen.getName()).thenReturn(name);
        return citizen;
    }

    @BeforeEach
    void setUp() {
        IRequest<?> request = mock(IRequest.class, RETURNS_DEEP_STUBS);
        IToken<?> token = mock(IToken.class);
        doReturn(REQUEST).when(token).getIdentifier();
        doReturn(token).when(request).getId();
        doReturn(List.of()).when(request).getDisplayStacks();
        doReturn(ImmutableList.of(request)).when(bakery).getOpenRequests(1);
        when(bakery.getPosition()).thenReturn(BAKERY);
        when(bakery.getBuildingLevel()).thenReturn(2);
        when(bakery.getBuildingType().getRegistryName()).thenReturn(ResourceLocation.parse("minecolonies:bakery"));
        when(bakery.getBuildingType().getTranslationKey()).thenReturn("com.minecolonies.building.bakery");
        IBuildingModule jobs = mock(IBuildingModule.class, withSettings().extraInterfaces(IAssignsJob.class));
        when(((IAssignsJob) jobs).getAssignedCitizen()).thenReturn(List.of(baker));
        doReturn(List.of(jobs)).when(bakery).getModules();

        when(baker.getWorkBuilding()).thenReturn(bakery);
        when(baker.getJob().getJobRegistryEntry().getTranslationKey()).thenReturn("com.minecolonies.job.baker");
        when(baker.getCitizenDiseaseHandler().isSick()).thenReturn(true);
        when(child.isChild()).thenReturn(true);
        when(child.getJob()).thenReturn(null);
        when(child.getWorkBuilding()).thenReturn(null);
        when(child.getHomeBuilding()).thenReturn(null);

        when(colony.getCitizenManager().getCitizens()).thenReturn(List.of(baker, child));
        var buildings = colony.getServerBuildingManager();
        doReturn(Map.of(BAKERY, bakery)).when(buildings).getBuildings();
    }

    @Test
    void aWorkersJobHealthPlaceAndRequestsAreRead() {
        ColonyFacts.Citizen read = MineColoniesFacts.read(colony).citizens().get(0);
        assertEquals("com.minecolonies.job.baker", read.job());
        assertTrue(read.home());
        assertTrue(read.sick());
        assertEquals(new ColonyFacts.Pos(3, 64, 5), read.work());
        assertEquals(List.of(REQUEST.toString()), read.requests());
        assertEquals("", read.item(REQUEST.toString()), "it shows no item");
    }

    @Test
    void aHomelessChildHasNoJobPlaceOrRequests() {
        ColonyFacts.Citizen read = MineColoniesFacts.read(colony).citizens().get(1);
        assertTrue(read.child());
        assertFalse(read.home());
        assertEquals("", read.job());
        assertNull(read.work());
        assertEquals(List.of(), read.requests());
    }

    @Test
    void aBuildingIsReadWithItsWorkers() {
        assertEquals(List.of(new ColonyFacts.Hut(new ColonyFacts.Pos(3, 64, 5), "minecolonies:bakery",
                "com.minecolonies.building.bakery", 2, List.of(1))), MineColoniesFacts.read(colony).huts());
    }

    @Test
    void someoneWhoCantBeReadIsLeftOut() {
        when(baker.getCitizenDiseaseHandler()).thenThrow(new IllegalStateException("another version"));
        assertEquals(List.of("Ann Lowe"), MineColoniesFacts.read(colony).citizens().stream().map(ColonyFacts.Citizen::name).toList());
    }

    /** The parts of a building aren't in MineColonies' API: without them there still is a bakery. */
    @Test
    void aBuildingThatCannotTellItsWorkersIsStillThere() {
        when(colony.getServerBuildingManager().getBuildings()).thenReturn(java.util.Map.of(BAKERY, bakery));
        when(bakery.getModules()).thenThrow(new NoSuchMethodError("getModules"));
        List<ColonyFacts.Hut> huts = MineColoniesFacts.read(colony).huts();
        assertEquals(1, huts.size());
        assertEquals(List.of(), huts.getFirst().workers());
    }
}
