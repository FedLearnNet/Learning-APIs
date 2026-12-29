package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.api.socket.FlowerRunEndedDTO;
import bio.cosy.feddb.core.execution.event.ExecutionEventPublisher;
import bio.cosy.feddb.core.execution.helper.AfterCommitTask;
import bio.cosy.feddb.core.execution.run.dto.FlowerRunConfigDTO;
import bio.cosy.feddb.core.execution.run.dto.FederatedRunEnricher;
import bio.cosy.feddb.core.execution.run.dto.StartRunDTO;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptAO;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptEntity;
import de.unihamburg.daibetes.execution.federation.ExecutionFederationEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepEntity;
import de.unihamburg.daibetes.services.GlobalRelayFlowerService;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The platform's aggregator for a Flower step: one more attempt of the step, without a clinic, that runs the Flower
 * SuperLink. Unlike {@link FederatedTrainingAggregatorBO} it joins no FL-Net relay run: the relay's Flower proxy passes
 * the clinics' requests to its SuperLink.
 */
@ApplicationScoped
public class FederatedTrainingFlowerAggregatorBO {

    /** The port the app's SuperLink listens on inside its container (pyfedappwrap's default). */
    static final int SUPERLINK_CONTAINER_PORT = 8000;

    /** The length of a container's short id, the name Docker's DNS knows it by on its networks. */
    private static final int SHORT_ID_LENGTH = 12;

    @Inject
    ExecutionAttemptAO attemptAO;

    @Inject
    ExecutionEventPublisher events;

    @Inject
    TransactionSynchronizationRegistry transactions;

    @Inject
    @RestClient
    GlobalRelayFlowerService relayFlowerService;

    /**
     * True for a step of a Flower tool.
     *
     * @param step the step
     * @return whether the step's tool uses Flower
     */
    public static boolean isFlowerStep(final ExecutionRunStepEntity step) {
        return step.getWorkflowNode() != null && step.getWorkflowNode().usesFlower();
    }

    /**
     * The platform's own attempt of a Flower step: an aggregator attempt without a relay config.
     */
    public static boolean isFlowerAggregator(ExecutionAttemptEntity attempt) {
        return FederatedTrainingAggregatorBO.isAggregator(attempt) && attempt.getFederation().getRelayConfig() == null;
    }

    /**
     * The Flower aggregator attempt of a training's step that the clinic takes part in, to register the clinic's
     * SuperNode with; empty if the clinic is no participant or the step is no Flower step.
     */
    @Transactional
    public Optional<Long> findAggregatorAttemptIdTransactional(String globalUniqueId, String nodeId, String clinicId) {
        if (globalUniqueId == null || nodeId == null || clinicId == null) {
            return Optional.empty();
        }
        return attemptAO.<ExecutionAttemptEntity>find("from ExecutionAttemptEntity a where a.step.run.experiment.globalUniqueId = ?1"
                                + " and a.step.workflowNode.nodeId = ?2 and exists ("
                                + "from ExecutionParticipantEntity p where p.run = a.step.run and p.participantId = ?3) order by a.id desc",
                        globalUniqueId, nodeId, clinicId)
                .stream()
                .filter(FederatedTrainingFlowerAggregatorBO::isFlowerAggregator)
                .filter(attempt -> isFlowerStep(attempt.getStep()))
                .map(ExecutionAttemptEntity::getId)
                .findFirst();
    }

    /**
     * The Flower runs of these trainings whose platform aggregator finished while their step still waits for the
     * clinics. A clinic that reconnects may have missed their end.
     *
     * @param globalUniqueIds the trainings a clinic reported as ongoing
     * @return one end message per such step
     */
    @Transactional
    public List<FlowerRunEndedDTO> findEndedFlowerRunsTransactional(final List<String> globalUniqueIds) {
        if (globalUniqueIds == null || globalUniqueIds.isEmpty()) {
            return List.of();
        }
        return attemptAO.<ExecutionAttemptEntity>find("from ExecutionAttemptEntity a where a.step.run.experiment.globalUniqueId in ?1"
                        + " and a.status = ?2", globalUniqueIds, RunStatusTypes.FINISHED)
                .stream()
                .filter(FederatedTrainingFlowerAggregatorBO::isFlowerAggregator)
                .filter(attempt -> isFlowerStep(attempt.getStep()) && !attempt.getStep().hasEnded())
                .map(attempt -> new FlowerRunEndedDTO(attempt.getStep().getRun().getExperiment().getGlobalUniqueId(),
                        attempt.getStep().getWorkflowNode().getNodeId()))
                .distinct()
                .toList();
    }

    /** Adds the aggregator to the step; it starts once the step is committed, same as any other attempt. */
    public ExecutionAttemptEntity addAttempt(ExecutionRunStepEntity step, LinkedHashMap<String, Object> params) {
        ExecutionAttemptEntity attempt = new ExecutionAttemptEntity();
        attempt.setPublicId(UUID.randomUUID());
        attempt.setStep(step);
        attempt.setTrialIndex(step.getAttempts().size());
        attempt.setParams(new LinkedHashMap<>(params));
        attempt.setStatus(RunStatusTypes.PENDING);
        // No relay config: that tells it apart from the FL-Net aggregator attempt.
        attempt.federationOrNew();
        step.getAttempts().add(attempt);
        // The aggregator holds the model the step trained.
        step.setSelectedAttempt(attempt);
        attemptAO.persist(attempt);
        events.attemptLaunch(attempt);
        Log.infof("Step %d runs the Flower aggregator on the platform as attempt %d", step.getId(), attempt.getId());
        return attempt;
    }

    /**
     * The step's Flower run, as the relay and the clinics' controllers know it: the step's public id.
     *
     * @param step a Flower step
     * @return the run id
     */
    public static String flowerRunId(final ExecutionRunStepEntity step) {
        return step.getPublicId().toString();
    }

    /** A Flower run's id and CA, read in a transaction of its own; empty for every other attempt. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<FlowerRun> flowerRunOfTransactional(final Long attemptId) {
        return attemptAO.findByIdOptional(attemptId)
                .filter(FederatedTrainingFlowerAggregatorBO::isFlowerAggregator)
                .map(ExecutionAttemptEntity::getStep)
                .map(step -> {
                    ExecutionFederationEntity federation = step.getFederation();
                    if (federation == null || federation.getFlowerCaCertificate() == null) {
                        throw new IllegalStateException("Flower step " + step.getId() + " has no certificates");
                    }
                    return new FlowerRun(flowerRunId(step), federation.getFlowerCaCertificate());
                });
    }

    /**
     * Routes the clinics' requests of the aggregator's Flower run through the relay to its SuperLink, once its
     * container runs; nothing for any other attempt. The relay joins the aggregator's network (orch-api's
     * container.network.relay) and reaches it by the container's short id, which Docker's DNS resolves there.
     *
     * @param attemptId   the attempt that started
     * @param containerId its container
     */
    public void routeAtRelay(final Long attemptId, final String containerId) {
        Optional<FlowerRun> run = flowerRunOfTransactional(attemptId);
        if (run.isEmpty()) {
            return;
        }
        String superlink = shortId(containerId) + ":" + SUPERLINK_CONTAINER_PORT;
        try (Response response = relayFlowerService.route(new GlobalRelayFlowerService.FlowerRouteDTO(run.get().runId(),
                superlink, run.get().caCertificate(), FlowerRunCertificates.SUPERLINK_SERVER_NAME))) {
            if (response.getStatus() != Response.Status.NO_CONTENT.getStatusCode()) {
                throw new IllegalStateException("The relay answered " + response.getStatus() + " when routing Flower run "
                        + run.get().runId());
            }
        }
        Log.infof("Flower run %s of attempt %d routed through the relay to %s", run.get().runId(), attemptId, superlink);
    }

    /**
     * Removes the route of a Flower step at the relay; never throws, a route left behind leads to a SuperLink that is
     * gone.
     *
     * @param federation the step's federation
     */
    public void removeRoute(final ExecutionFederationEntity federation) {
        if (federation == null || federation.getFlowerCaCertificate() == null || federation.getStep() == null) {
            return;
        }
        String runId = flowerRunId(federation.getStep());
        // Not while the transaction holds the training's lock: the relay call waits for the network.
        if (transactions.getTransactionStatus() == Status.STATUS_ACTIVE) {
            transactions.registerInterposedSynchronization(new AfterCommitTask(
                    "Removal of the relay route of Flower run " + runId, () -> removeRouteNow(runId)));
        } else {
            removeRouteNow(runId);
        }
    }

    private void removeRouteNow(final String runId) {
        try (Response response = relayFlowerService.remove(runId)) {
            Log.infof("Removed the relay route of Flower run %s (%d)", runId, response.getStatus());
        } catch (RuntimeException e) {
            Log.warnf(e, "Could not remove the relay route of Flower run %s", runId);
        }
    }

    static String shortId(final String containerId) {
        return containerId.length() > SHORT_ID_LENGTH ? containerId.substring(0, SHORT_ID_LENGTH) : containerId;
    }

    /**
     * A Flower run at the relay.
     *
     * @param runId         the run id
     * @param caCertificate the run's CA (PEM)
     */
    public record FlowerRun(String runId, String caCertificate) {
    }

    /**
     * The aggregator's run config: the step's certificates generated at step start
     * (FederatedTrainingSetupBO#flowerClinicSlots): the CA certificate, and the SuperLink's certificate and key. The
     * SuperLink only runs with them.
     */
    public void customizeStartup(ExecutionAttemptEntity attempt, StartRunDTO start) {
        ExecutionFederationEntity federation = attempt.getStep().getFederation();
        if (federation == null || federation.getFlowerCaCertificate() == null) {
            throw new IllegalStateException("Flower step " + attempt.getStep().getId() + " has no certificates");
        }
        start.setInputFilePaths(new LinkedHashMap<>());
        FlowerRunConfigDTO flowerConfig = new FlowerRunConfigDTO();
        flowerConfig.setCaCertificate(federation.getFlowerCaCertificate());
        flowerConfig.setSuperlinkCertificate(federation.getFlowerSuperlinkCertificate());
        flowerConfig.setSuperlinkPrivateKey(federation.getFlowerSuperlinkPrivateKey());
        FederatedRunEnricher.enrichWithFlower(start, true, flowerConfig);
    }
}
