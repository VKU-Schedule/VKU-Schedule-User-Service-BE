package com.example.user_service.importer;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Reads the first sheet of a workbook (.xlsx / .xls) or a CSV file into rows of cell values,
 * the way {@code pandas.read_excel} / {@code pandas.read_csv} see them (the import scripts used
 * to be Python):
 * <ul>
 *   <li>a cell value is {@code null} (pandas NaN: empty cell, error cell, or one of pandas'
 *       default NA strings such as {@code "NA"} / {@code "None"}), a {@link String},
 *       a {@link Long} (whole numbers), a {@link Double}, a {@link Boolean} or a date text;</li>
 *   <li>rows whose cells are all empty are dropped (pandas skips blank lines), so row indexes
 *       count non-blank rows only.</li>
 * </ul>
 * {@link #text(Object)} and {@link #pyStr(Object)} turn a value into text like Python's
 * {@code str(x)}; the {@code py*} helpers mimic the Python string methods the scripts used.
 */
final class SheetRows {

    /** pandas' default {@code na_values} (pandas 2.x). */
    private static final Set<String> NA_VALUES = Set.of(
        "", "#N/A", "#N/A N/A", "#NA", "-1.#IND", "-1.#QNAN", "-NaN", "-nan", "1.#IND", "1.#QNAN",
        "<NA>", "N/A", "NA", "NULL", "NaN", "None", "n/a", "nan", "null");

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** Marks an empty cell while a row is built (trailing / all-empty rows are trimmed). */
    private static final Object EMPTY = new Object();

    private SheetRows() {
    }

    /** True if the stream starts like an Excel workbook (OOXML .xlsx or OLE2 .xls). */
    static boolean isWorkbook(InputStream markable) throws IOException {
        FileMagic magic = FileMagic.valueOf(markable);
        return magic == FileMagic.OOXML || magic == FileMagic.OLE2;
    }

    /** First sheet of a workbook as non-blank rows of cell values. */
    static List<List<Object>> readWorkbook(InputStream in) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(in)) {
            if (workbook.getNumberOfSheets() == 0) {
                return List.of();
            }
            Sheet sheet = workbook.getSheetAt(0);
            List<List<Object>> rows = new ArrayList<>();
            for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                List<Object> values = new ArrayList<>();
                if (row != null) {
                    for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
                        values.add(cellValue(row.getCell(c)));
                    }
                }
                addRow(rows, values);
            }
            return rows;
        }
    }

    /**
     * CSV as non-blank rows of strings. Decoded as UTF-8 (BOM allowed); bytes that are not valid
     * UTF-8 fall back to Latin-1, like the script's {@code utf-8 → latin-1 → cp1252} attempts
     * (Latin-1 never fails, so cp1252 was never reached).
     */
    static List<List<Object>> readCsv(byte[] bytes) throws IOException {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            text = new String(bytes, StandardCharsets.ISO_8859_1);
        }
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        List<List<Object>> rows = new ArrayList<>();
        try (CSVParser parser = CSVParser.parse(new StringReader(text), CSVFormat.DEFAULT)) {
            for (CSVRecord record : parser) {
                List<Object> values = new ArrayList<>();
                for (String v : record) {
                    values.add(v.isEmpty() ? EMPTY : v);
                }
                addRow(rows, values);
            }
        }
        return rows;
    }

    private static void addRow(List<List<Object>> rows, List<Object> values) {
        int end = values.size();
        while (end > 0 && values.get(end - 1) == EMPTY) {
            end--;
        }
        if (end == 0) {
            return; // blank row
        }
        List<Object> row = new ArrayList<>(end);
        for (int i = 0; i < end; i++) {
            Object v = values.get(i);
            row.add(v == EMPTY || (v instanceof String s && NA_VALUES.contains(s)) ? null : v);
        }
        rows.add(row);
    }

    private static Object cellValue(Cell cell) {
        if (cell == null) {
            return EMPTY;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        switch (type) {
            case STRING -> {
                String s = cell.getStringCellValue();
                return s.isEmpty() ? EMPTY : s;
            }
            case NUMERIC -> {
                double d = cell.getNumericCellValue();
                if (DateUtil.isCellDateFormatted(cell)) {
                    LocalDateTime dt = cell.getLocalDateTimeCellValue();
                    return d < 1 ? dt.toLocalTime().format(TIME) : dt.format(DATE_TIME);
                }
                // pandas turns whole floats into ints
                if (d == Math.rint(d) && Math.abs(d) < 9.0e18) {
                    return (long) d;
                }
                return d;
            }
            case BOOLEAN -> {
                return cell.getBooleanCellValue();
            }
            case ERROR -> {
                return null;
            }
            default -> {
                return EMPTY;
            }
        }
    }

    // ------------------------------------------------------------------ text helpers

    static Object get(List<Object> row, int col) {
        return col >= 0 && col < row.size() ? row.get(col) : null;
    }

    /** Python {@code str(x)} of a pandas cell value: NaN → {@code "nan"}. */
    static String pyStr(Object v) {
        if (v == null) {
            return "nan";
        }
        if (v instanceof Boolean b) {
            return b ? "True" : "False";
        }
        if (v instanceof Double d) {
            if (d.isNaN()) {
                return "nan";
            }
            if (d.isInfinite()) {
                return d > 0 ? "inf" : "-inf";
            }
            return new BigDecimal(Double.toString(d)).toPlainString();
        }
        return v.toString();
    }

    /** Cell as stripped text, {@code ""} for NaN (the scripts' {@code _cell}). */
    static String text(Object v) {
        return v == null ? "" : pyStrip(pyStr(v));
    }

    /** Python {@code float(x)} with NaN / unparsable → 0.0 (the scripts' {@code safe_float}). */
    static double safeFloat(Object v) {
        if (v == null) {
            return 0.0;
        }
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (v instanceof Boolean b) {
            return b ? 1.0 : 0.0;
        }
        String s = pyStrip(v.toString()).replace("_", "");
        if (!s.matches("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?")) {
            return 0.0;
        }
        return Double.parseDouble(s);
    }

    /** Whitespace as Python's {@code str.isspace()} sees it (includes NBSP, unlike {@code String.strip}). */
    static boolean pyIsSpace(int cp) {
        return Character.isWhitespace(cp) || Character.isSpaceChar(cp) || cp == 0x85;
    }

    static String pyStrip(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && pyIsSpace(s.charAt(start))) {
            start++;
        }
        while (end > start && pyIsSpace(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(start, end);
    }

    /** Python {@code str.isupper()}: at least one cased character and no lower/title-case ones. */
    static boolean pyIsUpper(String s) {
        boolean cased = false;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (Character.isLowerCase(cp) || Character.isTitleCase(cp)) {
                return false;
            }
            if (Character.isUpperCase(cp)) {
                cased = true;
            }
            i += Character.charCount(cp);
        }
        return cased;
    }

    /** Python {@code str.isdigit()} (non-empty, all digits). */
    static boolean pyIsDigit(String s) {
        return !s.isEmpty() && s.codePoints().allMatch(Character::isDigit);
    }
}
