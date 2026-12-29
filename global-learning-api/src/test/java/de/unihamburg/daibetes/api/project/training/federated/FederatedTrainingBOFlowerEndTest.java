package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.api.app.CommunicationEngine;
import bio.cosy.feddb.core.api.project.ProjectStatus;
import bio.cosy.feddb.core.execution.event.ExecutionEventPublisher;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import de.unihamburg.daibetes.api.app.FederatedAppEntity;
import de.unihamburg.daibetes.api.app.version.FederatedAppVersionEntity;
import de.unihamburg.daibetes.api.feddbclient.FLNetClientBroadcastBO;
import de.unihamburg.daibetes.api.workflow.node.WorkflowNodeEntity;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptAO;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptEntity;
import de.unihamburg.daibetes.execution.experiment.ExecutionExperimentAO;
import de.unihamburg.daibetes.execution.experiment.ExecutionExperimentEntity;
import de.unihamburg.daibetes.execution.federation.ExecutionParticipantEntity;
import de.unihamburg.daibetes.execution.run.ExecutionRunEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepEntity;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The platform tells the clinics when its Flower aggregator finished, so their SuperNodes can end. */
class FederatedTrainingBOFlowerEndTest {

    private static final long ATTEMPT_ID = 5L;
    private static final long EXPERIMENT_ID = 7L;

    private final FederatedTrainingBO bo = new FederatedTrainingBO();
    private final ExecutionAttemptEntity aggregator = new ExecutionAttemptEntity();

    FederatedTrainingBOFlowerEndTest() {
        bo.attemptAO = mock(ExecutionAttemptAO.class);
        bo.experimentAO = mock(ExecutionExperimentAO.class);
        bo.events = mock(ExecutionEventPublisher.class);
        bo.cleanupBO = mock(FederatedTrainingCleanupBO.class);
        bo.broadcastBO = mock(FLNetClientBroadcastBO.class);
        when(bo.attemptAO.findAggregatorExperimentIdOptional(ATTEMPT_ID)).thenReturn(Optional.of(EXPERIMENT_ID));
        when(bo.attemptAO.findById(ATTEMPT_ID)).thenReturn(aggregator);
    }

    private void setUp(CommunicationEngine engine, RunStatusTypes aggregatorStatus) {
        ExecutionExperimentEntity experiment = new ExecutionExperimentEntity();
        experiment.setStatus(ProjectStatus.RUNNING);
        experiment.setGlobalUniqueId("experiment-1");
        when(bo.experimentAO.findByIdOptional(EXPERIMENT_ID, LockModeType.PESSIMISTIC_WRITE)).thenReturn(Optional.of(experiment));

        FederatedAppEntity app = new FederatedAppEntity();
        app.setCommunicationEngine(engine);
        FederatedAppVersionEntity version = new FederatedAppVersionEntity();
        version.setFederatedApp(app);
        WorkflowNodeEntity node = new WorkflowNodeEntity();
        node.setNodeId("node-1");
        node.setFederatedAppVersion(version);

        ExecutionRunEntity run = new ExecutionRunEntity();
        ExecutionParticipantEntity clinic = new ExecutionParticipantEntity();
        clinic.setStepStatus(ProjectStatus.RUNNING);
        run.getParticipants().add(clinic);
        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.setRun(run);
        step.setWorkflowNode(node);
        step.begin(RunStatusTypes.RUNNING);
        run.getSteps().add(step);
        aggregator.setStep(step);
        aggregator.end(aggregatorStatus, null);
    }

    @Test
    void aFinishedFlowerAggregatorEndsTheRunAtTheClinics() {
        setUp(CommunicationEngine.FLOWER, RunStatusTypes.FINISHED);

        bo.aggregatorEndedTransactional(ATTEMPT_ID);

        ArgumentCaptor<Runnable> send = ArgumentCaptor.forClass(Runnable.class);
        verify(bo.broadcastBO).sendAfterCommit(anyString(), send.capture());
        send.getValue().run();
        verify(bo.broadcastBO).flowerRunEnded("experiment-1", "node-1");
    }

    @Test
    void aFailedFlowerAggregatorStopsTheTrainingInstead() {
        setUp(CommunicationEngine.FLOWER, RunStatusTypes.ERROR);

        bo.aggregatorEndedTransactional(ATTEMPT_ID);

        verify(bo.cleanupBO).stopTraining(any(), any(), any());
        verify(bo.broadcastBO, never()).sendAfterCommit(anyString(), any());
    }

    @Test
    void anFlNetAggregatorSendsNoFlowerEnd() {
        setUp(CommunicationEngine.FL_NET, RunStatusTypes.FINISHED);

        bo.aggregatorEndedTransactional(ATTEMPT_ID);

        verify(bo.broadcastBO, never()).sendAfterCommit(anyString(), any());
    }
}
