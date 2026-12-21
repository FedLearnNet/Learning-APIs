package bio.cosy.feddb.core.services.orch.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class RegistryRepositoryDTO {
    private String name;
    private List<String> tags;
}
