package bio.cosy.feddb.local.api.importer.run.patientlog;

import bio.cosy.feddb.core.base.BaseBo;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;

@ApplicationScoped
public class ConnectorRunPatientLogBO extends BaseBo<ConnectorRunPatientLogDTO, ConnectorRunPatientLogEntity, ConnectorRunPatientLogAO, ConnectorRunPatientLogMapper> {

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
