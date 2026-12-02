package sd.server;

import java.io.IOException;
import java.util.List;

import sd.common.Message;
import sd.common.MessageType;
import sd.common.TaggedConnection.Frame;

/**
 * Handles one SUBMETER request in its own thread.
 */
class SubmitTask implements Runnable {

    private final Frame request;
    private final ClientWriter writer;
    private final AgentConnection agent;

    SubmitTask(Frame request, ClientWriter writer, AgentConnection agent) {
        this.request = request;
        this.writer = writer;
        this.agent = agent;
    }

    @Override
    public void run() {
        Frame reply;
        try {
            reply = process();
        } catch (RuntimeException e) {
            reply = error("internal server error");
        }
        writer.enqueue(reply);
    }

    private Frame process() {
        List<String> input;
        try {
            input = Message.decodeStrings(request.data);
        } catch (IOException e) {
            return error("malformed SUBMETER request");
        }

        List<String> output;
        try {
            output = agent.call(input);
        } catch (IOException e) {
            return error("agent failure " + agent + ": " + describe(e));
        }

        return result(output);
    }

    private Frame result(List<String> output) {
        return new Frame(request.tag, MessageType.RESULTADO.code, Message.encodeStrings(output));
    }

    private Frame error(String reason) {
        return new Frame(request.tag, MessageType.ERRO.code, Message.encodeText(reason));
    }

    private String describe(Exception e) {
        if (e.getMessage() != null) {
            return e.getMessage();
        } else {
            return e.getClass().getSimpleName();
        }
    }
}
