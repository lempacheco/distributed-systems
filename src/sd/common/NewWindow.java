package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class NewWindow implements Message {
    private final boolean institution;
    private final String name;

    public NewWindow(boolean institution, String name) {
        this.institution = institution;
        this.name = name;
    }

    public boolean isInstitution() { return institution; }
    public String name() { return name; }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeBoolean(institution);
        out.writeUTF(name);
    }

    public static NewWindow deserialize(DataInputStream in) throws IOException {
        boolean institution = in.readBoolean();
        String name = in.readUTF();
        return new NewWindow(institution, name);
    }
}
