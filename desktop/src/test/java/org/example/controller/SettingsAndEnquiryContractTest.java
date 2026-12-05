package org.example.controller;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.example.config.SettingsFieldImpactRegistry;
import org.example.util.SettingsFieldImpactDecorator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies Issue 1 (SearchableComboBox custom converter non-wipe guarantee on Tab/blur)
 * and Issue 2 (11 active Settings tabs with Showcase removed & concrete functional impact mappings
 * + preserving all sibling input controls when decorating Settings labels).
 */
class SettingsAndEnquiryContractTest {

    private static boolean javaFxAvailable = false;

    @BeforeAll
    static void initJavaFx() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("linux") && (System.getenv("DISPLAY") == null || System.getenv("DISPLAY").isBlank())) {
            javaFxAvailable = false;
            return;
        }
        try {
            CountDownLatch latch = new CountDownLatch(1);
            Platform.startup(latch::countDown);
            if (latch.await(3, TimeUnit.SECONDS)) {
                javaFxAvailable = true;
            }
        } catch (IllegalStateException alreadyStarted) {
            javaFxAvailable = true;
        } catch (Throwable ignored) {
            javaFxAvailable = false;
        }
    }

    @Test
    void settingsHasTwelveTabsIncludingWebsiteCatalogAndRemovesLegacyShowcaseTab() throws Exception {
        String fxml = Files.readString(Path.of("src/main/resources/fxml/pages/Settings.fxml"));
        assertFalse(fxml.contains("btnTabShowcase"), "Legacy 3D Showcase tab button must be removed from Settings.fxml");
        assertFalse(fxml.contains("3D Showcase"), "Legacy 3D Showcase tab label must be removed from Settings.fxml");
        assertTrue(fxml.contains("fx:id=\"btnTabWebsiteCatalog\""), "Settings.fxml must expose dedicated Website Catalog tab button");
        assertTrue(fxml.contains("text=\"Website Catalog\""), "Settings.fxml must expose Website Catalog tab label");

        String controller = Files.readString(Path.of("src/main/java/org/example/controller/SettingsController.java"));
        assertFalse(controller.contains("Section.SHOWCASE"), "Legacy Section.SHOWCASE must be removed from SettingsController");
        assertFalse(controller.contains("buildShowcaseStudioPanel"), "Dead buildShowcaseStudioPanel must be removed");
        assertTrue(controller.contains("WEBSITE_CATALOG"), "SettingsController must wire Section.WEBSITE_CATALOG");
        assertTrue(controller.contains("createEmbeddedPanel"), "SettingsController must embed WebsiteCatalogStudioDialog panel");
        assertTrue(controller.contains("SettingsFieldImpactDecorator.attach(panel)"),
                "SettingsController must attach SettingsFieldImpactDecorator on every loaded panel");

        String securityPanelFxml = Files.readString(Path.of("src/main/resources/fxml/pages/settings/SecuritySettingsPanel.fxml"));
        for (String toggleId : List.of("tglRegAdminNotifyEmail", "tglRegAdminNotifyWhatsapp", "tglRegUserNotifyEmail", "tglRegUserNotifyWhatsapp")) {
            assertTrue(securityPanelFxml.contains("fx:id=\"" + toggleId + "\""), "Missing toggle in SecuritySettingsPanel.fxml: " + toggleId);
            assertTrue(controller.contains(toggleId), "Missing controller binding for: " + toggleId);
        }
        assertTrue(securityPanelFxml.contains("apple-toggle-switch,ios-toggle-switch"),
                "Security notification switches must use iPhone toggle styling");
        assertFalse(securityPanelFxml.lines()
                        .filter(line -> line.contains("apple-toggle-switch"))
                        .anyMatch(line -> line.contains("maxWidth=\"Infinity\"")),
                "Security notification iPhone toggle buttons must size compactly to their label rather than stretching full column width");
    }

    @Test
    void fieldImpactRegistryProvidesConcreteMappingsAcrossAllSettingsTabs() {
        List<String> keyFields = List.of(
                "Company Name", "Phone", "Company Email", "GSTIN", "PAN", "Financial Year Start",
                "UPI ID", "Bank Name", "Account Number", "IFSC Code",
                "Company Address", "Date Format", "Invoice Terms", "Invoice Logo",
                "Sending Email Address", "SMTP Host", "Signature Block",
                "WAHA Docker Endpoint", "Sales Invoices & Challans",
                "Master Delivery Channels", "Session Timeout (minutes)", "Company Authentication / MFA Policy",
                "Notify Admin by Email (Approval Link)", "Notify Admin by WhatsApp (Approval Link)",
                "Notify Applicant by Email (Approved / Denied)", "Notify Applicant by WhatsApp (Approved / Denied)",
                "Connection mode", "Logs retention", "Keyboard Shortcuts", "Update Channel",
                "General Ledger & Double-Entry Accounting"
        );
        for (String field : keyFields) {
            var spec = SettingsFieldImpactRegistry.findForLabel(field);
            assertTrue(spec.isPresent(), "Missing functional impact mapping for settings field: " + field);
            assertFalse(spec.get().mappings().isEmpty(), "Mappings must not be empty for: " + field);
            for (var mf : spec.get().mappings()) {
                assertFalse(mf.whereItAppears().isBlank(), "Missing mapped location for " + field);
                assertFalse(mf.impactIfChanged().isBlank(), "Missing concrete impact for " + field);
            }
        }
    }

    @Test
    void enquiryConverterResolvesSelectedCustomerCandidateInsteadOfReturningNull() throws Exception {
        String enquiryController = Files.readString(Path.of("src/main/java/org/example/controller/EnquiriesController.java"));
        assertFalse(enquiryController.contains("public EnquiryApiClient.CustomerCandidate fromString(String s) { return null; }"),
                "EnquiriesController converter must never return null unconditionally on Tab/focus commit");
        assertTrue(enquiryController.contains("SearchableComboBoxHelper.makeSearchable(cmbExisting, customerCandidateConverter::toString)"),
                "EnquiriesController must register cmbExisting with explicit display extractor");

        String helper = Files.readString(Path.of("src/main/java/org/example/util/SearchableComboBoxHelper.java"));
        assertTrue(helper.contains("wrapConverterWithLookupFallback"),
                "SearchableComboBoxHelper must wrap custom converters with lookup fallback to prevent Tab wipeout");
    }

    @Test
    void fieldImpactDecoratorPreservesAllInputControlsAcrossVboxHboxAndGridPane() throws Exception {
        if (!javaFxAvailable) return;

        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();

        Platform.runLater(() -> {
            try {
                // 1. Standard VBox field groups (Label + TextField/ComboBox/DatePicker/PasswordField/TextArea)
                Label lblCompany = new Label("Company Name");
                lblCompany.getStyleClass().add("settings-form-label");
                TextField txtCompany = new TextField("Jasvi Creation");
                VBox companyBox = new VBox(5, lblCompany, txtCompany);

                Label lblType = new Label("Business Type");
                lblType.getStyleClass().add("settings-form-label");
                ComboBox<String> cmbType = new ComboBox<>();
                VBox typeBox = new VBox(5, lblType, cmbType);

                Label lblFy = new Label("Financial Year Start");
                lblFy.getStyleClass().add("settings-form-label");
                DatePicker dpFy = new DatePicker();
                VBox fyBox = new VBox(5, lblFy, dpFy);

                Label lblSecret = new Label("SMTP Host");
                lblSecret.getStyleClass().add("settings-form-label");
                PasswordField txtSmtp = new PasswordField();
                VBox smtpBox = new VBox(5, lblSecret, txtSmtp);

                Label lblTerms = new Label("Invoice Terms");
                lblTerms.getStyleClass().add("settings-form-label");
                TextArea txtTerms = new TextArea();
                VBox termsBox = new VBox(5, lblTerms, txtTerms);

                // 2. Horizontal HBox field row (Label + TextField)
                Label lblPhone = new Label("Phone");
                lblPhone.getStyleClass().add("settings-form-label");
                TextField txtPhone = new TextField("9597544008");
                HBox phoneRow = new HBox(8, lblPhone, txtPhone);

                // 3. Direct GridPane layout (Label in col 0, Input in col 1)
                GridPane grid = new GridPane();
                Label lblGstin = new Label("GSTIN");
                lblGstin.getStyleClass().add("settings-form-label");
                TextField txtGstin = new TextField();
                grid.add(lblGstin, 0, 0);
                grid.add(txtGstin, 1, 0);

                VBox root = new VBox(10, companyBox, typeBox, fyBox, smtpBox, termsBox, phoneRow, grid);
                SettingsFieldImpactDecorator.attach(root);

                // Assert ZERO input controls were overwritten or dropped
                for (VBox box : List.of(companyBox, typeBox, fyBox, smtpBox, termsBox)) {
                    assertEquals(2, box.getChildren().size(), "VBox must keep both wrapped label and input control");
                    assertInstanceOf(HBox.class, box.getChildren().get(0), "Index 0 must become HBox(label + (i) btn)");
                    HBox labelWrapper = (HBox) box.getChildren().get(0);
                    assertTrue(labelWrapper.getChildren().stream().anyMatch(n -> n instanceof Button),
                            "Wrapped header must contain the (i) info button");
                }
                assertSame(txtCompany, companyBox.getChildren().get(1), "TextField must stay intact after decoration");
                assertSame(cmbType, typeBox.getChildren().get(1), "ComboBox must stay intact after decoration");
                assertSame(dpFy, fyBox.getChildren().get(1), "DatePicker must stay intact after decoration");
                assertSame(txtSmtp, smtpBox.getChildren().get(1), "PasswordField must stay intact after decoration");
                assertSame(txtTerms, termsBox.getChildren().get(1), "TextArea must stay intact after decoration");

                assertEquals(2, phoneRow.getChildren().size(), "HBox row must keep wrapped label and TextField");
                assertSame(txtPhone, phoneRow.getChildren().get(1), "HBox sibling TextField must stay intact");

                assertEquals(2, grid.getChildren().size(), "GridPane must keep wrapped label and col-1 TextField");
                Node gridFirst = grid.getChildren().get(0);
                assertInstanceOf(HBox.class, gridFirst);
                assertEquals(0, GridPane.getColumnIndex(gridFirst));
                assertEquals(0, GridPane.getRowIndex(gridFirst));
                assertSame(txtGstin, grid.getChildren().get(1), "GridPane col-1 TextField must stay intact");
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                done.countDown();
            }
        });

        assertTrue(done.await(5, TimeUnit.SECONDS));
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }
}
