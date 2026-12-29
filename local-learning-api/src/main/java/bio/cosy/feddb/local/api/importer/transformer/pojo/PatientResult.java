package bio.cosy.feddb.local.api.importer.transformer.pojo;

import bio.cosy.feddb.local.api.importer.files.table.TableDataGroup;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PatientResult {
    private TableDataGroup source;
    private List<Map<String, Object>> rows;
    private Long step;
    private RuntimeException failure;
}
