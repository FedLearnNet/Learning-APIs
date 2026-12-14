package bio.cosy.feddb.core.services.orch.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// one runtime specific row of the admin dashboard, grouped by section
@Data
@AllArgsConstructor
@NoArgsConstructor
public class ContainerRuntimeDetailDTO {

    private String section;

    private String label;

    private String value;
}
