package sd.server;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class Accounts {

	private final Map<String, User> users = new HashMap<>();
	private final Map<String, Institution> institutions = new HashMap<>();
	private final ReentrantReadWriteLock lockAccounts = new ReentrantReadWriteLock();

	public Accounts(String adminName, String adminPass, String adminInst) {
		if (adminName == null ||
				adminName.isBlank() ||
				adminPass == null ||
				adminPass.isBlank() ||
				adminInst == null ||
				adminInst.isBlank()) {
			throw new IllegalArgumentException(
					"admin name, password and institution must not be blank");
		}

		Institution adminInstitution = new Institution(adminInst);
		adminInstitution.addUser(adminName);
		institutions.put(adminInst, adminInstitution);
		users.put(adminName, new User(adminName, adminPass, adminInst, true));
	}

	public boolean register(String name, String password, String institution) {
		if (name == null ||
				name.isBlank() ||
				password == null ||
				password.isBlank() ||
				institution == null ||
				institution.isBlank()) {
			return false;
		}

		lockAccounts.writeLock().lock();
		try {
			if (users.containsKey(name))
				return false;

			users.put(name, new User(name, password, institution, false));

			Institution inst = institutions.get(institution);
			if (inst == null) {
				inst = new Institution(institution);
				institutions.put(institution, inst);
			}
			inst.addUser(name);

			return true;
		} finally {
			lockAccounts.writeLock().unlock();
		}
	}

	public boolean login(String name, String password) {
		lockAccounts.readLock().lock();
		try {
			User user = users.get(name);
			return user != null && user.checkPassword(password);
		} finally {
			lockAccounts.readLock().unlock();
		}
	}

	public boolean isAdmin(String name) {
		lockAccounts.readLock().lock();
		try {
			User user = users.get(name);
			return user != null && user.isAdmin();
		} finally {
			lockAccounts.readLock().unlock();
		}
	}

	public String getInstitutionOf(String name) {
		lockAccounts.readLock().lock();
		try {
			User user = users.get(name);
			return user != null ? user.getInstitution() : null;
		} finally {
			lockAccounts.readLock().unlock();
		}
	}
}
