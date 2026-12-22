package bio.cosy.feddb.local.api.importer.run.preview;

import bio.cosy.feddb.local.api.importer.connector.ConnectorConfigDTO;
import bio.cosy.feddb.local.api.importer.extract.ConnectorExtractBO;
import bio.cosy.feddb.local.api.importer.files.read.TabularFileReaderBO;
import bio.cosy.feddb.local.api.importer.files.table.TableData;
import bio.cosy.feddb.local.api.importer.functions.FunctionRunnerBO;
import bio.cosy.feddb.local.api.importer.run.preview.cache.ConnectorPreviewTransformationCacheBO;
import bio.cosy.feddb.local.api.importer.run.preview.cache.ConnectorPreviewTransformationCacheStage;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformationBO;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransformedPreviewSampleBOTest {

    private ConnectorTransformationBO transformationBO;
    private AppTransformerPreviewBO appPreviewBO;
    private TransformedPreviewSampleBO sampleBO;
    private final Map<String, ConnectorPreviewTransformationCacheStage> cache = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() {
        transformationBO = mock(ConnectorTransformationBO.class);
        ConnectorExtractBO extractBO = mock(ConnectorExtractBO.class);
        when(extractBO.loadPreviewData(any(), any(), anyInt(), any(), any(), any(), anyBoolean()))
                .thenAnswer(invocation -> new TableData(List.of("patient", "age"), sourceRows(), new ArrayList<>()));
        TabularFileReaderBO fileReaderBO = mock(TabularFileReaderBO.class);
        when(fileReaderBO.getJson(any(TableData.class))).thenReturn("[]");

        ConnectorPreviewBO previewBO = new ConnectorPreviewBO();
        previewBO.extractBO = extractBO;
        previewBO.fileHandlerBO = fileReaderBO;
        previewBO.cacheBO = inMemoryCache();
        previewBO.transformationBO = transformationBO;
        previewBO.functionRunnerBO = mock(FunctionRunnerBO.class);

        appPreviewBO = mock(AppTransformerPreviewBO.class);
        sampleBO = new TransformedPreviewSampleBO();
        sampleBO.previewBO = previewBO;
        sampleBO.appTransformerPreviewBO = appPreviewBO;
    }

    @Test
    void customCodeChangesAndAddsColumnsOfThePreviewSample() {
        when(appPreviewBO.transformAppBased(any(), anyList(), anyString(), any())).thenAnswer(invocation -> {
            List<Map<String, Object>> rows = invocation.getArgument(1);
            return rows.stream().map(row -> {
                Map<String, Object> out = new LinkedHashMap<>(row);
                out.put("age", ((Number) row.get("age")).intValue() * 2);
                out.put("age_group", "adult");
                return (Map<String, Object>) out;
            }).toList();
        });

        TransformedPreviewSample sample = sampleBO.sample(config(codeTransformer("img:a")), "user");

        assertTrue(sample.failures().isEmpty());
        assertEquals(List.of(20, 40), sample.rows().stream().map(row -> row.get("age")).toList());
        assertTrue(sample.columns().contains("age_group"));
        assertEquals("adult", sample.rows().getFirst().get("age_group"));
    }

    @Test
    void previewResponseShowsTheTransformedRowsToo() {
        when(appPreviewBO.transformAppBased(any(), anyList(), anyString(), any())).thenReturn(List.of(
                new LinkedHashMap<>(Map.of("patient", "p1", "age", 99))));

        PreviewResponseDTO response = sampleBO.preview(config(codeTransformer("img:a")), "user");

        assertNull(response.getStages().getFirst().getFailure());
        assertEquals(1, response.getStages().size());
        assertEquals(1, response.getStages().getFirst().getRowCount());
    }

    @Test
    void aFailingCodeStepFallsBackToItsInputAndKeepsTheReason() {
        when(appPreviewBO.transformAppBased(any(), anyList(), anyString(), any()))
                .thenThrow(new IllegalStateException("did not connect within 120s"));

        TransformedPreviewSample sample = sampleBO.sample(config(codeTransformer("img:a")), "user");

        assertEquals(List.of(10, 20), sample.rows().stream().map(row -> row.get("age")).toList());
        assertEquals(Map.of(1, "did not connect within 120s"), sample.failures());
        assertFalse(sample.applied(1));
    }

    @Test
    void aStepAfterAFailedStepIsNotRun() {
        when(appPreviewBO.transformAppBased(any(), anyList(), anyString(), any()))
                .thenThrow(new IllegalStateException("boom"));

        TransformedPreviewSample sample = sampleBO.sample(
                config(codeTransformer("img:a"), codeTransformer("img:b")), "user");

        assertEquals(Map.of(1, "boom"), sample.failures());
        verify(appPreviewBO, times(1)).transformAppBased(any(), anyList(), anyString(), any());
    }

    @Test
    void aStoreToolIsNotRunInThePreview() {
        ConnectorTransformerDTO storeTool = new ConnectorTransformerDTO();
        storeTool.setMethodName("store tool");
        storeTool.setAppImage("registry/tool:1");

        TransformedPreviewSample sample = sampleBO.sample(config(storeTool), "user");

        verify(appPreviewBO, never()).transformAppBased(any(), anyList(), anyString(), any());
        assertTrue(sample.failures().isEmpty());
        assertEquals(List.of(10, 20), sample.rows().stream().map(row -> row.get("age")).toList());
    }

    @Test
    void aFailureWithoutAMessageStillGivesAReason() {
        when(appPreviewBO.transformAppBased(any(), anyList(), anyString(), any())).thenThrow(new IllegalStateException());

        String reason = sampleBO.sample(config(codeTransformer("img:a")), "user").failures().get(1);

        assertEquals("IllegalStateException", reason);
    }

    @Test
    void changingABuiltInStepBeforeCustomCodeRunsTheCodeAgain() {
        when(transformationBO.applyBuiltInTransformation(any(), anyList(), any())).thenAnswer(invocation -> invocation.getArgument(1));
        when(appPreviewBO.transformAppBased(any(), anyList(), anyString(), any())).thenReturn(List.of(
                new LinkedHashMap<>(Map.of("patient", "p1", "age", 1))));
        ConnectorTransformerDTO builtIn = new ConnectorTransformerDTO();
        builtIn.setModuleName("Basic");
        builtIn.setMethodName("trim");
        builtIn.setColumn("patient");

        sampleBO.sample(config(builtIn, codeTransformer("img:a")), "user");
        sampleBO.sample(config(builtIn, codeTransformer("img:a")), "user");
        verify(appPreviewBO, times(1)).transformAppBased(any(), anyList(), anyString(), any());

        builtIn.setColumn("age");
        sampleBO.sample(config(builtIn, codeTransformer("img:a")), "user");
        verify(appPreviewBO, times(2)).transformAppBased(any(), anyList(), anyString(), any());
    }

    @Test
    void aSecondPreviewOfUnchangedInputIsServedFromTheCacheWithoutStartingAContainer() {
        when(appPreviewBO.transformAppBased(any(), anyList(), anyString(), any())).thenReturn(List.of(
                new LinkedHashMap<>(Map.of("patient", "p1", "age", 1))));
        ConnectorConfigDTO config = config(codeTransformer("img:a"));

        sampleBO.sample(config, "user");
        TransformedPreviewSample again = sampleBO.sample(config, "user");

        verify(appPreviewBO, times(1)).transformAppBased(any(), anyList(), anyString(), any());
        assertEquals(1, again.rows().size());
        assertTrue(again.failures().isEmpty());
    }

    @Test
    void changingTheCodeImageRunsTheStepAgainAndDropsLaterStages() {
        when(appPreviewBO.transformAppBased(any(), anyList(), anyString(), any())).thenReturn(List.of(
                new LinkedHashMap<>(Map.of("patient", "p1", "age", 1))));

        sampleBO.sample(config(codeTransformer("img:a"), codeTransformer("img:z")), "user");
        verify(appPreviewBO, times(2)).transformAppBased(any(), anyList(), anyString(), any());

        // new code hash = new image tag on step 1: step 1 reruns, and so does step 2 (its input changed)
        sampleBO.sample(config(codeTransformer("img:b"), codeTransformer("img:z")), "user");
        verify(appPreviewBO, times(4)).transformAppBased(any(), anyList(), anyString(), any());
    }

    @Test
    void hasCodeTransformerOnlyMatchesAppBasedCustomCode() {
        ConnectorTransformerDTO builtIn = new ConnectorTransformerDTO();
        builtIn.setModuleName("Custom code");
        assertFalse(TransformedPreviewSampleBO.hasCodeTransformer(List.of(builtIn)));
        assertTrue(TransformedPreviewSampleBO.hasCodeTransformer(List.of(codeTransformer("img:a"))));
        assertFalse(TransformedPreviewSampleBO.hasCodeTransformer(null));
    }

    private static ConnectorConfigDTO config(ConnectorTransformerDTO... transformers) {
        ConnectorConfigDTO config = new ConnectorConfigDTO();
        config.setConnectorId(7L);
        config.setCohortId(1L);
        config.setTransformer(List.of(transformers));
        return config;
    }

    private static ConnectorTransformerDTO codeTransformer(String image) {
        ConnectorTransformerDTO transformer = new ConnectorTransformerDTO();
        transformer.setModuleName("Custom code");
        transformer.setMethodName("double_age");
        transformer.setAppImage(image);
        return transformer;
    }

    private static List<Map<String, Object>> sourceRows() {
        return new ArrayList<>(List.of(
                new LinkedHashMap<>(Map.of("patient", "p1", "age", 10)),
                new LinkedHashMap<>(Map.of("patient", "p2", "age", 20))));
    }

    private ConnectorPreviewTransformationCacheBO inMemoryCache() {
        return new ConnectorPreviewTransformationCacheBO() {
            @Override
            public Optional<ConnectorPreviewTransformationCacheStage> find(Long connectorId, int stepIndex, String fingerprint) {
                ConnectorPreviewTransformationCacheStage stage = cache.get(connectorId + ":" + stepIndex + ":" + fingerprint);
                return Optional.ofNullable(stage);
            }

            @Override
            public void store(Long connectorId, int stepIndex, Long transformerId, String fingerprint,
                              List<Map<String, Object>> rows, List<String> columns) {
                cache.keySet().removeIf(key -> key.startsWith(connectorId + ":" + stepIndex + ":"));
                cache.put(connectorId + ":" + stepIndex + ":" + fingerprint,
                        new ConnectorPreviewTransformationCacheStage(rows, columns, new Date()));
            }

            @Override
            public long invalidateFrom(Long connectorId, int stepIndex) {
                int before = cache.size();
                cache.keySet().removeIf(key -> {
                    String[] parts = key.split(":");
                    return parts[0].equals(String.valueOf(connectorId)) && Integer.parseInt(parts[1]) >= stepIndex;
                });
                return before - cache.size();
            }
        };
    }
}
