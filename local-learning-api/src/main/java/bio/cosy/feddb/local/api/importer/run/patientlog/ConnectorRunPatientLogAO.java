package bio.cosy.feddb.local.api.importer.run.patientlog;

import bio.cosy.feddb.core.api.datamodler.validation.ValidationErrorKind;
import bio.cosy.feddb.core.base.sort.SortDirectionEnum;
import io.quarkus.hibernate.orm.panache.PanacheQuery;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class ConnectorRunPatientLogAO implements PanacheRepository<ConnectorRunPatientLogEntity> {

    /** Patient errors of a run: rows with a patient id, excluding the "Unknown" patient (rows without an external id). */
    public long countPatientErrors(Long runId) {
        return count("run.id = ?1 and patientId is not null and patientId != 'Unknown'", runId);
    }

    public List<ConnectorRunPatientLogEntity> findByRunId(Long runId) {
        return list("run.id", runId);
    }

    public List<ConnectorRunPatientLogEntity> findByRunIdAndType(Long runId, ConnectorRunPatientLogType logType) {
        return list("run.id = ?1 and logType = ?2", runId, logType);
    }

    public List<ConnectorRunPatientLogEntity> findByRunIdWithPatient(Long runId) {
        return list("run.id = ?1 and patientId is not null and patientId != 'Unknown'", runId);
    }

    public List<ConnectorRunPatientLogEntity> findByRunIdWithoutPatient(Long runId) {
        return list("run.id = ?1 and (patientId is null or patientId = 'Unknown')", runId);
    }

    public List<ConnectorRunPatientLogEntity> findByRunIdAndTypeWithPatient(Long runId, ConnectorRunPatientLogType logType) {
        return list("run.id = ?1 and logType = ?2 and patientId is not null and patientId != 'Unknown'",
                runId, logType);
    }

    public List<ConnectorRunPatientLogEntity> findByRunIdAndTypeWithoutPatient(Long runId, ConnectorRunPatientLogType logType) {
        return list("run.id = ?1 and logType = ?2 and (patientId is null or patientId = 'Unknown')",
                runId, logType);
    }

    // Rows of the same schema node, kind and given value form one group. Rows without a kind (written before
    // kinds existed) or without a node have nothing to group by but their message.
    private static final String GROUP_SOURCE = """
            FROM connector_run_error_logs l
            WHERE l.run_id = :runId AND l.patient_id IS NOT NULL AND l.patient_id <> 'Unknown'
            GROUP BY l.schema_node_id, l.error_kind, l.given_value,
                     CASE WHEN l.error_kind IS NULL OR l.schema_node_id IS NULL THEN l.message END
            """;
    private static final String SOURCE_COLUMN_SEPARATOR = "\u001E";

    public List<PatientErrorGroupDTO> findPatientErrorGroups(Long runId, int page, int size, SortDirectionEnum direction) {
        // direction is an enum, so formatting its name into the statement cannot inject anything.
        String sql = """
                SELECT min(l.id) AS group_id, l.schema_node_id, l.error_kind, l.given_value,
                       min(l.message) AS message,
                       count(DISTINCT l.patient_id) AS affected_patients,
                       count(*) AS error_count,
                       string_agg(DISTINCT l.source_column, chr(30)) AS source_columns
                """ + GROUP_SOURCE + """
                ORDER BY affected_patients %s, error_count DESC, group_id ASC
                LIMIT :size OFFSET :offset
                """.formatted(direction.name());
        @SuppressWarnings("unchecked")
        List<Object[]> rows = getEntityManager().createNativeQuery(sql)
                .setParameter("runId", runId)
                .setParameter("size", size)
                .setParameter("offset", (long) page * size)
                .getResultList();
        List<PatientErrorGroupDTO> groups = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            PatientErrorGroupDTO group = new PatientErrorGroupDTO();
            group.setGroupId(((Number) row[0]).longValue());
            group.setSchemaNodeId(row[1] == null ? null : ((Number) row[1]).longValue());
            group.setErrorKind(row[2] == null ? null : ValidationErrorKind.valueOf((String) row[2]));
            group.setGivenValue((String) row[3]);
            group.setMessage((String) row[4]);
            group.setAffectedPatients(((Number) row[5]).longValue());
            group.setErrorCount(((Number) row[6]).longValue());
            group.setSourceColumns(row[7] == null
                    ? List.of()
                    : Arrays.stream(((String) row[7]).split(SOURCE_COLUMN_SEPARATOR)).sorted().toList());
            groups.add(group);
        }
        return groups;
    }

    public long countPatientErrorGroups(Long runId) {
        return ((Number) getEntityManager()
                .createNativeQuery("SELECT count(*) FROM (SELECT 1 " + GROUP_SOURCE + ") g")
                .setParameter("runId", runId)
                .getSingleResult()).longValue();
    }

    /** The rows of the group the anchor row belongs to, optionally only those of patients matching the search text. */
    public PanacheQuery<ConnectorRunPatientLogEntity> findGroupErrors(Long runId, ConnectorRunPatientLogEntity anchor,
                                                                     String patientSearch) {
        StringBuilder where = new StringBuilder("run.id = :runId and patientId is not null and patientId <> 'Unknown'");
        Map<String, Object> params = new HashMap<>();
        params.put("runId", runId);
        matchNullable(where, params, "schemaNodeId", anchor.getSchemaNodeId());
        matchNullable(where, params, "errorKind", anchor.getErrorKind());
        matchNullable(where, params, "givenValue", anchor.getGivenValue());
        if (anchor.getErrorKind() == null || anchor.getSchemaNodeId() == null) {
            where.append(" and message = :message");
            params.put("message", anchor.getMessage());
        }
        if (patientSearch != null && !patientSearch.isBlank()) {
            where.append(" and lower(patientId) like :patient escape '\\'");
            params.put("patient", "%" + escapeLike(patientSearch.strip().toLowerCase()) + "%");
        }
        return find(where.toString(), Sort.by("patientId").and("id"), params);
    }

    private static void matchNullable(StringBuilder where, Map<String, Object> params, String field, Object value) {
        if (value == null) {
            where.append(" and ").append(field).append(" is null");
        } else {
            where.append(" and ").append(field).append(" = :").append(field);
            params.put(field, value);
        }
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
