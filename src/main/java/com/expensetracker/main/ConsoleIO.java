package com.expensetracker.main;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Scanner;

/**
 * Thin wrapper over Scanner. Keeps menu code clean by hiding the noisy
 * "loop until the user types something valid" pattern.
 */
class ConsoleIO {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final Scanner scanner;

    ConsoleIO(Scanner scanner) {
        this.scanner = scanner;
    }

    String readLine(String prompt) {
        System.out.print(prompt);
        if (!scanner.hasNextLine()) {
            // End-of-input (e.g. Ctrl-Z on Windows). Treat as a clean exit
            // signal rather than letting NoSuchElementException bubble up.
            throw new ExitRequested();
        }
        return scanner.nextLine().trim();
    }

    String readNonEmpty(String prompt) {
        while (true) {
            String value = readLine(prompt);
            if (!value.isEmpty()) return value;
            System.out.println("  ! value cannot be empty, please retry");
        }
    }

    int readInt(String prompt) {
        while (true) {
            String value = readLine(prompt);
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException ex) {
                System.out.println("  ! please enter a whole number");
            }
        }
    }

    BigDecimal readMoney(String prompt) {
        while (true) {
            String value = readLine(prompt);
            try {
                return new BigDecimal(value);
            } catch (NumberFormatException ex) {
                System.out.println("  ! please enter an amount like 250 or 199.50");
            }
        }
    }

    LocalDate readDate(String prompt) {
        while (true) {
            String value = readLine(prompt + " (yyyy-MM-dd, blank = today): ");
            if (value.isEmpty()) return LocalDate.now();
            try {
                return LocalDate.parse(value, DATE_FMT);
            } catch (DateTimeParseException ex) {
                System.out.println("  ! invalid date, expected format yyyy-MM-dd");
            }
        }
    }
}
