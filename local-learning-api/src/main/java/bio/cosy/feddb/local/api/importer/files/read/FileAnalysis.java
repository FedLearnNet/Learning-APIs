package bio.cosy.feddb.local.api.importer.files.read;

import bio.cosy.feddb.local.api.importer.files.ConnectorFileUploadInfoDTO;
import bio.cosy.feddb.local.api.importer.files.table.TableSample;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class FileAnalysis {
    private List<ConnectorFileUploadInfoDTO> uploadInfo;
    private Map<String, TableSample> previewData;
}
