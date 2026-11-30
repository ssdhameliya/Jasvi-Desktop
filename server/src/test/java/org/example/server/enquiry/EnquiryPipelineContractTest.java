package org.example.server.enquiry;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class EnquiryPipelineContractTest {

    @Test
    void tokenServiceSignsAndRejectsTampering() {
        EnquiryTokenService tokens = new EnquiryTokenService("unit-test-secret-key");
        String token = tokens.generateToken(42L, "ENY/2026-01");
        assertEquals(32, token.length());
        assertTrue(tokens.verifyToken(42L, "eny/2026-01", token));
        assertFalse(tokens.verifyToken(43L, "ENY/2026-01", token));
        assertFalse(tokens.verifyToken(42L, "ENY/2026-02", token));
        assertFalse(tokens.verifyToken(42L, "ENY/2026-01", "0".repeat(32)));
    }

    @Test
    void mobileViewUrlsTargetCorrectUatAndProdHosts() {
        EnquiryNotificationDispatcher uat = new EnquiryNotificationDispatcher(
                null, null, null, "UAT",
                "http://localhost:58080", "https://api-uat.jasviindustries.in", "https://api.jasviindustries.in");
        EnquiryNotificationDispatcher prod = new EnquiryNotificationDispatcher(
                null, null, null, "PROD",
                "http://localhost:58080", "https://api-uat.jasviindustries.in", "https://api.jasviindustries.in");

        assertEquals("https://api-uat.jasviindustries.in/api/public/enquiry-view?id=9&token=abc",
                uat.buildMobileViewUrl(9L, "abc"));
        assertEquals("https://api.jasviindustries.in/api/public/enquiry-view?id=9&token=abc",
                prod.buildMobileViewUrl(9L, "abc"));
    }

    @Test
    void enquiryEmailsUseDynamicSettingsAndOmitMobileActionButton() {
        EnquiryNotificationDispatcher dispatcher = new EnquiryNotificationDispatcher(
                null, null, null, "UAT",
                "http://localhost:58080", "https://api-uat.jasviindustries.in", "https://api.jasviindustries.in");
        var event = new EnquiryDtos.EnquirySubmittedEvent(
                101L, "ENQ/28-11-2026/0010", "PRODUCT_RFQ", "Ramesh Patel", "Apex Flow",
                "ramesh@example.com", "+91 9876543210", "Vadodara", "Globe Valves",
                "DN 100", "300#", "CF8M", "10 Nos", "Quote needed", null, "product-detail", false, "token-123");
        var company = new EnquiryNotificationDispatcher.CompanySettingsInfo(
                "Custom Engineering Pvt Ltd", "Plot 99, GIDC Vadodara", "+91 9000012345",
                "sales@customeng.example", "https://customeng.example",
                "Plot 99, GIDC Vadodara • +91 9000012345 • sales@customeng.example", "Regards,\nCustom Engineering");
        var tokens = dispatcher.buildTemplateTokens(event, company);

        var adminEmail = dispatcher.renderAdminEmail(event, company, tokens);
        assertFalse(adminEmail.body().contains("Open Enquiry on Mobile"), "Admin email must not contain mobile CTA button");
        assertTrue(adminEmail.body().contains("Custom Engineering Pvt Ltd"));
        assertFalse(adminEmail.body().contains("DS Industries"));

        var ackEmail = dispatcher.renderClientAckEmail(event, company, tokens);
        assertTrue(ackEmail.subject().contains("Custom Engineering Pvt Ltd"));
        assertFalse(ackEmail.subject().contains("DS Industries"));
        assertTrue(ackEmail.body().contains("Plot 99, GIDC Vadodara"));
        assertFalse(ackEmail.body().contains("Vraj Industrial Park"));
        assertFalse(ackEmail.body().contains("95126 90771"));
    }

    @Test
    void enquiryPipelineFollowsMasterDataLookupAndRule10Contracts() throws Exception {
        String migration = Files.readString(Path.of("src/main/resources/db/migration/V11_0_96__public_enquiries_register.sql"));
        assertTrue(migration.contains("CREATE TABLE IF NOT EXISTS public_enquiries"));
        assertTrue(migration.contains("CREATE TABLE IF NOT EXISTS enquiry_activity"));

        String linkMigration = Files.readString(Path.of("src/main/resources/db/migration/V11_0_98__quotation_enquiry_bidirectional_link.sql"));
        assertTrue(linkMigration.contains("source_enquiry_id"));
        assertTrue(linkMigration.contains("source_enquiry_no"));

        String qService = Files.readString(Path.of("src/main/java/org/example/server/quotation/QuotationService.java"));
        assertTrue(qService.contains("d.sourceEnquiryId()"));
        assertTrue(qService.contains("converted_quotation_id = ?"));

        String fbReq = Files.readString(Path.of("src/main/java/org/example/server/enquiry/EnquiryDtos.java"));
        assertTrue(fbReq.contains("String phone"));
        assertTrue(fbReq.contains("CustomerMatchResponse"));
        assertTrue(fbReq.contains("PrepareQuotationRequest"));

        String master = Files.readString(Path.of("src/main/java/org/example/server/master/MasterDataService.java"));
        assertTrue(master.contains("ensureReferenceFormat(\"REF_ENQUIRY\""));
        assertTrue(master.contains("ensureReferenceFormat(\"REF_FEEDBACK\""));
        assertTrue(master.contains("QTS_WEB"));

        String service = Files.readString(Path.of("src/main/java/org/example/server/enquiry/EnquiryService.java"));
        assertTrue(service.contains("operations.nextConfiguredReference"));
        assertTrue(service.contains("REF_ENQUIRY"));
        assertTrue(service.contains("REF_FEEDBACK"));
        assertTrue(service.contains("\"/fxml/pages/EnquiriesList.fxml\""));

        String dispatcher = Files.readString(Path.of("src/main/java/org/example/server/enquiry/EnquiryNotificationDispatcher.java"));
        assertTrue(dispatcher.contains("TransactionPhase.AFTER_COMMIT"));
        assertTrue(dispatcher.contains("Thread.ofVirtual()"));
        assertTrue(dispatcher.contains("WHATSAPP_SENT"));
        assertTrue(dispatcher.contains("communication_log"));

        String interceptor = Files.readString(Path.of("src/main/java/org/example/server/licensing/LicenseSecurityInterceptor.java"));
        assertTrue(interceptor.contains("/api/public/"));
        assertTrue(interceptor.contains("/public/"));

        String security = Files.readString(Path.of("src/main/java/org/example/server/security/SecurityConfig.java"));
        assertTrue(security.contains("https://web-uat.jasviindustries.in"));
        assertTrue(security.contains("https://jasviindustries.in"));
        assertTrue(security.contains("/api/enquiries/**"));

        String flagMigration = Files.readString(Path.of("src/main/resources/db/migration/V11_0_99__party_enquiry_flag.sql"));
        assertTrue(flagMigration.contains("enquiry_only"));
        assertTrue(qService.contains("enquiry_only"));
        assertTrue(service.contains("ENQUIRY_CUSTOMER_CREATED"));
        assertTrue(dispatcher.contains("CLIENT_WHATSAPP_SENT"));
        assertTrue(dispatcher.contains("enquiry_client_ack"));
        assertTrue(dispatcher.contains("feedback_client_ack"));
        assertTrue(dispatcher.contains("email.signature"));
        assertTrue(dispatcher.contains("email.signature.image"));
    }

    @Test
    void visitorWhatsappAckTemplateRendersAndSupportsWhatsapp() {
        var spec = org.example.shared.communication.NotificationTemplateCatalog.byKey("enquiry_client_ack").orElseThrow();
        assertTrue(spec.supportsWhatsapp(), "enquiry_client_ack must support WhatsApp acknowledgements");
        assertNotNull(spec.defaultWhatsappBody());
        assertTrue(spec.defaultWhatsappBody().contains("{EnquiryNo}"));

        var fbSpec = org.example.shared.communication.NotificationTemplateCatalog.byKey("feedback_client_ack").orElseThrow();
        assertTrue(fbSpec.supportsWhatsapp(), "feedback_client_ack must support WhatsApp acknowledgements");
        assertTrue(fbSpec.supportsEmail(), "feedback_client_ack must support Email acknowledgements");
        assertTrue(fbSpec.defaultEmailBody().contains("{Signature}"));
    }

    @Test
    void feedbackAckEmailUsesDedicatedFeedbackTemplateAndSupportsInlineSignatureImage() {
        EnquiryNotificationDispatcher dispatcher = new EnquiryNotificationDispatcher(
                null, null, null, "PROD",
                "http://localhost:58080", "https://api-uat.jasviindustries.in", "https://api.jasviindustries.in");
        var event = new EnquiryDtos.EnquirySubmittedEvent(
                202L, "FBK/29-11-2026/0001", "FEEDBACK", "Meera Shah", "Precision Valves",
                "meera@example.com", "+91 9876543210", "", "",
                "", "", "", "", "Excellent valve finish and timely dispatch!", 5, "feedback", false, "token-fbk");
        var company = new EnquiryNotificationDispatcher.CompanySettingsInfo(
                "Custom Engineering Pvt Ltd", "Plot 99, GIDC Vadodara", "+91 9000012345",
                "sales@customeng.example", "https://customeng.example",
                "Plot 99, GIDC Vadodara • +91 9000012345 • sales@customeng.example", "Regards,\nCustom Engineering");
        var tokens = dispatcher.buildTemplateTokens(event, company);

        var ackEmail = dispatcher.renderClientAckEmail(event, company, tokens, true);
        assertTrue(ackEmail.subject().contains("feedback"), "Subject should address feedback, not enquiry");
        assertTrue(ackEmail.body().contains("FBK/29-11-2026/0001"));
        assertTrue(ackEmail.body().contains("Feedback Acknowledgement"));
        assertTrue(ackEmail.body().contains("cid:signatureImage"), "Inline signature CID image should be embedded inside card");
    }
}
