package bio.cosy.feddb.core.execution.orchestrator;

import bio.cosy.feddb.core.execution.run.dto.UpdateRunDTO;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import bio.cosy.feddb.core.services.orch.dto.ContainerRunDTO;
import bio.cosy.feddb.core.services.orch.dto.ContainerRunStatus;
import bio.cosy.feddb.local.api.orch.OrchRunCleanupBO;
import bio.cosy.feddb.local.api.pipeline.PipelineAO;
import bio.cosy.feddb.local.execution.attempt.ExecutionAttemptAO;
import bio.cosy.feddb.local.execution.attempt.ExecutionAttemptLifecycle;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A federated training's attempt whose container stopped without reporting its end fails, so the training ends. */
class OrchRunCleanupFederatedTest {

    private static final long ATTEMPT_ID = 3L;
    private static final String CONTAINER_ID = "container-1";

    private final OrchRunCleanupBO bo = new OrchRunCleanupBO();
    // The orch-api gateway is package-private in the base class.
    private final BaseOrchRunCleanupBO<?, ?, ?> base = bo;

    OrchRunCleanupFederatedTest() {
        base.orchestrator = mock(OrchestratorGateway.class);
        bo.attemptAO = mock(ExecutionAttemptAO.class);
        bo.pipelineAO = mock(PipelineAO.class);
        bo.lifecycle = mock(ExecutionAttemptLifecycle.class);
        when(bo.attemptAO.findContainersOfOpenFederatedTrainingAttempts()).thenReturn(Map.of(ATTEMPT_ID, CONTAINER_ID));
    }

    private void containerIs(ContainerRunStatus status, Integer exitCode) {
        ContainerRunDTO run = new ContainerRunDTO();
        run.setStatus(status);
        run.setExitCode(exitCode);
        when(base.orchestrator.findRunOfContainer(CONTAINER_ID)).thenReturn(Optional.of(run));
    }

    @Test
    void anAttemptWhoseContainerExitedFails() {
        containerIs(ContainerRunStatus.FAILED, 1);

        bo.cleanupClosedRuns();

        ArgumentCaptor<UpdateRunDTO> update = ArgumentCaptor.forClass(UpdateRunDTO.class);
        verify(bo.lifecycle).updateTransactional(eq(ATTEMPT_ID), update.capture());
        assertEquals(RunStatusTypes.ERROR, update.getValue().getStatus());
        assertEquals("The tool's container stopped with exit code 1 before the tool reported its end",
                update.getValue().getError());
    }

    @Test
    void anAttemptWhoseContainerRunsIsLeftAlone() {
        containerIs(ContainerRunStatus.STARTED, null);

        bo.cleanupClosedRuns();

        verify(bo.lifecycle, never()).updateTransactional(anyLong(), any());
    }

    @Test
    void anAttemptWhoseContainerOrchApiDoesNotKnowIsLeftAlone() {
        when(base.orchestrator.findRunOfContainer(CONTAINER_ID)).thenReturn(Optional.empty());

        bo.cleanupClosedRuns();

        verify(bo.lifecycle, never()).updateTransactional(anyLong(), any());
    }
}
