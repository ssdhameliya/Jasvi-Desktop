package org.example.importing;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.EncryptedDocumentException;
import org.example.bank.UniversalBankStatementParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PdfBankStatementImportTest {

    private static void drawText(PDPageContentStream cs, PDFont font, float size, float x, float y, String text)
            throws Exception {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(text);
        cs.endText();
    }

    @Test
    void parsesRightAlignedDebitCreditWrappedNarrationAndPreamble(@TempDir Path tempDir) throws Exception {
        Path pdf = tempDir.resolve("hdfc-statement.pdf");
        PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                drawText(cs, bold, 12, 40, 790, "HDFC BANK LIMITED");
                drawText(cs, regular, 9, 40, 772, "JASVI INDUSTRIES");
                drawText(cs, regular, 9, 40, 756, "Account No.: 50200012345678");
                drawText(cs, regular, 9, 260, 756, "Period: From 01/11/2026 To 30/11/2026");
                drawText(cs, regular, 9, 40, 742, "Currency: INR");
                drawText(cs, regular, 9, 260, 742, "Branch: Ahmedabad Main");

                // Header row (left-aligned labels for Debit/Credit while numbers are right-aligned inside column)
                float headerY = 710;
                drawText(cs, bold, 9, 40, headerY, "Date");
                drawText(cs, bold, 9, 105, headerY, "Narration");
                drawText(cs, bold, 9, 305, headerY, "Chq / Ref No.");
                drawText(cs, bold, 9, 395, headerY, "Debit");
                drawText(cs, bold, 9, 455, headerY, "Credit");
                drawText(cs, bold, 9, 515, headerY, "Balance");

                // Row 1: Credit with wrapped narration
                drawText(cs, regular, 8.5f, 40, 690, "01/11/2026");
                drawText(cs, regular, 8.5f, 105, 690, "UPI/CR/431209871234/APEX");
                drawText(cs, regular, 8.5f, 305, 690, "431209871234");
                drawText(cs, regular, 8.5f, 458, 690, "15,000.00");
                drawText(cs, regular, 8.5f, 512, 690, "1,15,000.00");
                // Wrapped line 2 of Row 1 narration
                drawText(cs, regular, 8.5f, 105, 678, "ENGINEERING/HDFC/Inv 104");

                // Row 2: Debit only (Credit blank)
                drawText(cs, regular, 8.5f, 40, 660, "02/11/2026");
                drawText(cs, regular, 8.5f, 105, 660, "CHQ NO 452189 CLEARING VENDOR");
                drawText(cs, regular, 8.5f, 305, 660, "452189");
                drawText(cs, regular, 8.5f, 398, 660, "5,000.00");
                drawText(cs, regular, 8.5f, 512, 660, "1,10,000.00");

                // Row 3: Debit Bank Charge (auto REF-3)
                drawText(cs, regular, 8.5f, 40, 642, "03/11/2026");
                drawText(cs, regular, 8.5f, 105, 642, "MONTHLY FOLIO CHARGE");
                drawText(cs, regular, 8.5f, 405, 642, "150.00");
                drawText(cs, regular, 8.5f, 512, 642, "1,09,850.00");

                // Footer summary noise
                drawText(cs, bold, 8.5f, 40, 610, "Statement Summary: Total Debit 5,150.00  Total Credit 15,000.00");
                drawText(cs, regular, 8.5f, 40, 595, "Computer generated statement requires no signature");
            }
            doc.save(pdf.toFile());
        }

        var parsed = new UniversalBankStatementParser().parse(pdf);
        assertEquals("HDFC Bank", parsed.bankName());
        assertEquals("50200012345678", parsed.accountNumber());
        assertEquals("INR", parsed.currency());
        assertEquals("Ahmedabad Main", parsed.branch());
        assertEquals("2026-11-01", parsed.statementFrom());
        assertEquals("2026-11-30", parsed.statementTo());
        assertEquals(3, parsed.rows().size());

        var r1 = parsed.rows().get(0);
        assertEquals("2026-11-01", r1.transactionDate());
        assertTrue(r1.description().contains("APEX") && r1.description().contains("ENGINEERING/HDFC/Inv 104"),
                "Wrapped narration must be merged cleanly: " + r1.description());
        assertEquals("431209871234", r1.reference());
        assertEquals(0.0, r1.debit(), 0.01);
        assertEquals(15000.00, r1.credit(), 0.01);
        assertEquals(115000.00, r1.balance(), 0.01);

        var r2 = parsed.rows().get(1);
        assertEquals(5000.00, r2.debit(), 0.01);
        assertEquals(0.0, r2.credit(), 0.01);
        assertEquals(110000.00, r2.balance(), 0.01);

        var r3 = parsed.rows().get(2);
        assertEquals(150.00, r3.debit(), 0.01);
        assertEquals(0.0, r3.credit(), 0.01);
        assertEquals(109850.00, r3.balance(), 0.01);
        assertEquals("REF-3", r3.reference());

        // Also check ImportPreviewService works transparently on PDF
        var preview = new ImportPreviewService().preview(pdf.toFile(), "Bank Statement", Map.of(), List.of());
        assertTrue(preview.success());
        assertEquals(3, preview.rows().size());
    }

    @Test
    void handlesMultiPagePdfWithTwoLineWrappedHeadersAndRepeatedHeader(@TempDir Path tempDir) throws Exception {
        Path pdf = tempDir.resolve("multipage-statement.pdf");
        PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

        try (PDDocument doc = new PDDocument()) {
            // Page 1 with 2-line wrapped header
            PDPage p1 = new PDPage(PDRectangle.A4);
            doc.addPage(p1);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p1)) {
                drawText(cs, bold, 11, 40, 780, "Kotak Mahindra Bank");
                drawText(cs, regular, 9, 40, 762, "Account No.: 9988776655");

                drawText(cs, bold, 8.5f, 40, 728, "Tran");
                drawText(cs, bold, 8.5f, 105, 728, "Particulars");
                drawText(cs, bold, 8.5f, 300, 728, "Chq./Ref.");
                drawText(cs, bold, 8.5f, 375, 728, "Withdrawal");
                drawText(cs, bold, 8.5f, 445, 728, "Deposit");
                drawText(cs, bold, 8.5f, 515, 728, "Closing");

                drawText(cs, bold, 8.5f, 40, 717, "Date");
                drawText(cs, bold, 8.5f, 300, 717, "No.");
                drawText(cs, bold, 8.5f, 375, 717, "Amt.");
                drawText(cs, bold, 8.5f, 445, 717, "Amt.");
                drawText(cs, bold, 8.5f, 515, 717, "Balance");

                drawText(cs, regular, 8.5f, 40, 695, "05 Nov 2026");
                drawText(cs, regular, 8.5f, 105, 695, "NEFT-HDFC0001-ACME CORP");
                drawText(cs, regular, 8.5f, 300, 695, "N11223344");
                drawText(cs, regular, 8.5f, 445, 695, "25,000.00");
                drawText(cs, regular, 8.5f, 515, 695, "75,000.00");
                drawText(cs, regular, 8, 250, 40, "Page 1 of 2");
            }

            // Page 2 with repeated banner and repeated 2-line header
            PDPage p2 = new PDPage(PDRectangle.A4);
            doc.addPage(p2);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p2)) {
                drawText(cs, bold, 11, 40, 780, "Kotak Mahindra Bank");

                drawText(cs, bold, 8.5f, 40, 728, "Tran");
                drawText(cs, bold, 8.5f, 105, 728, "Particulars");
                drawText(cs, bold, 8.5f, 300, 728, "Chq./Ref.");
                drawText(cs, bold, 8.5f, 375, 728, "Withdrawal");
                drawText(cs, bold, 8.5f, 445, 728, "Deposit");
                drawText(cs, bold, 8.5f, 515, 728, "Closing");

                drawText(cs, bold, 8.5f, 40, 717, "Date");
                drawText(cs, bold, 8.5f, 300, 717, "No.");
                drawText(cs, bold, 8.5f, 375, 717, "Amt.");
                drawText(cs, bold, 8.5f, 445, 717, "Amt.");
                drawText(cs, bold, 8.5f, 515, 717, "Balance");

                drawText(cs, regular, 8.5f, 40, 695, "06 Nov 2026");
                drawText(cs, regular, 8.5f, 105, 695, "RTGS VENDOR PAYMENT");
                drawText(cs, regular, 8.5f, 300, 695, "R99887766");
                drawText(cs, regular, 8.5f, 375, 695, "10,000.00");
                drawText(cs, regular, 8.5f, 515, 695, "65,000.00");
                drawText(cs, regular, 8, 250, 40, "Page 2 of 2");
            }
            doc.save(pdf.toFile());
        }

        var parsed = new UniversalBankStatementParser().parse(pdf);
        assertEquals("Kotak Mahindra Bank", parsed.bankName());
        assertEquals("9988776655", parsed.accountNumber());
        assertEquals(2, parsed.rows().size());
        assertEquals(25000.00, parsed.rows().get(0).credit(), 0.01);
        assertEquals(10000.00, parsed.rows().get(1).debit(), 0.01);
    }

    @Test
    void enforcesPasswordDecryptionAndRejectsScannedPdf(@TempDir Path tempDir) throws Exception {
        PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

        // 1. Encrypted PDF
        Path encryptedPdf = tempDir.resolve("encrypted.pdf");
        try (PDDocument doc = new PDDocument()) {
            PDPage p = new PDPage(PDRectangle.A4);
            doc.addPage(p);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p)) {
                drawText(cs, bold, 10, 40, 740, "SBI Bank Account Statement");
                drawText(cs, bold, 9, 40, 710, "Date");
                drawText(cs, bold, 9, 120, 710, "Description");
                drawText(cs, bold, 9, 340, 710, "Credit");
                drawText(cs, bold, 9, 440, 710, "Balance");
                drawText(cs, regular, 9, 40, 690, "10-11-2026");
                drawText(cs, regular, 9, 120, 690, "NEFT RECEIPT");
                drawText(cs, regular, 9, 340, 690, "12000.00");
                drawText(cs, regular, 9, 440, 690, "12000.00");
            }
            AccessPermission ap = new AccessPermission();
            StandardProtectionPolicy spp = new StandardProtectionPolicy("OWNER99", "JASVI123", ap);
            spp.setEncryptionKeyLength(128);
            doc.protect(spp);
            doc.save(encryptedPdf.toFile());
        }

        UniversalBankStatementParser parser = new UniversalBankStatementParser();
        assertThrows(EncryptedDocumentException.class, () -> parser.parseWithAudit(encryptedPdf));
        assertThrows(EncryptedDocumentException.class, () -> parser.parseWithAudit(encryptedPdf, "WRONG"));

        var unlocked = parser.parse(encryptedPdf, "JASVI123");
        assertEquals(1, unlocked.rows().size());
        assertEquals(12000.00, unlocked.rows().getFirst().credit(), 0.01);

        // 2. Scanned/image-only PDF (no extractable text)
        Path scannedPdf = tempDir.resolve("scanned.pdf");
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage(PDRectangle.A4));
            doc.save(scannedPdf.toFile());
        }
        IllegalArgumentException scannedEx = assertThrows(IllegalArgumentException.class,
                () -> parser.parseWithAudit(scannedPdf));
        assertTrue(scannedEx.getMessage().toLowerCase().contains("scanned"));
    }

    @Test
    void parsesSbiThreeLineHeaderPreamblePageNoFooterAndAes256(@TempDir Path tempDir) throws Exception {
        Path sbiPdf = tempDir.resolve("AccountStatement_sbi_test.pdf");
        PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

        try (PDDocument doc = new PDDocument()) {
            PDPage p1 = new PDPage(PDRectangle.A4);
            doc.addPage(p1);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p1)) {
                drawText(cs, bold, 12, 330, 790, "State Bank of India");
                drawText(cs, regular, 8.5f, 330, 765, "Branch Name : NIKOL CHAR RASTA");
                drawText(cs, regular, 8.5f, 330, 750, "Account Number : 20104492473");
                drawText(cs, regular, 8.5f, 330, 735, "IFSC Code : SBIN0017900");
                drawText(cs, regular, 8.5f, 210, 705, "Statement From : 01-04-2026 to 30-11-2026");

                // 3-line stacked SBI header: Ref No/ | Cheque | No
                drawText(cs, bold, 8.5f, 35, 678, "Value Date");
                drawText(cs, bold, 8.5f, 98, 678, "Post Date");
                drawText(cs, bold, 8.5f, 165, 678, "Details");
                drawText(cs, bold, 8.5f, 305, 678, "Ref No/");
                drawText(cs, bold, 8.5f, 370, 678, "Debit");
                drawText(cs, bold, 8.5f, 435, 678, "Credit");
                drawText(cs, bold, 8.5f, 500, 678, "Balance");

                drawText(cs, bold, 8.5f, 305, 667, "Cheque");
                drawText(cs, bold, 8.5f, 305, 656, "No");

                // Row 1
                drawText(cs, regular, 8.5f, 35, 636, "03/04/2026");
                drawText(cs, regular, 8.5f, 98, 636, "03/04/2026");
                drawText(cs, regular, 8.5f, 165, 636, "DIRECT DR 0041586254689 OF");
                drawText(cs, regular, 8.5f, 305, 636, "-");
                drawText(cs, regular, 8.5f, 370, 636, "80,000.00");
                drawText(cs, regular, 8.5f, 435, 636, "-");
                drawText(cs, regular, 8.5f, 500, 636, "43,131.03");
                drawText(cs, regular, 8.5f, 165, 624, "Mr. SHAILESHBHAI SHAM AT");
                drawText(cs, regular, 8.5f, 165, 612, "17900 NIKOL CHAR RASTA");

                // Row 2
                drawText(cs, regular, 8.5f, 35, 594, "04/04/2026");
                drawText(cs, regular, 8.5f, 98, 594, "04/04/2026");
                drawText(cs, regular, 8.5f, 165, 594, "DEP TFR IMPS/609444412197/RE1");
                drawText(cs, regular, 8.5f, 305, 594, "-");
                drawText(cs, regular, 8.5f, 370, 594, "-");
                drawText(cs, regular, 8.5f, 435, 594, "20,000.00");
                drawText(cs, regular, 8.5f, 500, 594, "63,131.03");

                drawText(cs, regular, 8, 250, 40, "Page no. 1");
            }
            AccessPermission ap = new AccessPermission();
            StandardProtectionPolicy spp = new StandardProtectionPolicy("OWNER99", "90771010485", ap);
            spp.setEncryptionKeyLength(256);
            doc.protect(spp);
            doc.save(sbiPdf.toFile());
        }

        UniversalBankStatementParser parser = new UniversalBankStatementParser();
        assertThrows(EncryptedDocumentException.class, () -> parser.parseWithAudit(sbiPdf, "WRONGPASS"));
        var parsed = parser.parse(sbiPdf, "90771010485");

        assertEquals("State Bank of India", parsed.bankName());
        assertEquals("20104492473", parsed.accountNumber());
        assertEquals("NIKOL CHAR RASTA", parsed.branch());
        assertEquals("2026-04-01", parsed.statementFrom());
        assertEquals("2026-11-30", parsed.statementTo());
        assertEquals(2, parsed.rows().size());

        var r1 = parsed.rows().get(0);
        assertEquals("2026-04-03", r1.transactionDate());
        assertTrue(r1.description().contains("DIRECT DR") && r1.description().contains("NIKOL CHAR RASTA"));
        assertEquals(80000.00, r1.debit(), 0.01);
        assertEquals(0.0, r1.credit(), 0.01);
        assertEquals(43131.03, r1.balance(), 0.01);

        var r2 = parsed.rows().get(1);
        assertEquals("609444412197", r2.reference());
        assertEquals(20000.00, r2.credit(), 0.01);
        assertFalse(r2.description().toLowerCase().contains("page no."), "Page no. footer must not bleed into narration");
    }

    @Test
    void supportsCustomUniversalColumnMappingAndProfileSerialization(@TempDir Path tempDir) throws Exception {
        Path customCsv = tempDir.resolve("custom-bank.csv");
        java.nio.file.Files.writeString(customCsv, String.join("\n",
                "Bank XYZ Custom Export",
                "ColA,ColB,ColC,ColD,ColE",
                "15-11-2026,NEFT/INV-205,0,45000.00,145000.00",
                "16-11-2026,RENT PAYMENT,12000.00,0,133000.00"));

        UniversalBankStatementParser parser = new UniversalBankStatementParser();
        assertThrows(IllegalArgumentException.class, () -> parser.parseWithAudit(customCsv));

        var preview = parser.inspectSheet(customCsv, null);
        assertFalse(preview.candidateRows().isEmpty());

        Map<Integer, UniversalBankStatementParser.ColumnRole> roles = Map.of(
                0, UniversalBankStatementParser.ColumnRole.DATE,
                1, UniversalBankStatementParser.ColumnRole.DESC,
                2, UniversalBankStatementParser.ColumnRole.DEBIT,
                3, UniversalBankStatementParser.ColumnRole.CREDIT,
                4, UniversalBankStatementParser.ColumnRole.BALANCE);
        var mapping = new UniversalBankStatementParser.ColumnMapping(1, roles);
        var roundTrip = UniversalBankStatementParser.ColumnMapping.deserialize(mapping.serialize());
        assertNotNull(roundTrip);

        var parsed = parser.parseWithAudit(customCsv, null, roundTrip);
        assertEquals(0, parsed.errorCount());
        assertEquals(2, parsed.statement().rows().size());
        assertEquals(45000.00, parsed.statement().rows().get(0).credit(), 0.01);
        assertEquals(12000.00, parsed.statement().rows().get(1).debit(), 0.01);
    }
}
