package bio.cosy.feddb.local.api.orch;

import bio.cosy.feddb.core.execution.orchestrator.BaseOrchRunCleanupBO;
import bio.cosy.feddb.local.api.pipeline.PipelineAO;
import bio.cosy.feddb.local.execution.attempt.ExecutionAttemptAO;
import bio.cosy.feddb.local.execution.attempt.ExecutionAttemptLifecycle;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class OrchRunCleanupBO extends BaseOrchRunCleanupBO<ExecutionAttemptAO, PipelineAO, ExecutionAttemptLifecycle> {
}
