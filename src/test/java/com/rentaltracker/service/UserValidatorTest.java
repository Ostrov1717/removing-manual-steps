package com.rentaltracker.service;

import com.rentaltracker.domain.NewUser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserValidatorTest {

    private static final String GOOD_PASSWORD = "goodenough";

    private final UserValidator validator = new UserValidator(); // the default minimum length: 4

    private void assertRejected(UserValidator v, String username, String password, String field, String reason) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> v.validate(new NewUser(username, password)));
        assertEquals("User", e.entity());
        assertEquals(field, e.field());
        assertEquals(reason, e.reason());
    }

    @Test
    void usernameIsTrimmedButPasswordIsNot() {
        NewUser result = validator.validate(new NewUser("  liisa ", "  spaced pass  "));

        assertEquals("liisa", result.username());
        assertEquals("  spaced pass  ", result.password());
    }

    @Test
    void blankUsernameIsRejected() {
        assertRejected(validator, "", GOOD_PASSWORD, "username", "empty");
        assertRejected(validator, "   ", GOOD_PASSWORD, "username", "empty");
        assertRejected(validator, null, GOOD_PASSWORD, "username", "empty");
    }

    @Test
    void usernameLengthLimitIsInclusive() {
        validator.validate(new NewUser("u".repeat(UserValidator.MAX_USERNAME), GOOD_PASSWORD));
        assertRejected(validator, "u".repeat(UserValidator.MAX_USERNAME + 1), GOOD_PASSWORD, "username", "too_long");
    }

    @Test
    void blankPasswordIsRejected() {
        assertRejected(validator, "liisa", "", "password", "empty");
        assertRejected(validator, "liisa", "          ", "password", "empty");
        assertRejected(validator, "liisa", null, "password", "empty");
    }

    @Test
    void defaultMinimumLengthIsFourAndInclusive() {
        validator.validate(new NewUser("liisa", "12345678"));
        assertRejected(validator, "liisa", "123", "password", "too_short");
    }

    @Test
    void lengthIsCountedInCharactersNotBytes() {
        // 8 Cyrillic letters = 8 characters (16 bytes): enough for the default minimum
        validator.validate(new NewUser("liisa", "парольчик".substring(0, 8)));
    }

    @Test
    void passwordLongerThan72BytesIsRejectedBecauseBcryptWouldIgnoreTheRest() {
        validator.validate(new NewUser("liisa", "x".repeat(UserValidator.MAX_PASSWORD_BYTES)));
        assertRejected(validator, "liisa", "x".repeat(UserValidator.MAX_PASSWORD_BYTES + 1), "password", "too_long");
        // 37 Cyrillic letters = 74 bytes
        assertRejected(validator, "liisa", "ы".repeat(37), "password", "too_long");
    }

    @Test
    void usernameIsCheckedBeforePassword() {
        assertRejected(validator, "", "", "username", "empty");
    }

    @Test
    void passwordNeverAppearsInToString() {
        String text = new NewUser("liisa", "very-secret-pass").toString();

        assertEquals("NewUser[username=liisa, password=***]", text);
    }
}
