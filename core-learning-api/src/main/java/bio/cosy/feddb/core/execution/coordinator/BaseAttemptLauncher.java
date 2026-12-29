package bio.cosy.feddb.core.execution.coordinator;

import bio.cosy.feddb.core.api.workflow.WorkflowDTO;
import bio.cosy.feddb.core.api.workflow.base.BaseWorkflowEngine;
import bio.cosy.feddb.core.api.workflow.node.BaseWorkflowNodeEntity;
import bio.cosy.feddb.core.api.workflow.node.WorkflowNodeDetailDTO;
import bio.cosy.feddb.core.execution.ExecutionPurpose;
import bio.cosy.feddb.core.execution.attempt.BaseExecutionAttemptAO;
import bio.cosy.feddb.core.execution.attempt.BaseExecutionAttemptEntity;
import bio.cosy.feddb.core.execution.event.AttemptFinishedEvent;
import bio.cosy.feddb.core.execution.event.AttemptLaunchEvent;
import bio.cosy.feddb.core.execution.event.ExecutionEventPublisher;
import bio.cosy.feddb.core.execution.failure.ExecutionFailure;
import bio.cosy.feddb.core.execution.failure.FailureCategory;
import bio.cosy.feddb.core.execution.orchestrator.OrchestratorGateway;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import bio.cosy.feddb.core.execution.step.BaseExecutionRunStepEntity;
import bio.cosy.feddb.core.security.ToolApiKeyService;
import bio.cosy.feddb.core.services.orch.dto.StartWorkflowNodeDTO;
import bio.cosy.feddb.core.services.orch.dto.WorkflowNodeInputActionDTO;
import io.quarkus.logging.Log;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Starts the container of a new attempt and stops it once the attempt ended. The container start is a
 * slow remote call, so it runs between two short transactions instead of holding a lock inside one.
 */
public abstract class BaseAttemptLauncher<
        Attempt extends BaseExecutionAttemptEntity<?, ?>,
        AttemptAO extends BaseExecutionAttemptAO<Attempt>
        > {

    private static final BaseWorkflowEngine ENGINE = new BaseWorkflowEngine();
    // Per run purpose, set by the BO and websocket that drive its apps.
    private final Map<ExecutionPurpose, ExecutionCallback> callbacks;
    @Inject
    public AttemptAO attemptAO;
    @Inject
    OrchestratorGateway orchestrator;
    @Inject
    ToolApiKeyService toolApiKeyService;
    @Inject
    ExecutionEventPublisher events;

    protected BaseAttemptLauncher(Map<ExecutionPurpose, ExecutionCallback> callbacks) {
        this.callbacks = Map.copyOf(callbacks);
    }

    /**
     * What the attempt runs: its workflow node, or for a step without one the app or model it names, with
     * the app or model detail that decides its image and network access.
     */
    protected abstract WorkflowNodeDetailDTO targetOf(Attempt attempt);

    public void onAttemptLaunch(AttemptLaunchEvent event) {
        Long attemptId = event.getAttemptId();
        try {
            // Callback path and start request of the claimed attempt.
            Map.Entry<String, StartWorkflowNodeDTO> launch = claimStartTransactional(attemptId);
            if (launch == null) {
                return;
            }
            // What the app reads is in its volume before it starts.
            stageInputsTransactional(attemptId);
            String containerId = orchestrator.startWorkflow(launch.getValue(), launch.getKey());
            if (!markStartedTransactional(attemptId, containerId)) {
                stopContainer(attemptId, containerId);
                return;
            }
            afterStart(attemptId, containerId);
        } catch (RuntimeException e) {
            Log.errorf(e, "Could not launch attempt %d", attemptId);
            toolApiKeyService.revokeExecution(attemptId);
            failLaunchTransactional(attemptId, e);
        }
    }

    // Works from the event alone, the attempt may be deleted already. A container that was still starting
    // is stopped by the launch itself once it sees the attempt ended.
    public void onAttemptFinished(AttemptFinishedEvent event) {
        toolApiKeyService.revokeExecution(event.getAttemptId());
        stopContainer(event.getAttemptId(), event.getContainerId());
    }

    // Claims the attempt, so a duplicated launch event cannot start a second container.
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    protected Map.Entry<String, StartWorkflowNodeDTO> claimStartTransactional(Long attemptId) {
        beforeClaim(attemptId);
        Optional<Attempt> locked = attemptAO.findByIdWrite(attemptId);
        if (locked.isEmpty() || locked.get().getStatus() != RunStatusTypes.PENDING) {
            Log.debugf("Ignoring launch of attempt %d, it is gone or already launched", attemptId);
            return null;
        }
        Attempt attempt = locked.get();
        ExecutionCallback callback = callbackOf(attempt);
        // Without a callback the attempt runs elsewhere, e.g. in the developer's own app engine.
        if (callback == null) {
            return null;
        }
        // A queued attempt stays pending, it is launched again once a slot frees.
        if (!admits(attempt)) {
            Log.debugf("Attempt %d waits in the queue", attemptId);
            return null;
        }
        attempt.setStatus(RunStatusTypes.INITIALIZED);

        String apiKey = provisionCredential(attempt, callback);
        StartWorkflowNodeDTO start = ENGINE.getStartDTO(targetOf(attempt), apiKey);
        // Every attempt gets its own volume, and the app connects back with the attempt id.
        start.setWorkflowId(attempt.getStep().getRun().getId());
        start.setWorkflowNodeId(attempt.getId());
        start.setExecutionAttemptId(attempt.getId());
        start.upsertEnv("APP_ID", String.valueOf(attempt.getId()));
        // Outputs of earlier steps the app reads, copied from their attempts' volumes.
        start.setInputs(inputsOf(attempt));
        start.setIsFistNode(start.getInputs().isEmpty());
        customizeStart(attempt, start);
        return Map.entry(callback.getPath(), start);
    }

    /**
     * Adjusts the container start, e.g. whether the app uploads its results; nothing by default.
     */
    protected void customizeStart(Attempt attempt, StartWorkflowNodeDTO start) {
    }

    protected ExecutionCallback callbackOf(Attempt attempt) {
        return callbacks.get(attempt.getStep().getRun().getPurpose());
    }

    protected void beforeClaim(Long attemptId) {
    }

    protected boolean admits(Attempt attempt) {
        return true;
    }

    protected String provisionCredential(Attempt attempt, ExecutionCallback callback) {
        return toolApiKeyService.issue(callback.getScope(), attempt.getId());
    }

    /**
     * The workflow of the attempt's node, whose connections hand over outputs; none by default.
     */
    protected WorkflowDTO workflowOf(Attempt attempt) {
        return null;
    }

    // Every connection into the step's node from another node hands over a file of that node's selected attempt.
    private List<WorkflowNodeInputActionDTO> inputsOf(Attempt attempt) {
        BaseWorkflowNodeEntity node = attempt.getStep().getWorkflowNode();
        WorkflowDTO workflow = node == null ? null : workflowOf(attempt);
        if (workflow == null) {
            return List.of();
        }
        List<? extends BaseExecutionRunStepEntity<?, ?, ?>> steps = attempt.getStep().getRun().getSteps();
        return workflow.getConnections().stream()
                .filter(connection -> !connection.isInputConnection() && node.getNodeId().equals(connection.getInputNodeId()))
                .map(connection -> steps.stream()
                        .filter(step -> step.getWorkflowNode() != null
                                && step.getWorkflowNode().getNodeId().equals(connection.getOutputNodeId())
                                && step.getSelectedAttempt() != null)
                        .findFirst()
                        .map(step -> {
                            WorkflowNodeInputActionDTO input = new WorkflowNodeInputActionDTO();
                            input.setInputNodeId(step.getSelectedAttempt().getId());
                            input.setOriginalFileName(connection.getOutputFileName());
                            input.setNewFileName(connection.getInputFileName());
                            return input;
                        }))
                .flatMap(Optional::stream)
                .toList();
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    protected void stageInputsTransactional(Long attemptId) {
        // Cancellation waits for controller registration, so group cleanup cannot miss a late join.
        attemptAO.findByIdWrite(attemptId).filter(attempt -> !attempt.hasEnded()).ifPresent(this::stageInputs);
    }

    protected void stageInputs(Attempt attempt) {
    }

    /**
     * The attempt's container runs; what throws here fails the attempt, which stops the container.
     *
     * @param attemptId   the attempt
     * @param containerId its container
     */
    protected void afterStart(final Long attemptId, final String containerId) {
    }

    // False when the attempt ended while its container was starting, so the container is not needed anymore.
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    protected boolean markStartedTransactional(Long attemptId, String containerId) {
        Attempt attempt = attemptAO.findByIdWrite(attemptId).orElse(null);
        if (attempt == null || attempt.hasEnded()) {
            return false;
        }
        attempt.setContainerId(containerId);
        attempt.setStartedAt(Instant.now());
        // The app may have connected and reported already.
        if (attempt.getStatus() == RunStatusTypes.INITIALIZED) {
            attempt.setStatus(RunStatusTypes.STARTED);
        }
        Log.infof("Attempt %d runs in container %s", attemptId, containerId);
        return true;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    protected void failLaunchTransactional(Long attemptId, RuntimeException e) {
        attemptAO.findByIdWrite(attemptId)
                .filter(attempt -> !attempt.hasEnded())
                .ifPresent(attempt -> {
                    attempt.end(RunStatusTypes.ERROR, new ExecutionFailure(FailureCategory.INFRASTRUCTURE,
                            "Container could not be started: " + e.getMessage()));
                    events.attemptFinished(attempt);
                });
    }

    // Volumes stay, a later step may still read the attempt's outputs.
    private void stopContainer(Long attemptId, String containerId) {
        if (containerId == null) {
            return;
        }
        try {
            orchestrator.cleanup(containerId, false);
        } catch (RuntimeException e) {
            Log.warnf(e, "Could not stop container %s of attempt %d", containerId, attemptId);
        }
    }
}
