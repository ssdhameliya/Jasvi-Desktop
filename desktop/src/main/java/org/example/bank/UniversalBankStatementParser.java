package org.example.bank;

import org.apache.poi.ss.usermodel.*;
import org.example.api.bank.BankStatementApiClient;
import org.example.importing.ImportWorkbookBridge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Universal Bank Statement Parser for Jasvi ERP Desktop.
 * Seamlessly parses .xlsx, .xls, and .csv bank statements across:
 * 1. Standard Jasvi ERP Bank Statement Template
 * 2. Kotak Mahindra Bank (preamble + Amount/Dr-Cr or Debit/Credit)
 * 3. HDFC, ICICI, SBI, Axis, and generic bank statement layouts.
 */
public final class UniversalBankStatementParser {

    private static final DateTimeFormatter TS_IN = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");
    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("d-M-yyyy"),
            DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ofPattern("dd/MM/yy"),
            DateTimeFormatter.ofPattern("d/M/yy"),
            DateTimeFormatter.ofPattern("dd-MM-yy"),
            DateTimeFormatter.ofPattern("d-M-yy"),
            DateTimeFormatter.ofPattern("MM/dd/yy"),
            DateTimeFormatter.ofPattern("M/d/yy"),
            DateTimeFormatter.ofPattern("yy-MM-dd"),
            DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d-MMM-yy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("dd MMM yy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d MMM yy", Locale.ENGLISH));

    public record AuditRow(
            int lineNo,
            int sourceIndex,
            String timestamp,
            String date,
            String valueDate,
            String description,
            String reference,
            double debit,
            double credit,
            double balance,
            String status,
            String error) {
    }

    public record AuditParseResult(
            ParsedStatement statement,
            List<AuditRow> auditRows,
            int totalRows,
            int errorCount) {
    }

    public record ParsedStatement(
            String bankName,
            String accountNumber,
            String accountHolder,
            String statementFrom,
            String statementTo,
            String currency,
            String branch,
            Double openingBalance,
            Double closingBalance,
            String sourceFingerprint,
            String sourceFileName,
            String sourceCsv,
            List<BankStatementApiClient.ImportRow> rows) {
    }

    public enum ColumnRole {
        IGNORE("Ignore"),
        SL_NO("Sl. No."),
        DATE("Transaction Date *"),
        VALUE_DATE("Value Date"),
        DESC("Description / Narration *"),
        REF("Reference / UTR / Chq No."),
        DEBIT("Debit (Dr)"),
        CREDIT("Credit (Cr)"),
        AMOUNT("Amount (Single Col)"),
        DIRECTION("Dr / Cr Indicator"),
        BALANCE("Balance");

        private final String displayLabel;

        ColumnRole(String displayLabel) {
            this.displayLabel = displayLabel;
        }

        @Override
        public String toString() {
            return displayLabel;
        }
    }

    public record ColumnMapping(int headerRowIndex, Map<Integer, ColumnRole> roleByColumnIndex) {
        public String headerSignature(List<String> headers) {
            if (headers == null || headers.isEmpty()) return "";
            return headers.stream()
                    .map(h -> h == null ? "" : h.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""))
                    .filter(s -> !s.isBlank())
                    .reduce((a, b) -> a + "_" + b)
                    .orElse("");
        }

        public String serialize() {
            StringBuilder sb = new StringBuilder();
            sb.append(headerRowIndex);
            if (roleByColumnIndex != null && !roleByColumnIndex.isEmpty()) {
                sb.append('|');
                roleByColumnIndex.entrySet().stream()
                        .sorted(Map.Entry.comparingByKey())
                        .forEach(e -> sb.append(e.getKey()).append(':').append(e.getValue().name()).append(','));
            }
            return sb.toString();
        }

        public static ColumnMapping deserialize(String raw) {
            if (raw == null || raw.isBlank()) return null;
            try {
                String[] parts = raw.trim().split("\\|", 2);
                int rowIdx = Integer.parseInt(parts[0].trim());
                Map<Integer, ColumnRole> map = new LinkedHashMap<>();
                if (parts.length == 2 && !parts[1].isBlank()) {
                    for (String token : parts[1].split(",")) {
                        if (token.isBlank() || !token.contains(":")) continue;
                        String[] kv = token.split(":", 2);
                        map.put(Integer.parseInt(kv[0].trim()), ColumnRole.valueOf(kv[1].trim()));
                    }
                }
                return map.isEmpty() ? null : new ColumnMapping(rowIdx, Map.copyOf(map));
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    public record PreviewCandidateRow(int rowIndex, List<String> cells) {}

    public record SheetPreview(
            int headerRowIndex,
            List<String> headers,
            List<List<String>> sampleRows,
            List<PreviewCandidateRow> candidateRows,
            Map<Integer, ColumnRole> detectedRoles,
            String detectedBank,
            String headerSignature) {
    }

    public ParsedStatement parse(Path file) throws IOException {
        return parse(file, null);
    }

    public ParsedStatement parse(Path file, String password) throws IOException {
        AuditParseResult result = parseWithAudit(file, password);
        if (result.errorCount() > 0) {
            List<String> invalidRows = result.auditRows().stream()
                    .filter(r -> !"PASSED".equalsIgnoreCase(r.status()))
                    .map(r -> "Row " + r.lineNo() + " / transaction " + r.sourceIndex() + ": "
                            + (r.error() == null ? "invalid values" : r.error()))
                    .toList();
            String detail = String.join("\n", invalidRows.stream().limit(8).toList());
            if (invalidRows.size() > 8)
                detail += "\n... and " + (invalidRows.size() - 8) + " more";
            throw new IllegalArgumentException("Bank statement contains " + invalidRows.size()
                    + " invalid transaction row(s). Nothing was imported.\n\n" + detail);
        }
        if (result.statement() == null || result.statement().rows().isEmpty()) {
            throw new IllegalArgumentException("No usable transactions were found in the bank statement file.");
        }
        return result.statement();
    }

    /**
     * Normalizes a bank account string by removing spaces, dashes, dots, and converting to uppercase.
     */
    public static boolean isFooterOrSummaryRow(String dateStr, String desc, String ref) {
        return isFooterOrSummaryRow(dateStr, desc, ref, null);
    }

    public static boolean isFooterOrSummaryRow(String dateStr, String desc, String ref, Row row) {
        String d = dateStr == null ? "" : dateStr.trim().toLowerCase(Locale.ROOT);
        String de = desc == null ? "" : desc.trim().toLowerCase(Locale.ROOT);
        String r = ref == null ? "" : ref.trim().toLowerCase(Locale.ROOT);
        String combined = d + " " + de + " " + r;

        if (combined.contains("generated on")
                || combined.contains("generated by")
                || combined.contains("state account branch")
                || (combined.contains("state") && combined.contains("branch"))
                || combined.contains("statement summary")
                || combined.contains("opening balance")
                || combined.contains("closing balance")
                || combined.contains("computer generated")
                || combined.contains("contents of this statement")
                || combined.contains("registered office")
                || combined.contains("end of statement")
                || combined.contains("closing balance includes")
                || combined.contains("requesting branch")
                || combined.contains("rtgs/neft")
                || combined.contains("micr :")
                || combined.contains("micr:")
                || combined.contains("nomination :")
                || combined.contains("nomination:")
                || combined.contains("joint holders")
                || combined.contains("debit count")
                || combined.contains("credit count")
                || combined.contains("dr count")
                || combined.contains("cr count")
                || combined.contains("total debit")
                || combined.contains("total credit")
                || d.startsWith("gstin")
                || d.startsWith("gstn")
                || de.startsWith("gstin")
                || de.startsWith("gstn")) {
            return true;
        }

        if (row != null) {
            for (int c = 0; c < row.getLastCellNum(); c++) {
                String val = cellStr(row.getCell(c)).trim().toLowerCase(Locale.ROOT);
                if (val.isBlank()) continue;
                if (val.contains("generated on")
                        || val.contains("generated by")
                        || val.contains("state account branch")
                        || (val.contains("state") && val.contains("branch"))
                        || val.contains("statement summary")
                        || val.contains("opening balance")
                        || val.contains("closing balance")
                        || val.contains("computer generated")
                        || val.contains("contents of this statement")
                        || val.contains("registered office")
                        || val.contains("end of statement")
                        || val.contains("closing balance includes")
                        || val.contains("requesting branch")
                        || val.contains("micr")
                        || val.contains("nomination")
                        || val.startsWith("gstin")
                        || val.startsWith("gstn")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static String normalizeAccount(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[^0-9A-Za-z]", "").toUpperCase(Locale.ROOT);
    }

    private static String resolveDefaultHolderName() {
        try {
            String name = org.example.service.BrandingService.companyName();
            return (name != null && !name.isBlank()) ? name : "Primary Account Holder";
        } catch (Throwable ignored) {
            return "Primary Account Holder";
        }
    }

    /**
     * Compares two bank accounts with tolerance for masking (e.g. "XXXX1234") or suffix matching.
     */
    public static boolean accountsMatch(String acc1, String acc2) {
        if (acc1 == null || acc2 == null) return false;
        String clean1 = normalizeAccount(acc1);
        String clean2 = normalizeAccount(acc2);
        if (clean1.isEmpty() || clean2.isEmpty()) return false;
        if (clean1.equalsIgnoreCase(clean2)) return true;

        String digits1 = clean1.replaceAll("[^0-9]", "");
        String digits2 = clean2.replaceAll("[^0-9]", "");
        if (!digits1.isEmpty() && digits1.equals(digits2)) return true;
        if (digits1.length() >= 4 && digits2.length() >= 4) {
            String tail1 = digits1.length() > 4 ? digits1.substring(digits1.length() - 4) : digits1;
            String tail2 = digits2.length() > 4 ? digits2.substring(digits2.length() - 4) : digits2;
            return tail1.equals(tail2);
        }
        return false;
    }

    public AuditParseResult parseWithAudit(Path file) throws IOException {
        return parseWithAudit(file, null, null);
    }

    public AuditParseResult parseWithAudit(Path file, String password) throws IOException {
        return parseWithAudit(file, password, null);
    }

    public AuditParseResult parseWithAudit(Path file, String password, ColumnMapping customMapping) throws IOException {
        boolean allowRawGrid = customMapping != null;
        try (Workbook wb = ImportWorkbookBridge.openWorkbook(file, password, allowRawGrid)) {
            Sheet sheet = wb.getSheetAt(0);
            return parseSheet(sheet, file, customMapping);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (org.apache.poi.EncryptedDocumentException e) {
            throw e;
        } catch (Exception e) {
            Throwable cause = e;
            while (cause != null) {
                if (cause instanceof org.apache.poi.EncryptedDocumentException ede) {
                    throw ede;
                }
                cause = cause.getCause();
            }
            throw new IOException("Failed to parse bank statement: " + e.getMessage(), e);
        }
    }

    /**
     * Inspects any statement sheet (.xlsx, .xls, .csv, .pdf) even if column headers are non-standard,
     * returning candidate header rows, sample cell previews, auto-detected roles, and header signature
     * for universal user column mapping.
     */
    public SheetPreview inspectSheet(Path file, String password) throws IOException {
        try (Workbook wb = ImportWorkbookBridge.openWorkbook(file, password, true)) {
            Sheet sheet = wb.getSheetAt(0);
            int maxScan = Math.min(120, sheet.getLastRowNum());
            String detectedBank = "Primary Bank";
            int detectedHeaderRow = -1;
            Map<Integer, ColumnRole> detectedRoles = new LinkedHashMap<>();
            List<PreviewCandidateRow> candidateRows = new ArrayList<>();

            for (int r = 0; r <= maxScan; r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                List<String> cells = readRowCells(row);
                if (cells.stream().allMatch(String::isBlank)) continue;

                for (String cVal : cells) {
                    if ("Primary Bank".equals(detectedBank) && !cVal.isBlank()) {
                        detectedBank = detectBankName(cVal, detectedBank);
                    }
                }
                if (cells.size() >= 3) {
                    candidateRows.add(new PreviewCandidateRow(r, cells));
                }
                if (detectedHeaderRow < 0) {
                    Map<Integer, ColumnRole> roles = detectRowRoles(row);
                    if (hasMinimumRequiredRoles(roles)) {
                        detectedHeaderRow = r;
                        detectedRoles = roles;
                    }
                }
            }

            if (detectedHeaderRow < 0 && !candidateRows.isEmpty()) {
                PreviewCandidateRow best = candidateRows.stream()
                        .max(Comparator.comparingInt(c -> (int) c.cells().stream().filter(s -> !s.isBlank()).count()))
                        .orElse(candidateRows.getFirst());
                detectedHeaderRow = best.rowIndex();
                Row row = sheet.getRow(detectedHeaderRow);
                if (row != null) detectedRoles = detectRowRoles(row);
            }

            List<String> headers = List.of();
            List<List<String>> samples = new ArrayList<>();
            if (detectedHeaderRow >= 0 && sheet.getRow(detectedHeaderRow) != null) {
                headers = readRowCells(sheet.getRow(detectedHeaderRow));
                for (int r = detectedHeaderRow + 1; r <= Math.min(sheet.getLastRowNum(), detectedHeaderRow + 5); r++) {
                    Row sampleRow = sheet.getRow(r);
                    if (sampleRow == null) continue;
                    List<String> rowCells = readRowCells(sampleRow);
                    if (!rowCells.stream().allMatch(String::isBlank)) {
                        samples.add(rowCells);
                        if (samples.size() >= 3) break;
                    }
                }
            }

            String signature = new ColumnMapping(Math.max(0, detectedHeaderRow), detectedRoles).headerSignature(headers);
            return new SheetPreview(
                    Math.max(0, detectedHeaderRow),
                    headers,
                    samples,
                    candidateRows,
                    detectedRoles,
                    detectedBank,
                    signature);
        } catch (org.apache.poi.EncryptedDocumentException | IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            Throwable cause = e;
            while (cause != null) {
                if (cause instanceof org.apache.poi.EncryptedDocumentException ede) throw ede;
                cause = cause.getCause();
            }
            throw new IOException("Failed to inspect bank statement columns: " + e.getMessage(), e);
        }
    }

    private AuditParseResult parseSheet(Sheet sheet, Path file, ColumnMapping customMapping) throws Exception {
        String fileName = file.getFileName().toString();
        int headerRowIdx = -1;
        int dateCol = -1, valDateCol = -1, descCol = -1, refCol = -1, drCol = -1, crCol = -1, amtCol = -1, dirCol = -1,
                balCol = -1, slCol = -1;

        String detectedBank = "Primary Bank";
        String account = "";
        String accountHolder = resolveDefaultHolderName();
        String currency = "INR";
        String branch = "Main Branch";
        String periodFrom = "";
        String periodTo = "";

        int maxHeaderScan = Math.min(100, sheet.getLastRowNum());
        for (int r = 0; r <= maxHeaderScan; r++) {
            Row row = sheet.getRow(r);
            if (row == null)
                continue;

            // Extract preamble metadata before header row
            for (int c = 0; c < row.getLastCellNum(); c++) {
                String cellVal = cellStr(row.getCell(c)).trim();
                if (cellVal.isBlank()) continue;

                if ("Primary Bank".equals(detectedBank)) {
                    detectedBank = detectBankName(cellVal, detectedBank);
                }

                if (account.isBlank()) {
                    var m = java.util.regex.Pattern.compile(
                            "(?i)(?:account|a/c|ac)\\s*(?:no\\.?|number)?(?:\\s*[:\\-]\\s*|\\s+)((?=[0-9A-Za-z*X]*\\d{4,})[0-9A-Za-z*X]{6,25})")
                            .matcher(cellVal);
                    if (m.find()) {
                        account = m.group(1).trim();
                    }
                }

                if (periodFrom.isBlank() || periodTo.isBlank()) {
                    var pm = java.util.regex.Pattern.compile("(?i)(?:statement\\s*from|period)\\s*[:\\-]?\\s*(?:from\\s+)?([0-9A-Za-z\\-/]{6,15})\\s+to\\s+([0-9A-Za-z\\-/]{6,15})").matcher(cellVal);
                    if (pm.find()) {
                        String pf = normalizeIsoDate(pm.group(1));
                        String pt = normalizeIsoDate(pm.group(2));
                        if (pf != null) periodFrom = pf;
                        if (pt != null) periodTo = pt;
                    }
                }

                if (c + 1 < row.getLastCellNum()) {
                    String k = cellVal.replaceAll("[:\\s]+$", "").trim();
                    String kLower = k.toLowerCase(Locale.ROOT);
                    String v = cellStr(row.getCell(c + 1)).trim();
                    if (account.isBlank() && (kLower.equals("account no.") || kLower.equals("account no")
                            || kLower.equals("account number") || kLower.contains("account no") || kLower.contains("account number"))) {
                        String digits = v.replaceAll("[^0-9A-Za-z]", "").trim();
                        if (!digits.isBlank()) account = digits;
                    } else if (kLower.equals("currency")) {
                        if (!v.isBlank()) currency = v;
                    } else if (kLower.equals("branch") || kLower.equals("branch name")) {
                        if (!v.isBlank()) branch = v;
                    } else if (kLower.equals("period") || kLower.equals("statement period") || kLower.equals("statement from")) {
                        String[] p = v.replaceFirst("(?i)^from\\s+", "").split("(?i)\\s+to\\s+");
                        if (p.length == 2) {
                            String pf = normalizeIsoDate(p[0]);
                            String pt = normalizeIsoDate(p[1]);
                            if (pf != null) periodFrom = pf;
                            if (pt != null) periodTo = pt;
                        }
                    }
                }
            }
            if (r == 1 && row.getCell(0) != null) {
                String maybeHolder = cellStr(row.getCell(0)).trim();
                if (!maybeHolder.isBlank() && !maybeHolder.toLowerCase(Locale.ROOT).contains("date")
                        && !maybeHolder.toLowerCase(Locale.ROOT).contains("statement")
                        && !maybeHolder.toLowerCase(Locale.ROOT).contains("template")) {
                    accountHolder = maybeHolder;
                }
            }

            if (customMapping != null && customMapping.headerRowIndex() == r && customMapping.roleByColumnIndex() != null) {
                Map<Integer, ColumnRole> customRoles = customMapping.roleByColumnIndex();
                if (hasMinimumRequiredRoles(customRoles)) {
                    headerRowIdx = r;
                    dateCol = findFirstCol(customRoles, ColumnRole.DATE);
                    valDateCol = findFirstCol(customRoles, ColumnRole.VALUE_DATE);
                    if (valDateCol < 0) valDateCol = dateCol;
                    descCol = findFirstCol(customRoles, ColumnRole.DESC);
                    refCol = findFirstCol(customRoles, ColumnRole.REF);
                    drCol = findFirstCol(customRoles, ColumnRole.DEBIT);
                    crCol = findFirstCol(customRoles, ColumnRole.CREDIT);
                    amtCol = findFirstCol(customRoles, ColumnRole.AMOUNT);
                    dirCol = findFirstCol(customRoles, ColumnRole.DIRECTION);
                    balCol = findFirstCol(customRoles, ColumnRole.BALANCE);
                    slCol = findFirstCol(customRoles, ColumnRole.SL_NO);
                    break;
                }
            }

            if (customMapping == null) {
                Map<Integer, ColumnRole> detected = detectRowRoles(row);
                if (hasMinimumRequiredRoles(detected)) {
                    headerRowIdx = r;
                    dateCol = findFirstCol(detected, ColumnRole.DATE);
                    valDateCol = findFirstCol(detected, ColumnRole.VALUE_DATE);
                    if (valDateCol < 0) valDateCol = dateCol;
                    descCol = findFirstCol(detected, ColumnRole.DESC);
                    refCol = findFirstCol(detected, ColumnRole.REF);
                    drCol = findFirstCol(detected, ColumnRole.DEBIT);
                    crCol = findFirstCol(detected, ColumnRole.CREDIT);
                    amtCol = findFirstCol(detected, ColumnRole.AMOUNT);
                    dirCol = findFirstCol(detected, ColumnRole.DIRECTION);
                    balCol = findFirstCol(detected, ColumnRole.BALANCE);
                    slCol = findFirstCol(detected, ColumnRole.SL_NO);
                    if (slCol >= 0 && amtCol >= 0 && dirCol >= 0) {
                        detectedBank = "Kotak Mahindra Bank";
                    }
                    break;
                }
            }
        }

        if (account.isBlank() && fileName != null) {
            var m = java.util.regex.Pattern.compile("(?i)(?:acct_statement_|account_|acct_)?([0-9A-Za-z*X]{6,25})").matcher(fileName);
            if (m.find()) {
                account = m.group(1).trim();
            }
        }

        if (headerRowIdx < 0) {
            throw new IllegalArgumentException(
                    "Could not detect valid bank transaction table headers (Date, Description/Narration, Debit/Credit or Amount). Please ensure columns exist or use the Standard Bank Statement Template.");
        }

        List<BankStatementApiClient.ImportRow> rows = new ArrayList<>();
        List<AuditRow> auditRows = new ArrayList<>();
        Double runningOpening = null, runningClosing = null;
        int errorCount = 0;
        int sourceIdx = 1;
        Map<String, Integer> occurrenceMap = new HashMap<>();

        for (int r = headerRowIdx + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null)
                continue;

            if (slCol >= 0) {
                String slText = cellStr(row.getCell(slCol)).trim();
                if (slText.isBlank() || !slText.matches("\\d+")) {
                    continue;
                }
                sourceIdx = Integer.parseInt(slText);
            }

            String dateStr = cellStr(row.getCell(dateCol));
            String desc = descCol >= 0 ? cellStr(row.getCell(descCol)) : "";
            String ref = refCol >= 0 ? cellStr(row.getCell(refCol)) : "";

            if (dateStr.isBlank() && desc.isBlank() && ref.isBlank())
                continue;
            if (isFooterOrSummaryRow(dateStr, desc, ref, row)) {
                continue;
            }
            // Skip bank privacy separator / asterisk divider rows (e.g. HDFC "********")
            if (dateStr.replace("*", "").isBlank() || desc.replace("*", "").isBlank()) {
                continue;
            }
            if (dateStr.matches("^[\\*\\-\\=\\_\\.]+$") || desc.matches("^[\\*\\-\\=\\_\\.]+$")) {
                continue;
            }

            if (desc.isBlank())
                desc = "Bank Transaction";
            if (ref.isBlank() || org.example.shared.BankNarrationParser.isSyntheticRef(ref)) {
                var parsedNarration = org.example.shared.BankNarrationParser.parse(desc, ref);
                if (parsedNarration.hasUtrOrRef()) {
                    ref = parsedNarration.utrOrRef();
                } else if (!ref.trim().toUpperCase(Locale.ROOT).matches("^REF-\\d+$")) {
                    ref = "REF-" + sourceIdx;
                }
            }

            String valDateStr = (valDateCol >= 0 && valDateCol != dateCol) ? cellStr(row.getCell(valDateCol)) : dateStr;
            if (valDateStr.isBlank())
                valDateStr = dateStr;

            double debit = 0, credit = 0;
            String dirError = null;
            if (drCol >= 0 || crCol >= 0) {
                debit = drCol >= 0 ? num(row.getCell(drCol)) : 0;
                credit = crCol >= 0 ? num(row.getCell(crCol)) : 0;
            } else if (amtCol >= 0) {
                double rawAmt = num(row.getCell(amtCol));
                String dir = dirCol >= 0 ? cellStr(row.getCell(dirCol)).trim().toUpperCase(Locale.ROOT) : "";
                if (dirCol >= 0 && !dir.isBlank() && !dir.startsWith("DR") && !dir.startsWith("CR")
                        && !dir.contains("DEBIT") && !dir.contains("CREDIT")) {
                    dirError = "Direction must be DR or CR, got '" + dir + "'";
                } else if (dir.startsWith("CR") || dir.contains("CREDIT") || (dir.isBlank() && rawAmt > 0)) {
                    credit = Math.abs(rawAmt);
                } else {
                    debit = Math.abs(rawAmt);
                }
            }

            double balance = balCol >= 0 ? num(row.getCell(balCol)) : 0;

            String parsedTimestamp = normalizeIsoTimestamp(row.getCell(dateCol), dateStr);
            String parsedDate = parsedTimestamp != null ? parsedTimestamp.substring(0, 10) : normalizeIsoDate(dateStr);
            String parsedValDate = normalizeIsoDate(valDateStr);
            if (parsedValDate == null)
                parsedValDate = parsedDate;

            if (dirError != null) {
                auditRows.add(new AuditRow(r + 1, sourceIdx, "", dateStr, valDateStr, desc, ref, debit, credit, balance,
                        "INVALID_ERROR", dirError));
                errorCount++;
                sourceIdx++;
                continue;
            }

            if (parsedDate == null) {
                // If amounts are zero or negative, or contains summary keywords, this is trailing footer/summary metadata
                if ((debit <= 0 && credit <= 0) || isFooterOrSummaryRow(dateStr, desc, ref, row)) {
                    continue;
                }
                auditRows.add(new AuditRow(r + 1, sourceIdx, "", dateStr, valDateStr, desc, ref, debit, credit, balance,
                        "INVALID_ERROR", "Invalid date format '" + dateStr + "'"));
                errorCount++;
                sourceIdx++;
                continue;
            }

            if (debit <= 0 && credit <= 0) {
                if (isFooterOrSummaryRow(dateStr, desc, ref, row) || desc.toLowerCase(Locale.ROOT).contains("total")
                        || desc.toLowerCase(Locale.ROOT).contains("balance") || desc.toLowerCase(Locale.ROOT).contains("statement")) {
                    continue;
                }
                auditRows.add(new AuditRow(r + 1, sourceIdx, parsedDate, parsedDate, parsedValDate, desc, ref, debit,
                        credit, balance, "INVALID_ERROR", "Both debit and credit amounts are zero"));
                errorCount++;
                sourceIdx++;
                continue;
            }

            if (runningOpening == null)
                runningOpening = balance - credit + debit;
            runningClosing = balance;

            String ts = parsedTimestamp != null ? parsedTimestamp : (parsedDate + "T00:00:00");
            String baseKey = (!account.isBlank() ? account : fileName) + "|" + ts + "|" + ref + "|"
                    + (desc != null ? desc.trim() : "") + "|"
                    + String.format(Locale.ROOT, "%.2f", debit) + "|"
                    + String.format(Locale.ROOT, "%.2f", credit) + "|"
                    + String.format(Locale.ROOT, "%.2f", balance);
            int occurrence = occurrenceMap.merge(baseKey, 1, Integer::sum);
            String fpKey = baseKey + "|#" + occurrence;
            String fp = sha256Hex(fpKey);

            // Standardize valueDate = parsedDate if not explicitly distinct
            String effectiveValueDate = parsedValDate != null ? parsedValDate : parsedDate;

            rows.add(new BankStatementApiClient.ImportRow(sourceIdx, ts, parsedDate, effectiveValueDate, desc, ref,
                    debit, credit, balance, fp));
            auditRows.add(new AuditRow(r + 1, sourceIdx, ts, parsedDate, effectiveValueDate, desc, ref, debit, credit,
                    balance, "PASSED", null));
            sourceIdx++;
        }

        if (rows.isEmpty() && errorCount > 0) {
            return new AuditParseResult(null, auditRows, auditRows.size(), errorCount);
        }

        String statementFrom = !periodFrom.isBlank() ? periodFrom
                : (rows.isEmpty() ? "" : rows.getFirst().transactionDate());
        String statementTo = !periodTo.isBlank() ? periodTo : (rows.isEmpty() ? "" : rows.getLast().transactionDate());

        byte[] rawBytes = Files.exists(file) ? Files.readAllBytes(file) : fileName.getBytes(StandardCharsets.UTF_8);
        String fileFingerprint = sha256Bytes(rawBytes);
        String rawCsvText = (fileName.toLowerCase(Locale.ROOT).endsWith(".csv")
                || fileName.toLowerCase(Locale.ROOT).endsWith(".txt")) && Files.exists(file)
                        ? Files.readString(file, StandardCharsets.UTF_8)
                        : "";

        ParsedStatement statement = new ParsedStatement(
                detectedBank,
                account,
                accountHolder,
                statementFrom,
                statementTo,
                currency,
                branch,
                runningOpening != null ? runningOpening : 0.0,
                runningClosing != null ? runningClosing : 0.0,
                fileFingerprint,
                fileName,
                rawCsvText,
                rows);

        return new AuditParseResult(statement, auditRows, auditRows.size(), errorCount);
    }

    private static String cellStr(Cell cell) {
        if (cell == null)
            return "";
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            try {
                LocalDate ld = cell.getLocalDateTimeCellValue().toLocalDate();
                return ld.toString();
            } catch (Exception ignored) {
            }
        }
        DataFormatter df = new DataFormatter();
        return df.formatCellValue(cell).trim();
    }

    public static boolean hasMinimumRequiredRoles(Map<Integer, ColumnRole> roles) {
        if (roles == null || roles.isEmpty()) return false;
        boolean hasDate = roles.containsValue(ColumnRole.DATE);
        boolean hasDescOrRef = roles.containsValue(ColumnRole.DESC) || roles.containsValue(ColumnRole.REF);
        boolean hasAmt = roles.containsValue(ColumnRole.DEBIT)
                || roles.containsValue(ColumnRole.CREDIT)
                || roles.containsValue(ColumnRole.AMOUNT);
        return hasDate && hasDescOrRef && hasAmt;
    }

    private static int findFirstCol(Map<Integer, ColumnRole> roles, ColumnRole target) {
        for (Map.Entry<Integer, ColumnRole> entry : roles.entrySet()) {
            if (entry.getValue() == target) return entry.getKey();
        }
        return -1;
    }

    private static List<String> readRowCells(Row row) {
        if (row == null || row.getLastCellNum() <= 0) return List.of();
        int count = row.getLastCellNum();
        List<String> cells = new ArrayList<>(count);
        for (int c = 0; c < count; c++) {
            cells.add(cellStr(row.getCell(c)));
        }
        return cells;
    }

    private static Map<Integer, ColumnRole> detectRowRoles(Row row) {
        Map<Integer, ColumnRole> roles = new LinkedHashMap<>();
        if (row == null || row.getLastCellNum() <= 0) return roles;
        boolean dateAssigned = false;
        for (int j = 0; j < row.getLastCellNum(); j++) {
            String raw = cellStr(row.getCell(j));
            ColumnRole role = classifyColumnRole(raw);
            if (role == ColumnRole.DATE) {
                if (dateAssigned) continue;
                dateAssigned = true;
            }
            if (role != ColumnRole.IGNORE) {
                roles.put(j, role);
            }
        }
        return roles;
    }

    public static ColumnRole classifyColumnRole(String rawHeader) {
        if (rawHeader == null || rawHeader.isBlank()) return ColumnRole.IGNORE;
        String h = rawHeader.toLowerCase(Locale.ROOT).trim();
        if (h.equals("sl. no.") || h.equals("sl no") || h.equals("sl.no") || h.equals("sr. no.")
                || h.equals("sr no") || h.equals("s.no") || h.equals("serial no")) {
            return ColumnRole.SL_NO;
        }
        if (h.contains("value") && h.contains("date")) return ColumnRole.VALUE_DATE;
        if (h.contains("date") || h.contains("txn date") || h.contains("trans date") || h.contains("post date")) {
            return ColumnRole.DATE;
        }
        if (h.contains("narrat") || h.contains("desc") || h.contains("partic") || h.contains("remark") || h.contains("detail")) {
            return ColumnRole.DESC;
        }
        if (h.contains("ref") || h.contains("chq") || h.contains("cheque") || h.contains("utr")) {
            return ColumnRole.REF;
        }
        if (h.contains("debit") || h.contains("withdrawal") || h.equals("dr") || h.equals("dr.")) {
            return ColumnRole.DEBIT;
        }
        if (h.contains("credit") || h.contains("deposit") || h.equals("cr") || h.equals("cr.")) {
            return ColumnRole.CREDIT;
        }
        if (h.contains("direction") || h.equals("dr/cr") || h.equals("dr / cr") || h.equals("cr/dr") || h.equals("type")) {
            return ColumnRole.DIRECTION;
        }
        if (h.contains("amount") || h.equals("amt") || h.equals("amt.")) {
            return ColumnRole.AMOUNT;
        }
        if (h.contains("balance") || h.contains("closing")) {
            return ColumnRole.BALANCE;
        }
        return ColumnRole.IGNORE;
    }

    private static String detectBankName(String cellVal, String current) {
        if (cellVal == null || cellVal.isBlank()) return current;
        String lower = cellVal.toLowerCase(Locale.ROOT);
        if (lower.contains("hdfc")) return "HDFC Bank";
        if (lower.contains("kotak")) return "Kotak Mahindra Bank";
        if (lower.contains("icici")) return "ICICI Bank";
        if (lower.contains("axis")) return "Axis Bank";
        if (lower.contains("state bank") || lower.contains("sbin")) return "State Bank of India";
        if (lower.contains("canara")) return "Canara Bank";
        if (lower.contains("bank of baroda") || lower.contains("barb0")) return "Bank of Baroda";
        if (lower.contains("punjab national") || lower.contains("punb0")) return "Punjab National Bank";
        return current;
    }

    private static String escapeCsvValue(String v) {
        if (v == null) return "";
        String s = v.trim();
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static double num(Cell cell) {
        if (cell == null)
            return 0;
        try {
            if (cell.getCellType() == CellType.NUMERIC)
                return cell.getNumericCellValue();
            String s = cellStr(cell).replace(",", "").replace("₹", "").replaceAll("[^0-9.\\-]", "");
            return s.isBlank() ? 0 : Double.parseDouble(s);
        } catch (Exception e) {
            return 0;
        }
    }

    private static String normalizeIsoTimestamp(Cell cell, String raw) {
        if (cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            try {
                return cell.getLocalDateTimeCellValue().withNano(0).toString();
            } catch (Exception ignored) {
            }
        }
        if (raw == null || raw.isBlank())
            return null;
        String clean = raw.trim().replace('/', '-');
        try {
            return LocalDateTime.parse(clean, TS_IN).toString();
        } catch (Exception ignored) {
        }
        String d = normalizeIsoDate(clean);
        return d != null ? d + "T00:00:00" : null;
    }

    private static String normalizeIsoDate(String raw) {
        if (raw == null || raw.isBlank())
            return null;
        String clean = raw.trim().replace('/', '-');
        if (clean.contains(" ") && clean.matches("^\\d{1,4}-\\d{1,2}-\\d{1,4}\\s+\\d{1,2}:.*")) {
            clean = clean.split("\\s+")[0];
        }
        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                return LocalDate.parse(clean, fmt).toString();
            } catch (Exception ignored) {
            }
        }
        try {
            if (clean.matches("^\\d{4}-\\d{1,2}-\\d{1,2}$")) {
                String[] p = clean.split("-");
                return String.format(Locale.ROOT, "%04d-%02d-%02d", Integer.parseInt(p[0]), Integer.parseInt(p[1]),
                        Integer.parseInt(p[2]));
            }
            if (clean.matches("^\\d{1,2}-\\d{1,2}-\\d{4}$")) {
                String[] p = clean.split("-");
                return String.format(Locale.ROOT, "%04d-%02d-%02d", Integer.parseInt(p[2]), Integer.parseInt(p[1]),
                        Integer.parseInt(p[0]));
            }
            if (clean.matches("^\\d{1,2}-\\d{1,2}-\\d{2}$")) {
                String[] p = clean.split("-");
                int yr = Integer.parseInt(p[2]);
                int fullYr = yr <= 69 ? 2000 + yr : 1900 + yr;
                return String.format(Locale.ROOT, "%04d-%02d-%02d", fullYr, Integer.parseInt(p[1]),
                        Integer.parseInt(p[0]));
            }
            if (clean.matches("^\\d{2}-\\d{1,2}-\\d{1,2}$")) {
                String[] p = clean.split("-");
                int yr = Integer.parseInt(p[0]);
                int fullYr = yr <= 69 ? 2000 + yr : 1900 + yr;
                return String.format(Locale.ROOT, "%04d-%02d-%02d", fullYr, Integer.parseInt(p[1]),
                        Integer.parseInt(p[2]));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static String sha256(Path p) throws IOException {
        return sha256Bytes(Files.readAllBytes(p));
    }

    private static String sha256Hex(String text) {
        return sha256Bytes(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256Bytes(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(bytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : hash)
                sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
