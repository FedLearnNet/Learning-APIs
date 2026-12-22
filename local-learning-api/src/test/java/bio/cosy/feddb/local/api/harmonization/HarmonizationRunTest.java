package bio.cosy.feddb.local.api.harmonization;

import bio.cosy.feddb.local.api.auth.UserIdentity;
import bio.cosy.feddb.local.api.importer.mapping.ConnectorMappingDTO;
import bio.cosy.feddb.local.api.importer.run.preview.AppTransformerPreviewBO;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import bio.cosy.feddb.local.api.schema.datatype.DataTypeDTO;
import eval.agent.etl.setting.AcetlEvaluationProfile;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;


@QuarkusTest
@TestProfile(AcetlEvaluationProfile.class)
class HarmonizationRunTest {

    private static final String USER = "harmonization-run-test";

    private final List<Boolean> transactionOpen = new ArrayList<>();

    @Inject
    HarmonizationService service;

    @Inject
    HarmonizationFileBO fileBO;

    @InjectMock
    UserIdentity userIdentity;

    @InjectMock
    AppTransformerPreviewBO appPreviewBO;

    @BeforeEach
    void runAppsWithoutContainer() {
        Mockito.when(userIdentity.getKeycloakId()).thenReturn(USER);
        Mockito.when(appPreviewBO.transformAppBased(any(), anyList(), any(), any())).thenAnswer(invocation -> {
            transactionOpen.add(QuarkusTransaction.isActive());
            return invocation.getArgument(1);
        });
    }

    @Test
    void runsAppBasedTransformersOutsideATransaction() {
        HarmonizationDTO harmonization = service.create(harmonization());

        HarmonizationResultDTO result = service.run(harmonization.getId());
        service.previewTransformed(1, harmonization);
        service.previewHarmonized(harmonization);

        assertEquals(List.of(false, false, false), transactionOpen);
        assertEquals(4, result.getRows());
        assertNotNull(result.getOutputFileId());
        assertEquals(result.getOutputFileId(), service.get(harmonization.getId()).getOutputFileId());
    }

    private HarmonizationDTO harmonization() {
        ConnectorTransformerDTO app = new ConnectorTransformerDTO();
        app.setAppImage("fl-net/code/test:1");
        ConnectorMappingDTO mapping = new ConnectorMappingDTO();
        mapping.setColumn("sex");
        mapping.setMapping("gender");
        HarmonizationDTO harmonization = new HarmonizationDTO();
        harmonization.setName("run-test");
        harmonization.setReferenceFileId(file("reference.csv", "id", "gender"));
        harmonization.setReferenceKey("id");
        harmonization.setSourceFileId(file("source.csv", "patient", "sex"));
        harmonization.setSourceKey("patient");
        harmonization.setTargets(List.of(new HarmonizationTargetDTO("gender", new DataTypeDTO(), false)));
        harmonization.setTransformer(List.of(app));
        harmonization.setMapping(List.of(mapping));
        return harmonization;
    }

    private Long file(String name, String key, String column) {
        return fileBO.saveTransactional(List.of(Map.of(key, "1", column, "Female"), Map.of(key, "2", column, "Male")), name, USER).getId();
    }
}
