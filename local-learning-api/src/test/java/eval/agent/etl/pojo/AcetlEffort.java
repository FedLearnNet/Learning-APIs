package eval.agent.etl.pojo;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class AcetlEffort {
    private String node;
    private long durationMs;
    private int modelCalls;
    private int questions;
    // Chains and code checked by the validator
    private int validations;
    // direct, built-in, store tool, saved code, new code or not found
    private String source;

    public AcetlEffort(String node) {
        this.node = node;
    }
}
