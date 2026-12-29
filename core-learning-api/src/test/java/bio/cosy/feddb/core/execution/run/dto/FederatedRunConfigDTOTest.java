package bio.cosy.feddb.core.execution.run.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FederatedRunConfigDTOTest {

    /** A config stored before a field was removed, here the relay's Flower address, is still read. */
    @Test
    void aStoredConfigWithARemovedFieldIsStillRead() throws Exception {
        FederatedRunConfigDTO config = new ObjectMapper().readValue(
                "{\"flowerRunId\":\"run-1\",\"flowerRelayAddress\":\"platform.example:9142\"}", FederatedRunConfigDTO.class);

        assertEquals("run-1", config.getFlower().getRunId());
    }

    /** The Flower part is a nested object in Java only: the app and the stored configs keep the flat JSON. */
    @Test
    void theFlowerPartStaysTopLevelInTheJson() throws Exception {
        FederatedRunConfigDTO config = new FederatedRunConfigDTO();
        config.setChannel("channel-1");
        config.getFlower().setRunId("run-1");
        config.getFlower().setSuperlinkAddress("controller:8100");

        JsonNode json = new ObjectMapper().valueToTree(config);

        assertEquals("run-1", json.get("flowerRunId").asText());
        assertEquals("controller:8100", json.get("superlinkAddress").asText());
        assertFalse(json.has("flower"));
        FederatedRunConfigDTO read = new ObjectMapper().treeToValue(json, FederatedRunConfigDTO.class);
        assertEquals(config, read);
    }
}
