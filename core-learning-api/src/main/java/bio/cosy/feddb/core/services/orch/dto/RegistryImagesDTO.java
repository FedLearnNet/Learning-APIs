package bio.cosy.feddb.core.services.orch.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class RegistryImagesDTO {
    private String registry;
    private List<RegistryRepositoryDTO> repositories;
}
