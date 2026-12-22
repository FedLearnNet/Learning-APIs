package bio.cosy.feddb.local.api.cohort.statistics.entry;

import bio.cosy.feddb.core.base.BaseDTO;
import bio.cosy.feddb.local.api.cohort.statistics.entry.config.CustomStatisticConfig;
import lombok.Data;
import lombok.EqualsAndHashCode;
import tools.jackson.databind.JsonNode;

@EqualsAndHashCode(callSuper = true)
@Data
public class CustomStatisticDTO extends BaseDTO {
    private Long dashboardId;
    private String name;
    private CustomStatisticType type;
    private CustomStatisticConfig config;
    private JsonNode data;
    private Integer sortOrder;
}
