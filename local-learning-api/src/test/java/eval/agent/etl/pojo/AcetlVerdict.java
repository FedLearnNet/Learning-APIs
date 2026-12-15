package eval.agent.etl.pojo;

public enum AcetlVerdict {
    // Mapped from one of the listed columns
    CORRECT,
    // Mapped, but from other columns
    WRONG_COLUMN,
    // Listed, but not mapped
    MISSED,
    // Mapped, but the ground truth lists nothing
    EXTRA,
    // Neither listed nor mapped
    EMPTY
}
