package bio.cosy.feddb.core.execution.orchestrator;

import bio.cosy.feddb.core.api.pipeline.BasePipelineAO;
import bio.cosy.feddb.core.execution.attempt.BaseExecutionAttemptAO;
import bio.cosy.feddb.core.services.orch.dto.OpenRunsDTO;
import io.quarkus.logging.Log;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.List;

public abstract class BaseOrchRunCleanupBO<
        AttemptAO extends BaseExecutionAttemptAO<?>,
        PipelineAO extends BasePipelineAO<?>
        > {

    @Inject
    OrchestratorGateway orchestrator;

    @Inject
    public AttemptAO attemptAO;

    @Inject
    public PipelineAO pipelineAO;

    public void cleanupClosedRuns() {
        OpenRunsDTO openRuns = findOpenRunsTransactional();
        Log.debugf("Sending %d open containers and %d open attempts to the orch-api run cleanup",
                openRuns.getContainerIds().size(), openRuns.getExecutionAttemptIds().size());
        orchestrator.cleanupClosedRuns(openRuns);
    }

    @Transactional
    protected OpenRunsDTO findOpenRunsTransactional() {
        List<String> containerIds = new ArrayList<>(attemptAO.findContainerIdsOfOpenRuns());
        containerIds.addAll(pipelineAO.findContainerIdsOfRunningPipelines());
        return new OpenRunsDTO(containerIds, attemptAO.findIdsOfOpenAttempts());
    }
}
