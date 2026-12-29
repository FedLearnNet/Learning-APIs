package bio.cosy.feddb.local.api.learning.project.run.federated;

import bio.cosy.feddb.core.execution.run.dto.FederatedRunConfigDTO;
import bio.cosy.feddb.local.execution.federation.ExecutionFederationEntity;
import bio.cosy.feddb.local.services.controller.LocalControllerFlowerService;
import bio.cosy.feddb.local.services.controller.LocalControllerLearningService;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The controller's listener of a Flower run closes with the step, like an FL-Net controller run. */
class FederatedLearningCleanupBOFlowerTest {

    private final FederatedLearningCleanupBO bo = new FederatedLearningCleanupBO();

    FederatedLearningCleanupBOFlowerTest() {
        bo.controllerService = mock(LocalControllerLearningService.class);
        bo.controllerFlowerService = mock(LocalControllerFlowerService.class);
    }

    private static ExecutionFederationEntity flowerFederation() {
        FederatedRunConfigDTO config = new FederatedRunConfigDTO();
        config.getFlower().setRunId("run-1");
        ExecutionFederationEntity federation = new ExecutionFederationEntity();
        federation.setConfig(config);
        return federation;
    }

    @Test
    void stoppingAFlowerStepClosesItsRunOnTheController() {
        ExecutionFederationEntity federation = flowerFederation();
        when(bo.controllerFlowerService.close("run-1")).thenReturn(Response.noContent().build());

        bo.stopController(federation);

        assertTrue(federation.getRelayStopped());
        verifyNoInteractions(bo.controllerService);
    }

    @Test
    void aClosedFlowerRunIsNotClosedAgain() {
        ExecutionFederationEntity federation = flowerFederation();
        federation.setRelayStopped(true);

        bo.stopController(federation);

        verify(bo.controllerFlowerService, never()).close(any());
    }

    @Test
    void anUnreachableControllerLeavesTheRunOpenWithoutThrowing() {
        ExecutionFederationEntity federation = flowerFederation();
        when(bo.controllerFlowerService.close("run-1")).thenThrow(new IllegalStateException("controller down"));

        assertDoesNotThrow(() -> bo.stopController(federation));

        assertNotEquals(Boolean.TRUE, federation.getRelayStopped());
    }
}
