package org.example.server.gst;

import org.example.server.accounting.GeneralLedgerDtos;
import org.example.server.accounting.GeneralLedgerService;
import org.example.server.audit.AuditService;
import org.example.server.persistence.entity.Gstr2bReconciliationEntity;
import org.example.server.persistence.entity.PurchaseHeaderEntity;
import org.example.server.persistence.entity.SalesHeaderEntity;
import org.example.server.persistence.repository.Gstr2bReconciliationRepository;
import org.example.server.persistence.repository.PurchaseHeaderRepository;
import org.example.server.persistence.repository.SalesHeaderRepository;
import org.example.server.persistence.JpaNativeRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@Transactional
public class GstComplianceService {

    private final Gstr2bReconciliationRepository gstr2bRepository;
    private final PurchaseHeaderRepository purchaseRepository;
    private final SalesHeaderRepository salesRepository;
    private final JpaNativeRepository jdbc;
    private final ObjectProvider<GeneralLedgerService> glProvider;
    private final ObjectProvider<AuditService> auditProvider;

    public GstComplianceService(Gstr2bReconciliationRepository gstr2bRepository,
                                PurchaseHeaderRepository purchaseRepository,
                                SalesHeaderRepository salesRepository,
                                JpaNativeRepository jdbc) {
        this(gstr2bRepository, purchaseRepository, salesRepository, jdbc, null, null);
    }

    @Autowired
    public GstComplianceService(Gstr2bReconciliationRepository gstr2bRepository,
                                PurchaseHeaderRepository purchaseRepository,
                                SalesHeaderRepository salesRepository,
                                JpaNativeRepository jdbc,
                                ObjectProvider<GeneralLedgerService> glProvider,
                                ObjectProvider<AuditService> auditProvider) {
        this.gstr2bRepository = gstr2bRepository;
        this.purchaseRepository = purchaseRepository;
        this.salesRepository = salesRepository;
        this.jdbc = jdbc;
        this.glProvider = glProvider;
        this.auditProvider = auditProvider;
    }

    public static String normalizeInvoiceNo(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[^a-zA-Z0-9]", "").toUpperCase().replaceFirst("^0+", "");
    }

    @Transactional(readOnly = true)
    public List<GstDtos.Gstr2bRecordDto> listReconciliation(String returnPeriod) {
        return gstr2bRepository.findByReturnPeriodOrderByInvoiceDateDesc(returnPeriod).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public GstDtos.ReconciliationMetricsDto getMetrics(String returnPeriod) {
        List<Gstr2bReconciliationEntity> records = gstr2bRepository.findByReturnPeriodOrderByInvoiceDateDesc(returnPeriod);
        long matched = 0;
        long valueDiff = 0;
        long missing2b = 0;
        long missingBooks = 0;
        BigDecimal eligibleItc = BigDecimal.ZERO;
        BigDecimal itcAtRisk = BigDecimal.ZERO;

        for (Gstr2bReconciliationEntity r : records) {
            BigDecimal totalTax = (r.getIgstAmount() != null ? r.getIgstAmount() : BigDecimal.ZERO)
                    .add(r.getCgstAmount() != null ? r.getCgstAmount() : BigDecimal.ZERO)
                    .add(r.getSgstAmount() != null ? r.getSgstAmount() : BigDecimal.ZERO);

            switch (r.getMatchStatus()) {
                case "MATCHED" -> {
                    matched++;
                    eligibleItc = eligibleItc.add(totalTax);
                }
                case "RATE_VALUE_DIFF", "VALUE_DIFF" -> {
                    valueDiff++;
                    eligibleItc = eligibleItc.add(totalTax);
                }
                case "MISSING_IN_2B" -> {
                    missing2b++;
                    itcAtRisk = itcAtRisk.add(totalTax);
                }
                case "RULE_37_REVERSAL_DUE" -> {
                    itcAtRisk = itcAtRisk.add(totalTax);
                }
                case "MISSING_IN_BOOKS" -> missingBooks++;
                default -> {}
            }
        }

        return new GstDtos.ReconciliationMetricsDto(
                records.size(), matched, valueDiff, missing2b, missingBooks, eligibleItc, itcAtRisk
        );
    }

    public List<GstDtos.Gstr2bRecordDto> process2bImport(String returnPeriod,
                                                         List<Gstr2bReconciliationEntity> incomingList,
                                                         String username) {
        List<PurchaseHeaderEntity> erpPurchases = purchaseRepository.findTop2500ByOrderByInvoiceDateDescIdDesc();
        Map<String, PurchaseHeaderEntity> erpNormMap = new HashMap<>();
        Map<String, PurchaseHeaderEntity> erpGstinAndNormMap = new HashMap<>();
        Set<Long> matchedPurchaseIds = new HashSet<>();

        for (PurchaseHeaderEntity p : erpPurchases) {
            if (p.getInvoiceNo() != null) {
                String norm = normalizeInvoiceNo(p.getInvoiceNo());
                erpNormMap.put(norm, p);
                String gstin = p.getSupplierGstinSnapshot() != null ? p.getSupplierGstinSnapshot().trim().toUpperCase()
                        : (p.getSupplier() != null && p.getSupplier().getGstin() != null ? p.getSupplier().getGstin().trim().toUpperCase() : "");
                if (!gstin.isBlank()) {
                    erpGstinAndNormMap.put(gstin + "::" + norm, p);
                }
            }
        }

        List<Gstr2bReconciliationEntity> results = new ArrayList<>();

        for (Gstr2bReconciliationEntity item : incomingList) {
            String norm = normalizeInvoiceNo(item.getInvoiceNumber());
            item.setNormalizedInvoiceNo(norm);
            item.setReturnPeriod(returnPeriod);

            String ctin = item.getSupplierGstin() != null ? item.getSupplierGstin().trim().toUpperCase() : "";
            PurchaseHeaderEntity matchedErp = erpGstinAndNormMap.get(ctin + "::" + norm);
            if (matchedErp == null && ctin.isBlank()) {
                matchedErp = erpNormMap.get(norm);
            } else if (matchedErp == null && !ctin.isBlank()) {
                PurchaseHeaderEntity candidate = erpNormMap.get(norm);
                if (candidate != null) {
                    String candGstin = candidate.getSupplierGstinSnapshot() != null ? candidate.getSupplierGstinSnapshot().trim().toUpperCase()
                            : (candidate.getSupplier() != null && candidate.getSupplier().getGstin() != null ? candidate.getSupplier().getGstin().trim().toUpperCase() : "");
                    if (candGstin.isBlank() || candGstin.equalsIgnoreCase(ctin)) {
                        matchedErp = candidate;
                    }
                }
            }

            if (matchedErp != null) {
                Long erpId = Long.valueOf(matchedErp.getId());
                item.setErpPurchaseId(erpId);
                matchedPurchaseIds.add(erpId);

                BigDecimal erpTotal = matchedErp.getTotalAmount() != null ?
                        BigDecimal.valueOf(matchedErp.getTotalAmount()) : BigDecimal.ZERO;
                BigDecimal taxableVal = item.getTaxableValue() != null ? item.getTaxableValue() : BigDecimal.ZERO;
                BigDecimal igstVal = item.getIgstAmount() != null ? item.getIgstAmount() : BigDecimal.ZERO;
                BigDecimal cgstVal = item.getCgstAmount() != null ? item.getCgstAmount() : BigDecimal.ZERO;
                BigDecimal sgstVal = item.getSgstAmount() != null ? item.getSgstAmount() : BigDecimal.ZERO;
                BigDecimal portalTotal = taxableVal.add(igstVal).add(cgstVal).add(sgstVal);

                BigDecimal diff = erpTotal.subtract(portalTotal).abs();
                item.setVarianceAmount(diff);

                // Check 4-Point match: GSTIN, Normalized Invoice, Date tolerance (30 days), Tax variance <= 1.00
                boolean dateOk = true;
                if (item.getInvoiceDate() != null && matchedErp.getInvoiceDate() != null) {
                    try {
                        String sDate = matchedErp.getInvoiceDate().length() >= 10 ? matchedErp.getInvoiceDate().substring(0, 10) : matchedErp.getInvoiceDate();
                        LocalDate erpD = LocalDate.parse(sDate);
                        long days = Math.abs(ChronoUnit.DAYS.between(item.getInvoiceDate(), erpD));
                        if (days > 30) dateOk = false;
                    } catch (Exception ignored) {}
                }

                // Check Statutory 180-day rule (Second proviso to Section 16(2) of CGST Act & Rule 37)
                boolean rule37ReversalRequired = false;
                if (matchedErp.getInvoiceDate() != null) {
                    try {
                        String sDate = matchedErp.getInvoiceDate().length() >= 10 ? matchedErp.getInvoiceDate().substring(0, 10) : matchedErp.getInvoiceDate();
                        LocalDate erpD = LocalDate.parse(sDate);
                        long ageDays = ChronoUnit.DAYS.between(erpD, LocalDate.now());
                        String payStatus = matchedErp.getPaymentStatus() != null ? matchedErp.getPaymentStatus().toUpperCase() : "PENDING";
                        if (ageDays > 180 && !Set.of("PAID", "SETTLED").contains(payStatus)) {
                            rule37ReversalRequired = true;
                        }
                    } catch (Exception ignored) {}
                }

                if (!dateOk) {
                    item.setMatchStatus("DATE_MISMATCH");
                    item.setActionTaken("VERIFY_DATE");
                } else if (diff.compareTo(new BigDecimal("1.00")) <= 0) {
                    if (rule37ReversalRequired) {
                        item.setMatchStatus("RULE_37_REVERSAL_DUE");
                        item.setActionTaken("REVERSAL_REQUIRED");
                    } else {
                        item.setMatchStatus("MATCHED");
                        item.setActionTaken("CLAIMED");
                    }
                } else {
                    item.setMatchStatus("RATE_VALUE_DIFF");
                    item.setActionTaken("NEEDS_ADJUSTMENT");
                }
            } else {
                item.setMatchStatus("MISSING_IN_BOOKS");
                item.setActionTaken("PENDING_BILL_ENTRY");
            }

            item.setReconciledBy(username != null ? username : "AUTO_ENGINE");
            item.setReconciledAt(LocalDateTime.now());
            results.add(gstr2bRepository.save(item));
        }

        // Also detect ERP Purchases in this period with GST that are missing in 2B
        Integer filterMonth = null;
        Integer filterYear = null;
        if (returnPeriod != null && !returnPeriod.isBlank() && !"All Periods".equalsIgnoreCase(returnPeriod)) {
            String clean = returnPeriod.replaceAll("[^0-9]", "");
            if (clean.length() == 6) {
                int firstTwo = Integer.parseInt(clean.substring(0, 2));
                if (firstTwo >= 1 && firstTwo <= 12) {
                    filterMonth = firstTwo;
                    filterYear = Integer.parseInt(clean.substring(2, 6));
                } else {
                    filterYear = Integer.parseInt(clean.substring(0, 4));
                    filterMonth = Integer.parseInt(clean.substring(4, 6));
                }
            }
        }

        if (filterMonth != null && filterYear != null) {
            for (PurchaseHeaderEntity p : erpPurchases) {
                if (matchedPurchaseIds.contains(Long.valueOf(p.getId()))) continue;
                if (p.getInvoiceDate() == null) continue;
                try {
                    String ds = p.getInvoiceDate().length() >= 10 ? p.getInvoiceDate().substring(0, 10) : p.getInvoiceDate();
                    LocalDate d = LocalDate.parse(ds);
                    if (d.getMonthValue() == filterMonth && d.getYear() == filterYear) {
                        double gst = p.getGstAmount() != null ? p.getGstAmount() : 0.0;
                        if (gst > 0.01) {
                            String gstin = p.getSupplierGstinSnapshot() != null ? p.getSupplierGstinSnapshot()
                                    : (p.getSupplier() != null ? p.getSupplier().getGstin() : "UNREGISTERED");
                            String sName = p.getSupplierNameSnapshot() != null ? p.getSupplierNameSnapshot()
                                    : (p.getSupplier() != null ? p.getSupplier().getName() : "Supplier");

                            Gstr2bReconciliationEntity missing = new Gstr2bReconciliationEntity();
                            missing.setReturnPeriod(returnPeriod);
                            missing.setSupplierGstin(gstin);
                            missing.setSupplierTradeName(sName);
                            missing.setInvoiceNumber(p.getInvoiceNo() != null ? p.getInvoiceNo() : "BILL-" + p.getId());
                            missing.setNormalizedInvoiceNo(normalizeInvoiceNo(missing.getInvoiceNumber()));
                            missing.setInvoiceDate(d);
                            missing.setInvoiceType("B2B");
                            double sub = p.getSubtotal() != null ? p.getSubtotal() : (p.getTotalAmount() - gst);
                            missing.setTaxableValue(BigDecimal.valueOf(sub).setScale(2, RoundingMode.HALF_UP));
                            boolean isInter = p.getGstType() != null && p.getGstType().toUpperCase().contains("INTER");
                            if (isInter) {
                                missing.setIgstAmount(BigDecimal.valueOf(gst).setScale(2, RoundingMode.HALF_UP));
                            } else {
                                BigDecimal half = BigDecimal.valueOf(gst / 2.0).setScale(2, RoundingMode.HALF_UP);
                                missing.setCgstAmount(half);
                                missing.setSgstAmount(half);
                            }
                            missing.setMatchStatus("MISSING_IN_2B");
                            missing.setActionTaken("NOTIFY_SUPPLIER");
                            missing.setErpPurchaseId(Long.valueOf(p.getId()));
                            missing.setReconciledBy(username != null ? username : "AUTO_ENGINE");
                            missing.setReconciledAt(LocalDateTime.now());
                            results.add(gstr2bRepository.save(missing));
                        }
                    }
                } catch (Exception ignored) {}
            }
        }

        return results.stream().map(this::toDto).toList();
    }

    public GstDtos.SupplierNoticeDto generateSupplierNotice(Long reconId) {
        Gstr2bReconciliationEntity r = gstr2bRepository.findById(reconId)
                .orElseThrow(() -> new IllegalArgumentException("Reconciliation record not found: " + reconId));

        String companyName = "Our Company";
        try {
            companyName = jdbc.queryForObject("SELECT setting_value FROM application_setting WHERE setting_key='company.name'", String.class);
            if (companyName == null || companyName.isBlank()) companyName = "DSE ERP";
        } catch (Exception ignored) {}

        String sPhone = "";
        String sEmail = "";
        if (r.getErpPurchaseId() != null) {
            try {
                Map<String, Object> sup = jdbc.queryForMap("""
                    SELECT COALESCE(NULLIF(p.supplier_phone_snapshot, ''), pm.phone, '') as phone,
                           COALESCE(NULLIF(p.supplier_email_snapshot, ''), pm.email, '') as email
                    FROM purchase_header p
                    LEFT JOIN party_master pm ON pm.id = p.supplier_id
                    WHERE p.id = ?
                    """, r.getErpPurchaseId().intValue());
                sPhone = String.valueOf(sup.get("phone"));
                sEmail = String.valueOf(sup.get("email"));
            } catch (Exception ignored) {}
        }

        BigDecimal totalTax = (r.getIgstAmount() != null ? r.getIgstAmount() : BigDecimal.ZERO)
                .add(r.getCgstAmount() != null ? r.getCgstAmount() : BigDecimal.ZERO)
                .add(r.getSgstAmount() != null ? r.getSgstAmount() : BigDecimal.ZERO);

        String message = String.format(
                "Dear %s,\n\n" +
                "Greetings from %s.\n\n" +
                "During our statutory GST reconciliation for the return period [%s], we observed that Tax Invoice No. %s dated %s (Taxable Value: ₹%.2f, GST Amount: ₹%.2f) has NOT appeared in our GSTR-2B statement on the GST Portal.\n\n" +
                "As per Section 16(2)(aa) and Rule 36(4) of the CGST Act, Input Tax Credit (ITC) is strictly inadmissible unless the details of invoice are furnished in GSTR-1 by the supplier and communicated in GSTR-2B.\n\n" +
                "Kindly ensure this invoice is uploaded / amended in your upcoming GSTR-1 return at the earliest so we do not face tax blocking.\n\n" +
                "Invoice Summary:\n" +
                "• Supplier GSTIN: %s\n" +
                "• Invoice No: %s\n" +
                "• Invoice Date: %s\n" +
                "• Taxable Value: ₹%.2f\n" +
                "• Total GST: ₹%.2f\n\n" +
                "Thank you for your prompt attention.\n" +
                "%s Accounts & Tax Team",
                r.getSupplierTradeName() != null ? r.getSupplierTradeName() : "Supplier",
                companyName,
                r.getReturnPeriod(),
                r.getInvoiceNumber(),
                r.getInvoiceDate() != null ? r.getInvoiceDate().toString() : "N/A",
                r.getTaxableValue() != null ? r.getTaxableValue().doubleValue() : 0.0,
                totalTax.doubleValue(),
                r.getSupplierGstin(),
                r.getInvoiceNumber(),
                r.getInvoiceDate() != null ? r.getInvoiceDate().toString() : "N/A",
                r.getTaxableValue() != null ? r.getTaxableValue().doubleValue() : 0.0,
                totalTax.doubleValue(),
                companyName
        );

        String cleanPhone = sPhone.replaceAll("[^0-9]", "");
        if (cleanPhone.length() == 10) cleanPhone = "91" + cleanPhone;
        String waUrl = "https://api.whatsapp.com/send?phone=" + cleanPhone + "&text=" + URLEncoder.encode(message, StandardCharsets.UTF_8);

        String subject = "Urgent: GST Rule 36(4) Reconciliation - Invoice " + r.getInvoiceNumber() + " Missing in GSTR-2B";

        r.setSupplierNoticeSent(Boolean.TRUE);
        r.setSupplierNoticeSentAt(LocalDateTime.now());
        r.setSupplierNoticeText(message);
        gstr2bRepository.save(r);

        return new GstDtos.SupplierNoticeDto(
                r.getId(),
                r.getSupplierGstin(),
                r.getSupplierTradeName(),
                sPhone,
                sEmail,
                r.getInvoiceNumber(),
                r.getInvoiceDate() != null ? r.getInvoiceDate().toString() : "",
                r.getTaxableValue(),
                totalTax,
                r.getReturnPeriod(),
                message,
                waUrl,
                subject,
                message
        );
    }

    @Transactional(readOnly = true)
    public GstDtos.Gstr3bSummaryDto calculateGstr3b(String returnPeriod) {
        Integer filterMonth = null;
        Integer filterYear = null;

        if (returnPeriod != null && !returnPeriod.isBlank() && !"All Periods".equalsIgnoreCase(returnPeriod)) {
            String clean = returnPeriod.replaceAll("[^0-9]", "");
            if (clean.length() == 6) {
                try {
                    int m = Integer.parseInt(clean.substring(0, 2));
                    int y = Integer.parseInt(clean.substring(2, 6));
                    if (m >= 1 && m <= 12) {
                        filterMonth = m;
                        filterYear = y;
                    } else {
                        filterYear = Integer.parseInt(clean.substring(0, 4));
                        filterMonth = Integer.parseInt(clean.substring(4, 6));
                    }
                } catch (Exception ignored) {}
            } else if (returnPeriod.contains("-")) {
                String[] parts = returnPeriod.split("-");
                try {
                    if (parts[0].trim().length() == 4) {
                        filterYear = Integer.parseInt(parts[0].trim());
                        filterMonth = Integer.parseInt(parts[1].trim());
                    } else {
                        filterMonth = Integer.parseInt(parts[0].trim());
                        filterYear = Integer.parseInt(parts[1].trim());
                    }
                } catch (Exception ignored) {}
            }
        }

        List<SalesHeaderEntity> sales = salesRepository.findAllByOrderByInvoiceDateDescIdDesc();
        BigDecimal outwardTaxable = BigDecimal.ZERO;
        BigDecimal outwardIgst = BigDecimal.ZERO;
        BigDecimal outwardCgst = BigDecimal.ZERO;
        BigDecimal outwardSgst = BigDecimal.ZERO;

        for (SalesHeaderEntity s : sales) {
            if (s.getDocumentStatus() != null) {
                String st = s.getDocumentStatus().toUpperCase();
                if (st.contains("CANCEL") || st.contains("DELETE") || st.contains("DRAFT") || st.contains("VOID") || st.contains("REJECT")) continue;
            }
            if (s.getApprovalStatus() != null) {
                String ap = s.getApprovalStatus().toUpperCase();
                if (ap.equals("PENDING") || ap.equals("REJECTED")) continue;
            }

            if (filterMonth != null && filterYear != null && s.getInvoiceDate() != null) {
                try {
                    String ds = s.getInvoiceDate().length() >= 10 ? s.getInvoiceDate().substring(0, 10) : s.getInvoiceDate();
                    LocalDate d = LocalDate.parse(ds);
                    if (d.getMonthValue() != filterMonth || d.getYear() != filterYear) {
                        continue;
                    }
                } catch (Exception ignored) {}
            }

            if (s.getTotalAmount() != null) {
                BigDecimal gross = BigDecimal.valueOf(s.getTotalAmount());
                BigDecimal tax = s.getGstAmount() != null ? BigDecimal.valueOf(s.getGstAmount()) : BigDecimal.ZERO;
                BigDecimal lineTaxable = (s.getSubtotal() != null && s.getSubtotal() > 0)
                        ? BigDecimal.valueOf(s.getSubtotal())
                        : gross.subtract(tax);
                outwardTaxable = outwardTaxable.add(lineTaxable);

                if ("IGST".equalsIgnoreCase(s.getGstType()) || "INTER_STATE".equalsIgnoreCase(s.getGstType())) {
                    outwardIgst = outwardIgst.add(tax);
                } else {
                    BigDecimal half = tax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
                    outwardCgst = outwardCgst.add(half);
                    outwardSgst = outwardSgst.add(tax.subtract(half));
                }
            }
        }

        // Available ITC from matched 2B records
        List<Gstr2bReconciliationEntity> matched2b;
        if (returnPeriod != null && !returnPeriod.isBlank() && !"All Periods".equalsIgnoreCase(returnPeriod)) {
            matched2b = gstr2bRepository.findByReturnPeriodAndMatchStatus(returnPeriod, "MATCHED");
        } else {
            matched2b = gstr2bRepository.findAll().stream()
                    .filter(r -> "MATCHED".equalsIgnoreCase(r.getMatchStatus()))
                    .toList();
        }

        BigDecimal itcIgst = BigDecimal.ZERO;
        BigDecimal itcCgst = BigDecimal.ZERO;
        BigDecimal itcSgst = BigDecimal.ZERO;

        for (Gstr2bReconciliationEntity m : matched2b) {
            itcIgst = itcIgst.add(m.getIgstAmount() != null ? m.getIgstAmount() : BigDecimal.ZERO);
            itcCgst = itcCgst.add(m.getCgstAmount() != null ? m.getCgstAmount() : BigDecimal.ZERO);
            itcSgst = itcSgst.add(m.getSgstAmount() != null ? m.getSgstAmount() : BigDecimal.ZERO);
        }

        // Net Outward Sales with Credit Notes (GSTR-3B Table 3.1(a) must be NET of Credit Notes)
        BigDecimal cnTaxable = BigDecimal.ZERO;
        BigDecimal cnIgst = BigDecimal.ZERO;
        BigDecimal cnCgst = BigDecimal.ZERO;
        BigDecimal cnSgst = BigDecimal.ZERO;
        try {
            List<Map<String, Object>> cnRows = jdbc.queryForList("""
                SELECT taxable_amount, cgst_amount, sgst_amount, igst_amount, note_date
                FROM credit_note_header
                WHERE UPPER(COALESCE(status, '')) <> 'CANCELLED'
                """);
            for (Map<String, Object> cn : cnRows) {
                if (filterMonth != null && filterYear != null && cn.get("note_date") != null) {
                    try {
                        LocalDate d = LocalDate.parse(cn.get("note_date").toString().substring(0, 10));
                        if (d.getMonthValue() != filterMonth || d.getYear() != filterYear) continue;
                    } catch (Exception ignored) {}
                }
                cnTaxable = cnTaxable.add(toBigDecimal(cn.get("taxable_amount")));
                cnCgst = cnCgst.add(toBigDecimal(cn.get("cgst_amount")));
                cnSgst = cnSgst.add(toBigDecimal(cn.get("sgst_amount")));
                cnIgst = cnIgst.add(toBigDecimal(cn.get("igst_amount")));
            }
        } catch (Exception ignored) {}

        outwardTaxable = outwardTaxable.subtract(cnTaxable).max(BigDecimal.ZERO);
        outwardIgst = outwardIgst.subtract(cnIgst).max(BigDecimal.ZERO);
        outwardCgst = outwardCgst.subtract(cnCgst).max(BigDecimal.ZERO);
        outwardSgst = outwardSgst.subtract(cnSgst).max(BigDecimal.ZERO);

        // Net Inward ITC with Purchase Debit Notes / Returns (Table 4(B) Reversals)
        BigDecimal dnIgst = BigDecimal.ZERO;
        BigDecimal dnCgst = BigDecimal.ZERO;
        BigDecimal dnSgst = BigDecimal.ZERO;
        try {
            List<Map<String, Object>> dnRows = jdbc.queryForList("""
                SELECT cgst_amount, sgst_amount, igst_amount, note_date
                FROM debit_note_header
                WHERE UPPER(COALESCE(status, '')) <> 'CANCELLED'
                """);
            for (Map<String, Object> dn : dnRows) {
                if (filterMonth != null && filterYear != null && dn.get("note_date") != null) {
                    try {
                        LocalDate d = LocalDate.parse(dn.get("note_date").toString().substring(0, 10));
                        if (d.getMonthValue() != filterMonth || d.getYear() != filterYear) continue;
                    } catch (Exception ignored) {}
                }
                dnCgst = dnCgst.add(toBigDecimal(dn.get("cgst_amount")));
                dnSgst = dnSgst.add(toBigDecimal(dn.get("sgst_amount")));
                dnIgst = dnIgst.add(toBigDecimal(dn.get("igst_amount")));
            }
        } catch (Exception ignored) {}

        itcIgst = itcIgst.subtract(dnIgst).max(BigDecimal.ZERO);
        itcCgst = itcCgst.subtract(dnCgst).max(BigDecimal.ZERO);
        itcSgst = itcSgst.subtract(dnSgst).max(BigDecimal.ZERO);

        // Section 49 / Rule 88A GST Set-off logic
        BigDecimal remOutwardIgst = outwardIgst;
        BigDecimal remItcIgst = itcIgst;
        BigDecimal setOffIgstAgainstIgst = BigDecimal.ZERO;

        if (remItcIgst.compareTo(remOutwardIgst) >= 0) {
            setOffIgstAgainstIgst = remOutwardIgst;
            remItcIgst = remItcIgst.subtract(remOutwardIgst);
            remOutwardIgst = BigDecimal.ZERO;
        } else {
            setOffIgstAgainstIgst = remItcIgst;
            remOutwardIgst = remOutwardIgst.subtract(remItcIgst);
            remItcIgst = BigDecimal.ZERO;
        }

        BigDecimal remOutwardCgst = outwardCgst;
        BigDecimal setOffIgstAgainstCgst = BigDecimal.ZERO;
        if (remItcIgst.compareTo(BigDecimal.ZERO) > 0) {
            if (remItcIgst.compareTo(remOutwardCgst) >= 0) {
                setOffIgstAgainstCgst = remOutwardCgst;
                remItcIgst = remItcIgst.subtract(remOutwardCgst);
                remOutwardCgst = BigDecimal.ZERO;
            } else {
                setOffIgstAgainstCgst = remItcIgst;
                remOutwardCgst = remOutwardCgst.subtract(remItcIgst);
                remItcIgst = BigDecimal.ZERO;
            }
        }

        BigDecimal remOutwardSgst = outwardSgst;
        BigDecimal setOffIgstAgainstSgst = BigDecimal.ZERO;
        if (remItcIgst.compareTo(BigDecimal.ZERO) > 0) {
            if (remItcIgst.compareTo(remOutwardSgst) >= 0) {
                setOffIgstAgainstSgst = remOutwardSgst;
                remItcIgst = remItcIgst.subtract(remOutwardSgst);
                remOutwardSgst = BigDecimal.ZERO;
            } else {
                setOffIgstAgainstSgst = remItcIgst;
                remOutwardSgst = remOutwardSgst.subtract(remItcIgst);
                remItcIgst = BigDecimal.ZERO;
            }
        }

        BigDecimal setOffCgst = itcCgst.min(remOutwardCgst);
        BigDecimal netCgst = remOutwardCgst.subtract(setOffCgst).max(BigDecimal.ZERO);

        BigDecimal setOffSgst = itcSgst.min(remOutwardSgst);
        BigDecimal netSgst = remOutwardSgst.subtract(setOffSgst).max(BigDecimal.ZERO);

        // Inward Reverse Charge Supplies (Table 3.1(d))
        BigDecimal rcmTaxable = BigDecimal.ZERO;
        BigDecimal rcmTax = BigDecimal.ZERO;
        try {
            List<PurchaseHeaderEntity> allPurchases = purchaseRepository.findAll();
            for (PurchaseHeaderEntity p : allPurchases) {
                if (p.getDocumentStatus() != null) {
                    String st = p.getDocumentStatus().toUpperCase();
                    if (st.contains("CANCEL") || st.contains("DELETE") || st.contains("DRAFT") || st.contains("VOID") || st.contains("REJECT")) continue;
                }
                if (p.getApprovalStatus() != null) {
                    String ap = p.getApprovalStatus().toUpperCase();
                    if (ap.equals("PENDING") || ap.equals("REJECTED")) continue;
                }
                if (filterMonth != null && filterYear != null && p.getInvoiceDate() != null) {
                    try {
                        String ds = p.getInvoiceDate().length() >= 10 ? p.getInvoiceDate().substring(0, 10) : p.getInvoiceDate();
                        LocalDate d = LocalDate.parse(ds);
                        if (d.getMonthValue() != filterMonth || d.getYear() != filterYear) continue;
                    } catch (Exception ignored) {}
                }
                String treat = p.getGstTreatment() != null ? p.getGstTreatment().toUpperCase() : "";
                String rem = p.getRemarks() != null ? p.getRemarks().toUpperCase() : "";
                if (treat.contains("REVERSE") || treat.contains("RCM") || rem.contains("RCM")) {
                    BigDecimal sub = p.getSubtotal() != null ? BigDecimal.valueOf(p.getSubtotal()) : BigDecimal.ZERO;
                    BigDecimal gst = p.getGstAmount() != null ? BigDecimal.valueOf(p.getGstAmount()) : BigDecimal.ZERO;
                    rcmTaxable = rcmTaxable.add(sub);
                    rcmTax = rcmTax.add(gst);
                }
            }
        } catch (Exception ignored) {}

        // Credit Section 9(3)/9(4) RCM tax paid in cash as eligible ITC under Table 4(A)(3)
        if (rcmTax.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal rcmHalf = rcmTax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
            itcCgst = itcCgst.add(rcmHalf);
            itcSgst = itcSgst.add(rcmTax.subtract(rcmHalf));
        }

        BigDecimal netIgst = remOutwardIgst;
        BigDecimal totalCash = netIgst.add(netCgst).add(netSgst).add(rcmTax);

        BigDecimal totSetOffIgst = setOffIgstAgainstIgst.add(setOffIgstAgainstCgst).add(setOffIgstAgainstSgst);
        BigDecimal totSetOffCgst = setOffCgst;
        BigDecimal totSetOffSgst = setOffSgst;

        return new GstDtos.Gstr3bSummaryDto(
                returnPeriod, outwardTaxable, outwardIgst, outwardCgst, outwardSgst,
                itcIgst, itcCgst, itcSgst, netIgst, netCgst, netSgst, totalCash,
                rcmTaxable, rcmTax, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                totSetOffIgst, totSetOffCgst, totSetOffSgst
        );
    }

    public GstDtos.GstGlUtilizationResultDto postMonthlyGstUtilization(String returnPeriod, String actor) {
        GeneralLedgerService gl = glProvider != null ? glProvider.getIfAvailable() : null;
        if (gl == null) {
            throw new IllegalStateException("General Ledger service is unavailable.");
        }
        String normPeriod = returnPeriod == null ? "" : returnPeriod.trim();
        if (normPeriod.isBlank()) {
            throw new IllegalArgumentException("Return period (e.g. 2026-11 or 112026) is required.");
        }

        Long existing = jdbc.queryForObject(
                "SELECT COUNT(*) FROM gst_gl_settlement_log WHERE gst_period = ?", Long.class, normPeriod);
        if (existing != null && existing > 0) {
            throw new IllegalStateException("GST ITC Utilization for period " + normPeriod + " has already been posted to General Ledger.");
        }

        GstDtos.Gstr3bSummaryDto summary = calculateGstr3b(normPeriod);
        BigDecimal usedIgst = summary.itcSetOffIgst().setScale(2, RoundingMode.HALF_UP);
        BigDecimal usedCgst = summary.itcSetOffCgst().setScale(2, RoundingMode.HALF_UP);
        BigDecimal usedSgst = summary.itcSetOffSgst().setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalItcUsed = usedIgst.add(usedCgst).add(usedSgst);

        BigDecimal outIgstCleared = summary.outwardIgst().subtract(summary.netPayableIgst()).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal outCgstCleared = summary.outwardCgst().subtract(summary.netPayableCgst()).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal outSgstCleared = summary.outwardSgst().subtract(summary.netPayableSgst()).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalOutCleared = outIgstCleared.add(outCgstCleared).add(outSgstCleared);

        if (totalItcUsed.compareTo(BigDecimal.ZERO) <= 0 || totalOutCleared.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("No GST ITC cross-utilization balance available for period " + normPeriod + ".");
        }

        // Adjust any 1-paise rounding residual deterministically on an active non-zero output tax head
        BigDecimal residual = totalItcUsed.subtract(totalOutCleared).setScale(2, RoundingMode.HALF_UP);
        if (residual.compareTo(BigDecimal.ZERO) != 0) {
            if (outCgstCleared.compareTo(BigDecimal.ZERO) > 0) {
                outCgstCleared = outCgstCleared.add(residual);
            } else if (outIgstCleared.compareTo(BigDecimal.ZERO) > 0) {
                outIgstCleared = outIgstCleared.add(residual);
            } else {
                outSgstCleared = outSgstCleared.add(residual);
            }
            totalOutCleared = outIgstCleared.add(outCgstCleared).add(outSgstCleared);
        }

        LocalDate postDate = LocalDate.now();
        try {
            if (normPeriod.matches("\\d{4}-\\d{2}")) {
                postDate = YearMonth.parse(normPeriod).atEndOfMonth();
            } else if (normPeriod.matches("\\d{6}")) {
                int mm = Integer.parseInt(normPeriod.substring(0, 2));
                int yyyy = Integer.parseInt(normPeriod.substring(2, 6));
                postDate = YearMonth.of(yyyy, mm).atEndOfMonth();
            }
        } catch (Exception ignored) {}
        gl.ensurePeriodOpen(postDate);

        Long outIgstAcc = gl.getAccountIdOrDefault("2083", "Output IGST Payable", "LIABILITY");
        Long outCgstAcc = gl.getAccountIdOrDefault("2081", "Output CGST Payable", "LIABILITY");
        Long outSgstAcc = gl.getAccountIdOrDefault("2082", "Output SGST Payable", "LIABILITY");
        Long inIgstAcc = gl.getAccountIdOrDefault("1083", "Input IGST Pool", "ASSET");
        Long inCgstAcc = gl.getAccountIdOrDefault("1081", "Input CGST Pool", "ASSET");
        Long inSgstAcc = gl.getAccountIdOrDefault("1082", "Input SGST Pool", "ASSET");

        List<GeneralLedgerDtos.CreateLineRequest> lines = new ArrayList<>();
        if (outIgstCleared.compareTo(BigDecimal.ZERO) > 0) lines.add(new GeneralLedgerDtos.CreateLineRequest(outIgstAcc, "2083", outIgstCleared, BigDecimal.ZERO, null, "Output IGST offset " + normPeriod, null));
        if (outCgstCleared.compareTo(BigDecimal.ZERO) > 0) lines.add(new GeneralLedgerDtos.CreateLineRequest(outCgstAcc, "2081", outCgstCleared, BigDecimal.ZERO, null, "Output CGST offset " + normPeriod, null));
        if (outSgstCleared.compareTo(BigDecimal.ZERO) > 0) lines.add(new GeneralLedgerDtos.CreateLineRequest(outSgstAcc, "2082", outSgstCleared, BigDecimal.ZERO, null, "Output SGST offset " + normPeriod, null));

        if (usedIgst.compareTo(BigDecimal.ZERO) > 0) lines.add(new GeneralLedgerDtos.CreateLineRequest(inIgstAcc, "1083", BigDecimal.ZERO, usedIgst, null, "Input IGST ITC utilized " + normPeriod, null));
        if (usedCgst.compareTo(BigDecimal.ZERO) > 0) lines.add(new GeneralLedgerDtos.CreateLineRequest(inCgstAcc, "1081", BigDecimal.ZERO, usedCgst, null, "Input CGST ITC utilized " + normPeriod, null));
        if (usedSgst.compareTo(BigDecimal.ZERO) > 0) lines.add(new GeneralLedgerDtos.CreateLineRequest(inSgstAcc, "1082", BigDecimal.ZERO, usedSgst, null, "Input SGST ITC utilized " + normPeriod, null));

        String safeActor = (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
        GeneralLedgerDtos.JournalEntryDto jv = gl.postJournalEntry(new GeneralLedgerDtos.CreateJournalRequest(
                postDate, "GST_OFFSET", "GST_SETTLEMENT", null, "GST-" + normPeriod,
                "Monthly GSTR-3B Sec 49 ITC Utilization & Output Set-Off (" + normPeriod + ")",
                safeActor, lines
        ));

        BigDecimal netCash = summary.totalNetCashPayable() != null ? summary.totalNetCashPayable().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        jdbc.update("INSERT INTO gst_gl_settlement_log(gst_period, journal_entry_id, output_tax, input_credit, net_cash_payable, posted_by) VALUES (?, ?, ?, ?, ?, ?)",
                normPeriod, jv.id(), totalOutCleared, totalItcUsed, netCash, safeActor);

        try {
            AuditService audit = auditProvider != null ? auditProvider.getIfAvailable() : null;
            if (audit != null) {
                audit.log("GST_SETTLEMENT", jv.id(), "POSTED",
                        "Posted GSTR-3B ITC utilization " + normPeriod + " via " + jv.entryNumber() + " (ITC: ₹" + totalItcUsed + ")");
            }
        } catch (Exception ignored) {}

        return new GstDtos.GstGlUtilizationResultDto(
                normPeriod, jv.id(), jv.entryNumber(), totalOutCleared, totalItcUsed, netCash,
                "GST ITC Utilization posted cleanly via voucher " + jv.entryNumber() + "."
        );
    }

    private GstDtos.Gstr2bRecordDto toDto(Gstr2bReconciliationEntity e) {
        return new GstDtos.Gstr2bRecordDto(
                e.getId(), e.getReturnPeriod(), e.getSupplierGstin(), e.getSupplierTradeName(),
                e.getInvoiceNumber(), e.getNormalizedInvoiceNo(), e.getInvoiceDate(),
                e.getInvoiceType(), e.getTaxableValue(), e.getIgstAmount(), e.getCgstAmount(),
                e.getSgstAmount(), e.getCessAmount(), e.getItcEligibility(), e.getMatchStatus(),
                e.getErpPurchaseId(), e.getVarianceAmount(), e.getActionTaken(), e.getRowVersion()
        );
    }

    private static BigDecimal toBigDecimal(Object o) {
        if (o == null) return BigDecimal.ZERO;
        if (o instanceof BigDecimal b) return b;
        if (o instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try { return new BigDecimal(o.toString()); } catch (Exception ignored) { return BigDecimal.ZERO; }
    }
}
