package com.rentaltracker.transport;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.Function;


public class ConsoleIo {

    private final BufferedReader in;
    private final PrintStream out;
    private final Function<String, char[]> secretReader;

    public ConsoleIo() {
        this(System.in, System.out, terminalSecretReader());
    }

    public ConsoleIo(InputStream in, PrintStream out, Function<String, char[]> secretReader) {
        this.in = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        this.out = out;
        this.secretReader = secretReader;
    }

    private static Function<String, char[]> terminalSecretReader() {
        java.io.Console console = System.console();
        return console == null ? null : prompt -> console.readPassword("%s", prompt);
    }

    // Prints the prompt and returns the next line as it is. At the end of input: InputClosedException.
    public String readLine(String prompt) {
        out.print(prompt);
        out.flush();
        try {
            String line = in.readLine();
            if (line == null) {
                throw new InputClosedException();
            }
            return line;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void println(String text) {
        out.println(text);
    }

    public void println() {
        println("");
    }

    String prompt(String text) {
        return readLine(text).trim();
    }

    int readChoice(int max) {
        while (true) {
            String raw = prompt("> ");
            try {
                int value = Integer.parseInt(raw);
                if (value >= 1 && value <= max) {
                    return value;
                }
            } catch (NumberFormatException e) {
                // dropping down to the message below
            }
            println("Enter a number from 1 to " + max + ".");
        }
    }

    String readText(String text, int maxLength, boolean allowEmpty) {
        while (true) {
            String value = prompt(text);
            if (value.isEmpty() && !allowEmpty) {
                println("Value must not be empty.");
            } else if (value.length() > maxLength) {
                println("Too long: at most " + maxLength + " characters.");
            } else {
                return value;
            }
        }
    }

    // Price: from 0 to 1,000,000, with no more than two decimal places. Also accepts values like "12.50".
    BigDecimal readCost(String text) {
        while (true) {
            String raw = prompt(text).replace(',', '.');
            try {
                return new BigDecimal(raw);
            } catch (NumberFormatException e) {
                println("Not a number: '" + raw + "'. Example: 12.50");
            }
        }
    }

    int readInt(String text) {
        while (true) {
            String raw = prompt(text);
            try {
                return Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                println("Not a whole number: '" + raw + "'.");
            }
        }
    }

    public String readPassword(String prompt) {
        if (secretReader == null) {
            return readLine(prompt);
        }
        char[] chars = secretReader.apply(prompt);
        if (chars == null) {
            throw new InputClosedException();
        }
        String password = new String(chars);
        Arrays.fill(chars, ' ');
        return password;
    }
}
