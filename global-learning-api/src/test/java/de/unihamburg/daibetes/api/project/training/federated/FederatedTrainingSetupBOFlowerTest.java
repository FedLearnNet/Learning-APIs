package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.api.app.CommunicationEngine;
import bio.cosy.feddb.core.api.workflow.WorkflowDTO;
import bio.cosy.feddb.core.api.workflow.node.WorkflowNodeDetailDTO;
import de.unihamburg.daibetes.api.app.FederatedAppEntity;
import de.unihamburg.daibetes.api.app.version.FederatedAppVersionEntity;
import de.unihamburg.daibetes.api.workflow.node.WorkflowNodeEntity;
import de.unihamburg.daibetes.execution.run.ExecutionRunEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepAO;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepEntity;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The platform publishes one SuperLink port, so only one training with a Flower step can run at a time.
 */
class FederatedTrainingSetupBOFlowerTest {

    private static final long RUN_ID = 7L;

    private final ExecutionRunStepAO stepAO = mock(ExecutionRunStepAO.class);

    private FederatedTrainingSetupBO setupBO() {
        FederatedTrainingSetupBO bo = new FederatedTrainingSetupBO();
        bo.stepAO = stepAO;
        return bo;
    }

    private static ExecutionRunEntity runWithStep(CommunicationEngine engine) {
        FederatedAppEntity app = new FederatedAppEntity();
        app.setCommunicationEngine(engine);
        FederatedAppVersionEntity version = new FederatedAppVersionEntity();
        version.setFederatedApp(app);
        WorkflowNodeEntity node = new WorkflowNodeEntity();
        node.setFederatedAppVersion(version);
        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.setWorkflowNode(node);
        ExecutionRunEntity run = new ExecutionRunEntity();
        run.setId(RUN_ID);
        run.getSteps().add(step);
        step.setRun(run);
        return run;
    }

    @Test
    void aFlowerTrainingIsRefusedWhileAnotherOneRuns() {
        when(stepAO.listOtherOpenFlowerRunIds(RUN_ID)).thenReturn(List.of(3L));

        ClientErrorException e = assertThrows(ClientErrorException.class,
                () -> setupBO().checkNoOtherFlowerTraining(runWithStep(CommunicationEngine.FLOWER)));

        assertEquals(409, e.getResponse().getStatus());
        assertTrue(e.getMessage().contains("training 3"), e.getMessage());
    }

    @Test
    void aFlowerTrainingStartsWhenNoOtherOneRuns() {
        when(stepAO.listOtherOpenFlowerRunIds(RUN_ID)).thenReturn(List.of());

        assertDoesNotThrow(() -> setupBO().checkNoOtherFlowerTraining(runWithStep(CommunicationEngine.FLOWER)));
    }

    @Test
    void anFlNetTrainingIsNeverHeldBackByAFlowerOne() {
        assertDoesNotThrow(() -> setupBO().checkNoOtherFlowerTraining(runWithStep(CommunicationEngine.FL_NET)));

        verify(stepAO, never()).listOtherOpenFlowerRunIds(any());
    }

    @Test
    void aFlowerToolCannotRunInATre() {
        WorkflowNodeDetailDTO node = new WorkflowNodeDetailDTO();
        node.setNodeId("flower-node");
        node.setCommunicationEngine(CommunicationEngine.FLOWER);
        node.setSupportsFederatedLearning(false);
        WorkflowDTO workflow = new WorkflowDTO();
        workflow.setNodes(List.of(node));

        BadRequestException e = assertThrows(BadRequestException.class,
                () -> setupBO().checkTreWorkflow(workflow, null));

        assertTrue(e.getMessage().contains("flower-node"), e.getMessage());
    }
}
