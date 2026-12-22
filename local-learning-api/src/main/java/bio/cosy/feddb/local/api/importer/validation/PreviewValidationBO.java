package bio.cosy.feddb.local.api.importer.validation;

import bio.cosy.feddb.core.api.datamodler.datatype.DataTypeNodeDTO;
import bio.cosy.feddb.core.api.file.analytics.ColumnProfile;
import bio.cosy.feddb.local.api.importer.files.read.TableDataProfileBO;
import bio.cosy.feddb.local.api.importer.files.table.SheetMergePlan;
import bio.cosy.feddb.local.api.importer.files.table.TableData;
import bio.cosy.feddb.local.api.importer.mapping.ConnectorMappingDTO;
import bio.cosy.feddb.local.api.importer.run.preview.TransformedPreviewSample;
import bio.cosy.feddb.local.api.importer.run.preview.TransformedPreviewSampleBO;
import bio.cosy.feddb.local.api.importer.mapping.ConnectorValueMappingConfigDTO;
import bio.cosy.feddb.local.api.importer.statistics.TransformedStatisticsBO;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import io.smallrye.mutiny.Multi;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

@ApplicationScoped
public class PreviewValidationBO {

    @Inject
    TransformedStatisticsBO transformedStatisticsBO;

    @Inject
    TransformedPreviewSampleBO previewSampleBO;

    @Inject
    ConnectorValidationBO validationBO;

    @Inject
    TableDataProfileBO profileBO;

    /**
     * Upper bound on distinct categorical values validated per column, to bound validation cost.
     */
    @ConfigProperty(name = "connector.preview-validation.max-categorical-values", defaultValue = "50")
    int maxCategoricalValues;

    public Multi<PreviewValidationResponseDTO> validate(PreviewValidationRequestDTO request, String keycloakId) {
        return Multi.createFrom().deferred(() -> validationStream(request, keycloakId));
    }

    private Multi<PreviewValidationResponseDTO> validationStream(PreviewValidationRequestDTO request, String keycloakId) {
        // Set once the Custom code steps ran on the sample; the warnings read it when a column is validated.
        AtomicReference<TransformedPreviewSample> codeSample = new AtomicReference<>();
        Map<String, ConnectorMappingDTO> mappingByColumn = mappingByColumn(request.getSchemaMapping());
        Map<String, PreviewValidationRequestElementDTO> elementByMapping =
                elementByMapping(request.getElements());
        ColumnWarningContext warningContext = buildWarningContext(
                request.getSchemaMapping(), request.getTransformer(), codeSample::get);

        TransformationImpact impact = transformationImpact(request);
        List<ColumnProfile> sourceProfiles = impact.structuralChange()
                ? List.of()
                : transformedStatisticsBO.getSourceStatistics(
                request.getCohortId(), request.getInputConfig(), request.getUploadInfo());
        List<ColumnProfile> fastProfiles = impact.allColumns()
                ? List.of()
                : sourceProfiles.stream()
                .filter(Objects::nonNull)
                .filter(profile -> !impact.columns().contains(profile.getName()))
                .toList();
        Set<String> fastColumns = fastProfiles.stream()
                .map(ColumnProfile::getName)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());

        Multi<PreviewValidationResponseDTO> pending = Multi.createFrom().iterable(
                        initialColumns(request, sourceProfiles))
                .map(this::pendingResponse);
        Multi<PreviewValidationResponseDTO> fastResults = Multi.createFrom().iterable(fastProfiles)
                .map(profile -> validateProfile(
                        request.getCohortId(),
                        profile,
                        mappingByColumn.get(profile.getName()),
                        elementByMapping,
                        warningContext
                ));

        boolean needsTransformedProfiles = impact.structuralChange()
                || impact.hasTransformers()
                || sourceProfiles.isEmpty();
        Multi<PreviewValidationResponseDTO> transformedResults = needsTransformedProfiles
                ? Multi.createFrom().item(() -> transformedProfiles(request, keycloakId, codeSample))
                .onItem().transformToMultiAndConcatenate(profiles -> Multi.createFrom().iterable(
                        profiles == null ? List.<ColumnProfile>of() : profiles))
                .filter(Objects::nonNull)
                .filter(profile -> !fastColumns.contains(profile.getName()))
                .map(profile -> validateProfile(
                        request.getCohortId(),
                        profile,
                        mappingByColumn.get(profile.getName()),
                        elementByMapping,
                        warningContext
                ))
                : Multi.createFrom().empty();

        return Multi.createBy().concatenating().streams(
                pending,
                fastResults,
                transformedResults
        );
    }

    private List<ColumnProfile> transformedProfiles(PreviewValidationRequestDTO request,
                                                    String keycloakId,
                                                    AtomicReference<TransformedPreviewSample> codeSample) {
        if (TransformedPreviewSampleBO.hasCodeTransformer(request.getTransformer())) {
            TransformedPreviewSample sample = previewSampleBO.sample(request.toConnectorConfig(), keycloakId);
            codeSample.set(sample);
            return transformedStatisticsBO.profilesOf(sample.columns(), sample.rows());
        }
        return transformedStatisticsBO.getTransformedStatistics(
                request.getCohortId(),
                request.getInputConfig(),
                request.getUploadInfo(),
                request.getMergeConfig(),
                request.getPivotConfig(),
                request.getTransformer(),
                request.getSchemaMapping());
    }

    private PreviewValidationResponseDTO pendingResponse(String column) {
        PreviewValidationResponseDTO response = new PreviewValidationResponseDTO();
        response.setColumn(column);
        response.setChecks(List.of());
        return response;
    }

    private List<String> initialColumns(
            PreviewValidationRequestDTO request,
            List<ColumnProfile> sourceProfiles
    ) {
        LinkedHashSet<String> columns = new LinkedHashSet<>();
        if (sourceProfiles != null) {
            sourceProfiles.stream()
                    .filter(Objects::nonNull)
                    .map(ColumnProfile::getName)
                    .filter(this::hasText)
                    .forEach(columns::add);
        }
        if (request.getSchemaMapping() != null) {
            for (ConnectorMappingDTO mapping : request.getSchemaMapping()) {
                if (mapping == null) {
                    continue;
                }
                addColumn(columns, mapping.getColumn());
                if (mapping.getValueMappingConfig() != null) {
                    addColumn(columns, mapping.getValueMappingConfig().getMappingColumn());
                    addColumn(columns, mapping.getValueMappingConfig().getValueColumn());
                }
            }
        }
        if (request.getTransformer() != null) {
            request.getTransformer().stream()
                    .filter(Objects::nonNull)
                    .flatMap(transformer -> transformerOutputColumns(transformer).stream())
                    .forEach(columns::add);
        }
        return List.copyOf(columns);
    }

    private TransformationImpact transformationImpact(PreviewValidationRequestDTO request) {
        boolean structuralChange = SheetMergePlan.requested(request.getMergeConfig())
                || request.getPivotConfig() != null
                && request.getPivotConfig().getValueColumnIndex() != null
                && !request.getPivotConfig().getValueColumnIndex().isEmpty();
        Set<String> columns = new LinkedHashSet<>();
        boolean allColumns = structuralChange;
        boolean hasTransformers = false;
        if (request.getTransformer() != null) {
            for (ConnectorTransformerDTO transformer : request.getTransformer()) {
                if (transformer == null) {
                    continue;
                }
                hasTransformers = true;
                if (transformer.isAppBased()) {
                    allColumns = true;
                }
                columns.addAll(transformerOutputColumns(transformer));
            }
        }
        return new TransformationImpact(
                structuralChange,
                allColumns,
                hasTransformers,
                Set.copyOf(columns)
        );
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private void addColumn(Set<String> columns, String column) {
        if (hasText(column)) {
            columns.add(column.trim());
        }
    }

    private PreviewValidationResponseDTO validateProfile(
            Long cohortId,
            ColumnProfile profile,
            ConnectorMappingDTO mapping,
            Map<String, PreviewValidationRequestElementDTO> elementByMapping,
            ColumnWarningContext warningContext
    ) {
        PreviewValidationResponseDTO response = new PreviewValidationResponseDTO();
        response.setColumn(profile.getName());
        response.setChecks(values(profile).stream()
                .map(value -> validateValue(cohortId, value, mapping, elementByMapping))
                .toList());
        response.setWarnings(warningContext.warningsFor(profile.getName()));
        return response;
    }

    private PreviewValidationResponseElementDTO validateValue(
            Long cohortId,
            String value,
            ConnectorMappingDTO mapping,
            Map<String, PreviewValidationRequestElementDTO> elementByMapping
    ) {
        PreviewValidationResponseElementDTO check = new PreviewValidationResponseElementDTO();
        check.setValue(value);
        check.setMapped(mapping != null);

        if (mapping == null) {
            check.setValidated(false);
            check.setResult(null);
            return check;
        }

        PreviewValidationRequestElementDTO element = elementByMapping.get(mapping.getMapping());
        Long schemaId = mapping.getSchemaId() != null
                ? mapping.getSchemaId()
                : element == null ? null : element.getSchemaId();
        ConnectorValidationResultDTO result = validationBO.checkValidations(
                cohortId,
                value,
                schemaId,
                mapping.getMapping(),
                null
        );
        check.setValidated(true);
        check.setResult(result);
        return check;
    }

    private Map<String, ConnectorMappingDTO> mappingByColumn(List<ConnectorMappingDTO> schemaMapping) {
        Map<String, ConnectorMappingDTO> result = new LinkedHashMap<>();
        if (schemaMapping != null) {
            for (ConnectorMappingDTO mapping : schemaMapping) {
                if (mapping != null && mapping.getColumn() != null && !mapping.getColumn().isBlank()) {
                    result.putIfAbsent(mapping.getColumn(), mapping);
                }
            }
        }
        return result;
    }

    private Map<String, PreviewValidationRequestElementDTO> elementByMapping(
            List<PreviewValidationRequestElementDTO> elements
    ) {
        Map<String, PreviewValidationRequestElementDTO> result = new LinkedHashMap<>();
        if (elements != null) {
            for (PreviewValidationRequestElementDTO element : elements) {
                if (element != null && element.getMapping() != null && !element.getMapping().isBlank()) {
                    result.putIfAbsent(element.getMapping(), element);
                }
            }
        }
        return result;
    }

    public Map<Object, String> rejectedValues(List<Map<String, Object>> rows, String column,
                                              Long schemaId, DataTypeNodeDTO dataType) {
        if (column == null || rows.stream().noneMatch(row -> row.containsKey(column))) {
            return null;
        }
        try (TableData data = new TableData(new ArrayList<>(List.of(column)), rows, null)) {
            return profileBO.profiles(data).stream()
                    .findFirst()
                    .map(profile -> rejectedValues(profile, schemaId, dataType))
                    .orElse(Map.of("", "the values of this column could not be profiled"));
        }
    }

    public Map<Object, String> rejectedValues(ColumnProfile profile, Long schemaId, DataTypeNodeDTO dataType) {
        return validationBO.rejections(values(profile), schemaId, dataType);
    }

    public List<String> values(ColumnProfile profile) {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        if (isNumeric(profile)) {
            // For numeric columns testing the representative boundaries (min, mean, max)
            // is enough - iterating over every distinct value adds no validation coverage.
            addNumericValue(values, profile.getType(), profile.getMin());
            addNumericValue(values, profile.getType(), profile.getMean());
            addNumericValue(values, profile.getType(), profile.getMax());
            // The type is the one of most values, so entries like '?' or 'V45' can still be in the column
            Optional.ofNullable(profile.getValueCounts() != null ? profile.getValueCounts() : profile.getTopCategories())
                    .ifPresent(counts -> addCategoricalValues(values, counts.stream()
                            .filter(entry -> entry != null && !StringUtils.isBlank(entry.getKey())
                                    && !NumberUtils.isCreatable(entry.getKey().strip()))
                            .toList()));
        } else if (profile.getValueCounts() != null) {
            addCategoricalValues(values, profile.getValueCounts());
        } else if (profile.getTopCategories() != null) {
            addCategoricalValues(values, profile.getTopCategories());
        }
        // Missingness is not a category, but it is a separate validation case: the selected schema
        // target may be required or may explicitly disallow null values.
        if (profile.getMissing() > 0) {
            values.add("");
        }
        Optional.ofNullable(profile.getMissingValues()).ifPresent(markers -> addCategoricalValues(values, markers));
        return new ArrayList<>(values);
    }

    private void addCategoricalValues(
            LinkedHashSet<String> values, List<Map.Entry<String, Integer>> distinctValues) {
        // Cap high-cardinality columns: value counts are ordered by frequency, so the first entries
        // are the most representative sample. Blank/empty values are added once from the profile's
        // missing counter below instead of being treated as a category.
        distinctValues.stream()
                .filter(Objects::nonNull)
                .map(Map.Entry::getKey)
                .filter(key -> key != null && !key.isBlank())
                .limit(maxCategoricalValues)
                .forEach(values::add);
    }

    private boolean isNumeric(ColumnProfile profile) {
        String type = profile.getType();
        return "INTEGER".equalsIgnoreCase(type) || "NUMBER".equalsIgnoreCase(type);
    }

    private void addNumericValue(LinkedHashSet<String> values, String type, Double value) {
        if (value == null) {
            return;
        }
        if ("INTEGER".equalsIgnoreCase(type)) {
            values.add(Long.toString(Math.round(value)));
        } else {
            values.add(Double.toString(value));
        }
    }

    /**
     * Precomputes, from the mapping and transformer config, which columns should raise warnings and
     * why. See {@link PreviewValidationWarningType}.
     */
    private ColumnWarningContext buildWarningContext(
            List<ConnectorMappingDTO> schemaMapping, List<ConnectorTransformerDTO> transformers,
            Supplier<TransformedPreviewSample> codeSample) {
        Set<String> transformerOutputs = new HashSet<>();
        Map<String, Integer> appTransformerOutputs = new HashMap<>();
        Set<Integer> codeSteps = new HashSet<>();
        if (transformers != null) {
            for (int index = 0; index < transformers.size(); index++) {
                int step = index + 1;
                ConnectorTransformerDTO transformer = transformers.get(index);
                if (transformer == null) {
                    continue;
                }
                Set<String> outputs = transformerOutputColumns(transformer);
                transformerOutputs.addAll(outputs);
                if (transformer.isAppBased()) {
                    outputs.forEach(output -> appTransformerOutputs.put(output, step));
                    if (transformer.isCodeTransformer()) {
                        codeSteps.add(step);
                    }
                }
            }
        }

        Map<String, Integer> referenceCount = new HashMap<>();
        Set<String> keyColumns = new HashSet<>();
        if (schemaMapping != null) {
            for (ConnectorMappingDTO mapping : schemaMapping) {
                if (mapping == null) {
                    continue;
                }
                countReference(referenceCount, mapping.getColumn());
                ConnectorValueMappingConfigDTO valueMapping = mapping.getValueMappingConfig();
                if (valueMapping != null) {
                    countReference(referenceCount, valueMapping.getMappingColumn());
                    countReference(referenceCount, valueMapping.getValueColumn());
                    if (valueMapping.getMappingColumn() != null) {
                        keyColumns.add(valueMapping.getMappingColumn());
                    }
                }
            }
        }

        return new ColumnWarningContext(transformerOutputs, appTransformerOutputs, codeSteps, codeSample, referenceCount, keyColumns);
    }

    private Set<String> transformerOutputColumns(ConnectorTransformerDTO transformer) {
        Set<String> columns = new HashSet<>();
        if (transformer.getColumn() != null) {
            for (String column : transformer.getColumn().split(",")) {
                if (!column.isBlank()) {
                    columns.add(column.trim());
                }
            }
        }
        if (transformer.getReturnMapping() != null) {
            for (Object value : transformer.getReturnMapping().values()) {
                if (value != null && !String.valueOf(value).isBlank()) {
                    columns.add(String.valueOf(value).trim());
                }
            }
        }
        return columns;
    }

    private void countReference(Map<String, Integer> referenceCount, String column) {
        if (column != null && !column.isBlank()) {
            referenceCount.merge(column, 1, Integer::sum);
        }
    }

    private record TransformationImpact(
            boolean structuralChange,
            boolean allColumns,
            boolean hasTransformers,
            Set<String> columns
    ) {
    }

    /**
     * Holds the precomputed warning inputs and derives per-column warnings on demand.
     */
    private record ColumnWarningContext(
            Set<String> transformerOutputs,
            Map<String, Integer> appTransformerOutputs,
            Set<Integer> codeSteps,
            Supplier<TransformedPreviewSample> codeSample,
            Map<String, Integer> referenceCount,
            Set<String> keyColumns
    ) {
        List<PreviewValidationWarningDTO> warningsFor(String column) {
            List<PreviewValidationWarningDTO> warnings = new ArrayList<>();

            Integer appStep = appTransformerOutputs.get(column);
            if (appStep != null) {
                TransformedPreviewSample sample = codeSample.get();
                boolean applied = codeSteps.contains(appStep) && sample != null && sample.applied(appStep);
                if (!applied) {
                    String reason = sample == null ? null : sample.reasonFor(appStep).orElse(null);
                    warnings.add(new PreviewValidationWarningDTO(
                            PreviewValidationWarningType.APP_TRANSFORMER_OUTPUT,
                            "Column '" + column + "' is produced by an app-based transformer, so its "
                                    + "categories cannot be computed here. Add expected values manually."
                                    + (reason == null ? "" : " " + reason)));
                }
            }
            if (keyColumns.contains(column) && transformerOutputs.contains(column)) {
                warnings.add(new PreviewValidationWarningDTO(
                        PreviewValidationWarningType.TRANSFORMED_MAPPING_KEY,
                        "Column '" + column + "' is created or overwritten by a transformer and also "
                                + "used as a mapping key. Its categories may be unreliable."));
            }
            if (referenceCount.getOrDefault(column, 0) > 1) {
                warnings.add(new PreviewValidationWarningDTO(
                        PreviewValidationWarningType.MULTIPLE_MAPPING_KEYS,
                        "Column '" + column + "' is referenced by more than one mapping key."));
            }
            return warnings.isEmpty() ? null : warnings;
        }
    }
}
