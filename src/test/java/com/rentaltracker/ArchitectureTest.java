package com.rentaltracker;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

// The check reads the import lines of the source files (no extra library needed).
class ArchitectureTest {

    private static final Path SOURCES = Path.of("src", "main", "java", "com", "rentaltracker");
    private static final String BASE = "com.rentaltracker.";

    private static List<String> violations(String layer, String... forbiddenPackages) throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SOURCES.resolve(layer))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                for (String line : Files.readAllLines(file)) {
                    String text = line.trim();
                    for (String forbidden : forbiddenPackages) {
                        if (text.startsWith("import " + BASE + forbidden + ".") || text.equals("import " + BASE + forbidden + ".*;")) {
                            found.add(file.getFileName() + ": " + text);
                        }
                    }
                }
            }
        }
        return found;
    }

    @Test
    void transport_doesNotKnowRepositoryOrInfrastructure() throws IOException {
        assertEquals(List.of(), violations("transport", "repository", "infrastracture"));
    }

    @Test
    void service_doesNotKnowTransportOrInfrastructure() throws IOException {
        assertEquals(List.of(), violations("service", "transport", "infrastracture"));
    }

    @Test
    void repository_doesNotKnowServiceOrTransport() throws IOException {
        assertEquals(List.of(), violations("repository", "service", "transport"));
    }

    @Test
    void domainAndCommon_doNotKnowAnyOtherLayer() throws IOException {
        List<String> found = new ArrayList<>();
        for (String layer : List.of("domain", "common")) {
            found.addAll(violations(layer, "service", "transport", "repository", "infrastracture"));
        }
        assertEquals(List.of(), found);
    }
}
