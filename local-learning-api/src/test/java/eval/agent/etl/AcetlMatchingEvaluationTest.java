package eval.agent.etl;

import bio.cosy.feddb.local.api.importer.transformer.AppTransformerSessionBO;
import bio.cosy.feddb.local.api.importer.transformer.code.runner.CodeTransformerContainerBO;
import eval.agent.etl.pipeline.AcetlRunner;
import eval.agent.etl.setting.AcetlDatasets;
import eval.agent.etl.setting.AcetlEvaluationProfile;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Maps the datasets of the benchmarks of -Deval.benchmarks (default all) onto their schema, see AcetlDatasets: us130 and
 * mimic onto the US-130 schema, gdc onto GDC (-Deval.gdc.schema, download-gdc-sm.sh) and synthea onto the eight OMOP
 * tables of the benchmark (download-synthea-omop.sh).
 */
@QuarkusTest
@TestProfile(AcetlEvaluationProfile.class)
public class AcetlMatchingEvaluationTest {

    @Inject
    AcetlRunner runner;

    @Inject
    CodeTransformerContainerBO codeRunner;

    @Inject
    AppTransformerSessionBO appSessions;

    @Test
    void matchTheDatasetsOntoTheirSchema() throws IOException {
        String[] benchmarks = Arrays.stream(System.getProperty("eval.benchmarks", "us130,mimic,gdc,synthea").split(","))
                .map(String::strip).toArray(String[]::new);
        List<String> open = runner.run(AcetlDatasets.selected(AcetlDatasets.matching(), benchmarks));
        assertTrue(open.isEmpty(), "Kept open, see the log: " + open);
    }

    @AfterEach
    void stopContainers() {
        codeRunner.stop();
        appSessions.closeAll();
    }
}
