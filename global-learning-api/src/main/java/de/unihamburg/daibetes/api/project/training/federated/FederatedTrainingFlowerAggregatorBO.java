package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.execution.event.ExecutionEventPublisher;
import bio.cosy.feddb.core.execution.run.dto.FederatedRunConfigDTO;
import bio.cosy.feddb.core.execution.run.dto.FederatedRunEnricher;
import bio.cosy.feddb.core.execution.run.dto.StartRunDTO;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import bio.cosy.feddb.core.services.orch.dto.StartWorkflowNodeDTO;
import de.unihamburg.daibetes.config.FLNetConfig;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptAO;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptEntity;
import de.unihamburg.daibetes.execution.federation.ExecutionFederationEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepEntity;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.UUID;

/**
 * The platform's aggregator for a Flower step: one more attempt of the step, without a clinic, that runs the Flower
 * SuperLink. Unlike {@link FederatedTrainingAggregatorBO} it joins neither the FL-Net relay nor the controller.
 */
@ApplicationScoped
public class FederatedTrainingFlowerAggregatorBO {

    /** The port the app's SuperLink listens on inside its container (pyfedappwrap's default). */
    static final int SUPERLINK_CONTAINER_PORT = 8000;

    @Inject
    ExecutionAttemptAO attemptAO;

    @Inject
    ExecutionEventPublisher events;

    @Inject
    FLNetConfig config;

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
     * Publishes the SuperLink's port on the platform's host at the port of the configured superlinkAddress; nothing
     * without an address. A published port needs internet access in orch-api. One host port allows one Flower
     * training at a time (FederatedTrainingSetupBO#checkNoOtherFlowerTraining).
     */
    public void customizeContainerStart(StartWorkflowNodeDTO start) {
        FLNetConfig.FlowerConfig flower = config.federatedLearning().flower();
        Optional<String> address = flower.superlinkAddress();
        if (address.isEmpty()) {
            return;
        }
        Integer hostPort = flower.superlinkHostPort().orElseGet(() -> portOf(address.get()));
        if (hostPort == null) {
            Log.warnf("Not publishing the Flower SuperLink: no port in superlink-address '%s' and no "
                    + "superlink-host-port configured", address.get());
            return;
        }
        start.setPublishContainerPort(SUPERLINK_CONTAINER_PORT);
        start.setPublishHostPort(hostPort);
        start.setNeedsInternetAccess(true);
    }

    static Integer portOf(String address) {
        int colon = address.lastIndexOf(':');
        if (colon < 0 || colon == address.length() - 1) {
            return null;
        }
        try {
            return Integer.valueOf(address.substring(colon + 1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The aggregator's run config: the SuperLink address and the step's certificates generated at step start
     * (FederatedTrainingSetupBO#flowerClinicSlots): the CA certificate, and the SuperLink's certificate and key.
     */
    public void customizeStartup(ExecutionAttemptEntity attempt, StartRunDTO start) {
        start.setInputFilePaths(new LinkedHashMap<>());
        FederatedRunConfigDTO flowerConfig = new FederatedRunConfigDTO();
        flowerConfig.setSuperlinkAddress(config.federatedLearning().flower().superlinkAddress().orElse(null));
        ExecutionFederationEntity federation = attempt.getStep().getFederation();
        if (federation != null && federation.getFlowerCaCertificate() != null) {
            flowerConfig.setCaCertificate(federation.getFlowerCaCertificate());
            flowerConfig.setSuperlinkCertificate(federation.getFlowerSuperlinkCertificate());
            flowerConfig.setSuperlinkPrivateKey(federation.getFlowerSuperlinkPrivateKey());
        } else {
            Log.warnf("Step %d has no Flower certificates, its SuperLink runs without TLS", attempt.getStep().getId());
        }
        FederatedRunEnricher.enrichWithFlower(start, true, flowerConfig);
    }
}
