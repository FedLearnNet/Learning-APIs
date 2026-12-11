package bio.cosy.feddb.local.api.importer.run.patientlog;

import bio.cosy.feddb.core.base.BaseBo;
import bio.cosy.feddb.core.base.PagedResponse;
import bio.cosy.feddb.core.base.sort.SortDirectionEnum;
import io.quarkus.panache.common.Page;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;

import java.util.List;

@ApplicationScoped
public class ConnectorRunPatientLogBO extends BaseBo<ConnectorRunPatientLogDTO, ConnectorRunPatientLogEntity, ConnectorRunPatientLogAO, ConnectorRunPatientLogMapper> {

    private static final int MAX_PAGE_SIZE = 100;

    @Transactional
    public void createLog(String message, Long runId, ConnectorRunPatientLogType logType) {
        createPatientError(ConnectorRunPatientLogDTO.patientError(runId, logType, null, null, null, null, null, message));
    }

    @Transactional
    public void createPatientError(ConnectorRunPatientLogDTO error) {
        Log.debugf("RUN: %d -> log_type: %s -> LOG: %s", error.getRunId(), error.getLogType(), error.getMessage());
        if (error.getLevel() == null) {
            error.setLevel("ERROR");
        }
        create(error);
    }

    public long countPatientErrors(Long runId) {
        return ao.countPatientErrors(runId);
    }

    public PagedResponse<PatientErrorGroupDTO> getPatientErrorGroups(Long runId, int page, int size,
                                                                     SortDirectionEnum direction) {
        int safePage = Math.max(page, 0);
        int safeSize = clampPageSize(size);
        PagedResponse<PatientErrorGroupDTO> response = new PagedResponse<>(
                ao.findPatientErrorGroups(runId, safePage, safeSize, direction == null ? SortDirectionEnum.DESC : direction),
                safePage, safeSize);
        response.setTotalCount(ao.countPatientErrorGroups(runId));
        return response;
    }

    public PagedResponse<ConnectorRunPatientLogDTO> getPatientErrorGroupErrors(Long runId, Long groupId, int page,
                                                                               int size, String patient) {
        ConnectorRunPatientLogEntity anchor = ao.findByIdOptional(groupId)
                .filter(row -> row.getRun() != null && runId.equals(row.getRun().getId()))
                .filter(row -> row.getPatientId() != null && !"Unknown".equals(row.getPatientId()))
                .orElseThrow(() -> new NotFoundException("Patient error group not found"));
        int safePage = Math.max(page, 0);
        int safeSize = clampPageSize(size);
        var query = ao.findGroupErrors(runId, anchor, patient).page(Page.of(safePage, safeSize));
        PagedResponse<ConnectorRunPatientLogDTO> response =
                new PagedResponse<>(mapper.entitiesToDtos(query.list()), safePage, safeSize);
        response.setTotalCount(query.count());
        return response;
    }

    private static int clampPageSize(int size) {
        return Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
    }

    public List<ConnectorRunPatientLogDTO> getByRunId(Long runId, String logType, String patientFilter) {
        ConnectorRunPatientLogType type = parseLogType(logType);
        List<ConnectorRunPatientLogEntity> entities;

        if (type != null && patientFilter != null) {
            entities = "yes".equalsIgnoreCase(patientFilter)
                    ? ao.findByRunIdAndTypeWithPatient(runId, type)
                    : ao.findByRunIdAndTypeWithoutPatient(runId, type);
        } else if (type != null) {
            entities = ao.findByRunIdAndType(runId, type);
        } else if (patientFilter != null) {
            entities = "yes".equalsIgnoreCase(patientFilter)
                    ? ao.findByRunIdWithPatient(runId)
                    : ao.findByRunIdWithoutPatient(runId);
        } else {
            entities = ao.findByRunId(runId);
        }

        return mapper.entitiesToDtos(entities);
    }

    private ConnectorRunPatientLogType parseLogType(String logType) {
        if (logType == null || logType.isBlank()) {
            return null;
        }
        try {
            return ConnectorRunPatientLogType.valueOf(logType.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
