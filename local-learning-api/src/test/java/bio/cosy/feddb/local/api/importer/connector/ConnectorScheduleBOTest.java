package bio.cosy.feddb.local.api.importer.connector;

import bio.cosy.feddb.local.api.auth.UserIdentity;
import bio.cosy.feddb.local.api.importer.run.ConnectorRunBO;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A scheduled run that the backend refuses (for example because the source file is gone) is
 * logged, not thrown into the scheduler.
 */
class ConnectorScheduleBOTest {

    @Test
    void aRefusedScheduledRunIsLoggedNotThrown() {
        ConnectorRunBO connectorRunBO = mock(ConnectorRunBO.class);
        ConnectorScheduleBO scheduleBO = new ConnectorScheduleBO();
        scheduleBO.connectorRunBO = connectorRunBO;
        when(connectorRunBO.startRun(5L, false, false, UserIdentity.DEFAULT_KEYCLOAK_ID))
                .thenThrow(new WebApplicationException(ConnectorRunBO.MISSING_SOURCE_FILE_MESSAGE, Response.Status.CONFLICT));

        assertDoesNotThrow(() -> scheduleBO.startScheduledRun(5L));

        verify(connectorRunBO).startRun(5L, false, false, UserIdentity.DEFAULT_KEYCLOAK_ID);
    }
}
