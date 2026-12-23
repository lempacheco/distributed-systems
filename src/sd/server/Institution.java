package sd.server;

import java.util.HashSet;
import java.util.Set;

final class Institution {

	private final String name;
	private final Set<String> users = new HashSet<>();

	Institution(String name) {
		this.name = name;
	}

	boolean addUser(String name) {
		return users.add(name);
	}
}
