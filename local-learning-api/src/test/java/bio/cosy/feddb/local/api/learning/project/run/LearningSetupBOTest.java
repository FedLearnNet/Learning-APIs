package bio.cosy.feddb.local.api.learning.project.run;

import bio.cosy.feddb.core.api.app.CommunicationEngine;
import bio.cosy.feddb.core.execution.ExecutionMode;
import bio.cosy.feddb.core.execution.run.dto.FederatedRunConfigDTO;
import bio.cosy.feddb.core.execution.run.dto.StartRunDTO;
import bio.cosy.feddb.local.api.learning.project.LearningProjectAO;
import bio.cosy.feddb.local.api.learning.project.LearningProjectEntity;
import bio.cosy.feddb.local.api.workflow.WorkflowBO;
import bio.cosy.feddb.local.api.workflow.WorkflowEntity;
import bio.cosy.feddb.local.api.workflow.node.WorkflowNodeBO;
import bio.cosy.feddb.local.api.workflow.node.WorkflowNodeEntity;
import bio.cosy.feddb.local.execution.attempt.ExecutionAttemptEntity;
import bio.cosy.feddb.local.execution.federation.ExecutionFederationEntity;
import bio.cosy.feddb.local.execution.run.ExecutionRunEntity;
import bio.cosy.feddb.local.execution.step.ExecutionRunStepEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@code customizeStartup}: a clinic's step uses {@code FederatedRunEnricher.enrichWithFlower} instead of the FL-Net
 * relay enrichment when the step's federation config carries a Flower run
 * ({@link FederatedRunConfigDTO#getFlowerRunId()}).
 */
class LearningSetupBOTest {

    private LearningSetupBO setupBO() {
        LearningSetupBO bo = new LearningSetupBO();
        bo.workflowBO = mock(WorkflowBO.class);
        bo.workflowNodeBO = mock(WorkflowNodeBO.class);
        bo.projectAO = mock(LearningProjectAO.class);
        return bo;
    }

    // A step first in its run's execution order, reading no external database - the simplest case
    // that reaches the federation dispatch at the end of customizeStartup.
    private ExecutionRunStepEntity stepWithNoDatabase() {
        WorkflowEntity workflow = new WorkflowEntity();
        WorkflowNodeEntity node = new WorkflowNodeEntity();
        node.setWorkflow(workflow);

        ExecutionRunEntity run = new ExecutionRunEntity();
        run.setMode(ExecutionMode.FEDERATED);

        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.setWorkflowNode(node);
        step.setRun(run);
        run.setSteps(List.of(step));
        return step;
    }

    private void stubNoInputsNoTreSource(LearningSetupBO bo, ExecutionRunStepEntity step) {
        when(bo.workflowNodeBO.toDetailDto(step.getWorkflowNode()))
                .thenReturn(new bio.cosy.feddb.core.api.workflow.node.WorkflowNodeDetailDTO());
        when(bo.projectAO.findByRunId(step.getRun().getId())).thenReturn(new LearningProjectEntity());
    }

    @Test
    void aFlowerFederationConfigDispatchesToEnrichWithFlowerAsAClient() {
        LearningSetupBO bo = setupBO();
        ExecutionRunStepEntity step = stepWithNoDatabase();
        stubNoInputsNoTreSource(bo, step);
        FederatedRunConfigDTO config = new FederatedRunConfigDTO();
        config.setFlowerRunId("run-1");
        config.setFlowerRelayAddress("platform.example:9142");
        config.setSuperlinkAddress("0123456789ab:8100");
        config.setCaCertificate("controller-cert");
        ExecutionFederationEntity federation = new ExecutionFederationEntity();
        federation.setConfig(config);
        federation.setStartAggregator(true); // must be ignored - a clinic is never the Flower aggregator
        step.setFederation(federation);
        ExecutionAttemptEntity attempt = new ExecutionAttemptEntity();
        attempt.setStep(step);
        StartRunDTO start = new StartRunDTO();

        bo.customizeStartup(attempt, start);

        assertEquals(CommunicationEngine.FLOWER, start.getCommunicationEngine());
        assertEquals(1, start.getParticipants().size());
        assertEquals("CLIENT", start.getParticipants().get(0).getRole());
        // The app gets the controller's listener and certificate, nothing about the relay.
        assertEquals("0123456789ab:8100", start.getConfig().getSuperlinkAddress());
        assertEquals("controller-cert", start.getConfig().getCaCertificate());
        assertNull(start.getConfig().getFlowerRunId());
        assertNull(start.getConfig().getFlowerRelayAddress());
    }

    @Test
    void aFlowerRunNotOpenOnTheControllerCannotStart() {
        LearningSetupBO bo = setupBO();
        ExecutionRunStepEntity step = stepWithNoDatabase();
        stubNoInputsNoTreSource(bo, step);
        FederatedRunConfigDTO config = new FederatedRunConfigDTO();
        config.setFlowerRunId("run-1");
        ExecutionFederationEntity federation = new ExecutionFederationEntity();
        federation.setConfig(config);
        step.setFederation(federation);
        ExecutionAttemptEntity attempt = new ExecutionAttemptEntity();
        attempt.setStep(step);

        assertThrows(IllegalStateException.class,
                () -> bo.customizeStartup(attempt, new StartRunDTO()));
    }

    @Test
    void anFlNetFederationConfigStillDispatchesToTheRelayEnrichment() {
        LearningSetupBO bo = setupBO();
        ExecutionRunStepEntity step = stepWithNoDatabase();
        stubNoInputsNoTreSource(bo, step);
        FederatedRunConfigDTO config = new FederatedRunConfigDTO();
        config.setChannel("channel-1");
        config.setClientId("clinic-1");
        ExecutionFederationEntity federation = new ExecutionFederationEntity();
        federation.setConfig(config);
        federation.setStartAggregator(false);
        step.setFederation(federation);
        ExecutionAttemptEntity attempt = new ExecutionAttemptEntity();
        attempt.setStep(step);
        StartRunDTO start = new StartRunDTO();

        bo.customizeStartup(attempt, start);

        assertEquals(CommunicationEngine.FL_NET, start.getCommunicationEngine());
        assertEquals(1, start.getParticipants().size());
        assertEquals("CLIENT", start.getParticipants().get(0).getRole());
        assertEquals("clinic-1", start.getParticipants().get(0).getParticipantId());
    }

    @Test
    void noFederationAtAllLeavesCommunicationEngineAtItsDefault() {
        LearningSetupBO bo = setupBO();
        ExecutionRunStepEntity step = stepWithNoDatabase();
        stubNoInputsNoTreSource(bo, step);
        ExecutionAttemptEntity attempt = new ExecutionAttemptEntity();
        attempt.setStep(step);
        StartRunDTO start = new StartRunDTO();

        bo.customizeStartup(attempt, start);

        assertEquals(CommunicationEngine.FL_NET, start.getCommunicationEngine());
        assertNull(start.getParticipants());
    }
}
