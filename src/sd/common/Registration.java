package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class Registration implements Message {
    private final String name;
    private final String password;
    private final String institution;

    public Registration(String name, String password, String institution) {
        this.name = name;
        this.password = password;
        this.institution = institution;
    }

    public String name() { return name; }
    public String password() { return password; }
    public String institution() { return institution; }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeUTF(name);
        out.writeUTF(password);
        out.writeUTF(institution);
    }

    public static Registration deserialize(DataInputStream in) throws IOException {
        String name = in.readUTF();
        String password = in.readUTF();
        String institution = in.readUTF();
        return new Registration(name, password, institution);
    }
}
