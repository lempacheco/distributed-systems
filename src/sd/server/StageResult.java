package sd.server;

import java.util.ArrayList;
import java.util.List;

public final class StageResult {

	private final List<String> inline;
	private final int nodeId;
	private final long taskId;
	private final int stageId;

	private StageResult(
		List<String> inline,
		int nodeId,
		long taskId,
		int stageId
	) {
		this.inline = inline;
		this.nodeId = nodeId;
		this.taskId = taskId;
		this.stageId = stageId;
	}

	public static StageResult inline(List<String> output) {
		return new StageResult(new ArrayList<>(output), -1, 0, 0);
	}

	public static StageResult ref(int nodeId, long taskId, int stageId) {
		return new StageResult(null, nodeId, taskId, stageId);
	}

	public boolean isRef() {
		return inline == null;
	}

	public List<String> inline() {
		return inline == null ? null : new ArrayList<>(inline);
	}

	public int nodeId() {
		return nodeId;
	}

	public long taskId() {
		return taskId;
	}

	public int stageId() {
		return stageId;
	}
}
