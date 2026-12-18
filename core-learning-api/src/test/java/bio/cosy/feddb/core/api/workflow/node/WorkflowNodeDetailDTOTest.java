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

    /** A Flower tool reaches the SuperLink through its controller and the relay, not over the internet. */
    @Test
    void aFlowerToolGetsNoInternetAccessOfItsOwn() {
        FederatedAppDetailDTO app = new FederatedAppDetailDTO();
        app.setCommunicationEngine(CommunicationEngine.FLOWER);
        WorkflowNodeDetailDTO node = new WorkflowNodeDetailDTO();
        node.setCommunicationEngine(CommunicationEngine.FLOWER);
        node.setAppDetail(app);

        assertFalse(node.needsInternetAccess());
    }

    /** The node of a Flower app is a Flower node even when the node itself does not carry the engine. */
    @Test
    void aNodeUsesFlowerWhenItsAppDoes() {
        FederatedAppDetailDTO app = new FederatedAppDetailDTO();
        app.setCommunicationEngine(CommunicationEngine.FLOWER);
        WorkflowNodeDetailDTO node = new WorkflowNodeDetailDTO();
        node.setAppDetail(app);

        assertTrue(node.usesFlower());
    }

    @Test
    void anFlNetNodeDoesNotUseFlower() {
        WorkflowNodeDetailDTO node = new WorkflowNodeDetailDTO();
        node.setAppDetail(new FederatedAppDetailDTO());

        assertFalse(node.usesFlower());
    }
}
