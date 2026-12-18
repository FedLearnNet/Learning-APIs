package de.unihamburg.daibetes.api.project.training.federated;

import bio.cosy.feddb.core.api.project.ProjectStatus;
import bio.cosy.feddb.core.execution.event.ExecutionEventPublisher;
import bio.cosy.feddb.core.execution.failure.ExecutionFailure;
import bio.cosy.feddb.core.execution.failure.FailureCategory;
import de.unihamburg.daibetes.config.FLNetConfig;
import de.unihamburg.daibetes.execution.experiment.ExecutionExperimentAO;
import de.unihamburg.daibetes.execution.experiment.ExecutionExperimentEntity;
import de.unihamburg.daibetes.execution.run.ExecutionRunAO;
import de.unihamburg.daibetes.execution.run.ExecutionRunEntity;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepAO;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Fails a training with a Flower step that runs longer than flnet.federated-learning.flower.max-run-duration, e.g.
 * because a clinic hangs. Such a training keeps every other one with a Flower step from starting.
 */
@ApplicationScoped
public class FlowerRunTimeoutBO {

    @Inject
    FLNetConfig config;

    @Inject
    ExecutionRunStepAO stepAO;

    @Inject
    ExecutionRunAO runAO;

    @Inject
    ExecutionExperimentAO experimentAO;

    @Inject
    FederatedTrainingCleanupBO cleanupBO;

    @Inject
    ExecutionEventPublisher events;

    /** Stops every training with a Flower step that started more than the maximum duration ago, each on its own. */
    public void stopOverdueTrainings() {
        Duration maxDuration = config.federatedLearning().flower().maxRunDuration();
        for (Long runId : listOverdueRunIdsTransactional(Instant.now().minus(maxDuration))) {
            try {
                stopOverdueTransactional(runId, maxDuration);
            } catch (RuntimeException e) {
                Log.errorf(e, "Could not stop the overdue training %d", runId);
            }
        }
    }

    /**
     * Ids of the running trainings with a Flower step that started before the given time.
     *
     * @param startedBefore the time
     * @return their ids
     */
    @Transactional
    public List<Long> listOverdueRunIdsTransactional(final Instant startedBefore) {
        return stepAO.listOpenFlowerRunIdsStartedBefore(startedBefore);
    }

    /**
     * Stops the training as failed, unless it ended meanwhile.
     *
     * @param runId       the overdue training
     * @param maxDuration the maximum it ran longer than
     */
    @Transactional
    public void stopOverdueTransactional(final Long runId, final Duration maxDuration) {
        // Locked before the run is read, like a clinic's report locks it before it moves the training on.
        Optional<ExecutionExperimentEntity> locked = runAO.findExperimentIdOptional(runId)
                .flatMap(experimentId -> experimentAO.findByIdOptional(experimentId, LockModeType.PESSIMISTIC_WRITE));
        if (locked.isEmpty() || locked.get().getStatus() != ProjectStatus.RUNNING) {
            return;
        }
        ExecutionRunEntity run = runAO.findById(runId);
        if (run.hasEnded()) {
            return;
        }
        String message = "The training took longer than the maximum of " + describe(maxDuration)
                + " for a training with a Flower tool";
        Log.errorf("Training %d: %s, stopping it", runId, message);
        cleanupBO.stopTraining(locked.get(), run, ProjectStatus.ERROR,
                new ExecutionFailure(FailureCategory.INFRASTRUCTURE, message));
        run.getSteps().stream().findFirst().ifPresent(step -> events.stepChanged(step.getId()));
    }

    private static String describe(final Duration duration) {
        if (duration.toDays() > 0 && duration.equals(Duration.ofDays(duration.toDays()))) {
            return duration.toDays() + " days";
        }
        if (duration.toHours() > 0 && duration.equals(Duration.ofHours(duration.toHours()))) {
            return duration.toHours() + " hours";
        }
        return duration.toMinutes() + " minutes";
    }
}
