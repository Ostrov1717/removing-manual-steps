package com.rentaltracker.service;

import com.rentaltracker.domain.Credentials;
import com.rentaltracker.domain.NewUser;
import com.rentaltracker.domain.User;
import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.logging.RecordingLog;
import com.rentaltracker.repository.Transactions;
import com.rentaltracker.repository.UserRepository;
import com.rentaltracker.security.BcryptPasswordHasher;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;

import static org.junit.jupiter.api.Assertions.*;

// Behavior of registration and login on a real SQLite database (a temporary file).
class AuthServiceTest {

    private static final String PASSWORD = "correct-horse-1";

    private final RecordingLog log = new RecordingLog();
    private final Path dbFile;
    private final UserRepository users;
    private final AuthService auth;

    AuthServiceTest() throws IOException {
        dbFile = Files.createTempFile("auth-test", ".db");
        dbFile.toFile().deleteOnExit();
        Database database = new Database(dbFile.toString());
        database.initSchema();
        users = new UserRepository(database);
        auth = new AuthService(new Transactions(database), users, new BcryptPasswordHasher(),
                new UserValidator(), new CredentialsValidator(), log);
    }

    private String query(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbFile);
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    @Test
    void registrationStoresBcryptHashNotThePassword() throws SQLException {
        User user = auth.register(new NewUser("  liisa ", PASSWORD));

        assertEquals("liisa", user.username());
        String stored = query("SELECT password FROM users WHERE id = " + user.id());
        assertTrue(stored.startsWith("$2b$10$"), stored);
        assertFalse(stored.contains(PASSWORD));
        assertEquals("1", query("SELECT COUNT(*) FROM users"));
    }

    @Test
    void takenUsernameIsRejectedWithClearMessage() {
        auth.register(new NewUser("liisa", PASSWORD));

        BusinessRuleException e = assertThrows(BusinessRuleException.class,
                () -> auth.register(new NewUser("liisa", "another-password")));

        assertEquals("Username 'liisa' is already taken.", e.getMessage());
        assertEquals(BusinessRuleException.USERNAME_TAKEN, e.reason());
    }

    @Test
    void usernamesAreUniqueIgnoringCase() throws SQLException {
        auth.register(new NewUser("liisa", PASSWORD));

        assertThrows(BusinessRuleException.class, () -> auth.register(new NewUser("LIISA", PASSWORD)));
        assertEquals("1", query("SELECT COUNT(*) FROM users"));
    }

    @Test
    void invalidRegistrationInputNeverReachesTheDatabase() throws SQLException {
        String shortPassword = "123";
        ValidationException e = assertThrows(ValidationException.class,
                () -> auth.register(new NewUser("liisa", shortPassword)));

        assertEquals("too_short", e.reason());
        assertEquals("0", query("SELECT COUNT(*) FROM users"));
    }

    @Test
    void loginWithCorrectPasswordReturnsTheUser() {
        User registered = auth.register(new NewUser("liisa", PASSWORD));

        User loggedIn = auth.login(new Credentials("liisa", PASSWORD));

        assertEquals(registered.id(), loggedIn.id());
        assertEquals("liisa", loggedIn.username());
    }

    @Test
    void loginIgnoresUsernameCase() {
        User registered = auth.register(new NewUser("Liisa", PASSWORD));

        assertEquals(registered.id(), auth.login(new Credentials("lIISA", PASSWORD)).id());
    }

    @Test
    void wrongPasswordIsRejected() {
        auth.register(new NewUser("liisa", PASSWORD));

        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> auth.login(new Credentials("liisa", "wrong-password-1")));

        assertEquals("wrong_password", e.reason());
        assertEquals("liisa", e.username());
    }

    @Test
    void unknownUserGetsTheSameMessageAsWrongPassword() {
        auth.register(new NewUser("liisa", PASSWORD));

        AuthenticationException wrongPassword = assertThrows(AuthenticationException.class,
                () -> auth.login(new Credentials("liisa", "wrong-password-1")));
        AuthenticationException unknownUser = assertThrows(AuthenticationException.class,
                () -> auth.login(new Credentials("nobody", PASSWORD)));

        assertEquals("unknown_user", unknownUser.reason());
        assertEquals(wrongPassword.getMessage(), unknownUser.getMessage()); // does not reveal which names exist
        assertEquals("Invalid username or password.", unknownUser.getMessage());
    }

    @Test
    void userWithoutPasswordCannotLogIn() throws Exception {
        // a user created by the legacy flow (no password hash)
        new Transactions(new Database(dbFile.toString()))
                .run("create", c -> users.create(c, "legacy"));

        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> auth.login(new Credentials("legacy", "anything-at-all")));

        assertEquals("no_password", e.reason());
    }

    @Test
    void emptyLoginFieldsAreValidationErrors() {
        assertThrows(ValidationException.class, () -> auth.login(new Credentials("", PASSWORD)));
        assertThrows(ValidationException.class, () -> auth.login(new Credentials("liisa", "")));
    }

    @Test
    void successfulRegistrationAndLoginAreLogged() {
        User user = auth.register(new NewUser("liisa", PASSWORD));
        auth.login(new Credentials("liisa", PASSWORD));

        assertEquals(user.id(), log.byEvent("user.registered").get(0).context().get("user_id"));
        assertEquals(user.id(), log.byEvent("user.logged_in").get(0).context().get("user_id"));
        assertEquals("INFO", log.byEvent("user.registered").get(0).level());
    }

    @Test
    void neitherPasswordNorHashIsEverLogged() throws SQLException {
        auth.register(new NewUser("liisa", PASSWORD));
        auth.login(new Credentials("liisa", PASSWORD));
        String shortPassword = "123";
        assertThrows(AuthenticationException.class, () -> auth.login(new Credentials("liisa", "wrong-password-1")));
        assertThrows(ValidationException.class, () -> auth.register(new NewUser("bob", shortPassword)));
        String hash = query("SELECT password FROM users WHERE username = 'liisa'");

        for (RecordingLog.Entry entry : log.entries()) {
            for (Object value : entry.context().values()) {
                String text = String.valueOf(value);
                assertFalse(text.contains(PASSWORD), entry.toString());
                assertFalse(text.contains("wrong-password-1"), entry.toString());
                assertFalse(text.contains(hash), entry.toString());
            }
        }
    }
}
