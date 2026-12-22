package bio.cosy.feddb.core.helper;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DecodedFile {
    private String fileName;
    private byte[] content;
}
