package sd.server;

public final class User {

	private final String name;
	private final String password;
	private final String institution;
	private final boolean admin;

	User(String name, String password, String institution, boolean admin) {
		this.name = name;
		this.password = password;
		this.institution = institution;
		this.admin = admin;
	}

	boolean checkPassword(String password) {
		return this.password != null && this.password.equals(password);
	}

	boolean isAdmin() {
		return admin;
	}

	String getInstitution() {
		return institution;
	}
}
