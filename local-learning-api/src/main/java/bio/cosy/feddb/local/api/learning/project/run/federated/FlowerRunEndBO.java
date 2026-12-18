package bio.cosy.feddb.local.api.learning.project.run.federated;

import bio.cosy.feddb.core.api.socket.FlowerRunEndedDTO;
import bio.cosy.feddb.core.execution.run.dto.AppMessageWrapperDTO;
import bio.cosy.feddb.core.execution.run.types.AppMessageTypeEnum;
import bio.cosy.feddb.core.execution.run.types.AppRunTypeEnum;
import bio.cosy.feddb.local.api.learning.project.LearningProjectAO;
import bio.cosy.feddb.local.api.learning.project.LearningProjectEntity;
import bio.cosy.feddb.local.execution.attempt.ExecutionAttemptEntity;
import bio.cosy.feddb.local.execution.run.ExecutionRunBO;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.List;

/** Passes the platform's end of a Flower run on to the app of this clinic's attempt in that step. */
@ApplicationScoped
public class FlowerRunEndBO {

    @Inject
    LearningProjectAO projectAO;

    @Inject
    ExecutionRunBO executionRunBO;

    /** Sends the end to the apps of the attempts still running in the Flower run's step. */
    @Transactional
    public void forwardEndTransactional(final FlowerRunEndedDTO ended) {
        if (ended == null || ended.getGlobalUniqueExperimentId() == null || ended.getCurrentNodeId() == null) {
            Log.warnf("Ignoring an incomplete end of a Flower run");
            return;
        }
        List<Long> attemptIds = runningAttemptIds(ended);
        if (attemptIds.isEmpty()) {
            Log.infof("No running attempt of node %s of training %s to end", ended.getCurrentNodeId(), ended.getGlobalUniqueExperimentId());
        }
        attemptIds.forEach(attemptId -> executionRunBO.sendToApp(attemptId,
                new AppMessageWrapperDTO<>(AppMessageTypeEnum.FLOWER_RUN_ENDED, ended, AppRunTypeEnum.FEDERATED_RUN)));
    }

    private List<Long> runningAttemptIds(final FlowerRunEndedDTO ended) {
        return projectAO.findByRequestIdOptional(ended.getGlobalUniqueExperimentId())
                .map(LearningProjectEntity::getRun)
                .stream()
                .flatMap(run -> run.getSteps().stream())
                .filter(step -> step.getWorkflowNode() != null && ended.getCurrentNodeId().equals(step.getWorkflowNode().getNodeId()))
                .flatMap(step -> step.getAttempts().stream())
                .filter(attempt -> !attempt.hasEnded())
                .map(ExecutionAttemptEntity::getId)
                .toList();
    }
}
