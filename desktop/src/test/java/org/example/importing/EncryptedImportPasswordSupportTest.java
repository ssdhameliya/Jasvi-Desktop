package org.example.importing;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.poifs.crypt.EncryptionInfo;
import org.apache.poi.poifs.crypt.EncryptionMode;
import org.apache.poi.poifs.crypt.Encryptor;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EncryptedImportPasswordSupportTest {

    private static Path writeEncryptedXlsx(Path target, String password) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook();
             POIFSFileSystem fs = new POIFSFileSystem()) {
            Sheet s = wb.createSheet("Items");
            Row hdr = s.createRow(0);
            hdr.createCell(0).setCellValue("Item Code");
            hdr.createCell(1).setCellValue("Description");
            hdr.createCell(2).setCellValue("HSN/SAC");

            Row r1 = s.createRow(1);
            r1.createCell(0).setCellValue("ITM-001");
            r1.createCell(1).setCellValue("Gate Valve 4 inch");
            r1.createCell(2).setCellValue("84818030");

            EncryptionInfo info = new EncryptionInfo(EncryptionMode.agile);
            Encryptor enc = info.getEncryptor();
            enc.confirmPassword(password);
            try (OutputStream os = enc.getDataStream(fs)) {
                wb.write(os);
            }
            try (OutputStream out = Files.newOutputStream(target)) {
                fs.writeFilesystem(out);
            }
        }
        return target;
    }

    private static Path writeEncryptedPdfBankStatement(Path target, String password) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            var regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                draw(cs, bold, 10, 40, 760, "ICICI BANK STATEMENT");
                draw(cs, regular, 9, 40, 742, "Account No.: 112233445566");
                draw(cs, bold, 9, 40, 712, "Date");
                draw(cs, bold, 9, 130, 712, "Description");
                draw(cs, bold, 9, 340, 712, "Credit");
                draw(cs, bold, 9, 440, 712, "Balance");
                draw(cs, regular, 9, 40, 692, "12-11-2026");
                draw(cs, regular, 9, 130, 692, "UPI RECEIPT INV-55");
                draw(cs, regular, 9, 340, 692, "9500.00");
                draw(cs, regular, 9, 440, 692, "29500.00");
            }
            StandardProtectionPolicy spp = new StandardProtectionPolicy("OWN99", password, new AccessPermission());
            spp.setEncryptionKeyLength(128);
            doc.protect(spp);
            doc.save(target.toFile());
        }
        return target;
    }

    private static void draw(PDPageContentStream cs, org.apache.pdfbox.pdmodel.font.PDFont font, float size,
                             float x, float y, String text) throws Exception {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(text);
        cs.endText();
    }

    @Test
    void encryptedExcelDetectedAndUnlockedAcrossBridgeAndPreview(@TempDir Path tempDir) throws Exception {
        Path xlsx = writeEncryptedXlsx(tempDir.resolve("items-locked.xlsx"), "SECRET123");
        ImportPreviewService previewService = new ImportPreviewService();
        List<String> domainFields = List.of("item_code", "description", "hsn_code");

        EncryptedDocumentException missingEx = assertThrows(EncryptedDocumentException.class,
                () -> ImportWorkbookBridge.openWorkbook(xlsx, null));
        assertTrue(ImportWorkbookBridge.isEncryptedException(missingEx));

        EncryptedDocumentException wrongEx = assertThrows(EncryptedDocumentException.class,
                () -> ImportWorkbookBridge.openWorkbook(xlsx, "WRONG"));
        assertTrue(ImportWorkbookBridge.isEncryptedException(wrongEx));

        try (Workbook unlocked = ImportWorkbookBridge.openWorkbook(xlsx, "SECRET123")) {
            assertEquals("ITM-001", unlocked.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
        }

        assertThrows(EncryptedDocumentException.class,
                () -> previewService.inspect(xlsx.toFile(), "Item Master", domainFields, null));
        assertThrows(EncryptedDocumentException.class,
                () -> previewService.inspect(xlsx.toFile(), "Item Master", domainFields, "WRONG"));

        var inspection = previewService.inspect(xlsx.toFile(), "Item Master", domainFields, "SECRET123");
        assertTrue(inspection.headers().containsAll(List.of("Item Code", "Description", "HSN/SAC")));

        Map<String, String> mapping = Map.of("item_code", "Item Code", "description", "Description", "hsn_code", "HSN/SAC");
        var preview = previewService.preview(xlsx.toFile(), "Item Master", mapping, domainFields, "SECRET123");
        assertTrue(preview.success());
        assertEquals(1, preview.rows().size());
        assertEquals("ITM-001", preview.rows().getFirst().get("item_code"));
    }

    @Test
    void encryptedPdfDetectedAndUnlockedInPreviewService(@TempDir Path tempDir) throws Exception {
        Path pdf = writeEncryptedPdfBankStatement(tempDir.resolve("bank-locked.pdf"), "PDFPASS99");
        ImportPreviewService previewService = new ImportPreviewService();

        EncryptedDocumentException missingEx = assertThrows(EncryptedDocumentException.class,
                () -> previewService.inspect(pdf.toFile(), "Bank Statement", List.of(), null));
        assertTrue(ImportWorkbookBridge.isEncryptedException(missingEx));

        EncryptedDocumentException wrongEx = assertThrows(EncryptedDocumentException.class,
                () -> previewService.inspect(pdf.toFile(), "Bank Statement", List.of(), "BAD"));
        assertTrue(ImportWorkbookBridge.isEncryptedException(wrongEx));

        var inspection = previewService.inspect(pdf.toFile(), "Bank Statement", List.of(), "PDFPASS99");
        assertEquals(6, inspection.headers().size());

        var preview = previewService.preview(pdf.toFile(), "Bank Statement", Map.of(), List.of(), "PDFPASS99");
        assertTrue(preview.success());
        assertEquals(1, preview.rows().size());
        assertEquals("9500.00", preview.rows().getFirst().get("amount"));
    }
}
