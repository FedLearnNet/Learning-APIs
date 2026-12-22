package bio.cosy.feddb.local.api.importer.transformer;

import bio.cosy.feddb.local.api.importer.connector.ConnectorDTO;
import bio.cosy.feddb.local.api.importer.connector.ConnectorHelper;
import bio.cosy.feddb.local.api.importer.files.table.TableDataGroup;
import bio.cosy.feddb.local.api.importer.run.AppTransformerSessionFailure;
import bio.cosy.feddb.local.api.importer.run.ConnectorRunDTO;
import bio.cosy.feddb.local.api.importer.transformer.pojo.PatientResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.*;

/**
 * Batches only remote stages. Built-ins, failures, mapping and loads retain patient boundaries.
 */
@ApplicationScoped
public class ConnectorTransformerBatchBO {
    @Inject
    ConnectorTransformationBO transformationBO;

    @Inject
    AppTransformerSessionBO sessionBO;

    @Inject
    AppTransformerBatchBO batchBO;

    static Map<String, List<Map<String, Object>>> splitOutput(List<TableDataGroup> patients,
                                                              List<Map<String, Object>> output, String patientColumn, ConnectorTransformerDTO stage) {
        Map<String, List<Map<String, Object>>> byPatient = new LinkedHashMap<>();
        patients.forEach(patient -> byPatient.put(patient.getKey(), new ArrayList<>()));
        // Preserve support for older tools returning only rewritten columns when explicitly run alone.
        if (patients.size() == 1) {
            byPatient.put(patients.getFirst().getKey(), ConnectorHelper.mergeRows(patients.getFirst().getRows(), output, stage));
            return byPatient;
        }
        for (Map<String, Object> row : output) {
            String key = patientId(row, patientColumn);
            if (key == null || !byPatient.containsKey(key)) {
                throw new AppTransformerSessionFailure("App transformer '" + stage.getAppImage()
                        + "' returned a missing or unexpected patient id in column '" + patientColumn
                        + "'. Batched tools must preserve patient ids; use app-transform-batch-patients=1 for legacy tools.");
            }
            byPatient.get(key).add(row);
        }
        // Never merge different patients by position. Within a patient this retains the existing
        // partial-column output contract; standard Tool API transformers return complete rows.
        patients.forEach(patient -> byPatient.put(patient.getKey(),
                ConnectorHelper.mergeRows(patient.getRows(), byPatient.get(patient.getKey()), stage)));
        return byPatient;
    }

    private static String patientId(Map<String, Object> row, String column) {
        Object value = row == null ? null : row.get(column);
        return value == null ? null : String.valueOf(value);
    }

    public List<PatientResult> transform(ConnectorDTO connector, ConnectorRunDTO run,
                                         List<TableDataGroup> groups, String patientColumn) throws Exception {
        List<PatientResult> patients = groups.stream()
                .map(group -> new PatientResult(group, new ArrayList<>(group.getRows()), null, null))
                .toList();
        List<ConnectorTransformerDTO> stages = connector.getTransformer();
        for (int index = 0; index < stages.size(); index++) {
            ConnectorTransformerDTO stage = stages.get(index);
            long step = index + 1L;
            if (stage.isAppBased()) {
                patients = applyApp(stage, run, patients, patientColumn, step);
            } else {
                List<PatientResult> next = new ArrayList<>(patients.size());
                for (PatientResult patient : patients) {
                    if (patient.getFailure() != null || patient.getRows().isEmpty()) {
                        next.add(patient);
                        continue;
                    }
                    ConnectorRunDTO worker = run.createPatientWorker();
                    worker.setCurrentTransformingStep(step);
                    try {
                        List<Map<String, Object>> rows = transformationBO.applyTransformation(stage, worker, patient.getRows());
                        if (rows == null) {
                            throw new IllegalStateException("Transformation returned null");
                        }
                        next.add(new PatientResult(patient.getSource(), rows, step, null));
                    } catch (RuntimeException e) {
                        next.add(new PatientResult(patient.getSource(), patient.getRows(), step, e));
                    }
                }
                patients = next;
            }
        }
        return patients;
    }

    private List<PatientResult> applyApp(ConnectorTransformerDTO stage, ConnectorRunDTO run,
                                         List<PatientResult> patients, String patientColumn, long step) throws Exception {
        Map<String, PatientResult> active = new LinkedHashMap<>();
        for (PatientResult patient : patients) {
            if (patient.getFailure() == null && !patient.getRows().isEmpty()) {
                active.put(patient.getSource().getKey(), patient);
            }
        }
        Iterator<PatientResult> iterator = active.values().iterator();
        // A built-in may intentionally rewrite/remove the external id. Such rows retain their
        // original patient worker, but cannot safely be regrouped from multi-patient app output.
        boolean identifiable = active.values().stream().allMatch(patient -> patient.getRows().stream()
                .allMatch(row -> patient.getSource().getKey().equals(patientId(row, patientColumn))));
        AppTransformerBatchBO.Reader reader = batchBO.reader(() -> {
            if (!iterator.hasNext()) {
                return null;
            }
            PatientResult patient = iterator.next();
            return new TableDataGroup(patient.getSource().getKey(), patient.getRows());
        }, stage, identifiable);
        Map<String, List<Map<String, Object>>> transformed = new LinkedHashMap<>();
        List<TableDataGroup> batch;
        while (!(batch = reader.nextBatch()).isEmpty()) {
            List<Map<String, Object>> input = new ArrayList<>();
            for (TableDataGroup patient : batch) {
                for (Map<String, Object> row : patient.getRows()) {
                    if (batch.size() > 1 && !patient.getKey().equals(patientId(row, patientColumn))) {
                        throw new AppTransformerSessionFailure("App transformer '" + stage.getAppImage()
                                + "' cannot batch rows whose patient id column '" + patientColumn
                                + "' was removed or changed by an earlier step");
                    }
                    input.add(row);
                }
            }
            List<Map<String, Object>> output = sessionBO.transformBatch(run.getId(), stage, input);
            transformed.putAll(splitOutput(batch, output, patientColumn, stage));
        }
        return patients.stream().map(patient -> transformed.containsKey(patient.getSource().getKey())
                ? new PatientResult(patient.getSource(), transformed.get(patient.getSource().getKey()), step, null)
                : patient).toList();
    }
}
