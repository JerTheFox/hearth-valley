package me.bytefox.hearthvalley.bonus;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.entity.citizen.citizenhandlers.ICitizenSkillHandler;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.entity.citizen.citizenhandlers.CitizenSkillHandler;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Colonists learn faster from the work they do, not from what they learned meanwhile at another. */
class ExperienceTest {
    private final ColonyLife life = new ColonyLife(null, null, null, () -> ColonyLife.Settings.DEFAULT);
    private final ICitizenData darcy = mock(ICitizenData.class, RETURNS_DEEP_STUBS);
    private final ICitizenSkillHandler skills = mock(ICitizenSkillHandler.class);

    @BeforeEach
    void setUp() {
        when(darcy.getId()).thenReturn(1);
        when(darcy.getName()).thenReturn("Darcy Abbott");
        when(darcy.getColony().getID()).thenReturn(1);
        when(darcy.getColony().getDimension()).thenReturn(Level.OVERWORLD);
        doReturn(skills).when(darcy).getCitizenSkillHandler();
        job(Skill.Strength);
        learned(100);
    }

    private void job(Skill main) {
        WorkerBuildingModule module = mock(WorkerBuildingModule.class);
        when(module.getPrimarySkill()).thenReturn(main);
        IJob<?> job = mock(IJob.class);
        doReturn(module).when(job).getWorkModule();
        doReturn(job).when(darcy).getJob();
    }

    private void learned(double strength) {
        CitizenSkillHandler.SkillData work = mock(CitizenSkillHandler.SkillData.class);
        CitizenSkillHandler.SkillData other = mock(CitizenSkillHandler.SkillData.class);
        when(work.getExperience()).thenReturn(strength);
        when(skills.getSkills()).thenReturn(Map.of(Skill.Strength, work, Skill.Focus, other));
    }

    @Test
    void aShareOfWhatTheyLearnedAtWork() {
        life.experience(darcy, 0.5);
        learned(140);
        life.experience(darcy, 0.5);
        verify(skills, times(1)).addXpToSkill(eq(Skill.Strength), eq(20.0), any());
    }

    @Test
    void inAColonyThatFellApartAShareOfItIsLost() {
        life.experience(darcy, -0.05);
        learned(140);
        life.experience(darcy, -0.05);
        verify(skills, times(1)).addXpToSkill(eq(Skill.Strength), eq(-2.0), any());
    }

    @Test
    void nothingForWhatTheyLearnedAtOtherWorkOrNone() {
        life.experience(darcy, 0.5);
        job(Skill.Focus);
        life.experience(darcy, 0.5);
        learned(140);
        job(Skill.Strength);
        life.experience(darcy, 0.5);
        doReturn(null).when(darcy).getJob();
        life.experience(darcy, 0.5);
        learned(180);
        job(Skill.Strength);
        life.experience(darcy, 0.5);
        verify(skills, never()).addXpToSkill(any(), anyDouble(), any());
    }

    @Test
    void nothingForAnotherWithTheSameNumber() {
        life.experience(darcy, 0.5);
        when(darcy.getName()).thenReturn("Rowan Hale");
        learned(140);
        life.experience(darcy, 0.5);
        verify(skills, never()).addXpToSkill(any(), anyDouble(), any());
    }
}
