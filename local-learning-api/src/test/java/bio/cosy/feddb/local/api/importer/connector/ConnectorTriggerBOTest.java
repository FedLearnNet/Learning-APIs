package bio.cosy.feddb.local.api.importer.connector;

import bio.cosy.feddb.local.api.importer.run.ConnectorRunBO;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A connector chained to a finished one is started after the upstream run has already been
 * persisted as FINISHED. A refusal of one chained start must neither turn that run into ERROR nor
 * stop the other chained connectors.
 */
class ConnectorTriggerBOTest {

    private static final long FINISHED_CONNECTOR_ID = 1L;

    @Test
    void aRefusedChainedConnectorDoesNotStopTheOthers() {
        ConnectorAO connectorAO = mock(ConnectorAO.class);
        ConnectorRunBO connectorRunBO = mock(ConnectorRunBO.class);
        ConnectorTriggerBO triggerBO = new ConnectorTriggerBO();
        triggerBO.connectorAO = connectorAO;
        triggerBO.connectorRunBO = connectorRunBO;

        when(connectorAO.findByTriggerSourceConnectorId(FINISHED_CONNECTOR_ID))
                .thenReturn(List.of(chainedConnector(2L), chainedConnector(3L)));
        when(connectorRunBO.startRun(2L, false, false, null))
                .thenThrow(new WebApplicationException(ConnectorRunBO.MISSING_SOURCE_FILE_MESSAGE, Response.Status.CONFLICT));

        assertDoesNotThrow(() -> triggerBO.onConnectorSuccess(FINISHED_CONNECTOR_ID));

        verify(connectorRunBO).startRun(2L, false, false, null);
        verify(connectorRunBO).startRun(3L, false, false, null);
    }

    private static ConnectorEntity chainedConnector(long id) {
        ConnectorEntity entity = new ConnectorEntity();
        entity.setId(id);
        entity.setTriggerType(ConnectorTriggerTypeEnum.ON_CONNECTOR_SUCCESS);
        return entity;
    }
}
