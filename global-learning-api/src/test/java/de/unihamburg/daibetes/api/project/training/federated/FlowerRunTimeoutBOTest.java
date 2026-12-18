package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.api.project.ProjectStatus;
import bio.cosy.feddb.core.execution.event.ExecutionEventPublisher;
import bio.cosy.feddb.core.execution.failure.ExecutionFailure;
import bio.cosy.feddb.core.execution.failure.FailureCategory;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import de.unihamburg.daibetes.config.FLNetConfig;
import de.unihamburg.daibetes.execution.experiment.ExecutionExperimentAO;
import de.unihamburg.daibetes.execution.experiment.ExecutionExperimentEntity;
import de.unihamburg.daibetes.execution.run.ExecutionRunAO;
import de.unihamburg.daibetes.execution.run.ExecutionRunEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepAO;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A training with a Flower step that runs longer than the configured maximum fails instead of blocking the others. */
class FlowerRunTimeoutBOTest {

    private static final long RUN_ID = 4L;
    private static final long EXPERIMENT_ID = 7L;

    private final FlowerRunTimeoutBO bo = new FlowerRunTimeoutBO();
    private final ExecutionExperimentEntity experiment = new ExecutionExperimentEntity();
    private final ExecutionRunEntity run = new ExecutionRunEntity();

    FlowerRunTimeoutBOTest() {
        bo.config = mock(FLNetConfig.class, RETURNS_DEEP_STUBS);
        bo.stepAO = mock(ExecutionRunStepAO.class);
        bo.runAO = mock(ExecutionRunAO.class);
        bo.experimentAO = mock(ExecutionExperimentAO.class);
        bo.cleanupBO = mock(FederatedTrainingCleanupBO.class);
        bo.events = mock(ExecutionEventPublisher.class);
        when(bo.config.federatedLearning().flower().maxRunDuration()).thenReturn(Duration.ofDays(7));
        when(bo.runAO.findExperimentIdOptional(RUN_ID)).thenReturn(Optional.of(EXPERIMENT_ID));
        when(bo.experimentAO.findByIdOptional(EXPERIMENT_ID, LockModeType.PESSIMISTIC_WRITE)).thenReturn(Optional.of(experiment));
        when(bo.runAO.findById(RUN_ID)).thenReturn(run);
        experiment.setStatus(ProjectStatus.RUNNING);
        run.begin(RunStatusTypes.RUNNING);
    }

    @Test
    void anOverdueTrainingIsStoppedAsFailed() {
        when(bo.stepAO.listOpenFlowerRunIdsStartedBefore(any())).thenReturn(List.of(RUN_ID));
        Instant before = Instant.now();

        bo.stopOverdueTrainings();

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(bo.stepAO).listOpenFlowerRunIdsStartedBefore(cutoff.capture());
        assertFalse(cutoff.getValue().isBefore(before.minus(Duration.ofDays(7))));
        assertFalse(cutoff.getValue().isAfter(Instant.now().minus(Duration.ofDays(7))));
        ArgumentCaptor<ExecutionFailure> failure = ArgumentCaptor.forClass(ExecutionFailure.class);
        verify(bo.cleanupBO).stopTraining(eq(experiment), eq(run), eq(ProjectStatus.ERROR), failure.capture());
        assertEquals(FailureCategory.INFRASTRUCTURE, failure.getValue().getCategory());
        assertEquals("The training took longer than the maximum of 7 days for a training with a Flower tool",
                failure.getValue().getMessage());
    }

    @Test
    void theMaximumIsNamedInHoursOrMinutesWhenItIsNoWholeDay() {
        bo.stopOverdueTransactional(RUN_ID, Duration.ofMinutes(90));

        ArgumentCaptor<ExecutionFailure> failure = ArgumentCaptor.forClass(ExecutionFailure.class);
        verify(bo.cleanupBO).stopTraining(eq(experiment), eq(run), eq(ProjectStatus.ERROR), failure.capture());
        assertEquals("The training took longer than the maximum of 90 minutes for a training with a Flower tool",
                failure.getValue().getMessage());
    }

    @Test
    void aTrainingThatEndedMeanwhileIsLeftAlone() {
        run.end(RunStatusTypes.FINISHED, null);

        bo.stopOverdueTransactional(RUN_ID, Duration.ofDays(7));

        verify(bo.cleanupBO, never()).stopTraining(any(), any(), any(), any());
    }

    @Test
    void aTrainingThatIsNotRunningIsLeftAlone() {
        experiment.setStatus(ProjectStatus.STOPPED);

        bo.stopOverdueTransactional(RUN_ID, Duration.ofHours(2));

        verify(bo.cleanupBO, never()).stopTraining(any(), any(), any(), any());
    }

    @Test
    void oneFailingStopDoesNotKeepTheOthersRunning() {
        when(bo.stepAO.listOpenFlowerRunIdsStartedBefore(any())).thenReturn(List.of(99L, RUN_ID));
        when(bo.runAO.findExperimentIdOptional(99L)).thenThrow(new IllegalStateException("broken"));

        bo.stopOverdueTrainings();

        verify(bo.cleanupBO).stopTraining(eq(experiment), eq(run), eq(ProjectStatus.ERROR), any());
    }
}
