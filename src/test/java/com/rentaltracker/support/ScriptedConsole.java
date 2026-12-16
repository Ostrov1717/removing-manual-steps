package com.rentaltracker.support;

import com.rentaltracker.transport.ConsoleIo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;

// A real ConsoleIo wired to byte arrays: the input is a predefined script (one line per entry),
// everything the program prints is collected and can be read back with output().
// The typed lines are NOT echoed into the output (a terminal does it, a byte array does not).
public final class ScriptedConsole {

    private final ByteArrayOutputStream captured = new ByteArrayOutputStream();
    private final ConsoleIo io;

    // No terminal: a password is read as an ordinary line of the script.
    public ScriptedConsole(String... lines) {
        this((Function<String, char[]>) null, lines);
    }

    // secretReader replaces the terminal's hidden password prompt (see ConsoleIo.readPassword).
    public ScriptedConsole(Function<String, char[]> secretReader, String... lines) {
        String script = lines.length == 0 ? "" : String.join("\n", lines) + "\n";
        this.io = new ConsoleIo(
                new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(captured, true, StandardCharsets.UTF_8),
                secretReader);
    }

    public ConsoleIo io() {
        return io;
    }

    // Everything the console displayed to the user (line ends normalized to \n).
    public String output() {
        return captured.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
