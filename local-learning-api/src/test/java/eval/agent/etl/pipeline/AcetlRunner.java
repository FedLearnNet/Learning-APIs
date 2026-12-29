package eval.agent.etl.pipeline;

import bio.cosy.feddb.local.api.importer.connector.ConnectorDTO;
import eval.agent.etl.pojo.AcetlDataset;
import eval.agent.etl.pojo.AcetlFieldResult;
import eval.agent.etl.pojo.AcetlSuggestion;
import eval.agent.etl.score.AcetlScoring;
import eval.agent.etl.setting.AcetlRun;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Maps datasets onto their schema with the agent like a user and scores every field against the ground truth into
 * acetl-fields.csv; a stopped run continues with the datasets it has no rows for.
 */
@ApplicationScoped
public class AcetlRunner {

    public static final String MATCHING = "matching";

    @ConfigProperty(name = "quarkus.langchain4j.openai.chat-model.model-name")
    String model;

    @Inject
    AcetlAssistant assistant;

    /**
     * @return the datasets kept open, e.g. as the LLM failed on them
     */
    public List<String> run(List<AcetlDataset> datasets) throws IOException {
        Path directory = AcetlRun.directory(model);
        Set<String> done = AcetlRun.done(directory, MATCHING, datasets);
        AcetlProgress progress = new AcetlProgress(MATCHING, directory, datasets.size(), done.size());
        List<String> open = new ArrayList<>();
        for (AcetlDataset dataset : datasets.stream().filter(dataset -> !done.contains(dataset.getName())).toList()) {
            progress.start(dataset.getName());
            ConnectorDTO connector = assistant.uploadTransactional(dataset);
            List<AcetlFieldResult> fields = AcetlRetry.evaluate(progress, () -> evaluate(connector, dataset, progress));
            if (fields.isEmpty()) {
                open.add(dataset.getName());
                continue;
            }
            AcetlRun.append(directory, fields);
            progress.finish(fields);
        }
        return open;
    }

    private List<AcetlFieldResult> evaluate(ConnectorDTO connector, AcetlDataset dataset, AcetlProgress progress) {
        AcetlSuggestion suggestion = assistant.suggest(connector, dataset, progress);
        return AcetlScoring.score(MATCHING, dataset, suggestion, assistant.fileProfiles(connector).keySet());
    }
}
