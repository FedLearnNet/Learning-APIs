package bio.cosy.feddb.core.execution.attempt;

import bio.cosy.feddb.core.execution.ExecutionMode;
import bio.cosy.feddb.core.execution.ExecutionPurpose;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public abstract class BaseExecutionAttemptAO<Entity extends BaseExecutionAttemptEntity<?, ?>>
        implements PanacheRepository<Entity> {

    public Optional<Entity> findByIdWrite(Long id) {
        return findByIdOptional(id, LockModeType.PESSIMISTIC_WRITE);
    }

    public List<String> findContainerIdsOfOpenRuns() {
        return find("containerId is not null and step.run.status not in ?1", RunStatusTypes.terminalStates())
                .stream()
                .map(BaseExecutionAttemptEntity::getContainerId)
                .toList();
    }

    public List<Long> findIdsOfOpenAttempts() {
        return find("status not in ?1", RunStatusTypes.terminalStates())
                .stream()
                .map(BaseExecutionAttemptEntity::getId)
                .toList();
    }

    /** The containers of the open attempts of federated trainings, by attempt id. */
    public Map<Long, String> findContainersOfOpenFederatedTrainingAttempts() {
        return find("containerId is not null and status not in ?1 and step.run.mode = ?2 and step.run.purpose = ?3",
                RunStatusTypes.terminalStates(), ExecutionMode.FEDERATED, ExecutionPurpose.TRAINING)
                .stream()
                .collect(Collectors.toMap(BaseExecutionAttemptEntity::getId, BaseExecutionAttemptEntity::getContainerId));
    }
}
