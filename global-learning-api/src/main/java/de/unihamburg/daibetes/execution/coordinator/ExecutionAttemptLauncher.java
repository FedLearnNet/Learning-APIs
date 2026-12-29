package de.unihamburg.daibetes.execution.coordinator;

import bio.cosy.feddb.core.api.workflow.WorkflowDTO;
import bio.cosy.feddb.core.api.workflow.node.WorkflowNodeDetailDTO;
import bio.cosy.feddb.core.execution.ExecutionPurpose;
import bio.cosy.feddb.core.execution.coordinator.BaseAttemptLauncher;
import bio.cosy.feddb.core.execution.coordinator.ExecutionCallback;
import bio.cosy.feddb.core.execution.event.AttemptFinishedEvent;
import bio.cosy.feddb.core.execution.event.AttemptLaunchEvent;
import bio.cosy.feddb.core.execution.event.ExecutionChannels;
import bio.cosy.feddb.core.security.Scope;
import bio.cosy.feddb.core.services.orch.dto.StartWorkflowNodeDTO;
import de.unihamburg.daibetes.api.development.engine.TestEngineBO;
import de.unihamburg.daibetes.api.development.engine.TestEngineMode;
import de.unihamburg.daibetes.api.development.engine.TestEngineRunBO;
import de.unihamburg.daibetes.api.development.run.federated.HostedFederatedTestBO;
import de.unihamburg.daibetes.api.project.training.federated.FederatedTrainingAggregatorBO;
import de.unihamburg.daibetes.api.project.training.federated.FederatedTrainingFlowerAggregatorBO;
import de.unihamburg.daibetes.api.project.training.platform.PlatformTrainingBO;
import de.unihamburg.daibetes.api.workflow.WorkflowBO;
import de.unihamburg.daibetes.api.workflow.node.WorkflowNodeEntity;
import de.unihamburg.daibetes.api.workflow.node.WorkflowNodeMapper;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptAO;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepAO;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepEntity;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.reactive.messaging.Incoming;

import java.util.Map;

@ApplicationScoped
public class ExecutionAttemptLauncher extends BaseAttemptLauncher<ExecutionAttemptEntity, ExecutionAttemptAO> {

    @Inject
    WorkflowNodeMapper workflowNodeMapper;

    @Inject
    WorkflowBO workflowBO;

    @Inject
    PlatformTrainingBO platformTrainingBO;

    @Inject
    TestEngineBO testEngineBO;

    @Inject
    FederatedTrainingAggregatorBO aggregatorBO;

    @Inject
    FederatedTrainingFlowerAggregatorBO flowerAggregatorBO;

    @Inject
    HostedFederatedTestBO hostedTests;
    @Inject
    ExecutionRunStepAO stepAO;

    // The apps talk back through the existing BO and websocket of their purpose, an engine like a local one.
    public ExecutionAttemptLauncher() {
        super(Map.of(
                ExecutionPurpose.ANALYSIS, new ExecutionCallback(Scope.EXECUTION_ATTEMPT, "execution/APP"),
                ExecutionPurpose.TRAINING, new ExecutionCallback(Scope.EXECUTION_ATTEMPT, "execution/APP"),
                ExecutionPurpose.TEST_HOSTING, new ExecutionCallback(Scope.TEST_EMBED_APP, "testembed")));
    }

    @Override
    protected String provisionCredential(ExecutionAttemptEntity attempt, ExecutionCallback callback) {
        return attempt.getStep().getRun().getPurpose() == ExecutionPurpose.TEST_HOSTING
                ? testEngineBO.provisionCredential(attempt)
                : super.provisionCredential(attempt, callback);
    }

    @Override
    protected void beforeClaim(Long attemptId) {
        stepAO.findTestStepOfAttemptWrite(attemptId)
                .filter(step -> !step.hasEnded() && step.getRun().getEngineMode() == TestEngineMode.FEDERATED_RUN)
                .ifPresent(hostedTests::prepare);
    }

    @Override
    protected ExecutionCallback callbackOf(ExecutionAttemptEntity attempt) {
        return TestEngineRunBO.isRunContainer(attempt)
                ? new ExecutionCallback(Scope.EXECUTION_ATTEMPT, "execution/APP") : super.callbackOf(attempt);
    }

    @Override
    protected WorkflowNodeDetailDTO targetOf(ExecutionAttemptEntity attempt) {
        ExecutionRunStepEntity step = attempt.getStep();
        WorkflowNodeEntity node = step.getWorkflowNode();
        if (node == null) {
            // A single app or model runs like a node of its own; built in memory only, never stored.
            node = new WorkflowNodeEntity();
            node.setFederatedAppVersion(step.getFederatedAppVersion());
            node.setSubModel(step.getSubModel());
        }
        if (node.getFederatedAppVersion() == null && node.getSubModel() == null) {
            throw new IllegalStateException("Step " + step.getId() + " names neither an app nor a model to run");
        }
        return workflowNodeMapper.entityToDto(node);
    }

    @Override
    protected WorkflowDTO workflowOf(ExecutionAttemptEntity attempt) {
        return workflowBO.entityToDto(attempt.getStep().getWorkflowNode().getWorkflow());
    }

    // The platform's aggregator of a training across clinics reads no data, its controller joins the relay instead.
    @Override
    protected void stageInputs(ExecutionAttemptEntity attempt) {
        if (HostedFederatedTestBO.isHosted(attempt)) {
            aggregatorBO.connectController(attempt, attempt.getFederation().getParticipant().getParticipantId());
        } else if (FederatedTrainingFlowerAggregatorBO.isFlowerAggregator(attempt)) {
            // Flower's SuperLink needs no CSR/relay join - nothing to stage before it starts.
        } else if (FederatedTrainingAggregatorBO.isAggregator(attempt)) {
            aggregatorBO.connectController(attempt);
        } else if (attempt.getStep().getRun().getPurpose() == ExecutionPurpose.TRAINING) {
            platformTrainingBO.stageInputs(attempt);
        }
    }

    // An analysis uploads its outputs, a training leaves them in its volume until its step keeps them.
    @Override
    protected void customizeStart(ExecutionAttemptEntity attempt, StartWorkflowNodeDTO start) {
        start.setEnableRemoteResultSaving(attempt.getStep().getRun().getPurpose() == ExecutionPurpose.ANALYSIS
                || TestEngineRunBO.isRunContainer(attempt));
        if (attempt.getStep().getRun().getPurpose() == ExecutionPurpose.TEST_HOSTING) {
            testEngineBO.customizeStart(attempt, start);
        }
    }

    // The clinics reach a Flower aggregator's SuperLink through the relay once its container runs.
    @Override
    protected void afterStart(final Long attemptId, final String containerId) {
        flowerAggregatorBO.routeAtRelay(attemptId, containerId);
    }

    @Incoming(ExecutionChannels.ATTEMPT_LAUNCH)
    @RunOnVirtualThread
    public void consumeAttemptLaunch(AttemptLaunchEvent event) {
        onAttemptLaunch(event);
    }

    @Incoming(ExecutionChannels.ATTEMPT_FINISHED)
    @RunOnVirtualThread
    public void consumeAttemptFinished(AttemptFinishedEvent event) {
        onAttemptFinished(event);
    }
}
