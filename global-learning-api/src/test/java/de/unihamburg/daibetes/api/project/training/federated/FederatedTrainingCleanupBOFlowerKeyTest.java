package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.api.project.ProjectStatus;
import bio.cosy.feddb.core.execution.event.ExecutionEventPublisher;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import de.unihamburg.daibetes.api.feddbclient.FLNetClientBroadcastBO;
import de.unihamburg.daibetes.execution.experiment.ExecutionExperimentEntity;
import de.unihamburg.daibetes.execution.federation.ExecutionFederationEntity;
import de.unihamburg.daibetes.execution.run.ExecutionRunEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepEntity;
import de.unihamburg.daibetes.services.GlobalRelayService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** The SuperLink's private key and the relay route of a Flower step are dropped once the step ended. */
class FederatedTrainingCleanupBOFlowerKeyTest {

    private final FederatedTrainingCleanupBO bo = new FederatedTrainingCleanupBO();

    FederatedTrainingCleanupBOFlowerKeyTest() {
        bo.broadcastBO = mock(FLNetClientBroadcastBO.class);
        bo.events = mock(ExecutionEventPublisher.class);
        bo.globalRelayService = mock(GlobalRelayService.class);
        bo.flowerAggregatorBO = mock(FederatedTrainingFlowerAggregatorBO.class);
    }

    private static ExecutionFederationEntity flowerFederation() {
        ExecutionFederationEntity federation = new ExecutionFederationEntity();
        federation.setFlowerCertificates(new FlowerRunCertificates.Material("ca", "leaf", "key"));
        return federation;
    }

    @Test
    void endingAStepDropsTheKeyButKeepsTheCertificates() {
        ExecutionFederationEntity federation = flowerFederation();

        bo.endFederation(federation);

        assertNull(federation.getFlowerSuperlinkPrivateKey());
        assertEquals("ca", federation.getFlowerCaCertificate());
        assertEquals("leaf", federation.getFlowerSuperlinkCertificate());
        verify(bo.flowerAggregatorBO).removeRoute(federation);
    }

    @Test
    void stoppingATrainingDropsTheKeysOfItsSteps() {
        ExecutionRunEntity run = new ExecutionRunEntity();
        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.setRun(run);
        step.begin(RunStatusTypes.RUNNING);
        ExecutionFederationEntity federation = flowerFederation();
        federation.setStep(step);
        step.setFederation(federation);
        run.getSteps().add(step);

        bo.stopTraining(new ExecutionExperimentEntity(), run, ProjectStatus.STOPPED);

        assertNull(federation.getFlowerSuperlinkPrivateKey());
        verify(bo.flowerAggregatorBO).removeRoute(federation);
    }

    @Test
    void aStepWithoutFederationIsFine() {
        bo.endFederation(null);
    }
}
