package bio.cosy.feddb.local.api.importer.run;

import bio.cosy.feddb.local.api.importer.connector.ConnectorDTO;
import bio.cosy.feddb.local.api.importer.connector.ConnectorTriggerBO;
import bio.cosy.feddb.local.api.importer.connector.input.FileUploadSettingsDTO;
import bio.cosy.feddb.local.api.importer.files.ConnectorFilesBO;
import bio.cosy.feddb.local.api.importer.run.message.ConnectorRunMessageLevels;
import bio.cosy.feddb.local.api.importer.run.message.ConnectorRunRunMessagesBO;
import bio.cosy.feddb.local.api.importer.run.patientlog.ConnectorRunPatientLogBO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ConnectorRunEndOfRunTest {

    private static final long RUN_ID = 77L;
    private static final long CONNECTOR_ID = 5L;

    private ConnectorRunETLBO etl;
    private ConnectorRunPatientLogBO errorLogBO;
    private ConnectorRunAO runAO;
    private ConnectorRunResultSender resultSender;
    private ConnectorFilesBO filesBO;
    private ConnectorTriggerBO triggerBO;
    private ConnectorRunRunMessagesBO runMessagesBO;

    private ConnectorDTO connector;
    private FileUploadSettingsDTO fileSettings;
    private ConnectorRunDTO run;

    @BeforeEach
    void setUp() throws Exception {
        etl = new ConnectorRunETLBO();
        errorLogBO = mock(ConnectorRunPatientLogBO.class);
        runAO = mock(ConnectorRunAO.class);
        resultSender = mock(ConnectorRunResultSender.class);
        filesBO = mock(ConnectorFilesBO.class);
        triggerBO = mock(ConnectorTriggerBO.class);
        runMessagesBO = mock(ConnectorRunRunMessagesBO.class);
        inject(etl, "errorLogBO", errorLogBO);
        inject(etl, "runAO", runAO);
        inject(etl, "resultSender", resultSender);
        inject(etl, "connectorFilesBO", filesBO);
        inject(etl, "triggerBO", triggerBO);
        inject(etl, "runMessagesBO", runMessagesBO);

        when(errorLogBO.countPatientErrors(RUN_ID)).thenReturn(3L);

        fileSettings = new FileUploadSettingsDTO();
        fileSettings.setFileId(9L);
        fileSettings.setDeleteUnneededFileAfterSuccess(true);
        connector = new ConnectorDTO();
        connector.setId(CONNECTOR_ID);
        connector.setInputConfig(fileSettings);
        run = new ConnectorRunDTO();
        run.setId(RUN_ID);
    }

    @Test
    void dryRunKeepsTheSourceFileAndStartsNoChainedConnector() {
        etl.finishRun(connector, run, true);

        assertEquals(3L, run.getPatientErrorCount());
        verifyStatisticsPersisted(ImportStatusEnum.FINISHED, 3L);
        verifyNoInteractions(filesBO);
        verifyNoInteractions(triggerBO);
        verify(runMessagesBO).createTransactional(ConnectorRunETLBO.DRY_RUN_KEPT_MESSAGE,
                ConnectorRunMessageLevels.INFO, RUN_ID);
    }

    @Test
    void realRunWithPatientErrorsStillCleansUpTheFileAndTriggersChainedConnectors() {
        etl.finishRun(connector, run, false);

        verify(filesBO).cleanupFileIfNotNeededTransactional(connector, fileSettings, RUN_ID);
        verify(triggerBO).onConnectorSuccess(CONNECTOR_ID);
    }

    @Test
    void realRunWithoutPatientErrorsCleansUpTheFileAndTriggersChainedConnectors() {
        when(errorLogBO.countPatientErrors(RUN_ID)).thenReturn(0L);

        etl.finishRun(connector, run, false);

        assertEquals(0L, run.getPatientErrorCount());
        verify(filesBO).cleanupFileIfNotNeededTransactional(connector, fileSettings, RUN_ID);
        verify(triggerBO).onConnectorSuccess(CONNECTOR_ID);
    }

    @Test
    void realRunKeepsTheFileWhenTheConnectorDoesNotAskForDeletion() {
        fileSettings.setDeleteUnneededFileAfterSuccess(false);

        etl.finishRun(connector, run, false);

        verifyNoInteractions(filesBO);
        verify(triggerBO).onConnectorSuccess(CONNECTOR_ID);
    }

    @Test
    void terminalStatusStoresThePatientErrorCountButRunningDoesNot() {
        etl.persistRunStatistics(run, 100L, ImportStatusEnum.ERROR, ConnectorRunStep.LOADING);

        assertEquals(3L, run.getPatientErrorCount());
        verifyStatisticsPersisted(ImportStatusEnum.ERROR, 3L);

        ConnectorRunDTO other = new ConnectorRunDTO();
        other.setId(RUN_ID);
        org.mockito.Mockito.clearInvocations(errorLogBO);
        etl.persistRunStatistics(other, 50L, ImportStatusEnum.RUNNING, ConnectorRunStep.LOADING);

        verify(errorLogBO, never()).countPatientErrors(anyLong());
        assertEquals(0L, other.getPatientErrorCount());
    }

    @Test
    void finalMessageLevels() {
        run.setStatus(ImportStatusEnum.FINISHED);
        assertFinal("Import finished successfully", ConnectorRunMessageLevels.INFO, run);

        run.setPatientErrorCount(3L);
        ConnectorRunETLBO.FinalRunMessage withErrors = ConnectorRunETLBO.finalMessage(run);
        assertEquals(ConnectorRunMessageLevels.WARNING, withErrors.level());
        assertTrue(withErrors.message().startsWith("Import finished"), withErrors.message());
        assertTrue(withErrors.message().contains("3 patient errors"), withErrors.message());

        run.setDryRun(true);
        ConnectorRunETLBO.FinalRunMessage dry = ConnectorRunETLBO.finalMessage(run);
        assertEquals(ConnectorRunMessageLevels.WARNING, dry.level());
        assertTrue(dry.message().startsWith("Dry run finished"), dry.message());
        assertTrue(dry.message().contains("3 patient errors"), dry.message());

        ConnectorRunDTO failedPatients = new ConnectorRunDTO();
        failedPatients.setStatus(ImportStatusEnum.FINISHED);
        failedPatients.setFailedEntities(2L);
        assertFinal("Import finished, but encountered errors in case of 2 patients. See error logs for details.",
                ConnectorRunMessageLevels.WARNING, failedPatients);

        failedPatients.setPatientErrorCount(4L);
        ConnectorRunETLBO.FinalRunMessage both = ConnectorRunETLBO.finalMessage(failedPatients);
        assertEquals(ConnectorRunMessageLevels.WARNING, both.level());
        assertTrue(both.message().contains("2 patients"), both.message());
        assertTrue(both.message().contains("4 patient errors"), both.message());

        ConnectorRunDTO failed = new ConnectorRunDTO();
        failed.setStatus(ImportStatusEnum.ERROR);
        failed.setPatientErrorCount(5L);
        assertFinal("Import failed. See Run Errors and Run Logs for details.", ConnectorRunMessageLevels.INFO, failed);
    }

    @Test
    void finalMessageToleratesNullCounters() {
        ConnectorRunDTO nulls = new ConnectorRunDTO();
        nulls.setStatus(ImportStatusEnum.FINISHED);
        nulls.setFailedEntities(null);
        nulls.setPatientErrorCount(null);

        assertFinal("Import finished successfully", ConnectorRunMessageLevels.INFO, nulls);
    }

    private void verifyStatisticsPersisted(ImportStatusEnum status, long patientErrorCount) {
        ArgumentCaptor<Long> count = ArgumentCaptor.forClass(Long.class);
        verify(runAO).updateRunStatistics(any(), org.mockito.ArgumentMatchers.eq(status), anyLong(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                count.capture(), any());
        assertEquals(patientErrorCount, count.getValue());
    }

    private static void assertFinal(String message, ConnectorRunMessageLevels level, ConnectorRunDTO forRun) {
        ConnectorRunETLBO.FinalRunMessage actual = ConnectorRunETLBO.finalMessage(forRun);
        assertEquals(message, actual.message());
        assertEquals(level, actual.level());
    }

    private static void inject(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
