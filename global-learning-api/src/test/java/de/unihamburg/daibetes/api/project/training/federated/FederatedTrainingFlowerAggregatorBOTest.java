package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.api.app.CommunicationEngine;
import bio.cosy.feddb.core.execution.event.ExecutionEventPublisher;
import bio.cosy.feddb.core.execution.run.dto.FederatedRunConfigDTO;
import bio.cosy.feddb.core.execution.run.dto.StartRunDTO;
import bio.cosy.feddb.core.services.orch.dto.StartWorkflowNodeDTO;
import de.unihamburg.daibetes.config.FLNetConfig;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptAO;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepEntity;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FederatedTrainingFlowerAggregatorBOTest {

    private FLNetConfig.FederatedLearningConfig federatedLearningConfig;

    private FederatedTrainingFlowerAggregatorBO flowerAggregatorBO(Optional<String> ownSuperlinkAddress) {
        FederatedTrainingFlowerAggregatorBO bo = new FederatedTrainingFlowerAggregatorBO();
        bo.attemptAO = mock(ExecutionAttemptAO.class);
        bo.events = mock(ExecutionEventPublisher.class);
        bo.config = mock(FLNetConfig.class);
        federatedLearningConfig = mock(FLNetConfig.FederatedLearningConfig.class);
        FLNetConfig.FlowerConfig flowerConfig = mock(FLNetConfig.FlowerConfig.class);
        when(bo.config.federatedLearning()).thenReturn(federatedLearningConfig);
        when(federatedLearningConfig.flower()).thenReturn(flowerConfig);
        when(flowerConfig.superlinkAddress()).thenReturn(ownSuperlinkAddress);
        return bo;
    }

    private static ExecutionAttemptEntity attemptOfStep(ExecutionRunStepEntity step) {
        ExecutionAttemptEntity attempt = new ExecutionAttemptEntity();
        attempt.setStep(step);
        return attempt;
    }

    /**
     * The platform's own attempt runs the SuperLink directly and never joins an FL-Net relay. A
     * step without stored certificates gets no TLS material, so its SuperLink runs without TLS.
     */
    @Test
    void customizeStartupTagsTheStartAsFlowerAggregatorWithoutCertificatesWhenTheStepHasNone() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO(Optional.empty());
        StartRunDTO start = new StartRunDTO();

        bo.customizeStartup(attemptOfStep(new ExecutionRunStepEntity()), start);

        assertEquals(CommunicationEngine.FLOWER, start.getCommunicationEngine());
        assertTrue(start.getInputFilePaths().isEmpty());
        assertEquals(1, start.getParticipants().size());
        assertEquals("AGGREGATOR", start.getParticipants().get(0).getRole());
        assertNull(start.getConfig().getSuperlinkAddress());
        assertNull(start.getConfig().getCaCertificate());
        assertNull(start.getConfig().getSuperlinkCertificate());
        assertNull(start.getConfig().getSuperlinkPrivateKey());
    }

    /**
     * The aggregator gets the step's CA certificate (the one its clinics were given at step start),
     * the SuperLink leaf signed by it and the leaf's key, all from the step's federation row.
     */
    @Test
    void customizeStartupHandsTheStepsCertificatesToTheAggregator() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO(Optional.of("flower.platform.example:8000"));
        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.federationOrNew().setFlowerCertificates(
                new FlowerRunCertificates.Material("ca-cert-pem", "leaf-cert-pem", "leaf-key-pem"));
        StartRunDTO start = new StartRunDTO();

        bo.customizeStartup(attemptOfStep(step), start);

        assertEquals("flower.platform.example:8000", start.getConfig().getSuperlinkAddress());
        assertEquals("ca-cert-pem", start.getConfig().getCaCertificate());
        assertEquals("leaf-cert-pem", start.getConfig().getSuperlinkCertificate());
        assertEquals("leaf-key-pem", start.getConfig().getSuperlinkPrivateKey());
    }

    /** The SuperLink's private key must never show up in logs, even when the whole config is logged. */
    @Test
    void theSuperlinkPrivateKeyIsLeftOutOfToString() {
        FederatedRunConfigDTO dto = new FederatedRunConfigDTO();
        dto.setSuperlinkPrivateKey("leaf-key-pem");

        assertFalse(dto.toString().contains("leaf-key-pem"));
        assertFalse(new FlowerRunCertificates.Material("a", "b", "leaf-key-pem").toString().contains("leaf-key-pem"));
    }

    /** Without an address no clinic knows where to connect, so there is nothing to publish. */
    @Test
    void customizeContainerStartPublishesNothingWithoutASuperlinkAddress() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO(Optional.empty());
        StartWorkflowNodeDTO start = new StartWorkflowNodeDTO();

        bo.customizeContainerStart(start);

        assertNull(start.getPublishContainerPort());
        assertNull(start.getPublishHostPort());
        assertFalse(start.getNeedsInternetAccess());
    }

    /** The SuperLink's port is published on the port clinics dial, with outbound access. */
    @Test
    void customizeContainerStartPublishesTheSuperlinkOnTheAddressesPort() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO(Optional.of("flower.platform.example:9300"));
        StartWorkflowNodeDTO start = new StartWorkflowNodeDTO();

        bo.customizeContainerStart(start);

        assertEquals(FederatedTrainingFlowerAggregatorBO.SUPERLINK_CONTAINER_PORT, start.getPublishContainerPort());
        assertEquals(9300, start.getPublishHostPort());
        assertTrue(start.getNeedsInternetAccess());
    }

    /** Behind a proxy or NAT the host port can differ from the one clinics dial. */
    @Test
    void customizeContainerStartPrefersAConfiguredHostPort() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO(Optional.of("flower.platform.example:443"));
        when(federatedLearningConfig.flower().superlinkHostPort()).thenReturn(Optional.of(9300));
        StartWorkflowNodeDTO start = new StartWorkflowNodeDTO();

        bo.customizeContainerStart(start);

        assertEquals(9300, start.getPublishHostPort());
    }

    @Test
    void customizeContainerStartPublishesNothingWhenNoPortIsKnown() {
        FederatedTrainingFlowerAggregatorBO bo = flowerAggregatorBO(Optional.of("flower.platform.example"));
        StartWorkflowNodeDTO start = new StartWorkflowNodeDTO();

        bo.customizeContainerStart(start);

        assertNull(start.getPublishHostPort());
    }

    @Test
    void portOfReadsTheLastColonSeparatedPart() {
        assertEquals(8000, FederatedTrainingFlowerAggregatorBO.portOf("host.docker.internal:8000"));
        assertNull(FederatedTrainingFlowerAggregatorBO.portOf("host"));
        assertNull(FederatedTrainingFlowerAggregatorBO.portOf("host:"));
        assertNull(FederatedTrainingFlowerAggregatorBO.portOf("host:abc"));
    }
}
