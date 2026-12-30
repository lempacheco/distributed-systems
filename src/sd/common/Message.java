package sd.common;

import java.io.DataOutputStream;
import java.io.IOException;

public interface Message {
    void serialize(DataOutputStream out) throws IOException;
}
