package bio.cosy.feddb.core.services.orch.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OpenRunsDTO {

    private List<String> containerIds = new ArrayList<>();

    // attempts whose start response may still be on its way
    private List<Long> executionAttemptIds = new ArrayList<>();
}
