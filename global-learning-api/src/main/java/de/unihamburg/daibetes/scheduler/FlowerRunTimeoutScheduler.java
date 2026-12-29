package de.unihamburg.daibetes.scheduler;

import de.unihamburg.daibetes.api.project.training.federated.FlowerRunTimeoutBO;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Regularly fails the trainings with a Flower step that ran longer than their maximum duration. */
@ApplicationScoped
public class FlowerRunTimeoutScheduler {

    @Inject
    FlowerRunTimeoutBO timeoutBO;

    // Not at once after a start: the clinics reconnect first, or they would miss the stop of a training.
    @Scheduled(every = "${flnet.federated-learning.flower.max-training-duration-check-every:10m}", delayed = "2m",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void stopOverdueTrainings() {
        try {
            timeoutBO.stopOverdueTrainings();
        } catch (RuntimeException e) {
            Log.warnf("Check of overdue Flower trainings failed: %s", e.getMessage());
        }
    }
}
