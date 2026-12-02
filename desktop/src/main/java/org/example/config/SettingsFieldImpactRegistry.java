package org.example.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Exact code-level functional impact registry for every configurable field across
 * the 11 active Settings panels. Maps each UI field label to the exact documents,
 * templates, background services, and calculations it drives.
 */
public final class SettingsFieldImpactRegistry {

    public record MappedFunctionality(
            String featureName,
            String codeOrTemplateAnchor,
            String whereItAppears,
            String impactIfChanged
    ) {}

    public record FieldImpactSpec(
            String normalizedLabel,
            String fieldTitle,
            String configKey,
            String notAffectedNote,
            List<MappedFunctionality> mappings
    ) {}

    private static final Map<String, FieldImpactSpec> REGISTRY = new LinkedHashMap<>();

    static {
        // =========================================================================
        // TAB 1: COMPANY & PROFILE
        // =========================================================================
        register("Company Name", "company.name / application.displayName",
                "Past finalized invoices, quotations, and challans stored in PostgreSQL or archived PDFs retain their historical legal name.",
                List.of(
                        new MappedFunctionality("Sale Tax Invoice PDF Generation", "SalesToTaxInvoiceMapper • TaxInvoicePdfGenerator",
                                "Top header Legal Seller banner and Authorized Signatory stamp block.",
                                "All newly generated, printed, or emailed Tax Invoice PDFs immediately print this updated company name."),
                        new MappedFunctionality("Quotation, Challan & Return PDFs", "TemplateDataFactory ({{company.name}})",
                                "Letterhead header on Quotations, Delivery Challans, Credit/Debit Notes, and Purchase Orders.",
                                "Newly exported Document Studio PDFs render the updated company name across all document types."),
                        new MappedFunctionality("Excel Workbook Exports", "ExcelDesignerController ({{company.name}})",
                                "Mapped seller-title cell inside custom Excel invoice and quotation templates.",
                                "Generated Excel exports automatically populate the updated company name."),
                        new MappedFunctionality("Payment Receipt Preview & Dispatch", "PaymentTransmissionDialog",
                                "Top voucher header (lblPreviewCompany) on payment receipt slips.",
                                "Customer payment receipts reflect the updated business name."),
                        new MappedFunctionality("Email & WhatsApp Notifications", "EnquiriesController • MessageTemplateService",
                                "Injected into {{companyName}} tokens in inquiry replies, quote mailers, and WAHA WhatsApp messages.",
                                "Outbound client emails and WhatsApp greetings immediately sign off with this name."),
                        new MappedFunctionality("Desktop Window Title & Splash", "BrandingService",
                                "Application title bar header and startup welcome banner.",
                                "Updates the active desktop window identity immediately after saving.")
                ));

        register("Phone", "company.phone",
                "Customer/Supplier master phone numbers remain untouched.",
                List.of(
                        new MappedFunctionality("Sale Tax Invoice PDF Header", "SalesToTaxInvoiceMapper • TaxInvoicePdfGenerator",
                                "Seller telephone contact line under the company address.",
                                "All future GST Tax Invoice PDFs display this updated support phone number."),
                        new MappedFunctionality("Document Studio PDF & Excel Templates", "TemplateDataFactory ({{company.phone}})",
                                "Seller phone token across Quotation, Delivery Challan, and Order templates.",
                                "Quotation proposals and dispatch notes print the new billing/sales phone number."),
                        new MappedFunctionality("Status Bar & App Chrome", "Dashboard Footer",
                                "Live phone indicator displayed in the application footer bar.",
                                "Updates bottom bar display across workstation sessions.")
                ));

        register("Company Email", "company.email",
                "Does not automatically alter SMTP login credentials under Tab 4 (Email Configuration).",
                List.of(
                        new MappedFunctionality("Sale Tax Invoice & Quotation PDFs", "SalesToTaxInvoiceMapper • TemplateDataFactory ({{company.email}})",
                                "Official Seller Email address printed inside the PDF header block.",
                                "Clients viewing PDFs see this updated official contact email."),
                        new MappedFunctionality("Outbound Email Reply-To Metadata", "EmailService",
                                "Company contact reference embedded in email templates and signatures.",
                                "Client responses to automated correspondence reference this email address.")
                ));

        register("GSTIN", "company.gstin",
                "Past locked Tax Invoices and filed GSTR-1 historical snapshots remain unchanged.",
                List.of(
                        new MappedFunctionality("GST Tax Bifurcation Engine (CGST+SGST vs IGST)", "SalesToTaxInvoiceMapper • InvoiceTaxCalculator",
                                "First 2 digits define Home State Code for Intra-State vs Inter-State tax determination.",
                                "CRITICAL: Changing the 2-digit state prefix shifts tax calculation logic for all subsequent sales and purchases."),
                        new MappedFunctionality("Sale Tax Invoice & Credit/Debit Note PDFs", "TaxInvoicePdfGenerator • TemplateDataFactory ({{company.gstin}})",
                                "Seller Statutory GSTIN line in the Tax Invoice header box.",
                                "All newly issued Tax Invoices and GST notes print the updated 15-character GSTIN."),
                        new MappedFunctionality("E-Way Bill & Dispatch Challans", "OrderDispatchBarcodeDialog",
                                "Consignor GSTIN printed on dispatch barcode labels and e-way bill generation payloads.",
                                "Must match active GST portal registration or e-way bill validation fails.")
                ));

        register("PAN", "company.pan",
                "Does not overwrite customer/vendor PANs in Party Master.",
                List.of(
                        new MappedFunctionality("Statutory Tax Compliance & TDS Reports", "Finance & TDS Compliance Reports",
                                "Entity PAN printed on TDS deduction registers (194Q/206C) and annual audit exports.",
                                "Updates statutory entity PAN printed on generated compliance statements and financial headers.")
                ));

        register("Business Type", "company.businessType",
                "Does not retroactively alter existing item master tax categories.",
                List.of(
                        new MappedFunctionality("Company Registration & Compliance Profile", "Settings Asset & Document Header Metadata",
                                "Organization constitution classification (Proprietorship, Partnership, Pvt Ltd, etc.).",
                                "Reflects on statutory company profile reports and multi-branch registration telemetry.")
                ));

        register("Industry", "company.industry",
                "Existing inventory units and HSN codes remain untouched.",
                List.of(
                        new MappedFunctionality("Catalog & Analytics Context", "AI & Analytics Context Service",
                                "Sector classification passed to business reporting summaries and product categorization.",
                                "Updates enterprise profile classification across reporting headers.")
                ));

        register("Financial Year Start", "company.financialYearStart",
                "Does not rewrite voucher numbers already committed to PostgreSQL.",
                List.of(
                        new MappedFunctionality("Document Sequence & Voucher Numbering", "ReferenceFormatRules",
                                "Determines the Fiscal Year boundary ({FY}) for Invoice, Quotation, and Order numbering.",
                                "HIGH ACCOUNTING IMPACT: Shifting this boundary resets/changes the fiscal cycle assigned to new sequential vouchers."),
                        new MappedFunctionality("Financial Statements & Aging Periods", "General Ledger • Trial Balance • P&L",
                                "Default opening-balance period boundary and Executive Briefing annual cycle.",
                                "Shifts default fiscal start date across accounting reports and scheduled executive briefings.")
                ));

        register("Application Display Name", "application.displayName",
                "Automatically mirrors Company Name; does not overwrite legal GSTIN billing name.",
                List.of(
                        new MappedFunctionality("Desktop Window Title & Workspace Chrome", "BrandingService",
                                "Main application title bar, top workspace badge, and window taskbar title.",
                                "Controls display branding shown on every employee workstation screen.")
                ));

        register("Application Tagline", "application.tagline",
                "Not printed inside strict statutory GST invoice tables.",
                List.of(
                        new MappedFunctionality("Login, Splash & Document Letterheads", "BrandingService",
                                "Sub-title tagline rendered on splash/login banners and brand headers.",
                                "Updates brand slogan shown during workstation startup and customer portal branding.")
                ));

        register("Startup Message", "application.startingText",
                "Zero impact on invoices, accounting, or external emails.",
                List.of(
                        new MappedFunctionality("Splash Launch Screen", "BrandingService",
                                "Status greeting shown below the progress bar while Desktop initializes.",
                                "Updates the custom welcome line seen by staff when opening the app.")
                ));

        register("Application Banner", "application.brandImagePath",
                "Does not replace Tax Invoice PDF Logo (which is managed under Invoice & Delivery -> Invoice Logo).",
                List.of(
                        new MappedFunctionality("Login Screen, Registration & Workspace Banner", "BrandImagePresenter • BrandingService",
                                "Wide widescreen header banner shown during login, splash, and workspace top card.",
                                "Updates visual corporate banner across application startup and auth views.")
                ));

        register("Application Mark / Splash Logo", "application.markImagePath",
                "Separate from Invoice PDF Logo.",
                List.of(
                        new MappedFunctionality("Desktop Taskbar Icon & Splash Emblem", "BrandImagePresenter • BrandingService",
                                "Compact square logo mark rendered on splash screen and compact dialogs.",
                                "Updates workstation application icon and dialog brand mark.")
                ));

        register("Screen Panel Background Image", "panel.background.imagePath",
                "Zero impact on PDFs, Excels, or printed outputs.",
                List.of(
                        new MappedFunctionality("Workspace & Auth Background Wallpaper", "BrandingService",
                                "Translucent widescreen backdrop layered behind workspace cards.",
                                "Updates background artwork on Startup/Login/Workspace screens immediately.")
                ));

        register("Apply Background To", "panel.background.scope",
                "Does not alter card legibility scrims or PDF layouts.",
                List.of(
                        new MappedFunctionality("Background Image Visibility Scope", "BrandingService",
                                "Controls whether background image appears on Pre-Login screens only or All Screens.",
                                "Toggles wallpaper rendering inside active ERP register screens.")
                ));

        register("Background Visibility", "panel.background.opacity",
                "Does not reduce text contrast on form cards.",
                List.of(
                        new MappedFunctionality("Panel Background Opacity Scrim", "BrandingService",
                                "Opacity level (15% to 75%) applied to background layer.",
                                "Adjusts brightness/transparency of background image behind panels.")
                ));

        // =========================================================================
        // TAB 2: PAYMENT & BANK
        // =========================================================================
        register("UPI ID", "payment.upiId",
                "Does not modify settled payment entries or bank statement feeds.",
                List.of(
                        new MappedFunctionality("Tax Invoice & Quotation UPI QR Payload", "Payment & QR Generator • SalesToTaxInvoiceMapper",
                                "Embedded inside the generated dynamic UPI payment link (upi://pay?pa=<UPI_ID>).",
                                "All new invoices and payment requests route UPI/GPay payments to this updated VPA.")
                ));

        register("Account Holder Name", "payment.accountHolder",
                "Does not alter legal entity name on GST filings.",
                List.of(
                        new MappedFunctionality("UPI Payment Beneficiary & Bank Remittance Slip", "SalesToTaxInvoiceMapper • Payment Receipt Generator",
                                "Printed as Beneficiary / Payee Name in invoice bank details and UPI URI (`&pn=`).",
                                "Updates account holder label displayed on customer wire transfer blocks.")
                ));

        register("Bank Name", "payment.bankName",
                "Does not affect GL Chart of Accounts bank ledger names.",
                List.of(
                        new MappedFunctionality("Tax Invoice PDF Bank Details Box", "SalesToTaxInvoiceMapper • TemplateDataFactory ({{payment.bankName}})",
                                "Bottom-left Bank Remittance table inside Sales Invoices, Quotations, and Proformas.",
                                "All newly issued invoices display this bank for customer NEFT/RTGS transfers."),
                        new MappedFunctionality("Excel Document Studio Invoices", "ExcelDesignerController",
                                "Workbook placeholder `{{payment.bankName}}`.",
                                "Updates Excel invoice exports with this bank name.")
                ));

        register("Account Number", "payment.accountNumber",
                "Does not alter past bank statement imports.",
                List.of(
                        new MappedFunctionality("Tax Invoice & Quotation Remittance Block", "SalesToTaxInvoiceMapper • TemplateDataFactory ({{payment.accountNumber}})",
                                "Account Number row inside invoice payment instructions block.",
                                "CRITICAL: Directs customer NEFT/RTGS wire payments to this updated bank account number.")
                ));

        register("IFSC Code", "payment.ifsc",
                "Does not affect internal journal voucher numbering.",
                List.of(
                        new MappedFunctionality("Tax Invoice & Quotation Remittance Block", "SalesToTaxInvoiceMapper • TemplateDataFactory ({{payment.ifsc}})",
                                "IFSC routing code printed beside Bank Name and Account Number on PDFs and Excels.",
                                "Ensures electronic NEFT/RTGS/IMPS transfers route to the correct bank branch.")
                ));

        register("Branch", "payment.branch",
                "Internal bank ledger reconciliation remains unaffected.",
                List.of(
                        new MappedFunctionality("Tax Invoice & Quotation Remittance Block", "SalesToTaxInvoiceMapper • TemplateDataFactory ({{payment.branch}})",
                                "Bank Branch location printed in the invoice bank details table.",
                                "Updates branch name on all newly printed invoices and quotations.")
                ));

        register("Account Type", "payment.accountType",
                "Does not alter Master Data lookup definitions.",
                List.of(
                        new MappedFunctionality("Invoice Bank Details & Remittance Metadata", "SalesToTaxInvoiceMapper • TemplateDataFactory ({{payment.accountType}})",
                                "Account classification (Current / OD / CC Account) on invoice bank blocks.",
                                "Updates printed account type next to bank account details.")
                ));

        register("Round-off Tolerance (₹)", "bank.reconcile.roundingTolerance",
                "Never alters invoice totals; applies only during bank statement matching.",
                List.of(
                        new MappedFunctionality("Bank Statement Auto-Reconciliation Engine", "BankReconciliationController • Match Engine",
                                "Threshold (₹0.00–₹5.00) allowing residual paise/rupee variance during statement-to-invoice settlement.",
                                "Increasing allows minor rounding differences to auto-close bills cleanly during bank recon; 0.00 enforces exact match.")
                ));

        register("Bank Reconciliation Match", "bank.reconcile.roundingTolerance",
                "Only affects residual variance handling during bank statement matching.",
                List.of(
                        new MappedFunctionality("Residual Round-Off Ledger Adjustment", "Bank Statement Settlement",
                                "Creates an explicit Round-Off adjustment entry when residual falls within tolerance.",
                                "Controls automated closing behavior of near-exact bank statement receipts/payments.")
                ));

        register("Attached QR File:", "payment.qrImagePath",
                "Does not alter Account Number or IFSC text lines.",
                List.of(
                        new MappedFunctionality("Tax Invoice, Quotation & Receipt QR Graphic", "Payment Settings • Document Footer PDF Renderer",
                                "Static QR code image printed beside bank details on invoices, quotations, and payment receipts.",
                                "Replaces the scannable payment QR graphic printed on client documents.")
                ));

        register("How the payment QR is used", "payment.qrImagePath",
                "Informational summary for static QR code image attachment.",
                List.of(
                        new MappedFunctionality("Printable Client Payment Slip & PDF Footer", "Sales Invoice PDF • Quotation PDF • Receipt Print",
                                "Embedded in the bottom payment block alongside bank coordinates.",
                                "Uploading/changing QR immediately switches the payment barcode on future prints.")
                ));

        // =========================================================================
        // TAB 3: INVOICE & DELIVERY
        // =========================================================================
        register("Company Address", "company.address",
                "Does not alter customer billing addresses or warehouse depot addresses.",
                List.of(
                        new MappedFunctionality("Sale Tax Invoice & Dispatch Header", "SalesToTaxInvoiceMapper • TemplateDataFactory ({{company.address}})",
                                "Multi-line Registered Office address block printed directly below Company Name.",
                                "All newly generated PDFs, Tax Invoices, Quotations, and Excel exports print this updated address."),
                        new MappedFunctionality("E-Way Bill & Consignor Address", "OrderDispatchBarcodeDialog",
                                "Printed Consignor Dispatch From address on delivery challans and e-way manifests.",
                                "Updates physical dispatch origin printed on logistics documents.")
                ));

        register("Default Ship-to Address", "company.shipAddress",
                "Does not override explicit warehouse/branch addresses selected on Purchase Orders.",
                List.of(
                        new MappedFunctionality("Purchase Order & Supplier RFQ Generation", "Purchase Order Form • TemplateDataFactory",
                                "Pre-filled 'Deliver To / Ship-To' destination when creating new Purchase Orders.",
                                "Pre-populates default factory/warehouse receiving address for incoming vendor shipments.")
                ));

        register("State / Place of Supply", "company.state",
                "Does not alter past filed GSTR-1 entries.",
                List.of(
                        new MappedFunctionality("Place of Supply & Origin State Determination", "SalesToTaxInvoiceMapper • GST Compliance Engine",
                                "Defines Origin State label and State Code printed on GST invoices and e-way bills.",
                                "Impacts statutory state name shown on Seller block and default intra-state GST determination.")
                ));

        register("Currency", "company.currency",
                "Does not convert historical numeric values stored in PostgreSQL.",
                List.of(
                        new MappedFunctionality("UI Tables, KPIs, PDF Totals & Excel Exports", "CurrencyFormatter • Invoice Totals",
                                "Currency symbol (₹ / USD / EUR) rendered across registers, KPI cards, and printed grand totals.",
                                "Changes currency symbol displayed on screens and generated financial documents.")
                ));

        register("Time Zone", "company.timeZone",
                "Stored UTC timestamps in PostgreSQL remain exact and untouched.",
                List.of(
                        new MappedFunctionality("Global Application Clock & Audit Timestamps", "BusinessClock • ClockService • DatePickerFormatter",
                                "Live top-bar clock, audit trail event timestamps, and invoice creation timestamps.",
                                "Shifts all displayed local dates/times across the workstation to the selected timezone.")
                ));

        register("Date Format", "company.dateFormat",
                "Does not alter PostgreSQL ISO date storage.",
                List.of(
                        new MappedFunctionality("All Tables, DatePickers & Printed Document Dates", "BusinessClock • DatePickerFormatter (Rule 13)",
                                "Formats invoice dates, quotation dates, due dates, and register date columns across all 74 screens and PDFs.",
                                "Immediately reformats every date displayed across the desktop app and newly generated PDF/Excel exports.")
                ));

        register("Time Format / Timestamp", "company.timeFormat",
                "Does not modify underlying audit logs.",
                List.of(
                        new MappedFunctionality("Live Top-Bar Clock & Activity Logs", "ClockService • Audit Trail",
                                "Switches 12-hour (AM/PM) vs 24-hour formatting on top clock bar and activity timestamps.",
                                "Reformats live clock and communication dispatch logs.")
                ));

        register("Company Website", "company.website",
                "Internal database and ERP domain routing remain unaffected.",
                List.of(
                        new MappedFunctionality("Invoice & Quotation Letterhead Footer", "TemplateDataFactory • Document Footer",
                                "Clickable website link displayed on corporate quotation proposals and PDF footers.",
                                "Updates public URL printed on outward commercial documents and status footer.")
                ));

        register("Business Tagline", "company.tagline",
                "Separate from mandatory legal GST description.",
                List.of(
                        new MappedFunctionality("Document Studio Commercial Headers", "TemplateDataFactory",
                                "Tagline printed under the company brand on Quotation and Proforma Invoice PDFs.",
                                "Updates commercial slogan printed on customer proposals.")
                ));

        register("Public URL for HTML View", "company.publicPortalUrl",
                "Does not alter local desktop database connection.",
                List.of(
                        new MappedFunctionality("Email/WhatsApp View-Online Links & QR Sharing", "PaymentTransmissionDialog • Portal Link Builder",
                                "Base URL used when generating shareable online preview links for client documents.",
                                "Changing this modifies the domain root inside generated client portal links.")
                ));

        register("Invoice Terms", "company.terms",
                "Existing issued invoices preserve their saved snapshot terms.",
                List.of(
                        new MappedFunctionality("Sales Tax Invoice, Quotation & Order PDF Footer", "SalesToTaxInvoiceMapper • TemplateDataFactory ({{company.terms}})",
                                "Standard Terms & Conditions block at the bottom of generated Tax Invoices and Quotations.",
                                "Every new invoice and quotation inherits this updated legal/warranty declaration.")
                ));

        register("Invoice Logo", "company.logoPath",
                "Independent from Desktop Application Banner under Company & Profile.",
                List.of(
                        new MappedFunctionality("Tax Invoice PDF, Quotation PDF & Challan Prints", "SalesToTaxInvoiceMapper • TemplateDataFactory",
                                "Primary corporate logo rendered at top-left/header of every printed PDF and Excel document.",
                                "Immediately changes the logo image embedded inside all newly generated business PDFs.")
                ));

        register("Authorized Signature", "company.signaturePath",
                "Separate from Email/WhatsApp optional stamp attachment toggles.",
                List.of(
                        new MappedFunctionality("Tax Invoice & Quotation Signatory Box", "SalesToTaxInvoiceMapper • TaxInvoicePdfGenerator",
                                "Authorized signature PNG rendered above 'Authorized Signatory' on bottom-right of printed PDFs.",
                                "Updates digital signature graphic printed on all future invoices and credit notes.")
                ));

        // =========================================================================
        // TAB 4: EMAIL CONFIGURATION
        // =========================================================================
        register("Sending Email Address", "email.smtp.username",
                "Does not change company header email printed inside PDF body.",
                List.of(
                        new MappedFunctionality("Outbound SMTP Authentication & Transmission", "EmailService • JavaMailSender",
                                "Primary authenticating sender account used to log into the SMTP server.",
                                "All outgoing invoices, quotations, statements, and test emails authenticate with this account.")
                ));

        register("Email App Password", "email.smtp.password",
                "Stored encrypted in workspace properties.",
                List.of(
                        new MappedFunctionality("SMTP Handshake Authorization", "EmailService",
                                "16-character App Password (Gmail) or SMTP passcode used during mail dispatch.",
                                "Invalid passcode immediately breaks all outgoing invoice emails and triggered alerts.")
                ));

        register("SMTP Host", "email.smtp.host",
                "Zero impact on WhatsApp or PDF generation.",
                List.of(
                        new MappedFunctionality("Mail Server Network Relay", "EmailService",
                                "Destination mail relay hostname (e.g. smtp.gmail.com, smtp.zoho.in).",
                                "Controls which mail infrastructure handles company outbound email delivery.")
                ));

        register("SMTP Port", "email.smtp.port",
                "Zero impact on desktop API ports.",
                List.of(
                        new MappedFunctionality("TLS / SSL Transport Port", "EmailService",
                                "Network port (587 STARTTLS / 465 SSL) used when connecting to the SMTP server.",
                                "Mismatching TLS port with host security protocol causes connection timeout failures.")
                ));

        register("Sender Display Name", "email.activity.senderName",
                "Overrides display name only when dedicated department routing is enabled.",
                List.of(
                        new MappedFunctionality("Department-Specific Inbox Persona", "BusinessEmailClient • EmailService",
                                "Friendly sender name seen by customers in their inbox for the selected department.",
                                "Allows Sales, Quotes, Purchases, Returns, or Accounts emails to show tailored department names.")
                ));

        register("Department Email Address", "email.activity.senderEmail",
                "Applies only to the currently selected department tab when enabled.",
                List.of(
                        new MappedFunctionality("Activity-Routed Outbound Dispatch", "EmailService",
                                "Dedicated department sender address for Invoices vs Quotes vs Purchases.",
                                "Routes client replies for that document type directly to the department inbox.")
                ));

        register("Email App Password / Passcode", "email.activity.password",
                "Applies strictly to the dedicated department profile.",
                List.of(
                        new MappedFunctionality("Department SMTP Authentication", "EmailService",
                                "App Password authenticating the selected department email address.",
                                "Required whenever dedicated department routing is turned ON for this module.")
                ));

        register("SMTP Host & Port", "email.activity.smtpHost",
                "Falls back to Master SMTP if left blank.",
                List.of(
                        new MappedFunctionality("Department Mail Server Override", "EmailService",
                                "Custom SMTP server host & port for the active department profile.",
                                "Enables routing specific departments through a separate mail provider.")
                ));

        register("Department Custom Signature (Optional)", "email.activity.signature",
                "Falls back to Company Email Signature when left blank.",
                List.of(
                        new MappedFunctionality("Department Email Footer Token ({Signature})", "MessageTemplateService",
                                "Replaces `{Signature}` inside email templates dispatched by this department.",
                                "Customizes sign-off contact details per department workflow.")
                ));

        register("Signature Block", "email.signature",
                "Does not affect invoice PDF terms or WhatsApp text templates.",
                List.of(
                        new MappedFunctionality("Global Email Footer ({Signature} Token)", "MessageTemplateService • EmailService",
                                "Multi-line text block appended whenever `{Signature}` appears in outgoing emails.",
                                "Updates standard signature across all quotation, invoice, and reminder emails.")
                ));

        register("Signature / Stamp Image (Optional)", "email.signatureImagePath",
                "Shown on emails/WhatsApp only if respective attach toggles are enabled.",
                List.of(
                        new MappedFunctionality("Inline Communication Stamp Attachment", "EmailService • WahaService",
                                "Optional stamp/signature image embedded/attached when sending emails or WhatsApp.",
                                "Replaces inline graphic attached alongside digital client correspondence.")
                ));

        register("Default CC Addresses (Optional)", "email.defaultCc",
                "Zero impact on WhatsApp dispatches or PDF content.",
                List.of(
                        new MappedFunctionality("Automatic Team Carbon-Copy", "EmailService",
                                "Semicolon/comma-separated addresses automatically CC'd on every outbound business email.",
                                "Ensures managers or accounts team receive visible copies of client invoices/quotes.")
                ));

        register("Default Auto-BCC Archive (Optional)", "email.defaultBcc",
                "Hidden from external clients in email headers.",
                List.of(
                        new MappedFunctionality("Silent Compliance Archiving", "EmailService",
                                "Blind Carbon Copy address included on all dispatched business emails.",
                                "Maintains an off-system immutable compliance archive of every email sent.")
                ));

        // =========================================================================
        // TAB 5: WHATSAPP & WAHA
        // =========================================================================
        register("WAHA Docker Endpoint", "whatsapp.waha.endpoint",
                "Does not disrupt Email SMTP dispatch or local database operations.",
                List.of(
                        new MappedFunctionality("WAHA REST Bridge & QR Pairing", "WahaService • BusinessWhatsappApiClient",
                                "Server URL (e.g. http://localhost:3000) of the WhatsApp HTTP API container.",
                                "Controls where the ERP sends REST payloads for WhatsApp messaging, QR pairing, and PDF uploads.")
                ));

        register("Active WhatsApp Sender Number (from Master Lookup)", "whatsapp.sender.primary",
                "Does not disconnect secondary department channels unless fallback is triggered.",
                List.of(
                        new MappedFunctionality("Primary WhatsApp Session & Receipts Dispatch", "BusinessWhatsappApiClient • SettingsController",
                                "Default WhatsApp phone session used for payment receipts, briefings, and fallback routing.",
                                "Re-assigns the default outgoing sender number across WhatsApp share actions.")
                ));

        register("Custom Disconnected Error Message (Optional)", "whatsapp.disconnectedMessage",
                "Only shown in error dialogs when WAHA container/session is offline.",
                List.of(
                        new MappedFunctionality("WAHA Offline Operator Alert", "WahaService • Error Handler",
                                "Displayed to workstation users when clicking Send WhatsApp while QR session is disconnected.",
                                "Customizes operator instructions for re-linking WhatsApp Web.")
                ));

        register("Sales Invoices & Challans", "whatsapp.channel.sales",
                "Falls back to Primary Sender if left as Default.",
                List.of(
                        new MappedFunctionality("Sales Invoice & Challan WhatsApp Routing", "Sales Register • Order Dispatch",
                                "Dedicated WAHA sender session used when sending Sales Invoices or Delivery Challans.",
                                "Routes outward sales dispatch PDFs from a dedicated Sales/Billing WhatsApp number.")
                ));

        register("Purchase Orders & RFQs", "whatsapp.channel.purchase",
                "Falls back to Primary Sender if left as Default.",
                List.of(
                        new MappedFunctionality("Supplier RFQ & Purchase Order Routing", "Purchase Register • Procurement",
                                "Dedicated WAHA sender session used when messaging vendors.",
                                "Separates supplier procurement WhatsApp threads from customer billing chats.")
                ));

        register("Quotations & Estimates", "whatsapp.channel.quotation",
                "Falls back to Sales Channel / Primary Sender if left as Default.",
                List.of(
                        new MappedFunctionality("Quotation & Enquiry Conversion Sharing", "Quotation Register • EnquiriesController",
                                "Dedicated WAHA sender session used when sharing Quotation PDFs.",
                                "Routes client quote proposals through a dedicated Sales Inquiry WhatsApp line.")
                ));

        // =========================================================================
        // TAB 6: NOTIFICATIONS
        // =========================================================================
        register("Master Delivery Channels", "notifications.enabled / notifications.toasts",
                "Security & User Access logs are always recorded in Audit Trail regardless of UI preferences.",
                List.of(
                        new MappedFunctionality("Desktop Toast Popups & Notification Bell", "NotificationService • NotificationPreferenceService",
                                "Top-bar Notification Center badge count and transient bottom-right toast alerts.",
                                "Enables or mutes visual popups and notification feed updates for your active user profile.")
                ));

        register("Activity Categories", "notifications.categories.*",
                "Never disables underlying business transactions or audit logging.",
                List.of(
                        new MappedFunctionality("Module-Wise Notification Stream Filtering", "NotificationPreferenceService • Dashboard Bell",
                                "Controls which functional events (Sales, Inventory, Banking, GST, E-Way, Sync) appear in Notification Center.",
                                "Reduces workstation noise by hiding irrelevant modules for role-focused users.")
                ));

        // =========================================================================
        // TAB 7: SECURITY & SESSION
        // =========================================================================
        register("Root Disk Storage", "telemetry.disk",
                "Read-only live server telemetry; making changes on Settings does not wipe server disks.",
                List.of(
                        new MappedFunctionality("Oracle Cloud OCI Health Monitor", "Security Telemetry Card",
                                "Displays real-time root volume utilization on the cloud backend node.",
                                "Alerts admins before PostgreSQL or attachment storage reaches full capacity.")
                ));

        register("RAM Memory Utilization", "telemetry.ram",
                "Read-only live cloud JVM & OS telemetry.",
                List.of(
                        new MappedFunctionality("Cloud Backend Memory Watchdog", "Security Telemetry Card",
                                "Live heap/RAM utilization of the Spring Boot + PostgreSQL cloud instance.",
                                "Helps diagnose heavy report/export memory load.")
                ));

        register("Session Timeout (minutes)", "security.sessionTimeoutMinutes",
                "Does not discard unsaved drafts until lock protection engages.",
                List.of(
                        new MappedFunctionality("Workstation Inactivity Lock Watchdog", "SessionService",
                                "Global idle timer across mouse/keyboard events (allowed 5–120 minutes).",
                                "Automatically locks screen and requires re-authentication after this idle period.")
                ));

        register("Warning Before Logout (minutes)", "security.sessionWarningMinutes",
                "Must be strictly less than Session Timeout.",
                List.of(
                        new MappedFunctionality("Pre-Lock Countdown Toast / Warning", "SessionService",
                                "Warning notice shown before automatic session lock executes.",
                                "Gives active operators time to click Keep Working before forced logout.")
                ));

        register("Company Authentication / MFA Policy", "security.mfa.policy",
                "Does not alter independent Super Admin MFA toggle below.",
                List.of(
                        new MappedFunctionality("Login Authenticator Verification Gate", "AuthController • User Access Management",
                                "Controls 2FA/TOTP enforcement for Company Admins and standard workstation users.",
                                "CRITICAL SECURITY IMPACT: 'Required' forces TOTP setup for all team logins.")
                ));

        register("Super Admin MFA Required", "security.superadmin.mfa.enabled",
                "Isolated from Company Authentication Policy above.",
                List.of(
                        new MappedFunctionality("Super Admin Login & Elevated Action Shield", "AuthController",
                                "Hardware-independent TOTP check strictly for Super Admin accounts.",
                                "Enforces two-factor login protection on root licensing & system admin access.")
                ));

        register("Notify Admin by Email (Approval Link)", "registration.approval.notifyAdminEmail",
                "Managed exclusively by Company Administrators; defaults ON.",
                List.of(
                        new MappedFunctionality("Online User Activation Email Dispatch", "AuthService • RegistrationApprovalNotificationService",
                                "Sends a 72-hour single-use review & activation card email to active Company Admins when a self-registered user completes Email + TOTP verification.",
                                "Disabling stops approval alert emails; Admins can still review inside Registration Approvals.")
                ));

        register("Notify Admin by WhatsApp (Approval Link)", "registration.approval.notifyAdminWhatsapp",
                "Managed exclusively by Company Administrators; defaults ON and requires active WAHA session.",
                List.of(
                        new MappedFunctionality("Online User Activation WhatsApp Alert", "AuthService • RegistrationApprovalNotificationService • BusinessWhatsappService",
                                "Sends the tap-to-approve online verification link to Company Admin phone numbers via WAHA.",
                                "Disabling stops WhatsApp approval links without affecting Email alerts or in-app notifications.")
                ));

        register("Notify Applicant by Email (Approved / Denied)", "registration.decision.notifyUserEmail",
                "Managed exclusively by Company Administrators; defaults ON.",
                List.of(
                        new MappedFunctionality("Applicant Decision Confirmation Email", "AdminService • RegistrationApprovalLinkService • RegistrationApprovalNotificationService",
                                "Automatically emails the applicant back with assigned role/MFA status (if approved) or denial remarks (if rejected).",
                                "Triggered equally whether approved/denied via Online Link OR inside Desktop Registration Approvals.")
                ));

        register("Notify Applicant by WhatsApp (Approved / Denied)", "registration.decision.notifyUserWhatsapp",
                "Managed exclusively by Company Administrators; defaults ON and requires applicant phone + WAHA.",
                List.of(
                        new MappedFunctionality("Applicant Decision Confirmation WhatsApp", "AdminService • RegistrationApprovalLinkService • RegistrationApprovalNotificationService",
                                "Automatically sends a WhatsApp confirmation back to the applicant's registered mobile number upon approval or denial.",
                                "Triggered equally from Online Approval Link and Desktop Registration Approvals when enabled.")
                ));

        register("Active Pattern:", "reference.format",
                "Past saved document numbers in PostgreSQL remain immutable.",
                List.of(
                        new MappedFunctionality("Global Voucher & Reference Number Formatter", "ReferenceFormatRules",
                                "Template controlling prefix/date/sequence formatting for new documents.",
                                "Standardizes reference numbers generated across Invoices, Quotations, Enquiries, and Orders.")
                ));

        // =========================================================================
        // TAB 8: WORKSPACE & STORAGE
        // =========================================================================
        register("Connection mode", "deployment.mode",
                "Local database remains untouched when switching cleanly to Shared-Client.",
                List.of(
                        new MappedFunctionality("Standalone Local vs Cloud/Server Client Routing", "WorkspaceManager • DeploymentConnectionService",
                                "Determines whether Desktop boots an embedded local server or connects to a remote company server.",
                                "RESTART REQUIRED: Switching changes backend API authority and database host for this PC.")
                ));

        register("Environment", "deployment.environment",
                "Applies when Shared-Client or Cloud Sync is active.",
                List.of(
                        new MappedFunctionality("UAT Sandbox vs Live Production Endpoint Target", "DeploymentConnectionService",
                                "Switches API base endpoints between UAT staging and approved Production servers.",
                                "CRITICAL DATA BOUNDARY: Keep on PROD for live operations; use UAT strictly for testing.")
                ));

        register("Company server URL", "deployment.serverUrl",
                "Used only in Shared-Client / Cloud connection mode.",
                List.of(
                        new MappedFunctionality("API Client Base URL & Telemetry Heartbeat", "ApiClient • DeploymentConnectionService",
                                "HTTPS/HTTP host URL where all REST API calls and binary syncs are routed.",
                                "Modifying points this workstation to a different ERP server instance after verification.")
                ));

        register("Logs retention", "storage.retention.logsDays",
                "Never deletes business PDFs, attachments, or PostgreSQL database rows.",
                List.of(
                        new MappedFunctionality("Operational Log Auto-Purge", "WorkspaceSettingsService",
                                "Prunes old `.log` files in workspace logs folder older than configured days.",
                                "Lower days save disk space; higher days preserve longer troubleshooting history.")
                ));

        register("Reports retention", "storage.retention.reportsDays",
                "Original invoice/accounting database records remain permanently safe.",
                List.of(
                        new MappedFunctionality("Generated Report Cache Cleaner", "WorkspaceSettingsService",
                                "Purges cached temporary report files older than configured days.",
                                "Reclaims local disk space occupied by historical report exports.")
                ));

        register("Exports retention", "storage.retention.exportsDays",
                "User-saved files outside workspace exports directory are never touched.",
                List.of(
                        new MappedFunctionality("Excel & PDF Export Buffer Cleaner", "WorkspaceSettingsService",
                                "Cleans temporary export copies in workspace exports folder older than configured days.",
                                "Controls lifespan of workspace-staged download copies.")
                ));

        register("Diagnostic ZIP retention", "storage.retention.diagnosticsDays",
                "No impact on ERP transactions.",
                List.of(
                        new MappedFunctionality("Diagnostic Bundle Maintenance", "DiagnosticBundleService • WorkspaceSettingsService",
                                "Removes old troubleshooting `.zip` bundles generated for support teams.",
                                "Prevents accumulated diagnostic archives from filling local disk.")
                ));

        register("Import result retention", "storage.retention.importResultsDays",
                "Imported master data / transactions remain permanently in database.",
                List.of(
                        new MappedFunctionality("CSV / Excel Import Error Log Purger", "ImportController • WorkspaceSettingsService",
                                "Purges historical import summary/error sheets older than configured days.",
                                "Retains spreadsheet import audit feedback for the specified window.")
                ));

        register("Temporary files retention", "storage.retention.tempDays",
                "Zero impact on permanent business evidence.",
                List.of(
                        new MappedFunctionality("Temp Print & Preview Staging Cleanup", "WorkspaceSettingsService",
                                "Removes transient PDF preview renders and temp staging files.",
                                "Keeps OS temp and workspace scratch folder lean.")
                ));

        register("Old log archives", "storage.retention.compressLogs",
                "Compressed logs remain readable and searchable via archive viewers.",
                List.of(
                        new MappedFunctionality("Automatic GZIP Log Compression", "WorkspaceSettingsService",
                                "Compresses rotated diagnostic logs before retention expiry.",
                                "Significantly shrinks workspace storage footprint while keeping logs intact.")
                ));

        // =========================================================================
        // TAB 9: SHORTCUTS
        // =========================================================================
        register("Keyboard Shortcuts", "shortcuts.*",
                "Never overrides OS system hotkeys like Alt+Tab or Ctrl+Alt+Del.",
                List.of(
                        new MappedFunctionality("Global & Screen-Scoped Hotkey Dispatcher", "ShortcutRegistry • DashboardController",
                                "Binds keys (e.g., New Sale, Search, Save) dynamically in top menu tooltips and scene accelerators.",
                                "Immediate live update across all open tabs and register actions without restart.")
                ));

        // =========================================================================
        // TAB 10: APPLICATION UPDATES
        // =========================================================================
        register("Update Channel", "update.channel",
                "Never alters active company business data.",
                List.of(
                        new MappedFunctionality("GitHub Releases & Auto-Update Feed", "UpdateService",
                                "Selects release stream checked by update verifier (Stable Releases vs Pre-Release UAT).",
                                "Determines whether workstation prompts for production builds or preview candidates.")
                ));

        register("Current Version", "update.current",
                "Read-only embedded build metadata.",
                List.of(
                        new MappedFunctionality("Build Verification & License Telemetry", "BuildInfo • License Heartbeat",
                                "Reports active desktop binary version to licensing registry and updater.",
                                "Used to validate compatibility with cloud server API schemas.")
                ));

        register("Latest Available", "update.latest",
                "Fetched live from update service without forcing automatic install.",
                List.of(
                        new MappedFunctionality("Verified Installer Download & SHA-256 Check", "UpdateService • UpdateDialogs",
                                "Displays newest verified installer available for your OS platform.",
                                "Triggers Safe Rollback snapshot protection prior to applying any upgrade.")
                ));

        // =========================================================================
        // TAB 11: MODULE ACTIVATION
        // =========================================================================
        register("General Ledger & Double-Entry Accounting", "module.gl.enabled",
                "Disabling hides UI menus cleanly; zero journal rows are deleted from PostgreSQL.",
                List.of(
                        new MappedFunctionality("Sidebar Navigation, Auto-Posting & Financial Statements", "DashboardController • Accounting Posting Engine",
                                "Controls visibility of Chart of Accounts, Journal Vouchers, Trial Balance, P&L, and Balance Sheet.",
                                "When ON: Sales & Purchases auto-post debit/credit vouchers to General Ledger in real time.")
                ));

        register("GST Statutory Compliance & GSTR-2B Auto-Reconciliation", "module.gst.enabled",
                "Existing tax values on saved bills remain unchanged.",
                List.of(
                        new MappedFunctionality("Place of Supply Gating, GSTR-1 JSON & GSTR-2B Matching", "Statutory Module • GST Compliance Screen",
                                "Enables GSTR-1 exports, GSTR-2B ITC fuzzy matching, and strict 194Q/206C TDS rules.",
                                "Disabling bypasses strict GST portal reconciliation screens with zero runtime overhead.")
                ));

        register("Smart Operational Automations Suite", "module.automations.enabled",
                "Manual entry remains available even when automations are toggled off.",
                List.of(
                        new MappedFunctionality("3-Way PO/GRN/Bill Match, Safety Reorder & Credit Hard Stop", "Purchase Recon • Inventory • Sales Invoicing",
                                "Enforces credit limit invoice blocks, short-shipment debit notes, and low-stock reorder alerts.",
                                "When 'Credit Hard Stop' is ON, invoicing overdue customers above credit limit is blocked.")
                ));

        register("Executive Multi-Cadence Performance Briefing", "module.briefing.enabled",
                "Scheduled jobs do not execute if both WhatsApp and Email channels are unchecked.",
                List.of(
                        new MappedFunctionality("8:00 PM Automated Financial Summary Dispatcher", "Executive Briefing Scheduler • EmailService • WahaService",
                                "Compiles sales, collections, payables, cash balance, and aging totals into PDF/summary messages.",
                                "Dispatches on Daily, Weekly, Monthly, Quarterly, Half-Yearly, or Yearly schedules.")
                ));

        register("Executive Mobile Numbers:", "module.briefing.phones",
                "Only used by Executive Briefing WAHA WhatsApp dispatch.",
                List.of(
                        new MappedFunctionality("WhatsApp Executive Briefing Recipients", "Executive Briefing Dispatcher",
                                "Comma-separated or chip-tagged director mobile numbers for 8:00 PM WhatsApp reports.",
                                "All added numbers receive live business performance summaries via active WAHA sender.")
                ));

        register("Executive Email Addresses:", "module.briefing.emails",
                "Does not share addresses outside executive summary delivery.",
                List.of(
                        new MappedFunctionality("Email Executive Briefing Recipients", "Executive Briefing Dispatcher • EmailService",
                                "Recipient emails for scheduled financial summary emails & Test Briefing tool.",
                                "Controls which stakeholders receive automated P&L and cashflow briefings.")
                ));

        register("Annual Reporting Cycle:", "module.briefing.periodMode",
                "Does not alter Document Sequence fiscal years.",
                List.of(
                        new MappedFunctionality("Briefing Year-to-Date (YTD) Calculation Window", "Executive Briefing Engine",
                                "Determines April–March (Indian FY), Jan–Dec (Calendar), or Custom window for YTD totals.",
                                "Shifts cumulative Year-to-Date revenue and collection calculations in briefings.")
                ));

        register("Custom Cycle Start Month & Day:", "module.briefing.customStart",
                "Active only when Annual Reporting Cycle is set to Custom.",
                List.of(
                        new MappedFunctionality("Custom YTD Boundary Anchor", "Executive Briefing Engine",
                                "Starting Month/Day when calculating custom annual totals.",
                                "Adjusts custom YTD fiscal boundaries inside automated briefings.")
                ));

        register("Web Portal URL (Optional White-Label):", "module.briefing.portalUrl",
                "Does not alter backend server routing.",
                List.of(
                        new MappedFunctionality("White-Label CTA Link in Executive Briefings", "Executive Briefing HTML Email Generator",
                                "Clickable 'Open Dashboard' footer button inside executive summary emails.",
                                "Points leadership directly to your hosted Jasvi-Admin cloud portal.")
                ));

        register("Multi-Warehouse, Batch/Expiry (FEFO) & Serial Registry", "module.batchSerial.enabled",
                "Simple quantity stock tracking remains untouched when disabled.",
                List.of(
                        new MappedFunctionality("Depot Transfers, FEFO Dispatch & Serial Warranty Registry", "Inventory • Sales Line Items • GRN",
                                "Activates warehouse selector, Batch/Expiry date columns, and serial warranty tracking.",
                                "When ON: Sales enforce First-Expired First-Out batch picking and serial capture.")
                ));

        register("Smart Overdue Collections & Statement Dispatch", "module.collections.enabled",
                "Existing Communication Center dispatch logs remain preserved.",
                List.of(
                        new MappedFunctionality("Aging Analysis 1-Click & Bulk Payment Reminders", "Aging Analysis Screen • Party Statement PDF Generator",
                                "Enables severity-graded (30/60/90+ days) WhatsApp & Email reminders with Party Aging PDF attachments.",
                                "Controls automated/1-click overdue collection follow-ups directly from Aging reports.")
                ));

        register("Cooldown Guard:", "module.collections.cooldownHours",
                "Can still be manually overridden from Customer 360 if needed.",
                List.of(
                        new MappedFunctionality("Duplicate Reminder Spam Prevention Guard", "Collections Dispatch Service",
                                "Minimum hours (e.g. 24h, 48h, 72h) before the same party can be bulk-reminded again.",
                                "Protects customer relationships by blocking accidental repeated collection alerts.")
                ));

        register("Bank Statement Smart Narration Auto-Rules Engine", "module.bankRules.enabled",
                "Existing saved bank rules and reconciled entries stay safely in PostgreSQL when OFF.",
                List.of(
                        new MappedFunctionality("Bank Statement CSV/PDF Narration Rule Matcher", "Bank Statement Reconciliation Screen",
                                "Shows 'Remember Rule' dialogs & auto-suggests Expenses/Parties on recurring bank narrations.",
                                "When ON: Accelerates bank reconciliation from hours to minutes using learned narration patterns.")
                ));
    }

    private SettingsFieldImpactRegistry() {}

    private static void register(
            String labelText,
            String configKey,
            String notAffectedNote,
            List<MappedFunctionality> mappings) {
        String key = normalize(labelText);
        REGISTRY.put(key, new FieldImpactSpec(key, cleanTitle(labelText), configKey, notAffectedNote, mappings));
    }

    public static Optional<FieldImpactSpec> findForLabel(String rawLabel) {
        if (rawLabel == null || rawLabel.isBlank()) return Optional.empty();
        String norm = normalize(rawLabel);
        FieldImpactSpec direct = REGISTRY.get(norm);
        if (direct != null) return Optional.of(direct);
        // Handle trailing colon variants cleanly
        if (norm.endsWith(":")) {
            FieldImpactSpec withoutColon = REGISTRY.get(norm.substring(0, norm.length() - 1).trim());
            if (withoutColon != null) return Optional.of(withoutColon);
        } else {
            FieldImpactSpec withColon = REGISTRY.get(norm + ":");
            if (withColon != null) return Optional.of(withColon);
        }
        return Optional.empty();
    }

    private static String normalize(String text) {
        return text == null ? "" : text.replace("&amp;", "&").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private static String cleanTitle(String text) {
        if (text == null) return "";
        String t = text.replace("&amp;", "&").trim();
        return t.endsWith(":") ? t.substring(0, t.length() - 1).trim() : t;
    }
}
