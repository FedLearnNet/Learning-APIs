package bio.cosy.feddb.core.api.model.workflow.chat;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class HumanInTheLoopDTO {
    private String question;
    private String answer;

    private Date timestamp;

    private HumanInTheLoopType type = HumanInTheLoopType.TEXT;
    private List<String> options;

    public HumanInTheLoopDTO(String message) {
        this(message, null, new Date(), HumanInTheLoopType.TEXT, null);
    }

    public HumanInTheLoopDTO(String question, HumanInTheLoopType type, List<String> options) {
        this(question, null, new Date(), type, options);
    }

    public HumanInTheLoopDTO(String question, String answer) {
        this(question, answer, new Date(), HumanInTheLoopType.TEXT, null);
    }
}
