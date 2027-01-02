package sd.node;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import sd.common.NodeProtocol;

public class LocalNode {

	private final int port;
	private final Store store = new Store();

	public LocalNode(int port) {
		this.port = port;
	}

	public static void main(String[] args) throws IOException {
		if (args.length != 1) {
			System.err.println("Usage: java sd.node.LocalNode <port>");
			System.exit(1);
		}
		new LocalNode(Integer.parseInt(args[0])).run();
	}

	public void run() throws IOException {
		try (ServerSocket server = new ServerSocket(port)) {
			System.out.println("LocalNode listening on port " + port);
			while (true) {
				Socket socket = server.accept();
				new Thread(new Session(socket, store)).start();
			}
		}
	}

	private static class Store {

		private final ReentrantLock lock = new ReentrantLock();
		private final Map<Long, Map<Integer, List<String>>> data =
			new HashMap<>();
		private final Map<Long, Integer> activeRuns = new HashMap<>();
		private final Set<Long> pendingDrop = new HashSet<>();

		void begin(long taskId) {
			lock.lock();
			try {
				activeRuns.put(taskId, activeRuns.getOrDefault(taskId, 0) + 1);
			} finally {
				lock.unlock();
			}
		}

		void complete(long taskId, int stageId, List<String> output) {
			lock.lock();
			try {
				boolean discard = pendingDrop.contains(taskId);
				activeRuns.put(taskId, activeRuns.get(taskId) - 1);
				if (activeRuns.get(taskId) == 0) activeRuns.remove(taskId);

				if (!discard) {
					Map<Integer, List<String>> stages = data.get(taskId);
					if (stages == null) {
						stages = new HashMap<>();
						data.put(taskId, stages);
					}
					stages.put(stageId, new ArrayList<>(output));
				} else if (!activeRuns.containsKey(taskId)) {
					pendingDrop.remove(taskId);
				}
			} finally {
				lock.unlock();
			}
		}

		void abort(long taskId) {
			lock.lock();
			try {
				int left = activeRuns.get(taskId) - 1;
				if (left == 0) {
					activeRuns.remove(taskId);
					pendingDrop.remove(taskId);
				} else {
					activeRuns.put(taskId, left);
				}
			} finally {
				lock.unlock();
			}
		}

		List<String> get(long taskId, int stageId) throws IOException {
			lock.lock();
			try {
				Map<Integer, List<String>> stages = data.get(taskId);
				List<String> value =
					stages == null ? null : stages.get(stageId);
				if (value == null) {
					throw new IOException(
						"missing reference " + taskId + ":" + stageId
					);
				}
				return new ArrayList<>(value);
			} finally {
				lock.unlock();
			}
		}

		List<String> resolve(List<NodeProtocol.Ref> refs) throws IOException {
			List<String> result = new ArrayList<>();
			for (NodeProtocol.Ref ref : refs) {
				result.addAll(get(ref.taskId(), ref.stageId()));
			}
			return result;
		}

		void drop(long taskId) {
			lock.lock();
			try {
				data.remove(taskId);
				if (activeRuns.containsKey(taskId)) {
					pendingDrop.add(taskId);
				}
			} finally {
				lock.unlock();
			}
		}
	}

	private static class Upstream implements AutoCloseable {

		private final String host;
		private final int port;
		private final Socket socket;
		private final DataInputStream in;
		private final DataOutputStream out;

		Upstream(String host, int port) throws IOException {
			this.host = host;
			this.port = port;
			this.socket = new Socket(host, port);
			this.in = new DataInputStream(
				new BufferedInputStream(socket.getInputStream())
			);
			this.out = new DataOutputStream(
				new BufferedOutputStream(socket.getOutputStream())
			);
		}

		boolean matches(String host, int port) {
			return this.host.equals(host) && this.port == port;
		}

		List<String> call(List<String> input) throws IOException {
			out.writeInt(input.size());
			for (String s : input) {
				out.writeUTF(s);
			}
			out.flush();

			int n = in.readInt();
			if (n < 0) throw new IOException("invalid reply size: " + n);
			List<String> result = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				result.add(in.readUTF());
			}
			return result;
		}

		@Override
		public void close() {
			try {
				socket.close();
			} catch (IOException ignored) {}
		}
	}

	private static class Session implements Runnable {

		private final Socket socket;
		private final Store store;
		private Upstream upstream;

		Session(Socket socket, Store store) {
			this.socket = socket;
			this.store = store;
		}

		@Override
		public void run() {
			try (Socket s = socket) {
				DataInputStream in = new DataInputStream(
					new BufferedInputStream(s.getInputStream())
				);
				DataOutputStream out = new DataOutputStream(
					new BufferedOutputStream(s.getOutputStream())
				);

				while (true) {
					int op = in.readInt();
					switch (op) {
						case NodeProtocol.RUN:
							handleRun(NodeProtocol.Run.deserialize(in), out);
							break;
						case NodeProtocol.FETCH:
							handleFetch(in, out);
							break;
						case NodeProtocol.DROP:
							handleDrop(in, out);
							break;
						default:
							throw new IOException(
								"unknown local node operation: " + op
							);
					}
				}
			} catch (IOException ignored) {
				// coordinator closed the session
			} finally {
				if (upstream != null) {
					upstream.close();
				}
			}
		}

		private void handleRun(
			NodeProtocol.Run request,
			DataOutputStream out
		) throws IOException {
			store.begin(request.taskId());
			List<String> output;
			try {
				NodeProtocol.Input stageInput = request.input();
				List<String> input = stageInput.isRefs()
					? store.resolve(stageInput.refs())
					: stageInput.strings();

				Upstream up = upstream(
					request.agentHost(),
					request.agentPort()
				);
				output = up.call(input);
			} catch (IOException e) {
				store.abort(request.taskId());
				NodeProtocol.writeError(out, e.getMessage());
				out.flush();
				return;
			}

			store.complete(request.taskId(), request.stageId(), output);
			NodeProtocol.writeOk(out);
			out.flush();
		}

		private void handleFetch(
			DataInputStream in,
			DataOutputStream out
		) throws IOException {
			long taskId = in.readLong();
			int stageId = in.readInt();
			try {
				List<String> value = store.get(taskId, stageId);
				NodeProtocol.writeOk(out);
				NodeProtocol.writeStrings(out, value);
			} catch (IOException e) {
				NodeProtocol.writeError(out, e.getMessage());
			}
			out.flush();
		}

		private void handleDrop(
			DataInputStream in,
			DataOutputStream out
		) throws IOException {
			store.drop(in.readLong());
			NodeProtocol.writeOk(out);
			out.flush();
		}

		private Upstream upstream(String host, int port) throws IOException {
			if (upstream != null && upstream.matches(host, port)) {
				return upstream;
			}
			if (upstream != null) {
				upstream.close();
			}
			upstream = new Upstream(host, port);
			return upstream;
		}
	}
}
