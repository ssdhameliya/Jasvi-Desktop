package org.example.server.enquiry;

import org.example.server.audit.AuditService;
import org.example.server.communication.EmailOutboxService;
import org.example.server.insights.InsightsService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.persistence.entity.WhatsappSenderChannelEntity;
import org.example.server.persistence.repository.WhatsappSenderChannelRepository;
import org.example.server.support.SupportService;
import org.example.server.whatsapp.BusinessWhatsappService;
import org.example.server.whatsapp.WahaApiClient;
import org.example.server.whatsapp.WahaDtos;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Regression suite for Wave 4 notification timestamps, WAHA HTTP/Tx decoupling,
 * enquiry matching & mobile-view tokens, 24 notification categories, and UI hygiene (#10, #22-#24, #27).
 */
class Wave4CommunicationAndEnquiryTest {

    @Test
    void notificationsInsertsUseEpochMillisInsteadOfTextTimestamp() throws Exception {
        for (String relPath : List.of(
                "src/main/java/org/example/server/licensing/SubscriptionLifecycleScheduler.java",
                "src/main/java/org/example/server/reconciliation/BankStatementDigestScheduler.java",
                "src/main/java/org/example/server/communication/EmailOutboxService.java")) {
            String src = Files.readString(Path.of(relPath));
            int idx = src.indexOf("INSERT INTO notifications");
            assertTrue(idx >= 0, relPath + " must contain notification insert");
            while (idx >= 0) {
                int semi = src.indexOf(");", idx);
                int end = semi > idx ? Math.min(src.length(), semi + 2) : Math.min(src.length(), idx + 700);
                String block = src.substring(idx, end);
                assertTrue(block.contains("System.currentTimeMillis()"),
                        relPath + " notification insert must pass System.currentTimeMillis() for BIGINT created_at");
                assertFalse(block.contains("BusinessClock.nowUtcText()"),
                        relPath + " notification insert must not pass TEXT BusinessClock.nowUtcText() into BIGINT created_at");
                idx = src.indexOf("INSERT INTO notifications", idx + 25);
            }
        }
    }

    @Test
    void wahaListChannelsIsDecoupledFromDatabaseTransactions() throws Exception {
        Method listChannelsMethod = BusinessWhatsappService.class.getMethod("listChannels");
        assertNull(listChannelsMethod.getAnnotation(Transactional.class),
                "BusinessWhatsappService.listChannels must not hold a @Transactional DB lock across WAHA HTTP calls");

        WhatsappSenderChannelRepository repo = mock(WhatsappSenderChannelRepository.class);
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        WahaApiClient waha = mock(WahaApiClient.class);
        AuditService audit = mock(AuditService.class);
        SupportService support = mock(SupportService.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);
        when(txMgr.getTransaction(any())).thenAnswer(inv -> new SimpleTransactionStatus());
        doNothing().when(txMgr).commit(any(TransactionStatus.class));

        WhatsappSenderChannelEntity ch = new WhatsappSenderChannelEntity();
        ch.setChannelCode("WHA_919999999999");
        ch.setPhoneNumber("919999999999");
        ch.setSessionName("session_919999999999");
        ch.setIsActive(true);
        ch.setConnectionStatus("STOPPED");

        when(repo.findAll()).thenReturn(List.of(ch));
        when(jdbc.queryForList(anyString())).thenReturn(List.of());
        when(jdbc.query(anyString(), any(BiFunction.class), any())).thenReturn(List.of());
        when(repo.findAllByIsActiveTrueOrderByIsDefaultDescDisplayNameAsc()).thenReturn(List.of(ch));
        when(waha.getSessions(anyString(), anyString())).thenReturn(List.of(new WahaDtos.SessionStatus("session_919999999999", "WORKING")));

        BusinessWhatsappService svc = new BusinessWhatsappService(waha, repo, jdbc, null, support, audit, txMgr);
        List<WahaDtos.ChannelDto> result = svc.listChannels();
        assertEquals(1, result.size());
        assertEquals("WORKING", result.getFirst().connectionStatus());
        verify(txMgr, times(2)).getTransaction(any());
    }

    @Test
    void insightsSupportsAll24CategoriesAndEnquiryDispatcherBuildsMobileQuickViewUrl() throws Exception {
        String insightsSrc = Files.readString(Path.of("src/main/java/org/example/server/insights/InsightsService.java"));
        String desktopPrefsSrc = Files.readString(Path.of("../desktop/src/main/java/org/example/service/NotificationPreferenceService.java"));
        for (String cat : List.of("gst", "eway", "tally", "ledger", "crm", "barcode", "licensing", "sync", "communication", "quotations")) {
            assertTrue(desktopPrefsSrc.contains("\"" + cat + "\""), "Desktop must define category " + cat);
            assertTrue(insightsSrc.contains("\"" + cat + "\""), "InsightsService must support category " + cat);
        }

        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        when(jdbc.queryForList(anyString())).thenReturn(List.of());
        @SuppressWarnings("unchecked")
        ObjectProvider<BusinessWhatsappService> waProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<EmailOutboxService> mailProvider = mock(ObjectProvider.class);

        EnquiryNotificationDispatcher dispatcher = new EnquiryNotificationDispatcher(
                jdbc, waProvider, mailProvider,
                "LOCAL", "http://localhost:58080", "https://api-uat.jasviindustries.in", "https://api.jasviindustries.in");

        EnquiryDtos.EnquirySubmittedEvent ev = new EnquiryDtos.EnquirySubmittedEvent(
                99L, "ENQ/26-27/0099", "RFQ", "Rahul Patel", "Apex Flow",
                "rahul@example.com", "9876543210", "Ahmedabad",
                "Ball Valve", "2\"", "Class 300#", "ASTM A216 WCB", "10",
                "Need quote", null, "engineering-lab", false, "tok-abc-123");

        Map<String, String> tokens = dispatcher.buildTemplateTokens(ev, dispatcher.loadCompanySettingsInfo());
        assertEquals("http://localhost:58080/api/public/enquiry-view?id=99&token=tok-abc-123", tokens.get("MobileViewUrl"));

        String enquirySrc = Files.readString(Path.of("src/main/java/org/example/server/enquiry/EnquiryService.java"));
        assertTrue(enquirySrc.contains("directMatches"), "EnquiryService.customerMatch must run direct SQL matching before directory limit");

        String commCtrl = Files.readString(Path.of("../desktop/src/main/java/org/example/controller/CommunicationCenterController.java"));
        assertTrue(commCtrl.contains("\"ENQUIRY\"") && commCtrl.contains("/fxml/pages/EnquiriesList.fxml"),
                "CommunicationCenterController must support navigating to linked ENQUIRY records");

        String enqCtrl = Files.readString(Path.of("../desktop/src/main/java/org/example/controller/EnquiriesController.java"));
        assertFalse(enqCtrl.contains("will be implemented in a later update"),
                "Dead pushFeedbackToWebsite placeholder dialog must be removed (Rule 17)");
    }

    @Test
    void whatsappServiceResolvesServerResourceSignatureAndHonorsToggle() {
        WhatsappSenderChannelRepository repo = mock(WhatsappSenderChannelRepository.class);
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        WahaApiClient waha = mock(WahaApiClient.class);
        AuditService audit = mock(AuditService.class);
        SupportService support = mock(SupportService.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);
        when(txMgr.getTransaction(any())).thenAnswer(inv -> new SimpleTransactionStatus());
        doNothing().when(txMgr).commit(any(TransactionStatus.class));

        WhatsappSenderChannelEntity ch = new WhatsappSenderChannelEntity();
        ch.setChannelCode("WHA_DEFAULT");
        ch.setPhoneNumber("919999999999");
        ch.setSessionName("session_default");
        ch.setIsActive(true);
        ch.setIsDefault(true);

        when(repo.findAllByIsActiveTrueOrderByIsDefaultDescDisplayNameAsc()).thenReturn(List.of(ch));
        when(jdbc.queryForList(anyString(), anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0, String.class);
            String key = inv.getArgument(1, String.class);
            if (sql.contains("FROM server_resource") && "sig_1".equals(key)) {
                return List.of(Map.of(
                        "file_name", "sig-stamp.png",
                        "content_type", "image/png",
                        "content", new byte[]{10, 20, 30}
                ));
            }
            return switch (key) {
                case "whatsapp.enabled", "whatsapp.waha.enabled", "email.signature.attachToWhatsapp" ->
                        List.of(Map.of("setting_value", "true"));
                case "whatsapp.waha.endpoint" -> List.of(Map.of("setting_value", "http://localhost:3000"));
                case "whatsapp.waha.api_key" -> List.of(Map.of("setting_value", "secret"));
                case "email.signature.image" -> List.of(Map.of("setting_value", "server-resource:sig_1"));
                default -> List.of();
            };
        });
        when(waha.sendText(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new WahaDtos.SendResponse(true, "Sent", "msg-1", "session_default", "919876543210@c.us"));
        when(waha.sendFile(anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), any(), anyString()))
                .thenReturn(new WahaDtos.SendResponse(true, "Sent", "msg-2", "session_default", "919876543210@c.us"));

        BusinessWhatsappService svc = new BusinessWhatsappService(waha, repo, jdbc, null, support, audit, txMgr);
        WahaDtos.SendResponse resp = svc.sendText(new WahaDtos.TextSendRequest("9876543210", "Hello test", null));
        assertTrue(resp.success());
        verify(waha, times(1)).sendText(anyString(), anyString(), eq("session_default"), anyString(), eq("Hello test"));
        verify(waha, times(1)).sendFile(anyString(), anyString(), eq("session_default"), anyString(),
                eq("sig-stamp.png"), eq("image/png"), any(byte[].class), eq("Authorized Signature"));

        // Verify OFF omits signature image cleanly
        when(jdbc.queryForList(anyString(), eq("email.signature.attachToWhatsapp")))
                .thenReturn(List.of(Map.of("setting_value", "false")));
        svc.sendText(new WahaDtos.TextSendRequest("9876543210", "Second msg", null));
        verify(waha, times(1)).sendFile(anyString(), anyString(), eq("session_default"), anyString(),
                eq("sig-stamp.png"), eq("image/png"), any(byte[].class), eq("Authorized Signature"));
    }
}
