package org.example.server.financial;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.server.accounting.GeneralLedgerService;
import org.example.server.audit.AuditService;
import org.example.server.creditdebit.CreditDebitNoteDtos;
import org.example.server.creditdebit.CreditDebitNoteService;
import org.example.server.gst.GstComplianceService;
import org.example.server.insights.CashPositionService;
import org.example.server.operations.BusinessOperationsService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.persistence.entity.*;
import org.example.server.persistence.repository.*;
import org.example.server.reconciliation.BankReconciliationDtos;
import org.example.server.reconciliation.BankReconciliationRuleService;
import org.example.server.reconciliation.BankReconciliationService;
import org.example.server.returns.ReturnService;
import org.example.server.security.AuthenticatedUser;
import org.example.server.support.PaymentIntegrityService;
import org.example.server.sync.SyncService;
import org.example.shared.sync.SyncBatchRequest;
import org.example.shared.sync.SyncItemRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Regression suite for Wave 3 financial, reconciliation, GST, and PostgreSQL 25P02 isolation fixes (#11-#13, #25).
 */
class Wave3FinancialLedgerAndReconTest {

    @AfterEach
    void clearUser() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void creditDebitNoteDtosHonorAdjustInventoryAliasAndRejectMissingParty() throws Exception {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        String cnJson = """
                {
                  "partyName": "Acme Engineering",
                  "originalInvoiceNo": "INV-1",
                  "reasonCode": "RATE_DIFFERENCE",
                  "adjustInventory": false,
                  "lines": [{"itemDescription":"Adj","quantity":1,"unitPrice":100,"gstRate":18}]
                }
                """;
        CreditDebitNoteDtos.CreditNoteDto cn = mapper.readValue(cnJson, CreditDebitNoteDtos.CreditNoteDto.class);
        assertEquals(Boolean.FALSE, cn.stockReturned(), "adjustInventory=false must map to stockReturned=false");

        String dnJson = """
                {
                  "supplierName": "Apex Steel",
                  "originalBillNo": "PUR-1",
                  "adjustInventory": true,
                  "lines": [{"itemDescription":"Return","quantity":2,"unitPrice":50,"gstRate":18}]
                }
                """;
        CreditDebitNoteDtos.DebitNoteDto dn = mapper.readValue(dnJson, CreditDebitNoteDtos.DebitNoteDto.class);
        assertEquals(Boolean.TRUE, dn.stockReturned(), "adjustInventory=true must map to stockReturned=true");

        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        GeneralLedgerService gl = mock(GeneralLedgerService.class);
        AuditService audit = mock(AuditService.class);
        when(jdbc.queryForObject(contains("reference_counter"), eq(Long.class), anyString(), anyString())).thenReturn(1L);
        when(jdbc.queryForObject(contains("FROM sales_header"), eq(Long.class), anyString())).thenReturn(null);
        when(jdbc.queryForObject(contains("FROM purchase_header"), eq(Long.class), anyString())).thenReturn(null);
        when(jdbc.queryForObject(contains("FROM party_master WHERE UPPER"), eq(Long.class), anyString())).thenReturn(null);

        CreditDebitNoteService svc = new CreditDebitNoteService(jdbc, gl, audit);
        CreditDebitNoteDtos.CreditNoteDto noPartyCn = new CreditDebitNoteDtos.CreditNoteDto(
                null, null, null, null, null, null, null, "RATE_DIFFERENCE",
                null, null, null, null, null, null, false, "POSTED", null, null, "admin", null, 0L,
                List.of(new CreditDebitNoteDtos.NoteLineDto(null, null, null, "Line", null,
                        BigDecimal.ONE, BigDecimal.TEN, BigDecimal.ZERO, null, null, null, null, null))
        );
        assertThrows(IllegalArgumentException.class, () -> svc.createCreditNote(noPartyCn, "admin"),
                "Credit Note without any matching customer must fail instead of falling back to LIMIT 1");

        String src = Files.readString(Path.of("src/main/java/org/example/server/creditdebit/CreditDebitNoteService.java"));
        assertFalse(src.contains("last_updated_at"), "inventory_cost_state must use updated_at, never last_updated_at");
        assertFalse(src.contains("ORDER BY id ASC LIMIT 1"), "Silent ORDER BY id ASC LIMIT 1 party fallback must be removed");
    }

    @Test
    @SuppressWarnings("unchecked")
    void creditNoteResolvesPartyGstinBeforeTaxSplitAndUsesUpdatedAtColumn() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        GeneralLedgerService gl = mock(GeneralLedgerService.class);
        AuditService audit = mock(AuditService.class);

        when(jdbc.queryForObject(contains("reference_counter"), eq(Long.class), anyString(), anyString())).thenReturn(5L);
        when(jdbc.queryForObject(eq("SELECT id FROM party_master WHERE UPPER(name) = UPPER(?) LIMIT 1"), eq(Long.class), eq("Maharashtra Motors")))
                .thenReturn(42L);
        when(jdbc.queryForObject(eq("SELECT gstin FROM party_master WHERE id = ?"), eq(String.class), eq(42L)))
                .thenReturn("27ABCDE1234F1Z5");
        when(jdbc.queryForObject(contains("application_setting"), eq(String.class)))
                .thenReturn("24ZZZZZ9999Z1Z1");
        when(jdbc.queryForObject(contains("INSERT INTO credit_note_header"), eq(Long.class), any(Object[].class)))
                .thenReturn(101L);
        when(jdbc.query(contains("FROM credit_note_header WHERE id = ?"), any(BiFunction.class), eq(101L)))
                .thenReturn(List.of());
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        CreditDebitNoteService svc = new CreditDebitNoteService(jdbc, gl, audit);
        CreditDebitNoteDtos.CreditNoteDto req = new CreditDebitNoteDtos.CreditNoteDto(
                null, null, null, null, null, "Maharashtra Motors", null, "SALES_RETURN",
                null, null, null, null, null, null, true, "POSTED", null, null, "admin", null, 0L,
                List.of(new CreditDebitNoteDtos.NoteLineDto(null, 9L, "ITM-9", "Bearing", "8482",
                        BigDecimal.ONE, new BigDecimal("100.00"), new BigDecimal("18"),
                        null, null, null, null, null))
        );

        svc.createCreditNote(req, "admin");

        // Inter-state GSTIN 27... vs home 24... resolved from party_master before tax calculation -> IGST=18.00, CGST=0, SGST=0
        verify(jdbc).queryForObject(contains("INSERT INTO credit_note_header"), eq(Long.class),
                any(), any(), any(), eq(42L), eq("Maharashtra Motors"), eq("27ABCDE1234F1Z5"),
                eq("SALES_RETURN"),
                eq(new BigDecimal("100.00")), eq(BigDecimal.ZERO), eq(BigDecimal.ZERO), eq(new BigDecimal("18.00")),
                any(), any(), eq(Boolean.TRUE), any(), any(), any());
        verify(jdbc).update(contains("UPDATE inventory_cost_state SET quantity = COALESCE(quantity, 0) + ?, updated_at = NOW()"),
                eq(BigDecimal.ONE), eq("ITM-9"));
    }

    @Test
    void bankReconciliationPersistsTdsSkipsManualDuplicateFinanceAndReversesBoth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        new AuthenticatedUser(1, "admin", "ADMIN"),
                        "n/a",
                        List.of(new SimpleGrantedAuthority("BANK_EXPENSE.RECONCILE"))));

        BankStatementImportRepository imports = mock(BankStatementImportRepository.class);
        BankStatementTransactionRepository txs = mock(BankStatementTransactionRepository.class);
        BankReconciliationAllocationRepository allocations = mock(BankReconciliationAllocationRepository.class);
        BankReconciliationAuditRepository audits = mock(BankReconciliationAuditRepository.class);
        PaymentRecordRepository payments = mock(PaymentRecordRepository.class);
        SalesHeaderRepository sales = mock(SalesHeaderRepository.class);
        PurchaseHeaderRepository purchases = mock(PurchaseHeaderRepository.class);
        PurchaseReconRepository purchaseRecons = mock(PurchaseReconRepository.class);
        FinanceRegisterRepository finance = mock(FinanceRegisterRepository.class);
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        ReturnService returnService = mock(ReturnService.class);
        AuditService audit = mock(AuditService.class);
        BusinessOperationsService operations = mock(BusinessOperationsService.class);
        BankReconciliationRuleService ruleService = mock(BankReconciliationRuleService.class);

        when(operations.nextBankEntryVoucher()).thenReturn("BNK-99");
        when(operations.nextPaymentReference()).thenReturn("PAY-99");
        when(jdbc.queryForObject(contains("bank_reconciliation.roundingTolerance"), eq(Double.class))).thenReturn(1.0);
        when(finance.save(any())).thenAnswer(inv -> {
            FinanceRegisterEntity e = inv.getArgument(0);
            if (e.getId() == null) e.setId(500);
            return e;
        });
        when(payments.save(any())).thenAnswer(inv -> {
            PaymentRecordEntity p = inv.getArgument(0);
            try {
                var f = PaymentRecordEntity.class.getDeclaredField("id");
                f.setAccessible(true);
                if (f.get(p) == null) f.set(p, 700);
            } catch (Exception ignored) {}
            return p;
        });
        AtomicReference<BankReconciliationAllocationEntity> savedAlloc = new AtomicReference<>();
        when(allocations.save(any())).thenAnswer(inv -> {
            BankReconciliationAllocationEntity a = inv.getArgument(0);
            savedAlloc.set(a);
            return a;
        });

        BankStatementImportEntity batch = new BankStatementImportEntity();
        batch.setId(1L);
        batch.setBankName("HDFC");
        batch.setBankAccount("1234");

        // Case 1: Match SALE with 10% TDS deducted (1180 invoice = 1000 taxable + 180 GST; bank received 1080 => diff 100 = 10% on taxable)
        BankStatementTransactionEntity creditTx = new BankStatementTransactionEntity();
        try {
            var f = BankStatementTransactionEntity.class.getDeclaredField("id");
            f.setAccessible(true);
            f.set(creditTx, 10L);
        } catch (Exception ignored) {}
        creditTx.setImportBatch(batch);
        creditTx.setStatus("UNMATCHED");
        creditTx.setCreditAmount(1080.0);
        creditTx.setTransactionDate("2026-11-20");
        creditTx.setOriginalDescription("NEFT ACME");
        creditTx.setOriginalReference("UTR1");

        PartyEntity cust = new PartyEntity();
        cust.setId(9);
        cust.setName("Acme");
        SalesHeaderEntity sale = new SalesHeaderEntity();
        sale.setId(55);
        sale.setInvoiceNo("INV-55");
        sale.setDocumentStatus("POSTED");
        sale.setSubtotal(1000.0);
        sale.setTotalAmount(1180.0);
        sale.setPaidAmount(0.0);
        sale.setCustomer(cust);

        when(txs.findByIdForUpdate(10L)).thenReturn(Optional.of(creditTx));
        when(txs.findByImportBatchIdOrderByTransactionTimestampAscIdAsc(1L)).thenReturn(List.of(creditTx));
        when(imports.findById(1L)).thenReturn(Optional.of(batch));
        when(imports.findByIdForUpdate(1L)).thenReturn(Optional.of(batch));
        when(sales.findByIdForUpdate(55)).thenReturn(Optional.of(sale));

        BankReconciliationService recon = new BankReconciliationService(
                imports, txs, allocations, audits, payments, sales, purchases, purchaseRecons, finance, jdbc, returnService, audit, operations, ruleService);

        recon.match(10L, new BankReconciliationDtos.MatchRequest("admin", List.of(new BankReconciliationDtos.AllocationRequest("SALE", 55, 1080.0))));
        assertNotNull(savedAlloc.get());
        assertEquals(100.0, savedAlloc.get().getTdsAmount(), 0.01, "Allocation must persist deducted TDS amount");
        assertEquals(1180.0, sale.getPaidAmount(), 0.01);

        // Reverse that match and verify TDS + bank amount are both subtracted back to 0.0
        when(allocations.findByStatementTransactionIdAndReversedAtIsNull(10L)).thenReturn(List.of(savedAlloc.get()));
        recon.reverse(10L, "admin");
        assertEquals(0.0, sale.getPaidAmount(), 0.01, "Reversal must subtract allocatedAmount + roundOff + tdsAmount");

        // Case 2: MANUAL_PAYMENT match must NOT create a duplicate FinanceRegisterEntity, and reverse must set reconciled=0
        BankStatementTransactionEntity manualTx = new BankStatementTransactionEntity();
        try {
            var f = BankStatementTransactionEntity.class.getDeclaredField("id");
            f.setAccessible(true);
            f.set(manualTx, 20L);
        } catch (Exception ignored) {}
        manualTx.setImportBatch(batch);
        manualTx.setStatus("UNMATCHED");
        manualTx.setCreditAmount(2500.0);
        manualTx.setTransactionDate("2026-11-21");
        manualTx.setOriginalDescription("NEFT MANUAL");

        FinanceRegisterEntity manualRow = new FinanceRegisterEntity();
        manualRow.setId(888);
        manualRow.setVoucherNo("DEP-888");
        manualRow.setVoucherType("BANK DEPOSIT");
        manualRow.setAmount(2500.0);
        manualRow.setReconciled(0);

        reset(finance);
        when(finance.findById(888)).thenReturn(Optional.of(manualRow));
        when(txs.findByIdForUpdate(20L)).thenReturn(Optional.of(manualTx));
        when(txs.findByImportBatchIdOrderByTransactionTimestampAscIdAsc(1L)).thenReturn(List.of(manualTx));

        var manualRes = recon.match(20L, new BankReconciliationDtos.MatchRequest("admin",
                List.of(new BankReconciliationDtos.AllocationRequest("MANUAL_PAYMENT", 888, 2500.0))));
        assertNull(manualRes.financeEntryId(), "Matching MANUAL_PAYMENT must reuse existing finance row instead of creating duplicate");
        assertEquals(1, manualRow.getReconciled());

        when(allocations.findByStatementTransactionIdAndReversedAtIsNull(20L)).thenReturn(List.of(savedAlloc.get()));
        recon.reverse(20L, "admin");
        assertEquals(0, manualRow.getReconciled(), "Reversing MANUAL_PAYMENT match must reset reconciled flag back to 0");
    }

    @Test
    void cashPositionAndPaymentIntegrityAccountForManualPaymentAndTds() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        when(jdbc.queryForObject(anyString(), eq(Double.class))).thenReturn(0.0);
        CashPositionService cash = new CashPositionService(jdbc);
        cash.cashPosition();
        verify(jdbc, times(2)).queryForObject(contains("MANUAL_PAYMENT"), eq(Double.class));

        AuditService audit = mock(AuditService.class);
        PaymentIntegrityService paymentIntegrity = new PaymentIntegrityService(jdbc, audit, mock(BusinessOperationsService.class));
        assertDoesNotThrow(() -> {
            String src = Files.readString(Path.of("src/main/java/org/example/server/support/PaymentIntegrityService.java"));
            assertTrue(src.contains("COALESCE(a.tds_amount,0)"), "effectivePaid must count reconciled TDS amounts");
        });
        assertNotNull(paymentIntegrity);
    }

    @Test
    void syncServiceAndGstAccuracyAndDraftExclusionWorkCorrectly() throws Exception {
        // 1. SyncService continues batch & writes audit when individual item fails
        OfflineSyncOutboxRepository outbox = mock(OfflineSyncOutboxRepository.class);
        OfflineSyncAuditRepository auditRepo = mock(OfflineSyncAuditRepository.class);
        when(outbox.findBySyncUuid("bad")).thenReturn(Optional.empty());
        when(outbox.save(argThat(e -> e != null && "bad".equals(e.getSyncUuid())))).thenThrow(new RuntimeException("DB error"));
        when(outbox.findBySyncUuid("good")).thenReturn(Optional.empty());
        when(outbox.save(argThat(e -> e != null && "good".equals(e.getSyncUuid())))).thenAnswer(inv -> inv.getArgument(0));
        when(auditRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SyncService sync = new SyncService(outbox, auditRepo);
        var batchResult = sync.processIncomingBatch(new SyncBatchRequest("B1", "WS1", "2026-11-20T10:02:00", List.of(
                new SyncItemRecord("bad", "SALE", "CREATE", "INV-1", "{}", "WS1", "2026-11-20T10:00:00"),
                new SyncItemRecord("good", "SALE", "CREATE", "INV-2", "{}", "WS1", "2026-11-20T10:01:00")
        )));
        assertEquals(1, batchResult.successCount());
        assertEquals(1, batchResult.failureCount());
        assertEquals("PARTIAL", batchResult.status());
        verify(auditRepo, times(1)).save(any());

        // 2. GstComplianceService excludes DRAFT / PENDING and conserves odd-paise CGST/SGST splits
        Gstr2bReconciliationRepository g2b = mock(Gstr2bReconciliationRepository.class);
        PurchaseHeaderRepository purRepo = mock(PurchaseHeaderRepository.class);
        SalesHeaderRepository saleRepo = mock(SalesHeaderRepository.class);
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);

        SalesHeaderEntity postedOdd = new SalesHeaderEntity();
        postedOdd.setDocumentStatus("POSTED");
        postedOdd.setApprovalStatus("APPROVED");
        postedOdd.setInvoiceDate("2026-11-15");
        postedOdd.setGstType("INTRA_STATE");
        postedOdd.setSubtotal(100.0);
        postedOdd.setGstAmount(0.05);
        postedOdd.setTotalAmount(100.05);

        SalesHeaderEntity draftExcluded = new SalesHeaderEntity();
        draftExcluded.setDocumentStatus("DRAFT");
        draftExcluded.setApprovalStatus("APPROVED");
        draftExcluded.setInvoiceDate("2026-11-15");
        draftExcluded.setSubtotal(5000.0);
        draftExcluded.setGstAmount(900.0);
        draftExcluded.setTotalAmount(5900.0);

        SalesHeaderEntity pendingExcluded = new SalesHeaderEntity();
        pendingExcluded.setDocumentStatus("POSTED");
        pendingExcluded.setApprovalStatus("PENDING");
        pendingExcluded.setInvoiceDate("2026-11-15");
        pendingExcluded.setSubtotal(4000.0);
        pendingExcluded.setGstAmount(720.0);
        pendingExcluded.setTotalAmount(4720.0);

        when(saleRepo.findAllByOrderByInvoiceDateDescIdDesc()).thenReturn(List.of(postedOdd, draftExcluded, pendingExcluded));
        when(g2b.findByReturnPeriodAndMatchStatus(anyString(), anyString())).thenReturn(List.of());
        when(jdbc.queryForList(anyString())).thenReturn(List.of());
        when(purRepo.findAll()).thenReturn(List.of());

        GstComplianceService gst = new GstComplianceService(g2b, purRepo, saleRepo, jdbc);
        var gstr3b = gst.calculateGstr3b("2026-11");
        assertEquals(0, new BigDecimal("100.0").compareTo(gstr3b.outwardTaxable()), "DRAFT/PENDING invoices must be excluded from GSTR-3B");
        assertEquals(0, new BigDecimal("0.05").compareTo(gstr3b.outwardCgst().add(gstr3b.outwardSgst())),
                "CGST + SGST must sum exactly to original GST tax without 4-decimal rounding drift");

        // 3. DRAFT & PENDING exclusion present in Aging, FinancialStatements, and GSTR-1 SQL
        String agingSrc = Files.readString(Path.of("src/main/java/org/example/server/aging/AgingAnalysisService.java"));
        String fsSrc = Files.readString(Path.of("src/main/java/org/example/server/financialstatements/FinancialStatementsService.java"));
        String gstr1Src = Files.readString(Path.of("src/main/java/org/example/server/gst/Gstr1Service.java"));
        assertTrue(agingSrc.contains("'DRAFT'") && agingSrc.contains("approval_status"), "Aging must exclude DRAFT & PENDING");
        assertTrue(fsSrc.contains("'DRAFT'") && fsSrc.contains("approval_status"), "FinancialStatements must exclude DRAFT & PENDING");
        assertTrue(gstr1Src.contains("'DRAFT'") && gstr1Src.contains("approval_status"), "GSTR-1 must exclude DRAFT & PENDING");
    }

    @Test
    @SuppressWarnings("unchecked")
    void glHealthAuditDetectsCoaDriftUsesLiveInventoryPeriodicInfoAndHealsWithoutCrashing() throws Exception {
        ChartOfAccountsRepository coaRepo = mock(ChartOfAccountsRepository.class);
        JournalEntryRepository jeRepo = mock(JournalEntryRepository.class);
        JournalLineRepository jlRepo = mock(JournalLineRepository.class);
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);

        ChartOfAccountsEntity cash = new ChartOfAccountsEntity();
        cash.setId(1L);
        cash.setAccountCode("1010");
        cash.setAccountName("Cash on Hand");
        cash.setAccountType("ASSET");
        cash.setOpeningBalance(BigDecimal.ZERO);
        cash.setCurrentBalance(new BigDecimal("1500.00")); // drifted from 1000.00 posted movement

        ChartOfAccountsEntity capital = new ChartOfAccountsEntity();
        capital.setId(2L);
        capital.setAccountCode("3010");
        capital.setAccountName("Owner Capital");
        capital.setAccountType("EQUITY");
        capital.setOpeningBalance(BigDecimal.ZERO);
        capital.setCurrentBalance(new BigDecimal("1000.00"));

        ChartOfAccountsEntity purExp = new ChartOfAccountsEntity();
        purExp.setId(3L);
        purExp.setAccountCode("5020");
        purExp.setAccountName("Raw Material Purchases");
        purExp.setAccountType("EXPENSE");
        purExp.setOpeningBalance(BigDecimal.ZERO);
        purExp.setCurrentBalance(new BigDecimal("500.00"));

        ChartOfAccountsEntity ap = new ChartOfAccountsEntity();
        ap.setId(4L);
        ap.setAccountCode("2010");
        ap.setAccountName("Sundry Creditors");
        ap.setAccountType("LIABILITY");
        ap.setOpeningBalance(BigDecimal.ZERO);
        ap.setCurrentBalance(new BigDecimal("500.00"));

        when(coaRepo.findAllByOrderByAccountCodeAsc()).thenReturn(List.of(cash, capital, purExp, ap));
        when(coaRepo.findByAccountCode("5020")).thenReturn(Optional.of(purExp));
        when(coaRepo.findByAccountCode("2010")).thenReturn(Optional.of(ap));
        when(coaRepo.findByAccountCode("1060")).thenReturn(Optional.empty());
        when(coaRepo.findByAccountCode(anyString())).thenAnswer(inv -> {
            String code = inv.getArgument(0);
            if ("5020".equals(code)) return Optional.of(purExp);
            if ("2010".equals(code)) return Optional.of(ap);
            if ("1010".equals(code)) return Optional.of(cash);
            if ("3010".equals(code)) return Optional.of(capital);
            return Optional.empty();
        });

        when(jdbc.queryForObject(anyString(), eq(BigDecimal.class))).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("purchase_header")) return new BigDecimal("500.00");
            if (sql.contains("inventory_cost_state")) return new BigDecimal("500.00");
            return BigDecimal.ZERO;
        });
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(0);
        when(jdbc.queryForList(contains("FROM journal_line"))).thenReturn(List.of(
                Map.of("account_id", 1L, "dr", new BigDecimal("1000.00"), "cr", BigDecimal.ZERO),
                Map.of("account_id", 2L, "dr", BigDecimal.ZERO, "cr", new BigDecimal("1000.00")),
                Map.of("account_id", 3L, "dr", new BigDecimal("500.00"), "cr", BigDecimal.ZERO),
                Map.of("account_id", 4L, "dr", BigDecimal.ZERO, "cr", new BigDecimal("500.00"))
        ));
        when(jdbc.queryForList(argThat(sql -> sql != null && !sql.contains("FROM journal_line")))).thenReturn(List.of());
        when(jdbc.query(anyString(), any(BiFunction.class))).thenReturn(List.of());

        GeneralLedgerService glSvc = new GeneralLedgerService(coaRepo, jeRepo, jlRepo, jdbc);
        var health = glSvc.getReconciliationHealth();

        // Inventory Valuation uses Periodic INFO (not false VARIANCE); COA Ledger Cache detects 500.00 drift!
        assertTrue(health.controls().stream().anyMatch(c -> "Inventory Valuation".equals(c.area()) && "INFO".equals(c.status())));
        assertTrue(health.controls().stream().anyMatch(c -> "COA Ledger Cache".equals(c.area()) && "VARIANCE".equals(c.status())
                && c.variance().compareTo(new BigDecimal("500.00")) == 0));

        var repaired = glSvc.reconcileMissingGlEntries("admin");
        assertEquals(1, repaired.repairedCount());
        assertEquals(0, cash.getCurrentBalance().compareTo(new BigDecimal("1000.00")), "COA cache must heal back to 1000.00");

        // Ensure silent swallows are gone on auto-post helpers
        String glSrc = Files.readString(Path.of("src/main/java/org/example/server/accounting/GeneralLedgerService.java"));
        assertTrue(glSrc.contains("throw new IllegalStateException(\"Failed to auto-post sales journal"));
        assertTrue(glSrc.contains("PAYMENT_RECEIPT") && glSrc.contains("CREDIT_NOTE") && glSrc.contains("JOURNAL_DRAFT"));
        assertFalse(glSrc.contains("opening_stock, 0) * COALESCE(NULLIF(purchase_price"), "Inventory control check must use live inventory_cost_state");

        String reportingSrc = Files.readString(Path.of("src/main/java/org/example/server/reporting/ReportingService.java"));
        assertTrue(reportingSrc.contains("ZERO COST RISK") && reportingSrc.contains("\"uncosted\""));

        // Non-cash invoice offsets must be excluded from MISSING GL scan, auto-post repair, and gross cash receipts/refunds
        assertTrue(glSrc.contains("NOT IN ('CREDIT NOTE', 'DEBIT NOTE')") && glSrc.contains("<> 'INVOICE_OFFSET'"));
        String cashSrc = Files.readString(Path.of("src/main/java/org/example/server/insights/CashPositionService.java"));
        assertTrue(cashSrc.contains("NOT IN ('CREDIT NOTE','DEBIT NOTE')") && cashSrc.contains("<>'INVOICE_OFFSET'"));

        // Invoice additional charges & 102x bank sub-account routing + Canonical/Operational statement parity
        String opsSrc = Files.readString(Path.of("src/main/java/org/example/server/operations/BusinessOperationsService.java"));
        assertTrue(opsSrc.contains("taxableWithAdditionalCharges("));
        assertTrue(glSrc.contains("includeAdditionalCharges("));
        assertTrue(glSrc.contains("String bankAccountName, String user") && glSrc.contains("resolveBankGlAccount(bankAccountName)"));
        String fsSrc = Files.readString(Path.of("src/main/java/org/example/server/financialstatements/FinancialStatementsService.java"));
        assertTrue(fsSrc.contains("queryCoaCashBankSum(") && fsSrc.contains("isCoreOperationalCurrentAsset("));
    }
}
