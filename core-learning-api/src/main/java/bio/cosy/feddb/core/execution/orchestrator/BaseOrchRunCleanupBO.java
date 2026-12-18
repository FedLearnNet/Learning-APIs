package bio.cosy.feddb.core.execution.orchestrator;

import bio.cosy.feddb.core.api.pipeline.BasePipelineAO;
import bio.cosy.feddb.core.execution.attempt.BaseAttemptLifecycle;
import bio.cosy.feddb.core.execution.attempt.BaseExecutionAttemptAO;
import bio.cosy.feddb.core.execution.run.dto.UpdateRunDTO;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import bio.cosy.feddb.core.services.orch.dto.ContainerRunDTO;
import bio.cosy.feddb.core.services.orch.dto.ContainerRunStatus;
import bio.cosy.feddb.core.services.orch.dto.OpenRunsDTO;
import io.quarkus.logging.Log;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public abstract class BaseOrchRunCleanupBO<
        AttemptAO extends BaseExecutionAttemptAO<?>,
        PipelineAO extends BasePipelineAO<?>,
        Lifecycle extends BaseAttemptLifecycle<?, ?, ?, ?>
        > {

    private static final Set<ContainerRunStatus> RUNNING = Set.of(ContainerRunStatus.INIT, ContainerRunStatus.STARTED,
            ContainerRunStatus.RUNNING);

    @Inject
    OrchestratorGateway orchestrator;

    @Inject
    public AttemptAO attemptAO;

    @Inject
    public PipelineAO pipelineAO;

    @Inject
    public Lifecycle lifecycle;

    public void cleanupClosedRuns() {
        OpenRunsDTO openRuns = findOpenRunsTransactional();
        Log.debugf("Sending %d open containers and %d open attempts to the orch-api run cleanup",
                openRuns.getContainerIds().size(), openRuns.getExecutionAttemptIds().size());
        orchestrator.cleanupClosedRuns(openRuns);
        failFederatedAttemptsOfStoppedContainers();
    }

    @Transactional
    protected OpenRunsDTO findOpenRunsTransactional() {
        List<String> containerIds = new ArrayList<>(attemptAO.findContainerIdsOfOpenRuns());
        containerIds.addAll(pipelineAO.findContainerIdsOfRunningPipelines());
        return new OpenRunsDTO(containerIds, attemptAO.findIdsOfOpenAttempts());
    }

    /**
     * The containers of the open attempts of federated trainings.
     *
     * @return their ids by attempt id
     */
    @Transactional
    protected Map<Long, String> findContainersOfOpenFederatedAttemptsTransactional() {
        return attemptAO.findContainersOfOpenFederatedTrainingAttempts();
    }

    // A federated training waits for every participant, so one whose container stopped without reporting its end, e.g.
    // a crash before its app connected, would hold the training forever.
    private void failFederatedAttemptsOfStoppedContainers() {
        findContainersOfOpenFederatedAttemptsTransactional().forEach((attemptId, containerId) -> {
            Optional<ContainerRunDTO> run = orchestrator.findRunOfContainer(containerId);
            if (run.isEmpty() || run.get().getStatus() == null || RUNNING.contains(run.get().getStatus())) {
                return;
            }
            Integer exitCode = run.get().getExitCode();
            Log.warnf("Container %s of attempt %d is %s, failing the attempt", containerId, attemptId, run.get().getStatus());
            UpdateRunDTO failed = new UpdateRunDTO();
            failed.setStatus(RunStatusTypes.ERROR);
            failed.setError("The tool's container stopped" + (exitCode == null ? "" : " with exit code " + exitCode)
                    + " before the tool reported its end");
            try {
                lifecycle.updateTransactional(attemptId, failed);
            } catch (RuntimeException e) {
                Log.errorf(e, "Could not fail attempt %d", attemptId);
            }
        });
    }
}
