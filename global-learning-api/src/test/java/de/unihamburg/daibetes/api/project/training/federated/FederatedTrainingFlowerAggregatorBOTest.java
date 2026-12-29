package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.api.app.CommunicationEngine;
import bio.cosy.feddb.core.api.project.ProjectStatus;
import bio.cosy.feddb.core.api.socket.FlowerRunEndedDTO;
import bio.cosy.feddb.core.execution.event.ExecutionEventPublisher;
import bio.cosy.feddb.core.execution.run.dto.FederatedRunConfigDTO;
import bio.cosy.feddb.core.execution.run.dto.StartRunDTO;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import de.unihamburg.daibetes.api.app.FederatedAppEntity;
import de.unihamburg.daibetes.api.app.version.FederatedAppVersionEntity;
import de.unihamburg.daibetes.api.workflow.node.WorkflowNodeEntity;
import de.unihamburg.daibetes.execution.experiment.ExecutionExperimentEntity;
import de.unihamburg.daibetes.execution.run.ExecutionRunEntity;
import io.quarkus.hibernate.orm.panache.PanacheQuery;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptAO;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepEntity;
import de.unihamburg.daibetes.services.GlobalRelayFlowerService;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FederatedTrainingFlowerAggregatorBOTest {

    private static final String CONTAINER_ID = "0123456789ab" + "c".repeat(52);

    private FederatedTrainingFlowerAggregatorBO flowerAggregatorBO() {
        FederatedTrainingFlowerAggregatorBO bo = new FederatedTrainingFlowerAggregatorBO();
        bo.attemptAO = mock(ExecutionAttemptAO.class);
        bo.events = mock(ExecutionEventPublisher.class);
        bo.relayFlowerService = mock(GlobalRelayFlowerService.class);
        bo.transactions = mock(TransactionSynchronizationRegistry.class);
        when(bo.transactions.getTransactionStatus()).thenReturn(Status.STATUS_NO_TRANSACTION);
        return bo;
    }

    private static ExecutionAttemptEntity attemptOfStep(ExecutionRunStepEntity step) {
        ExecutionAttemptEntity attempt = new ExecutionAttemptEntity();
        attempt.setStep(step);
        return attempt;
    }

    private static ExecutionRunStepEntity flowerStep() {
        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.setPublicId(UUID.fromString("00000000-0000-0000-0000-000000000007"));
        step.federationOrNew().setFlowerCertificates(
                new FlowerRunCertificates.Material("ca-cert-pem", "leaf-cert-pem", "leaf-key-pem"));
        step.getFederation().setStep(step);
        return step;
    }

    /** The platform's aggregator: its federation has no participant and no relay config. */
    private static ExecutionAttemptEntity aggregatorOf(ExecutionRunStepEntity step) {
        ExecutionAttemptEntity attempt = attemptOfStep(step);
        attempt.federationOrNew();
        return attempt;
    }

    /** A Flower step without certificates cannot start its aggregator: the SuperLink only runs with TLS. */
    @Test
    void customizeStartupRefusesAStepWithoutCertificates() {
        assertThrows(IllegalStateException.class, () -> flowerAggregatorBO().customizeStartup(
                attemptOfStep(new ExecutionRunStepEntity()), new StartRunDTO()));
    }

    /** The aggregator's start is tagged as Flower, one AGGREGATOR participant without inputs. */
    @Test
    void customizeStartupTagsTheStartAsFlowerAggregator() {
        StartRunDTO start = new StartRunDTO();

        flowerAggregatorBO().customizeStartup(attemptOfStep(flowerStep()), start);

        assertEquals(CommunicationEngine.FLOWER, start.getCommunicationEngine());
        assertTrue(start.getInputFilePaths().isEmpty());
        assertEquals(1, start.getParticipants().size());
        assertEquals("AGGREGATOR", start.getParticipants().get(0).getRole());
    }

    /** The aggregator gets the step's CA certificate, the SuperLink leaf signed by it and the leaf's key. */
    @Test
    void customizeStartupHandsTheStepsCertificatesToTheAggregator() {
        StartRunDTO start = new StartRunDTO();

        flowerAggregatorBO().customizeStartup(attemptOfStep(flowerStep()), start);

        assertNull(start.getConfig().getFlower().getSuperlinkAddress());
        assertEquals("ca-cert-pem", start.getConfig().getFlower().getCaCertificate());
        assertEquals("leaf-cert-pem", start.getConfig().getFlower().getSuperlinkCertificate());
        assertEquals("leaf-key-pem", start.getConfig().getFlower().getSuperlinkPrivateKey());
    }

    /** The SuperLink's private key must never show up in logs, even when the whole config is logged. */
    @Test
    void theSuperlinkPrivateKeyIsLeftOutOfToString() {
        FederatedRunConfigDTO dto = new FederatedRunConfigDTO();
        dto.getFlower().setSuperlinkPrivateKey("leaf-key-pem");

        assertFalse(dto.toString().contains("leaf-key-pem"));
        assertFalse(new FlowerRunCertificates.Material("a", "b", "leaf-key-pem").toString().contains("leaf-key-pem"));
    }

    /** The relay reaches the SuperLink by the container's short id and checks it against the step's CA. */
    @Test
    void routeAtRelayRoutesTheRunToTheContainersSuperlink() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO();
        when(bo.attemptAO.findByIdOptional(5L)).thenReturn(Optional.of(aggregatorOf(flowerStep())));
        when(bo.relayFlowerService.route(any())).thenReturn(Response.noContent().build());

        bo.routeAtRelay(5L, CONTAINER_ID);

        ArgumentCaptor<GlobalRelayFlowerService.FlowerRouteDTO> route =
                ArgumentCaptor.forClass(GlobalRelayFlowerService.FlowerRouteDTO.class);
        verify(bo.relayFlowerService).route(route.capture());
        assertEquals("00000000-0000-0000-0000-000000000007", route.getValue().runId());
        assertEquals("0123456789ab:8000", route.getValue().superlinkAddress());
        assertEquals("ca-cert-pem", route.getValue().caCertificate());
        assertEquals(FlowerRunCertificates.SUPERLINK_SERVER_NAME, route.getValue().serverName());
    }

    /** A route the relay refused fails the attempt, whose clinics could never reach its SuperLink. */
    @Test
    void routeAtRelayThrowsWhenTheRelayRefuses() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO();
        when(bo.attemptAO.findByIdOptional(5L)).thenReturn(Optional.of(aggregatorOf(flowerStep())));
        when(bo.relayFlowerService.route(any())).thenReturn(Response.status(Response.Status.BAD_REQUEST).build());

        assertThrows(IllegalStateException.class, () -> bo.routeAtRelay(5L, CONTAINER_ID));
    }

    /** Every other attempt, a clinic's or an FL-Net aggregator's, is left alone. */
    @Test
    void routeAtRelayIgnoresOtherAttempts() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO();
        when(bo.attemptAO.findByIdOptional(5L)).thenReturn(Optional.of(attemptOfStep(flowerStep())));

        bo.routeAtRelay(5L, CONTAINER_ID);

        verify(bo.relayFlowerService, never()).route(any());
    }

    @Test
    void removeRouteRemovesTheStepsRunAndNeverThrows() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO();
        ExecutionRunStepEntity step = flowerStep();
        when(bo.relayFlowerService.remove(anyString())).thenThrow(new IllegalStateException("relay down"));

        assertDoesNotThrow(() -> bo.removeRoute(step.getFederation()));

        verify(bo.relayFlowerService).remove("00000000-0000-0000-0000-000000000007");
    }

    /** Inside a transaction the relay is called once it committed, not while it holds the training's lock. */
    @Test
    void removeRouteInATransactionWaitsForTheCommit() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO();
        when(bo.transactions.getTransactionStatus()).thenReturn(Status.STATUS_ACTIVE);
        when(bo.relayFlowerService.remove(anyString())).thenReturn(Response.noContent().build());

        bo.removeRoute(flowerStep().getFederation());

        verify(bo.relayFlowerService, never()).remove(anyString());
        ArgumentCaptor<Synchronization> afterCommit = ArgumentCaptor.forClass(Synchronization.class);
        verify(bo.transactions).registerInterposedSynchronization(afterCommit.capture());
        afterCommit.getValue().afterCompletion(Status.STATUS_COMMITTED);
        verify(bo.relayFlowerService).remove("00000000-0000-0000-0000-000000000007");
    }

    @Test
    void removeRouteSkipsAStepWithoutFlowerRun() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO();
        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.federationOrNew().setStep(step);

        bo.removeRoute(step.getFederation());

        verify(bo.relayFlowerService, never()).remove(anyString());
    }

    @Test
    void shortIdKeepsTheFirstTwelveCharacters() {
        assertEquals("0123456789ab", FederatedTrainingFlowerAggregatorBO.shortId(CONTAINER_ID));
        assertEquals("abc", FederatedTrainingFlowerAggregatorBO.shortId("abc"));
    }

    /** A finished aggregator of a Flower step in the training, the step in the given state. */
    private static ExecutionAttemptEntity finishedAggregator(final CommunicationEngine engine, final RunStatusTypes stepStatus) {
        FederatedAppEntity app = new FederatedAppEntity();
        app.setCommunicationEngine(engine);
        FederatedAppVersionEntity version = new FederatedAppVersionEntity();
        version.setFederatedApp(app);
        WorkflowNodeEntity node = new WorkflowNodeEntity();
        node.setNodeId("node-1");
        node.setFederatedAppVersion(version);
        ExecutionExperimentEntity experiment = new ExecutionExperimentEntity();
        experiment.setStatus(ProjectStatus.RUNNING);
        experiment.setGlobalUniqueId("experiment-1");
        ExecutionRunEntity run = new ExecutionRunEntity();
        run.setExperiment(experiment);
        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.setRun(run);
        step.setWorkflowNode(node);
        step.begin(RunStatusTypes.RUNNING);
        if (RunStatusTypes.isFinalStatus(stepStatus)) {
            step.end(stepStatus, null);
        }
        ExecutionAttemptEntity aggregator = aggregatorOf(step);
        aggregator.end(RunStatusTypes.FINISHED, null);
        return aggregator;
    }

    @SuppressWarnings("unchecked")
    private static void attemptsFound(final FederatedTrainingFlowerAggregatorBO bo, final ExecutionAttemptEntity... attempts) {
        PanacheQuery<ExecutionAttemptEntity> query = mock(PanacheQuery.class);
        when(query.stream()).thenReturn(Stream.of(attempts));
        when(bo.attemptAO.<ExecutionAttemptEntity>find(anyString(), any(Object[].class))).thenReturn(query);
    }

    /** A clinic that reconnects while its step waits for it gets the end of the Flower run it may have missed. */
    @Test
    void aFlowerRunWhoseAggregatorFinishedIsEndedAgainForAReconnectingClinic() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO();
        attemptsFound(bo, finishedAggregator(CommunicationEngine.FLOWER, RunStatusTypes.RUNNING));

        assertEquals(List.of(new FlowerRunEndedDTO("experiment-1", "node-1")),
                bo.findEndedFlowerRunsTransactional(List.of("experiment-1")));
    }

    @Test
    void anEndedStepOrAnFlNetStepIsNotEndedAgain() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO();
        attemptsFound(bo, finishedAggregator(CommunicationEngine.FLOWER, RunStatusTypes.FINISHED),
                finishedAggregator(CommunicationEngine.FL_NET, RunStatusTypes.RUNNING));

        assertEquals(List.of(), bo.findEndedFlowerRunsTransactional(List.of("experiment-1")));
    }

    @Test
    void noOngoingTrainingsNeedNoLookup() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO();

        assertEquals(List.of(), bo.findEndedFlowerRunsTransactional(List.of()));
        verify(bo.attemptAO, never()).find(anyString(), any(Object[].class));
    }
}
