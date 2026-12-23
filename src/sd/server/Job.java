package sd.server;

import java.util.ArrayList;
import java.util.List;

import sd.common.Message;
import sd.common.MessageType;
import sd.common.TaggedConnection.Frame;

public class Job {
    private final String type;
    private final List<String> input;
    private final int tag;
    private final ClientWriter client;

    public Job (String type, List<String> input, int tag, ClientWriter client) {
        this.type = type;
        this.input = input;
        this.tag = tag;
        this.client = client;
    }

    public String getType() {
        return this.type;
    }

    public List<String> getInput() {
        return new ArrayList<>(this.input);
    }

    public void success (List<String> output) {
        this.client.enqueue(new Frame(this.tag, MessageType.RESULTADO.code, Message.encodeStrings(output)));
    }

    public void error (String err) {
        this.client.enqueue(new Frame(this.tag, MessageType.ERRO.code, Message.encodeText(err)));
    }
}
