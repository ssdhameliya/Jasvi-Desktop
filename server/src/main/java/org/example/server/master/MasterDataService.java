package org.example.server.master;
import org.example.shared.ReferenceFormatRules;

import org.example.server.persistence.entity.*;
import org.example.server.persistence.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.data.domain.PageRequest;
import org.example.server.security.CurrentUser;
import org.example.server.operations.BusinessOperationsService;
import org.example.server.audit.AuditService;
import org.example.server.web.ConcurrentEditException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.*;

@Service
public class MasterDataService {
    private final PartyRepository parties;
    private final ItemRepository items;
    private final LookupRepository lookups;
    private final MasterCategoryRepository categories;
    private final BusinessOperationsService referenceNumbers;
    private final AuditService audit;
    private TransactionTemplate requiresNewTx;

    @PersistenceContext
    private EntityManager entityManager;

    public MasterDataService(PartyRepository p, ItemRepository i, LookupRepository l, MasterCategoryRepository c, BusinessOperationsService referenceNumbers, AuditService audit) {
        parties = p;
        items = i;
        lookups = l;
        categories = c;
        this.referenceNumbers = referenceNumbers;
        this.audit = audit;
    }

    @Autowired(required = false)
    void setTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager != null) {
            TransactionTemplate tpl = new TransactionTemplate(transactionManager);
            tpl.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = tpl;
        }
    }

    private <T> T queryIsolated(java.util.function.Supplier<T> work, T fallback) {
        try {
            if (requiresNewTx != null && TransactionSynchronizationManager.isActualTransactionActive()) {
                return requiresNewTx.execute(status -> work.get());
            }
            return work.get();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ensureFinanceMasterCategories() {
        // Item Master lookup categories must exist even when a fresh database seeded
        // lookup_master before master_category was populated. This is idempotent and
        // never overwrites/deletes user-defined lookup values.
        ensureCategory("CATEGORY","CATEGORY","Item categories used by Item Master and transaction item selection",10);
        ensureCategory("UNIT","UNIT","Units of measure used by Item Master and transaction lines",20);
        ensureCategory("MATERIAL","MATERIAL","Item materials used by Item Master",30);
        ensureCategory("BRAND","BRAND","Item brands used by Item Master",40);
        ensureCategory("GST","GST","GST percentages used by Item Master and transaction lines",50);
        ensureCategory("PAYMENT_MODE","PAYMENT MODE","Payment methods used by Bank, Expense and Invoice Payment",130);
        ensureCategory("EXPENSE_CATEGORY","EXPENSE CATEGORY","Expense classifications used by Expense Entry",140);
        ensureCategory("BANK_ACCOUNT","BANK ACCOUNT","Bank account master: lookup value = account number, description = bank name",150);
        ensureCategory("WHATSAPP_SENDER","WhatsApp Senders","WhatsApp sender numbers used for automated customer dispatch and system storage risk alerts",150);
        ensureCategory("ACCOUNT_TYPE","ACCOUNT TYPE","Bank account types used by Settings, Excel Studio and PDF Studio",155);
        ensureCategory("REFERENCE_FORMAT","REFERENCE FORMAT","Auto-generated reference patterns. YYYY / YY represent year; XX... defines minimum zero-padding and expands automatically as the sequence grows.",160);
        ensureCategory("REFERENCE_SCHEME","REFERENCE SCHEME","Canonical date and year numbering schemes supported across all ERP reference formats",210);
        ensureCategory("SUPERADMIN_ACCESS","SUPER ADMIN ACCESS","Platform SuperAdmin authorized company names and machine IDs (visible strictly to SUPER_ADMIN)",220);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH001","DD-MM-YYYY","Day-Month-Year Calendar Date (e.g. 01-11-2026)",10);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH002","DD-YYYY-MM","Day-Year-Month Calendar Date (e.g. 01-2026-11)",20);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH003","MM-DD-YYYY","Month-Day-Year US Calendar Date (e.g. 11-01-2026)",30);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH004","MM-YYYY-DD","Month-Year-Day Calendar Date (e.g. 11-2026-01)",40);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH005","YYYY-DD-MM","Year-Day-Month Calendar Date (e.g. 2026-01-11)",50);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH006","YYYY-MM-DD","Year-Month-Day ISO Calendar Date (e.g. 2026-11-01)",60);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH007","YY-YYYY","2-Digit to 4-Digit Financial Year (e.g. 26-2027)",70);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH008","YYYY-YY","4-Digit to 2-Digit Financial Year (e.g. 2026-27)",80);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH009","DD-YYYY","Day and 4-Digit Year (e.g. 01-2026)",90);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH010","YYYY-DD","4-Digit Year and Day (e.g. 2026-01)",100);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH011","MM-YYYY","Month and 4-Digit Year (e.g. 11-2026)",110);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH012","YYYY-MM","4-Digit Year and Month (e.g. 2026-11)",120);
        ensureLookupValueByCategoryCode("REFERENCE_SCHEME","SCH013","NONE","Pure Sequence Numbering (No Date/Year)",130);
        ensureLookupValueByCategoryCode("ACCOUNT_TYPE","ACT001","Savings","Savings bank account",10);
        ensureLookupValueByCategoryCode("ACCOUNT_TYPE","ACT002","Current","Current bank account",20);
        ensureLookupValueByCategoryCode("ACCOUNT_TYPE","ACT003","Personal","Personal bank account",30);
        ensureReferenceFormat("REF_SALES","IN/DD-MM-YYYY/XXXX","Sales invoice reference",10);
        ensureReferenceFormat("REF_PURCHASE","PUR/DD-MM-YYYY/XXXX","Purchase invoice reference",20);
        ensureReferenceFormat("REF_QUOTATION","QT/DD-MM-YYYY/XXXX","Quotation reference",30);
        ensureReferenceFormat("REF_ENQUIRY","ENQ/DD-MM-YYYY/XXXX","Website & Customer Enquiry reference",25);
        ensureReferenceFormat("REF_FEEDBACK","FBK/DD-MM-YYYY/XXXX","Website Client Feedback reference",26);
        ensureCategory("QUOTATION_SOURCE","QUOTATION SOURCE","Source values used by Quotation create/edit and register filters",165);
        ensureLookupValueByCategoryCode("QUOTATION_SOURCE","QTS_WEB","Website RFQ","Inbound inquiry or RFQ captured from public website",90);
        ensureReferenceFormat("REF_SALES_RETURN","SRT/DD-MM-YYYY/XXXX","Sales Return reference",40);
        ensureReferenceFormat("REF_PURCHASE_RETURN","PRT/DD-MM-YYYY/XXXX","Purchase Return reference",50);
        ensureReferenceFormat("REF_ITEM","ITM/DD-MM-YYYY/XXXX","Item code reference",60);
        ensureReferenceFormat("REF_CUSTOMER","CUS/DD-MM-YYYY/XXXX","Customer reference",70);
        ensureReferenceFormat("REF_SUPPLIER","SUP/DD-MM-YYYY/XXXX","Supplier reference",80);
        ensureReferenceFormat("REF_FINANCE_VOUCHER","VCH/DD-MM-YYYY/XXXX","Finance voucher reference",90);
        ensureReferenceFormat("REF_BANK_ENTRY","BE/DD-MM-YYYY/XXXX","Bank Entry voucher reference",92);
        ensureReferenceFormat("REF_BANK_EXPENSE","EXP/DD-MM-YYYY/XXXX","Bank Expense voucher reference",93);
        ensureReferenceFormat("REF_BANK_STATEMENT","BST/DD-MM-YYYY/XXXX","Bank Statement reference",94);
        ensureReferenceFormat("REF_JOURNAL","JV/DD-MM-YYYY/XXXX","Journal voucher reference",95);
        ensureReferenceFormat("REF_RECON_SUPPLIER","RSP/DD-MM-YYYY/XXXX","Recon Supplier reference",100);
        ensureReferenceFormat("REF_PURCHASE_RECON","PRC/DD-MM-YYYY/XXXX","Purchase Recon reference",110);
        ensureReferenceFormat("REF_LOOKUP_CATEGORY","CAT/DD-MM-YYYY/XXXX","Category Master code reference",210);
        ensureReferenceFormat("REF_LOOKUP_UNIT","UNT/DD-MM-YYYY/XXXX","Unit Master code reference",220);
        ensureReferenceFormat("REF_LOOKUP_MATERIAL","MAT/DD-MM-YYYY/XXXX","Material Master code reference",230);
        ensureReferenceFormat("REF_LOOKUP_BRAND","BRD/DD-MM-YYYY/XXXX","Brand Master code reference",240);
        ensureReferenceFormat("REF_LOOKUP_GST","GST/DD-MM-YYYY/XXXX","GST Master code reference",250);
        ensureReferenceFormat("REF_LOOKUP_ROLE","ROL/DD-MM-YYYY/XXXX","Role Master code reference",260);
        ensureReferenceFormat("REF_LOOKUP_DISCOUNT","DSC/DD-MM-YYYY/XXXX","Discount Master code reference",270);
        ensureReferenceFormat("REF_LOOKUP_GST_TYPE","GTP/DD-MM-YYYY/XXXX","GST Type Master code reference",280);
        ensureReferenceFormat("REF_LOOKUP_TRANSPORTER","TRN/DD-MM-YYYY/XXXX","Transporter Master code reference",290);
        ensureReferenceFormat("REF_LOOKUP_PAYMENT_TERMS","PTM/DD-MM-YYYY/XXXX","Payment Terms Master code reference",300);
        ensureReferenceFormat("REF_LOOKUP_CHARGES","CHG/DD-MM-YYYY/XXXX","Charges Master code reference",310);
        ensureReferenceFormat("REF_LOOKUP_PAYMENT_MODE","PMD/DD-MM-YYYY/XXXX","Payment Mode Master code reference",320);
        ensureReferenceFormat("REF_LOOKUP_EXPENSE_CATEGORY","EXC/DD-MM-YYYY/XXXX","Expense Category Master code reference",330);
        ensureReferenceFormat("REF_LOOKUP_BANK_ACCOUNT","BNK/DD-MM-YYYY/XXXX","Bank Account Master code reference",340);
        ensureReferenceFormat("REF_LOOKUP_ACCOUNT_TYPE","ACT/DD-MM-YYYY/XXXX","Account Type Master code reference",345);
        ensureReferenceFormat("REF_LOOKUP_QUOTATION_SOURCE","QTS/DD-MM-YYYY/XXXX","Quotation Source Master code reference",350);
        ensureReferenceFormat("REF_LOOKUP_REFERENCE_FORMAT","RFM/DD-MM-YYYY/XXXX","Reference Format Master code reference",360);
        ensureReferenceFormat("REF_PAYMENT","PRF/DD-MM-YYYY/XXXX","Payment settlement reference (Sales & Purchase)",91);
        ensureReferenceFormat("REF_CREDIT_NOTE","CN/DD-MM-YYYY/XXXX","Sales Credit Note reference",45);
        ensureReferenceFormat("REF_DEBIT_NOTE","DN/DD-MM-YYYY/XXXX","Purchase Debit Note reference",55);
        ensureReferenceFormat("REF_LOOKUP_BUSINESS_TYPE","BUS/DD-MM-YYYY/XXXX","Business Type Master code reference",365);
        ensureReferenceFormat("REF_LOOKUP_INDUSTRY","IND/DD-MM-YYYY/XXXX","Industry Master code reference",370);
        ensureReferenceFormat("REF_LOOKUP_CURRENCY","CCY/DD-MM-YYYY/XXXX","Currency Master code reference",375);
        ensureReferenceFormat("REF_LOOKUP_TIME_ZONE","TMZ/DD-MM-YYYY/XXXX","Time Zone Master code reference",380);
        ensureReferenceFormat("REF_LOOKUP_DATE_FORMAT","DTF/DD-MM-YYYY/XXXX","Date Format Master code reference",385);
        ensureReferenceFormat("REF_LOOKUP_TIME_FORMAT","TMF/DD-MM-YYYY/XXXX","Time Format Master code reference",390);
        ensureReferenceFormat("REF_LOOKUP_REFERENCE_SCHEME","SCH/DD-MM-YYYY/XXXX","Reference Scheme Master code reference",395);
        ensureReferenceFormat("REF_LOOKUP_CREDIT_NOTE_REASON","CNR/DD-MM-YYYY/XXXX","Credit Note Reason Master code reference",400);
        ensureReferenceFormat("REF_LOOKUP_DEBIT_NOTE_REASON","DNR/DD-MM-YYYY/XXXX","Debit Note Reason Master code reference",405);
        ensureReferenceFormat("REF_LOOKUP_SUPERADMIN_ACCESS","SAA/DD-MM-YYYY/XXXX","SuperAdmin Access Master code reference",410);
        ensureProtectedSystemRoles();
    }

    private void ensureProtectedSystemRoles() {
        try {
            entityManager.createNativeQuery(
                    "UPDATE lookup_master SET is_active = 1 WHERE UPPER(TRIM(lookup_type)) = 'ROLE' " +
                    "AND (UPPER(REPLACE(TRIM(lookup_value), '_', ' ')) IN ('ADMIN', 'SUPER ADMIN') " +
                    "OR UPPER(REPLACE(TRIM(lookup_code), '_', ' ')) IN ('ADMIN', 'SUPER ADMIN'))"
            ).executeUpdate();
        } catch (Exception ignored) {}
    }

    private void ensureCategory(String code,String name,String description,int order){
        // Startup assurance resolves only the requested category code/name.
        if(resolveCanonicalCategoryByCode(code)!=null) return;
        MasterCategoryEntity e=new MasterCategoryEntity();e.setCategoryCode(code);e.setCategoryName(name);e.setDescription(description);e.setDisplayOrder(order);e.setActive(1);categories.save(e);
    }


    private void ensureReferenceFormat(String lookupCode,String value,String description,int order){
        MasterCategoryEntity category=categories.findByCategoryCode("REFERENCE_FORMAT").orElse(null);
        if(category==null) return;
        boolean exists=lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(category.getCategoryName()).stream()
            .anyMatch(row->row.getLookupCode()!=null&&(row.getLookupCode().equalsIgnoreCase(lookupCode)
                || ("REF_JOURNAL".equalsIgnoreCase(lookupCode) && ("JOURNAL_VOUCHER".equalsIgnoreCase(row.getLookupCode()) || "JOURNAL".equalsIgnoreCase(row.getLookupCode())))));
        if(exists) return;
        LookupEntity row=new LookupEntity();row.setLookupType(category.getCategoryName());row.setLookupCode(lookupCode);row.setLookupValue(value);
        row.setDescription(description);row.setDisplayOrder(order);row.setActive(1);lookups.save(row);
    }

    private void ensureLookupValueByCategoryCode(String categoryCode,String lookupCode,String lookupValue,String description,int order){
        MasterCategoryEntity category=resolveCanonicalCategoryByCode(categoryCode);
        if(category==null||category.getCategoryName()==null||category.getCategoryName().isBlank()) return;
        String lookupType=category.getCategoryName();
        boolean exists=lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(lookupType).stream()
            .anyMatch(row->(row.getLookupCode()!=null&&row.getLookupCode().equalsIgnoreCase(lookupCode))
                ||(row.getLookupValue()!=null&&row.getLookupValue().equalsIgnoreCase(lookupValue)));
        if(exists) return;
        LookupEntity row=new LookupEntity();row.setLookupType(lookupType);row.setLookupCode(lookupCode);row.setLookupValue(lookupValue);
        row.setDescription(description);row.setDisplayOrder(order);row.setActive(1);lookups.save(row);
    }
    @Transactional(readOnly = true)
    public List<MasterDtos.PartyDto> parties(String type) {
        requirePartyAccess(type);
        return parties.findByPartyTypeOrderByNameAsc(normal(type)).stream().map(this::partyDto).toList();
    }

    @Transactional(readOnly = true)
    public List<MasterDtos.PartyDto> searchParties(String type, String query, int limit) {
        requirePartyAccess(type);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return parties.searchActive(normal(type), query == null ? "" : query.trim(), PageRequest.of(0, safeLimit))
            .stream().map(this::partyDto).toList();
    }

    @Transactional
    public MasterDtos.PartyDto saveParty(MasterDtos.PartyDto d) {
        requirePartyPermission(d == null ? null : d.partyType(), "CREATE");
        PartyEntity e = new PartyEntity();
        copy(d, e, true);
        if (e.getPartyCode() == null || e.getPartyCode().isBlank()) e.setPartyCode(allocatePartyCode(e.getPartyType()));
        e = parties.saveAndFlush(e);
        audit.logChanges("PARTY", e.getId(), "CREATED", e.getPartyType() + " " + e.getPartyCode(), List.of(
            new AuditService.Change("Party Type", null, e.getPartyType()),
            new AuditService.Change("Party Code", null, e.getPartyCode()),
            new AuditService.Change("Name", null, e.getName()),
            new AuditService.Change("Phone", null, e.getPhone()),
            new AuditService.Change("Email", null, e.getEmail()),
            new AuditService.Change("GSTIN", null, e.getGstin()),
            new AuditService.Change("Address", null, e.getAddress()),
            new AuditService.Change("Active", null, (e.getActive()==null||e.getActive()!=0)?"Yes":"No")));
        return partyDto(e);
    }

    @Transactional
    public MasterDtos.PartyDto updateParty(MasterDtos.PartyDto d) {
        PartyEntity e = parties.findById(req(d.id(), "Party id")).orElseThrow(() -> new IllegalArgumentException("Party not found"));
        requirePartyPermission(e.getPartyType(), "EDIT");
        requirePartyPermission(d.partyType(), "EDIT");
        assertVersion(d.rowVersion(), e.getRowVersion(), "Party " + e.getPartyCode());
        List<AuditService.Change> changes = List.of(
            new AuditService.Change("Name", e.getName(), d.name()),
            new AuditService.Change("Contact Person", e.getContactPerson(), d.contactPerson()),
            new AuditService.Change("Phone", e.getPhone(), d.phone()),
            new AuditService.Change("Email", e.getEmail(), d.email()),
            new AuditService.Change("GSTIN", e.getGstin(), d.gstin()),
            new AuditService.Change("Address", e.getAddress(), d.address()),
            new AuditService.Change("Opening Balance", String.valueOf(n(e.getOpeningBalance())), String.valueOf(d.openingBalance())),
            new AuditService.Change("Active", (e.getActive()==null||e.getActive()!=0)?"Yes":"No", d.active()?"Yes":"No"));
        copy(d, e, false);
        e = parties.saveAndFlush(e);
        if ("CUSTOMER".equalsIgnoreCase(e.getPartyType())) {
            entityManager.createNativeQuery("UPDATE sales_header SET customer_phone_snapshot = :phone, customer_email_snapshot = :email WHERE customer_id = :id")
                    .setParameter("phone", e.getPhone())
                    .setParameter("email", e.getEmail())
                    .setParameter("id", e.getId())
                    .executeUpdate();
        } else if ("SUPPLIER".equalsIgnoreCase(e.getPartyType())) {
            entityManager.createNativeQuery("UPDATE purchase_header SET supplier_phone_snapshot = :phone, supplier_email_snapshot = :email WHERE supplier_id = :id")
                    .setParameter("phone", e.getPhone())
                    .setParameter("email", e.getEmail())
                    .setParameter("id", e.getId())
                    .executeUpdate();
        }
        audit.logChanges("PARTY", e.getId(), "UPDATED", e.getPartyType() + " " + e.getPartyCode(), changes);
        return partyDto(e);
    }

    @Transactional
    public void deleteParty(int id, long rowVersion) {
        PartyEntity e = parties.findById(id).orElseThrow(() -> new IllegalArgumentException("Party not found"));
        requirePartyPermission(e.getPartyType(), "DELETE");
        assertVersion(rowVersion, e.getRowVersion(), "Party " + e.getPartyCode());
        List<String> usages = partyDeleteUsages(e.getId());
        if (!usages.isEmpty()) {
            throw new IllegalStateException("This " + e.getPartyType().toLowerCase(Locale.ROOT) + " cannot be deleted because it is used by ERP transactions (" + String.join(", ", usages) + "). Edit the party and mark it Inactive instead so historical documents remain valid.");
        }
        try {
            parties.delete(e);
            parties.flush();
        } catch (org.springframework.dao.DataIntegrityViolationException dive) {
            throw new IllegalStateException("This " + e.getPartyType().toLowerCase(Locale.ROOT) + " cannot be deleted because it is linked to transactions in the ERP. Mark the party Inactive instead so historical documents remain valid.", dive);
        }
        audit.log("PARTY", e.getId(), "DELETED", e.getPartyType() + " " + e.getPartyCode());
    }

    private List<String> partyDeleteUsages(int partyId) {
        List<String> usages = new ArrayList<>();
        addPartyUsage(usages, "sales_header", "customer_id", partyId, "Sales");
        addPartyUsage(usages, "purchase_header", "supplier_id", partyId, "Purchases");
        addPartyUsage(usages, "quotation_header", "customer_id", partyId, "Quotations");
        addPartyUsage(usages, "return_register", "party_id", partyId, "Returns");
        addPartyUsage(usages, "finance_register", "party_id", partyId, "Finance");
        return List.copyOf(usages);
    }

    private void addPartyUsage(List<String> usages, String table, String column, int partyId, String label) {
        Number count = (Number) entityManager.createNativeQuery("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = :partyId")
            .setParameter("partyId", partyId).getSingleResult();
        long total = count == null ? 0L : count.longValue();
        if (total > 0) usages.add(label + " " + total);
    }

    @Transactional(readOnly = true)
    public boolean partyExists(String code) {
        return parties.existsByPartyCode(code);
    }



    @Transactional(readOnly = true)
    public String nextPartyCode(String type) {
        requirePartyAccess(type);
        return previewPartyCode(type);
    }

    private String previewPartyCode(String type) {
        String t = normal(type);
        String key = "CUSTOMER".equals(t) ? "REF_CUSTOMER" : "REF_SUPPLIER";
        String fallback = "CUSTOMER".equals(t) ? "CUS/DD-MM-YYYY/XXXX" : "SUP/DD-MM-YYYY/XXXX";
        List<String> existing = parties.findByPartyTypeOrderByNameAsc(t).stream().map(PartyEntity::getPartyCode).filter(Objects::nonNull).toList();
        return referenceNumbers.previewConfiguredReference(key, fallback, existing);
    }

    private String allocatePartyCode(String type) {
        String t = normal(type);
        String key = "CUSTOMER".equals(t) ? "REF_CUSTOMER" : "REF_SUPPLIER";
        String fallback = "CUSTOMER".equals(t) ? "CUS/DD-MM-YYYY/XXXX" : "SUP/DD-MM-YYYY/XXXX";
        List<String> existing = parties.findByPartyTypeOrderByNameAsc(t).stream().map(PartyEntity::getPartyCode).filter(Objects::nonNull).toList();
        return referenceNumbers.nextConfiguredReference(key, fallback, existing);
    }

    private void requirePartyAccess(String type) {
        String normalized = normal(type);
        if (!Set.of("CUSTOMER", "SUPPLIER").contains(normalized)) throw new IllegalArgumentException("Party type must be CUSTOMER or SUPPLIER");
        if ("CUSTOMER".equals(normalized)) CurrentUser.requirePermission("CUSTOMERS.VIEW", "Customer access");
        else CurrentUser.requirePermission("SUPPLIERS.VIEW", "Supplier access");
    }

    private void requirePartyPermission(String type, String action) {
        String normalized = normal(type);
        if (!Set.of("CUSTOMER", "SUPPLIER").contains(normalized)) throw new IllegalArgumentException("Party type must be CUSTOMER or SUPPLIER");
        String prefix = "CUSTOMER".equals(normalized) ? "CUSTOMERS" : "SUPPLIERS";
        CurrentUser.requirePermission(prefix + "." + action, action + " " + normalized.toLowerCase(Locale.ROOT));
    }

    @Transactional(readOnly = true)
    public List<MasterDtos.ItemDto> items() {
        CurrentUser.requirePermission("INVENTORY.VIEW", "View items");
        return items.findAllByOrderByItemCodeAsc()
            .stream()
            .map(this::itemDto)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<MasterDtos.ItemDto> searchItems(String query, int limit) {
        CurrentUser.requirePermission("INVENTORY.VIEW", "Search items");
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return items.searchActive(query == null ? "" : query.trim(), PageRequest.of(0, safeLimit))
            .stream().map(this::itemDto).toList();
    }

    public List<MasterDtos.ItemDto> itemsByCodes(Collection<String> codes) {
        CurrentUser.requirePermission("INVENTORY.VIEW", "Load item details");
        if(codes==null||codes.isEmpty())return List.of();
        LinkedHashSet<String> clean=new LinkedHashSet<>();
        for(String code:codes)if(code!=null&&!code.isBlank())clean.add(code.trim());
        if(clean.isEmpty())return List.of();
        if(clean.size()>250)throw new IllegalArgumentException("A maximum of 250 item codes can be loaded at once.");
        Map<String,Integer> order=new HashMap<>();int pos=0;for(String code:clean)order.put(code.toUpperCase(Locale.ROOT),pos++);
        return items.findByItemCodeIn(clean).stream().sorted(Comparator.comparingInt(e->order.getOrDefault(Objects.toString(e.getItemCode(),"").toUpperCase(Locale.ROOT),Integer.MAX_VALUE))).map(this::itemDto).toList();
    }

    @Transactional(readOnly = true)
    public MasterDtos.SalesEntryBootstrap salesEntryBootstrap() {
        return new MasterDtos.SalesEntryBootstrap(
            valuesByCategoryCode("PAYMENT_TERMS"),
            valuesByCategoryCode("CHARGES"),
            valuesByCategoryCode("GST_TYPE"),
            lookupsByCategoryCode("TRANSPORTER"),
            searchParties("CUSTOMER", "", 40)
        );
    }


    @Transactional
    public MasterDtos.ItemDto saveItem(MasterDtos.ItemDto d) {
        CurrentUser.requirePermission("INVENTORY.CREATE", "Create item");
        ItemEntity e = new ItemEntity();
        copy(d, e, true);
        if (e.getItemCode() == null || e.getItemCode().isBlank()) {
            List<String> existing = items.findAll().stream().map(ItemEntity::getItemCode).filter(Objects::nonNull).toList();
            e.setItemCode(referenceNumbers.nextConfiguredReference("REF_ITEM", "ITM/DD-MM-YYYY/XXXX", existing));
        }
        e = items.saveAndFlush(e);
        audit.logChanges("ITEM", e.getId(), "CREATED", e.getItemCode(), List.of(
            new AuditService.Change("Item Code", null, e.getItemCode()),
            new AuditService.Change("Description", null, e.getDescription()),
            new AuditService.Change("Category", null, e.getCategory()),
            new AuditService.Change("Unit", null, e.getUnit()),
            new AuditService.Change("HSN", null, e.getHsn()),
            new AuditService.Change("GST %", null, String.valueOf(n(e.getGst()))),
            new AuditService.Change("Selling Price", null, String.valueOf(n(e.getSellingPrice()))),
            new AuditService.Change("Opening Stock", null, String.valueOf(n(e.getOpeningStock())))));
        return itemDto(e);
    }

    @Transactional
    public MasterDtos.ItemDto updateItem(MasterDtos.ItemDto d) {
        CurrentUser.requirePermission("INVENTORY.EDIT", "Edit item");
        ItemEntity e = items.findByItemCodeForUpdate(d.itemCode()).orElseThrow(() -> new IllegalArgumentException("Item not found"));
        assertVersion(d.rowVersion(), e.getRowVersion(), "Item " + e.getItemCode());
        if (Math.abs(d.openingStock() - n(e.getOpeningStock())) > 0.0001)
            throw new IllegalArgumentException("Opening Stock is fixed after item creation. Use Stock Adjustment to change inventory quantity.");
        List<AuditService.Change> changes = List.of(
            new AuditService.Change("Description", e.getDescription(), d.description()),
            new AuditService.Change("Category", e.getCategory(), d.category()),
            new AuditService.Change("Brand", e.getBrand(), d.brand()),
            new AuditService.Change("Material", e.getMaterial(), d.material()),
            new AuditService.Change("Size", e.getSize(), d.size()),
            new AuditService.Change("Unit", e.getUnit(), d.unit()),
            new AuditService.Change("HSN", e.getHsn(), d.hsn()),
            new AuditService.Change("GST %", String.valueOf(n(e.getGst())), String.valueOf(d.gst())),
            new AuditService.Change("Discount %", String.valueOf(n(e.getDiscountPercent())), String.valueOf(d.discountPercent())),
            new AuditService.Change("Purchase Price", String.valueOf(n(e.getPurchasePrice())), String.valueOf(d.purchasePrice())),
            new AuditService.Change("Selling Price", String.valueOf(n(e.getSellingPrice())), String.valueOf(d.sellingPrice())),
            new AuditService.Change("Minimum Stock", String.valueOf(n(e.getMinimumStock())), String.valueOf(d.minimumStock())),
            new AuditService.Change("Location", e.getLocation(), d.location()),
            new AuditService.Change("Remarks", e.getRemarks(), d.remarks()));
        copy(d, e, false);
        e = items.saveAndFlush(e);
        audit.logChanges("ITEM", e.getId(), "UPDATED", e.getItemCode(), changes);
        return itemDto(e);
    }

    @Transactional
    public void deleteItem(String code, long rowVersion) {
        CurrentUser.requirePermission("INVENTORY.DELETE", "Delete item");
        ItemEntity e = items.findByItemCodeForUpdate(code).orElseThrow(() -> new IllegalArgumentException("Item not found"));
        assertVersion(rowVersion, e.getRowVersion(), "Item " + e.getItemCode());
        List<String> usages = new ArrayList<>(itemDeleteUsages(code));
        double stock = e.getOpeningStock() == null ? 0.0 : e.getOpeningStock();
        if (Math.abs(stock) > 0.0001) usages.add("Current inventory balance");
        if (!usages.isEmpty()) throw new IllegalStateException("Item cannot be deleted while it has stock or is referenced by ERP transactions.");
        items.delete(e);
        items.flush();
        audit.log("ITEM", e.getId(), "DELETED", e.getItemCode());
    }

    @Transactional(readOnly = true)
    public boolean itemExists(String code) {
        return items.existsByItemCode(code);
    }

    @Transactional(readOnly = true)
    public MasterDtos.ItemBulkDeleteValidation validateBulkDeleteItems(List<String> requestedCodes) {
        CurrentUser.requirePermission("INVENTORY.DELETE", "Validate item deletion");
        List<String> codes = normalizeItemCodes(requestedCodes);
        if (codes.isEmpty()) throw new IllegalArgumentException("Select at least one item to delete.");
        List<MasterDtos.ItemDeleteIssue> issues = new ArrayList<>();
        for (String code : codes) {
            ItemEntity item = items.findByItemCode(code).orElse(null);
            if (item == null) {
                issues.add(new MasterDtos.ItemDeleteIssue(code, code, List.of("Item no longer exists. Refresh Item Master and try again.")));
                continue;
            }
            List<String> usages = new ArrayList<>(itemDeleteUsages(code));
            double stock = item.getOpeningStock() == null ? 0.0 : item.getOpeningStock();
            if (Math.abs(stock) > 0.0001) {
                usages.add("Current inventory balance (stock " + stock + ")");
            }
            if (!usages.isEmpty()) {
                issues.add(new MasterDtos.ItemDeleteIssue(code, Objects.toString(item.getDescription(), code), List.copyOf(usages)));
            }
        }
        return new MasterDtos.ItemBulkDeleteValidation(issues.isEmpty(), codes.size(), List.copyOf(issues));
    }

    @Transactional
    public int bulkDeleteItems(List<String> requestedCodes) {
        CurrentUser.requirePermission("INVENTORY.DELETE", "Delete items");
        List<String> codes = normalizeItemCodes(requestedCodes);
        MasterDtos.ItemBulkDeleteValidation validation = validateBulkDeleteItems(codes);
        if (!validation.valid()) {
            throw new IllegalStateException("Bulk delete blocked because one or more selected items are referenced by ERP transactions.");
        }
        int deleted = 0;
        for (String code : codes) {
            ItemEntity item = items.findByItemCodeForUpdate(code).orElseThrow(() -> new IllegalStateException("Item changed during bulk delete: " + code));
            List<String> usages = new ArrayList<>(itemDeleteUsages(code));
            double stock = item.getOpeningStock() == null ? 0.0 : item.getOpeningStock();
            if (Math.abs(stock) > 0.0001) usages.add("Current inventory balance");
            if (!usages.isEmpty()) throw new IllegalStateException("Bulk delete stopped because item " + code + " changed or became referenced. Nothing was deleted.");
            Integer deletedId = item.getId();
            items.delete(item);
            audit.log("ITEM", deletedId, "DELETED", code + " • bulk delete");
            deleted++;
        }
        items.flush();
        return deleted;
    }

    private List<String> normalizeItemCodes(List<String> requestedCodes) {
        if (requestedCodes == null) return List.of();
        return requestedCodes.stream()
            .filter(Objects::nonNull)
            .map(String::trim)
            .filter(v -> !v.isBlank())
            .distinct()
            .toList();
    }

    private List<String> itemDeleteUsages(String code) {
        List<String> usages = new ArrayList<>();
        addItemUsage(usages, "sales_line", code, "Sales invoices");
        addItemUsage(usages, "purchase_line", code, "Purchase invoices");
        addItemUsage(usages, "quotation_line", code, "Quotations");
        addItemUsage(usages, "return_register", code, "Sales/Purchase returns");
        addItemUsage(usages, "stock_adjustment", code, "Stock adjustment history");
        return List.copyOf(usages);
    }

    private void addItemUsage(List<String> usages, String table, String code, String label) {
        Number count = (Number) entityManager.createNativeQuery("SELECT COUNT(*) FROM " + table + " WHERE item_code = :code")
            .setParameter("code", code)
            .getSingleResult();
        long total = count == null ? 0L : count.longValue();
        if (total > 0) usages.add(label + " (" + total + ")");
    }

    @Transactional(readOnly = true)
    public String nextItemCode() {
        List<String> existing = items.findAll().stream().map(ItemEntity::getItemCode).filter(Objects::nonNull).toList();
        return referenceNumbers.previewConfiguredReference("REF_ITEM", "ITM/DD-MM-YYYY/XXXX", existing);
    }

    @Transactional(readOnly = true)
    public List<MasterDtos.LookupDto> lookups(String type) {
        requireSuperAdminIfRestrictedCategory(type);
        MasterCategoryEntity cat = resolveCanonicalCategoryByCode(type);
        if (cat != null) {
            requireSuperAdminIfRestrictedCategory(cat.getCategoryCode());
            Set<String> matchTypes = new HashSet<>();
            matchTypes.add(normal(type));
            if (cat.getCategoryName() != null) matchTypes.add(normal(cat.getCategoryName()));
            if (cat.getCategoryCode() != null) matchTypes.add(normal(cat.getCategoryCode()));
            return lookups.findAll().stream()
                .filter(l -> l.getLookupType() != null && matchTypes.contains(normal(l.getLookupType())))
                .sorted(Comparator.comparing((LookupEntity l) -> l.getDisplayOrder() == null ? 0 : l.getDisplayOrder())
                    .thenComparing(l -> l.getLookupValue() == null ? "" : l.getLookupValue()))
                .map(this::lookupDto)
                .toList();
        }
        return lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(type).stream().map(this::lookupDto).toList();
    }

    @Transactional(readOnly = true)
    public List<String> values(String type) {
        requireSuperAdminIfRestrictedCategory(type);
        MasterCategoryEntity cat = resolveCanonicalCategoryByCode(type);
        if (cat != null) {
            requireSuperAdminIfRestrictedCategory(cat.getCategoryCode());
            Set<String> matchTypes = new HashSet<>();
            matchTypes.add(normal(type));
            if (cat.getCategoryName() != null) matchTypes.add(normal(cat.getCategoryName()));
            if (cat.getCategoryCode() != null) matchTypes.add(normal(cat.getCategoryCode()));
            return lookups.findAll().stream()
                .filter(l -> l.getLookupType() != null && matchTypes.contains(normal(l.getLookupType()))
                        && (l.getActive() == null || l.getActive() != 0))
                .sorted(Comparator.comparing((LookupEntity l) -> l.getDisplayOrder() == null ? 0 : l.getDisplayOrder())
                    .thenComparing(l -> l.getLookupValue() == null ? "" : l.getLookupValue()))
                .map(LookupEntity::getLookupValue)
                .toList();
        }
        return lookups.findByLookupTypeAndActiveTrueOrderByDisplayOrderAscLookupValueAsc(type).stream().map(LookupEntity::getLookupValue).toList();
    }

    @Transactional(readOnly = true)
    public List<String> valuesByCategoryCode(String code) {
        requireSuperAdminIfRestrictedCategory(code);
        MasterCategoryEntity c = resolveCategoryByCode(code);
        return c == null ? List.of() : values(c.getCategoryName());
    }

    @Transactional(readOnly = true)
    public Map<String,String> referenceFormats() {
        LinkedHashMap<String,String> result = new LinkedHashMap<>();
        for (MasterDtos.LookupDto row : lookupsByCategoryCode("REFERENCE_FORMAT")) {
            if (row.active() && row.lookupCode() != null && !row.lookupCode().isBlank()
                    && row.lookupValue() != null && !row.lookupValue().isBlank()) {
                result.put(row.lookupCode().trim().toUpperCase(Locale.ROOT), row.lookupValue().trim());
            }
        }
        return Collections.unmodifiableMap(result);
    }

    @Transactional
    public Map<String,String> syncAllDocumentReferenceFormats(String pattern, String delimiter, String seqWidth) {
        String pat = (pattern == null || pattern.isBlank()) ? "DD-MM-YYYY" : pattern.trim();
        String delim = (delimiter == null || delimiter.isBlank()) ? "/" : delimiter.trim();
        
        String seq;
        if (seqWidth == null || seqWidth.isBlank()) {
            seq = "XXXX";
        } else if (seqWidth.trim().matches("\\d+")) {
            int w = Math.max(2, Math.min(10, Integer.parseInt(seqWidth.trim())));
            seq = "X".repeat(w);
        } else if (seqWidth.trim().toUpperCase(Locale.ROOT).matches("X+")) {
            seq = seqWidth.trim().toUpperCase(Locale.ROOT);
        } else {
            seq = "XXXX";
        }

        Map<String, String> prefixMap = new LinkedHashMap<>();
        // 1. Transaction & Document Formats
        prefixMap.put("REF_SALES", "IN");
        prefixMap.put("REF_PURCHASE", "PUR");
        prefixMap.put("REF_QUOTATION", "QT");
        prefixMap.put("REF_ENQUIRY", "ENQ");
        prefixMap.put("REF_FEEDBACK", "FBK");
        prefixMap.put("REF_SALES_RETURN", "SRT");
        prefixMap.put("REF_PURCHASE_RETURN", "PRT");
        prefixMap.put("REF_FINANCE_VOUCHER", "VCH");
        prefixMap.put("REF_BANK_ENTRY", "BE");
        prefixMap.put("REF_BANK_EXPENSE", "EXP");
        prefixMap.put("REF_JOURNAL", "JV");
        prefixMap.put("REF_PURCHASE_RECON", "PRC");
        prefixMap.put("REF_RECON_SUPPLIER", "RSP");
        prefixMap.put("REF_BANK_STATEMENT", "BST");

        // 2. Core Master Entity Formats
        prefixMap.put("REF_CUSTOMER", "CUS");
        prefixMap.put("REF_SUPPLIER", "SUP");
        prefixMap.put("REF_ITEM", "ITM");

        // 3. Master Lookup Reference Formats
        prefixMap.put("REF_LOOKUP_CATEGORY", "CAT");
        prefixMap.put("REF_LOOKUP_UNIT", "UNT");
        prefixMap.put("REF_LOOKUP_MATERIAL", "MAT");
        prefixMap.put("REF_LOOKUP_BRAND", "BRD");
        prefixMap.put("REF_LOOKUP_GST", "GST");
        prefixMap.put("REF_LOOKUP_ROLE", "ROL");
        prefixMap.put("REF_LOOKUP_DISCOUNT", "DSC");
        prefixMap.put("REF_LOOKUP_GST_TYPE", "GTP");
        prefixMap.put("REF_LOOKUP_TRANSPORTER", "TRN");
        prefixMap.put("REF_LOOKUP_PAYMENT_TERMS", "PTM");
        prefixMap.put("REF_LOOKUP_CHARGES", "CHG");
        prefixMap.put("REF_LOOKUP_PAYMENT_MODE", "PMD");
        prefixMap.put("REF_LOOKUP_EXPENSE_CATEGORY", "EXC");
        prefixMap.put("REF_LOOKUP_BANK_ACCOUNT", "BNK");
        prefixMap.put("REF_LOOKUP_QUOTATION_SOURCE", "QTS");
        prefixMap.put("REF_LOOKUP_REFERENCE_FORMAT", "RFM");
        prefixMap.put("REF_LOOKUP_ACCOUNT_TYPE", "ACT");
        prefixMap.put("REF_PAYMENT", "PRF");
        prefixMap.put("REF_CREDIT_NOTE", "CN");
        prefixMap.put("REF_DEBIT_NOTE", "DN");
        prefixMap.put("REF_LOOKUP_BUSINESS_TYPE", "BUS");
        prefixMap.put("REF_LOOKUP_INDUSTRY", "IND");
        prefixMap.put("REF_LOOKUP_CURRENCY", "CCY");
        prefixMap.put("REF_LOOKUP_TIME_ZONE", "TMZ");
        prefixMap.put("REF_LOOKUP_DATE_FORMAT", "DTF");
        prefixMap.put("REF_LOOKUP_TIME_FORMAT", "TMF");
        prefixMap.put("REF_LOOKUP_REFERENCE_SCHEME", "SCH");
        prefixMap.put("REF_LOOKUP_CREDIT_NOTE_REASON", "CNR");
        prefixMap.put("REF_LOOKUP_DEBIT_NOTE_REASON", "DNR");
        prefixMap.put("REF_LOOKUP_SUPERADMIN_ACCESS", "SAA");

        MasterCategoryEntity category = categories.findByCategoryCode("REFERENCE_FORMAT").orElse(null);
        if (category != null) {
            List<LookupEntity> all = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(category.getCategoryName());
            for (LookupEntity row : all) {
                if (row == null || !Boolean.TRUE.equals(row.getActive())) continue;
                String code = row.getLookupCode() != null ? row.getLookupCode().trim().toUpperCase(Locale.ROOT) : "";
                if ("JOURNAL_VOUCHER".equals(code) || "JOURNAL".equals(code)) code = "REF_JOURNAL";

                String prefix = prefixMap.get(code);
                if (prefix == null || prefix.isBlank()) {
                    // Dynamic fallback: extract prefix from existing value
                    String curVal = row.getLookupValue();
                    if (curVal != null && curVal.contains("/")) {
                        prefix = curVal.substring(0, curVal.indexOf('/'));
                    } else if (curVal != null && curVal.contains("-")) {
                        prefix = curVal.substring(0, curVal.indexOf('-'));
                    } else if (curVal != null && curVal.matches("^[A-Za-z]+.*")) {
                        prefix = curVal.replaceAll("[^A-Za-z].*", "");
                    } else if (code.startsWith("REF_LOOKUP_")) {
                        prefix = code.substring("REF_LOOKUP_".length());
                        if (prefix.length() > 3) prefix = prefix.substring(0, 3);
                    } else if (code.startsWith("REF_")) {
                        prefix = code.substring("REF_".length());
                        if (prefix.length() > 3) prefix = prefix.substring(0, 3);
                    }
                }

                if (prefix != null && !prefix.isBlank()) {
                    prefix = prefix.trim().toUpperCase(Locale.ROOT);
                    String newFormat;
                    if ("NONE".equalsIgnoreCase(pat)) {
                        newFormat = prefix + delim + seq;
                    } else {
                        newFormat = prefix + delim + pat + delim + seq;
                    }
                    try {
                        ReferenceFormatRules.requireValidFormat(newFormat);
                        row.setLookupValue(newFormat);
                        lookups.save(row);
                    } catch (Exception ex) {
                        System.err.println("Skipping format synchronization for " + code + ": " + ex.getMessage());
                    }
                }
            }
        }
        return referenceFormats();
    }

    @Transactional(readOnly = true)
    public List<MasterDtos.LookupDto> lookupsByCategoryCode(String code) {
        requireSuperAdminIfRestrictedCategory(code);
        MasterCategoryEntity c = resolveCategoryByCode(code);
        return c == null ? List.of() :
            lookups.findByLookupTypeAndActiveTrueOrderByDisplayOrderAscLookupValueAsc(c.getCategoryName())
                .stream().map(this::lookupDto).toList();
    }

    /** Resolve a current Master code or a v9.0.49 legacy alias (for example GEN014 -> MAT001). */
    @Transactional(readOnly = true)
    public MasterDtos.LookupCodeResolution resolveLookupCode(String type, String code) {
        requireSuperAdminIfRestrictedCategory(type);
        String requestedType = normal(type);
        String requestedCode = normal(code);
        if (requestedType.isBlank() || requestedCode.isBlank())
            return new MasterDtos.LookupCodeResolution(requestedCode, requestedCode, false);

        LookupEntity current = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(requestedType).stream()
                .filter(row -> requestedCode.equals(normal(row.getLookupCode())))
                .findFirst().orElse(null);
        if (current != null)
            return new MasterDtos.LookupCodeResolution(requestedCode, normal(current.getLookupCode()), false);

        @SuppressWarnings("unchecked")
        List<Object[]> aliases = entityManager.createNativeQuery(
                        "select lm.lookup_code,a.alias_code from lookup_code_alias a join lookup_master lm on lm.id=a.lookup_id " +
                        "where upper(trim(a.lookup_type))=upper(trim(:type)) and upper(trim(a.alias_code))=upper(trim(:code)) order by a.id limit 1")
                .setParameter("type", requestedType).setParameter("code", requestedCode).getResultList();
        if (aliases.isEmpty()) return new MasterDtos.LookupCodeResolution(requestedCode, requestedCode, false);
        String canonical = aliases.getFirst()[0] == null ? requestedCode : normal(String.valueOf(aliases.getFirst()[0]));
        return new MasterDtos.LookupCodeResolution(requestedCode, canonical, true);
    }

    @Transactional
    public MasterDtos.LookupDto saveLookup(MasterDtos.LookupDto d) {
        requireMasterMutation("CREATE");
        if (d != null) requireSuperAdminIfRestrictedCategory(d.lookupType());
        validateLookup(d);
        validateRoleLookup(d, null);
        requireActiveCategoryForActiveLookup(d.lookupType(), d.active());
        LookupEntity e = new LookupEntity();
        copy(d, e);
        if (e.getLookupCode() == null || e.getLookupCode().isBlank()) e.setLookupCode(allocateLookupCode(e.getLookupType()));
        e = lookups.saveAndFlush(e);
        audit.log("MASTER_LOOKUP", e.getId(), "CREATED", e.getLookupType() + " / " + e.getLookupValue());
        return lookupDto(e);
    }

    @Transactional
    public MasterDtos.LookupDto updateLookup(MasterDtos.LookupDto d) {
        requireMasterMutation("EDIT");
        if (d != null) requireSuperAdminIfRestrictedCategory(d.lookupType());
        validateLookup(d);
        LookupEntity e = lookups.findById(req(d.id(), "Lookup id")).orElseThrow(() -> new IllegalArgumentException("Lookup not found"));
        requireSuperAdminIfRestrictedCategory(e.getLookupType());
        assertVersion(d.rowVersion(), e.getRowVersion(), "Master value " + e.getLookupValue());
        validateRoleLookup(d, e);
        requireActiveCategoryForActiveLookup(d.lookupType(), d.active());
        List<AuditService.Change> auditChanges = new ArrayList<>();
        auditChanges.add(new AuditService.Change("Type", e.getLookupType(), normal(d.lookupType())));
        auditChanges.add(new AuditService.Change("Code", e.getLookupCode(), normal(d.lookupCode())));
        auditChanges.add(new AuditService.Change("Value", e.getLookupValue(), d.lookupValue()));
        auditChanges.add(new AuditService.Change("Description", e.getDescription(), d.description()));
        auditChanges.add(new AuditService.Change("Display Order", String.valueOf(e.getDisplayOrder() == null ? 0 : e.getDisplayOrder()), String.valueOf(d.displayOrder())));
        auditChanges.add(new AuditService.Change("Active", String.valueOf(e.getActive() == null || e.getActive() != 0), String.valueOf(d.active())));
        cascadeRoleValueRenameIfNeeded(e, d);
        copy(d, e);
        e = lookups.saveAndFlush(e);
        syncLookupAliases(e);
        audit.logChanges("MASTER_LOOKUP", e.getId(), "UPDATED", e.getLookupType() + " / " + e.getLookupValue(), auditChanges);
        return lookupDto(e);
    }

    private void requireActiveCategoryForActiveLookup(String type, boolean active) {
        if (!active) return;
        MasterCategoryEntity category = categories.findByCategoryName(type).orElse(null);
        if (category != null && !Objects.equals(category.getActive(), 1)) {
            throw new IllegalArgumentException("Master category '" + type + "' is inactive. Reactivate the category before activating or adding values.");
        }
    }

    @Transactional
    public void deleteLookup(int id, long rowVersion) {
        requireMasterMutation("DELETE");
        LookupEntity e = lookups.findById(id).orElseThrow(() -> new IllegalArgumentException("Lookup not found"));
        requireSuperAdminIfRestrictedCategory(e.getLookupType());
        assertVersion(rowVersion, e.getRowVersion(), "Master value " + e.getLookupValue());
        validateRoleDeactivation(e);
        // Master values are historical reference data. A user "delete" therefore retires the value
        // instead of physically removing it, whether or not the value has already been used.
        e.setActive(0);
        e = lookups.saveAndFlush(e);
        audit.log("MASTER_LOOKUP", e.getId(), "DEACTIVATED", e.getLookupType() + " / " + e.getLookupValue());
    }

    @Transactional
    public MasterDtos.LookupDto setLookupActive(int id, boolean active, long rowVersion) {
        requireMasterMutation("EDIT");
        LookupEntity e = lookups.findById(id).orElseThrow(() -> new IllegalArgumentException("Lookup not found"));
        requireSuperAdminIfRestrictedCategory(e.getLookupType());
        assertVersion(rowVersion, e.getRowVersion(), "Master value " + e.getLookupValue());
        if (!active) validateRoleDeactivation(e);
        requireActiveCategoryForActiveLookup(e.getLookupType(), active);
        e.setActive(active ? 1 : 0);
        e = lookups.saveAndFlush(e);
        audit.log("MASTER_LOOKUP", e.getId(), active ? "ACTIVATED" : "DEACTIVATED", e.getLookupType() + " / " + e.getLookupValue());
        return lookupDto(e);
    }

    @Transactional(readOnly = true)
    public String nextLookupCode(String type) {
        requireSuperAdminIfRestrictedCategory(type);
        LookupNumberingScope scope = lookupNumberingScope(type);
        List<String> existing = lookups.findByLookupTypeOrderByLookupCodeDesc(scope.lookupType()).stream()
                .map(LookupEntity::getLookupCode).filter(Objects::nonNull).toList();
        return referenceNumbers.previewConfiguredReference(scope.referenceKey(), scope.prefix() + "/DD-MM-YYYY/XXXX", existing);
    }

    private String allocateLookupCode(String type) {
        LookupNumberingScope scope = lookupNumberingScope(type);
        List<String> existing = lookups.findByLookupTypeOrderByLookupCodeDesc(scope.lookupType()).stream()
                .map(LookupEntity::getLookupCode).filter(Objects::nonNull).toList();
        return referenceNumbers.nextConfiguredReference(scope.referenceKey(), scope.prefix() + "/DD-MM-YYYY/XXXX", existing);
    }

    /**
     * Master lookup numbering is keyed by the immutable category_code, never the editable
     * category_name. This keeps preview/save on the same sequence after a Master category is
     * renamed and prevents unrelated Masters from sharing the legacy GEN counter.
     */
    private LookupNumberingScope lookupNumberingScope(String type) {
        String requested = normal(type);
        if (requested.isBlank()) throw new IllegalArgumentException("Lookup type is required");

        MasterCategoryEntity category = categories.findByCategoryName(requested).orElse(null);
        if (category == null) category = resolveCanonicalCategoryByCode(requested);

        String categoryCode = category == null ? code(requested) : normal(category.getCategoryCode());
        String lookupType = category == null ? requested : normal(category.getCategoryName());
        String prefix = lookupPrefix(categoryCode);
        return new LookupNumberingScope(categoryCode, lookupType, prefix);
    }

    private String lookupPrefix(String categoryCode) {
        return switch (normal(categoryCode)) {
            case "CATEGORY" -> "CAT";
            case "UNIT", "UOM" -> "UNT";
            case "MATERIAL" -> "MAT";
            case "BRAND" -> "BRD";
            case "GST" -> "GST";
            case "ROLE" -> "ROL";
            case "DISCOUNT" -> "DSC";
            case "GST_TYPE" -> "GTP";
            case "TRANSPORTER" -> "TRN";
            case "PAYMENT_TERMS" -> "PTM";
            case "CHARGES" -> "CHG";
            case "PAYMENT_MODE" -> "PMD";
            case "EXPENSE_CATEGORY" -> "EXC";
            case "BANK_ACCOUNT" -> "BNK";
            case "ACCOUNT_TYPE" -> "ACT";
            case "QUOTATION_SOURCE" -> "QTS";
            case "REFERENCE_FORMAT" -> "RFM";
            case "BUSINESS_TYPE" -> "BUS";
            case "INDUSTRY" -> "IND";
            case "CURRENCY" -> "CCY";
            case "TIME_ZONE", "TIMEZONE" -> "TMZ";
            case "DATE_FORMAT" -> "DTF";
            case "TIME_FORMAT" -> "TMF";
            case "REFERENCE_SCHEME" -> "SCH";
            case "CREDIT_NOTE_REASON" -> "CNR";
            case "DEBIT_NOTE_REASON" -> "DNR";
            case "SUPERADMIN_ACCESS" -> "SAA";
            default -> derivedMasterPrefix(categoryCode);
        };
    }

    private String derivedMasterPrefix(String categoryCode) {
        String compact = normal(categoryCode).replaceAll("[^A-Z0-9]", "");
        if (compact.isBlank()) return "MST";
        if (compact.length() >= 3) return compact.substring(0, 3);
        return (compact + "MST").substring(0, 3);
    }

    private record LookupNumberingScope(String categoryCode, String lookupType, String prefix) {
        String referenceKey() { return "REF_LOOKUP_" + categoryCode; }
    }

    @Transactional(readOnly = true)
    public List<MasterDtos.CategoryDto> categories() {
        Set<String> seenKeys = new HashSet<>();
        List<MasterCategoryEntity> unique = new ArrayList<>();
        boolean superAdmin = isSuperAdminActor();
        for (var c : categories.findAllByOrderByDisplayOrderAscCategoryNameAsc()) {
            if (Set.of("SALES_INVOICE_FORMAT","PURCHASE_INVOICE_FORMAT").contains(normal(c.getCategoryCode()))) continue;
            if (!superAdmin && isSuperAdminRestrictedCategory(c.getCategoryCode())) continue;
            String k = categoryKey(c.getCategoryCode());
            if (seenKeys.add(k)) {
                unique.add(c);
            }
        }
        return unique.stream()
            .map(c -> {
                long count = lookups.countByLookupType(c.getCategoryName());
                long activeCount = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(c.getCategoryName()).stream()
                    .filter(v -> v.getActive() == null || v.getActive() != 0).count();
                if (count == 0 && c.getCategoryCode() != null && !c.getCategoryCode().equalsIgnoreCase(c.getCategoryName())) {
                    long codeCount = lookups.countByLookupType(c.getCategoryCode());
                    if (codeCount > 0) {
                        count = codeCount;
                        activeCount = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(c.getCategoryCode()).stream()
                            .filter(v -> v.getActive() == null || v.getActive() != 0).count();
                    }
                }
                return categoryDto(c, count, activeCount);
            }).toList();
    }

    @Transactional
    public MasterDtos.CategoryDto addCategory(String name) {
        requireMasterMutation("CREATE");
        String n = normal(name), code = code(n);
        if (Set.of("SALES INVOICE FORMAT","PURCHASE INVOICE FORMAT").contains(n)) throw new IllegalArgumentException("Invoice numbering is managed only by REFERENCE FORMAT.");
        if (categories.findByCategoryName(n).isPresent()) throw new IllegalArgumentException("Category already exists");
        MasterCategoryEntity e = new MasterCategoryEntity();
        e.setCategoryCode(code);
        e.setCategoryName(n);
        e.setDisplayOrder(0);
        e.setActive(1);
        e = categories.saveAndFlush(e);
        audit.log("MASTER_CATEGORY", e.getId(), "CREATED", e.getCategoryName());
        return categoryDto(e, 0, 0);
    }

    @Transactional
    public MasterDtos.CategoryDto renameCategory(String oldName, String newName, long rowVersion) {
        requireMasterMutation("EDIT");
        requireSuperAdminIfRestrictedCategory(oldName);
        MasterCategoryEntity c = categories.findByCategoryName(oldName).orElseThrow(() -> new IllegalArgumentException("Category not found"));
        requireSuperAdminIfRestrictedCategory(c.getCategoryCode());
        assertVersion(rowVersion, c.getRowVersion(), "Master category " + c.getCategoryName());
        if ("ROLE".equals(normal(c.getCategoryCode()))) throw new IllegalArgumentException("Role Master is a protected system category and cannot be renamed");
        if (isSuperAdminRestrictedCategory(c.getCategoryCode())) throw new IllegalArgumentException("Super Admin Access is a protected system category and cannot be renamed");
        String n = normal(newName);
        if (Set.of("SALES INVOICE FORMAT","PURCHASE INVOICE FORMAT").contains(n)) throw new IllegalArgumentException("Invoice numbering is managed only by REFERENCE FORMAT.");
        List<LookupEntity> vals = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(oldName);
        if (!oldName.equalsIgnoreCase(n) && categories.findByCategoryName(n).isPresent()) {
            throw new IllegalArgumentException("Category already exists");
        }
        c.setCategoryName(n);
        for (LookupEntity l : vals) l.setLookupType(n);
        lookups.saveAllAndFlush(vals);
        vals.forEach(this::syncLookupAliases);
        c = categories.saveAndFlush(c);
        audit.log("MASTER_CATEGORY", c.getId(), "RENAMED", oldName + " -> " + c.getCategoryName());
        return categoryDto(c, vals.size(), vals.stream().filter(v -> v.getActive() == null || v.getActive() != 0).count());
    }

    @Transactional
    public MasterDtos.CategoryDto setCategoryActive(String name, boolean active, long rowVersion) {
        requireMasterMutation("EDIT");
        requireSuperAdminIfRestrictedCategory(name);
        MasterCategoryEntity category = categories.findByCategoryName(name)
            .orElseThrow(() -> new IllegalArgumentException("Category not found"));
        requireSuperAdminIfRestrictedCategory(category.getCategoryCode());
        assertVersion(rowVersion, category.getRowVersion(), "Master category " + category.getCategoryName());
        if (!active && "ROLE".equals(normal(category.getCategoryCode()))) throw new IllegalArgumentException("Role Master cannot be deactivated");
        if (!active && isSuperAdminRestrictedCategory(category.getCategoryCode())) throw new IllegalArgumentException("Super Admin Access cannot be deactivated");
        category.setActive(active ? 1 : 0);
        category = categories.saveAndFlush(category);
        List<LookupEntity> values = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(category.getCategoryName());
        long activeCount = values.stream().filter(value -> value.getActive() == null || value.getActive() != 0).count();
        audit.log("MASTER_CATEGORY", category.getId(), active ? "ACTIVATED" : "DEACTIVATED", category.getCategoryName());
        return categoryDto(category, values.size(), activeCount);
    }

    @Transactional
    public void deleteCategory(String name, long rowVersion) {
        requireMasterMutation("DELETE");
        requireSuperAdminIfRestrictedCategory(name);
        MasterCategoryEntity category = categories.findByCategoryName(name)
            .orElseThrow(() -> new IllegalArgumentException("Category not found"));
        requireSuperAdminIfRestrictedCategory(category.getCategoryCode());
        assertVersion(rowVersion, category.getRowVersion(), "Master category " + category.getCategoryName());
        if ("ROLE".equals(normal(category.getCategoryCode()))) throw new IllegalArgumentException("Role Master cannot be deactivated");
        if (isSuperAdminRestrictedCategory(category.getCategoryCode())) throw new IllegalArgumentException("Super Admin Access cannot be deactivated");
        List<LookupEntity> values = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(name);
        // Retire the category and all of its values atomically. Existing transactions keep their
        // historical text, while active-only APIs stop offering these values for future use.
        category.setActive(0);
        for (LookupEntity value : values) value.setActive(0);
        if (!values.isEmpty()) lookups.saveAllAndFlush(values);
        category = categories.saveAndFlush(category);
        audit.log("MASTER_CATEGORY", category.getId(), "DEACTIVATED", category.getCategoryName());
    }



    private long countText(String table, String column, String value) {
        Number n = (Number) entityManager.createNativeQuery(
            "select count(*) from " + table + " where upper(trim(coalesce(" + column + ",''))) = upper(trim(:value))")
            .setParameter("value", value).getSingleResult();
        return n.longValue();
    }


    @Transactional
    public void saveItems(List<MasterDtos.ItemDto> rows) {
        if (rows == null) return;
        for (MasterDtos.ItemDto d : rows) {
            ItemEntity e = items.findByItemCode(d.itemCode()).orElseGet(ItemEntity::new);
            boolean creating = e.getId() == null;
            CurrentUser.requirePermission(creating ? "INVENTORY.CREATE" : "INVENTORY.EDIT", creating ? "Import new item" : "Update item from import");
            List<AuditService.Change> auditChanges = creating ? List.of() : itemAuditChanges(e, d);
            copy(d, e, creating);
            e = items.saveAndFlush(e);
            if (creating) audit.log("ITEM", e.getId(), "CREATED", e.getItemCode() + " • bulk import");
            else audit.logChanges("ITEM", e.getId(), "UPDATED", e.getItemCode() + " • bulk import", auditChanges);
        }
    }

    @Transactional
    public MasterDtos.CategoryDto upsertCategory(MasterDtos.CategoryUpsertRequest d) {
        requireMasterMutation("EDIT");
        if (d == null) throw new IllegalArgumentException("Category data is required");
        String code = normal(d.code());
        String nextName = normal(d.name());
        if (code.isBlank()) throw new IllegalArgumentException("Category code is required");
        if (nextName.isBlank()) throw new IllegalArgumentException("Category name is required");
        requireSuperAdminIfRestrictedCategory(code);
        requireSuperAdminIfRestrictedCategory(nextName);
        MasterCategoryEntity e = categories.findByCategoryCode(code).orElseGet(MasterCategoryEntity::new);
        boolean creatingCategory = e.getId() == null;
        String previousName = creatingCategory ? null : e.getCategoryName();
        List<AuditService.Change> categoryChanges = creatingCategory ? List.of() : List.of(
                new AuditService.Change("Code", e.getCategoryCode(), code),
                new AuditService.Change("Name", e.getCategoryName(), nextName),
                new AuditService.Change("Description", e.getDescription(), d.description()));
        e.setCategoryCode(code); e.setCategoryName(nextName); e.setDescription(d.description());
        if (e.getActive() == null) e.setActive(1); if (e.getDisplayOrder() == null) e.setDisplayOrder(0);
        e = categories.saveAndFlush(e);
        if (previousName != null && !previousName.equalsIgnoreCase(nextName)) {
            List<LookupEntity> migrated = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(previousName);
            for (LookupEntity value : migrated) value.setLookupType(nextName);
            if (!migrated.isEmpty()) {
                lookups.saveAllAndFlush(migrated);
                migrated.forEach(this::syncLookupAliases);
            }
        }
        if (creatingCategory) audit.log("MASTER_CATEGORY", e.getId(), "CREATED", e.getCategoryName());
        else audit.logChanges("MASTER_CATEGORY", e.getId(), "UPDATED", e.getCategoryName(), categoryChanges);
        List<LookupEntity> values = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(e.getCategoryName());
        return categoryDto(e, values.size(), values.stream().filter(v -> v.getActive() == null || v.getActive() != 0).count());
    }


    private MasterCategoryEntity resolveCanonicalCategoryByCode(String code) {
        String requested = normal(code);
        if (requested.isBlank()) return null;
        MasterCategoryEntity exact = categories.findByCategoryCode(requested).orElse(null);
        if (exact != null) return exact;
        String key = categoryKey(requested);
        return categories.findAll().stream()
            .filter(c -> key.equals(categoryKey(c.getCategoryCode())) || key.equals(categoryKey(c.getCategoryName())))
            .min(Comparator.comparing((MasterCategoryEntity c) -> c.getId() == null ? Integer.MAX_VALUE : c.getId()))
            .orElse(null);
    }

    private MasterCategoryEntity resolveCategoryByCode(String code) {
        String requested = normal(code);
        if (requested.isBlank()) return null;
        MasterCategoryEntity exact = categories.findByCategoryCode(requested).orElse(null);
        if (exact != null) return exact;

        String key = categoryKey(requested);
        List<MasterCategoryEntity> all = categories.findAll();
        MasterCategoryEntity normalized = all.stream()
            .filter(c -> key.equals(categoryKey(c.getCategoryCode())) || key.equals(categoryKey(c.getCategoryName())))
            .min(Comparator.comparing((MasterCategoryEntity c) -> c.getId() == null ? Integer.MAX_VALUE : c.getId()))
            .orElse(null);
        if (normalized != null) return normalized;

        return null;
    }

    private String categoryKey(String value) {
        return normal(value).replaceAll("[^A-Z0-9]", "");
    }


    private String normal(String v) {
        return v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    }

    private String code(String n) {
        String c = n.replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        return c.isBlank() ? "CATEGORY" : c;
    }

    private Integer req(Integer v, String n) {
        if (v == null || v <= 0) throw new IllegalArgumentException(n + " is required");
        return v;
    }

    private void copy(MasterDtos.PartyDto d, PartyEntity e, boolean includeCode) {
        if (d == null) throw new IllegalArgumentException("Party data is required");
        String partyType = normal(d.partyType());
        if (!Set.of("CUSTOMER", "SUPPLIER").contains(partyType)) throw new IllegalArgumentException("Party type must be CUSTOMER or SUPPLIER");
        if (d.name() == null || d.name().isBlank()) throw new IllegalArgumentException("Party name is required");
        if ("SUPPLIER".equals(partyType) && (d.email() == null || d.email().isBlank())) {
            throw new IllegalArgumentException("Supplier email is required");
        }
        if (includeCode) {
            e.setPartyType(partyType);
            e.setPartyCode(d.partyCode());
        }
        e.setName(d.name());
        e.setContactPerson(d.contactPerson());
        e.setPhone(d.phone());
        e.setEmail(d.email());
        e.setGstin(d.gstin());
        e.setAddress(d.address());
        e.setOpeningBalance(d.openingBalance());
        e.setCreditLimit(d.creditLimit() != null && d.creditLimit() > 0 ? d.creditLimit() : null);
        e.setActive(d.active() ? 1 : 0);
        boolean hasGstin = d.gstin() != null && !d.gstin().isBlank();
        if (hasGstin || includeCode) {
            e.setEnquiryOnly(false);
        } else {
            e.setEnquiryOnly(d.enquiryOnly());
        }
    }

    private MasterDtos.PartyDto partyDto(PartyEntity e) {
        return new MasterDtos.PartyDto(e.getId(), e.getPartyType(), e.getPartyCode(), e.getName(), e.getContactPerson(), e.getPhone(), e.getEmail(), e.getGstin(), e.getAddress(), n(e.getOpeningBalance()), e.getActive() == null || e.getActive() != 0, nv(e.getRowVersion()), e.getCreditLimit(), Boolean.TRUE.equals(e.getEnquiryOnly()));
    }

    private List<AuditService.Change> itemAuditChanges(ItemEntity e, MasterDtos.ItemDto d) {
        List<AuditService.Change> c = new ArrayList<>();
        c.add(new AuditService.Change("Description", e.getDescription(), d.description()));
        c.add(new AuditService.Change("Category", e.getCategory(), d.category()));
        c.add(new AuditService.Change("Brand", e.getBrand(), d.brand()));
        c.add(new AuditService.Change("Material", e.getMaterial(), d.material()));
        c.add(new AuditService.Change("Size", e.getSize(), d.size()));
        c.add(new AuditService.Change("Unit", e.getUnit(), d.unit()));
        c.add(new AuditService.Change("HSN", e.getHsn(), d.hsn()));
        c.add(new AuditService.Change("GST %", String.valueOf(n(e.getGst())), String.valueOf(d.gst())));
        c.add(new AuditService.Change("Discount %", String.valueOf(n(e.getDiscountPercent())), String.valueOf(d.discountPercent())));
        c.add(new AuditService.Change("Purchase Price", String.valueOf(n(e.getPurchasePrice())), String.valueOf(d.purchasePrice())));
        c.add(new AuditService.Change("Selling Price", String.valueOf(n(e.getSellingPrice())), String.valueOf(d.sellingPrice())));
        c.add(new AuditService.Change("Minimum Stock", String.valueOf(n(e.getMinimumStock())), String.valueOf(d.minimumStock())));
        c.add(new AuditService.Change("Location", e.getLocation(), d.location()));
        c.add(new AuditService.Change("Remarks", e.getRemarks(), d.remarks()));
        c.add(new AuditService.Change("Active", String.valueOf(e.getActive() == null || e.getActive() != 0), String.valueOf(d.active())));
        return c;
    }

    private void copy(MasterDtos.ItemDto d, ItemEntity e, boolean includeCode) {
        if(d.hsn()==null||d.hsn().isBlank()) throw new IllegalArgumentException("HSN Code is required");
        if(d.remarks()==null||d.remarks().isBlank()) throw new IllegalArgumentException("Remarks are required");
        if (includeCode) e.setItemCode(d.itemCode());
        e.setDescription(d.description());
        e.setCategory(d.category());
        e.setBrand(d.brand());
        e.setMaterial(d.material());
        e.setSize(d.size());
        e.setUnit(d.unit());
        e.setHsn(d.hsn());
        if(!Double.isFinite(d.gst())||d.gst()<0||d.gst()>100) throw new IllegalArgumentException("GST percent must be between 0 and 100");
        if(!Double.isFinite(d.discountPercent())||d.discountPercent()<0||d.discountPercent()>100) throw new IllegalArgumentException("Discount percent must be between 0 and 100");
        if(!Double.isFinite(d.purchasePrice())||d.purchasePrice()<0) throw new IllegalArgumentException("Purchase price must be a finite non-negative number");
        if(!Double.isFinite(d.sellingPrice())||d.sellingPrice()<0) throw new IllegalArgumentException("Selling price must be a finite non-negative number");
        if(!Double.isFinite(d.minimumStock())||d.minimumStock()<0) throw new IllegalArgumentException("Minimum stock must be a finite non-negative number");
        // Reserved stock lifecycle was removed with Sales Orders; retain the compatibility field but never apply it.
        e.setGst(d.gst());
        e.setDiscountPercent(d.discountPercent());
        e.setPurchasePrice(d.purchasePrice());
        e.setSellingPrice(d.sellingPrice());
        if (includeCode) {
            if (!Double.isFinite(d.openingStock()) || d.openingStock() < 0) throw new IllegalArgumentException("Opening stock must be a finite non-negative number");
            e.setOpeningStock(d.openingStock());
        }
        e.setMinimumStock(d.minimumStock());
        e.setLocation(d.location());
        e.setRemarks(d.remarks());
        e.setReservedStock(0.0);
        if (e.getActive() == null) e.setActive(d.active() ? 1 : 0);
    }

    private MasterDtos.ItemDto itemDto(ItemEntity e) {
        return new MasterDtos.ItemDto(e.getId(), e.getItemCode(), e.getDescription(), e.getCategory(), e.getBrand(), e.getMaterial(), e.getSize(), e.getUnit(), e.getHsn(), n(e.getGst()), n(e.getDiscountPercent()), n(e.getPurchasePrice()), n(e.getSellingPrice()), n(e.getOpeningStock()), n(e.getMinimumStock()), 0.0, e.getLocation(), e.getRemarks(), e.getActive() == null || e.getActive() != 0, nv(e.getRowVersion()));
    }

    private boolean isProtectedSystemRole(String roleValue) {
        if (roleValue == null) return false;
        String n = normal(roleValue).replace("_", " ");
        return "ADMIN".equals(n) || "SUPER ADMIN".equals(n);
    }

    private void validateRoleLookup(MasterDtos.LookupDto d, LookupEntity existing) {
        if (d == null || !"ROLE".equals(normal(d.lookupType()))) return;
        String roleValue = d.lookupValue() == null ? "" : d.lookupValue().trim();
        if (roleValue.isBlank()) throw new IllegalArgumentException("Role Name is required");
        // Role identity comes from Value only. The generated ROLxxx lookup code is a technical Master ID.
        if (isProtectedSystemRole(roleValue) && !d.active()) {
            throw new IllegalArgumentException("System role '" + roleValue + "' is protected and cannot be deactivated");
        }
        if (existing != null && isProtectedSystemRole(existing.getLookupValue())
                && !normal(existing.getLookupValue()).replace("_", " ").equals(normal(roleValue).replace("_", " "))) {
            throw new IllegalArgumentException("Protected system role '" + existing.getLookupValue() + "' cannot be renamed");
        }
    }

    /**
     * Role values are referenced by users and permission assignments. Renaming a non-Admin role
     * therefore cascades atomically inside this transaction. Comparisons are case-insensitive.
     */
    private void cascadeRoleValueRenameIfNeeded(LookupEntity existing, MasterDtos.LookupDto incoming) {
        if (existing == null || incoming == null || !"ROLE".equals(normal(existing.getLookupType()))) return;
        String oldValue = existing.getLookupValue() == null ? "" : existing.getLookupValue().trim();
        String newValue = incoming.lookupValue() == null ? "" : incoming.lookupValue().trim();
        if (oldValue.isBlank() || newValue.isBlank() || normal(oldValue).equals(normal(newValue))) return;
        String canonical = normal(newValue);
        entityManager.createNativeQuery("update users set role=:newRole where upper(trim(coalesce(role,'')))=upper(trim(:oldRole))")
                .setParameter("newRole", canonical).setParameter("oldRole", oldValue).executeUpdate();
        entityManager.createNativeQuery("update role_permission set role_code=:newRole where upper(trim(coalesce(role_code,'')))=upper(trim(:oldRole))")
                .setParameter("newRole", canonical).setParameter("oldRole", oldValue).executeUpdate();
        entityManager.createNativeQuery("update application_setting set setting_value=:newRole,updated_at=CURRENT_TIMESTAMP where setting_key='auth.selfRegistrationRole' and upper(trim(coalesce(setting_value,'')))=upper(trim(:oldRole))")
                .setParameter("newRole", canonical).setParameter("oldRole", oldValue).executeUpdate();
    }

    private void validateRoleDeactivation(LookupEntity role) {
        if (role == null || !"ROLE".equals(normal(role.getLookupType()))) return;
        String roleValue = role.getLookupValue() == null ? "" : role.getLookupValue().trim();
        if (isProtectedSystemRole(roleValue)) {
            throw new IllegalArgumentException("System role '" + roleValue + "' is protected and cannot be deactivated");
        }
        if (isConfiguredSelfRegistrationRole(roleValue))
            throw new IllegalArgumentException("Choose another Public Registration Role in Role Management before deactivating this role");
        long assigned = countAssignedRoleUsers(roleValue);
        if (assigned > 0) throw new IllegalArgumentException("Move " + assigned + " assigned user" + (assigned == 1 ? "" : "s") + " to another active role before deactivating this role");
    }

    private long countAssignedRoleUsers(String roleValue) {
        if (roleValue == null || roleValue.isBlank()) return 0;
        Long isolated = queryIsolated(() -> {
            Number count = (Number) entityManager.createNativeQuery(
                            "select count(*) from users where " +
                            "upper(replace(trim(coalesce(role,'')),'_',' ')) = upper(replace(trim(:role),'_',' '))")
                    .setParameter("role", roleValue).getSingleResult();
            return count != null ? count.longValue() : 0L;
        }, null);
        return isolated != null ? isolated : countText("users", "role", roleValue);
    }


    private boolean isConfiguredSelfRegistrationRole(String roleValue) {
        return Boolean.TRUE.equals(queryIsolated(() -> {
            Number count = (Number) entityManager.createNativeQuery(
                            "select count(*) from application_setting where setting_key='auth.selfRegistrationRole' " +
                            "and upper(trim(coalesce(setting_value,'')))=upper(trim(:role))")
                    .setParameter("role", roleValue).getSingleResult();
            return count != null && count.longValue() > 0;
        }, false));
    }

    private void copy(MasterDtos.LookupDto d, LookupEntity e) {
        e.setLookupType(normal(d.lookupType()));
        e.setLookupCode(normal(d.lookupCode()));
        e.setLookupValue(d.lookupValue() == null ? null : d.lookupValue().trim());
        e.setDescription(d.description());
        e.setDisplayOrder(d.displayOrder());
        e.setActive(d.active() ? 1 : 0);
    }


    private void syncLookupAliases(LookupEntity lookup) {
        if (lookup == null || lookup.getId() == null) return;
        queryIsolated(() -> {
            entityManager.createNativeQuery("update lookup_code_alias set lookup_type=:type,canonical_code=:code where lookup_id=:id")
                    .setParameter("type", lookup.getLookupType())
                    .setParameter("code", lookup.getLookupCode())
                    .setParameter("id", lookup.getId()).executeUpdate();
            return Boolean.TRUE;
        }, Boolean.FALSE);
    }

    private void validateLookup(MasterDtos.LookupDto d) {
        if (d == null || d.lookupType() == null || d.lookupType().isBlank()) throw new IllegalArgumentException("Lookup type is required");
        boolean creating = d.id() == null || d.id() <= 0;
        if (!creating && (d.lookupCode() == null || d.lookupCode().isBlank())) throw new IllegalArgumentException("Lookup code is required");
        if (creating && d.lookupCode() != null && normal(d.lookupCode()).matches("^GEN\\d+$"))
            throw new IllegalArgumentException("GENxxx Master codes are retired. Leave the code blank so the server can allocate the category-specific reference.");
        if (d.lookupValue() == null || d.lookupValue().isBlank()) throw new IllegalArgumentException("Lookup value is required");
        MasterCategoryEntity referenceCategory = categories.findByCategoryCode("REFERENCE_FORMAT").orElse(null);
        if (referenceCategory != null && referenceCategory.getCategoryName().equalsIgnoreCase(d.lookupType().trim())) ReferenceFormatRules.requireValidFormat(d.lookupValue());
        if (d.lookupCode() != null && !d.lookupCode().isBlank() && lookups.duplicateCode(d.lookupType(), d.lookupCode(), d.id())) throw new IllegalArgumentException("This lookup code already exists in " + d.lookupType());
        if (isSuperAdminRestrictedCategory(d.lookupType())) {
            String targetCompany = normal(d.lookupValue());
            String targetMachine = d.description() == null ? "" : d.description().replace("-", "").trim().toUpperCase(Locale.ROOT);
            boolean dupPair = lookups.findByLookupTypeOrderByDisplayOrderAscLookupValueAsc(d.lookupType()).stream()
                    .filter(existing -> d.id() == null || !Objects.equals(existing.getId(), d.id()))
                    .anyMatch(existing -> normal(existing.getLookupValue()).equals(targetCompany)
                            && (existing.getDescription() == null ? "" : existing.getDescription().replace("-", "").trim().toUpperCase(Locale.ROOT)).equals(targetMachine));
            if (dupPair) {
                throw new IllegalArgumentException("This Company Name + Machine ID entry already exists in SUPER ADMIN ACCESS.");
            }
        } else if (lookups.duplicateValue(d.lookupType(), d.lookupValue(), d.id())) {
            throw new IllegalArgumentException("This lookup value already exists in " + d.lookupType());
        }
    }

    private MasterDtos.LookupDto lookupDto(LookupEntity e) {
        return new MasterDtos.LookupDto(e.getId(), e.getLookupType(), e.getLookupCode(), e.getLookupValue(), e.getDescription(), e.getDisplayOrder() == null ? 0 : e.getDisplayOrder(), e.getActive() == null || e.getActive() != 0, nv(e.getRowVersion()));
    }

    private MasterDtos.CategoryDto categoryDto(MasterCategoryEntity e, long count, long activeCount) {
        return new MasterDtos.CategoryDto(e.getId(), e.getCategoryCode(), e.getCategoryName(), e.getDescription(), e.getDisplayOrder() == null ? 0 : e.getDisplayOrder(), e.getActive() == null || e.getActive() != 0, count, activeCount, nv(e.getRowVersion()));
    }

    private boolean isSuperAdminActor() {
        return CurrentUser.isSet() && "SUPER_ADMIN".equalsIgnoreCase(CurrentUser.require().role());
    }

    private boolean isSuperAdminRestrictedCategory(String typeOrCode) {
        String key = categoryKey(typeOrCode);
        return "SUPERADMINACCESS".equals(key) || "REFLOOKUPSUPERADMINACCESS".equals(key);
    }

    private void requireSuperAdminIfRestrictedCategory(String typeOrCode) {
        if (isSuperAdminRestrictedCategory(typeOrCode) && !isSuperAdminActor()) {
            throw new SecurityException("Access denied: SUPER ADMIN ACCESS is restricted strictly to Platform Super Admin.");
        }
    }

    private void requireMasterMutation(String action) {
        if (CurrentUser.hasPermission("USERS.MANAGE_ROLES")) return;
        CurrentUser.requirePermission("MASTERS." + action, action + " master data");
    }

    private void assertVersion(long expected, Long current, String label) {
        long actual = nv(current);
        if (expected != actual) throw new ConcurrentEditException(label);
    }

    private long nv(Long v) { return v == null ? 0L : v; }

    private double n(Double v) {
        return v == null ? 0 : v;
    }

    public byte[] generateImportTemplate(String module) {
        try {
            return new TemplateExportService().generateTemplate(module, referenceFormats());
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate import template for " + module + ": " + e.getMessage(), e);
        }
    }
}
