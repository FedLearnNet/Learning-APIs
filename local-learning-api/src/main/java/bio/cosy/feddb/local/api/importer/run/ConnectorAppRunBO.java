package bio.cosy.feddb.local.api.importer.run;

import bio.cosy.feddb.core.execution.orchestrator.WorkflowOrchestrator;
import bio.cosy.feddb.core.execution.run.dto.AppRunUploadData;
import bio.cosy.feddb.local.api.file.FileBO;
import bio.cosy.feddb.local.api.file.FileEntity;
import bio.cosy.feddb.local.api.importer.files.table.TableData;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import bio.cosy.feddb.local.execution.attempt.ExecutionAttemptEntity;
import bio.cosy.feddb.local.execution.file.ExecutionFileBO;
import bio.cosy.feddb.local.execution.file.ExecutionFileDTO;
import bio.cosy.feddb.local.execution.run.ExecutionRunDTO;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class ConnectorAppRunBO {

    private final ConcurrentHashMap<Long, LinkedHashMap<String, Long>> pendingInputFileIds = new ConcurrentHashMap<>();

    @Inject
    ConnectorAppRunSetupBO setupBO;

    @Inject
    ConnectorAppRunProgressBO progressBO;

    @Inject
    ConnectorAppRunCleanupBO cleanupBO;

    @Inject
    FileBO fileBO;

    @Inject
    ExecutionFileBO executionFileBO;

    @Inject
    WorkflowOrchestrator orchestrator;

    @Transactional
    public ExecutionRunDTO startTransactional(ConnectorTransformerDTO app, LinkedHashMap<String, Object> hyperParams, Long connectorRunId,
                                              Long cohortId, String keycloakId, boolean session) {
        return startTransactional(app, hyperParams, null, connectorRunId, cohortId, keycloakId, session);
    }

    @Transactional
    public ExecutionRunDTO startTransactional(
            ConnectorTransformerDTO app,
            LinkedHashMap<String, Object> hyperParams,
            Map<String, Object> inputData,
            Long connectorRunId,
            Long cohortId,
            String keycloakId,
            boolean session
    ) {
        LinkedHashMap<String, Long> inputFileIds = new LinkedHashMap<>();
        ExecutionRunDTO run = setupBO.start(
                app, hyperParams, inputData, connectorRunId, cohortId, keycloakId, inputFileIds);
        if (!inputFileIds.isEmpty()) {
            pendingInputFileIds.put(run.getId(), inputFileIds);
        }
        if (session) {
            progressBO.registerSession(run.getId());
        }
        return run;
    }

    /** Links general FileEntity inputs to the attempt as ExecutionFileEntity (INPUT) and stages them into the volume. */
    public void stageInputs(ExecutionAttemptEntity attempt) {
        Long runId = attempt.getStep().getRun().getId();
        LinkedHashMap<String, Long> fileIds = pendingInputFileIds.get(runId);
        if (fileIds == null || fileIds.isEmpty()) {
            return;
        }
        String owner = attempt.getStep().getRun().getKeycloakId();
        LinkedHashMap<String, FileEntity> filesByVariable = new LinkedHashMap<>();
        for (Map.Entry<String, Long> entry : fileIds.entrySet()) {
            filesByVariable.put(entry.getKey(), fileBO.getEntityById(entry.getValue(), owner));
        }

        List<ExecutionFileDTO> linked = executionFileBO.linkInput(attempt, filesByVariable);
        attempt.getStep().setInputFilePaths(executionFileBO.inputFilePathsOf(attempt.getId()));
        try {
            for (ExecutionFileDTO dto : linked) {
                File content = dto.getContent();
                if (content == null || !content.isFile()) {
                    throw new IllegalStateException(
                            "Execution input '" + dto.getName() + "' could not be materialised for run " + runId);
                }
                String volumeName = dto.getFileNameWithExtension();
                orchestrator.uploadFilesToVolume(runId, attempt.getId(), content, volumeName);
                Log.infof("Staged execution input '%s' (%s) into attempt %d",
                        volumeName, FileUtils.byteCountToDisplaySize(content.length()), attempt.getId());
            }
        } finally {
            linked.forEach(dto -> FileUtils.deleteQuietly(dto.getContent()));
        }
    }

    public Uni<ConnectorAppOutputDTO> awaitOutput(Long runId, Duration timeout) {
        return progressBO.awaitOutput(runId, timeout);
    }

    public void uploadOutput(Long attemptId, AppRunUploadData upload) {
        TableData table;
        try {
            table = progressBO.tableOf(upload);
        } catch (RuntimeException e) {
            failAttempt(attemptId, "Uploaded output could not be read: " + e.getMessage());
            throw e;
        }
        if (progressBO.completeBatch(attemptId, upload.getRunId(), table)) {
            return;
        }
        progressBO.storeOutputTransactional(attemptId, table, upload);
        cleanupBO.finishAttempt(attemptId);
    }

    public boolean isSession(Long runId) {
        return progressBO.isSession(runId);
    }

    public boolean isSessionAttempt(Long attemptId) {
        return progressBO.isSessionAttempt(attemptId);
    }

    public Long sessionRunIdOf(Long attemptId) {
        return progressBO.sessionRunIdOf(attemptId);
    }

    public Uni<Long> connectedAttemptId(Long runId) {
        return progressBO.connectedAttemptId(runId);
    }

    public CompletableFuture<TableData> expectBatch(Long attemptId, Long batchId) {
        return progressBO.expectBatch(attemptId, batchId);
    }

    public void forgetBatch(Long batchId) {
        progressBO.forgetBatch(batchId);
    }

    public void endSession(Long attemptId) {
        progressBO.forgetSessionAttempt(attemptId);
        cleanupBO.finishAttempt(attemptId);
    }

    public void failAttempt(Long attemptId, String error) {
        progressBO.forgetSessionAttempt(attemptId);
        cleanupBO.failAttempt(attemptId, error);
    }

    public void forgetSession(Long runId) {
        progressBO.forgetSession(runId);
        pendingInputFileIds.remove(runId);
    }
}
