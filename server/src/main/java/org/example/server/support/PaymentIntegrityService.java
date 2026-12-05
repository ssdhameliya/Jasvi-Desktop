package org.example.server.support;

import org.example.server.persistence.JpaNativeRepository;
import org.example.server.audit.AuditService;
import org.example.server.operations.BusinessOperationsService;
import org.example.server.security.CurrentUser;
import org.example.server.util.BusinessClock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.example.server.accounting.GeneralLedgerService;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

@Service
public class PaymentIntegrityService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private final JpaNativeRepository jdbc;
    private final AuditService audit;
    private final BusinessOperationsService operations;
    private final ObjectProvider<GeneralLedgerService> glProvider;

    public PaymentIntegrityService(JpaNativeRepository jdbc, AuditService audit) {
        this(jdbc, audit, null, null);
    }

    public PaymentIntegrityService(JpaNativeRepository jdbc, AuditService audit, BusinessOperationsService operations) {
        this(jdbc, audit, operations, null);
    }

    @Autowired
    public PaymentIntegrityService(JpaNativeRepository jdbc, AuditService audit, BusinessOperationsService operations, ObjectProvider<GeneralLedgerService> glProvider) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.operations = operations;
        this.glProvider = glProvider;
    }

    @Transactional
    public int record(SupportDtos.PaymentRequest request) {
        if (request == null) throw new IllegalArgumentException("Payment details are required");
        DocumentType type = DocumentType.parse(request.documentType());
        CurrentUser.requirePermission(type == DocumentType.PURCHASE ? "PURCHASE.EDIT" : "SALES.EDIT", "Record payment");
        if (request.documentId() <= 0) throw new IllegalArgumentException("A valid document is required");
        BigDecimal amount = money(request.amount());
        if (amount.compareTo(ZERO) <= 0) throw new IllegalArgumentException("Payment amount must be greater than zero");
        LocalDate date = date(request.date());
        String mode = required(request.mode(), "Payment mode");
        String paymentType = clean(request.paymentType());
        if (paymentType == null) paymentType = "PARTIAL";
        paymentType = paymentType.toUpperCase(Locale.ROOT);
        if ("BANK_RECONCILIATION".equals(paymentType))
            throw new IllegalArgumentException("BANK_RECONCILIATION payment type is reserved for the Bank Reconciliation subsystem");

        List<Target> rows = jdbc.query("SELECT total_amount,COALESCE(paid_amount,0),COALESCE(document_status,'') " +
                        "FROM " + type.table + " WHERE id=? FOR UPDATE",
                (row, index) -> new Target(decimal(row.getObject(1)), decimal(row.getObject(2)), row.getString(3)),
                request.documentId());
        if (rows.isEmpty()) throw new IllegalArgumentException(type.label + " document was not found");
        Target target = rows.getFirst();
        if (inactive(target.status))
            throw new IllegalStateException("Payments cannot be recorded against a deleted or cancelled document");
        if (approvalLocked(target.status))
            throw new IllegalStateException("Admin approval is required before payments can be recorded against this document.");
        if (type == DocumentType.PURCHASE && purchaseLifecycleLocked(target.status))
            throw new IllegalStateException("Draft or returned purchases cannot receive ordinary payments. Post the draft or resolve the Purchase Return first.");
        BigDecimal authoritativePaid = effectivePaid(type, request.documentId(), null);
        BigDecimal outstanding = target.total.subtract(authoritativePaid).setScale(2, RoundingMode.HALF_UP);
        if (outstanding.compareTo(ZERO) <= 0) throw new IllegalStateException("This document is already fully paid");
        if (amount.compareTo(outstanding) > 0)
            throw new IllegalArgumentException("Payment exceeds the outstanding balance of " + outstanding.toPlainString());

        String paymentReference = operations != null
                ? operations.nextPaymentReference()
                : "PRF/" + date.format(DateTimeFormatter.ofPattern("dd-MM-uuuu")) + "/" + String.format(Locale.ROOT, "%04d", nextFallbackSequence());
        Integer paymentId = jdbc.queryForObject("INSERT INTO payment_record(document_type,document_id,payment_date,amount,payment_mode,reference_no,payment_reference," +
                        "notes,received_from,payment_type,attachment_path,created_by) VALUES(?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id", Integer.class,
                type.name(), request.documentId(), date, amount, mode, clean(request.reference()), paymentReference, clean(request.notes()),
                clean(request.receivedFrom()), paymentType, null, CurrentUser.require().username());
        BigDecimal paid = authoritativePaid.add(amount).setScale(2, RoundingMode.HALF_UP);
        boolean isChequePdc = (mode != null && (mode.equalsIgnoreCase("Cheque") || mode.equalsIgnoreCase("PDC")))
                || "PDC".equalsIgnoreCase(paymentType)
                || "CLEARING_PENDING".equalsIgnoreCase(paymentType);
        String status = isChequePdc ? "CLEARING_PENDING" : (paid.compareTo(target.total) >= 0 ? "PAID" : "PARTIAL");
        if (jdbc.update("UPDATE " + type.table + " SET paid_amount=?,payment_status=?,updated_at=?,row_version=row_version+1 WHERE id=?",
                paid, status, BusinessClock.nowUtcText(), request.documentId()) != 1) throw new IllegalStateException("Payment target changed while saving");
        if (paymentId == null || paymentId <= 0) throw new IllegalStateException("Payment id was not returned after saving");
        org.example.server.insights.InsightsService.invalidateDashboardCache();
        audit.logChanges(type.name(), request.documentId(), "PAYMENT_RECORDED",
                "Payment " + paymentReference + " (#" + paymentId + ") • " + mode + " • " + amount.toPlainString(),
                List.of(new AuditService.Change("Payment Status", paymentStatus(authoritativePaid, target.total), status),
                        new AuditService.Change("Payment Amount", "0.00", amount.toPlainString()),
                        new AuditService.Change("Payment Mode", null, mode),
                        new AuditService.Change("Payment Reference", null, paymentReference),
                        new AuditService.Change("Bank / Reference No.", null, clean(request.reference()))));

        if (glProvider != null && glProvider.getIfAvailable() != null) {
            try {
                String user = CurrentUser.isSet() ? CurrentUser.require().username() : "SYSTEM";
                Long glId = null;
                if (type == DocumentType.SALE) {
                    Map<String, Object> saleInfo = jdbc.queryForMap(
                            "SELECT customer_id, invoice_no, COALESCE(customer_name_snapshot, '') as cname FROM sales_header WHERE id = ?",
                            request.documentId()
                    );
                    Integer custId = saleInfo.get("customer_id") != null ? ((Number) saleInfo.get("customer_id")).intValue() : null;
                    String invNo = String.valueOf(saleInfo.get("invoice_no"));
                    String cName = String.valueOf(saleInfo.get("cname"));
                    glId = glProvider.getIfAvailable().postPaymentReceipt(Long.valueOf(paymentId), paymentReference, date, amount, mode, custId, cName, invNo, user);
                } else if (type == DocumentType.PURCHASE) {
                    Map<String, Object> purInfo = jdbc.queryForMap(
                            "SELECT supplier_id, invoice_no, COALESCE(supplier_name_snapshot, '') as sname FROM purchase_header WHERE id = ?",
                            request.documentId()
                    );
                    Integer supId = purInfo.get("supplier_id") != null ? ((Number) purInfo.get("supplier_id")).intValue() : null;
                    String billNo = String.valueOf(purInfo.get("invoice_no"));
                    String sName = String.valueOf(purInfo.get("sname"));
                    glId = glProvider.getIfAvailable().postPurchasePayment(Long.valueOf(paymentId), paymentReference, date, amount, mode, supId, sName, billNo, user);
                }
                if (glId != null) {
                    jdbc.update("UPDATE payment_record SET gl_entry_id = ? WHERE id = ?", glId, paymentId);
                }
            } catch (IllegalStateException locked) {
                throw locked;
            } catch (RuntimeException ex) {
                throw new IllegalStateException("Payment " + paymentReference + " could not be posted to General Ledger: " + ex.getMessage(), ex);
            }
        }

        return paymentId;
    }

    private int nextFallbackSequence() {
        try {
            Integer maxId = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) + 1 FROM payment_record", Integer.class);
            return maxId == null || maxId <= 0 ? 1 : maxId;
        } catch (Exception ignored) {
            return 1;
        }
    }

    @Transactional
    public void update(int paymentId, SupportDtos.PaymentUpdateRequest request) {
        if (paymentId <= 0) throw new IllegalArgumentException("A valid payment is required");
        if (request == null) throw new IllegalArgumentException("Payment details are required");

        List<ExistingPayment> payments = jdbc.query(
                "SELECT document_type,document_id,amount,COALESCE(payment_type,'PARTIAL'),COALESCE(row_version,0) " +
                        "FROM payment_record WHERE id=? FOR UPDATE",
                (row, index) -> new ExistingPayment(
                        DocumentType.parse(row.getString(1)),
                        row.getInt(2),
                        decimal(row.getObject(3)),
                        clean(row.getString(4)), row.getLong(5)),
                paymentId);
        if (payments.isEmpty()) throw new IllegalArgumentException("Payment record was not found");
        ExistingPayment existing = payments.getFirst();
        if (request.expectedRowVersion() < 0 || request.expectedRowVersion() != existing.rowVersion)
            throw new org.example.server.web.ConcurrentEditException("Payment");
        CurrentUser.requirePermission(existing.type == DocumentType.PURCHASE ? "PURCHASE.EDIT" : "SALES.EDIT", "Edit payment");
        if ("BANK_RECONCILIATION".equalsIgnoreCase(existing.paymentType))
            throw new IllegalStateException("Bank-reconciled payments must be changed through the Bank Statement reversal/reconciliation workflow");

        BigDecimal newAmount = money(request.amount());
        if (newAmount.compareTo(ZERO) <= 0) throw new IllegalArgumentException("Payment amount must be greater than zero");
        LocalDate paymentDate = date(request.date());
        String paymentMode = required(request.mode(), "Payment mode");

        List<Target> targetRows = jdbc.query(
                "SELECT total_amount,COALESCE(paid_amount,0),COALESCE(document_status,'') FROM " +
                        existing.type.table + " WHERE id=? FOR UPDATE",
                (row, index) -> new Target(decimal(row.getObject(1)), decimal(row.getObject(2)), row.getString(3)),
                existing.documentId);
        if (targetRows.isEmpty()) throw new IllegalArgumentException(existing.type.label + " document was not found");
        Target target = targetRows.getFirst();
        if (inactive(target.status))
            throw new IllegalStateException("Payments cannot be edited against a deleted or cancelled document");
        if (approvalLocked(target.status))
            throw new IllegalStateException("Payments cannot be edited while the source document is pending Admin approval or rejected.");
        if (existing.type == DocumentType.PURCHASE && purchaseLifecycleLocked(target.status))
            throw new IllegalStateException("Payments cannot be edited while the Purchase is Draft or has an active Purchase Return.");

        BigDecimal oldAuthoritativePaid = effectivePaid(existing.type, existing.documentId, null);
        BigDecimal otherPaid = effectivePaid(existing.type, existing.documentId, paymentId);
        BigDecimal recalculatedPaid = otherPaid.add(newAmount).setScale(2, RoundingMode.HALF_UP);
        if (recalculatedPaid.compareTo(target.total) > 0) {
            BigDecimal maximum = target.total.subtract(otherPaid).max(ZERO).setScale(2, RoundingMode.HALF_UP);
            throw new IllegalArgumentException("Edited payment exceeds the remaining allowable amount of " + maximum.toPlainString());
        }

        if (glProvider != null && glProvider.getIfAvailable() != null) {
            GeneralLedgerService gl = glProvider.getIfAvailable();
            gl.ensurePeriodOpen(paymentDate);
            String user = CurrentUser.isSet() ? CurrentUser.require().username() : "SYSTEM";
            String payRef = clean(request.reference());
            try {
                Map<String, Object> pMeta = jdbc.queryForMap("SELECT payment_reference, payment_date FROM payment_record WHERE id = ?", paymentId);
                LocalDate oldDate = pMeta.get("payment_date") != null ? date(String.valueOf(pMeta.get("payment_date"))) : null;
                if (oldDate != null) gl.ensurePeriodOpen(oldDate);
                if (pMeta.get("payment_reference") != null && !String.valueOf(pMeta.get("payment_reference")).isBlank()) {
                    payRef = String.valueOf(pMeta.get("payment_reference"));
                }
            } catch (IllegalStateException locked) {
                throw locked;
            } catch (Exception ignored) {}
            if (payRef == null) payRef = "PAY-" + paymentId;

            Long newGlId = null;
            if (existing.type == DocumentType.SALE) {
                Map<String, Object> saleInfo = jdbc.queryForMap(
                        "SELECT customer_id, invoice_no, COALESCE(customer_name_snapshot, '') as cname FROM sales_header WHERE id = ?",
                        existing.documentId);
                Integer custId = saleInfo.get("customer_id") != null ? ((Number) saleInfo.get("customer_id")).intValue() : null;
                newGlId = gl.postPaymentReceipt(Long.valueOf(paymentId), payRef, paymentDate, newAmount, paymentMode,
                        custId, String.valueOf(saleInfo.get("cname")), String.valueOf(saleInfo.get("invoice_no")), user);
            } else {
                Map<String, Object> purInfo = jdbc.queryForMap(
                        "SELECT supplier_id, invoice_no, COALESCE(supplier_name_snapshot, '') as sname FROM purchase_header WHERE id = ?",
                        existing.documentId);
                Integer supId = purInfo.get("supplier_id") != null ? ((Number) purInfo.get("supplier_id")).intValue() : null;
                newGlId = gl.postPurchasePayment(Long.valueOf(paymentId), payRef, paymentDate, newAmount, paymentMode,
                        supId, String.valueOf(purInfo.get("sname")), String.valueOf(purInfo.get("invoice_no")), user);
            }
            if (newGlId != null) {
                jdbc.update("UPDATE payment_record SET gl_entry_id = ? WHERE id = ?", newGlId, paymentId);
            }
        }

        int updated = jdbc.update(
                "UPDATE payment_record SET payment_date=?,amount=?,payment_mode=?,reference_no=?,notes=?,received_from=?,row_version=row_version+1 WHERE id=? AND row_version=?",
                paymentDate, newAmount, paymentMode, clean(request.reference()), clean(request.notes()),
                clean(request.receivedFrom()), paymentId, request.expectedRowVersion());
        if (updated != 1) throw new IllegalStateException("Payment record changed while saving");

        BigDecimal paid = effectivePaid(existing.type, existing.documentId, null);
        boolean isChequePdc = (paymentMode != null && (paymentMode.equalsIgnoreCase("Cheque") || paymentMode.equalsIgnoreCase("PDC")))
                || "PDC".equalsIgnoreCase(existing.paymentType)
                || "CLEARING_PENDING".equalsIgnoreCase(existing.paymentType);
        String status = isChequePdc ? "CLEARING_PENDING" : (paid.compareTo(ZERO) <= 0 ? "PENDING"
                : paid.compareTo(target.total) >= 0 ? "PAID" : "PARTIAL");

        if (jdbc.update("UPDATE " + existing.type.table +
                        " SET paid_amount=?,payment_status=?,updated_at=?,row_version=row_version+1 WHERE id=?",
                paid, status, BusinessClock.nowUtcText(), existing.documentId) != 1) {
            throw new IllegalStateException("Payment target changed while saving");
        }
        org.example.server.insights.InsightsService.invalidateDashboardCache();

        BigDecimal difference = newAmount.subtract(existing.amount).setScale(2, RoundingMode.HALF_UP);
        String detail = "Payment #" + paymentId + " edited; old amount=" + existing.amount.toPlainString()
                + "; new amount=" + newAmount.toPlainString() + "; difference=" + difference.toPlainString();
        audit.logChanges(existing.type.name(), existing.documentId, "PAYMENT_EDITED", detail,
                List.of(new AuditService.Change("Payment Amount", existing.amount.toPlainString(), newAmount.toPlainString()),
                        new AuditService.Change("Payment Status", paymentStatus(oldAuthoritativePaid, target.total), status),
                        new AuditService.Change("Payment Mode", null, paymentMode)));
    }

    @Transactional
    public void updateAttachment(int paymentId, String path) {
        if (paymentId <= 0) throw new IllegalArgumentException("A valid payment is required");
        List<AttachmentPayment> payments = jdbc.query(
                "SELECT document_type,document_id,COALESCE(payment_type,'PARTIAL'),COALESCE(attachment_path,'') FROM payment_record WHERE id=? FOR UPDATE",
                (row, index) -> new AttachmentPayment(DocumentType.parse(row.getString(1)), row.getInt(2), clean(row.getString(3)), clean(row.getString(4))),
                paymentId);
        if (payments.isEmpty()) throw new IllegalArgumentException("Payment record was not found");
        AttachmentPayment existing = payments.getFirst();
        CurrentUser.requirePermission(existing.type == DocumentType.PURCHASE ? "PURCHASE.EDIT" : "SALES.EDIT", "Edit payment");
        if ("BANK_RECONCILIATION".equalsIgnoreCase(existing.paymentType))
            throw new IllegalStateException("Bank-reconciled payment proofs must be changed through the Bank Statement workflow");
        if (jdbc.update("UPDATE payment_record SET attachment_path=?,row_version=row_version+1 WHERE id=?", clean(path), paymentId) != 1)
            throw new IllegalStateException("Payment record changed while saving proof");
        String detail = clean(path) == null ? "Payment #" + paymentId + " proof removed" : "Payment #" + paymentId + " proof updated";
        audit.logChange(existing.type.name(), existing.documentId, "PAYMENT_PROOF_UPDATED", detail,
                "Payment Proof", existing.attachmentPath, clean(path));
    }

    private BigDecimal effectivePaid(DocumentType type, int documentId, Integer excludedPaymentId) {
        String exclusion = excludedPaymentId == null ? "" : " AND p.id<>?";
        Object[] paymentArgs = excludedPaymentId == null
                ? new Object[]{type.name(), documentId}
                : new Object[]{type.name(), documentId, excludedPaymentId};
        BigDecimal recorded = jdbc.queryForObject(
                "SELECT COALESCE(SUM(p.amount),0) FROM payment_record p WHERE UPPER(p.document_type)=? AND p.document_id=?" + exclusion,
                BigDecimal.class, paymentArgs);
        if (recorded == null) recorded = ZERO;

        String roundExclusion = excludedPaymentId == null ? "" : " AND a.payment_record_id<>?";
        Object[] roundArgs = excludedPaymentId == null
                ? new Object[]{type.name(), documentId}
                : new Object[]{type.name(), documentId, excludedPaymentId};
        BigDecimal rounding = jdbc.queryForObject(
                "SELECT COALESCE(SUM(COALESCE(a.rounding_adjustment,0) + COALESCE(a.tds_amount,0)),0) FROM bank_reconciliation_allocation a " +
                        "JOIN payment_record p ON p.id=a.payment_record_id " +
                        "WHERE a.reversed_at IS NULL AND UPPER(p.document_type)=? AND p.document_id=?" + roundExclusion,
                BigDecimal.class, roundArgs);
        if (rounding == null) rounding = ZERO;
        return recorded.add(rounding).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Payment amount must be a finite number");
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) return ZERO;
        if (value instanceof BigDecimal number) return number.setScale(2, RoundingMode.HALF_UP);
        return new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP);
    }

    private static LocalDate date(String value) {
        try { return LocalDate.parse(required(value, "Payment date")); }
        catch (DateTimeParseException error) { throw new IllegalArgumentException("Payment date must use YYYY-MM-DD", error); }
    }

    private static String required(String value, String field) {
        String result = clean(value);
        if (result == null) throw new IllegalArgumentException(field + " is required");
        return result;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String paymentStatus(BigDecimal paid, BigDecimal total) {
        if (paid == null || paid.compareTo(ZERO) <= 0) return "PENDING";
        return paid.compareTo(total) >= 0 ? "PAID" : "PARTIAL";
    }

    private static boolean inactive(String value) {
        String status = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return status.equals("CANCELLED") || status.equals("DELETED");
    }

    private static boolean approvalLocked(String value) {
        String status = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return status.equals("PENDING APPROVAL") || status.equals("REJECTED");
    }

    private static boolean purchaseLifecycleLocked(String value) {
        String status = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return status.equals("DRAFT");
    }

    private record Target(BigDecimal total, BigDecimal paid, String status) {}
    private record ExistingPayment(DocumentType type, int documentId, BigDecimal amount, String paymentType, long rowVersion) {}
    private record AttachmentPayment(DocumentType type, int documentId, String paymentType, String attachmentPath) {}

    private enum DocumentType {
        SALE("sales_header", "Sales"), PURCHASE("purchase_header", "Purchase");
        private final String table;
        private final String label;
        DocumentType(String table, String label) { this.table = table; this.label = label; }
        static DocumentType parse(String value) {
            try { return valueOf(required(value, "Document type").toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException error) { throw new IllegalArgumentException("Document type must be SALE or PURCHASE", error); }
        }
    }
}
