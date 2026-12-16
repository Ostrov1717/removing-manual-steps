package com.rentaltracker.transport;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

// A single paginated list for the entire application (5 rows at a time):
final class PagedMenu {

    private final ConsoleIo io;

    PagedMenu(ConsoleIo io) {
        this.io = io;
    }

    //Displays pages until the user selects "Back to menu."
    // - loader   how to retrieve a page based on a request (the repository is provided by the caller)
    // - param rowText  how to format a row as text
    // - onSelect action to perform on a selected row; true: remain in the list (it will be reloaded),
    //   false: exit the list
    <T> void browse(String title, String emptyMessage,
                    Function<PageRequest, Page<T>> loader,
                    Function<T, String[]> cells,
                    Predicate<T> onSelect) {
        PageRequest request = PageRequest.firstPage();
        while (true) {
            Page<T> page = loader.apply(request);
            if (page.isEmpty()) {
                if (request.page() > 1) {
                    // If the lines on this page have disappeared (for example, following an action): go back
                    request = request.previous();
                    continue;
                }
                io.println(emptyMessage);
                return;
            }

            List<T> rows = page.content();
            io.println("");
            io.println("=== " + title + " ===");
            printRows(rows, cells);

            // Navigation items are numbered immediately following the lines;
            // "Next" and "Previous" appear only when pages exist.
            int last = rows.size();
            int nextNo = page.hasNext() ? ++last : -1;
            int previousNo = page.hasPrevious() ? ++last : -1;
            int backNo = ++last;
            if (nextNo > 0) {
                io.println(nextNo + ") Next page");
            }
            if (previousNo > 0) {
                io.println(previousNo + ") Previous page");
            }
            io.println(backNo + ") Back to menu");

            int choice = io.readChoice(last);
            if (choice <= rows.size()) {
                if (!onSelect.test(rows.get(choice - 1))) {
                    return;
                }
            } else if (choice == nextNo) {
                request = request.next();
            } else if (choice == previousNo) {
                request = request.previous();
            } else {
                return; // Back to menu
            }
        }
    }

    private <T> void printRows(List<T> rows, Function<T, String[]> cells) {
        List<String[]> table = rows.stream().map(cells).toList();
        int columns = table.getFirst().length;
        int[] width = new int[columns];
        for (String[] row : table) {
            for (int c = 0; c < columns - 1; c++) { // the last column is not being updated
                width[c] = Math.max(width[c], row[c].length());
            }
        }
        for (int i = 0; i < table.size(); i++) {
            StringBuilder line = new StringBuilder((i + 1) + ") ");
            String[] row = table.get(i);
            for (int c = 0; c < columns; c++) {
                line.append(c < columns - 1 ? String.format("%-" + (width[c] + 2) + "s", row[c]) : row[c]);
            }
            io.println(line.toString());
        }
    }
}
