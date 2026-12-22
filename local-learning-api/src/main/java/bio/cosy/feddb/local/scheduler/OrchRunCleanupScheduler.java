package bio.cosy.feddb.local.scheduler;

import bio.cosy.feddb.local.api.orch.OrchRunCleanupBO;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class OrchRunCleanupScheduler {

    @Inject
    OrchRunCleanupBO orchRunCleanupBO;

    @Scheduled(every = "${flnet.orch.run-cleanup.every}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void cleanupClosedRuns() {
        try {
            orchRunCleanupBO.cleanupClosedRuns();
        } catch (RuntimeException e) {
            Log.warnf("orch-api run cleanup failed: %s", e.getMessage());
        }
    }
}
