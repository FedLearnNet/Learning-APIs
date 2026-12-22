package eval.agent.etl.harmonization;

import bio.cosy.feddb.core.api.file.analytics.ColumnProfile;
import bio.cosy.feddb.local.api.harmonization.HarmonizationDTO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationResultDTO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationTargetDTO;
import bio.cosy.feddb.local.api.importer.transformer.AppTransformerSessionBO;
import bio.cosy.feddb.local.api.importer.transformer.code.runner.CodeTransformerContainerBO;
import eval.agent.etl.harmonization.pipeline.HarmonizationFileAssistant;
import eval.agent.etl.pipeline.AcetlProgress;
import eval.agent.etl.pojo.AcetlDataset;
import eval.agent.etl.pojo.AcetlFieldResult;
import eval.agent.etl.pojo.AcetlSuggestion;
import eval.agent.etl.score.AcetlScoring;
import eval.agent.etl.setting.AcetlDatasets;
import eval.agent.etl.setting.AcetlEvaluationProfile;
import eval.agent.etl.setting.AcetlRun;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Harmonizes the US-130 sites onto the columns of clinic_001.csv with the agent and scores each column against the
 * ground truth and, value by value, against the clinic file the site was generated from (values_equal).
 */
@QuarkusTest
@TestProfile(AcetlEvaluationProfile.class)
public class HarmonizationFileEvaluationTest {

    private static final String TASK = "harmonization";

    @ConfigProperty(name = "quarkus.langchain4j.openai.chat-model.model-name")
    String model;

    @Inject
    HarmonizationFileAssistant harmonizer;

    @Inject
    CodeTransformerContainerBO codeRunner;

    @Inject
    AppTransformerSessionBO appSessions;

    @Test
    void harmonizeOntoTheFirstClinic() throws IOException {
        Path directory = AcetlRun.directory(model);
        List<AcetlDataset> datasets = AcetlDatasets.selected(AcetlDatasets.harmonization(), "us130");
        Set<String> done = AcetlRun.done(directory, TASK, datasets);
        AcetlProgress progress = new AcetlProgress(TASK, directory, datasets.size(), done.size());
        List<AcetlDataset> open = datasets.stream().filter(dataset -> !done.contains(dataset.getName())).toList();
        if (open.isEmpty()) {
            return;
        }
        Long referenceId = harmonizer.uploadTransactional(AcetlDatasets.HARMONIZATION_REFERENCE);
        List<HarmonizationTargetDTO> targets = harmonizer.targetsTransactional(referenceId);
        for (AcetlDataset dataset : open) {
            progress.start(dataset.getName());
            List<AcetlFieldResult> fields = harmonize(dataset, referenceId, targets, progress);
            if (AcetlScoring.failed(fields)) {
                progress.skip("the LLM failed on a column");
                continue;
            }
            AcetlRun.append(directory, fields);
            progress.finish(fields);
        }
        Set<String> evaluated = AcetlRun.done(directory, TASK, List.of());
        assertTrue(open.stream().allMatch(dataset -> evaluated.contains(dataset.getName())), "Sites kept open, see the log");
    }

    @AfterEach
    void stopContainers() {
        codeRunner.stop();
        appSessions.closeAll();
    }

    private List<AcetlFieldResult> harmonize(AcetlDataset dataset, Long referenceId, List<HarmonizationTargetDTO> targets,
                                             AcetlProgress progress) {
        Long sourceId = harmonizer.uploadTransactional(dataset.getSourcePath());
        HarmonizationDTO created = harmonizer.createTransactional(dataset, referenceId, targets, sourceId);
        Map<String, ColumnProfile> sourceColumns = harmonizer.sourceColumnsTransactional(sourceId);
        AcetlSuggestion suggestion = harmonizer.suggest(created, sourceColumns, progress);
        HarmonizationDTO saved = harmonizer.saveTransactional(created, suggestion.getConnector());
        HarmonizationResultDTO result = harmonizer.runTransactional(saved);
        List<AcetlFieldResult> fields = AcetlScoring.score(TASK, dataset, suggestion, sourceColumns.keySet());
        // Every harmonized cell is compared with the one of the clinic file the site was generated from
        Map<String, Map<String, String>> original = AcetlScoring.rowsByKey(AcetlScoring.resource(dataset.getOriginalPath()));
        Map<String, Map<String, String>> harmonized = AcetlScoring.rowsByKey(harmonizer.outputTransactional(result));
        Set<String> columns = targets.stream().map(HarmonizationTargetDTO::getName).collect(Collectors.toSet());
        fields.stream().filter(field -> columns.contains(field.getTargetName())).forEach(field -> {
            field.setValuesEqual(AcetlScoring.valuesEqual(original, harmonized, field.getTargetName()));
            field.setRejected(result.getRejected().getOrDefault(field.getTargetName(), 0));
        });
        return fields;
    }
}
