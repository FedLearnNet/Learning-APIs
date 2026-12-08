package bio.cosy.feddb.local.api.importer.run;

import bio.cosy.feddb.core.api.file.FileDTO;
import bio.cosy.feddb.core.execution.orchestrator.WorkflowOrchestrator;
import bio.cosy.feddb.local.api.file.FileBO;
import bio.cosy.feddb.local.api.file.FileEntity;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import bio.cosy.feddb.local.execution.attempt.ExecutionAttemptEntity;
import bio.cosy.feddb.local.execution.file.ExecutionFileBO;
import bio.cosy.feddb.local.execution.file.ExecutionFileDTO;
import bio.cosy.feddb.local.execution.run.ExecutionRunDTO;
import bio.cosy.feddb.local.execution.run.ExecutionRunEntity;
import bio.cosy.feddb.local.execution.run.ExecutionRunMapper;
import bio.cosy.feddb.local.execution.run.WorkflowExecutionBO;
import bio.cosy.feddb.local.execution.step.ExecutionRunStepEntity;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConnectorAppRunInputStagingTest {

    @Mock
    WorkflowExecutionBO workflowExecutionBO;

    @Mock
    ExecutionRunMapper mapper;

    @Mock
    FileBO fileBO;

    @Mock
    ExecutionFileBO executionFileBO;

    @Mock
    WorkflowOrchestrator orchestrator;

    @Mock
    ConnectorAppRunProgressBO progressBO;

    @Mock
    ConnectorAppRunCleanupBO cleanupBO;

    private ConnectorAppRunSetupBO setupBO;
    private ConnectorAppRunBO appRunBO;

    @BeforeEach
    void setUp() {
        setupBO = new ConnectorAppRunSetupBO();
        setupBO.workflowExecutionBO = workflowExecutionBO;
        setupBO.mapper = mapper;
        setupBO.fileBO = fileBO;

        appRunBO = new ConnectorAppRunBO();
        appRunBO.setupBO = setupBO;
        appRunBO.progressBO = progressBO;
        appRunBO.cleanupBO = cleanupBO;
        appRunBO.fileBO = fileBO;
        appRunBO.executionFileBO = executionFileBO;
        appRunBO.orchestrator = orchestrator;
    }

    @Test
    void startWithInputsSeparatesFileIdsIntoInputFilePathsAndKeepsScalarsInStepInputs() {
        FileEntity zipFile = fileEntity(42L, "ffq_data.zip");
        FileEntity noExtFile = fileEntity(77L, "README");
        when(fileBO.getEntityById(42L, "user-1")).thenReturn(zipFile);
        when(fileBO.getEntityById(77L, "user-1")).thenReturn(noExtFile);

        ExecutionRunStepEntity capturedStep = new ExecutionRunStepEntity();
        ExecutionRunEntity runEntity = new ExecutionRunEntity();
        runEntity.setId(500L);
        when(workflowExecutionBO.executeAppTransactional(eq("ffq"), any(), any())).thenAnswer(inv -> {
            Consumer<ExecutionRunStepEntity> customizer = inv.getArgument(2);
            customizer.accept(capturedStep);
            return runEntity;
        });
        ExecutionRunDTO runDto = new ExecutionRunDTO();
        runDto.setId(500L);
        when(mapper.mapRunEntityToDTO(runEntity, false)).thenReturn(runDto);

        ConnectorTransformerDTO app = new ConnectorTransformerDTO();
        app.setMethodName("ffq");
        app.setAppImage("repo/ffq:latest");

        Map<String, Object> inputData = new LinkedHashMap<>();
        inputData.put("raw_dir", 42);
        inputData.put("notes", "77");
        inputData.put("cohort_label", "pilot");

        ConnectorAppRunSetupBO.StartedAppRun result = setupBO.startWithInputs(
                app, new LinkedHashMap<>(), inputData, null, null, "user-1");

        assertEquals(500L, result.run().getId());
        assertEquals(Map.of("raw_dir", 42L, "notes", 77L), result.inputFileIds());
        assertEquals(Map.of("raw_dir", "raw_dir.zip", "notes", "notes"), capturedStep.getInputFilePaths());
        assertEquals(Map.of("cohort_label", "pilot"), capturedStep.getInputs());
        assertNull(capturedStep.getInputs().get("raw_dir"));
        assertEquals("user-1", runEntity.getKeycloakId());
    }

    @Test
    void startWithInputsPropagatesOwnershipCheckFailure() {
        when(fileBO.getEntityById(99L, "other-user")).thenThrow(new NotFoundException("File not found"));

        ConnectorTransformerDTO app = new ConnectorTransformerDTO();
        app.setAppImage("repo/ffq:latest");

        assertThrows(NotFoundException.class, () -> setupBO.startWithInputs(
                app, new LinkedHashMap<>(), Map.of("raw_dir", 99L), null, null, "other-user"));
        verify(workflowExecutionBO, never()).executeAppTransactional(any(), any(), any());
    }

    @Test
    void startWithInputsRejectsTraversalVariableName() {
        ConnectorTransformerDTO app = new ConnectorTransformerDTO();
        app.setAppImage("repo/ffq:latest");

        assertThrows(BadRequestException.class, () -> setupBO.startWithInputs(
                app, new LinkedHashMap<>(), Map.of("../evil", 42L), null, null, "user-1"));
        verify(fileBO, never()).getEntityById(any(), any());
    }

    @Test
    void stageInputsLinksExecutionFilesUploadsToVolumeAndDeletesTempFiles(@TempDir Path tempDir) throws Exception {
        FileEntity zipFile = fileEntity(42L, "ffq_data.zip");
        when(fileBO.getEntityById(42L, "user-1")).thenReturn(zipFile);

        ExecutionRunEntity runEntity = new ExecutionRunEntity();
        runEntity.setId(500L);
        when(workflowExecutionBO.executeAppTransactional(any(), any(), any())).thenReturn(runEntity);
        ExecutionRunDTO runDto = new ExecutionRunDTO();
        runDto.setId(500L);
        when(mapper.mapRunEntityToDTO(eq(runEntity), anyBoolean())).thenReturn(runDto);

        ConnectorTransformerDTO app = new ConnectorTransformerDTO();
        app.setAppImage("repo/ffq:latest");
        appRunBO.startTransactional(app, new LinkedHashMap<>(), Map.of("raw_dir", 42L), null, null, "user-1", true);

        ExecutionAttemptEntity attempt = attemptFor(runEntity, 900L);

        File materialized = tempDir.resolve("materialized.zip").toFile();
        Files.writeString(materialized.toPath(), "zip-bytes");
        FileDTO fileDto = new FileDTO();
        fileDto.setFileName("ffq_data.zip");
        ExecutionFileDTO linkedDto = new ExecutionFileDTO();
        linkedDto.setName("raw_dir");
        linkedDto.setFile(fileDto);
        linkedDto.setContent(materialized);

        when(executionFileBO.linkInput(eq(attempt), any())).thenReturn(List.of(linkedDto));

        appRunBO.stageInputs(attempt);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, FileEntity>> filesCaptor = ArgumentCaptor.forClass(Map.class);
        verify(executionFileBO).linkInput(eq(attempt), filesCaptor.capture());
        assertEquals(Map.of("raw_dir", zipFile), filesCaptor.getValue());
        verify(orchestrator).uploadFilesToVolume(500L, 900L, materialized, "raw_dir.zip");
        assertFalse(materialized.exists(), "Materialized temp file must be deleted after staging");
    }

    @Test
    void stageInputsDeletesTempFilesEvenWhenVolumeUploadFails(@TempDir Path tempDir) throws Exception {
        FileEntity zipFile = fileEntity(42L, "ffq_data.zip");
        when(fileBO.getEntityById(42L, "user-1")).thenReturn(zipFile);

        ExecutionRunEntity runEntity = new ExecutionRunEntity();
        runEntity.setId(501L);
        when(workflowExecutionBO.executeAppTransactional(any(), any(), any())).thenReturn(runEntity);
        ExecutionRunDTO runDto = new ExecutionRunDTO();
        runDto.setId(501L);
        when(mapper.mapRunEntityToDTO(eq(runEntity), anyBoolean())).thenReturn(runDto);

        ConnectorTransformerDTO app = new ConnectorTransformerDTO();
        app.setAppImage("repo/ffq:latest");
        appRunBO.startTransactional(app, new LinkedHashMap<>(), Map.of("raw_dir", 42L), null, null, "user-1", false);

        ExecutionAttemptEntity attempt = attemptFor(runEntity, 901L);
        File materialized = tempDir.resolve("materialized-fail.zip").toFile();
        Files.writeString(materialized.toPath(), "zip-bytes");
        assertTrue(materialized.exists());

        FileDTO fileDto = new FileDTO();
        fileDto.setFileName("ffq_data.zip");
        ExecutionFileDTO linkedDto = new ExecutionFileDTO();
        linkedDto.setName("raw_dir");
        linkedDto.setFile(fileDto);
        linkedDto.setContent(materialized);

        when(executionFileBO.linkInput(eq(attempt), any())).thenReturn(List.of(linkedDto));
        doThrow(new RuntimeException("volume down"))
                .when(orchestrator).uploadFilesToVolume(501L, 901L, materialized, "raw_dir.zip");

        assertThrows(RuntimeException.class, () -> appRunBO.stageInputs(attempt));
        assertFalse(materialized.exists(), "Materialized temp file must be deleted even on upload failure");
    }

    @Test
    void forgetSessionClearsPendingInputIds() {
        FileEntity zipFile = fileEntity(42L, "ffq_data.zip");
        when(fileBO.getEntityById(42L, "user-1")).thenReturn(zipFile);

        ExecutionRunEntity runEntity = new ExecutionRunEntity();
        runEntity.setId(502L);
        when(workflowExecutionBO.executeAppTransactional(any(), any(), any())).thenReturn(runEntity);
        ExecutionRunDTO runDto = new ExecutionRunDTO();
        runDto.setId(502L);
        when(mapper.mapRunEntityToDTO(eq(runEntity), anyBoolean())).thenReturn(runDto);

        ConnectorTransformerDTO app = new ConnectorTransformerDTO();
        app.setAppImage("repo/ffq:latest");
        appRunBO.startTransactional(app, new LinkedHashMap<>(), Map.of("raw_dir", 42L), null, null, "user-1", true);

        appRunBO.forgetSession(502L);
        appRunBO.stageInputs(attemptFor(runEntity, 902L));

        verify(executionFileBO, never()).linkInput(any(), any());
        verify(orchestrator, never()).uploadFilesToVolume(any(), any(), any(File.class), any());
    }

    private static FileEntity fileEntity(Long id, String fileName) {
        FileEntity entity = new FileEntity();
        entity.setId(id);
        entity.setFileName(fileName);
        return entity;
    }

    private static ExecutionAttemptEntity attemptFor(ExecutionRunEntity run, Long attemptId) {
        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.setRun(run);
        ExecutionAttemptEntity attempt = new ExecutionAttemptEntity();
        attempt.setId(attemptId);
        attempt.setStep(step);
        return attempt;
    }
}
