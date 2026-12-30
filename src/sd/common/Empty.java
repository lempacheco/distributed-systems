package sd.common;

import java.io.DataOutputStream;

public class Empty implements Message {

    @Override
    public void serialize(DataOutputStream out) {}
}
