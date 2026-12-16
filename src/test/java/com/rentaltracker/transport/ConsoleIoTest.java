package com.rentaltracker.transport;

import org.junit.jupiter.api.Test;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

// The real ConsoleIo wired to byte arrays: nothing in System.in / System.out is replaced.
class ConsoleIoTest {

    private ByteArrayOutputStream captured;

    private ConsoleIo consoleWith(String input) {
        return consoleWith(input, null);
    }

    private ConsoleIo consoleWith(String input, Function<String, char[]> secretReader) {
        captured = new ByteArrayOutputStream();
        return new ConsoleIo(
                new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(captured, true, StandardCharsets.UTF_8),
                secretReader);
    }

    private String output() {
        return captured.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
            count++;
        }
        return count;
    }

    // ---------- readChoice ----------

    @Test
    void readChoice_repeatsUntilNumberIsInRange() {
        ConsoleIo io = consoleWith("abc\n0\n6\n  3  \n");

        assertEquals(3, io.readChoice(5));
        assertEquals(3, count(output(), "Enter a number from 1 to 5.\n"), output());
    }

    @Test
    void readChoice_acceptsBoundaries() {
        ConsoleIo io = consoleWith("1\n5\n");

        assertEquals(1, io.readChoice(5));
        assertEquals(5, io.readChoice(5));
    }

    // ---------- readText ----------

    @Test
    void readText_rejectsEmptyAndTooLongValuesAndTrims() {
        ConsoleIo io = consoleWith("   \nabcdef\n  abc  \n");

        assertEquals("abc", io.readText("Name: ", 3, false));
        assertTrue(output().contains("Value must not be empty.\n"), output());
        assertTrue(output().contains("Too long: at most 3 characters.\n"), output());
    }

    @Test
    void readText_allowsEmptyWhenAsked() {
        ConsoleIo io = consoleWith("\n");

        assertEquals("", io.readText("Description: ", 10, true));
    }

    // ---------- readCost ----------

    @Test
    void readCost_acceptsBoundariesAndTrailingZeros() {
        ConsoleIo io = consoleWith("0\n1000000\n1.500\n");

        assertEquals(0, BigDecimal.ZERO.compareTo(io.readCost("c: ")));
        assertEquals(0, new BigDecimal("1000000").compareTo(io.readCost("c: ")));
        assertEquals(0, new BigDecimal("1.5").compareTo(io.readCost("c: ")));
    }

    @Test
    void readCost_shouldReturnBigDecimal_whenInputIsValid() {
        ConsoleIo io = consoleWith("12.50\n");

        BigDecimal result = io.readCost("Cost: ");

        assertEquals(new BigDecimal("12.50"), result);
    }

    @Test
    void readCost_shouldReplaceCommaWithDot() {
        ConsoleIo io = consoleWith("12,50\n");

        BigDecimal result = io.readCost("Cost: ");

        assertEquals(new BigDecimal("12.50"), result);
    }

    @Test
    void readCost_shouldRepeatPrompt_whenInputIsInvalid() {
        ConsoleIo io = consoleWith("abc\n12.50\n");

        BigDecimal result = io.readCost("Cost: ");

        assertEquals(new BigDecimal("12.50"), result);
        assertTrue(output().contains("Not a number: 'abc'. Example: 12.50"));
    }

    // ---------- readInt ----------

    @Test
    void readInt_shouldReturnInteger_whenInputIsValid() {
        ConsoleIo io = consoleWith("10\n");

        int result = io.readInt("Days: ");

        assertEquals(10, result);
    }

    @Test
    void readInt_shouldAcceptNegativeNumber() {
        ConsoleIo io = consoleWith("-5\n");

        int result = io.readInt("Number: ");

        assertEquals(-5, result);
    }

    @Test
    void readInt_shouldRepeatPrompt_whenInputIsInvalid() {
        ConsoleIo io = consoleWith("abc\n10\n");

        int result = io.readInt("Days: ");

        assertEquals(10, result);
        assertTrue(output().contains("Not a whole number: 'abc'."));
    }

    // ---------- plain I/O ----------

    @Test
    void println_withoutArguments_printsEmptyLine() {
        ConsoleIo io = consoleWith("");

        io.println();
        io.println("text");

        assertEquals("\ntext\n", output());
    }

    @Test
    void readLine_printsPromptAndReturnsLineAsIs() {
        ConsoleIo io = consoleWith(" raw value \n");

        assertEquals(" raw value ", io.readLine("> "));
        assertEquals("> ", output());
    }

    @Test
    void closedInput_throwsInputClosedException() {
        ConsoleIo io = consoleWith("");

        InputClosedException e = assertThrows(InputClosedException.class, () -> io.readChoice(3));
        assertEquals("input closed", e.getMessage());
        assertInstanceOf(NoSuchElementException.class, e, "ConsoleApp handles it as 'no more input'");
    }

    @Test
    void lastLineWithoutLineEnd_isStillRead() {
        ConsoleIo io = consoleWith("7");

        assertEquals(7, io.readChoice(9));
    }

    @Test
    void utf8InputIsReadCorrectly() {
        ConsoleIo io = consoleWith("Дрель\n");

        assertEquals("Дрель", io.readText("Name: ", 10, false));
    }

    @Test
    void unreadableInput_isReportedAsUncheckedIOException() {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("disk on fire");
            }
        };
        ConsoleIo io = new ConsoleIo(broken, new PrintStream(new ByteArrayOutputStream()), null);

        UncheckedIOException e = assertThrows(UncheckedIOException.class, () -> io.readLine("> "));
        assertEquals("disk on fire", e.getCause().getMessage());
    }

    @Test
    void defaultConstructor_usesTheProcessStreams() {
        // Nothing is read or printed: the test only proves that the default wiring can be created
        // (with or without a terminal).
        assertDoesNotThrow(() -> new ConsoleIo());
    }

    // ---------- readPassword ----------

    @Test
    void readPassword_withoutTerminal_readsOrdinaryLineAndKeepsSpaces() {
        ConsoleIo io = consoleWith("  s3cret  \n");

        assertEquals("  s3cret  ", io.readPassword("Password: "));
        assertEquals("Password: ", output());
    }

    @Test
    void readPassword_withTerminal_usesTheSecretReaderAndWipesTheArray() {
        char[] typed = "s3cret".toCharArray();
        List<String> prompts = new ArrayList<>();
        ConsoleIo io = consoleWith("this line must stay unread\n", prompt -> {
            prompts.add(prompt);
            return typed;
        });

        assertEquals("s3cret", io.readPassword("Password: "));

        assertEquals(List.of("Password: "), prompts);
        assertArrayEquals("      ".toCharArray(), typed, "the char array must not keep the password");
        assertEquals("", output(), "the prompt is shown by the terminal, not by ConsoleIo");
        assertEquals("this line must stay unread", io.readLine(""));
    }

    @Test
    void readPassword_withTerminalAtEndOfInput_throwsInputClosedException() {
        ConsoleIo io = consoleWith("", prompt -> null);

        assertThrows(InputClosedException.class, () -> io.readPassword("Password: "));
    }

    @Test
    void readPassword_withoutTerminalAtEndOfInput_throwsInputClosedException() {
        ConsoleIo io = consoleWith("");

        assertThrows(InputClosedException.class, () -> io.readPassword("Password: "));
    }
}
