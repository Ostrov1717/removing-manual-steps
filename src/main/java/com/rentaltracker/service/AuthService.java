package com.rentaltracker.service;

import com.rentaltracker.domain.Credentials;
import com.rentaltracker.domain.NewUser;
import com.rentaltracker.domain.User;
import com.rentaltracker.domain.UserAccount;
import com.rentaltracker.logging.EventLog;
import com.rentaltracker.repository.Transactions;
import com.rentaltracker.repository.UserRepository;
import com.rentaltracker.repository.exception.UniqueViolationException;
import com.rentaltracker.security.PasswordHasher;


public class AuthService {

    private final Transactions transactions;
    private final UserRepository users;
    private final PasswordHasher hasher;
    private final Validator<NewUser> registrationValidator;
    private final Validator<Credentials> credentialsValidator;
    private final EventLog log;

    // A hash of a made-up password: see login()
    private volatile String dummyHash;

    public AuthService(Transactions transactions, UserRepository users, PasswordHasher hasher,
                       Validator<NewUser> registrationValidator, Validator<Credentials> credentialsValidator,
                       EventLog log) {
        this.transactions = transactions;
        this.users = users;
        this.hasher = hasher;
        this.registrationValidator = registrationValidator;
        this.credentialsValidator = credentialsValidator;
        this.log = log;
    }

    // Creates an account. The username must be unique (case-insensitive)
    public User register(NewUser input) {

        NewUser valid = registrationValidator.validate(input); // before the repository
        String name = valid.username();

        // Hashing is deliberately slow (that is its purpose), so it is done before the transaction:
        // the database must not be locked while the CPU is busy.
        String hash = hasher.hash(valid.password());

        User user = Failures.storage(() -> {
            try {
                return transactions.run("Cannot register user '" + name + "'",
                        connection -> {
                            // check first; the UNIQUE constraint remains the real guarantee.
                            if (users.findByUsername(connection, name).isPresent()) {
                                throw usernameTaken(name);
                            }
                            return users.create(connection, name, hash);
                        });
            } catch (UniqueViolationException e) {
                // Two people registered the same name at the same moment: the check above passed for both,
                // the constraint rejected the second one.
                throw usernameTaken(name);
            }
        });
        log.info("user.registered", "user_id", user.id());
        return user;
    }

    // Checks the credentials and returns the user. Throws AuthenticationException if they do not match.
    public User login(Credentials input) {
        Credentials valid = credentialsValidator.validate(input);
        String name = valid.username();

        UserAccount account = Failures.storage(() -> users.findAccountByUsername(name)).orElse(null);
        if (account == null) {
            // Check against a fake hash anyway: otherwise an unknown name is answered noticeably faster
            // than a wrong password, and by the response time one could find out which names exist.
            hasher.matches(valid.password(), dummyHash());
            throw new AuthenticationException(name, "unknown_user");
        }
        if (account.passwordHash() == null) {
            throw new AuthenticationException(name, "no_password");
        }
        if (!hasher.matches(valid.password(), account.passwordHash())) {
            throw new AuthenticationException(name, "wrong_password");
        }
        log.info("user.logged_in", "user_id", account.user().id());
        return account.user();
    }

    private String dummyHash() {
        String hash = dummyHash;
        if (hash == null) {
            hash = hasher.hash("not-a-real-password");
            dummyHash = hash; // a race here is harmless: both threads compute an equivalent value
        }
        return hash;
    }

    private static BusinessRuleException usernameTaken(String name) {
        return new BusinessRuleException(BusinessRuleException.USERNAME_TAKEN, "Username '" + name + "' is already taken.");
    }
}
