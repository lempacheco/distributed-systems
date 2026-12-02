package sd.common;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Payload encoding (the data field of a Frame).
 *
 *   SUBMETER / RESULTADO : writeInt(n) + n × writeUTF   (same format as the agent)
 *   ERRO                 : writeUTF(message)
 */
public class Message {

    private Message() {}

    public static byte[] encodeStrings(List<String> list) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeInt(list.size());
            for (String s : list) {
                out.writeUTF(s);
            }
            out.flush();
            return bos.toByteArray();
        } catch (IOException e) {
            // writing to memory never fails
            throw new RuntimeException(e);
        }
    }

    public static List<String> decodeStrings(byte[] data) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        int n = in.readInt();
        if (n < 0) {
            throw new IOException("invalid number of strings: " + n);
        }
        List<String> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(in.readUTF());
        }
        return list;
    }

    public static byte[] encodeText(String s) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeUTF(s);
            out.flush();
            return bos.toByteArray();
        } catch (IOException e) {
            // writing to memory never fails
            throw new RuntimeException(e);
        }
    }

    public static String decodeText(byte[] data) throws IOException {
        return new DataInputStream(new ByteArrayInputStream(data)).readUTF();
    }
}
