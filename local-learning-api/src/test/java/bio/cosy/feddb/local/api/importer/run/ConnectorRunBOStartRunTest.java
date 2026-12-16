package bio.cosy.feddb.local.api.importer.run;

import bio.cosy.feddb.local.api.importer.connector.ConnectorBO;
import bio.cosy.feddb.local.api.importer.connector.ConnectorDTO;
import bio.cosy.feddb.local.api.importer.connector.input.AppBasedUploadSettingsDTO;
import bio.cosy.feddb.local.api.importer.connector.input.FileUploadSettingsDTO;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.WebApplicationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ConnectorRunBOStartRunTest {

    private static final long CONNECTOR_ID = 5L;
    private static final String KEYCLOAK_ID = "user-1";

    private ConnectorBO connectorBO;
    private ConnectorRunETLBO etl;
    private ConnectorRunBO selfInstance;
    private ConnectorRunBO bo;

    private ConnectorDTO connector;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        connectorBO = mock(ConnectorBO.class);
        etl = mock(ConnectorRunETLBO.class);
        selfInstance = mock(ConnectorRunBO.class);
        Instance<ConnectorRunBO> self = mock(Instance.class);
        when(self.get()).thenReturn(selfInstance);

        bo = new ConnectorRunBO();
        bo.connectorBO = connectorBO;
        bo.etl = etl;
        bo.self = self;

        connector = new ConnectorDTO();
        connector.setId(CONNECTOR_ID);
        when(connectorBO.getFileCheckedById(CONNECTOR_ID)).thenReturn(connector);
    }

    @Test
    void refusesAFileConnectorWhoseSourceFileIsGone() {
        FileUploadSettingsDTO fileSettings = new FileUploadSettingsDTO();
        fileSettings.setFileId(9L);
        fileSettings.setFileExists(false);
        connector.setInputConfig(fileSettings);

        assertRefusedWithoutARun();
    }

    @Test
    void refusesAFileConnectorWithoutAFile() {
        FileUploadSettingsDTO fileSettings = new FileUploadSettingsDTO();
        fileSettings.setFileId(null);
        fileSettings.setFileExists(false);
        connector.setInputConfig(fileSettings);

        assertRefusedWithoutARun();
    }

    @Test
    void startsAFileConnectorWhoseFileExists() {
        FileUploadSettingsDTO fileSettings = new FileUploadSettingsDTO();
        fileSettings.setFileId(9L);
        fileSettings.setFileExists(true);
        connector.setInputConfig(fileSettings);

        assertRunIsStarted();
    }

    @Test
    void startsANonFileConnector() {
        connector.setInputConfig(new AppBasedUploadSettingsDTO());

        assertRunIsStarted();
    }

    private void assertRefusedWithoutARun() {
        WebApplicationException refusal = assertThrows(WebApplicationException.class,
                () -> bo.startRun(CONNECTOR_ID, false, false, KEYCLOAK_ID));

        assertEquals(409, refusal.getResponse().getStatus());
        assertEquals(ConnectorRunBO.MISSING_SOURCE_FILE_MESSAGE, refusal.getMessage());
        verify(selfInstance, never()).createRun(any(), anyBoolean(), anyBoolean(), anyString());
        verifyNoInteractions(etl);
    }

    private void assertRunIsStarted() {
        ConnectorRunDTO created = new ConnectorRunDTO();
        when(selfInstance.createRun(connector, true, false, KEYCLOAK_ID)).thenReturn(created);

        ConnectorRunDTO started = bo.startRun(CONNECTOR_ID, true, false, KEYCLOAK_ID);

        assertSame(created, started);
        verify(etl).processRunAsync(created, connector);
    }
}
