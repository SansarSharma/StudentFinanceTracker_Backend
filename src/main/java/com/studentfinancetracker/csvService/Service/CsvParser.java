package com.studentfinancetracker.csvService.Service;

import com.studentfinancetracker.csvService.Enums.TransactionCategory;
import com.studentfinancetracker.csvService.Enums.TransactionType;
import com.studentfinancetracker.csvService.Exception.CsvValidationException;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns the text of an uploaded CSV into validated rows, or rejects the whole file with a list of
 * every problem found. It makes no REST or database calls, so it can be tested on its own.
 *
 * Flow:
 *   1. Drop a leading byte-order mark.
 *   2. Split the text into records following RFC 4180: quoted fields, doubled quotes inside quotes,
 *      line breaks inside quotes, and LF, CR or CRLF line endings. A quote that is never closed
 *      rejects the file.
 *   3. While splitting, drop blank lines and lines whose first field starts with '#' (the metadata
 *      lines of an export), and reject the file as soon as more lines are kept than 1000 data rows
 *      and a header could need.
 *   4. Skip the first remaining line if it is the header, recognised by 'category' in its first
 *      column.
 *   5. Reject the file if no data rows are left, or if there are more than 1000.
 *   6. Validate every row. The columns are category, type, amount, transactionDate and an optional
 *      description. Problems are collected instead of stopping at the first one; up to 50 are
 *      listed and the rest are counted.
 *   7. If any problem was found, throw CsvValidationException; otherwise return the rows.
 *
 * Used by: CsvImportService.
 * Uses: CsvValidationException, TransactionCategory, TransactionType.
 *
 * Notes:
 *   - Category and type are matched without regard to case.
 *   - The amount must not be negative and must have at most 10 integer digits and at most 2 decimal
 *     places; trailing zeros do not count as decimals. An amount such as 1.500 is therefore valid,
 *     and it is rescaled to 1.50 before it is returned, because transactionService refuses three
 *     decimals. Only trailing zeros are dropped, so nothing is rounded.
 *   - The amount text, without its surrounding spaces, may be at most 32 characters. A longer value
 *     is refused by its length alone, before it is turned into a number: converting a number
 *     hundreds of thousands of digits long takes minutes of CPU, so one upload could tie up the
 *     server. 32 characters is far more than any valid amount needs.
 *   - The date must be in the form 2026-02-14 and lie between 2000-01-01 and 2100-12-31.
 *   - The description may be at most 255 characters.
 *   - These are the limits transactionService enforces, so a file that passes here is not refused
 *     row by row later.
 *   - The row limit is enforced while the text is split, so the parser never holds more than 1001
 *     records. A file of blank lines or tiny rows is refused without building millions of records
 *     first.
 */
@Component
public class CsvParser {

    private static final int MAX_ROWS = 1000;
    private static final int MAX_RECORDS = MAX_ROWS + 1;
    private static final int MAX_ERRORS = 50;
    private static final int MAX_DESCRIPTION = 255;
    private static final int MAX_AMOUNT_LENGTH = 32;
    private static final int MAX_INTEGER_DIGITS = 10;
    private static final LocalDate MIN_DATE = LocalDate.of(2000, 1, 1);
    private static final LocalDate MAX_DATE = LocalDate.of(2100, 12, 31);
    private static final String HEADER_FIRST_COLUMN = "category";

    public List<ParsedRow> parse(String content) {
        if (content != null && content.startsWith("\uFEFF")) {
            content = content.substring(1);
        }

        List<List<String>> meaningful = parseRecords(content);
        if (meaningful.isEmpty()) {
            throw new CsvValidationException(List.of("no data rows found"));
        }

        int start = isHeader(meaningful.get(0)) ? 1 : 0;
        List<List<String>> dataRecords = meaningful.subList(start, meaningful.size());
        if (dataRecords.isEmpty()) {
            throw new CsvValidationException(List.of("no data rows found"));
        }

        if (dataRecords.size() > MAX_ROWS) {
            throw rowLimitExceeded();
        }

        List<ParsedRow> rows = new ArrayList<>();
        ErrorList errors = new ErrorList(MAX_ERRORS);
        int dataRow = 0;
        for (List<String> record : dataRecords) {
            validateRow(++dataRow, record, rows, errors);
        }
        if (errors.hasAny()) {
            throw new CsvValidationException(errors.toList());
        }
        return rows;
    }

    private void validateRow(int dataRow, List<String> fields, List<ParsedRow> rows, ErrorList errors) {
        if (fields.size() < 4) {
            errors.add("row " + dataRow + ": expected at least 4 columns, got " + fields.size());
            return;
        }
        TransactionCategory category = parseEnum(TransactionCategory.class, fields.get(0).strip());
        TransactionType type = parseEnum(TransactionType.class, fields.get(1).strip());
        String amountText = fields.get(2).strip();
        String dateText = fields.get(3).strip();
        String description = fields.size() > 4 ? fields.get(4) : "";

        if (category == null) errors.add("row " + dataRow + ": invalid category '" + fields.get(0).strip() + "'");
        if (type == null) errors.add("row " + dataRow + ": invalid type '" + fields.get(1).strip() + "'");

        BigDecimal amount = null;
        if (amountText.length() > MAX_AMOUNT_LENGTH) {
            errors.add("row " + dataRow + ": amount exceeds " + MAX_AMOUNT_LENGTH + " characters ("
                    + amountText.length() + ")");
        } else {
            amount = parseAmount(dataRow, amountText, errors);
        }
        LocalDate date = parseDate(dataRow, dateText, errors);

        if (description.length() > MAX_DESCRIPTION) {
            errors.add("row " + dataRow + ": description exceeds " + MAX_DESCRIPTION + " characters ("
                    + description.length() + ")");
            description = null;
        }

        if (category != null && type != null && amount != null && date != null && description != null) {
            rows.add(new ParsedRow(category, type, amount, date, description));
        }
    }

    private BigDecimal parseAmount(int dataRow, String text, ErrorList errors) {
        BigDecimal amount;
        try {
            amount = new BigDecimal(text);
        } catch (NumberFormatException e) {
            errors.add("row " + dataRow + ": invalid amount '" + text + "'");
            return null;
        }
        if (amount.signum() < 0) {
            errors.add("row " + dataRow + ": amount must be >= 0");
            return null;
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            errors.add("row " + dataRow + ": amount '" + text + "' has more than 2 decimal places");
            return null;
        }

        // long, not int: precision() - scale() overflows int for an exponent near 2^31 (e.g. 1E+2147483647).
        if ((long) amount.precision() - amount.scale() > MAX_INTEGER_DIGITS) {
            errors.add("row " + dataRow + ": amount '" + text + "' exceeds the maximum of "
                    + MAX_INTEGER_DIGITS + " integer digits");
            return null;
        }

        if (amount.scale() > 2) {
            amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        }
        return amount;
    }

    private LocalDate parseDate(int dataRow, String text, ErrorList errors) {
        LocalDate date;
        try {
            date = LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            errors.add("row " + dataRow + ": invalid transactionDate '" + text + "' (expected YYYY-MM-DD)");
            return null;
        }
        if (date.isBefore(MIN_DATE) || date.isAfter(MAX_DATE)) {
            errors.add("row " + dataRow + ": transactionDate '" + text + "' is out of range ("
                    + MIN_DATE + " to " + MAX_DATE + ")");
            return null;
        }
        return date;
    }

    private <E extends Enum<E>> E parseEnum(Class<E> enumType, String value) {
        try {
            return Enum.valueOf(enumType, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private List<List<String>> parseRecords(String content) {
        List<List<String>> records = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        boolean started = false;

        int i = 0;
        int n = content.length();
        while (i < n) {
            char c = content.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < n && content.charAt(i + 1) == '"') {
                        field.append('"');
                        i += 2;
                    } else {
                        inQuotes = false;
                        i++;
                    }
                } else {
                    field.append(c);
                    i++;
                }
            } else if (c == '"') {
                inQuotes = true;
                started = true;
                i++;
            } else if (c == ',') {
                current.add(field.toString());
                field.setLength(0);
                started = true;
                i++;
            } else if (c == '\n' || c == '\r') {
                i += (c == '\r' && i + 1 < n && content.charAt(i + 1) == '\n') ? 2 : 1;
                current.add(field.toString());
                field.setLength(0);
                current = keepIfMeaningful(records, current);
                started = false;
            } else {
                field.append(c);
                started = true;
                i++;
            }
        }

        if (inQuotes) {
            throw new CsvValidationException(List.of("unterminated quoted field — a '\"' was opened but never closed"));
        }

        if (started || field.length() > 0 || !current.isEmpty()) {
            current.add(field.toString());
            keepIfMeaningful(records, current);
        }
        return records;
    }

    private List<String> keepIfMeaningful(List<List<String>> records, List<String> record) {
        if (isBlank(record) || isComment(record)) {
            record.clear();
            return record;
        }
        records.add(record);
        if (records.size() > MAX_RECORDS) {
            throw rowLimitExceeded();
        }
        return new ArrayList<>();
    }

    private CsvValidationException rowLimitExceeded() {
        return new CsvValidationException(List.of(
                "import exceeds the " + MAX_ROWS + "-row limit (more than " + MAX_ROWS + " data rows)"));
    }

    private boolean isBlank(List<String> record) {
        for (String f : record) {
            if (!f.isBlank()) return false;
        }
        return true;
    }

    private boolean isComment(List<String> record) {
        return !record.isEmpty() && record.get(0).strip().startsWith("#");
    }

    private boolean isHeader(List<String> record) {
        return !record.isEmpty() && record.get(0).strip().equalsIgnoreCase(HEADER_FIRST_COLUMN);
    }

    private static final class ErrorList {
        private final List<String> errors = new ArrayList<>();
        private final int cap;
        private int overflow = 0;

        ErrorList(int cap) { this.cap = cap; }

        void add(String error) {
            if (errors.size() < cap) errors.add(error); else overflow++;
        }

        boolean hasAny() { return !errors.isEmpty() || overflow > 0; }

        List<String> toList() {
            if (overflow == 0) return List.copyOf(errors);
            List<String> out = new ArrayList<>(errors);
            out.add("...and " + overflow + " more problem" + (overflow == 1 ? "" : "s"));
            return List.copyOf(out);
        }
    }

    public record ParsedRow(TransactionCategory category, TransactionType type, BigDecimal amount,
                            LocalDate transactionDate, String description) {}

}
