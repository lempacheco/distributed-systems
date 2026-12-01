package sd.common;

import java.io.*;
import java.net.Socket;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public class TaggedConnection implements AutoCloseable {
	public static class Frame {
		public final int tag;
		public final int type;
		public final byte[] data;
		public Frame (int tag, int type, byte[] data) {
			this.tag = tag;
			this.type = type;
			this.data = data;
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

	public void send (int tag, int type, byte[] data) throws IOException {
		sndlock.lock();
		try {
			os.writeInt(tag);
			os.writeInt(type);
			os.writeInt(data.length);
			os.write(data);
			os.flush();
		} finally {
			sndlock.unlock();
		}
	}

	public void send (Frame f) throws IOException {
		send(f.tag, f.type, f.data);
	}

	public Frame receive() throws IOException {
		rcvlock.lock();
		try {
			int tag = is.readInt();

			int type = is.readInt();
			
			int size = is.readInt();
			if (size < 0) throw new IOException("invalid frame size: " + size);
			
			byte[] data = new byte[size];
			is.readFully(data);
			
			return new Frame(tag, type, data);
		} finally {
			rcvlock.unlock();
		}
	}

	public void close() throws IOException {
		s.close();
	}
}