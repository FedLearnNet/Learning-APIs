package de.unihamburg.daibetes.api.orch;

import bio.cosy.feddb.core.execution.orchestrator.BaseOrchRunCleanupBO;
import de.unihamburg.daibetes.api.build.pipeline.PipelineAO;
import de.unihamburg.daibetes.execution.attempt.ExecutionAttemptAO;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class OrchRunCleanupBO extends BaseOrchRunCleanupBO<ExecutionAttemptAO, PipelineAO> {
}
