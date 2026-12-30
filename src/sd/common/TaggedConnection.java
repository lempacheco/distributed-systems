package sd.common;

import java.io.*;
import java.net.Socket;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public class TaggedConnection implements AutoCloseable {
	public static class Frame {
		public final int tag;
		public final MessageType type;
		public final Message message;
		public Frame (int tag, MessageType type, Message message) {
			this.tag = tag;
			this.type = type;
			this.message = message;
		}
	}

	private final Socket s;
	private final DataInputStream is;
	private final DataOutputStream os;
	private final Lock sndlock = new ReentrantLock();
	private final Lock rcvlock = new ReentrantLock();

	public TaggedConnection(Socket socket) throws IOException {
		this.s = socket;
		this.is = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
		this.os = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
	}

	public void send (int tag, MessageType type, Message message) throws IOException {
		sndlock.lock();
		try {
			os.writeInt(tag);
			os.writeInt(type.code);
			message.serialize(os);
			os.flush();
		} finally {
			sndlock.unlock();
		}
	}

	public void send (Frame f) throws IOException {
		send(f.tag, f.type, f.message);
	}

	public Frame receive() throws IOException {
		rcvlock.lock();
		try {
			int tag = is.readInt();

			int code = is.readInt();
			MessageType type = MessageType.fromCode(code);
			if (type == null) throw new IOException("unknown message type: " + code);

			return new Frame(tag, type, type.deserialize(is));
		} finally {
			rcvlock.unlock();
		}
	}

	public void close() throws IOException {
		s.close();
	}
}