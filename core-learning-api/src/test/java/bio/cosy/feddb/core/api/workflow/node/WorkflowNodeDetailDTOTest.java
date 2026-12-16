package bio.cosy.feddb.core.api.workflow.node;

import bio.cosy.feddb.core.api.app.CommunicationEngine;
import bio.cosy.feddb.core.api.app.FederatedAppDetailDTO;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowNodeDetailDTOTest {

    @Test
    void aToolPublishedWithoutInternetAccessDoesNotGetIt() {
        WorkflowNodeDetailDTO node = new WorkflowNodeDetailDTO();
        node.setAppDetail(new FederatedAppDetailDTO());

        assertFalse(node.needsInternetAccess());
    }

    @Test
    void aFlowerNodeNeedsInternetAccessToReachTheSuperLink() {
        WorkflowNodeDetailDTO node = new WorkflowNodeDetailDTO();
        node.setCommunicationEngine(CommunicationEngine.FLOWER);

        assertTrue(node.needsInternetAccess());
    }

    @Test
    void aFlowerAppNeedsInternetAccessEvenWhenTheNodeIsNotTagged() {
        FederatedAppDetailDTO app = new FederatedAppDetailDTO();
        app.setCommunicationEngine(CommunicationEngine.FLOWER);
        WorkflowNodeDetailDTO node = new WorkflowNodeDetailDTO();
        node.setAppDetail(app);

        assertTrue(node.needsInternetAccess());
    }
}
