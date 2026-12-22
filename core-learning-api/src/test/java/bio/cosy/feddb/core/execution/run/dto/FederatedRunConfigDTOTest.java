package bio.cosy.feddb.core.execution.run.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FederatedRunConfigDTOTest {

    /** A config stored before a field was removed, here the relay's Flower address, is still read. */
    @Test
    void aStoredConfigWithARemovedFieldIsStillRead() throws Exception {
        FederatedRunConfigDTO config = new ObjectMapper().readValue(
                "{\"flowerRunId\":\"run-1\",\"flowerRelayAddress\":\"platform.example:9142\"}", FederatedRunConfigDTO.class);

        assertEquals("run-1", config.getFlowerRunId());
    }
}
