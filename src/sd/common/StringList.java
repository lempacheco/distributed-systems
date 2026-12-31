package sd.common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class StringList extends ArrayList<String> implements Message {
    public static final int MAX_BYTES = 65535;

    public StringList() {}

    public StringList(List<String> strings) {
        super(strings);
    }

    @Override
    public void serialize(DataOutputStream out) throws IOException {
        out.writeInt(size());
        for (String s : this)
            out.writeUTF(s);
    }

    public static StringList deserialize(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0) throw new IOException("invalid number of strings: " + n);

        StringList list = new StringList();
        for (int i = 0; i < n; i++)
            list.add(in.readUTF());
        return list;
    }

    public static int utfLength(String s) {
        int bytes = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0001 && c <= 0x007F) bytes += 1;
            else if (c <= 0x07FF) bytes += 2;
            else bytes += 3;
        }
        return bytes;
    }
}
