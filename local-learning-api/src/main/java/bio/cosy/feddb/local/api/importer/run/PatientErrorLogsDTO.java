package bio.cosy.feddb.local.api.importer.run;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class PatientErrorLogsDTO {
    private String message;
    private String externalPatientId;
    private boolean updated = false;
    // if not set, no changes were made to this patient
    // updated includes if new data entries were added
    private List<RunErrorFieldLogDTO> errorFields = new ArrayList<>();
}
