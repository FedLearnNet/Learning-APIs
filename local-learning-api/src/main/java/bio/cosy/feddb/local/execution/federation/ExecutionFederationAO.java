package bio.cosy.feddb.local.execution.federation;

import bio.cosy.feddb.core.api.socket.FederatedLearningRelayInfoDTO;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import bio.cosy.feddb.local.execution.step.ExecutionRunStepEntity;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class ExecutionFederationAO implements PanacheRepository<ExecutionFederationEntity> {

    public List<ExecutionFederationEntity> listPendingRelayCerts() {
        return list("""
                        relayCsr is not null
                        and (relayCertSigned is null or relayCertSigned = false)
                        and (relayStopped is null or relayStopped = false)
                        and step.status not in ?1
                        """,
                RunStatusTypes.terminalStates());
    }

    public List<ExecutionFederationEntity> listOpenControllerRuns(Long runId) {
        // A Flower run has no CSR; its id is in the JSON config.
        return list("step.run.id = ?1 and (relayStopped is null or relayStopped = false)", runId).stream()
                .filter(federation -> federation.getRelayCsr() != null
                        || federation.getConfig() != null && federation.getConfig().getFlower().getRunId() != null)
                .toList();
    }

    // The relay data the platform set up for this clinic in the step.
    public void applyRelay(ExecutionRunStepEntity step, FederatedLearningRelayInfoDTO relay) {
        ExecutionFederationEntity federation = step.federationOrNew();
        federation.setConfig(relay.getRunConfig());
        federation.setStartAggregator(relay.getCoordinator());
    }
}
