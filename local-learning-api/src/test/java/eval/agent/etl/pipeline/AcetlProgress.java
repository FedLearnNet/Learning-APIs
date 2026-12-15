package eval.agent.etl.pipeline;

import bio.cosy.feddb.local.agent.etl.transform.assistant.TransformerAssistantMessageDTO;
import eval.agent.etl.pojo.AcetlFieldResult;
import eval.agent.etl.pojo.AcetlVerdict;
import io.quarkus.logging.Log;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Logs where a run stands, one line per schema node, e.g.
 * [AcETL matching] model 2/4 qwen3.8:27b | real | run-paper3-1 | dataset 5/14 GDC Cao | node 12/78 age_at_diagnosis
 * The models are the ones of the whole protocol (-Deval.models), else only this one.
 */
public class AcetlProgress {

    private final String run;
    private final int datasets;
    private int dataset;
    private String name = "";
    private int nodes;
    private final Set<Long> started = new HashSet<>();

    /** @param directory the run directory, results/eval/<model>/<mode>/run-<n> */
    public AcetlProgress(String task, Path directory, int datasets, int done) {
        String model = directory.getParent().getParent().getFileName().toString();
        List<String> models = Arrays.stream(System.getProperty("eval.models", "").split(","))
                .map(each -> each.trim().replace(":latest", "")).filter(each -> !each.isEmpty()).toList();
        String position = models.contains(model) ? (models.indexOf(model) + 1) + "/" + models.size() : "1/1";
        this.run = "[AcETL %s] model %s %s | %s | %s".formatted(task, position, model,
                directory.getParent().getFileName(), directory.getFileName());
        this.datasets = datasets;
        this.dataset = done;
        Log.infof("%s | %d/%d datasets done before", run, done, datasets);
    }

    public synchronized void start(String dataset) {
        this.dataset++;
        name = dataset;
        nodes = 0;
        started.clear();
        log("started");
    }

    /** Counts the nodes the agent announces and logs each one it starts; a node started again is the review pass. */
    public synchronized void accept(TransformerAssistantMessageDTO message) {
        switch (message.getType()) {
            case NODE_PENDING -> nodes++;
            case NODE_STARTED -> {
                boolean review = !started.add(message.getSchemaId());
                log("node %d/%d %s%s".formatted(started.size(), nodes, message.getMappingPath(), review ? " (review)" : ""));
            }
            default -> {
            }
        }
    }

    public synchronized void finish(List<AcetlFieldResult> fields) {
        long correct = fields.stream().filter(field -> field.getVerdict() == AcetlVerdict.CORRECT).count();
        long expected = fields.stream().filter(field -> !field.getExpected().isEmpty()).count();
        log("done, %d/%d of the ground truth correct".formatted(correct, expected));
    }

    public synchronized void skip(String reason) {
        log("kept open: " + reason);
    }

    private void log(String detail) {
        Log.infof("%s | dataset %d/%d %s | %s", run, dataset, datasets, name, detail);
    }
}
