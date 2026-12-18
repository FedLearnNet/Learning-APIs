package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.api.app.CommunicationEngine;
import bio.cosy.feddb.core.api.workflow.WorkflowDTO;
import bio.cosy.feddb.core.api.workflow.node.WorkflowNodeDetailDTO;
import jakarta.ws.rs.BadRequestException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A Flower tool needs the platform's SuperLink. */
class FederatedTrainingSetupBOFlowerTest {

    private FederatedTrainingSetupBO setupBO() {
        return new FederatedTrainingSetupBO();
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
