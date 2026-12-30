package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class Login implements Message {
    private final String name;
    private final String password;

    public Login(String name, String password) {
        this.name = name;
        this.password = password;
    }

    public String name() { return name; }
    public String password() { return password; }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeUTF(name);
        out.writeUTF(password);
    }

    public static Login deserialize(DataInputStream in) throws IOException {
        String name = in.readUTF();
        String password = in.readUTF();
        return new Login(name, password);
    }
}
