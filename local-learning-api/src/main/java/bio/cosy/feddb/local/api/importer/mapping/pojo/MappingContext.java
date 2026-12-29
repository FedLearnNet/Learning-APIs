package bio.cosy.feddb.local.api.importer.mapping.pojo;

import bio.cosy.feddb.core.api.datamodler.datatype.DataTypeNodeDTO;
import bio.cosy.feddb.local.api.importer.mapping.ConnectorMappingDTO;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

// Reusable lookup tables built once per run and shared across all patient groups.
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MappingContext {
    private String externalIdColumn;
    private Map<String, ConnectorMappingDTO> mappingByColumn;
    private Map<Long, ConnectorMappingDTO> mappingBySchemaId;
    private Map<Long, DataTypeNodeDTO> validationNodeBySchemaId;
    private List<ConnectorMappingDTO> advancedMappings;
}
