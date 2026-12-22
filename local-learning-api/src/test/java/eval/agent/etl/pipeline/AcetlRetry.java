package eval.agent.etl.pipeline;

import eval.agent.etl.pojo.AcetlFieldResult;
import eval.agent.etl.score.AcetlScoring;
import io.quarkus.logging.Log;

import java.util.List;
import java.util.function.Supplier;

public final class AcetlRetry {

    private static final int ATTEMPTS = 3;

    public static List<AcetlFieldResult> evaluate(AcetlProgress progress, Supplier<List<AcetlFieldResult>> evaluation) {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            String reason = "the LLM failed on a node";
            try {
                List<AcetlFieldResult> fields = evaluation.get();
                if (!AcetlScoring.failed(fields)) {
                    return fields;
                }
            } catch (RuntimeException e) {
                Log.warn("[AcETL] The evaluation of a dataset failed", e);
                reason = e.toString();
            }
            if (attempt < ATTEMPTS) {
                progress.retry(attempt + 1, ATTEMPTS, reason);
            } else {
                progress.skip(reason);
            }
        }
        return List.of();
    }
}
