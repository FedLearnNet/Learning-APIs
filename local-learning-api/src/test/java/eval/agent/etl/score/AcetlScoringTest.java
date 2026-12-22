package eval.agent.etl.score;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A mapping path names its field of the ground truth with or without the schema root and tables before it.
 */
class AcetlScoringTest {

    @Test
    void namesTheFieldOfAMappingPath() {
        assertEquals("age_at_diagnosis", AcetlScoring.target("GDC.age_at_diagnosis", Set.of("age_at_diagnosis")));
        assertEquals("Demographics.Age", AcetlScoring.target("Demographics.Age", Set.of("Demographics.Age", "Age")));
    }

    @Test
    void namesTheFieldWithItsTable() {
        // OMOP tables share fields like person_id, so the Synthea ground truth names a field with its table
        assertEquals("visit_occurrence.person_id", AcetlScoring.target("2026-10synthea_omop_schema.visit_occurrence.person_id",
                Set.of("person.person_id", "visit_occurrence.person_id")));
    }

    @Test
    void keepsThePathOfAFieldTheTruthDoesNotList() {
        assertEquals("GDC.tumor_grade", AcetlScoring.target("GDC.tumor_grade", Set.of("grade")));
    }
}
