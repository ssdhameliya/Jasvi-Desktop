package org.example.importing;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.nio.file.Path;
import java.security.Provider;
import java.security.Security;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Coordinate-aware PDF bank statement table extractor.
 * Extracts text spans with X/Y geometry via PDFBox 3.x and normalizes them into
 * an in-memory Apache POI XSSFWorkbook so UniversalBankStatementParser handles
 * PDF, XLSX, XLS, and CSV uniformly.
 */
public final class PdfTableExtractor {

    private static final float Y_LINE_TOLERANCE = 3.2f;
    private static final float TWO_LINE_HEADER_MAX_Y_GAP = 18.0f;
    private static final float MULTI_LINE_HEADER_TOTAL_Y_GAP = 36.0f;
    private static final int MIN_DIGITAL_TEXT_CHARS = 25;

    static {
        registerSecurityProviderIfPresent();
    }

    private static final Pattern PREAMBLE_KV_PATTERN = Pattern.compile(
            "^(?i)(Account\\s*(?:No\\.?|Number)|A/C\\s*(?:No\\.?|Number)?|Branch(?:\\s*Name)?|IFSC(?:\\s*Code)?|Currency|(?:Statement\\s*)?Period|Statement\\s*From|Date\\s*of\\s*Statement|Clear\\s*Balance)\\s*[:\\-]\\s*(.+)$");
    private static final Pattern DATE_CELL_PATTERN = Pattern.compile(
            "^(?:\\d{1,4}[\\-/]\\d{1,2}[\\-/]\\d{1,4}|\\d{1,2}[\\-\\s]+[A-Za-z]{3}[\\-\\s]+\\d{2,4})(?:\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)?(?:\\s.*)?$");
    private static final Pattern NUMERIC_TOKEN_PATTERN = Pattern.compile(
            "^(?:[₹RsINR.\\s]*)?[\\(\\+\\-]?\\d[\\d,]*\\.?\\d*\\)?(?:\\s*(?:DR|CR))?$");

    private enum HeaderRole {
        SL_NO,
        DATE,
        VALUE_DATE,
        DESC,
        REF,
        DEBIT,
        CREDIT,
        AMOUNT,
        DIRECTION,
        BALANCE
    }

    private record WordSpan(int pageIndex, float x1, float x2, float y, float spaceWidth, String text) {
        float centerX() {
            return (x1 + x2) * 0.5f;
        }
    }

    private record VisualLine(int pageIndex, float y, List<WordSpan> spans) {
        String joinedText() {
            StringBuilder sb = new StringBuilder();
            for (WordSpan s : spans) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(s.text());
            }
            return sb.toString().trim();
        }
    }

    private record Segment(float x1, float x2, String text) {}

    private record ColumnDef(String label, HeaderRole role, float x1, float x2) {
        boolean isNumeric() {
            return role == HeaderRole.DEBIT
                    || role == HeaderRole.CREDIT
                    || role == HeaderRole.AMOUNT
                    || role == HeaderRole.BALANCE
                    || role == HeaderRole.SL_NO;
        }
    }

    private PdfTableExtractor() {}

    private static void registerSecurityProviderIfPresent() {
        try {
            if (Security.getProvider("BC") == null) {
                Class<?> bcClass = Class.forName("org.bouncycastle.jce.provider.BouncyCastleProvider");
                if (Provider.class.isAssignableFrom(bcClass)) {
                    Security.addProvider((Provider) bcClass.getDeclaredConstructor().newInstance());
                }
            }
        } catch (Throwable ignored) {
            // Standard JCE handles AES-128/256 even if BouncyCastle provider is unavailable
        }
    }

    public static Workbook pdfToWorkbook(Path path, String password) throws IOException {
        return pdfToWorkbook(path, password, false);
    }

    /**
     * Converts a PDF bank statement into an in-memory workbook.
     * When {@code allowRawGridFallback} is true, falls back to gutter-split raw lines if headers cannot be auto-detected
     * so interactive column mapping can bind custom bank templates.
     */
    public static Workbook pdfToWorkbook(Path path, String password, boolean allowRawGridFallback) throws IOException {
        if (path == null) {
            throw new IllegalArgumentException("PDF file path cannot be null.");
        }

        try (PDDocument doc = openPdfDocument(path, password)) {
            if (doc.getNumberOfPages() == 0) {
                throw new IllegalArgumentException("The PDF file contains no pages.");
            }

            List<VisualLine> allLines = extractVisualLines(doc);
            int totalChars = allLines.stream()
                    .flatMap(l -> l.spans().stream())
                    .mapToInt(s -> s.text().length())
                    .sum();
            if (totalChars < MIN_DIGITAL_TEXT_CHARS) {
                throw new IllegalArgumentException(
                        "This PDF contains scanned images or no extractable text. "
                        + "Please use a digital statement PDF or the Excel/CSV export from your bank portal.");
            }

            return buildWorkbookFromLines(allLines, allowRawGridFallback);
        }
    }

    private static PDDocument openPdfDocument(Path path, String password) throws IOException {
        if (password != null && !password.isEmpty()) {
            try {
                return Loader.loadPDF(path.toFile(), password);
            } catch (InvalidPasswordException e) {
                String trimmed = password.trim();
                if (!trimmed.isEmpty() && !trimmed.equals(password)) {
                    try {
                        return Loader.loadPDF(path.toFile(), trimmed);
                    } catch (InvalidPasswordException nested) {
                        throw new EncryptedDocumentException(
                                "Invalid password for encrypted bank statement PDF.", nested);
                    }
                }
                throw new EncryptedDocumentException(
                        "Invalid password for encrypted bank statement PDF.", e);
            }
        }
        try {
            return Loader.loadPDF(path.toFile());
        } catch (InvalidPasswordException e) {
            try {
                return Loader.loadPDF(path.toFile(), "");
            } catch (InvalidPasswordException nested) {
                throw new EncryptedDocumentException(
                        "The bank statement PDF is password-protected.", nested);
            }
        }
    }

    private static List<VisualLine> extractVisualLines(PDDocument doc) throws IOException {
        List<WordSpan> collected = new ArrayList<>();
        PDFTextStripper stripper = new PDFTextStripper() {
            private int pageIdx = 0;

            @Override
            protected void startPage(PDPage page) throws IOException {
                super.startPage(page);
                pageIdx++;
            }

            @Override
            protected void writeString(String text, List<TextPosition> textPositions) throws IOException {
                if (textPositions == null || textPositions.isEmpty()) {
                    return;
                }
                StringBuilder buf = new StringBuilder();
                float spanX1 = 0f;
                float spanX2 = 0f;
                float spanY = 0f;
                float spanSpace = 3.0f;

                for (TextPosition pos : textPositions) {
                    String ch = pos.getUnicode();
                    if (ch == null || ch.isBlank()) {
                        continue;
                    }
                    float px1 = pos.getXDirAdj();
                    float px2 = px1 + Math.max(pos.getWidthDirAdj(), 0.5f);
                    float py = pos.getYDirAdj();
                    float spaceW = pos.getWidthOfSpace() > 0.5f ? pos.getWidthOfSpace() : Math.max(pos.getFontSizeInPt() * 0.28f, 2.5f);

                    if (buf.isEmpty()) {
                        buf.append(ch);
                        spanX1 = px1;
                        spanX2 = px2;
                        spanY = py;
                        spanSpace = spaceW;
                    } else {
                        boolean sameBaseline = Math.abs(py - spanY) <= 2.5f;
                        float gap = px1 - spanX2;
                        float wordBreakLimit = Math.max(1.6f, Math.min(spanSpace, spaceW) * 0.60f);
                        if (sameBaseline && gap <= wordBreakLimit && gap >= -2.5f) {
                            buf.append(ch);
                            spanX2 = Math.max(spanX2, px2);
                        } else {
                            collected.add(new WordSpan(pageIdx, spanX1, spanX2, spanY, spanSpace, buf.toString()));
                            buf.setLength(0);
                            buf.append(ch);
                            spanX1 = px1;
                            spanX2 = px2;
                            spanY = py;
                            spanSpace = spaceW;
                        }
                    }
                }
                if (!buf.isEmpty()) {
                    collected.add(new WordSpan(pageIdx, spanX1, spanX2, spanY, spanSpace, buf.toString()));
                }
            }
        };
        stripper.setSortByPosition(true);
        stripper.getText(doc);

        Map<Integer, List<WordSpan>> byPage = new HashMap<>();
        for (WordSpan span : collected) {
            byPage.computeIfAbsent(span.pageIndex(), k -> new ArrayList<>()).add(span);
        }

        List<VisualLine> lines = new ArrayList<>();
        List<Integer> pages = byPage.keySet().stream().sorted().toList();
        for (int page : pages) {
            List<WordSpan> pageSpans = byPage.get(page);
            pageSpans.sort(Comparator.comparingDouble(WordSpan::y).thenComparingDouble(WordSpan::x1));

            List<WordSpan> currentGroup = new ArrayList<>();
            float anchorY = 0f;
            for (WordSpan span : pageSpans) {
                if (currentGroup.isEmpty()) {
                    currentGroup.add(span);
                    anchorY = span.y();
                } else if (Math.abs(span.y() - anchorY) <= Y_LINE_TOLERANCE) {
                    currentGroup.add(span);
                } else {
                    currentGroup.sort(Comparator.comparingDouble(WordSpan::x1));
                    lines.add(new VisualLine(page, anchorY, List.copyOf(currentGroup)));
                    currentGroup = new ArrayList<>();
                    currentGroup.add(span);
                    anchorY = span.y();
                }
            }
            if (!currentGroup.isEmpty()) {
                currentGroup.sort(Comparator.comparingDouble(WordSpan::x1));
                lines.add(new VisualLine(page, anchorY, List.copyOf(currentGroup)));
            }
        }
        return lines;
    }

    private record HeaderBlock(int startIdx, int endIdx, List<ColumnDef> columns) {}

    private static Workbook buildWorkbookFromLines(List<VisualLine> lines, boolean allowRawGridFallback) {
        HeaderBlock found = null;
        for (int i = 0; i < lines.size(); i++) {
            found = detectHeaderBlock(lines, i);
            if (found != null) break;
        }

        if (found == null) {
            if (allowRawGridFallback) {
                XSSFWorkbook rawWb = new XSSFWorkbook();
                Sheet sheet = rawWb.createSheet("PDF Raw");
                int outRow = 0;
                for (VisualLine line : lines) {
                    if (isPageChromeOrNoise(line.joinedText())) continue;
                    List<String> cells = splitPreambleCells(line);
                    if (!cells.isEmpty()) writeRow(sheet.createRow(outRow++), cells);
                }
                return rawWb;
            }
            throw new IllegalArgumentException(
                    "Could not detect valid bank transaction table headers (Date, Description/Narration, Debit/Credit or Amount) inside the PDF.");
        }

        int headerStartIdx = found.startIdx();
        int headerEndIdx = found.endIdx();
        List<ColumnDef> columns = found.columns();

        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet("PDF Import");
        int outRow = 0;

        // 1. Write preamble lines before the first header row
        for (int i = 0; i < headerStartIdx; i++) {
            List<String> preambleCells = splitPreambleCells(lines.get(i));
            if (!preambleCells.isEmpty()) {
                writeRow(sheet.createRow(outRow++), preambleCells);
            }
        }

        // 2. Gather candidate lines across all pages, skipping repeated page banners/headers
        List<VisualLine> candidateDataLines = new ArrayList<>();
        int lastPage = lines.get(headerEndIdx).pageIndex();
        for (int i = headerEndIdx + 1; i < lines.size(); i++) {
            VisualLine line = lines.get(i);
            if (line.pageIndex() != lastPage) {
                lastPage = line.pageIndex();
                int repeatedIdx = findRepeatedHeaderOnPage(lines, i, lastPage);
                if (repeatedIdx >= 0) {
                    i = repeatedIdx;
                    continue;
                }
            }
            if (!detectHeaderColumns(line).isEmpty()) {
                continue;
            }
            if (isPageChromeOrNoise(line.joinedText())) {
                continue;
            }
            candidateDataLines.add(line);
        }

        // 3. Refine column divider X positions using data row occupancy gutters
        float[] dividers = computeColumnDividers(columns, candidateDataLines);

        // 4. Write normalized header row
        List<String> headerLabels = columns.stream().map(ColumnDef::label).toList();
        writeRow(sheet.createRow(outRow++), headerLabels);

        // 5. Assign tokens per line into columns and merge wrapped continuation narration lines
        List<String[]> assembledRows = assembleTransactionRows(columns, dividers, candidateDataLines);
        for (String[] rowCells : assembledRows) {
            writeRow(sheet.createRow(outRow++), List.of(rowCells));
        }

        return wb;
    }

    private static HeaderBlock detectHeaderBlock(List<VisualLine> lines, int startIdx) {
        if (startIdx < 0 || startIdx >= lines.size()) return null;
        VisualLine first = lines.get(startIdx);
        if (isLineDataLike(first)) return null;

        // Check up to 3 stacked header lines first when trailing lines only hold header continuation tokens (e.g. SBI "Ref No/ | Cheque | No")
        for (int spanCount = 3; spanCount >= 2; spanCount--) {
            int endIdx = startIdx + spanCount - 1;
            if (endIdx >= lines.size()) continue;
            boolean contiguous = true;
            for (int k = startIdx + 1; k <= endIdx; k++) {
                VisualLine prev = lines.get(k - 1);
                VisualLine cur = lines.get(k);
                if (cur.pageIndex() != first.pageIndex()
                        || Math.abs(cur.y() - prev.y()) > TWO_LINE_HEADER_MAX_Y_GAP
                        || Math.abs(cur.y() - first.y()) > MULTI_LINE_HEADER_TOTAL_Y_GAP
                        || isLineDataLike(cur)) {
                    contiguous = false;
                    break;
                }
            }
            if (!contiguous) continue;
            List<ColumnDef> merged = detectMultiLineHeaderColumns(lines.subList(startIdx, endIdx + 1));
            if (!merged.isEmpty()) {
                return new HeaderBlock(startIdx, endIdx, merged);
            }
        }

        List<ColumnDef> single = detectHeaderColumns(first);
        return single.isEmpty() ? null : new HeaderBlock(startIdx, startIdx, single);
    }

    private static boolean isLineDataLike(VisualLine line) {
        for (WordSpan span : line.spans()) {
            String t = span.text().trim();
            if (DATE_CELL_PATTERN.matcher(t).matches()) return true;
        }
        return false;
    }

    private static int findRepeatedHeaderOnPage(List<VisualLine> lines, int startIdx, int page) {
        int limit = Math.min(lines.size(), startIdx + 25);
        for (int j = startIdx; j < limit; j++) {
            if (lines.get(j).pageIndex() != page) break;
            HeaderBlock block = detectHeaderBlock(lines, j);
            if (block != null) {
                return block.endIdx();
            }
        }
        return -1;
    }

    private static List<String> splitPreambleCells(VisualLine line) {
        List<WordSpan> spans = line.spans();
        if (spans.isEmpty()) return List.of();
        List<String> cells = new ArrayList<>();
        StringBuilder cur = new StringBuilder(spans.getFirst().text());
        float prevX2 = spans.getFirst().x2();
        float prevSpace = spans.getFirst().spaceWidth();
        for (int i = 1; i < spans.size(); i++) {
            WordSpan s = spans.get(i);
            float gap = s.x1() - prevX2;
            if (gap > Math.max(10.0f, prevSpace * 3.0f)) {
                addPreambleCellSplittingKeyValue(cells, cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(' ');
            }
            cur.append(s.text());
            prevX2 = s.x2();
            prevSpace = s.spaceWidth();
        }
        if (!cur.isEmpty()) {
            addPreambleCellSplittingKeyValue(cells, cur.toString().trim());
        }
        return cells;
    }

    private static void addPreambleCellSplittingKeyValue(List<String> out, String text) {
        if (text.isBlank()) return;
        Matcher m = PREAMBLE_KV_PATTERN.matcher(text);
        if (m.matches()) {
            out.add(m.group(1).trim());
            out.add(m.group(2).trim());
        } else {
            out.add(text);
        }
    }

    private static List<ColumnDef> detectHeaderColumns(VisualLine line) {
        return detectHeaderFromSpans(line.spans());
    }

    private static List<ColumnDef> detectMultiLineHeaderColumns(List<VisualLine> headerLines) {
        if (headerLines == null || headerLines.size() < 2) return List.of();
        List<Segment> accumulated = new ArrayList<>(groupHeaderSegments(headerLines.getFirst().spans()));
        if (accumulated.isEmpty()) return List.of();

        for (int rowIdx = 1; rowIdx < headerLines.size(); rowIdx++) {
            List<Segment> lowerSegments = groupHeaderSegments(headerLines.get(rowIdx).spans());
            if (lowerSegments.isEmpty()) return List.of();

            boolean[] usedLower = new boolean[lowerSegments.size()];
            List<Segment> nextAcc = new ArrayList<>();
            for (Segment acc : accumulated) {
                StringBuilder label = new StringBuilder(acc.text());
                float x1 = acc.x1();
                float x2 = acc.x2();
                for (int b = 0; b < lowerSegments.size(); b++) {
                    if (usedLower[b]) continue;
                    Segment ls = lowerSegments.get(b);
                    boolean overlaps = ls.x1() <= acc.x2() + 10.0f && ls.x2() >= acc.x1() - 10.0f;
                    if (overlaps) {
                        label.append(' ').append(ls.text());
                        x1 = Math.min(x1, ls.x1());
                        x2 = Math.max(x2, ls.x2());
                        usedLower[b] = true;
                    }
                }
                nextAcc.add(new Segment(x1, x2, label.toString().trim()));
            }
            for (int b = 0; b < lowerSegments.size(); b++) {
                if (!usedLower[b]) {
                    // For a 3rd+ line, stray unmerged segments indicate this line is already body content, not header
                    if (rowIdx >= 2) return List.of();
                    nextAcc.add(lowerSegments.get(b));
                }
            }
            accumulated = nextAcc;
        }
        accumulated.sort(Comparator.comparingDouble(Segment::x1));
        return validateHeaderSegments(accumulated);
    }

    private static List<ColumnDef> detectHeaderFromSpans(List<WordSpan> spans) {
        if (spans.size() < 3) return List.of();
        List<Segment> segments = groupHeaderSegments(spans);
        return validateHeaderSegments(segments);
    }

    private static List<Segment> groupHeaderSegments(List<WordSpan> spans) {
        List<Segment> segments = new ArrayList<>();
        if (spans.isEmpty()) return segments;

        WordSpan first = spans.getFirst();
        String curText = first.text();
        float curX1 = first.x1();
        float curX2 = first.x2();
        float curSpace = first.spaceWidth();

        for (int i = 1; i < spans.size(); i++) {
            WordSpan next = spans.get(i);
            float gap = next.x1() - curX2;
            String candidateMerged = curText + " " + next.text();
            HeaderRole curRole = classifyHeaderRole(curText);
            HeaderRole nextRole = classifyHeaderRole(next.text());
            HeaderRole mergedRole = classifyHeaderRole(candidateMerged);

            boolean closeGap = gap <= Math.max(9.0f, curSpace * 3.0f);
            boolean explicitPhraseContinuation = isHeaderPhraseContinuation(curText, next.text(), mergedRole, curRole, nextRole);
            boolean splitsTwoRoles = curRole != null && nextRole != null && curRole != nextRole && !explicitPhraseContinuation;

            if (closeGap && !splitsTwoRoles) {
                curText = candidateMerged;
                curX2 = Math.max(curX2, next.x2());
                curSpace = next.spaceWidth();
            } else {
                segments.add(new Segment(curX1, curX2, curText));
                curText = next.text();
                curX1 = next.x1();
                curX2 = next.x2();
                curSpace = next.spaceWidth();
            }
        }
        segments.add(new Segment(curX1, curX2, curText));
        return segments;
    }

    private static boolean isHeaderPhraseContinuation(
            String left, String right, HeaderRole merged, HeaderRole leftRole, HeaderRole rightRole) {
        String l = left.toLowerCase(Locale.ROOT);
        String r = right.toLowerCase(Locale.ROOT);
        if (merged == HeaderRole.VALUE_DATE && (l.contains("value") || l.equals("val")) && r.contains("date")) {
            return true;
        }
        if (merged == HeaderRole.DATE && (l.contains("tran") || l.contains("txn") || l.contains("post")) && r.contains("date")) {
            return true;
        }
        if (merged == HeaderRole.DIRECTION && (l.equals("dr") || l.equals("dr/")) && (r.equals("/") || r.equals("cr") || r.equals("/cr"))) {
            return true;
        }
        if (merged == HeaderRole.REF && (l.contains("chq") || l.contains("ref") || l.contains("cheque"))
                && (r.contains("ref") || r.contains("no") || r.equals("/"))) {
            return true;
        }
        if ((merged == HeaderRole.DEBIT || merged == HeaderRole.CREDIT)
                && (r.startsWith("amt") || r.startsWith("amount"))) {
            return true;
        }
        if (merged == HeaderRole.BALANCE && r.contains("balance")) {
            return true;
        }
        if ((merged == HeaderRole.SL_NO) && r.startsWith("no")) {
            return true;
        }
        return leftRole == null && rightRole == merged && merged != null;
    }

    private static List<ColumnDef> validateHeaderSegments(List<Segment> segments) {
        List<ColumnDef> cols = new ArrayList<>();
        boolean hasDate = false;
        boolean hasDescOrRef = false;
        boolean hasAmountCol = false;

        for (Segment seg : segments) {
            HeaderRole role = classifyHeaderRole(seg.text());
            if (role == HeaderRole.DATE && !hasDate) {
                hasDate = true;
            } else if (role == HeaderRole.DESC || role == HeaderRole.REF) {
                hasDescOrRef = true;
            } else if (role == HeaderRole.DEBIT || role == HeaderRole.CREDIT || role == HeaderRole.AMOUNT) {
                hasAmountCol = true;
            }
            cols.add(new ColumnDef(seg.text(), role, seg.x1(), seg.x2()));
        }

        if (hasDate && hasDescOrRef && hasAmountCol) {
            return cols;
        }
        return List.of();
    }

    private static HeaderRole classifyHeaderRole(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String h = raw.toLowerCase(Locale.ROOT).trim();
        if (h.equals("sl. no.") || h.equals("sl no") || h.equals("sl.no") || h.equals("sr. no.")
                || h.equals("sr no") || h.equals("s.no") || h.equals("serial no") || h.equals("#")) {
            return HeaderRole.SL_NO;
        }
        if (h.contains("value") && h.contains("date")) {
            return HeaderRole.VALUE_DATE;
        }
        if (h.contains("date") || h.contains("txn date") || h.contains("trans date") || h.contains("tran date")) {
            return HeaderRole.DATE;
        }
        if (h.contains("narrat") || h.contains("desc") || h.contains("partic") || h.contains("remark") || h.contains("details")) {
            return HeaderRole.DESC;
        }
        if (h.contains("ref") || h.contains("chq") || h.contains("cheque") || h.contains("utr")) {
            return HeaderRole.REF;
        }
        if (h.contains("debit") || h.contains("withdrawal") || h.equals("dr") || h.equals("dr.")) {
            return HeaderRole.DEBIT;
        }
        if (h.contains("credit") || h.contains("deposit") || h.equals("cr") || h.equals("cr.")) {
            return HeaderRole.CREDIT;
        }
        if (h.equals("dr/cr") || h.equals("dr / cr") || h.contains("direction") || h.equals("type")) {
            return HeaderRole.DIRECTION;
        }
        if (h.contains("amount") || h.equals("amt") || h.equals("amt.")) {
            return HeaderRole.AMOUNT;
        }
        if (h.contains("balance") || h.contains("closing")) {
            return HeaderRole.BALANCE;
        }
        return null;
    }

    private static float[] computeColumnDividers(List<ColumnDef> cols, List<VisualLine> dataLines) {
        int n = cols.size();
        float[] dividers = new float[Math.max(0, n - 1)];
        if (n <= 1) return dividers;

        List<WordSpan> dataSpans = new ArrayList<>();
        for (VisualLine line : dataLines) {
            if (isLikelyFooterLine(line.joinedText())) continue;
            dataSpans.addAll(line.spans());
        }

        for (int k = 0; k < n - 1; k++) {
            ColumnDef left = cols.get(k);
            ColumnDef right = cols.get(k + 1);
            float hdrMid = (left.x2() + right.x1()) * 0.5f;

            boolean crossesHdrMid = false;
            for (WordSpan s : dataSpans) {
                if (s.x1() < hdrMid - 0.5f && s.x2() > hdrMid + 0.5f) {
                    crossesHdrMid = true;
                    break;
                }
            }
            if (!crossesHdrMid) {
                dividers[k] = hdrMid;
                continue;
            }

            float minSearch = left.x1() + 4.0f;
            float maxSearch = right.x2() - 4.0f;
            if (right.isNumeric() && !left.isNumeric()) {
                maxSearch = right.x2() - 2.0f;
            }
            if (maxSearch <= minSearch + 2.0f) {
                dividers[k] = hdrMid;
                continue;
            }

            int startPx = Math.max(0, (int) Math.floor(minSearch));
            int endPx = Math.max(startPx + 1, (int) Math.ceil(maxSearch));
            int len = endPx - startPx + 1;
            int[] occupancy = new int[len];

            for (WordSpan s : dataSpans) {
                if (s.x2() < startPx || s.x1() > endPx) continue;
                int a = Math.max(startPx, (int) Math.floor(s.x1()));
                int b = Math.min(endPx, (int) Math.ceil(s.x2()));
                for (int x = a; x <= b; x++) {
                    occupancy[x - startPx]++;
                }
            }

            int minOcc = Integer.MAX_VALUE;
            for (int occ : occupancy) {
                if (occ < minOcc) minOcc = occ;
            }

            // Pick the lowest-occupancy run closest to hdrMid (ties broken by widest gutter)
            double bestScore = Double.MAX_VALUE;
            float bestX = hdrMid;
            int i = 0;
            while (i < len) {
                if (occupancy[i] == minOcc) {
                    int runStart = i;
                    while (i < len && occupancy[i] == minOcc) i++;
                    int runEnd = i - 1;
                    float runMid = startPx + (runStart + runEnd) * 0.5f;
                    int runWidth = runEnd - runStart + 1;
                    double score = Math.abs(runMid - hdrMid) - Math.min(runWidth, 12) * 0.5;
                    if (score < bestScore) {
                        bestScore = score;
                        bestX = runMid;
                    }
                } else {
                    i++;
                }
            }
            dividers[k] = bestX;
        }
        return dividers;
    }

    private static List<String[]> assembleTransactionRows(
            List<ColumnDef> cols, float[] dividers, List<VisualLine> candidateLines) {
        int colCount = cols.size();
        int dateIdx = findRoleIndex(cols, HeaderRole.DATE);
        int descIdx = findRoleIndex(cols, HeaderRole.DESC);
        int refIdx = findRoleIndex(cols, HeaderRole.REF);
        int slIdx = findRoleIndex(cols, HeaderRole.SL_NO);

        List<String[]> result = new ArrayList<>();
        String[] activeRow = null;

        for (VisualLine line : candidateLines) {
            String joined = line.joinedText();
            if (joined.isBlank() || joined.matches("^[\\*\\-\\=\\_\\.\\s]+$")) {
                continue;
            }
            if (isLikelyFooterLine(joined)) {
                if (activeRow != null) {
                    result.add(activeRow);
                    activeRow = null;
                }
                continue;
            }

            String[] row = new String[colCount];
            for (int c = 0; c < colCount; c++) row[c] = "";

            for (WordSpan span : line.spans()) {
                int targetCol = resolveColumnIndex(cols, dividers, span);
                if (row[targetCol].isEmpty()) {
                    row[targetCol] = span.text();
                } else {
                    row[targetCol] = row[targetCol] + " " + span.text();
                }
            }

            boolean hasDate = dateIdx >= 0 && looksLikeDateCell(row[dateIdx]);
            boolean hasSl = slIdx >= 0 && row[slIdx].trim().matches("\\d+");
            boolean hasAnyAmount = hasAnyNumericAmount(cols, row);
            boolean hasNarrationOrRef = (descIdx >= 0 && !row[descIdx].isBlank())
                    || (refIdx >= 0 && !row[refIdx].isBlank());

            if (hasDate || hasSl) {
                if (activeRow != null) {
                    result.add(activeRow);
                }
                activeRow = row;
            } else if (activeRow != null && !hasAnyAmount && hasNarrationOrRef) {
                // Continuation narration / reference wrapped onto the next line
                if (descIdx >= 0 && !row[descIdx].isBlank()) {
                    activeRow[descIdx] = activeRow[descIdx].isBlank()
                            ? row[descIdx].trim()
                            : activeRow[descIdx] + " " + row[descIdx].trim();
                }
                if (refIdx >= 0 && !row[refIdx].isBlank()) {
                    activeRow[refIdx] = activeRow[refIdx].isBlank()
                            ? row[refIdx].trim()
                            : activeRow[refIdx] + " " + row[refIdx].trim();
                }
            } else if (activeRow != null && hasAnyAmount && !hasAnyNumericAmount(cols, activeRow)) {
                // Handle bottom-aligned numeric amounts belonging to the previous date line
                for (int c = 0; c < colCount; c++) {
                    if (!row[c].isBlank()) {
                        activeRow[c] = activeRow[c].isBlank() ? row[c].trim() : activeRow[c] + " " + row[c].trim();
                    }
                }
            } else {
                if (activeRow != null) {
                    result.add(activeRow);
                    activeRow = null;
                }
                if (hasAnyAmount) {
                    result.add(row);
                }
            }
        }
        if (activeRow != null) {
            result.add(activeRow);
        }
        return result;
    }

    private static int resolveColumnIndex(List<ColumnDef> cols, float[] dividers, WordSpan span) {
        if (cols.size() == 1) return 0;
        float cx = span.centerX();
        for (int k = 0; k < dividers.length; k++) {
            if (cx < dividers[k]) {
                return k;
            }
        }
        return cols.size() - 1;
    }

    private static int findRoleIndex(List<ColumnDef> cols, HeaderRole role) {
        for (int i = 0; i < cols.size(); i++) {
            if (cols.get(i).role() == role) return i;
        }
        return -1;
    }

    private static boolean looksLikeDateCell(String text) {
        if (text == null || text.isBlank()) return false;
        return DATE_CELL_PATTERN.matcher(text.trim()).matches();
    }

    private static boolean hasAnyNumericAmount(List<ColumnDef> cols, String[] row) {
        for (int i = 0; i < cols.size(); i++) {
            HeaderRole role = cols.get(i).role();
            if (role == HeaderRole.DEBIT || role == HeaderRole.CREDIT || role == HeaderRole.AMOUNT) {
                String v = row[i] == null ? "" : row[i].trim();
                if (!v.isBlank() && NUMERIC_TOKEN_PATTERN.matcher(v).matches()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isPageChromeOrNoise(String joined) {
        if (joined == null || joined.isBlank()) return true;
        String lower = joined.toLowerCase(Locale.ROOT).trim();
        if (lower.matches("^page\\s*(?:no\\.?\\s*)?\\d+(?:\\s*(?:of|/)\\s*\\d+)?$")) return true;
        if (lower.contains("page ") && lower.contains(" of ") && lower.length() < 40) return true;
        if (lower.contains("computer generated statement")
                || lower.contains("this is a system generated statement")
                || lower.contains("contents of this statement will be considered correct")
                || lower.contains("registered office :")
                || lower.contains("registered office:")) {
            return true;
        }
        return false;
    }

    private static boolean isLikelyFooterLine(String joined) {
        if (joined == null || joined.isBlank()) return false;
        String lower = joined.toLowerCase(Locale.ROOT).trim();
        return lower.startsWith("statement summary")
                || lower.startsWith("end of statement")
                || lower.startsWith("total debit")
                || lower.startsWith("total credit")
                || lower.startsWith("debit count")
                || lower.startsWith("credit count")
                || lower.startsWith("generated on")
                || lower.startsWith("generated by")
                || lower.contains("closing balance includes");
    }

    private static void writeRow(Row row, List<String> cells) {
        for (int c = 0; c < cells.size(); c++) {
            Cell cell = row.createCell(c);
            cell.setCellValue(cells.get(c) == null ? "" : cells.get(c));
        }
    }
}
