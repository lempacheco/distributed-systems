package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class Text implements Message {
    private final String text;

    public Text(String text) {
        this.text = text;
    }

    public String text() { return text; }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeUTF(text);
    }

    public static Text deserialize(DataInputStream in) throws IOException {
        return new Text(in.readUTF());
    }
}
