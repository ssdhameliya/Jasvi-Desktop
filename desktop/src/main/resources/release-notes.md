# What's New in DSE ERP v11.0.97

### End-to-End GL Reconciliation Health, Profit & Margin Integrity & Trial Balance Verification (`GeneralLedgerService.java`, `GeneralLedgerController.java`, `ReportingService.java`, `InsightsService.java`, `ReportsController.java`)
- **Always-On Live GL Health Audit (`GeneralLedgerService.java`, `GeneralLedgerController.java`)**: General Ledger now automatically runs `reconciliationHealth()` on load/refresh and surfaces live `GL Health: Balanced / N Pending / N Issues` status directly in the toolbar header. Expanded audit scanning covers unposted `PAYMENT_RECEIPT`, `PURCHASE_PAYMENT`, `CREDIT_NOTE`, `DEBIT_NOTE`, `RETURN_REFUND`, `JOURNAL_DRAFT`, `SALE`/`PURCHASE` amount drifts, COA balance cache drift, Trial Balance closing Dr/Cr equilibrium, and unsettled Credit/Debit note adjustments in AR/AP controls.
- **1-Click Safe GL Auto-Post & Inventory/Costing Fixes (`GeneralLedgerService.java`, `GeneralLedgerController.java`, `BusinessOperationsService.java`, `PaymentIntegrityService.java`, `CreditDebitNoteService.java`)**: Fixed false Inventory (`1060`) variance by querying live `inventory_cost_state` valuation (recognizing `5020` periodic expense mode cleanly), removed silent GL posting exception swallowing so operational approvals and GL entries commit/fail atomically, and added `POST /api/accounting/reconcile-missing-gl` (`Auto-Post Missing GL & Sync`) with single-click document navigation inside the Health Audit dialog.
- **Full Dr/Cr Trial Balance Verification & Profit Margin Accuracy (`GeneralLedgerController.java`, `ReportingService.java`, `InsightsService.java`, `ReportsController.java`)**: Trial Balance validation now verifies BOTH Period movement (`Dr = Cr`) and Closing Debit vs Closing Credit equilibrium (respecting debit-normal vs credit-normal account types). Profitability Analysis now flags `ZERO COST RISK` (`₹0` COGS) invoices, and the Reports Dashboard Margin % divides ex-GST gross profit by `netTaxableSales` instead of GST-inclusive sales.
- **Credit Note Offset Hygiene, Additional Charge GL Routing & Multi-Bank Sub-Account Parity (`GeneralLedgerService.java`, `CashPositionService.java`, `BusinessOperationsService.java`, `ReturnService.java`, `FinancialStatementsService.java`, `FinancialStatementsController.java`)**: Excluded non-cash `Credit Note` / `Debit Note` (`INVOICE_OFFSET`) settlement rows from GL missing-entry warnings, Auto-Post repair, and gross cash flows; included `sales_charge` / `purchase_charge` additional charges in taxable GL revenue/expense lines instead of `5050` Rounding Adjustments; routed non-cash Return Refunds, Bank Recon settlements, and payment overloads to dedicated `102x` Bank sub-accounts via `resolveBankGlAccount(...)`; aligned Canonical GL inventory vs Periodic COGS, included open Credit/Debit notes and remaining GL Current Assets/Liabilities (e.g. `1090`/`2090` TDS) on Operational Balance Sheets, and surfaced a live clickable `GL Health` pill inside `Financial Statements`.

### Website Catalog Studio, Auth/Splash Glassmorphism & Semantic Action Palette (`WebsiteCatalogStudioDialog.java`, `WorkflowFocusManager.java`, `SettingsController.java`, `IconFactory.java`)
- **Website Catalog Studio Full-Page Layout, List Contrast, Multi-Photo Upload & Tab Traversal (`WebsiteCatalogStudioDialog.java`, `SettingsController.java`, `WorkflowFocusManager.java`, `light-theme.css`, `dark-theme.css`)**: Fixed `WorkflowFocusManager.isEffectivelyFocusable(...)` so `Tab` / `Shift+Tab` traverses cleanly across `TabPane` controls; unwrapped nested embedded `ScrollPane`s and re-enabled main Settings page `panelScroll` (`fillViewportMode = shortcutMode`) so KPI cards, 4 tabs, all fields, and action buttons stay visible and scroll smoothly; added soft-tinted Light/Dark `.catalog-studio-list` selection styling; added docked **`Save Product & Publish Live`** / **`Save Draft`**, server error propagation in `AdminApiClient.getShowcase()`, structured BOM/Standards tables with validation, and multi-file photo selection (`Upload Image(s)`) in **Photo & CAD Gallery**.
- **Splash/Auth Frosted Glass Card Geometry & Template/Rose Action Palette (`Splash.fxml`, `Login.fxml`, `EmailSettings.fxml`, `IconFactory.java`, `light-theme.css`, `dark-theme.css`)**: Bounded `.auth-unified-card` `maxHeight="-Infinity"` and raised `.auth-experience-v2` glassmorphism CSS specificity so panel background images render cleanly around frosted cards; moved `"template"`/`"module"` buttons to `erp-button-indigo` and replaced the dark maroon `9C` palette with bright Rose (`#f43f5e -> #e11d48 -> #be123c`).

# What's New in DSE ERP v11.0.96

### Customer -> New Sale & Supplier -> New Purchase Auto-Population Fix (`CustomerSaleContext.java`, `SupplierPurchaseContext.java`, `SalesController.java`, `PurchaseController.java`, `CustomerController.java`, `SupplierController.java`)
- **Fixed One-Shot Context Wipe During Screen Transition (`CustomerController.java`, `SupplierController.java`, `NavigationManager.java`, `WorkspaceTabManager.java`)**: Removed premature `CustomerSaleContext.clear()` / `SupplierPurchaseContext.clear()` calls inside `onScreenHidden()`, which were clearing the pre-selected Customer and Supplier immediately after `FXMLLoader.load()` before the asynchronous Sale/Purchase bootstrap finished applying them; contexts now clear only if navigation itself is blocked or cancelled.
- **Synchronous Pre-Selection Capture & Full Party Hydration (`CustomerSaleContext.java`, `SalesController.java`, `PurchaseController.java`, `PartyMasterController.java`)**: Capture `CustomerSaleContext` and `SupplierPurchaseContext` synchronously during `initialize()`, carry full `Party` details so Customers beyond the initial top-40 bootstrap list pre-fill reliably without extra queries, sync `cmbSupplier` editor display text alongside billing/delivery addresses and GSTIN, and preserve clean separation for Edit/Duplicate flows.

# What's New in DSE ERP v11.0.95

### Dynamic Website Catalog & 4-Tab UserView Studio (`WebsiteCatalogStudioDialog.java`, `AdminApiClient.java`, `ShowcaseService.java`, `ItemMasterController.java`, `SettingsController.java`)
- **4-Tab Website Showcase & Catalog Publisher (`WebsiteCatalogStudioDialog.java`)**: Added a native JavaFX 25 publisher reachable directly from the `Item Master` toolbar (`Website Catalog`) and `Settings → Company & Profile` (`Launch Website Catalog Studio`), supporting full CRUD + reordering + live/hidden toggles for `Products & Categories`, `Hero 3D Slider`, `Company & Contacts`, and `Logo, Identity & Social Links`.
- **Direct ERP Item Master & Media Bridge (`ItemService`, `AdminShowcaseController.java`, `BrandingService`)**: Added `Import from Item Master` pre-fill, native PNG/JPG/WEBP product/CAD/logo uploads (`/api/admin/showcase/media`), one-click `Copy from ERP Company Settings` / `Use ERP Invoice Logo`, live UAT/PROD/Local target environment awareness, and automatic schema v2 migration/seeding of all existing live UAT Hydrotest Catalog data in `ShowcaseService.java`.

### Customer/Supplier Direct Transactions, Active/Inactive Row Actions & Universal Profile-Style Menus (`PartyMasterController.java`, `IconFactory.java`, `ThemeManager.java`, `light-theme.css`, `dark-theme.css`, `app-dialog.css`)
- **New Sale Under Customer & New Purchase Under Supplier (`PartyMasterController.java`, `CustomerController.java`, `SupplierController.java`, `Customer.fxml`, `Suppliers.fxml`)**: Added **New Sale** in Customer Master (toolbar + row **Actions** menu + right-click context menu, pre-selecting the customer via `CustomerSaleContext`) and **New Purchase** in Supplier Master (toolbar + row **Actions** menu + right-click context menu, pre-selecting the supplier via `SupplierPurchaseContext`), with active-party and permission guards.
- **Direct Active / Inactive Toggle Under Actions (`PartyMasterController.java`, `UserAccessController.java`)**: Added **Mark Active** / **Mark Inactive** actions directly inside row **Actions** dropdowns and right-click context menus for Customers and Suppliers (and **Activate User** / **Deactivate User** in User Access), persisting asynchronously with confirmation, audit/notification tracking, and KPI refresh.
- **Universal Profile-Style Action Lists & Popup/Dialog Parity (`IconFactory.java`, `ThemeManager.java`, `light-theme.css`, `dark-theme.css`, `app-dialog.css`)**: Fixed standalone `ContextMenu` and dialog `MenuButton` styling inheritance so every screen, table row `Actions` list, right-click menu, and popup dialog renders with the same bold semantic colors, icons, spacing, and crisp contrast as the top-bar Profile dropdown in both **Light** and **Dark** themes.

# What's New in DSE ERP v11.0.94

### Communication Center Dispatch Grouping & Executive Briefing Audit Clarity (`CommunicationCenterController.java`, `CommunicationInspectionDialog.java`, `ExecutiveBriefingScheduler.java`, `SupportService.java`)
- **Date-Partitioned Automated Broadcast Grouping (`CommunicationCenterController.java`)**: Fixed `groupKey(...)` for non-document dispatches (`entityId <= 0`, such as `BRIEFING` and direct `WHATSAPP_MESSAGE`) to partition by local dispatch date and briefing cadence, preventing multi-day automated briefings from merging into fake `Resend #13 (14/14)` chains while preserving cross-midnight retry grouping for numbered documents (`SALE`, `PURCHASE`, `QUOTATION`, returns, `ENQUIRY`).
- **Scheduled Broadcast Labels & Inspector Guard (`CommunicationCenterController.java`, `CommunicationInspectionDialog.java`)**: Automated `BRIEFING` runs now display `Scheduled` (or `Scheduled (1/2)` / `Run #2 (2/2)` for same-day reruns), inspect under `DELIVERY TIMELINE FOR THIS BRIEFING DATE`, and disable document-template `Re-send` actions on system-generated briefings.
- **Descriptive Briefing Subjects & Cadence Labels (`ExecutiveBriefingScheduler.java`, `SupportService.java`)**: Persists the actual rendered briefing subject/period in `communication_log` and maps Daily, Weekly, Monthly, Quarterly, Half-Yearly, and Yearly cadences accurately in the Communication Center feed.
- **High-Speed Notification Center & System Diagnostics Scrolling + Selected Badge Contrast (`NotificationCenterController.java`, `SystemDiagnosticsDialog.java`, `ErpAgentService.java`, `light-theme.css`, `dark-theme.css`, `app-dialog.css`)**: Replaced per-row inline `setStyle` cascades and per-scroll icon re-allocations with CSS classes and cached cell graphics, bypassed heavy software-pipeline window shadows (`dse-sw-pipeline`), switched log reading to fast tail reads, widened diagnostics date filters (`dpFrom`/`dpTo`), offloaded blocking notification actions off the FX thread, widened the Notification Center category rail, and fixed invisible white-on-pale category count pills when selected.
- **Ecosystem-Wide Dialog Latency, Scroll-Allocation & Loading Skeleton Elimination (`CompanyTemplateLinkDialogController.java`, `ClientRegistryController.java`, `PurchaseReconController.java`, `BankExpenseController.java`, `BankStatementController.java`, `BankReconciliationRulesDialog.java`, `Classy3DLoadingView.java`)**: Offloaded Company Template catalog/mapping loads and saves onto `UiTaskExecutor`, cached reusable hyperlinks/tooltips/icons across virtualized table and combo cells to stop per-scroll allocations, added a 180 ms `PauseTransition` search debounce in Bank Reconciliation Rules, and added `Classy3DLoadingView.finishTableLoading`/`finishListLoading`/`replaceTabContent`/`replaceHostContent` cleanup across registers and inspection dialogs so animated loading skeletons stop and detach immediately once data arrives.

# What's New in DSE ERP v11.0.93

### Zero-Hardcode Multi-Company SuperAdmin Access, Stealth Login & MFA Alignment (`MasterDataService.java`, `LicenseVerifierService.java`, `AuthService.java`, `AdminService.java`, `LoginController.java`)
- **`SUPER ADMIN ACCESS` Master Data Lookup (`MasterDataService.java`, `MasterDataController.java`)**: Added a protected `SUPERADMIN_ACCESS` (`SAA`) Master Lookup category where `Value` = Company Name (e.g., `Jasvi Creation`, `JASVI INDUSTRIES`, `D.S. Engineering`) and `Description` = Machine ID (or `*` for any workstation). Invisible in UI and `403`-blocked across all Master APIs for every non-`SUPER_ADMIN` role.
- **Zero Hardcoded Company Names (`LicenseVerifierService.java`, `SetupService.java`)**: Removed literal `"JASVI INDUSTRIES"` ownership checks; owner/HQ context now resolves dynamically from the `SUPER ADMIN ACCESS` lookup, Master Ed25519 Private Signing Key possession, or `JASVI_MASTER_HQ=true`.
- **User-Defined `SUPER_ADMIN` Accounts & Full Login Role Hiding (`AdminService.java`, `AuthService.java`, `LoginController.java`)**: `GET /api/auth/login-roles` now hides `SUPER_ADMIN` everywhere on every deployment, while `AdminService.roles()` allows logged-in SuperAdmins to create custom-named SuperAdmin accounts in User Management. Added in-memory **Owner Stealth Mode** on Login (`Ctrl+Shift+S` or 5 quick clicks on the top Login emblem) with zero `Remember Me` persistence.
- **SuperAdmin MFA Recovery Consistency (`AuthService.java`, `LicensingApiController.java`, `LicenseRenewalDialogController.java`)**: Unified pre-login Platform Owner Recovery with `security.superadmin.mfa.enabled` (`NO` vs `YES`) so turning SuperAdmin MFA OFF skips OTP checks cleanly, turning MFA ON before QR scan never deadlocks recovery, and `/api/license/recovery-policy` exposes `superAdminMfaRequired`.

# What's New in DSE ERP v11.0.92

### Full-Speed Direct CDN Update Downloads (`UpdateDistributionService.java`, `UpdateDistributionController.java`, `UpdateService.java`, `UpdateDialogs.java`)
- **Zero-Relay Signed CDN Redirection (`/api/updates/assets/{assetId}`)**: Updated `UpdateDistributionService.resolveAsset(...)` and `UpdateDistributionController.asset(...)` to return GitHub's validated `302` signed CDN `Location` (`*.githubusercontent.com`) directly to Desktop clients instead of proxying installer bytes through the server VM, eliminating the `~5 MB/s` server relay cap while preserving server-only `DSE_GITHUB_UPDATE_TOKEN` isolation and SHA-256 verification.
- **Throttled Updater Progress & Accurate Transfer Speed (`UpdateService.java`, `UpdateDialogs.java`)**: Reset stream timing after HTTP headers/redirects finish and throttled JavaFX progress repaints to ~10 Hz so high-speed downloads stay responsive without UI-thread flooding.
- **Compact Security Notification iPhone Pill Sizing (`SecuritySettingsPanel.fxml`, `light-theme.css`, `dark-theme.css`)**: Removed full-width stretching on the Self-Registration Admin/Applicant Email and WhatsApp toggle buttons and enforced crisp white icon contrast on selected green pills across Light and Dark themes.

# What's New in DSE ERP v11.0.91

### Executive 3D Animated & Glassmorphism Startup / Auth / Setup Experience
- **Native JavaFX 25 3D & Aurora Glassmorphism Backdrop (`Auth3dMotionSupport.java`, `AuthExperienceEnhancer.java`)**:
  - Added hardware-accelerated JavaFX 3D `SubScene` precision gyroscope geometry (`PerspectiveCamera`, multi-axis orbital `MeshView` rings, faceted prism core, dynamic lighting, and cursor-driven 3D parallax) plus smooth drifting aurora bokeh orbs behind frosted translucent cards across **Splash**, **Login**, **Forgot Password**, **Registration**, **Email Settings**, and **Setup Wizard** screens.
  - Strictly theme-synchronized for both **Light** (sapphire crystalline frosted glass) and **Dark** (cosmic obsidian glass rim-lighting) modes, coexisting cleanly with Settings-managed panel wallpapers (`BrandImagePresenter`), with zero controller color leaks and automatic lifecycle disposal on screen exit.
- **Smooth Choreography & Splash Progress Transitions (`SplashController.java`, `LoginController.java`, `SetupWizardController.java`, `light-theme.css`, `dark-theme.css`)**:
  - Added staggered entrance animations (`Fade` + cubic-ease lift), smooth `Timeline`-interpolated Splash progress bar fill + active stage row highlight pulse, and fluid cross-fade/slide panel swaps for **Login ↔ Forgot Password**, **MFA OTP reveal**, and **Setup Wizard** steps.
  - Added software-pipeline safe mode (`prism.order=sw` detection in `Auth3dMotionSupport.java`), static cached aurora backdrops, panel wallpaper `CacheHint.SPEED` caching (`BrandImagePresenter.java`), and a per-keystroke focus-rewire guard (`LoginController.java`) so typing remains instant across Login, Registration, Reset Password, Email Settings, and Setup Wizard screens.
- **Company-Scoped User Registration, Company Codes & Cross-Node Visibility (`V11_0_104`, `AuthService.java`, `RegistrationApprovalNotificationService.java`, `ClientRegistryService.java`, `RegistrationController.java`, `RegistrationApprovalsController.java`, `ClientRegistryController.java`)**:
  - Added auto-generated unique `Company Code` support (`PREFIX-###`), automatic single-company lock vs multi-company `Company Code` resolution (`GET /api/auth/registration/resolve-company`), strict Company Admin approval routing, `SUPER_ADMIN` cross-company filterable approval queues, and live pending-registration visibility relayed from local nodes via client heartbeats.
- **Ed25519 Licensing Security Hardening & Key Rotation (`Ed25519CryptoUtil.java`, `ClientRegistryService.java`, `SecurityHardeningRegressionTest.java`)**:
  - Removed hardcoded private signing keys from source, enforced external `JASVI_LICENSE_PRIVATE_KEY` / workspace key storage, rotated `EMBEDDED_PUBLIC_KEY_BASE64`, and added security hardening regression tests.

# What's New in DSE ERP v11.0.90

### Dedicated Feedback Reference (`FBK/`), Feedback Templates, Inline Signature Images & High-Contrast iOS Toggles
- **Dedicated Client Feedback Reference Sequence (`MasterDataService.java`, `EnquiryService.java`, `CommunicationCenterController.java`)**:
  - Separated website feedback submissions from RFQ enquiries by introducing `REF_FEEDBACK` (`FBK/DD-MM-YYYY/XXXX`) in Master Data Reference Formats, eliminating `ENQ/...` numbering on client feedback entries while preserving independent sequence counters.
- **Dedicated Feedback Visitor Acknowledgement Template (`NotificationTemplateCatalog.java`, `EnquiryNotificationDispatcher.java`, `MessageTemplateService.java`)**:
  - Registered `feedback_client_ack` (*Website Feedback Visitor Acknowledgement*, 28 total user-customizable templates in **Settings → Notification Templates**) for both HTML/Plain-Text Email and WAHA WhatsApp, populating rating (`{Rating}`), feedback reference (`{FeedbackNo}` / `{EnquiryNo}`), comments (`{Message}`), company details, and text signature (`email.signature`).
- **Inline Email Signature Image Attachment (`EnquiryNotificationDispatcher.java`)**:
  - Connected `EnquiryNotificationDispatcher` to Settings-managed `email.signature.image` (from PostgreSQL `server_resource` `BUSINESS_ASSET` or configured file path, governed by `email.signature.attachToEmail`) and embedded `cid:signatureImage` directly inside enquiry and feedback acknowledgement cards above the company footer.
- **High-Contrast iPhone Toggle Switch Refinement (`light-theme.css`, `dark-theme.css`)**:
  - Increased switch geometry (`46x24px` pill track) and boosted border/text weight on `.skip-gstin-pill`, `.enquiry-switch-pill`, and `.enquiry-active-pill` across Light and Dark themes for clear visual focus in both Customer/Supplier Master screens and modals.
- **Responsive Telemetry Popup Toolbars & Zero Status Truncation (`ClientRegistryController.java`, `UiArchitectureContractTest.java`)**:
  - Removed hardcoded `setMinWidth(1320)` and converted the single-row `HBox` toolbars in `showUserTelemetryDialog` and `showUserDailyWorkBreakdownDialog` into width-bound wrapping `FlowPane` groups inside `applyWideWorkspace90(...)` sizing so **Refresh Telemetry** and action buttons never clip off the right edge on smaller or DPI-scaled displays.
  - Increased `colActiveStatus` minimum width (`155px`), removed competing resize-policy overrides, and unified `applyToggleRoleStyle(...)` so `"Online • Cloud"` badges and `User Summary` toggle buttons never clip or lose text contrast.
- **Universal Bank Statement PDF Decryption, SBI Multi-Line Header & Column Mapper (`PdfTableExtractor.java`, `UniversalBankStatementParser.java`, `BankStatementColumnMappingDialog.java`)**:
  - Upgraded PDF decryption (`BouncyCastleProvider` registration, raw/trimmed password fallback, bank-specific hints, strict error separation) and expanded header/preamble extraction for 1–3 stacked lines (`Ref No/ Cheque No`), SBI `Statement From` / `Account Number` / `Branch Name`, and `"Page no. X"` footers.
  - Added interactive **Map Columns** workflow with reusable per-bank/signature profiles saved via Settings so any bank template works uniformly.

# What's New in DSE ERP v11.0.89

### Skip GSTIN iOS Toggle Switch, Vibrant Eye-Focusing Theme Badges & Quotation Conversion Fix
- **Skip GSTIN iOS Toggle Switch for Unregistered Parties (`PartyDialog.fxml`, `PartyDialogController.java`, `light-theme.css`, `dark-theme.css`)**:
  - Maintained default mandatory GSTIN requirement (`Skip GSTIN: OFF`) with 15-character statutory format and checksum validation for both Customers and Suppliers.
  - Added an eye-catching, high-contrast iOS / iPhone-style toggle switch (`Skip GSTIN: ON (Unregistered)`) in Card 1 (Statutory Taxation & Fast-Track Identity). When toggled ON, statutory GSTIN validation is cleanly bypassed for that record, enabling immediate creation/update of retail customers, unregistered dealers, and overseas vendors without blocking.
  - Unregistered Customers created with Skip GSTIN are full commercial profiles (`enquiry_only = false`), eligible for Quotations and Orders.
  - Existing records without GSTIN automatically initialize with Skip GSTIN = ON to prevent save blocking.
  - Re-engineered JavaFX multi-layer background CSS architecture for `.check-box.ios-toggle-switch` so that the white circle knob is always visible (left when OFF, right when ON) across both Light and Dark themes with zero theme leakage.
- **Missing GSTIN Toolbar Filter Pill Parity (`Suppliers.fxml`, `Customer.fxml`, `PartyMasterController.java`)**:
  - Added the matching `Enquiry / Missing GSTIN` filter pill to the `Suppliers Master` toolbar, establishing 100% parity with `Customers Master`.
- **Enquiry-to-Quotation Customer Dropdown Race Condition Fix (`QuotationEditorController.java`, `EnquiriesController.java`)**:
  - Implemented `equals(Object)` and `hashCode()` on `CustomerChoice` record to ensure JavaFX selection tracking survives asynchronous master loading.
  - In `applyQuotationMasters()`, preserved `currentSelection`, re-matched against loaded customer list, and synchronized `cmbCustomer.getEditor().setText(match.display())`.
  - In `selectQuotationCustomer()`, ensured both `setValue` and `getEditor().setText` are synchronized so the selected customer is never cleared upon opening the Quotation Editor.
  - In `EnquiriesController.java` (`showCustomerResolutionDialog`), added active customer fallback if candidate list is empty, and added `cellFactory` and `buttonCell` to guarantee reliable display.

# What's New in DSE ERP v11.0.88

### Website Enquiry Visitor WhatsApp, Auto-Customer Enquiry Flag & Full-Customer Quotation Gate
- **Visitor WhatsApp Acknowledgement on UserView Enquiries (`NotificationTemplateCatalog.java`, `EnquiryNotificationDispatcher.java`)**:
  - Enabled WhatsApp template support (`enquiry_client_ack`, customizable in Settings → Notification Templates Studio) and automatic post-commit WhatsApp acknowledgements when website visitors submit RFQs or contact enquiries with a valid mobile number, logged in `communication_log` and `enquiry_activity`.
- **Auto-Created Enquiry Customers (`Enquiry = ON`) & Missing GSTIN Indicators (`V11_0_99`, `EnquiryService.java`, `PartyMasterController.java`, `Customer.fxml`)**:
  - Automatically creates unmatched UserView RFQ leads in `party_master` with `enquiry_only = true` (`Enquiry = ON`) so Customers Master stays synchronized across workstations, displaying clear `ENQUIRY • NO GSTIN` and `Missing GSTIN` badges plus a quick filter in Customers Master.
- **Full Customer Profile Gate Before Quotation (`PartyDialogController.java`, `QuotationService.java`, `EnquiriesController.java`, `QuotationEditorController.java`)**:
  - Added the `Enquiry Profile (Provisional)` ON/OFF toggle in Party Dialog (disabled and OFF for new system Customers requiring GSTIN and for any Customer with GSTIN), and blocked Quotation creation until provisional enquiry customers are completed with a valid GSTIN.

# What's New in DSE ERP v11.0.87

### Oracle VM WAHA Loopback Fix & Custom Disconnected Error Persistence
- **Restored Oracle Cloud VM Loopback Normalization (`WahaApiClient.java`, `WahaApiClientLoopbackTest.java`)**:
  - Restored and hardened server-side WAHA endpoint loopback normalization so UAT and PROD Oracle Cloud endpoints (`144.24.109.1`, `130.210.35.1`, `api-uat.jasviindustries.in`, `api.jasviindustries.in`) route cleanly to `http://127.0.0.1:...` inside the backend host instead of failing on blocked external NAT ports, protected by automated JUnit regression tests.
- **Preserved Custom Disconnected Error Message & Eliminated HTTP 500 Send Errors (`BusinessWhatsappService.java`, `SettingsController.java`)**:
  - Fixed `Settings → WhatsApp & WAHA → Check Status` (`testWhatsappConnection`) accidentally overwriting saved `whatsapp.waha.disconnected_message` and `whatsapp.waha.api_key` with empty strings, normalized offline health & QR error messages (`testConnection`, `getQrCode`) through `normalizeErrorMessage(...)` so custom disconnected messages display consistently across status checks, QR scans, and sends, and removed duplicate Docker notice concatenation from Settings alerts.
  - Loaded live server WAHA settings on tab open, synchronized `whatsapp.enabled` / `whatsapp.waha.enabled`, expanded `isDisconnectedOrAuthError` across offline/timeout/unpaired/starting/HTTP failures, and returned structured `SendResponse` errors (honoring configured custom disconnected messages) instead of raw HTTP 500 Server Errors.

# What's New in DSE ERP v11.0.86

### Sales-Style Enquiry Inspection, Settings-Driven Emails & Quotation Source Reliability
- **90%-Screen Enquiry & Feedback Inspection Dialog (`EnquiryDocumentInspectionDialog.java`, `EnquiriesController.java`, `DocumentInspectionScaffold.java`)**:
  - Replaced the narrow scrolling Enquiry Inspection popup with a full-viewport (~90% screen) Sales-style `DocumentInspectionScaffold` workspace featuring a hero reference header with copy & status/priority badges, 4 colorized overview summary cards, 3 organized tabs (**Requirements & Specifications**, **Follow-Up & Workflow**, and lazy-loaded **Activity Log**), and a scrollable multi-action bottom dock.
- **100% Settings-Driven Enquiry Emails & Desktop-Only Admin Alerts (`EnquiryNotificationDispatcher.java`, `NotificationTemplateCatalog.java`, `PublicEnquiryViewController.java`)**:
  - Registered `enquiry_admin_alert` and `enquiry_client_ack` in `NotificationTemplateCatalog` (27 total templates, customizable via **Settings → Notification Templates** in HTML Card or Plain Text mode) and removed hardcoded organization branding and the Admin email `Open Enquiry on Mobile / Browser` button so admin follow-up stays inside `Jasvi-Desktop`.
- **Quotation Source Master Dropdown Fix (`QuotationEditorController.java`, `SearchableComboBoxHelper.java`, `MasterDataService.java`, `ReferenceDataCache.java`)**:
  - Fixed a navigation race where `QuotationController.onScreenHidden()` cancelled shared `"quotation-*"` tasks launched during `QuotationEditorController.initialize()`, replaced `setOnShowing` overwrites with `showingProperty()` listeners so `cmbSource` reloads live on open, ensured `QUOTATION_SOURCE` category initialization, and prevented empty list caching in `ReferenceDataCache`.
- **Website Inquiry Intake Consolidation (`Jasvi-UserView`)**:
  - Removed static `wa.me` browser redirects on `index.html`, `products.html`, `product-detail.html`, and `contact.html` so all product and contact inquiries flow directly into the ERP `POST /api/public/showcase/rfq` pipeline.
  - Updated all Website Quick Feedback modals and Contact Feedback forms (`index.html`, `products.html`, `product-detail.html`, `about.html`, `contact.html`, `engineering-lab.html`, `js/catalog-data.js`) to capture distinct **End User Name**, **Company / Organization**, **Mobile / Phone**, and **Email Address** fields (`PublicFeedbackRequest` + `EnquiryService.submitPublicFeedback`).
- **Unified ERP Email & WhatsApp Transmission for Enquiries & Feedback (`EnquiriesController.java`, `EnquiryDocumentInspectionDialog.java`, `SupportService.java`, `MessageTemplateService.java`)**:
  - Replaced external browser `wa.me` and `mailto:` launches across both Enquiries & Feedback tables and inspection docks with Sales/Quotation-standard **`WhatsappTransmissionDialog`** (`Send WhatsApp`) and **`EmailTransmissionDialog`** (`Send Email`) modals backed by `BusinessWhatsappApiClient.sendText`, `EmailService.send`, `LiveOperationDialog`, and `communication_log` / `enquiry_activity` audit recording.
- **Bidirectional Atomic Enquiry ↔ Quotation Linkage & Feedback Website Placeholder (`V11_0_98`, `QuotationService.java`, `QuotationController.java`, `QuotationDocumentInspectionDialog.java`, `EnquiriesList.fxml`)**:
  - Added `source_enquiry_id` and `source_enquiry_no` on `quotation_header` (`V11_0_98`) with transactional back-linking inside `QuotationService.save(...)`, clickable `Quotation No.` links in Enquiries, clickable `Enquiry Ref` links and `Open Enquiry` inspection action in Quotations, explicit **End User / Company / Mobile / Email** columns in Client Feedback, and a UI-only **Push to Website** placeholder action.
- **Explicit Customer Match Confirmation & Server WAHA Diagnostics (`EnquiryService.java`, `EnquiriesController.java`, `BusinessWhatsappService.java`, `SettingsController.java`, `scripts/linux/setup-waha.sh`)**:
  - Replaced silent auto-creation of Customers on **Convert to Quotation** with a read-only `GET /api/enquiries/{id}/customer-match` check (matching Email, Phone, Name, and close/inactive candidates) and an interactive confirmation dialog to **Link Existing Customer** or **Create New Customer** before writing to `party_master`.
  - Replaced the 600 ms blind background sleep in `BusinessWhatsappService.startDockerEngine()` with synchronous Docker CLI/daemon diagnostics, port 3000 startup polling, real error surfacing in Settings, and a Linux UAT WAHA setup script (`scripts/linux/setup-waha.sh`).

# What's New in DSE ERP v11.0.85

### 2-Tab Enquiries & Feedback Register, User Profile Avatars & Expanded Team Chat
- **Separated Website Enquiries & Client Feedback Tabs (`EnquiriesList.fxml`, `EnquiriesController.java`, `EnquiryService.java`)**:
  - Split `EnquiriesList` into two dedicated tabs — **Enquiries & RFQs** and **Client Feedback & Ratings** — with full-width proportional tables, star ratings, modal inspection dialogs, and standardized multi-option Actions menus (including Quotation conversion, WhatsApp, and Email reply).
  - Fixed `/api/public/enquiry-view` public security whitelist, WhatsApp Company Phone fallback (`EnquiryNotificationDispatcher`), Quotation `Source` pre-selection (`QuotationEditorController`), and technical spec fields on `Jasvi-UserView` (`contact.html`).
- **User Profile Picture Upload, Top Header Avatar & Team Chat Display (`V11_0_97`, `Profile.fxml`, `ProfileController.java`, `DashboardController.java`, `TeamChatRosterPopup.java`)**:
  - Added PNG/JPG profile photo upload & removal in **My Profile** (`PUT /api/profile/avatar`, `DELETE /api/profile/avatar`) with automatic 256×256 square cropping, PostgreSQL persistence, circular top-bar user dropdown avatar, and live Team Chat directory/conversation avatar sync.
  - Expanded `TeamChatRosterPopup` (`720×680`), docked chat panels, and detached pop-out windows for comfortable multi-channel visibility.

# What's New in DSE ERP v11.0.84

### Dynamic Website Enquiry Pipeline, Lookup Numbering & Mobile Quick-View (`Jasvi-UserView` Integration)
- **PostgreSQL Enquiry Register & Master Data Lookup Reference (`V11_0_96`, `EnquiryService`, `MasterDataService`, `PublicShowcaseController`)**:
  - Persisted live `Jasvi-UserView` Contact/RFQ, Engineering Lab, Product Detail, and Feedback submissions into `public_enquiries` and `enquiry_activity` using Admin-editable `REF_ENQUIRY` Master Data lookup numbering, honeypot/rate-limit protection, scoped CORS, and `LicenseSecurityInterceptor` public bypass.
- **Multi-Channel `ADMIN`/`SUPER_ADMIN` Alerts, Zero-App Mobile Card & Desktop Enquiries (`EnquiryNotificationDispatcher`, `PublicEnquiryViewController`, `EnquiriesList.fxml`)**:
  - Dispatched post-commit async WhatsApp (`BusinessWhatsappService`), Email (`EmailOutboxService`), and in-app Desktop notifications with an HMAC-SHA256 signed mobile browser card (`/api/public/enquiry-view`) and a new **Website Enquiries** Desktop register with `NotificationCenter` deep-linking and 1-click Quotation conversion.

### Email Outbox, Auto-Retry, CC/BCC & Expanded Template Studio (Rules 4, 5, 10, 17 & 23)
- **Durable Email Outbox & Exponential-Backoff Retry (`EmailOutboxService.java`, `EmailOutboxDialog.java`, `BusinessEmailController.java`)**:
  - Persisted every outbound email into `email_outbox` (`V11_0_93`) with automated retry backoff (`2m -> 10m -> 30m`), automatic audit logging (`EMAIL_SENT` / `EMAIL_FAILED`), Admin failure notifications, and an interactive Settings → Email Outbox Queue viewer with instant manual retry.
  - Added `CC` and `BCC` support across `EmailTransmissionDialog`, company default `email.default.cc`/`email.default.bcc` settings, and `multipart/alternative` HTML+plain text bodies in `SmtpMailService`.
  - Expanded `NotificationTemplateCatalog` to **25** business & system events (`bank_unreconciled_digest`, `subscription_expiry_warning`, `subscription_renewal_receipt`) with both HTML Card and Standard Plain Text customization.

### Per-Bank GL Sub-Accounts, 3-Way BRS & GST Bank Charges (Rules 4, 5, 10 & 17)
- **Automated Bank GL Sub-Accounts & 3-Way Reconciliation (`GeneralLedgerService.java`, `BankReconciliationService.java`, `BankStatementExportHelper.java`)**:
  - Automatically resolves and provisions distinct `1021+` GL Bank Asset sub-accounts per bank statement account (aggregated cleanly with `1010`/`102x` in Trial Balance control checks) and surfaces GL ledger balance + GL-vs-Statement variance directly in CA BRS PDF & Excel reports.
  - Added GST ITC split accounting (`CGST 9% + SGST 9%` vs `IGST 18%` on `1081`/`1082`/`1083`) in Quick Expense creation (`BankStatementQuickEntryDialog.java`), a weekly unreconciled digest scheduler (`BankStatementDigestScheduler`), and removed hardcoded company defaults from `UniversalBankStatementParser`.

### Subscription Watchdog, Dynamic Plan Renewal & Enterprise Audit Tracking (Rules 4, 5, 10, 16 & 17)
- **Automated Expiry Watchdog, Cloud Pull & Monthly Telemetry Rollup (`SubscriptionLifecycleScheduler.java`, `LicenseRenewalDialogController.java`, `ClientRegistryController.java`, `GlobalAuditController.java`)**:
  - Added daily subscription lifecycle monitoring (`30/15/7/1` days expiry notices, grace/expired alerts, `>=90%` seat utilization, and `48h` offline terminal warnings) plus automated renewal confirmation receipts.
  - Upgraded `LicenseRenewalDialog` with dynamic plan tier selection, UTR payment proof submission, one-click Cloud License Sync (`POST /api/license/cloud-refresh`), and zero hardcoded commercial fallbacks.
  - Added `client_telemetry_monthly_summary` archival before 30-day purge (`Monthly Archive` viewer in Client Registry) and extended Global Audit module filters/references for `BANK_STATEMENT`, `EXPENSE`, `LICENSE`, and `COMMUNICATION`.

### Bank Statement Auto-Match Precision & Match-Rate Intelligence (Rule 4, Rule 5, Rule 10 & Rule 17)
- **Precision Ambiguity Guards & Optimal Contested Assignment (`BankReconciliationService.java`, `BankStatementController.java`)**:
  - Added close-tie / ambiguity detection (`delta < 12` points or unverified amount-only matches), keeping ambiguous rows unchecked by default and preventing low-confidence guesses from locking invoices in `claimedDocs`.
  - Upgraded `previewAutoMatch` from greedy single-pass to uniqueness-first multi-candidate assignment with same-account `REV`/`BOUNCE` pair isolation (`BOUNCE`).
- **Pre-Recorded Payments (`payment_record`), Supplier Bill Refs, PAN & FIFO Multi-Split (`BankReconciliationService.java`)**:
  - Added `RECORDED_PAYMENT` reconciliation linking existing staff-recorded Receipts and Vendor Payments directly to imported bank rows without duplicating `paidAmount` or GL vouchers.
  - Added `purchase.referenceNo` document matching, 10-character PAN (`gstin[2..12]`), prefix-token party matching, oldest-first FIFO ordering for up to 6-invoice `MULTI_SPLIT` sets, and universal `party_bank_alias` learning.

### Separated MFA Policies, Reset-Only Incident Tickets & Dynamic Password Reset UI (Rule 4, Rule 5, Rule 10 & Rule 17)
- **Independent Super Admin MFA Flag & Role Alignment (`AuthService.java`, `AdminService.java`, `SupportService.java`, `SettingsController.java`, `UserDialogController.java`, `V11_0_94__superadmin_independent_mfa_flag.sql`)**:
  - Separated Super Admin MFA (`security.superadmin.mfa.enabled` = `Yes`/`No`, editable strictly by Super Admin) from the Company MFA Policy (`REQUIRED` = Admin & all underlying users forced, `ADMIN_CONTROLLED` = Admin exempt / per-user staff control, `DISABLED` = no MFA across Admin & staff).
  - Resolved policy-vs-enforcement mismatches so Admin UI, Admin API, and Login/Reset Auth evaluate identically.
- **Reset-Only Support Tickets & Dynamic Forgot Password Controls (`AuthService.java`, `AuthDtos.java`, `AuthApiClient.java`, `LoginController.java`)**:
  - Scoped `SEC-XXXXXX` security incident ticket escalation exclusively to Admin Forgot Password / reset failures (wrong Email OTP or wrong Authenticator TOTP), preventing premature tickets on login attempts.
  - Dynamically enabled/disabled Forgot Password verification fields (`txtResetOtp`, `txtResetTotp`, `txtNewPassword`, `txtConfirmPassword`, `btnResetPassword`) based on challenge readiness and server `totpRequired` status.

# What's New in DSE ERP v11.0.83

### Unified Installer Emblem, Menu Bar Branding & Legacy Logo Cleanup (Rule 4, Rule 5, Rule 10, Rule 12 & Rule 16)
- **Bundled Installer & Application Icon Refresh (`DSE-ERP.ico`, `logo-1024.png`, `desktop/src/main/resources/logo.png`)**:
  - Replaced all legacy bundled 3D diamond / `DS ENGINEERS PVT LTD` artwork across Windows `.exe` installer/shortcuts (`DSE-ERP.ico`, multi-res `16x16` through `256x256`), macOS `.dmg`/`.app` master icon (`logo-1024.png`, `1024x1024`), and runtime `/logo.png` fallback (`512x512`) with the new square emblem (`Logo_Final.png`), and removed the unreferenced legacy `server/src/main/resources/logo.png` asset.
- **Persistent ERP Menu Bar Brand Header (`Dashboard.fxml`, `DashboardController.java`, `light-theme.css`, `dark-theme.css`)**:
  - Added the brand header (`sidebarBrandHeader` / `imgSidebarBrandLogo`) at the top of the navigation menu bar and a compact top bar emblem (`topBarBrandLogoBox` / `imgTopBarBrandLogo`) that displays automatically when the sidebar is collapsed, styled with strict Light & Dark theme parity.
- **Settings-Level Logo Precedence & Pre-Login Emblem Parity (`BrandingService.java`, `LoginController.java`, `SplashController.java`, `RegistrationController.java`, `EmailSettingsController.java`, `SetupWizard.fxml`, `SetupWizardController.java`, `TeamChatDockOverlay.java`)**:
  - Preserved full precedence for company Settings-level logos (`application.markImagePath` and `company.logoPath`) across Taskbar/Dock, Stage windows, Menu Bar, and post-login surfaces via `BrandingService.effectiveMarkImage()`, while falling back cleanly to the bundled `/logo.png` emblem across Setup Wizard, Splash, Login, Registration, Email Settings, and Team Chat when no Settings mark is uploaded.

### Bank Statement Auto Match v2, Calibrated Suggestion %, Smart Rules & Matching Popup Fixes (Rule 4, Rule 5, Rule 7, Rule 10, Rule 11, Rule 13 & Rule 17)
- **Unified Server-Side Auto Match Console (`BankReconciliationService.java`, `BankReconciliationController.java`, `BankStatementController.java`)**:
  - Replaced sequential N+1 client HTTP scans in **Auto Match Suggestions** with a single collision-free server preview (`previewAutoMatchBatch` / `previewAutoMatchAccount`) featuring document reservation (preventing duplicate invoice suggestions), multi-invoice 1-to-Many subset-sum split matching (`MULTI_SPLIT`), unified **Smart Rules (`SUGGEST`)** review, and **Inter-Bank Contra Pair** auto-detection.
- **Calibrated 100-Point Suggestion % & Indian GST Taxable TDS (`BankReconciliationService.java`, `V11_0_91__bank_rules_v2_and_party_aliases.sql`)**:
  - Fixed substring false positives (`TECH`/`BANK`/`SHREE` tokens) using whole-word boundary matching + expanded Indian business stop-words, added date-causality scoring, penalized excess overpayments so unmatchable amounts aren't pre-selected, calculated Statutory TDS (`0.1%` / `1%` / `2%` / `5%` / `10%`) against **pre-GST Taxable Value** (`subtotal`) as well as invoice total, and added self-learning UPI VPA / counterparty alias memory (`party_bank_alias`) on confirmed matches.
- **Matching Popups Calculation & Display Fixes (`BankStatementController.java`, `BankReconciliationService.java`)**:
  - Fixed the `₹1.00` round-off discrepancy (`absDiff < 1.00`) so configured `payment.bankMatchRoundingTolerance` (`₹0–₹5`) works identically on server save and dialog preview; integrated statutory TDS into `Match Transaction` residual & settlement status (`Full Match + TDS`), added semantic `%` badges on `Score`, formatted popup dates via `BusinessClock.formatDate`, parsed UTR references in Auto Match, fixed dynamic table widths, and updated `Avg Confidence` live with filters and selection.
- **Smart Rules v2 (`BankReconciliationRuleService.java`, `BankReconciliationRulesDialog.java`)**:
  - Added **Min/Max Amount Range**, **`REGEX`**, **Channel Filter**, **Bank Account Scope**, **`MATCH_PARTY_FIFO`** (auto-allocating recurring party payments oldest-first or posting advance entries), **`CONTRA`** transfers, **Single-Rule execution isolation** (`applySingleRule`), and **Discover Rules from History** one-click rule creation.

### Dynamic Notification Template Studio & Dual Email Rendering Mode (HTML Card vs Standard Plain Text) (Rule 4, Rule 5, Rule 10, Rule 12, Rule 16 & Rule 17)
- **Unified Catalog & Dynamic Template Engine (`NotificationTemplateCatalog.java`, `TokenTemplateEngine.java`, `ServerNotificationTemplateService.java`, `MessageTemplateService.java`)**:
  - Replaced hardcoded Email and WhatsApp bodies across all notification triggers (Commercial Documents, Aging Collections, GST Rule 36(4) Notice, OTP & MFA Enrollment, Admin Lockout Escalation / Unlock / Recovery Reset, Executive Briefings, Scheduled Reports, Storage Health Alerts, SMTP Diagnostic Test, Unlicensed Instance Alert, and License Activation) with PostgreSQL `application_setting`-backed customizable templates using safe `{Token}` placeholders.
  - Added role-based template protection in both Settings Studio and `SupportService` (`ADMIN`/`SUPER_ADMIN` required for format mode, Auth/Security, and Automation templates; `SUPER_ADMIN` required for Licensing templates).
- **Company-Wide & Per-Template `HTML` vs `STANDARD` Plain Text Email Mode (`EmailSettingsPanel.fxml`, `SettingsController.java`, `EmailTransmissionDialog.java`, `PaymentTransmissionDialog.java`)**:
  - Added Default Email Rendering Format (`HTML Card View` / `Standard Plain Text`) under **Settings → Email** (`email.format.mode`) plus per-template override (`Inherit Company Default` / `HTML Card View` / `Standard Plain Text`) in the upgraded **Email & WhatsApp Template Studio** with Category filtering, dynamic per-event `{Token}` insertion pills, and Browser HTML/Standard preview.
- **Hardcoded Identity & Infrastructure Literal Cleanup (Rule 17)**:
  - Removed hardcoded sample GSTINs (`24ABCDE1234F1Z5`), sample SBI bank fallbacks, hardcoded server IPs (`130.210.35.1` / `144.24.109.1`), and hardcoded `"Jasvi Industries"` / `"DSE ERP"` notification fallbacks in runtime senders in favor of `application.properties` / Settings-driven configuration (`company.name`, `payment.*`, `licensing.*`, `dse.public-url.*`, `dse.server.address.*`).

### Machine Activation Ergonomics, Server Host Resolution & Email Activation Channel (Rule 4, Rule 5, Rule 9, Rule 10 & Rule 16)
- **Resolved Cloud Server Host Label Discrepancy (`LicenseRenewalDialogController.java`)**:
  - Fixed `lblServerHost` in the Subscription & Machine Activation dialog, which previously mirrored the workstation's own Machine ID; it now dynamically resolves and displays the actual connected server host and environment (e.g. `api.jasviindustries.in (Oracle Cloud)` / `api-uat.jasviindustries.in (Oracle Cloud UAT)` / `localhost:8080`), eliminating user confusion.
- **Added Enterprise Email Activation Channel (`LicenseRenewalDialog.fxml`, `LicenseRenewalDialogController.java`, `LicensingApiController.java`)**:
  - Added primary **Send Machine ID via Email** (`btnSendEmailLead`) action alongside WhatsApp, pre-filling a standardized activation draft to the Super Admin's official email address (`supportEmail` from catalog API, resolving to `shailesh.sdhameliya@gmail.com`) with Company Name, Machine Hardware ID, and Connected Host, complete with clipboard auto-copy fallback when desktop mail clients are unavailable.

### Admin Lockout Self-Recovery & Super Admin Escalation Hardening (Rule 4, Rule 10 & Rule 16)
- **Delayed Super Admin Escalation Until Permanent Lock (`AuthService.java`, `AuthController.java`, `AuthDtos.java`, `AuthOtpService.java`)**:
  - Updated 3-attempt Admin login/MFA lockout (`FAILED_PASSWORD` / `FAILED_MFA`) so Super Admin Email & WhatsApp alerts (`#SEC-XXXXXX`) are no longer dispatched prematurely when the Administrator is eligible for self-service *Forgot Password* recovery (while still escalating immediately when self-reset is unavailable due to daily limit or missing email).
  - Escalated to `PERMANENT_LOCK` with a single Super Admin `#SEC-XXXXXX` incident notification (carrying client IP) only when the 1st *Forgot Password* OTP or TOTP verification fails while locked, configured `@Transactional(noRollbackFor = IllegalArgumentException.class)` on `AuthOtpService` verification/lookup methods to eliminate `UnexpectedRollbackException` (`Transaction silently rolled back because it has been marked as rollback-only`) when catching invalid OTP attempts, and fixed WhatsApp failure logging in `WahaApiClient` and `SecurityIncidentNotifier`.
- **Desktop Lockout Banner & Reset Recovery Flow (`AuthApiClient.java`, `LoginController.java`)**:
  - Added HTTP 400 `OperationResponse` parsing for `completePasswordReset` and `AccountLockoutException` propagation across Forgot Password and login MFA completion so failed recovery immediately returns to the login screen with the live `#SEC-XXXXXX` unlock tracker, and separated temporary Forgot-Password-eligible lock messaging from escalated permanent-lock alerts.

### Super Admin Managed Multi-Factor Authentication (MFA) Alignment (Rule 4, Rule 5, Rule 10 & Rule 16)
- **Eliminated UI/Backend Contradiction for Super Admin MFA (`AuthService.java`, `UserDialogController.java`)**:
  - Updated `AuthService.requiresMfa()` and `mfaForRequestedUser()` so under the active `ADMIN_CONTROLLED` policy, `SUPER_ADMIN` accounts follow the database `mfa_enabled` flag rather than being unconditionally bypassed, ensuring the `Require Two-Factor (MFA)` checkbox actually governs authentication on login.
  - Aligned `UserDialogController.applyRoleSecurityPolicy()` to recognize both `ADMIN` and `SUPER_ADMIN` roles, keeping the MFA checkbox enabled and interactive so administrators can configure Authenticator enrollment for Super Admin without UI discrepancies.

### Moveable Floating Chat Launcher & New Group Dialog Fix (Rule 5, Rule 10, Rule 11, Rule 12 & Rule 16)
- **Fixed New Group Modal Freeze & `TKStage` NPE (`TeamChatRosterPopup.java`, `DialogOwnerResolver.java`, `TeamChatService.java`)**:
  - Unwrapped `PopupWindow` owners in `DialogOwnerResolver` to the primary `Stage`, hid the auto-hiding roster popup before opening `Create Team Channel`, upgraded the dialog with semantic field icons, Light/Dark styling, blank-name validation, and comfortable bounds, and pushed a `DIRECTORY` SSE refresh to invited members upon group creation.
- **Moveable Bottom-Right Jasvi Logo Launcher & Doubled Roster Popup (`TeamChatDockOverlay.java`, `TeamChatRosterPopup.java`, `Dashboard.fxml`)**:
  - Removed the fixed Team Chat icon from the top bar and added a prominent `74×74px` draggable circular Jasvi logo medallion (`BrandingService.applicationMarkImage()`) at the bottom-right corner with a high-visibility `16px` live presence dot, unread badge, and right-click `Snap to Bottom-Right`.
  - Doubled the `Team Chat & Live Status` roster popover (`560×560` responsive) with one-click live presence toggle pills (`Available` / `Busy` / `Away` / `Offline`), explicit `Save` + blur auto-save custom note box with confirmation pill, preserved manual `Offline` across heartbeats, initials avatars, semantic status badges, and zero-overlap upward placement cleanly above the launcher.

- **Populated GSTR-1 Table 9B (`CDNR`) & Actions Menu (`GstComplianceController.java`, `Gstr1Service.java`)**:
  - Wired posted Sales Credit Notes into `GSTR-1 Table 9B: CDNR` (resolving registered party GSTINs, computing POS/tax rates, adjusting GSTR-3B outward tax liability, adding `Credit Notes` to `Table 13`, and binding the `Actions` menu to view Credit Notes / Original Invoices).
  - Hardened server `Gstr1Service` CDNR queries to join `party_master` for GSTIN fallback, exclude cancelled/void notes, and keep inward `PURCHASE_RETURN` supplier debit notes out of outward GSTR-1 CDNR.

### Bank Continuity Detector, Sales Intelligence, COA Auto-Provisioning & Workspace Polish (Rule 4, Rule 5, Rule 7, Rule 10, Rule 12 & Rule 17)
- **Bank Statement Continuity & Gap Detector (`BankReconciliationController.java`, `BankReconciliationService.java`, `UniversalBankStatementImportDialog.java`)**:
  - Added pre-import `POST /api/bank-statements/imports/continuity-check` verification flagging date gaps, period overlaps, and opening-vs-prior-closing balance mismatches across sequential imports of the same bank account before posting.
- **Sales Live Customer Health Pill, Net Exposure Check & Party/Slab Pricing (`SalesController.java`, `Customer360Service.java`, `CustomerPriceListDialog.java`, `V11_0_92__sales_customer_health_and_pricing.sql`)**:
  - Added live customer credit health indicators (`Net Due`, `Overdue Bills`, `Credit Used %`, `Last Payment`), optional party `credit_limit` evaluating real net receivable exposure on `saveSale()`, last-sold rate with 1-click **Use Last Rate**, purchase cost, live line margin % with below-cost warning, and customer-specific price lists / quantity break slabs.
- **GL COA Auto-Provisioning, Full-Width Bank History & Stale Dev Backend Guard (`GeneralLedgerService.java`, `CreditDebitNoteService.java`, `BankStatementController.java`, `RuntimeBootstrapper.java`)**:
  - Fixed `getAccountIdOrDefault(...)` `NoResultException` / `EmptyResultDataAccessException` handling so missing Chart of Accounts codes cleanly auto-provision via `INSERT ... ON CONFLICT RETURNING id`.
  - Unlocked the `Bank Statement History` modal to full 90% screen width with a compact 4-column filter bar and `Batch Ref`, `Total Credits`, `Total Debits`, and `Reconciled` columns.
  - Enforced `devSourceFingerprint` verification in `RuntimeBootstrapper` + `RuntimeController` so IntelliJ launches automatically replace stale dev backends when source code changes.

# What's New in DSE ERP v11.0.82

### Team Chat Distributed Read-Loop Fix & SSE `text/event-stream` Exception Hardening (Rule 4, Rule 10 & Rule 16)
- **Eliminated Infinite Distributed `READ` Storm (`TeamChatWindowPane.java`, `TeamChatService.java`)**:
  - Updated `TeamChatWindowPane` to apply peer `READ` events in memory (`✓` → `✓✓`) without reloading messages or re-invoking `markLatestRead()`, added a strict monotonic `lastMarkedReadId` guard, made `TeamChatService.markRead()` idempotent, and excluded the reader from `READ` SSE echoes.
- **SSE Exception & Thread-Safety Hardening (`ApiExceptionHandler.java`, `TeamChatSseBroker.java`)**:
  - Added dedicated handling for `AsyncRequestNotUsableException` / `AsyncRequestTimeoutException` and `text/event-stream` responses in `ApiExceptionHandler` (returning `204 No Content` instead of a `HashMap` JSON error), and synchronized per-`SseEmitter` sends between keepalives and virtual-thread dispatches.

# What's New in DSE ERP v11.0.81

### Team Chat Stability, SSE Keepalive & HikariCP Contention Fix (Rule 4, Rule 10 & Rule 16)
- **Eliminated `PRESENCE` & `/directory` Storm (`TeamChatService.java`, `TeamChatManager.java`)**:
  - Updated 25-second presence heartbeats so SSE `PRESENCE` broadcasts occur only on actual status/note changes, patched presence updates in-memory on the desktop without full `/directory` re-fetches, debounced message-triggered directory syncs, and guarded concurrent membership/presence inserts idempotently.
- **Non-Blocking Async SSE Broker, Keepalive & Clean Disconnect (`TeamChatSseBroker.java`, `SecurityConfig.java`, `TeamChatApiClient.java`)**:
  - Dispatched SSE events asynchronously off Tomcat HTTP request threads on Java 25 virtual threads, added 20-second `: keepalive` SSE frames for reverse-proxy/Caddy stability, capped per-user SSE connections, permitted `DispatcherType.ASYNC` in `SecurityConfig`, and added `401/403` stop + exponential backoff + immediate stream close on logout.

# What's New in DSE ERP v11.0.80

### MS Teams Live Presence & Facebook Messenger-Style Multi-Window Team Chat (Rule 4, Rule 5, Rule 9, Rule 10, Rule 12, Rule 13 & Rule 17)
- **Live Company Internal Chat, Group Channels & Admin ↔ Super Admin Support (`V11_0_90__team_chat_and_presence.sql`, `TeamChatController`, `TeamChatService`, `TeamChatSseBroker`)**:
  - Added real-time SSE-pushed team messaging (`#general`, custom multi-member Group Channels, and 1-on-1 Direct Messages) for internal company users plus a role-gated **Super Admin Support** escalation channel between Company `ADMIN` and `SUPER_ADMIN` (isolated from non-admin staff).
  - Added live MS Teams presence indicators (**Available**, **Busy / DND**, **Away**, **Offline**) with custom status notes, 25s heartbeats, and automatic offline expiry.
- **Facebook Messenger-Style Simultaneous Multi-Chat Dock & Pop-Out Windows (`TeamChatDockOverlay`, `TeamChatWindowPane`, `TeamChatPopoutWindow`, `TeamChatRosterPopup`)**:
  - Users can open and chat across multiple teammates/channels side-by-side at the bottom-right of any ERP screen, collapse boxes into unread-badged pills, or pop out any conversation into an independent OS window (`Modality.NONE`) with synced Light & Dark CSS themes.
  - Supports uploading & downloading files (PDF, Excel, Word, Images, ZIP, etc., backed up under `Attachments/chat/`), `Ctrl+V` clipboard screenshot paste, drag-and-drop attachments, inline image preview/zoom, clickable ERP document link cards, reply/quote, quick emoji reactions, edit/delete, in-chat search, typing indicators, and read receipts (`✓✓`).

### General Ledger, Financial Statements, Aging & GST Remediation + UI Fixes (Rule 4, Rule 5, Rule 7, Rule 8, Rule 9, Rule 11, Rule 12 & Rule 16)
- **General Ledger & Dialog Ergonomics (`GeneralLedger.fxml`, `GeneralLedgerController.java`)**:
  - Replaced legacy client-side fallback with server-backed journal pagination, added **GL Health Check** (`90%` screen workspace sizing via `PopupTableWorkspace.applyWideWorkspace90` with expanded tables) and **Fiscal Year-End Closing Wizard** (`PopupTableWorkspace.prepareDialog` with `409` business-conflict warning handling), wired **Reverse Voucher** in the inspection modal, consolidated `Export Excel`/`Export PDF` into a unified color-icon **Export** `MenuButton` (Excel, CSV, PDF), and completed deep-link navigation to Credit Notes, Debit Notes, and Bank Expenses.
- **Financial Statements, Aging Analysis, Account Ledger & GST Compliance (`FinancialStatementsController`, `AgingAnalysisController`, `AccountLedgerDialog`, `GstComplianceController`)**:
  - Switched Financial Statements to canonical GL data with Cash Flow statement, Prior Period comparison, pruned `TreeTableView` dynamic widths, and `AccountLedgerDialog` drill-down (with party ledger mode, export permission gate, and repeating PDF headers).
  - Fixed Aging Analysis audit timeline `partyId` and phone icon bindings, wired **Post Monthly ITC Offset to GL** in `GstComplianceCenter`, and resolved runtime FXML errors in `ExcelDesigner.fxml` (`%` resource lookup) and `Import.fxml` (inline `SVGPath` graphic).

### Multi-Tenant White-Label OS Taskbar, Shortcut, macOS Dock & Neutral Installer Branding (Rule 4, Rule 5, Rule 9, Rule 10 & Rule 16)
- **Neutral Multi-Company Installer Artwork (`DSE-ERP.ico`, `logo-1024.png`, `logo.png`)**:
  - Replaced legacy company-specific installer artwork with a neutral multi-resolution geometric enterprise ERP icon (`16×16` through `256×256` ICO frames and `1024×1024` macOS `.icns` master PNG) while keeping updater/package technical filenames unchanged.
- **Native Win32 Taskbar, Shortcut & macOS Dock Branding Bridge (`IcoEncoder.java`, `NativeAppBranding.java`, `SceneManager.java`, `BrandingService.java`, `ConfigManager.java`)**:
  - Added pure-Java multi-resolution `.ico` encoding and Java 25 FFM Win32 Shell integration (`SetCurrentProcessExplicitAppUserModelID`, `SHGetPropertyStoreForWindow`, `WM_SETICON`, per-user `.lnk` `IShellLinkW` + `IPropertyStore` synchronization, and `SHChangeNotify`) so configured Settings marks update running Windows taskbar buttons and user shortcuts per tenant workspace.
  - Added `java.awt.Taskbar` Dock icon synchronization for macOS after JavaFX Glass initialization without introducing external dependencies.
- **First-Run Public Branding Synchronization (`Main.java`, `SharedAssetBridge.java`)**:
  - Added pre-login `SharedAssetBridge.syncPublicBranding()` execution during `completeFirstRun()` and aligned alias fallback (`application.mark`, `application.banner`, `invoice.header.logo`) and stale asset cleanup across Shared Client startups.

# What's New in DSE ERP v11.0.79

### Application Stage & Taskbar Branding Alignment (Rule 4, Rule 5, Rule 10 & Rule 16)
- **Pre-Show Configuration Load & Multi-Resolution Square Taskbar Icons (`Main.java`, `SceneManager.java`, `SharedAssetBridge.java`, `SettingsController.java`)**:
  - Loaded workspace configuration before `SceneManager.initialize(stage)` when configured so the application title and custom Settings Application Mark (`application.markImagePath`, with `company.logoPath` fallback) bind to `primaryStage` before Windows displays the window handle.
  - Replaced single raw icon assignment with multi-resolution square icon generation (`16×16`, `32×32`, `48×48`, `64×64`, `128×128`, `256×256` bilinear-resampled frames) so Windows updates both `ICON_SMALL` (titlebar) and `ICON_BIG` (taskbar) cleanly even for non-square uploaded marks, and ensured asynchronous shared asset synchronization refreshes the active shell title, footer, and Stage icon without blocking the JavaFX thread.

### Bank Statement Reconciliation Evolution: Per-Line Audit References, Indian UTR Parsing, Quick Modals & CA BRS Reports (Rule 4, Rule 5, Rule 7, Rule 10, Rule 11, Rule 12 & Rule 16)
- **Unique Per-Transaction Line References (`BST/00001-001`) Across Full ERP Stack**:
  - Separated batch import identity (`BST/00001`) from unique row-level line references (`BST/00001-001`) via `V11_0_87__bank_statement_line_reference.sql` with automated backfill and unique indexing.
  - Propagated row-level `transaction_reference` seamlessly into Bank Statement table, Quick Bank/Expense vouchers (`BankExpenseController`), Purchase Reconciliation, Sales/Purchase inspections, and Global Search (`SupportService`).
- **Indian Banking Narration & Real UTR Extractor (`BankNarrationParser`, `UniversalBankStatementParser`)**:
  - Automatically detects transfer channels (`UPI`, `NEFT`, `IMPS`, `RTGS`, `CHQ`, `ACH`, `POS`, `CHARGES`), extracts real 10–20 digit UTR/RRN/Cheque IDs when Ref No. is blank, and displays clickable channel pills, counterparty names, Channel filter dropdown, and 1-click Copy UTR action.
- **Stay-on-Screen Quick Posting Workflows (`BankStatementQuickEntryDialog`)**:
  - Added non-disruptive in-screen Quick Expense (with single-row *"Remember rule"* toggle), Quick Bank Entry / Internal Contra Transfer, Quick Customer/Supplier Advance Receipt/Payment, and interactive No-Match fallback choices preserving filter and scroll state.
- **Running Balance Verification Bar, Consolidated Account Date-Range View & CA BRS Export (`BankStatementExportHelper`)**:
  - Added live Opening vs. Calculated Closing vs. Bank Closing verification strip and balanced/variance badge, consolidated per-account view across overlapping imports, and toolbar Export menu for Filtered Excel/PDF and CA-ready BRS Summary + Uncleared Schedules.
- **Smart Auto-Rule Persistence Hardening & Streamlined Compact Workspace (`V11_0_89`, `BankStatement.fxml`, `BankStatementController`)**:
  - Widened `bank_statement_transaction.suggested_match_type` from `VARCHAR(20)` to `VARCHAR(255)` with length guarding in `BankReconciliationRuleService`, eliminating `character varying(20)` overflows on Smart Rule suggestions.
  - Streamlined workspace layout: 60% compact non-truncating KPI cards, `36px` table header height, single-line smart compact narration rows (`38px`, stripping duplicate channel/UTR/IFSC noise while preserving full narration on hover tooltip and `Actions -> View Transaction Details`), multi-link `+N` interactive pill revealing remaining linked vouchers/invoices, batch status badge unified on the balance bar, `Reset` and `Refresh` actions positioned beside `Batch Progress` in the filter strip, and consolidated bottom bulk + automation footer (`Move to Expense`, `Move to Bank Entry`, `Reviewed`, `Ignore`, `Auto Match Suggestions`, `Rules`, `Run Rules`).

### Sale & Purchase Additional Charge Update Persistence Fix (Rule 4, Rule 10, Rule 16 & Rule 17)
- **Eliminated Duplicate Sequence Key Violations on Invoice Charge Updates (`SalesChargeRepository.java`, `PurchaseChargeRepository.java`, `BusinessOperationsService.java`)**:
  - Fixed a JPA/Hibernate `ActionQueue` ordering race condition where editing or modifying additional charges on an existing Sale or Purchase invoice triggered `uq_sales_charge_sequence` / `uq_purchase_charge_sequence` (`23505` duplicate key violation) because `IDENTITY`-generated inserts executed ahead of pending entity deletions.
  - Replaced derived deletes with `@Modifying(flushAutomatically = true)` bulk JPQL deletes in `SalesChargeRepository` and `PurchaseChargeRepository` (preserving managed parent header entities with `clearAutomatically = false`), paired with explicit repository `flush()` calls in `replaceSaleCharges`, `replacePurchaseCharges`, `replaceSaleLines`, and `replacePurchaseLines`.
  - Added regression verification in `ChargeReplacementOrderContractTest` and real PostgreSQL test coverage in `PostgresWorkflowIntegrationTest`.

# What's New in DSE ERP v11.0.78

### Smart GSTIN-First Customer & Supplier Loader with Live GST Portal Auto-Fetch (Rule 4, Rule 10, Rule 11, Rule 16 & Rule 17)
- **Zero-Manual-Entry Smart Onboarding (`ImportService.java`, `ImportController.java`)**:
  - Implemented smart dual-mode onboarding: If an import file contains a valid GSTIN, secondary identity fields (`name`, `address`, `contact_person`) are no longer mandatory. The system automatically fetches authentic trade name, legal entity name, and registered office address from the live GST portal via `TallyAutomationApiClient`.
  - In the import column mapping step, `name` is now conditionally optional when `gstin` is mapped, avoiding false blocking validation errors.
- **Strict Statutory Validation & Zero Mock Data Rejection Enforcement (`GstinValidator.java`, `ImportService.java`)**:
  - Enforced 15-character GSTIN structure, valid state code, PAN syntax, and statutory Luhn Modulo 36 checksum verification.
  - Per Rule 17: If the live GST portal is unreachable, unverified, or returns no valid taxpayer profile and the party name is omitted, the row is **strictly rejected** with diagnostic rejection feedback (`Party Name is blank and Live GST Portal lookup is unavailable / unverified... Rejection enforced (Zero Mock Data)`), completely preventing synthetic or hallucinated mock data.
- **In-Workbook & Database Duplicate Detection**:
  - Added automated preflight conflict detection flagging duplicate GSTINs within the same workbook and alerting when a GSTIN is already registered to another existing customer or supplier.
- **Dynamic 3-Format Template Generation (`ImportTemplateService.java`, `ImportModuleRegistry.java`)**:
  - Re-ordered customer and supplier template columns (`party_code`, `gstin`, `name`, `contact_person`, `phone`, `email`, `address`, `opening_balance`, `is_active`).
  - Added header hover tooltips and dynamic dual-mode sample rows across dynamically generated `.xlsx`, `.xls`, and `.csv` files.

### SuperAdmin Company Document Template Linking & 90% Viewport Bounds Redesign (Rule 5, Rule 7, Rule 8, Rule 11 & Rule 12)
- **Content-Adaptive 90% Modal Bounds & Zero Truncation (`CompanyTemplateLinkDialog.fxml`, `CompanyTemplateLinkDialogController.java`)**:
  - Redesigned the Company Template Linking modal to occupy 90% of screen width and height (`0.90 * visualBounds`), eliminating all text clipping, ellipsis truncation, or awkward modal sizing.
  - Cleaned up dropdown selection persistence so selecting or tabbing out never wipes populated selections.
  - Full Light and Dark theme parity with semantic badge indicators and operation-tagged cards (SALES, PURCHASE, QUOTATION, RETURNS).
- **Universal Multi-Company Document Mapping (`CompanyTemplateLinkingService.java`, `V11_0_86__company_template_linking.sql`)**:
  - Backed by PostgreSQL persistence storing active document template associations per company profile.

### Excel Studio Modernization & Centralized Formatting Toolbars (Rule 4, Rule 5, Rule 9, Rule 10 & Rule 11)
- **Native Excel-Style Formatting Palette (`ExcelDesigner.fxml`, `ExcelDesignerController.java`)**:
  - Introduced standard formatting controls: Currency (`₹`), Percent (`%`), Comma (`,`), and Format Painter / Format Cell.
  - Streamlined toolbar visibility to keep high-frequency daily actions prominent and clutter-free.
  - Centralized semantic icon coverage with complete test compliance (`CentralButtonIconCoverageTest`).

# What's New in DSE ERP v11.0.77

### Complete Removal & Total Decoupling of Legacy PDF Studio (Rule 1, Rule 4, Rule 10, Rule 16 & Rule 17)
- **Direct BAU Production PDF Flow (`TaxInvoicePdfGenerator`, `ProfessionalDocumentRenderer`, `SalesTaxInvoiceService`)**:
  - Completely bypassed and eliminated the experimental `PdfStudioRenderer`, `TemplateStorageService`, and secondary PDF template overrides.
  - Standard enterprise PDF rendering across all operational business channels (Desktop View/Print, Email transmission, WhatsApp auto-send, and Server REST render endpoints) directly and exclusively invokes standard canonical document engines (`TaxInvoicePdfGenerator` and `ProfessionalDocumentRenderer`).
- **Clean Architectural Decoupling & UI Shell Optimization (`Dashboard.fxml`, `DashboardController.java`, `DocumentStudio.fxml`, `DocumentStudioController.java`)**:
  - Removed PDF Studio launcher and navigation button from the main Dashboard sidebar submenu.
  - Document Studio is now exclusively dedicated to Excel templates via `ExcelTemplateStorageService`, defaulting directly to Excel mode.
  - Cleaned up all PDF Studio shortcuts (`PDF_STUDIO_OPEN`, `PDF_UNDO`, `PDF_REDO`, `PDF_DUPLICATE`, `PDF_DELETE`) and permissions (`PDF_STUDIO`).
- **Complete Elimination of Dead PDF Studio Codebase (60+ Source & Test Files Removed)**:
  - Deleted obsolete PDF Designer FXML (`PdfDesigner.fxml`), UI view/canvas hierarchy (`Pdf*View`), geometry policies, universal block engines (`UniversalPdfEngine`, `UniversalLayoutPlanner`, `UniversalBlockResolver`), and extraction services.
  - Removed server authority controllers (`PdfStudioTemplateController`, `PdfStudioDefaultAuthorityService`) and template stores.
  - Pruned 22+ obsolete PDF Studio unit tests and audit checks, achieving 100% clean Maven reactor build and release gate compliance (`336 tests, 0 failures, 0 errors`).

### Permanent Password Management, Forced Change Lifecycle & Zero-Conflict Login Orchestration (Rule 4, Rule 5, Rule 10, Rule 11 & Rule 12)
- **Zero-Conflict Action Lifecycle & Stack Decoupling (`LoginController.java`)**:
  - Eliminated the `IllegalStateException: This action is already in progress` collision caused by invoking `login()` synchronously from inside the modal password update callback while the outer `"login-authentication"` task remained on the execution stack.
  - Decoupled password dialog completion from login re-submission via `Platform.runLater()`, ensuring clean task teardown and `ACTIVE_ACTIONS` key release before automated sign-in.
- **Robust Dialog Dismissal & Close Type Registration (`LoginController.java`)**:
  - Explicitly registered `ButtonType.CLOSE` on `dialog.getDialogPane().getButtonTypes()` with explicit `dialog.setResult(ButtonType.CLOSE)` and `dialog.close()` invocations on cancel and save actions, guaranteeing instant modal dismissal and preventing UI hangs.
- **Enforced Security Reset & Single-Session Authentication (`AuthService.java`, `UserAccessController.java`, `V11_0_85__add_force_password_change.sql`)**:
  - Added enterprise `force_password_change` lifecycle ensuring that administrator-generated temporary credentials mandate immediate permanent password selection upon initial workstation access.
  - Implemented authentic single-session token invalidation and active session throttling safeguards.

### Bank Statement Source Evidence Auto-Reconstruction & Universal Light/Dark Theme Parity (Rule 4, Rule 5, Rule 11 & Rule 12)
- **Automatic Evidence Reconstruction for Excel Imports (`BankReconciliationService.java`)**:
  - Statements imported via binary Excel workbooks (`.xls` / `.xlsx`) previously stored an empty `source_csv`, causing the evidence preview dialog to appear empty.
  - The server now dynamically reconstructs complete, authentic CSV evidence from stored transaction records whenever `source_csv` is blank, persisting it back to `bank_statement_import` for instant future inspections.
- **Excel Parser Upfront Statement Evidence Generation (`UniversalBankStatementParser.java`)**:
  - The parser now constructs and persists a standardized CSV representation for all Excel workbook imports (`.xls`, `.xlsx`), guaranteeing evidence persistence across all file formats.
- **Light & Dark Theme Parity & High-Contrast Code View (`light-theme.css`, `dark-theme.css`, `BankStatementController.java`)**:
  - Replaced the hardcoded dark navy block in Light Theme with a clean, high-contrast editor surface (`#f8fafc` background, `#1e293b` text, `#dbeafe` selection highlight, `#cbd5e1` border).
  - Maintained sleek Dark Theme styling (`#07172c` background, `#c8d8eb` text, `#1e3a8a` selection).
  - Enhanced `BankStatementController` with safe blank-content handling and multi-row selection for easy audit copying.

### Multi-Cadence Executive Briefing Suite, Recipient Chip Management & Enriched Financial Intelligence (Rule 4, Rule 5, Rule 6, Rule 11, Rule 12 & Rule 17)
- **Enterprise Gmail-Style Recipient Chip Boxes (`ModulesSettingsPanel.fxml`, `SettingsController.java`, `RecipientChipBox.java`)**:
  - Replaced manual comma-separated text fields for executive mobile numbers and emails with interactive tokenized chip boxes.
  - Interactive chips with distinct semantic phone (`📱`) and email (`@`) icons and single-click `(X)` removal.
  - Added dedicated `[x Clear All]` button for rapid one-click recipient management.
  - Fast auto-splitting for typing (Enter, comma, semicolon) and pasting multi-line or delimited contact lists.
  - Bidirectional synchronization with underlying configuration properties with zero breaking changes.
- **Multi-Cadence Scheduling & Custom Fiscal Period Engine (`ExecutiveBriefingScheduler.java`, `ModulesSettingsPanel.fxml`)**:
  - Expanded executive reporting beyond daily to support **Daily**, **Weekly** (Sundays), **Monthly** (Month-end), **Quarterly** (Quarter-end), **Half-Yearly** (H1/H2-end), and **Yearly** (Fiscal Year-end) cadences.
  - Added Annual Reporting Cycle customization: supports **Standard Indian Financial Year (01 April – 31 March)** and **Custom 12-Month Periods (User-defined Start Date + 12 Months)** such as Diwali/Samvat (`01 November`) or Calendar Year (`01 January`).
  - Added cadence-specific on-demand test dispatch (`cmbBriefingTestCadence`) allowing administrators to preview and verify exact numbers for any cadence instantly.
- **Enriched Financial Intelligence & Bilateral Trading Telemetry (`ExecutiveBriefingScheduler.java`)**:
  - Added **Net Period Cash Flow**: `Customer Collections Inflow` minus `Vendor Payments Outflow`, colorized as Green Surplus (`+₹X.XX`) or Red Deficit (`-₹X.XX`).
  - Added **Purchases Booked**: Tracks inward purchase bills (`purchase_header`) alongside sales for a complete 360-degree trading overview.
  - Added **Pending Vendor Payables (AP Overdue)**: Tracks overdue supplier liabilities alongside customer overdue receivables (AR).
  - Added **Top 3 Customer Invoices**: Instant visibility of key revenue drivers of the period.
- **Multi-Tenant White-Labeling & Multi-Environment Isolation Safeguards (`ExecutiveBriefingScheduler.java`, `SupportController.java`, `SupportApiClient.java`)**:
  - Dynamic, config-driven portal URL (`company.publicPortalUrl`): completely omits web links for client standalone installations by default, preventing external branding leaks.
  - Dynamic environment watermarking (`⚠️ LOCAL TEST ENVIRONMENT` or `⚠️ UAT PRE-RELEASE`) on non-production dispatches, preventing test emails from being mistaken for live production revenue.
  - Zero cross-contamination: queries execute strictly against the local workstation database with zero cloud PROD data bleed.

### Autonomous Emergency Security Protocol, Live Incident Banner & Mandatory First-Login Password Change (Rule 4, Rule 5, Rule 11, Rule 12 & Rule 17)
- **High-Visibility Desktop Login Incident Banner (`Login.fxml`, `LoginController.java`)**:
  - Implemented an animated, responsive security incident banner on the Desktop Login screen appearing immediately upon the 3rd failed password attempt.
  - Prominently displays the `#SEC-XXXXXX` incident ticket badge with a 1-click clipboard copy button, Super Admin alert confirmation, and live polling indicator.
  - Includes a manual `[ 🔄 Check Unlock Status Now ]` button for immediate verification without waiting for the 10-second background cycle.
  - Dynamically transitions to vibrant theme green (`✅ Account Unlocked by Super Admin! You may now sign in.`) upon account unlock.
- **Synchronous Ticket ID & Public Live Web Status Page (`AuthDtos.java`, `AuthService.java`, `EmergencyActionController.java`)**:
  - Returns the active `ticketId` synchronously in `LoginResponse` and `/api/auth/account-status`.
  - Added public web status endpoint (`GET /api/security/emergency/status?ticket=...`) with auto-refreshing live progress (🔴 LOCKED vs 🟢 UNLOCKED).
  - Added direct `[ 🔍 Track Live Status Online ]` button to the locked administrator's advisory email and WhatsApp alert.
- **Rich Responsive HTML Cards & 100% Dynamic Company Branding for Administrator Emails (`EmergencyActionService.java`, `SecurityIncidentNotifier.java`, `EmergencyActionController.java`)**:
  - Upgraded unlock confirmation email (`notifyAdminUnlocked`) from plain unstyled `<p>` tags to a responsive emerald-green HTML card.
  - Upgraded temporary password reset email (`notifyAdminPasswordReset`) to an amber/blue card featuring a monospaced credential box and policy guidelines.
  - Fully decoupled all incident email alerts, subjects, bodies, footers, WhatsApp messages, and public web tracking pages from hardcoded company titles, dynamically resolving `companyName` and `appName` (`company.name + " ERP"`) from live database settings.
- **Mandatory First-Login Password Change after Temporary Reset (`EmergencyActionService.java`, `UserEntity.java`, `LoginController.java`, `V11_0_85__add_force_password_change.sql`)**:
  - Added `force_password_change` flag in PostgreSQL `users` table.
  - When Super Admin issues a temporary password via Option 2, `force_password_change = 1` is enforced.
  - Upon first sign-in on Desktop, the system intercepts before the dashboard and displays a mandatory modal dialog requiring the administrator to set their permanent password.
  - Sized and padded modal dialog per Rule 12 (`660x620` adaptive bounds, generous margins, responsive fields, zero clipping).
  - Synchronized session tokens on password change (`ChangePasswordResponse` re-issues valid active bearer), eliminating `AUTH_TOKEN_REVOKED` and preventing unwanted "Signed off from other device" kick-backs.
  - Strictly enforces the 3-password history policy (cannot reuse temporary password or any of last 3 previous passwords) before clearing the flag and opening the ERP.
  - Fixed Attempt 2 false-positive lockout detection so the Incident Banner appears strictly on Attempt 3 when actual lockout occurs.

### Rate-Limiter Throttling Decoupling & Automatic Unlock Clearing (Rule 4, Rule 10, Rule 17)
- **Decoupled Valid Sign-In from Rate Limiting (`AuthService.java`)**:
  - Reordered credential verification so authentic users entering valid passwords (`passwordMatches`) are verified, clear their throttle immediately (`clearLoginThrottle`), and log in without being blocked by earlier failed-attempt IP/identity rate limits.
  - Brute-force protection remains 100% active against invalid password guesses, returning *"Too many sign-in attempts. Try again later."* once threshold is reached.
- **Automatic Throttle Purge on Administrative & Emergency Unlock (`AdminService.java`, `EmergencyActionService.java`, `V11_0_83__clear_stale_login_throttle.sql`)**:
  - Whenever an administrator is unlocked or has their password reset via Desktop User Access or via Super Admin's one-click emergency email/WhatsApp action, all active rate-limiting throttle records in `login_throttle` are purged instantly.
  - Added migration `V11_0_83__clear_stale_login_throttle.sql` to clean any stale lockout records on startup.
- **Virtual Thread Transaction & Zero-Crash Named Token Engine (`SecurityIncidentNotifier.java`)**:
  - Wrapped emergency token persistence in an isolated `TransactionTemplate` with `Propagation.REQUIRES_NEW`, eliminating `TransactionRequiredException` inside background virtual threads.
  - Replaced brittle `String.formatted(...)` with a deterministic named token replacement engine (`{{TICKET_ID}}`, `{{ADMIN_NAME}}`, `{{EMAIL}}`, etc.), completely eliminating `UnknownFormatConversionException` caused by CSS `%` values.
  - Implemented 4-way independent channel fault isolation so failures or delays in one channel (SMTP or WAHA) never block or cancel the others.
  - Added migration `V11_0_84__reset_shailesh_account.sql` to guarantee clean account state upon server restart.

### Enterprise Login Attempt Lockout, Password History & Role Hierarchy (Rule 4, Rule 5, Rule 11 & Rule 17)
- **3-Attempt Lockout & Progressive Warning System (`AuthService.java`, `Login.fxml`)**:
  - Reduced failed password and failed MFA login attempt lockout threshold from 5 to **3 attempts** for all users.
  - Interactive, informative error warnings on each failed attempt:
    - Attempt 1: *"Invalid username or password. 2 attempts remaining before your account is locked."*
    - Attempt 2: *"Invalid username or password. 1 attempt remaining before your account is locked."*
    - Attempt 3: Immediate automatic lock with explicit contact guidance (standard sub-users directed to *an Administrator*; Administrator accounts directed to *Super Admin*).
- **Once-a-Day Self-Service Password Reset Limit (`AuthService.java`, `UserEntity.java`, `V11_0_81__enhanced_login_security_and_password_history.sql`)**:
  - Implemented rate-limiting on self-service Forgot Password recovery: users can reset their password via email OTP / MFA at most **once per calendar day** (`last_password_reset_utc`).
  - Attempting multiple resets within the same calendar day alerts the user with contact guidance to request an administrator reset.
- **Permanent Lockout Escalation on Failed Recovery (`AuthService.java`)**:
  - If an account was already locked and enters the Forgot Password flow, entering an incorrect OTP or MFA code immediately triggers a permanent lock (`PERMANENT_LOCK`).
  - Self-service recovery is completely disabled for permanently locked accounts, requiring direct administrative intervention to restore access.
- **Hierarchical Account Management Governance (`AdminService.java`, `UserAccessController.java`)**:
  - **Administrator Authority**: Standard administrators can view, unlock, reset passwords, edit, and manage all sub-users across all organizational roles (`SALES`, `PURCHASE`, `ACCOUNTANT`, `WAREHOUSE`, `CASHIER`, etc.).
  - **Super Admin Sole Authority Over Admins**: Standard administrators cannot edit, lock, unlock, reset passwords, or delete other `ADMIN` or `SUPER_ADMIN` accounts. Any attempt produces an access-denied security violation. Only `SUPER_ADMIN` can unlock, reset, or manage Administrator accounts.
- **3-Password History Enforcement (`AuthService.java`, `AdminService.java`, `user_password_history`)**:
  - Added dedicated PostgreSQL table `user_password_history` tracking rolling password hashes per user.
  - Users changing or resetting passwords cannot reuse their current password or any of their **last 3 previous passwords**.
- **Super Admin Absolute Privilege & Zero Restrictions (`AuthService.java`, `AdminService.java`)**:
  - `SUPER_ADMIN` is 100% exempt from the once-a-day reset limit, immune to permanent lockouts, and exempt from password history restrictions, retaining unrestricted administrative control under all conditions.

### Executive 8:00 PM Daily Briefing Automation & Multi-User Dispatch (Rule 4, Rule 5, Rule 11 & Rule 17)
- **Multi-Recipient WhatsApp & Email Broadcast (`ExecutiveBriefingScheduler.java`, `ModulesSettingsPanel.fxml`, `SettingsController.java`)**:
  - Replaced the hollow scheduler stub with a fully integrated automated executive performance engine running daily at 8:00 PM IST.
  - Dynamically calculates authentic real-time financial metrics from PostgreSQL:
    - Today's Invoiced Sales (invoice count & total ₹).
    - Customer Collections (receipt count & total ₹).
    - Vendor Payments (disbursed count & total ₹).
    - Liquid Balances across all active Bank & Cash accounts.
    - Critical Overdue Receivables alert (overdue invoice count & outstanding ₹).
  - Multi-User Broadcast: Dispatches structured WhatsApp notifications (via WAHA) and responsive high-contrast HTML summary cards (via SMTP) to multiple comma-separated mobile numbers and executive email addresses.
  - Added instant **"⚡ Send Test Briefing Now"** button in Settings → Module Activation with live feedback and permanent audit logging in `communication_log` / Communication Center.

### Universal Table Clipboard & Data Copy (Option 1) (Rule 4, Rule 7 & Rule 12)
- **Universal Table Cell & Row Copying (`TableClipboardSupport.java`, `DynamicTableLayoutManager.java`)**:
  - Implemented keyboard accelerator `Ctrl+C` / `Cmd+C` on all 89 `TableView` registers across all 74 desktop screens:
    - Single cell focus: copies exact cell value (e.g., Invoice No, Customer Name, Code, Amount, GSTIN, Date, Status) directly to the OS system clipboard with a brief visual toast confirmation.
    - Multiple row selection: exports visible columns as Tab-Separated Values (TSV) for seamless paste into Excel, Google Sheets, or text editors.
    - Intelligently ignores non-copyable action buttons and checkbox selection columns.
  - Added fallback right-click context menu options (`Copy Cell`, `Copy Row`) for tables without custom row menus.
  - 100% zero impact on `Label`s, startup splash screens, titles, or form input fields.

### User Permissions & Access Matrix Modernization, Complete Submenus & Full Action Governance
- **High-Density Compact Workspace Re-arrangement (`PermissionMatrix.fxml`, `PermissionMatrixController.java`) (Rule 5, Rule 7, Rule 11 & Rule 12)**:
  - Re-architected top controls into an ultra-compact 2-row layout, reclaiming **~194px of vertical height** and increasing visible table rows by over 55%:
    - **Row 1 (Identity & Action Ribbon)**: Icon, dynamic title with integrated scope subtitle (`lblHint`), inline Target Role dropdown (`cmbRole`), active role users counter badge (`lblRoleUsers`), and unified action buttons (`Back to Roles`, `Reset Changes`, `Save Permissions`).
    - **Row 2 (Compact Utility & Filter Ribbon)**: Full-width live search (`txtSearch`), template selector (`cmbTemplate`) with `Apply Template`, horizontal copy role controls (`boxCopyRole`), `Granted Only` toggle switch, live count badge (`lblGrantedSummary`), and semantic legend (`lblLegend`).
  - Implemented dynamic responsive percentage column sizing (`table.widthProperty().multiply(...)`) across all 9 table columns (Rule 7), preventing horizontal scrollbars and ensuring crisp alignment across all resolutions.
- **Universal Submenus & Granular Modules Coverage (`V11_0_80__universal_submenus_and_action_permissions.sql`, `PermissionCatalog.java`) (Rule 4, Rule 10 & Rule 17)**:
  - Deployed database migration `V11_0_80` registering all 36 ERP menus and submenus as first-class manageable modules in `PermissionCatalog.MODULES`:
    - `SALES_CREATE` (Create Sale), `SALES_RETURNS` (Sales Returns & Credit Notes).
    - `PURCHASE_CREATE` (Create Purchase), `PURCHASE_RETURNS` (Purchase Returns & Debit Notes).
    - `ITEM_MASTER` (Item Master & Catalog distinct from inventory stock).
    - `BANK_ENTRY` (Bank Voucher Entry), `EXPENSE_ENTRY` (Expense Register), `BANK_STATEMENT` (Bank Statement Reconciliation).
    - `CLIENTS_DIRECTORY` (Tally OCR Clients Directory), `CLIENT_TEMPLATES` (OCR Field Mapping Templates).
    - `PDF_STUDIO` (PDF Document Studio), `EXCEL_STUDIO` (Excel Document Studio).
    - `ROLE_MANAGEMENT` (Custom Role Governance), `REGISTRATION_APPROVALS` (Self-Registration Approvals), `PERMISSION_MATRIX` (Access Matrix Administration).
- **Comprehensive Action-Level Capabilities & Special Permissions (Rule 4, Rule 5 & Rule 17)**:
  - Seeded and bound complete action-level permissions across all screens under `Special Capabilities`:
    - **Sales & Purchase**: `PRINT`, `RECORD_PAYMENT`, `PRICE_OVERRIDE`, `DISCOUNT_OVERRIDE`, `SAVE_DRAFT`, `COST_OVERRIDE`, `EMAIL`, `WHATSAPP`.
    - **Quotations**: `PRINT`, `FOLLOW_UP`, `CONVERT_SALE`, `DUPLICATE`, `EMAIL`, `WHATSAPP`.
    - **Customer & Supplier CRM**: `MANAGE_CONTACTS` (360° notification preferences), `SEND_STATEMENT`, `SEND_LEDGER`.
    - **Credit & Debit Notes**: `REFUND_SETTLE` (settle / issue cash refund), `PRINT`.
    - **Inventory & Items**: `PRINT_BARCODE`, `BULK_IMPORT`, `COST_VIEW`, `ADJUST`.
    - **Bank Statement**: `IMPORT`, `AUTO_MATCH`, `MANUAL_MATCH`, `BULK_EXPENSE`, `BULK_BANK_ENTRY`, `MANAGE_RULES`, `UNDO_MATCH`.
    - **Bank & Expense**: `PRINT_VOUCHER`, `CANCEL_ENTRY`, `ATTACHMENT`.
    - **Tally & Document Studio**: `SYNC_TALLY`, `IMPORT_TALLY`, `DESIGN`, `RESET`, `CLONE`.
    - **Administration**: `CLONE_ROLE`, `ASSIGN_USERS`, `APPROVE`, `REJECT`, `VERIFY_HASH`.
  - Propagated backward compatibility inheritance so existing roles automatically inherit child submenu view access without disrupting live users.

### 360° Multi-Contact Notification Preferences & Auto-Populated Recipient Dispatch
- **Customer 360° & Supplier 360° Granular Notification Preferences (`Customer360Controller.java`, `Supplier360Controller.java`, `party_contact` schema) (Rule 4, Rule 5 & Rule 17)**:
  - Deployed database migration `V11_0_79__party_contact_notification_preferences.sql` adding `is_email_recipient` and `is_whatsapp_recipient` boolean flags to `party_contact`.
  - Added modern, theme-styled checkboxes to Add/Edit Contact dialogs in both Customer 360° and Supplier 360°:
    - `[x] Auto-populate for Email & PDF dispatch (Invoices, Quotations, Orders, Returns)`
    - `[x] Auto-populate for WhatsApp receipts & advice (Payment Receipts, Advice & Remittance)`
  - Added colorized semantic status badges `📧 Auto-Email` and `💬 Auto-WA` directly in the Contacts table across both 360° views.
- **Centralized Multi-Recipient Resolver Engine (`PartyRecipientResolver.java`) (Rule 4, Rule 11 & Rule 12)**:
  - Added enterprise utility `PartyRecipientResolver` that dynamically aggregates all ticked contact emails and phone numbers for any customer or supplier, deduplicating with the party's master record.
  - Formats multi-recipient dispatches cleanly into comma-separated lists (`accounts@acme.com, billing@acme.com`), with 100% graceful fallback to master party email/phone when no specific contacts are ticked.
- **Automated Dispatch Across Payment Advice, Bank Statement Matching & PDF Sending (Rule 4, Rule 10 & Rule 12)**:
  - **Manual & Bank Reconciliation Payments (`PaymentConfirmationPromptHelper.java`)**: Wired `PartyRecipientResolver` into `openSaleTransmissionDialog`, `openPurchaseTransmissionDialog`, and `openReturnTransmissionDialog`. Recording a payment or allocating a bank statement deposit automatically pre-populates all ticked 360° email and WhatsApp contacts.
  - **Sales & Purchase Invoices (`SalesDocumentInspectionDialog.java`, `SalesListController.java`, `PurchaseDocumentInspectionDialog.java`, `PurchaseListController.java`)**: PDF email and WhatsApp dispatches automatically pull and transmit to all configured 360° stakeholder contacts.
  - **Quotations & Estimates (`QuotationDocumentInspectionDialog.java`, `QuotationController.java`)**: Email and WhatsApp transmission drafts pre-populate with all active customer contact recipients.
  - **WhatsApp Multi-Recipient Dispatch (`WhatsappTransmissionDialog.java`)**: Upgraded recipient parser to validate and normalize comma-separated mobile numbers, allowing single-click broadcast to multiple party contacts.

---

# What's New in DSE ERP v11.0.76

### Universal Ecosystem-Wide Granular Permission Governance & Action-Level Gating
- **Universal Multi-Tier Permission Governance (`PermissionMatrixController.java`, `UserAccessController.java`, `PermissionService.java`, `PermissionCatalog.java`) (Rule 4, Rule 5 & Rule 17)**:
  - Added full dual-tier permission hierarchy: Super Admin governs Company Administrator (`ADMIN`), while Company Administrator governs operational staff roles (`SALES`, `PURCHASE`, `ACCOUNTANT`, `MANAGER`, custom roles).
  - Deployed database migrations `V11_0_76`, `V11_0_77`, and `V11_0_78` registering comprehensive granular permission keys for row actions, toolbar buttons, and sub-tabs across all 28 modules and 82 FXML screens.
- **Screen-Specific Action Gating Across All ERP Domains (Rule 4, Rule 5 & Rule 10)**:
  - **Sales & Purchase**: Enforced granular gating for `DUPLICATE`, `EMAIL`, `RETURNS_CREATE`, and `CONVERT_INVOICE`.
  - **Quotations**: Gated `DUPLICATE`, `CONVERT_SALE`, `EMAIL`, and `PRINT`.
  - **Item Master & Inventory**: Gated `IMPORT.ITEMS`, `INVENTORY.DELETE`, and bulk record deletion.
  - **Party Master (Customers & Suppliers)**: Gated `IMPORT.CUSTOMERS`, `IMPORT.SUPPLIERS`, `CUSTOMERS.DELETE`, and `SUPPLIERS.DELETE`.
  - **Bank & Expenses & Bank Statement**: Gated `EXPENSE.CREATE`, `EXPENSE.EDIT`, `EXPENSE.DELETE`, `STATEMENT.IMPORT`, `STATEMENT.RULES_MANAGE`, `STATEMENT.SPLIT`, and `STATEMENT.AUTO_MATCH`.
  - **General Ledger & Financial Statements**: Gated `LOCK_PERIOD`, `CREATE_JOURNAL`, `POST_JOURNAL`, `REVERSE_JOURNAL`, `CREATE_ACCOUNT`, `EDIT_ACCOUNT`, and drill-down exports.
  - **GST Compliance & Tally Automation**: Gated `GST_COMPLIANCE.IMPORT`, `GST_COMPLIANCE.EXPORT`, `TALLY.UPLOAD`, `TALLY.DELETE`, `TALLY.PUSH`, and `TALLY.EXPORT`.
  - **Automation Center & Reminder Center**: Gated `AUTOMATION.SCAN`, `AUTOMATION.REORDER_SCAN`, `AUTOMATION.CREATE_PO`, `REMINDERS.CREATE`, `REMINDERS.EDIT`, and `REMINDERS.DELETE`.
  - **Communication Center & Purchase Recon**: Gated `COMMUNICATION.EXPORT`, `COMMUNICATION.RESEND`, and `PURCHASE_RECON.EXPORT`.
  - **User & Role Administration**: Gated `USERS.CREATE`, `USERS.EDIT`, `USERS.RESET_PASSWORD`, `USERS.DELETE`, `USERS.MANAGE_ROLES`, `USERS.MANAGE_PERMISSIONS`, and `USERS.APPROVE_REGISTRATION`.
- **Dynamic "Special Capabilities" Permission Matrix UI (`PermissionMatrix.fxml`, `PermissionMatrixController.java`) (Rule 5 & Rule 12)**:
  - Special granular action toggles are grouped cleanly under the "Special Capabilities" column with real-time iOS toggle switches and dropdown action menus.
  - Changes take effect immediately via live permission cache refresh (`PermissionService.refresh()`) with zero application restart required.

---

# What's New in DSE ERP v11.0.75

### Smart Overdue Collections, Bank Statement Auto-Rules & Settings iPhone-Style Governance
- **Settings → Module Activation iPhone-Style ON/OFF Governance (`ModulesSettingsPanel.fxml`, `SettingsController.java`) (Rule 5 & Rule 11)**:
  - Added iPhone-style (`ios-toggle-switch`) master & sub-toggles with built-in **WHEN ON / WHEN OFF / IMPACTED** summary guides for both **Smart Overdue Collections & Statement Dispatch** (`module.collections.*`, including 24h/48h/72h Cooldown Guard) and **Bank Statement Smart Narration Auto-Rules** (`module.bankRules.*`). Changes take effect immediately with zero restart and zero data loss when toggled OFF.
- **Option 1 — Smart Overdue Collections & Branded Statement PDF Dispatch (`AgingAnalysis.fxml`, `AgingAnalysisController.java`, `CollectionDispatchDialog.java`, `AgingStatementPdfService.java`, `AgingAnalysisService.java`) (Rule 5, Rule 10, Rule 12, Rule 13 & Rule 17)**:
  - Added live server party statement endpoint (`GET /api/financial/aging/party-statement/{partyId}`) and enriched `AgingAnalysis` with `email`, `Last Reminder` semantic pill column, unclipped `As of Date`, bottom `TablePaginationBar`, and single/bulk WhatsApp + Email dispatch with auto-generated Branded Party Aging Statement PDF, severity-tiered message templates, and cooldown spam guard.
- **Option 2 — Bank Statement Smart Narration Auto-Rules Engine (`V11_0_75__bank_statement_rules.sql`, `BankReconciliationRuleService.java`, `BankReconciliationRulesDialog.java`, `BankStatement.fxml`, `BankStatementController.java`) (Rule 4, Rule 5, Rule 12 & Rule 17)**:
  - Added persistent `bank_reconciliation_rules` schema, CRUD + dry-run preview + batch apply REST endpoints, automatic import-time rule evaluation (server-gated by live `application_setting` flags), 95% responsive Rules Manager modal with KPIs, `Rules` & `Run Rules` toolbar buttons, `Rule:` match badges, and 1-click iPhone-style *"Remember rule for future statements"* toggles inside `Move to Expense`, `Move to Bank Entry`, and `Ignore`.

### Complete General Ledger (GL) Financial Accounting Suite Upgrade
- **Manual Journal, Expense, Contra & Adjustment Vouchers (`ManualJournalDialog.java`, `GeneralLedgerController.java`) (Rule 4, Rule 5, Rule 12 & Rule 13)**:
  - Replaced the placeholder New Journal alert with a full multi-line double-entry voucher builder supporting `GENERAL`, `EXPENSE`, `CONTRA`, and `ADJUSTMENT` voucher types, compact-digit `DatePickerFormatter` date entry, live `Total Debit == Total Credit` balance verification pill, and both **Save Draft** and **Post Voucher** workflows.
- **Full Chart of Accounts Management (`ChartOfAccountsDialog.java`, `GeneralLedgerService.java`, `GeneralLedgerController.java`) (Rule 5 & Rule 17)**:
  - Added **+ New Account** and **Edit Account** modal dialogs with opening balance editing, subtype classification, **Show Inactive** toggle, and server-side safety guards preventing deactivation of system-locked accounts or accounts with non-zero balances.
- **Tally-Style Account Ledger Statement Drill-Down (`AccountLedgerDialog.java`, `GET /api/accounting/account-ledger/{accountCode}`) (Rule 5, Rule 12 & Rule 13)**:
  - Double-clicking any account across Chart of Accounts, Trial Balance, Profit & Loss, or Balance Sheet opens a full chronological ledger statement with brought-forward opening balance, running `Dr / Cr` balance, date range filter, double-click jump to `PostingFlowDialog`, and 1-click **Excel** and **PDF** ledger exports.
- **Dedicated Profit & Loss + Balance Sheet Tabs & Universal Accounting Period Filter (`GeneralLedger.fxml`, `GET /api/accounting/profit-and-loss`, `GET /api/accounting/balance-sheet`) (Rule 5, Rule 6 & Rule 7)**:
  - Added a universal Accounting Period & Financial Year bar (`All Time`, `Today`, `This Month`, `This Quarter`, `This FY`, `Last FY`, `Custom Range`) driving all KPIs, Journal Vouchers, Trial Balance, Profit & Loss, and Balance Sheet simultaneously while keeping all query parameters optional (`required = false`) for 100% `Jasvi-Admin` backward compatibility.
  - Added **Tab 4: Profit & Loss** (Revenue, Direct Cost/COGS, Gross Profit %, Indirect Expenses, Net Profit %) and **Tab 5: Balance Sheet** (Assets vs Liabilities + Equity + Current Period Net Profit with live `TALLIED (Assets = L + E)` audit check).
- **1-Click Audited Voucher Reversal & Admin Accounting Period Lock (`POST /api/accounting/journal-entries/{id}/reverse`, `GET/PUT /api/accounting/period-lock`) (Rule 10 & Rule 17)**:
  - Added audited contra **Reverse Voucher** support (swapping Debit/Credit legs while marking the original `REVERSED`) and Admin-only **Accounting Period Lock / Books Freeze** centrally enforced in `GeneralLedgerService` across Sales, Purchases, Payments, Returns, Cancellations, and Manual Journals.
- **Quick Book Views, Pagination, Multi-Leg Drawer & 5-Sheet Excel / PDF Financial Pack (`GeneralLedgerController.java`) (Rule 7, Rule 8 & Rule 9)**:
  - Added Quick Book filter (`Day Book (Today)`, `Cash & Bank Book`, `GST Ledgers`, `Drafts Only`, `Manual & Reversals`), `TablePaginationBar` on Journal Vouchers, full multi-leg Debit/Credit line breakdown in the detail drawer, Trial Balance grand totals strip with `BALANCED (Dr = Cr)` pill, 5-sheet Excel Financial Pack with `=SUM(...)` totals, and a branded PDF Financial Statement Pack export.

---

# What's New in DSE ERP v11.0.74

### Zero-Scroll Redesign of Purchase Recon & Recon Supplier Pop-Up Modals
- **New / Edit Purchase Recon 95% 2-Panel Workspace (`PurchaseRecon.fxml`, `PurchaseReconController.java`) (Rule 5, Rule 11 & Rule 12)**:
  - Replaced the cramped `680px` single-column scrolling drawer with a wide **95% responsive 2-panel workspace** (`PopupTableWorkspace.applyInspectionSizing`).
  - Grouped Supplier, Invoice/Date, 3-column Financials & GST Taxes (`Taxable`, `Invoice Value`, `Other/Rounding`, `CGST`, `SGST/UTGST`, `IGST`), and Notes on the left panel, with **Attachments** and **Bank Statement Links** side-by-side on the right panel and a unified Identity + Live Status strip at the top (removing the redundant inner header/Close button).
  - Upgraded the inline **"Add Recon Supplier"** quick modal to a clean 2-column padded grid.
- **New / Edit Recon Supplier Wide 2-Column Zero-Scroll Form (`ReconSupplier.fxml`, `ReconSupplierController.java`) (Rule 5, Rule 11 & Rule 12)**:
  - Converted the narrow `600px` 1-column scrolling list into a spacious **2-column responsive grid** (`~960px+` content-adaptive bounds) so all 9 supplier fields (`Reference`, `Status`, `Trade / Legal Name`, `GSTIN`, `PAN`, `Contact Person`, `Phone`, `Email`, `Notes`) and bottom action buttons fit cleanly on one screen with zero vertical scrolling and zero clipped controls.

### Universal Smart Compact-Digit DatePicker Auto-Formatting (All Screens & Pop-Ups)
- **Instant Compact Date Conversion (`BusinessClock.java`, `DatePickerFormatter.java`, `ProfessionalUiEnhancer.java`, `AppDialogRenderer.java`) (Rule 4 & Rule 13)**:
  - Typing compact 8-digit dates such as `18112026`, `11182026`, or `20261118` into **any** DatePicker across all 21 FXML screens and every modal pop-up (`OwnedDialog` / `AppDialogRenderer`) now auto-converts immediately into the active **Company Settings date format** (e.g., `2026-11-18` under `YYYY-MM-DD`, `18/11/2026` under `DD/MM/YYYY`, or `11/18/2026` under `MM/DD/YYYY`).
  - Supports 6-digit shorthand (`181126` / `111826`) and dot/space separators (`18.11.2026`, `18 11 2026`) on Enter/Tab/blur, uses strict calendar validation (rejecting impossible dates like `31022026` while preserving the prior valid date instead of clearing the field), and honors Settings + OS Locale priority for ambiguous dates (`05062026`).

### Workspace Tab Bar Shortcut Icon Upgrade
- **Colorful Semantic Keyboard Shortcut Icon (`Dashboard.fxml`, `DashboardController.java`, `light-theme.css`, `dark-theme.css`) (Rule 5, Rule 9 & Rule 11)**:
  - Replaced the plain-text `[Ctrl+Tab] Switch • [Alt+W] Close • [Ctrl+T] Search` workspace tab hint strip with a compact theme-colored keyboard shortcut icon button that reveals color-coded shortcut pill badges on hover and opens the full Keyboard Shortcuts Reference on click.

### Branded Blue / Green Top Color Accents Across All Inspection Popups
- **Channel-Aware Top Accent & Tinted Hero Header (`CommunicationInspectionDialog.java`, `GstFullDetailsDialog.java`, `TallyDocumentInspectionDialog.java`, `TallyExportPreviewDialog.java`, `light-theme.css`, `dark-theme.css`, `app-dialog.css`) (Rule 5, Rule 11 & Rule 12)**:
  - Replaced flat white `.stock-ledger-header` in `CommunicationInspectionDialog` with a full-width 5px channel-colored top gradient accent bar (`.comm-accent-email` Blue / `.comm-accent-whatsapp` Green), channel-tinted hero header banner, semantic kicker, and top-right window close button across Light & Dark themes.
  - Added canonical `.dse-stage-header-wrap` + `.dse-dialog-accent` top gradient bars to `GstFullDetailsDialog`, `TallyDocumentInspectionDialog`, and `TallyExportPreviewDialog` for 100% visual consistency across every ERP popup modal.

---

# What's New in DSE ERP v11.0.73

### Unified Storage Usage Transparency & Local SharedClient Auto-Cleanup (Desktop-Only)
- **Backups & Local Workstation Cache Visibility (`WorkspaceSettingsPanel.fxml`, `SettingsController.java`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Added dedicated **Backups (Protected)** metric card in Settings $\rightarrow$ Workspace Storage Usage so the server's protected backup footprint transparently reconciles with `Total managed storage`.
  - Added **This PC (SharedClient) Cache** live size readout in Shared Cloud mode showing local `Exports`, `Logs`, and `Temp` usage on the workstation without blocking the JavaFX UI thread.
- **Automated Daily Local SharedClient Retention Engine (`LocalClientStorageCleaner.java`, `WorkspaceSettingsService.java`, `LoginController.java`) (Rule 1, Rule 4 & Rule 10)**:
  - Runs automatically once every 24 hours on a post-login Java 25 virtual thread (and on-demand via **Preview Cleanup** / **Clean Now**) strictly in Shared Cloud mode to prune expired local PC `Exports`, `Exports/Diagnostics`, `Reports`, `Imports/Results`, `Temp`, and compress/prune rotated `Logs` using the exact server retention policy.
  - Strictly protects `Config/`, `Documents/`, `Attachments/`, `Backups/`, `Database/`, and active log files, with zero changes to the Oracle Cloud VM server.

---

# What's New in DSE ERP v11.0.72

### Oracle Cloud VM Automatic Post-Deployment Storage Guardian & Retention Engine
- **Automatic Server JAR Release Pruning (`scripts/linux/deploy-oracle-release.sh`) (Rule 1 & Rule 10)**:
  - Automatically prunes obsolete versioned server JAR directories under `/srv/dse-erp/<env>/releases/` on both **UAT** and **PROD** immediately after full health verification (`wait_for_health` and `systemctl is-active`) succeeds.
  - Strictly protects the active `current` release and the `previous` rollback symlink (`rollback-release.sh` target), capping retained releases at the **2 latest versions** (~190 MB cap per environment instead of multi-gigabyte accumulation).
- **Automatic PreUpgrade Database Backup Rotation (`scripts/linux/deploy-oracle-release.sh`) (Rule 1 & Rule 10)**:
  - Automatically retains the **2 newest** `DSE-ERP-<ENV>-before-*.pgbackup` pre-upgrade dumps under `$WORKSPACE/Backups/PreUpgrade/` (always preserving the newly created dump from the active deployment) and removes older pre-upgrade dumps, while leaving scheduled weekly server backups untouched.
  - Executes cleanly via `sudo -n python3` with non-fatal error isolation so permission or filesystem locks can never trigger rollback of a healthy release.

---

# What's New in DSE ERP v11.0.71

### Universal 95% Responsive Document Inspection, Anti-Truncation Action Dock & Supply-Chain E-Way Bill Transit
- **95% Responsive Modal Geometry (`PopupTableWorkspace.java`) (Rule 7 & Rule 12)**:
  - Upgraded `applyInspectionSizing` and `applyAdaptiveInspectionSizing` from 82% (hard-capped at `1600×880`) to **95% screen width and 94% screen height**, giving all document inspection modals (Sales, Purchase, Quotations, Sales/Purchase Returns, Credit/Debit Notes, Posting Flow, and Tally Previews) generous workspace area across all monitor resolutions.
- **Zero-Truncation Action Dock Fortress (`SalesDocumentInspectionDialog`, `PurchaseDocumentInspectionDialog`, `ReturnDocumentInspectionDialog`, `CreditDebitNoteInspectionDialog`, `QuotationDocumentInspectionDialog`, `app-dialog.css`) (Rule 12)**:
  - Enforced `Region.USE_PREF_SIZE` across all inspection action dock buttons and housed action controls inside a seamless, borderless horizontal scroll container (`.erp-dock-scroll`) with `Close` pinned to the right edge.
  - Eliminated button label clipping and ellipsis (`Bar...`, `E...`, `C...`) on all screen resolutions and DPI display scales.
- **Full Supply-Chain E-Way Bill & Clean Register Tables (`SalesListController`, `PurchaseListController`, Inspection Dialogs) (Rule 4, Rule 8, Rule 9 & Rule 11)**:
  - Kept main register tables clean and spacious by placing E-Way Bill status tracking inside Card 4 ("Logistics & Tax") of the Sales Inspection dialog, adding `"E-Way Bill Center"` quick action buttons to Sales, Purchase, Return, and Credit/Debit Note inspection docks, and exposing `"E-Way Bill & Transit"` in both Sales and Purchase row action menus.
- **Inventory Stock Movement Ledger 95% Upgrade, Single-Click Open & Full Action Dock (`InventoryController.java`, `ItemStockHistoryDialog.java`) (Rule 4, Rule 7, Rule 8, Rule 11 & Rule 12)**:
  - Upgraded Stock Movement Ledger from hardcoded `1320×820` to universal **95% width × 94% height** via `PopupTableWorkspace.applyInspectionSizing` and rebalanced column widths (`Activity` 155px, `Linked Reference` 205px, `Realized P&L` 185px) with `USE_PREF_SIZE` pills so zero badges or invoice links ever truncate.
  - Enabled instant single-click & `Enter` key opening of the Stock Movement Ledger directly from any Inventory Register row.
  - Added the unified Zero-Truncation Bottom Action Dock with all Inventory actions (`View Item`, `Edit Item`, `Create Sale`, `Create Purchase`, `Adjust Stock`, `Export Excel`, `Export PDF`, `Delete Item`, and right-pinned `Close`).

### Universal Hover Tooltip Contrast Isolation & Zero-Messy Color Hijack
- **Universal Tooltip CSS Specificity Fortress (`light-theme.css`, `dark-theme.css`, `app-dialog.css`) (Rule 4, Rule 5, Rule 7 & Rule 12)**:
  - Eliminated contrast degradation and color leakage on cursor hover where ancestor table cell, selected row, or button color classes (`erp-table-value-colour-purple`, `erp-table-value-colour-orange`, `erp-table-value-colour-pink`, `erp-table-value-colour-teal`, `erp-table-value-colour-blue`, `.table-row-cell:selected`) hijacked tooltip text.
  - Implemented high-specificity compound isolation selectors across all 3 stylesheets (`.table-view .table-cell .tooltip .text`, `.table-row-cell:selected .table-cell .tooltip .label`, etc.) guaranteeing crisp `#ffffff` text fill and transparent text background on a sleek `#0b1329` card.
  - Added full `.tooltip` design system rules to `app-dialog.css` for 100% theme parity in modal dialogs.
  - Standardized `IconFactory.createTooltip` and `ProfessionalUiEnhancer.java` with `.erp-tooltip` styling, generous `7px 12px` padding, 480px max-width, and clean text wrapping.

### Universal Top Panel & Detail Cell Contrast Hardening (Customer 360 & Supplier 360)
- **Root Palette Variable Definitions & High-Specificity Isolation (`dark-theme.css`, `light-theme.css`, `app-dialog.css`) (Rule 4, Rule 5 & Rule 11)**:
  - Defined canonical `-dse-text-primary`, `-dse-text-secondary`, and `-dse-text-muted` root CSS palette variables to prevent unresolved variable fallbacks to `#000000` black text in dark mode.
  - Added high-specificity compound rules for `.customer-360-detail-cell .field-value` and `.field-value.erp-value-colour-*` guaranteeing crisp high-contrast visibility ($\ge$ 8.5:1) across all 19 entity profile cards, transaction headers, and inspection dialogs.
  - Upgraded dark mode `.erp-value-colour-*` tokens to vibrant high-luminance tints (`#93c5fd`, `#4ade80`, `#fb923c`, `#c084fc`, `#f472b6`, `#2dd4bf`, `#a5b4fc`).
- **Semantic Registry Entity Code Standard (`semantic-registry.properties`)**:
  - Added explicit `field.customer.code=code`, `field.supplier.code=code`, and `field.party.code=code` definitions so party codes render with the standardized barcode glyph (`fas-barcode`) and indigo semantic styling.

### Universal Multi-Recipient Email Support & Deduplication Parity
- **Normal Email Popup, Payment Confirmation & Server SMTP Multi-Recipient Support (`EmailTransmissionDialog.java`, `EmailTransmissionDialog.fxml`, `EmailService.java`, `SmtpMailService.java`, `PaymentConfirmationPromptHelper.java`) (Rule 4, Rule 10 & Rule 17)**:
  - Enabled semicolon (`;`) and comma (`,`) separated multiple recipient email addresses natively across both the **Normal Email Popup** (all 10 invoice/quotation/return/inspection dialogs) and **Direct Quick-Send** actions, matching full parity with the **Payment Confirmation Popup**.
  - Added strict Jakarta `InternetAddress` validation and case-insensitive deduplication in both `SmtpMailService.parseRecipientAddresses` (Spring Boot server) and `EmailService.parseRecipientAddresses` (Desktop standalone & shared client), preventing `AddressException` crashes and blocking accidental duplicate transmissions.

# What's New in DSE ERP v11.0.70

### Debit Note Posting Flow Column Alignment & Zero Schema Mismatch
- **Debit Note Line Cost Resolution (`GeneralLedgerService.java`) (Rule 4, Rule 10 & Rule 17)**:
  - Corrected SQL query in `buildPurchaseReturnPostingFlow` to alias `COALESCE(dnl.unit_cost, 0) AS unit_price` matching the authentic PostgreSQL 16 schema of `debit_note_line` (`unit_cost NUMERIC(15,4)`).
  - Permanently resolved `SQLState 42703 (undefined_column)` and `UiTaskExecutor` failure (`column dnl.unit_price does not exist`), restoring full 360° journal voucher and stock impact inspection for vendor purchase returns and debit notes.

### GSTR-2B Full Status Filtering, Anti-Truncation & Rule 88A Cross-ITC Set-Off
- **GSTR-2B Reconciliation Filters, Status Badging & Zero Truncation (`GstComplianceController.java`) (Rule 4, Rule 7, Rule 11 & Rule 12)**:
  - Fixed hardcoded status dropdown filter (`cmbMatchFilter`) to include all authentic statutory reconciliation states: `All Statuses`, `ELIGIBLE_PENDING_SETTLEMENT`, `MATCHED & SETTLED`, `MATCHED`, `GSTIN_PENDING`, `RULE_37_REVERSAL_DUE`, and `MISSING_IN_BOOKS`.
  - Allocated generous minimum width (`195px`) for `colMatchStatus`, eliminating text clipping and ellipsis (`...`) for long status names per Rule 12.
  - Replaced indiscriminate red error styling with semantic badges: green (`pill-success`) for matched/settled bills, amber (`pill-warning`) for eligible pending settlement / GSTIN validation, and red (`pill-danger`) for Rule 37 180-day reversal alerts or books missing entries.
  - Implemented statutory CGST Section 49(5)(b) and 49(5)(d) Rule 88A cross-utilization: excess CGST and SGST ITC automatically absorbs remaining outward IGST liability, eliminating false cash liability in the GSTR-3B tax set-off calculation.

### 360° Returns, Credit Notes & Reconciliation Alignment, Fast-Track GSTIN & GL Auto-Post
- **General Ledger Search, Multi-Leg Visibility & Universal Posting Flow (Rule 4, Rule 5, Rule 7, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - **Comprehensive Multi-Leg Search Indexing (`GeneralLedgerController.java`)**:
    - Expanded search engine to index all voucher lines, account codes (`1040`, `2081`, `4010`, `5020`), account names (`Sundry Debtors`, `Domestic Sales`, `Output CGST`), party names, and narrations.
    - Searching by invoice number, voucher number, or statutory tax account code immediately matches and highlights all relevant vouchers without omissions.
  - **Voucher Inspection Multi-Leg Table (`showJournalDetails`)**:
    - Upgraded the journal inspection modal from a 2-line summary to a responsive, multi-leg sub-table displaying **EVERY individual debit and credit line** of that transaction with Account Code, Account Name, Debit Amount (Green), Credit Amount (Red), and Remarks.
    - Added `"View Posting Flow (Ctrl+J)"` directly into the table context action menu and inspection action dock.
    - Installed `Ctrl+J` keyboard accelerator on the General Ledger table for 1-click drill-down into universal unit economics.
- **Posting Flow Inspector Unit Economics & Discount Transparency (`PostingFlowDialog.java`)**:
  - **Tab 2 Line-Level Discount & Gross Rate Columns**:
    - Added dedicated columns: `Gross List Rate` (Purple), `Discount (% / ₹)` (Orange), and `Net Selling Rate` (Blue) alongside Average Unit Cost, Order Qty, Line Revenue, Item Profit, and Margin %.
    - Gives 100% transparency showing how customer invoice rates derive from list rates minus trade discount concessions.
  - **7-Card Top Summary Metric Grid**:
    - Expanded summary banner to 7 cards, integrating a dedicated `Order Discount` card (`-₹ X,XXX.XX` in Orange) to track total concessions at a glance.
  - **Live Audit Timestamp, User & Trigger Event Badge**:
    - Surfaces database audit metadata (`posted_at`, `posted_by`, `trigger_event`) directly in the dialog hero banner (`🕒 Posted on: [Date & Time] by [User]`).
  - **Granular Credit & Debit Note Item Lines (`GeneralLedgerService.java`)**:
    - Enriched posting flow engine to join `credit_note_line` and `debit_note_line` tables, displaying every individual returned item, restored unit cost, and stock delta.
- **360° Reciprocal Navigation & Inspection Alignment (Rule 4, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - Seamless reciprocal cross-links across all 3 inspection dialogs (`SalesDocumentInspectionDialog`, `PurchaseDocumentInspectionDialog`, `ReturnDocumentInspectionDialog`, and `CreditDebitNoteInspectionDialog`):
    - Added 1-click navigation buttons (`btnViewNote`, `btnViewReturn`) linking Original Invoice ↔ Return Approval ↔ Credit/Debit Note with shared audit and attachments.
  - Aligned table click events across Credit Note Register (`tblCreditNotes`), Return Approvals (`tblReturns`), Debit Note Register (`tblDebitNotes`), and Purchase Return Approvals to single-click inspection (`event.getClickCount() == 1` and Enter key) while protecting action dropdowns (`RegisterUiSupport.isInteractiveTableTarget`).
- **Invoice Overview Return Deductions & Settlement Badges (Rule 6, Rule 11 & Rule 17)**:
  - Dynamically computes and renders `Return / Credit Amount`, `Net Invoice Value`, and `Return Settlement` badges (`REFUNDED`, `SETTLED`, `PENDING`) on invoice overview cards for both partial and full returns.
- **Manual Payment vs Bank Statement Reference & Auto-Posted GL Voucher (Rule 11, Rule 13 & Rule 17)**:
  - Enriched `BankReconciliationService.java` to resolve the auto-posted General Ledger Journal Entry voucher (`entry_number` and `id`) for manual payments (`PRF/...`).
  - Wired `colFinRef` as an interactive hyperlink opening the General Ledger Posting Flow inspector (`PostingFlowDialog`).
  - Formatted `colRetDate` and `colDate` with `BusinessClock.formatDate(...)` to eliminate raw UTC timestamps (`+05:30`).
  - Expanded `colRetDocNo` (`minWidth="200"`) and `colStatus` to prevent truncation of 21-character references and humanized status `"Manual Payment • [User]"`.
- **Fast-Track GSTIN Master Wizard & HSN Tariff Master Data (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Elevated GSTIN to Section 1 of Customer & Supplier wizards with colorized badge and automatic state / entity-type resolution from the 15-character GSTIN checksum, keeping all pre-filled fields editable.
  - Full item-level HSN tariff lookup and GST rates mapping.

# What's New in DSE ERP v11.0.69

### Reason-Driven Return Posting Engine & Interactive Posting Flow Inspector
- **Reason-Driven Return Posting Profiles (`ReturnService.java`) (Rule 4, Rule 11 & Rule 17)**:
  - Eliminated inventory corruption and unlawful tax adjustments by partitioning return transactions into 3 distinct statutory profiles:
    - **`PHYSICAL_STOCK` (Defective Goods, Wrong Item Delivered, Transit Damage, Excess Qty)**: Reinstates physical inventory at authentic FIFO unit valuation, reverses outward sales revenue and output GST liability, and credits Accounts Receivable.
    - **`FINANCIAL_ONLY` (Rate Difference, Price Correction, Over-Billed, Tax Rate Revision)**: Enforces **STRICTLY ZERO inventory movement**, while drafting a statutory GST Credit Note (GSTR-1 Table 9B / GSTR-3B Table 3.1(a)) to adjust taxable revenue and output tax without distorting physical warehouse quantities.
    - **`COMMERCIAL_REBATE` (Commercial Discount, Volume Incentive, Turnover Rebate, Goodwill Concession)**: Implements CGST Section 15(3)(b) commercial rebate rules with **STRICTLY ZERO inventory movement** and **ZERO GST tax reversal**, creating financial double-entry vouchers (Dr Discount Allowed / Cr Accounts Receivable) without altering GSTR-1/3B statutory returns.
  - Updated return approval (`approve`) and deletion/cancellation (`reverseApprovedStock`) to strictly honor the return reason profile, ensuring stock is never reversed for price or discount adjustments.
- **Statutory Posting Flow Inspection API (`GeneralLedgerService.java`, `GeneralLedgerController.java`, `GeneralLedgerDtos.java`) (Rule 4, Rule 11 & Rule 17)**:
  - Implemented high-performance REST endpoint `GET /api/accounting/posting-flow/{docType}/{docNo}` providing complete end-to-end audit transparency across the entire accounting lifecycle:
    - **Double-Entry Journal Voucher**: Returns exact balanced debit/credit lines from `journal_entry` and `journal_line` (or prospective canonical voucher for unapproved drafts).
    - **Inventory Cost Ledger Movement**: Shows stock direction (`+ INWARD RESTOCK`, `- OUTWARD ISSUE`, `ZERO MOVEMENT`), quantity, unit valuation, and FIFO cost delta.
    - **Statutory GST Impact & Schedule Mapping**: Maps transactions directly to their statutory tax return tables (GSTR-1 Table 4A/9B, GSTR-3B Table 3.1(a)/4(B)(2), Section 15(3)(b) Non-GST) with taxable values, tax breakdowns, and legal statutory provisions.
- **Universal Desktop Posting Flow Inspector Dialog (`PostingFlowDialog.java`) (Rule 4, Rule 5, Rule 6, Rule 7, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - Designed and implemented a responsive, draggable, content-adaptive modal dialog accessible across Sales Register, Purchase Register, Sales Returns, and Purchase Returns via row action menus (`⚡ View Posting Flow`) and keyboard shortcut (`Ctrl+J`).
  - Upgraded top summary banner to a 6-card semantic KPI grid: Document Total (Blue), Taxable Revenue (Purple), Total Cost / COGS (Orange), Total Order Profit (Green/Red), Gross Margin % (Cyan), and Ledger Integrity (Balanced).
  - Renamed "Unit Valuation" to "Average Unit Cost" and expanded the Inventory Movement table to 12 comprehensive analytical columns: Item Code, Description, Movement Direction, Stock Before Order, Order Qty, Stock After Order, Average Unit Cost, Selling / Unit Rate, Total Valuation Delta, Line Revenue, Item Profit (₹), and Margin (%).
  - Multi-item calculation engine calculates line-level and order-level profit and margins across all commercial documents (Sales Invoices, Purchase Bills, Sales Returns, Debit Notes).
  - Enforced content-adaptive dialog bounds (`1480px` to `1760px` dynamic width) and responsive column width distribution, guaranteeing zero clipped headers, table values, or ellipses.
  - Features 3 tabbed inspection views:
    - **Tab 1: Double-Entry Journal (GL)**: Colorized debit (green) and credit (orange) amounts, account codes, account names, and real-time ledger balance verification (`✓ BALANCED`).
    - **Tab 2: Inventory Movement & Margin Drill-Down**: Complete warehouse stock movement tracking with opening stock, order qty, closing stock, average unit cost, selling rate, line revenue, item profit, and margin %.
    - **Tab 3: Statutory GST Impact**: Clean card breakdown of target statutory returns (GSTR-1/3B/2B), reporting schedules, CGST/SGST/IGST breakdown, and statutory rule citations.
- **Live Pre-Posting Simulation in Return Creation Dialog (`ReturnEditorService.java`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Added a real-time reactive posting simulation strip to the Return Creation Dialog (`ReturnEditorService.java`).
  - Dynamically updates as users select items and reasons, giving immediate visual feedback before saving:
    - `Defective Material / Damaged Goods`: Shows `[📦 PHYSICAL GOODS RESTOCK PROFILE]` with inward restock and GSTR-1 Table 9B credit note.
    - `Rate Difference / Price Correction`: Shows `[🏷️ RATE DIFFERENCE / PRICE ADJUSTMENT]` with zero inventory movement and GSTR-1 Table 9B credit note.
    - `Commercial Discount / Volume Rebate`: Shows `[🎉 COMMERCIAL REBATE (CGST SEC 15(3)(b))]` with zero inventory movement, Dr Discount Allowed / Cr Debtors, and zero GST reversal.
- **Keyboard Shortcuts & Context Menu Integration (`SalesListController.java`, `PurchaseListController.java`, `SalesReturnsController.java`, `PurchaseReturnsController.java`) (Rule 4, Rule 8 & Rule 9)**:
  - Installed `Ctrl+J` global table key handler on Sales and Purchase registers for 1-click posting flow inspection of selected records.
  - Added standardized semantic `status` icon actions across all document registers.

### Comprehensive Statutory GST & Double-Entry General Ledger Engine
- **Automated General Ledger Double-Entry Posting Engine (`GeneralLedgerService.java`, `BusinessOperationsService.java`, `PaymentIntegrityService.java`, `CreditDebitNoteService.java`) (Rule 4, Rule 11 & Rule 17)**:
  - Eliminated the critical decoupling between operational business documents and accounting registers by wiring `glService.postSalesInvoice`, `postPurchaseBill`, `postPaymentReceipt`, and `postPurchasePayment`.
  - Automatically posts balanced double-entry journal vouchers to Accounts Receivable (1040), Accounts Payable (2010), Sales Revenue (4010/4020), Raw Material Purchases (5020), Output Tax Liabilities (2081/2082/2083), Input Tax Pools (1081/1082/1083), and Cash/Bank accounts (1010/1020).
  - Implemented automatic balance reversal and voucher cancellation (`cancelJournalEntriesForReference`) whenever an operational invoice, purchase bill, or payment is cancelled or deleted.
- **Statutory 180-Day Rule 37 Settlement Enforcer & Section 16(4) Expiration Barrier (`GstComplianceService.java`, `GstComplianceController.java`) (Rule 4, Rule 11 & Rule 17)**:
  - Implemented strict enforcement of the second proviso to Section 16(2) of the CGST Act and Rule 37: invoices matching GSTR-2B with outstanding unpaid aging exceeding 180 days are flagged as `RULE_37_REVERSAL_DUE` with required action `REVERSAL_REQUIRED`, preventing unlawful ITC retention.
  - Replaced the client-side simulated 15-character GSTIN matching loop with authentic payment status evaluation, differentiating between `MATCHED & SETTLED` and `ELIGIBLE_PENDING_SETTLEMENT`.
- **GSTR-3B Credit Note Netting & Two-Way Reverse Charge (RCM) Accounting Parity (`GstComplianceService.java`) (Rule 4 & Rule 17)**:
  - Updated Table 3.1(a) to compute outward taxable turnover and outward taxes strictly **NET of Sales Credit Notes** from `credit_note_header`, preventing taxpayer overpayment.
  - Implemented complete Section 9(3)/9(4) two-way RCM accounting: tax payable in cash under Table 3.1(d) is automatically credited into Table 4(A)(3) as eligible Input Tax Credit in the same tax period.
  - Updated Table 4(B) to subtract Purchase Debit Notes and Returns as statutory ITC reversals.
- **Government GSTR-1 JSON Schema Grouping & Outward Debit Notes (`Gstr1Service.java`) (Rule 4 & Rule 17)**:
  - Eliminated portal schema rejection errors caused by multiple line items at the same tax rate: invoice lines are aggregated by tax rate (`rt`) so each rate object appears strictly once per invoice in the exported JSON.
  - Added outward customer debit notes from `debit_note_header` into Table 9B (CDNR) and Table 9C (CDNUR) with note type `D`, preventing under-reporting of outward tax liabilities.
- **Desktop Dynamic Place of Supply (POS) & Real Line HSN / Quantity Aggregation (`GstComplianceController.java`) (Rule 4, Rule 7 & Rule 11)**:
  - Replaced hardcoded HSN code `"8471"` and unit `"NOS"` with authentic item HSN and actual line item quantities.
  - Upgraded Place of Supply resolution to derive state codes dynamically from billing GSTIN and party master records instead of defaulting unregistered supplies to Gujarat (`"24"`).

### Dynamic Environment-Aware Platform Base URL & Local Rogue Alert Simulation
- **Tri-Environment Base URL Resolution (`ClientRegistryService.java`, `ClientRegistryController.java`) (Rule 4, Rule 11 & Rule 17)**:
  - Eliminated the static global fallback to `https://erp.jasviindustries.in` across all environments.
  - Implemented dynamic environment resolution (`resolveEffectiveServerPublicUrl()`): automatically routes 1-click kick and revocation links to `https://erp.jasviindustries.in` in PROD, `https://api-uat.jasviindustries.in` in UAT, and local server (`http://localhost:58080` or active Cloudflare tunnel) in LOCAL/DEV mode.
  - Added intelligent local database setting sanitization: in `LOCAL` / `DEV` mode, any legacy cloud setting pointing to `erp.jasviindustries.in` in the database is automatically bypassed in favor of the local workstation endpoint.
  - Added `@Transactional` boundary to `sendRogueClientSecurityAlerts(...)`, ensuring revocation tokens are reliably written to `license_revocation_token` without JPA transaction warnings.
  - Enabled the **Test Rogue Alert** (`🛡️ Test Rogue Alert`) action to run in local workstation mode (`TEST-ROGUE-*` bypass), allowing full end-to-end testing of 1-click workstation termination on local developer workstations.
- **Client Registry Table Telemetry Event Consumption & Double-Click Row Inspection (`ClientRegistryController.java`) (Rule 4, Rule 7 & Rule 11)**:
  - Eliminated simultaneous double-dialog opening when clicking the Live Telemetry badge (`colLiveStatus`): added `event.consume()` to prevent mouse click events from bubbling up to the parent `TableRow`.
  - Upgraded table row click handlers across Registered Clients, Approval Requests, and Plans to double-click inspection (`e.getClickCount() == 2`), ensuring single-click exclusively selects the row without inadvertently opening the Workstation Terminal action dialog.
- **Workstation Terminal Dialog Layout Optimization & Zero Truncation Guarantee (`ClientRegistryController.java`) (Rule 4, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - Eliminated text truncation with ellipses (`...`) for long Cloudflare tunnel URLs and contact person details in the Workstation Terminal inspection modal.
  - Allocated a dedicated full-width card row spanning columns 1-3 for `Remote IP / Tunnel` with inline 1-click **Copy Tunnel URL** and **Open URL** browser launch actions.
  - Implemented universal tooltip installation (`Tooltip.install`) across all inspection field values with text wrapping, ensuring all client metadata and addresses remain 100% visible and accessible.
- **Spring Boot IoC Dependency Injection Constructor Resolution (`BusinessOperationsService.java`) (Rule 4, Rule 10 & Rule 17)**:
  - Added `@Autowired` to the primary 16-parameter constructor of `BusinessOperationsService`.
  - Resolved `BeanInstantiationException: No default constructor found` during runtime application context startup, ensuring seamless backend bootstrapping and full bean wiring across `CanonicalDocumentService` and `CanonicalDocumentController`.
- **SuperAdmin 1-Click Rogue Workstation Termination Transactional Boundary (`ClientRegistryService.java`, `AuthService.java`) (Rule 4, Rule 10 & Rule 17)**:
  - Added `@Transactional` boundary to `executeOneClickKick(...)`, ensuring `license_revocation_token` consumption, rogue machine blocking (`BLOCKED`), and auth session deletion execute inside a verified database transaction.
  - Resolved `TransactionRequiredException: No active transaction for update or delete query` (HTTP 500) when superadmins click the 1-click termination link via Email / WhatsApp alerts across all environments (Local, UAT, and PROD).
  - Hardened `AuthService.login(...)` workstation security gating with hyphen-agnostic matching: both raw display IDs (`TEST-ROGUE-76520`) and stripped canonical forms (`TESTROGUE76520`) are matched against `licensed_client_registry`, guaranteeing 100% enforcement of `BLOCKED` status and machine seat quotas across all login attempts.
- **Universal Dialog & Popup Sizing Modernization (`GstFullDetailsDialog.java`, `DocumentChargeDialog.java`, `ClientRegistryController.java`, `CreditDebitNoteInspectionDialog.java`) (Rule 4, Rule 6, Rule 7 & Rule 12)**:
  - Modernized `CreditDebitNoteInspectionDialog.java` from flat monochrome labels (`makeKpiCard`) to the standardized 4-card metric strip (`DocumentInspectionScaffold.createSummaryCard` and `createSummaryStrip`), achieving 100% visual and theme parity with Sales and Purchase inspection dialogs.
  - Replaced static table heights in `GstFullDetailsDialog` (`170px` and `180px`) with dynamic `VBox.setVgrow(table, Priority.ALWAYS)` and minimum height constraints, allowing goods, services, and filing tables to scale cleanly with monitor resolutions.
  - Wired `WindowUtilsFx.fitDialogToOwnerScreen` on showing for `DocumentChargeDialog` and `showClientLicenseDialog`, ensuring generous padding, zero off-screen clipping, and consistent drag physics.

# What's New in DSE ERP v11.0.68

### Master Client Registry In-Place Updates & Machine Hardware ID Security
- **In-Place Primary Key Updates & Hardware ID Lock (`ClientRegistryService.java`, `ClientRegistryController.java`) (Rule 4, Rule 11 & Rule 17)**:
  - Eliminated duplicate row creation when editing clients in the Master Client Registry by switching persistence to primary key updates (`UPDATE ... WHERE id = ?`) and normalizing hardware machine IDs, coupled with automatic deduplication of primary organization records.
  - Locked `Machine Hardware ID` on existing client dialogs (`.locked-input`, non-editable, non-focusable) and hid the `Use Current Machine ID` button to prevent accidental hardware tampering.
  - Enforced mandatory validation for `Contact Person *`, `Phone / WhatsApp *`, and `Email *` to ensure all client records maintain complete communication metadata.
  - Removed redundant `SuperAdmin Alert Email` and `SuperAdmin Security WhatsApp` fields from the Commercial Settings modal, consolidating **Client Registry Tab 1 (`JASVI INDUSTRIES`)** as the single master source of truth for platform security alerts.

### Accurate MFA Multi-State Policy Badging & SuperAdmin Emergency Contact Policy
- **MFA Enrollment Verification & SVG Policy Callouts (`AdminDtos.java`, `AdminService.java`, `AdminApiClient.java`, `UserAccessController.java`, `UserDialogController.java`) (Rule 5, Rule 9 & Rule 11)**:
  - Upgraded User Management MFA status badge to accurately reflect three authentic security states: `✔ Active` (enrolled and verified TOTP), `⏳ Pending Setup` (policy enabled but unverified enrollment), and `—` (disabled), preventing misleading false "Enabled" security status.
  - Replaced plain text `?` labels in the User Dialog with clickable SVG buttons (`IconFactory.compactIcon("info", 14)`) opening an informative modal dialog explaining the SuperAdmin Emergency Contact Policy, with non-focusable locked fields.

### Graceful Session Revocation & Real-Time Single-Device Concurrency Auto-Kick
- **Centralized Session Revocation Dispatcher & Active Heartbeat Auto-Kick (`DashboardController.java`, `ApiSession.java`, `UiTaskExecutor.java`) (Rule 4, Rule 10, Rule 12 & Rule 17)**:
  - Eliminated raw technical exception alerts (`AuthenticationRequiredException: Please sign in again`) and zombie desktop states when an account is signed into from another workstation.
  - Upgraded recurring 30-second client workstation heartbeat (`sendClientHeartbeatAsync`): catches `AuthenticationRequiredException` (HTTP 401) and immediately triggers `Platform.runLater` to display a clean, user-defined security dialog (`Session Terminated: Signed In from Another Workstation`) before gracefully redirecting to the login screen.
  - Implemented thread-safe `SessionRevocationListener` and debounced notification inside `ApiSession`: any API client encountering HTTP 401 or authentication revocation triggers a single coordinated sign-out flow.
  - Enhanced `UiTaskExecutor`: intercepts authentication failures during background reads or actions, logs clean audit events (`SESSION_SUPERSEDED`), and suppresses misleading per-screen error alerts (e.g. `Profile could not be loaded`) in favor of centralized session termination.

### Super Admin Remote Revocation & Unlicensed Workstation 1-Click Kick Authority
- **PostgreSQL Native Timestamps & SQL Token Interval (`ClientRegistryService.java`, `ClientRegistryTemporalSafetyTest.java`) (Rule 4, Rule 10 & Rule 17)**:
  - Resolved an issue where Super Admin 1-click kick/kill links generated in rogue instance alerts returned `⚠️ Invalid Token - This revocation token does not exist or has expired`.
  - Replaced raw `Instant` parameters in JDBC updates with native PostgreSQL interval computation `CURRENT_TIMESTAMP + INTERVAL '72 hours'` for token expiry and `CASE WHEN ? = true THEN CURRENT_TIMESTAMP ELSE NULL END` for logout telemetry, preventing `PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant`.
  - Prioritized exact `machine_id` lookups over generic company name matching in `recordHeartbeat(...)` so blacklisted workstations are immediately terminated on their next heartbeat regardless of company-wide active license rows.
  - Hardened `executeOneClickKick(...)` to match both dashed and undashed hardware IDs (`C78F-8CA1-B474-E8B6` and `C78F8CA1B474E8B6`) when setting `BLOCKED` status.

### Payment Transmission Dedicated Signature & Stamp Tab
- **Tab 4 (`🖋️ Company Signature & Stamp`) in Payment Transmission Dialog (`PaymentTransmissionDialog.fxml`, `PaymentTransmissionDialog.java`) (Rule 5, Rule 7, Rule 9, Rule 11 & Rule 12)**:
  - Eliminated vertical clipping at the bottom of Tab 1 by extracting the Company Signature & Commercial Stamp into a dedicated 4th tab with full-width layout, high-contrast status pill (`Active & Signed`), thumbnail preview (`90x42`), and modal preview action.

### Settings Display Name Live Synchronization & Snapshot Discard Reversion
- **Live Name Mirroring & Snapshot Reversion (`CompanySettingsPanel.fxml`, `SettingsController.java`) (Rule 5, Rule 11 & Rule 17)**:
  - Added live text listener linking Company Name to Application Display Name with descriptive explanatory tooltip.
  - Implemented true `revertSection(...)` on "Discard & Leave": discarding unsaved changes in Settings tabs now immediately restores the saved snapshot from `ConfigManager`, purges uncommitted file assets, and refreshes preview canvases.

# What's New in DSE ERP v11.0.66

### Light Theme Table Selection Lavender Modernization & Visual Contrast Parity
- **Elimination of Solid Dark Purple Table Row Selection (`app-dialog.css`, `light-theme.css`, `SharedUiOwnershipContractTest.java`) (Rule 5, Rule 7, Rule 11 & Rule 17)**:
  - Fixed an issue where selected table rows in Light Theme rendered with a solid dark purple background (`#6d28d9`) and forced white text (`#ffffff`), which clashed with the light UI and washed out semantic number and badge colors.
  - Replaced the high-specificity rule in `app-dialog.css` with standard theme soft lavender (`-fx-background-color: #eee8ff`), clear left-accent border (`-fx-border-color: transparent transparent #c4b5fd #7c3aed; -fx-border-width: 0 0 1 4;`), and dark slate primary text (`-fx-text-fill: #1e293b`).
  - Retained high-contrast semantic color tokens on selected rows for links and values (blue `#2563eb`, green `#16a34a`, orange `#d97706`, purple `#7c3aed`, pink `#e11d48`, teal `#0d9488`, indigo `#4f46e5`).
  - Added automated contract assertions in `SharedUiOwnershipContractTest.java` ensuring `#6d28d9` and `#5b21b6` cannot regress into `app-dialog.css`.

### Authentic Workstation Connection Channel Resolution & Telemetry Integrity
- **Real-Time Network Endpoint Resolution vs Static Client Profile Separation (`ClientRegistryController.java`) (Rule 4, Rule 5, Rule 11 & Rule 17)**:
  - Resolved a false positive where local workstation sessions were mislabeled as `Cloud Gateway` in the hero header and `Online • Cloud` in the telemetry table whenever a remote tunnel URL was registered on the client profile.
  - Implemented dynamic runtime network endpoint inspection (`isWorkstationCloudConnected()`): when running locally (`DeploymentMode.LOCAL`, `127.0.0.1`, `localhost`, or LAN IP), the workstation is accurately tagged as `Local Workstation` (`status-positive`, green hardware badge) and user sessions render as `🟢 Online • Local`.
  - Properly isolated remote tunnel availability: if `remote_url` is configured on the client profile, it is cleanly surfaced via informative tooltips without overriding local connection channel truth.

### Register Search Bar Non-Focused Outer Border Visibility
- **Permanent 1.2px Outer Search Border Across Sales and Purchase Registers (`SalesList.fxml`, `PurchaseList.fxml`, `light-theme.css`, `dark-theme.css`) (Rule 5, Rule 7 & Rule 11)**:
  - Fixed an issue where search shells across registers did not show an outer bounding line until clicked or focused.
  - Declared explicit `-fx-border-color: #cbd5e1; -fx-border-width: 1.2px;` in Light Theme and `-fx-border-color: #334155; -fx-border-width: 1.2px;` in Dark Theme, ensuring instant visual discoverability before user interaction.

### Zero Mock Data on Dashboard Active Sales KPI
- **100% Database-Driven Sales Metrics (`DashboardController.java`, `DashboardHome.fxml`) (Rule 6, Rule 11 & Rule 17)**:
  - Eliminated the hardcoded `+8.4%` mock percentage trend pill on the Dashboard Active Sales KPI card.
  - Replaced it with genuine database-calculated metrics and live active sales invoice counters.

### Top-User Profile Action Menu Colorful Semantic Icons
- **Theme-Agnostic Vibrant Action Glyphs (`light-theme.css`, `dark-theme.css`, `IconFactory.java`) (Rule 5, Rule 8, Rule 9 & Rule 11)**:
  - Ensured top-user profile dropdown items (Settings, Profile, Licensing, User Access, Logout) render crisp, colorful semantic SVG glyphs and text labels across both Light and Dark themes.

# What's New in DSE ERP v11.0.65

### Full-File 1:1 Line-by-Line Light & Dark CSS Symmetry (`light-theme.css`, `dark-theme.css`, `audit-modern-ui-symmetry.py`)
- **Strict 1:1 Line-by-Line Stylesheet Parity Across All 20,145 Lines (`light-theme.css`, `dark-theme.css`, `audit-modern-ui-symmetry.py`) (Rule 5, Rule 6, Rule 8, Rule 10 & Rule 11)**:
  - Repaired the corrupted `.page-header` selector on Line 1 of `light-theme.css` (`iled.page-header, .screen-header {` -> `.page-header, .screen-header {`).
  - Ported the 17 Sale & Purchase entry semantic field-label rules (`.purchase-page .sales-entry-field-label.field-label-*` and `.erp-field-label-colour-*`) into `dark-theme.css` with high-contrast Dark palette tokens and unified the 10 `.dse-global-search-v3-desc-*` blocks across both themes.
  - Aligned all 4,169 CSS rule blocks, property sequences, section headers, and blank lines across all 20,145 lines of `light-theme.css` and `dark-theme.css` so that every line `1..20,145` matches 1:1 (selector-for-selector and property-for-property on the exact same line number) with zero duplicate blocks (`duplicates=0`).

### SuperAdmin Workstation Telemetry & Daily Work Tracking Modernization
- **Client-Driven Local Work Date & PostgreSQL UTC Timezone Disconnect Elimination (`DashboardController.java`, `ClientRegistryService.java`, `ClientRegistryController.java`) (Rule 4, Rule 5, Rule 7, Rule 11, Rule 12 & Rule 17)**:
  - Fixed an issue where active user telemetry on "Today" showed empty results for late-night/early-morning sessions (00:00–05:30 IST) due to Hikari pool enforcing `SET TIME ZONE 'UTC'`.
  - Added explicit `"workDate": LocalDate.now().toString()` into the recurring 30-second client workstation heartbeat payload, persisted on the server via `CAST(? AS date)` to guarantee 100% calendar alignment with the user's business day regardless of server timezone.
  - Replaced the flawed wall-clock calculation (`EXTRACT(EPOCH FROM CURRENT_TIMESTAMP - first_login_today)`) with genuine accumulated active work seconds (`total_seconds_today`). Sessions under 60 seconds render gracefully as `"< 1 min"` instead of `0 hrs 0 mins`.
  - Upgraded telemetry status rendering: replaced uncolored Windows Unicode text emojis (`⚪ Active Now` / `⚪ Online`) with crisp JavaFX vector circle graphics (`IconFactory.compactIcon("circle", 8)`) and high-contrast semantic CSS status pill badges (`status-positive`, `badge-active`).
  - **Zero Truncation & Dynamic Viewport Sizing (Rule 7 & Rule 12)**: Injected `setMinWidth(Region.USE_PREF_SIZE)` on all toolbar date range buttons (`Today`, `Yesterday`, `This Week`, `This Month`, `Refresh Telemetry`) and prompt labels, preventing `T...` or `Yest...` truncation. Enforced `PopupTableWorkspace.prepareDialog(dialog, 1260)` and post-column `DynamicTableLayoutManager` installation with flex column resizing so all 7 columns scale cleanly across all screen sizes.
  - **Sub-Second Login Acceleration & Hardware Fingerprint Caching (`HardwareFingerprintUtil.java`, `LicenseVerifierService.java`, `AuthApiClient.java`, `LoginController.java`, `DashboardController.java`) (Rule 4 & Rule 10)**: Consolidated sequential Windows PowerShell hardware fingerprint calls into a single combined query with persistent user-home cache (`~/.jasvi/machine-fingerprint.v1.cache`) and virtual-thread startup pre-warming, activated 60-second TTL caching on `LicenseVerifierService.checkLicense()`, deduplicated `/api/runtime/status` checks, moved non-critical post-login hydration off the blocking login spinner, and deferred `DashboardController.idlePrewarm` keyframes so `useradmin` and `superadmin` sign-in transitions complete in under 1.5 seconds.
  - **Clickable `Total Work` Hyperlink & Day-by-Day `From Time → To Time` Work Breakdown Modal (`ClientRegistryController.java`, `ClientRegistryService.java`, `ClientRegistryController.java` [Server], `ProfessionalUiEnhancer.java`, `IconFactory.java`) (Rule 5, Rule 7, Rule 8, Rule 9, Rule 11, Rule 12, Rule 13 & Rule 17)**:
    - Rendered the `Total Work` column (`colHours`) as an interactive semantic `Hyperlink` (`table-hyperlink`) and added a `View Daily Breakdown` row action that opens a dedicated **Daily Work-Hours & Time Breakdown Dialog** displaying each date worked, exact `From Time (Login)`, `To Time (Logout / Active)`, `Time Window (From → To)`, `Work Duration`, and `Status`.
    - Fixed blank dynamic column headers on `colFirstLogin` (`First Login Today` / `Earliest Login`) and `colLastLogout` (`Last Logout / Disconnect` / `Latest Logout`) by mapping login/logout/disconnect semantics in `ProfessionalUiEnhancer.java` and guarding header text clearing.
    - Registered FontAwesome icon mappings in `IconFactory.java` for `circle`, `online`, `telemetry`, `kick`, `release`, `hardware`, and `server`, eliminating `?` fallback icons on `Active Now` and `Refresh Telemetry`.
    - Added automatic local workstation user synchronization (`syncLocalWorkstationUsersIfHost`), immediate login/logout telemetry hooks, and asynchronous cloud heartbeat relay (`relayHeartbeatToCentralCloudAsync`) so Super Admin tracks all local users and workstations in real time.
  - **3-Screen Telemetry Alignment, Day-Wise Rows & Per-Session Login/Logoff Intervals (`V11_0_65__client_user_session_log.sql`, `ClientRegistryService.java`, `ClientRegistryController.java`, `DashboardController.java`) (Rule 5, Rule 7, Rule 10, Rule 11, Rule 12, Rule 13 & Rule 17)**:
    - **Screen 1 (`Live Telemetry` column):** Shows live/seen workstation status along with today's cumulative work hours across all connected users on that machine (`Today Xh Ym`), with expanded minimum column width to eliminate text ellipsis.
    - **Screen 2 (`Live Users & Work-Hours Telemetry`):** Returns **Day-Wise × User** rows by default across filtered date ranges (`From Date` – `To Date`), adding `Work Date`, `Sessions` count, a `Day-Wise` / `User Summary` view toggle, live seat accuracy, and automatic date-preset highlight synchronization.
    - **Screen 3 (`Login & Logoff Session Breakdown`):** Promoted `client_user_session_log` to Flyway migration `V11_0_65` with historical backfill and safe schema detection (`hasSessionLogTable()`), eliminating `Transaction silently rolled back because it has been marked as rollback-only`, and displaying each individual login → logoff interval (`Session #`, `From Time`, `To Time`, `Time Window`, `Work Duration`, `Status`) with `Selected Day` / `Full Period` toggle.

### Settings iOS-Style Toggle Switches & Icon-Only Guidance System
- **Modern iOS-Style Switches & Compact Information Controls (`SettingsController.java`, `SecuritySettingsPanel.fxml`, `EmailSettingsPanel.fxml`, `light-theme.css`, `dark-theme.css`) (Rule 4, Rule 5, Rule 8, Rule 9 & Rule 11)**:
  - Modernized square legacy checkboxes across Settings tabs into sleek, animated iOS-style toggle switches (`.ios-toggle-switch`) with smooth thumb transitions and high-contrast theme styling.
  - Streamlined information and guidance buttons into compact, standardized icon-only controls (`IconFactory.compactIcon("info-circle")`) with informative tooltips, eliminating verbose button text and saving valuable horizontal header space.

### Universal Date & Timestamp Settings Compliance
- **Settings-Driven Date Formatting Across Registers, Dialogs & Reports (`BusinessClock.java`, `TaxInvoicePdfGenerator.java`, `TallyDocumentInspectionDialog.java`, etc.) (Rule 4, Rule 13 & Rule 17)**:
  - Audited and updated date parsing and display across all screens, inspection popups, and PDF generation engines to strictly follow user-configured format preferences (`AppConfig` / User Profile), ensuring 100% ecosystem uniformity.

### Security & Session Settings Panel SVGPath Namespace Repair
- **Zero-Crash Settings Navigation & Instant Panel Rendering (`SecuritySettingsPanel.fxml`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Fixed an issue where clicking the **Security & Session** tab (`btnTabSecurity`) in Settings failed to load and left the panel blank.
  - **Root Cause & Permanent Fix**: In `SecuritySettingsPanel.fxml`, the guidance icon on line 100 uses `<SVGPath>`, but the FXML header omitted `<?import javafx.scene.shape.SVGPath?>`. This triggered `javafx.fxml.LoadException: SVGPath is not a valid type` during `FXMLLoader.load()`, aborting section loading.
  - Added `<?import javafx.scene.shape.SVGPath?>` to the FXML header, ensuring immediate, zero-crash rendering of cloud telemetry metrics, inactivity session policies, MFA configuration, and document reference sync controls.

### Global Action Button Semantic Colors & Multi-Color Theme Parity
- **Vibrant Semantic Color Roles Across Modal Popups & Action Grids (`IconFactory.java`, `ClientRegistryController.java`) (Rule 4, Rule 5, Rule 8, Rule 9 & Rule 11)**:
  - Eliminated the monochrome fallback where multiple buttons in dialogs (e.g. Workstation Terminal Hub, Activation Leads, and Plans) rendered with the exact same blue outline (`approved-secondary-button`).
  - **Central Engine Expansion (`IconFactory.java`)**: Added first-class semantic button variant handlers for:
    - `whatsapp` -> `approved-emerald-button`, `erp-button-emerald` (Vibrant WhatsApp Green)
    - `calendar`, `schedule`, `date` -> `approved-purple-button`, `erp-button-purple` (Royal Purple)
    - `copy`, `paste` -> `approved-slate-button`, `erp-button-slate` (Slate Steel)
    - `telemetry`, `user`, `users` -> `approved-teal-button`, `erp-button-teal` (Deep Teal)
    - `kick`, `disconnect` -> `approved-coral-button`, `erp-button-coral` (Coral Warning)
    - `release`, `seat` -> `approved-amber-button`, `erp-button-amber` (Amber Action)
    - `hardware`, `application` -> `approved-slate-button`, `erp-button-slate` (Slate)
    - `reject` -> `approved-danger-button`, `erp-button-danger` (Danger Crimson)
  - **Workstation Terminal Hub Action Grid**: Configured all 10 buttons with distinct, high-contrast semantic color roles across both Light and Dark themes, ensuring zero visual monotony and immediate action clarity.

# What's New in DSE ERP v11.0.64

### Universal Table Register Column Chooser & Human-Readable Header Names
- **Visible Table Column Chooser & Zero-Clipping Scrollable Menu (`RegisterColumnPreferences.java`, `light-theme.css`, `dark-theme.css`) (Rule 4, Rule 5, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - Eliminated raw programmer variable names (`colInvoice`, `colDate`, `colSupplier`, `colAmount`, `colDue`) in the `+` column visibility chooser menu across all registers (Purchase, Sales, Quotations, Client Registry, Returns, and Ledgers).
  - **Human-Readable Header Resolution**: Implemented `resolveHeaderLabel` to retrieve the authentic user-facing table column header name (`Invoice No.`, `Date`, `Supplier`, `Amount`, `Payment Due`, etc.) from `"erp-header-label"` properties, graphics, or humanized IDs.
  - **Zero Truncation Guarantee**: Replaced the unbounded raw `ContextMenu` with a structured `CustomMenuItem` featuring a smooth, scrollable `ScrollPane` (`maxHeight: 360px`, `fitToWidth: true`). Guarantees that 100% of columns are visible, accessible, and scrollable on every monitor size without overflowing or falling off the bottom of the screen.
  - **Dynamic Right Alignment**: Replaced the hardcoded `-322px` horizontal offset with dynamic right-edge anchor alignment (`-popupWidth + anchor.getLayoutBounds().getWidth()`), eliminating off-screen drift.
  - **Reliable Chooser Binding**: Attached skin, scene, and width layout observers to ensure the `+` button is cleanly intercepted across all lifecycle pulses, completely suppressing JavaFX's native blank menu.
  - **Quick Action Controls**: Added active column count pill (`12 / 12 Active`), `[ ✓ Show All ]`, and `[ 🧹 Reset ]` controls, with automatic `DynamicTableLayoutManager` reflow on toggle.

### Universal Tooltip Legibility & JavaFX Text Fill Contrast Repair
- **Crisp High-Contrast Tooltips Across All 80+ Screens (`light-theme.css`, `dark-theme.css`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Fixed dark/unreadable tooltip text when hovering over table hyperlinks, code badges, or customized cells (such as Machine Hardware ID in `ClientRegistryController`).
  - **Root Cause & Permanent Fix**: JavaFX Tooltip skins render text through internal `javafx.scene.text.Text` (`LabeledText`) shapes that completely ignore `-fx-text-fill` and require `-fx-fill`. Without explicit `-fx-fill: #ffffff !important;`, the underlying cell's font color leaked into the tooltip text, rendering it nearly invisible against the dark `#0f172a` tooltip background in both Light and Dark themes.
  - Added explicit `-fx-fill: #ffffff !important;` and `-fx-text-fill: #ffffff !important;` to `.tooltip`, `.tooltip .text`, `.tooltip .label`, `.tooltip > .text`, and `.tooltip Text` across both `light-theme.css` and `dark-theme.css`, guaranteeing high-contrast, crystal-clear readability everywhere.

### System Diagnostics Filter Strip Reset Button Modernization
- **Vibrant Labelled Filter Reset Button (`SystemDiagnosticsDialog.java`) (Rule 4, Rule 5, Rule 8, Rule 9 & Rule 11)**:
  - Eliminated the cramped icon-only display of the date range Reset button in the Diagnostics toolbar.
  - Replaced empty button text and `top-icon` CSS class with an explicit `[ 🧹 Reset ]` label and standardized `approved-amber-button` styling.
  - Confirmed `[ 🔄 Refresh ]` is comfortably anchored in the bottom pagination action bar, ensuring clear visual balance and accessible touch/click targets without horizontal overflow.

### Universal Dialog Redundant Close Button Elimination & Vibrant Button Modernization
- **Centralized Duplicate Close Button & Bottom Panel Elimination (`AppDialogRenderer.java`, `app-dialog.css`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Eliminated the redundant bottom red `[ ❌ Close ]` button and collapsed the entire bottom button panel across 30 modal popups and inspection dialogs (including Client Registry Workstation Terminal Hub, Bank Statement History, Settings QR dialogs, and Update dialogs).
  - Automatically unmanages and hides `.button-bar` whenever a dialog's only button is `ButtonType.CLOSE` or `ButtonType.CANCEL`, saving 50–60px of vertical content real estate and removing visual clutter.
  - 100% JavaFX Contract Preservation: `ButtonType.CLOSE` remains registered in `DialogPane`, ensuring native ESC key handling, window modality, and lifecycle events continue to work seamlessly via the top-right header `[ ❌ ]` close button.
  - Standard action dialogs with affirmative choices (Save/Cancel, Confirm/Discard) retain their full interactive button bars.
- **Vibrant Action Button Styling & Standardized Icons (`SettingsController.java`, `CompanySettingsPanel.fxml`, `IconFactory.java`) (Rule 4, Rule 5, Rule 8, Rule 9 & Rule 11)**:
  - Modernized the 3D Machinery Showcase and Website Studio toolbar buttons (`Launch 3D Showcase (Browser)`, `Open Web Admin Studio`, `Reload from Server`, `Publish Showcase`) with vibrant semantic color classes (`approved-indigo-button`, `approved-purple-button`, `approved-teal-button`, `approved-primary-button`) and crisp FontAwesome 5 vector glyphs (`showcase`, `admin`, `refresh`, `cloud-upload`).
  - Added `admin` / `administrator` semantic glyph mappings (`fas-user-cog` in purple) to `IconFactory`.
  - Upgraded secondary action buttons to pop visually with high-contrast borders and smooth hover states across both Light and Dark themes, eliminating flat monochrome appearance.

### Robust Verification Gateway & Zero Format-String Collisions
- **Token-Based HTML Rendering for Document Privacy Verification Gateway (`PublicPaymentStatusService.java`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Eliminated the critical `HTTP 400 Bad Request` error (`Conversion = ';'`) on the public payment status verification page (`/payment-status`).
  - **Root Cause & Permanent Fix**: The CSS stylesheet embedded in the verification challenge page contained percent signs (`width: 100%;` and `top: 50%;`). When formatted via `String.format` / `""".formatted(...)`, the percent signs were treated as format specifiers followed by semicolons, throwing `UnknownFormatConversionException: Conversion = ';'` and resulting in HTTP 400.
  - Replaced format-string parsing with safe, deterministic token replacements (`{{COMPANY}}`, `{{ERROR_BLOCK}}`, `{{INVOICE_NO}}`, `{{TOKEN}}`) and escaped all CSS percentage literals to `%%`, guaranteeing zero format collision crashes regardless of CSS or user input.

### Accurate Payment & Refund Email Status Tracking
- **100% Truthful `@ Email Status` Badges (`PurchasePaymentController.java`, `RecordPaymentController.java`, `ReturnRefundController.java`, `PaymentRecordEntity.java`, `V11_0_64__payment_email_status.sql`) (Rule 4, Rule 5, Rule 11, Rule 17)**:
  - Eliminated false `SENT` badges: Previously, payment history tables evaluated `v.getValue() != null ? "SENT" : "PENDING"`, unconditionally displaying a green `SENT` badge for every record as soon as it was created, even when the user cancelled or skipped transmitting the email.
  - Added dedicated `email_status` column in `payment_record` and `return_refund` tables (defaulting to `PENDING`).
  - Payments and refunds now truthfully render with a high-contrast amber/neutral `PENDING` badge upon entry. The badge transitions to green `SENT` strictly and only after successful SMTP delivery via `EmailService`.
  - Added historical backfill migration (`V11_0_64__payment_email_status.sql`) linking existing `communication_log` dispatches to historical payment records.

### Context-Menu Send & Resend Actions for Payment Confirmations
- **Dynamic Row Actions Menu ("Send / Resend Payment Email") (`PurchasePaymentController.java`, `RecordPaymentController.java`, `ReturnRefundController.java`, `PaymentConfirmationPromptHelper.java`) (Rule 4, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - Added standardized action menu items across all payment and refund registers:
    - **Purchase Payment History:** `Send Remittance Advice` / `Resend Remittance Advice` (with standardized `email` icon).
    - **Customer Payment History:** `Send Payment Receipt Email` / `Resend Payment Receipt Email`.
    - **Return Refund History:** `Send Refund Advice Email` / `Resend Refund Advice Email`.
  - Seamless Retransmission: If an operator closes or cancels the initial email dialog, or needs to re-transmit confirmation to a supplier or customer later, clicking the action immediately prepares and opens the pre-populated `EmailTransmissionDialog` with the exact payment date, amount, reference, and document PDF.
  - Upon transmission, the row's `@ Email Status` updates in real time to `SENT` and audit trails are recorded.

# What's New in DSE ERP v11.0.63

### Shared Client Workspace Self-Healing & Setup Wizard Bypass
- **Automatic Shared Client Recovery (`WorkspaceManager.java`, `SetupWizardController.java`) (Rule 4, Rule 17)**:
  - Eliminated the recurring Setup Wizard ("Choose your workspace") modal dialog pop-up on UAT and PROD workstation launches.
  - Implemented automatic pointer file self-healing: If `workspace.properties` is missing or temporarily cleared on a client machine where `%APPDATA%\DSE ERP\SharedClient` already exists with valid shared client settings, `WorkspaceManager.initialize()` instantly repairs the pointer and locks to `MANAGED_SHARED_ROOT`, launching straight into the Login Screen without user friction.
  - Enhanced `SetupWizardController.java` to pre-select the "Connect to an existing workspace (Shared Client)" radio button whenever existing shared configuration is detected.

### Brand Domain Realignment & Zero-Failure Live Settlement Verification Gateway
- **Configurable Public URL for HTML View & Direct Backend Server Resolution (`InvoiceSettingsPanel.fxml`, `SettingsController.java`, `MessageTemplateService.java`) (Rule 2, Rule 4, Rule 5, Rule 11 & Rule 17)**:
  - Added explicit **"Public URL for HTML View"** (`company.publicPortalUrl`) setting in **Settings ➔ Invoices & Delivery**, placed symmetrically alongside the Company Website field.
  - Transparent & Predictable Resolution: When configured by an operator or developer, the system uses the exact URL specified. When left blank, it automatically defaults to the connected Spring Boot backend server (`ConfigManager.getDataApiBaseUrl()`):
    - **Local Workstation:** `http://127.0.0.1:58080/payment-status` (seamless local browser testing with `[ 🌐 Preview Real HTML ]`)
    - **UAT Cloud:** `https://api-uat.jasviindustries.in/payment-status` (isolated UAT testing)
    - **PROD Cloud:** `https://api.jasviindustries.in/payment-status` (official production verification)
  - Completely decouples public customer verification from internal administrative portals (`erp.jasviindustries.in`).
- **Resilient Document Privacy Verification Gateway & Zero 400 Bad Request Rejections (`PublicPaymentStatusService.java`, `MessageTemplateService.java`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Eliminated abrupt `400 Bad Request` errors caused when aggressive email security sanitizers (Gmail, Outlook, SafeLinks) strip or truncate unescaped URL query tokens.
  - Hardened HTML link attributes by escaping `&` to `&amp;` in all email CTAs.
  - Implemented graceful Document Privacy Verification Gateway: If a link's cryptographic token is stripped, customers can verify their document by entering ANY ONE of:
    1. Invoice / Bill Number
    2. Document Date
    3. Total or Settlement Amount
  - Added relative form submission action ensuring seamless verification across all domains.
- **Settings-Driven Date Formatting Parity (`MessageTemplateService.java`, `SettingsController.java`) (Rule 13)**:
  - Enhanced `cleanExecutiveDate(...)` to parse and format dates from ISO, standard Indian, and day-number strings into full `DD MMM YYYY` format across all email templates.

# What's New in DSE ERP v11.0.62

### Dynamic Stage & Taskbar Icon Personalization from Application Mark
- **Dynamic Application Stage & Taskbar Logo (`SceneManager.java`, `DashboardController.java`) (Rule 4, Rule 5, Rule 11 & Rule 17)**:
  - Enabled dynamic application window title bar and taskbar branding driven by the user-configured **Application Mark / Splash Logo** (`application.markImagePath` under **Settings -> Company & Branding**).
  - Automatically refreshes the live JavaFX stage icon in real time whenever settings are saved or branding is refreshed, without requiring application restart or reinstallation.
  - Implemented robust multi-tiered fallback: dynamic user mark -> `/installer/logo-1024.png` -> `/logo.png`.
  - **Statutory Brand Isolation Guaranteed**: Statutory **Invoice Logo** (`company.logoPath`) and **Authorized Signature** (`company.signaturePath`) remain strictly segregated and 100% untouched under Invoices & Billing, ensuring zero impact on official tax invoices and legal documents.

### Real HTML Email Browser Preview & Settlement Audit Logging
- **Instant Browser HTML Preview (`EmailTransmissionDialog.fxml`, `EmailTransmissionDialog.java`) (Rule 4, Rule 5, Rule 8, Rule 11 & Rule 12)**:
  - Added `[ 🌐 Preview Real HTML ]` button directly to `EmailTransmissionDialog` tab toolbar.
  - Generates the exact byte-for-byte responsive HTML email (letterhead, recipient metadata, document table, dual bank details, and HMAC payment status link) using live form values and launches it instantly in the operator's default browser (Chrome, Edge, Safari, Firefox) for 100% pixel-perfect inspection before sending.
- **Universal Communication Center Audit Logging for All Settlements (`PaymentConfirmationPromptHelper.java`, `SupportService.java`) (Rule 4, Rule 10, Rule 11 & Rule 17)**:
  - Resolved the communication audit omission: Every payment confirmation email (Customer Sales Receipts, Supplier Purchase Remittance Advice, Return Refund Vouchers) now automatically writes to `communication_log` via `SupportApiClient.communication(...)`.
  - Both `SENT` (successful delivery) and `FAILED` (SMTP exceptions) are tracked in real-time with timestamp, operator, recipient, subject, and document linkage.
  - Enhanced `SupportService.communications()` server query to resolve document numbers for `SALES_RETURN` and `PURCHASE_RETURN` in addition to Sales, Purchases, and Quotations.
  - Fully integrated with `CommunicationCenter.fxml` for central review, KPI metrics, and one-click `[ 🔁 Resend Email ]` workflows.

# What's New in DSE ERP v11.0.61

### Activity-Based Multi-Identity Email Dispatch & Executive Communications Architecture
- **Activity-Based Department Email Routing & Master Feature Toggle (`EmailSettingsPanel.fxml`, `SettingsController.java`, `EmailService.java`, `EmailTransmissionDialog.fxml`, `EmailTransmissionDialog.java`) (Rule 4, Rule 5, Rule 8, Rule 9, Rule 11 & Rule 17)**:
  - Added user-defined master feature toggle `email.activityRouting.enabled`: When toggled OFF, single company master credentials dispatch all emails; when toggled ON, distinct department sender profiles automatically route outgoing emails based on document activity (Sales Invoices, Quotations, Purchase Orders, Returns, Accounts/Generic).
  - Fully Configurable Department Profiles: Each profile supports custom Sender Display Name, Sender Email Address, App Password/Passcode, SMTP Host, and SMTP Port with individual `[ 🧪 Test Connection ]` verification and secure credential storage.
  - Interactive Sender Identity Override in `EmailTransmissionDialog`: Outgoing email modal displays dynamic `Sender Account Profile` dropdown allowing operators to preview and switch between routed department accounts on the fly.
- **Executive HTML Email Letterhead & Live In-Dialog Dual-View Preview (`EmailTransmissionDialog.fxml`, `EmailTransmissionDialog.java`, `MessageTemplateService.java`, `dark-theme.css`, `light-theme.css`) (Rule 5, Rule 7, Rule 11 & Rule 12)**:
  - Transformed `EmailTransmissionDialog` with a sleek dual-view segmented tab control: `[ ✍️ Edit Message ]` and `[ 👁️ Executive Preview ]`.
  - The Executive Preview renders a responsive email letterhead card with real-time company branding, recipient metadata, high-contrast typography, document summary table, dual-banking details, and interactive live status button preview in 100% Light and Dark theme parity without controller color leaks.
- **Universal Settlement Confirmation, Remittance Advice & Refund Pipeline (`PaymentConfirmationPromptHelper.java`, `RecordPaymentController.java`, `SalesListController.java`, `PurchasePaymentController.java`, `ReturnRefundController.java`, `BankStatementController.java`) (Rule 4, Rule 8, Rule 11 & Rule 17)**:
  - Unified automated transaction confirmation across all financial workflows in the enterprise:
    1. **Customer Sales Receipts:** Manual entry in `RecordPayment.fxml`, quick row action in `SalesList.fxml`, and bank credit reconciliation matching. Dispatches Payment Receipt with live status link and dual bank details.
    2. **Supplier Purchase Remittance Advice:** Manual entry in `PurchasePayment.fxml` and bank debit reconciliation matching. Dispatches official Remittance Advice to the vendor with bill total, amount disbursed, UTR/instrument reference, and remaining balance payable.
    3. **Customer & Supplier Return Refund Confirmations:** Manual entry in `ReturnRefund.fxml` and bank reconciliation matching. Dispatches refund settlement receipts for both Sales Returns and Purchase Returns.
  - Governed by master toggle `bank.paymentConfirmationEmail.enabled`: When enabled, any financial settlement triggers the interactive prompt to transmit the official receipt to the party's registered email; when disabled, settlements save silently.
  - Integrated with `EmailTransmissionDialog` with dual-view `[✍️ Edit Message]` and `[👁️ Executive Preview]` in 100% Light and Dark theme parity.
- **Dual Bank Details & Clean Corporate Settlement (`MessageTemplateService.java`, `EmailTransmissionDialog.java`) (Rule 11 & Rule 17)**:
  - Payment confirmation templates feature dual bank details: Beneficiary Bank Account (Company bank name, account number, IFSC code) and Remitter Bank Account (Bank statement narration, UTR/Transaction Reference, matched date).
  - Permanently removed UPI/QR details as requested, focusing on clean corporate RTGS/NEFT/IMPS settlement transparency.
- **Live Payment Status Verification Portal with Cryptographic HMAC-SHA256 Token (`PublicPaymentStatusController.java`, `PublicPaymentStatusService.java`, `PaymentStatusTokenService.java`, `SecurityConfig.java`, `PaymentRecordRepository.java`) (Rule 4, Rule 10, Rule 11 & Rule 17)**:
  - Generated secure public HMAC-SHA256 tokenized link for each invoice (`/public/payment-status?inv={InvoiceNo}&token={HMAC}`).
  - Embeds prominent `[ 🔍 View Live Payment Status ]` button directly into outgoing invoice and payment confirmation emails.
  - Spring Boot backend serves a responsive live payment status card showing real-time billed amount, total payments received, remaining balance, complete transaction history table, and beneficiary settlement bank details, protected against parameter tampering.
  - Architecture gate compliant: All persistence queries use Spring Data JPA `PaymentRecordRepository`, `SalesHeaderRepository`, and `JpaNativeRepository` via `PublicPaymentStatusService` without direct JDBC in controllers.
- **Record-Type Specific Signatures under Settings (`EmailSettingsPanel.fxml`, `SettingsController.java`, `MessageTemplateService.java`) (Rule 5, Rule 11 & Rule 17)**:
  - Allowed configuring distinct executive signatures for Sales Invoices, Quotations, Purchase Orders, and Returns, falling back gracefully to Company Master Signature if unset.

# What's New in DSE ERP v11.0.60

### Pre-Authentication Execution Resilience & Login Button Unfreeze
- **UiTaskExecutor Pre-Auth Key Recognition (`UiTaskExecutor.java`) (Rule 4, Rule 10 & Rule 17)**:
  - Fixed pre-authentication failure handler suppression where incorrect password attempts left the login button permanently frozen on `"SIGNING IN..."`.
  - Added `isPreAuthKey(key)` recognizing `login-*`, `registration-*`, `register-*`, and `password-reset-*` tasks, allowing login errors to cleanly report feedback and re-enable buttons.

### Master Licensor Studio Multi-User Work-Hours & Session Telemetry
- **Multi-User Live Telemetry Drawer (`ClientRegistry.fxml`, `ClientRegistryController.java`, `V11_0_60__client_user_work_session_telemetry.sql`) (Rule 4, Rule 5, Rule 7, Rule 11 & Rule 12)**:
  - Added `client_user_telemetry` tracking real-time work sessions for all users in a company (e.g. Company A with 3 users).
  - Displays Username, Role, First Login Today, Last Logout / Active Now, Total Cumulative Work Hours Today, and Live Online/Offline status badge.
  - Added instant administrative action buttons: `[ 🛑 Kick Session ]` and `[ 🔒 Lock User ]`.
  - Added `colPurchased` in Master Client Registry table showing Plan Tier (Gold, Silver, Platinum) and Purchase Status (`Purchased` vs `Trial / Unpaid`).

### Automated Rogue Local Instance Detection & Dual Security Alert
- **Rogue Client Interceptor & Instant 1-Click Remote Kick (`ClientRegistryService.java`, `LicensingApiController.java`, `DashboardController.java`) (Rule 4, Rule 10 & Rule 17)**:
  - Heartbeat automatically detects standalone or offline local instances running without an active registered plan.
  - Dual-Channel Alert: Simultaneously dispatches high-priority Email and WhatsApp message to Super Admin's primary number with machine UUID, IP address, hostname, and reported users.
  - One-Click Remote Kill Switch: Email and WhatsApp contain an HMAC-signed 1-click URL (`/api/license/super/kick-client`) allowing Super Admin to immediately terminate active sessions and blacklist the rogue terminal from any mobile device without logging in.
  - Rogue terminal receives instant `403 LICENSE_BLOCKED` lockout modal suspending application access.

### Cross-Platform macOS & Windows Frameless Dialog Visual Parity
- **Universal Frameless Dialog Architecture (`OwnedAlert.java`, `OwnedDialog.java`, `OwnedChoiceDialog.java`, `OwnedTextInputDialog.java`, `PlatformUiSupport.java`, `AppDialogRenderer.java`) (Rule 5, Rule 12 & Rule 18)**:
  - Eliminated native OS window chrome and the macOS 3-button traffic-light top title bar on modal dialogs by unifying all modal stages on `StageStyle.TRANSPARENT`.
  - Replaced legacy OS-dependent `StageStyle.UTILITY` on macOS with `StageStyle.TRANSPARENT` and unconditional transparent scene fills.
  - Retains smooth cross-platform dragging via `AppDialogRenderer`'s custom styled header while achieving 100% identical frameless design system parity between Windows and macOS.

### Licensor Studio Telemetry, UI Modernization & Zero-Re-Entry Machine Lockout
- **Table Header Icon-to-Text Gap Elimination & Left Alignment (`IconFactory.java`, `light-theme.css`, `dark-theme.css`) (Rule 5 & Rule 7)**:
  - Eliminated the wide empty gap between table header icons and header text across all 74 desktop registers and tables.
  - Realigned `.column-header .label`, `.erp-table-header-content`, and `.erp-table-header-label` to `CENTER-LEFT` with 4px tight spacing and explicit `title.setAlignment(Pos.CENTER_LEFT)`, anchoring icons and labels side-by-side at the start of each column.
- **PostgreSQL User Lock Integer Column Compatibility (`ClientRegistryService.java`) (Rule 4 & Rule 17)**:
  - Resolved `java.lang.IllegalStateException: ERROR: column "locked" is of type integer but expression is of type boolean` in `ClientRegistryService.lockClientUser`.
  - Updated the update query to integer `1` (`UPDATE users SET locked = 1, lock_reason = 'LICENSOR_ADMIN', row_version = row_version + 1 WHERE username = ?`), strictly complying with PostgreSQL 16 schema.
- **Remote Licensor User Unlock & Deactivation / Activation Lifecycle (`ClientRegistryService.java`, `ClientRegistryController.java`, `ClientRegistryApiClient.java`, `ClientRegistryController.java`) (Rule 4, Rule 8 & Rule 17)**:
  - Added `unlockClientUser` API and service logic resetting `locked = 0`, `lock_reason = 'NONE'`, `failed_attempts = 0`, and `mfa_failed_attempts = 0`.
  - Added `setUserActiveStatus` API and service logic updating `active = 1` or `0`, terminating active tokens from `auth_session` and setting telemetry `is_active_now = false` upon deactivation.
  - Upgraded telemetry dialog user action menu to dynamically toggle between `[ 🔒 Lock Account ]` / `[ 🟢 Unlock Account ]` and `[ ⏸️ Deactivate User ]` / `[ ▶️ Activate User ]` with virtual thread execution and instant UI refresh.
- **Direct Interactive Telemetry Badge (`ClientRegistryController.java`) (Rule 8 & Rule 11)**:
  - Added pointer cursor and direct click handler to the `🟢 Online • 1/5 Users` badge in the Live Telemetry column, instantly opening the Multi-User Telemetry dialog without navigating into the Actions menu.
- **Content-Adaptive Telemetry Dialog & Standard Actions (`ClientRegistryController.java`) (Rule 7, Rule 8 & Rule 12)**:
  - Expanded Live Users & Work-Hours dialog width to 1060px, allocating dynamic proportional widths to prevent column header and value truncation (`SUPER_ADMIN` displayed in full).
  - Standardized user action controls with a central `MenuButton` dropdown (`Kick Session`, `Lock / Unlock Account`, `Deactivate / Activate User`), eliminating clipped inline buttons and `...` ellipsis.
- **Subscription Plans Active Modules Hyperlink (`ClientRegistryController.java`) (Rule 8 & Rule 11)**:
  - Turned the `Features` column (`28 / 28 Modules Active`) into an interactive hyperlink that opens the complete module access inspection matrix.
- **Main Client Registry Direct Session Kick Action (`ClientRegistryController.java`) (Rule 8 & Rule 17)**:
  - Added dedicated `🛑 Kick Active User Sessions` action in the client row Actions menu to terminate active sessions immediately.
- **Instant Rogue Alert Testing Tool (`ClientRegistry.fxml`, `LicensingApiController.java`, `ClientRegistryApiClient.java`) (Rule 10 & Rule 17)**:
  - Added `[ 🧪 Test Rogue Alert ]` toolbar action in Licensor Studio to test the automated Email & WhatsApp alert pipeline with a live HMAC-signed 1-click Kick URL.
- **Turn-Zero Login Gate Machine Blacklist (`AuthService.java`, `AuthController.java`, `AuthApiClient.java`) (Rule 4 & Rule 17)**:
  - Hardened `/api/auth/login` to inspect workstation hardware ID (`X-Machine-Id`). If the machine is marked `BLOCKED` in `licensed_client_registry`, sign-in is immediately rejected with a `403 FORBIDDEN` lockout, preventing kicked or rogue machines from logging in with new or existing users.

# What's New in DSE ERP v11.0.59

### 15-Tier Universal Button Semantic Colorization & Theme Parity
- **15 Semantic Color Tiers across All Screens & Dialogs (`IconFactory.java`, `dark-theme.css`, `light-theme.css`, `app-dialog.css`) (Rule 5, Rule 8, Rule 9 & Rule 11)**:
  - Systematically colorized buttons across all 74+ FXML screens, modal dialogs, and popups.
  - Implemented 15 distinct semantic button color tiers:
    - Primary Action (`erp-primary-action-btn`, `#2563eb`)
    - Secondary Action (`erp-secondary-action-btn`, `#475569`)
    - Success / Positive Action (`erp-success-action-btn`, `#16a34a`)
    - Warning Action (`erp-warning-action-btn`, `#d97706`)
    - Destructive / Danger Action (`erp-danger-action-btn`, `#dc2626`)
    - Information Action (`erp-info-action-btn`, `#0284c7`)
    - Ghost / Subtle Outline Action (`erp-ghost-action-btn`)
    - AI Diagnostics / Neural Action (`erp-ai-action-btn`, `#7c3aed`)
    - Custom Action Tiers 9 through 15 (Cyan, Emerald, Amber, Indigo, Rose, Teal, Slate).
  - Ensured complete Light and Dark theme parity: buttons maintain high contrast, vivid SVG icons, and zero invisible text or muted monochrome greys.

### Master Client Companies Registry & Licensor Studio Temporal Safety
- **Resilient Temporal Type Conversion (`ClientRegistryService.java`, `LicenseVerifierService.java`) (Rule 4 & Rule 17)**:
  - Fixed `Unsupported field: InstantSeconds` exception during License Renewal (+1 Year).
  - Standardized date-time conversion to handle `LocalDateTime` via `ldt.atZone(ZoneId.systemDefault()).toInstant()`, along with `LocalDate`, `Instant`, `ZonedDateTime`, and `OffsetDateTime`.
  - Added unit test suite `ClientRegistryTemporalSafetyTest` to permanently prevent regression.

### Debit Note Interstate Tax Calculation & Compiler Stability
- **Debit Note Interstate IGST Calculation Fix (`CreditDebitNoteService.java`) (Rule 4 & Rule 17)**:
  - Fixed interstate tax classification in `createDebitNote()` to inspect `dto.supplierGstin()` instead of `dto.partyGstin()`.
  - Eliminated Maven compilation failure in server module during desktop application bootstrap.

# What's New in DSE ERP v11.0.58

### Settings Category Navigation Modernization & Visual Symmetry
- **Colorized SVG Icons for All 12 Settings Category Tabs (`Settings.fxml`) (Rule 8, Rule 9 & Rule 11)**:
  - Upgraded all 12 primary settings category tabs with dedicated, modern SVG vector icons:
    - `Company & Profile` (`erp-semantic-blue`)
    - `Payment & Bank` (`erp-semantic-cyan`)
    - `Invoice & Delivery` (`erp-semantic-orange`)
    - `Email Configuration` (`erp-semantic-sky`)
    - `WhatsApp & WAHA` (`erp-semantic-green`)
    - `Notifications` (`erp-semantic-amber`)
    - `Security & Session` (`erp-semantic-coral`)
    - `Workspace & Storage` (`erp-semantic-teal`)
    - `Shortcuts` (`erp-semantic-purple`)
    - `Application Updates` (`erp-semantic-indigo`)
    - `Module Activation` (`erp-semantic-pink`)
    - `3D Showcase` (`erp-semantic-cyan`)
  - Each tab pairs its semantic icon with vibrant theme-driven color classes, maintaining distinct visual hierarchy and zero monochromatic grey styling.

### Universal Theme Parity & Zero Button Jump
- **Complete Light & Dark Theme Parity (`dark-theme.css`, `light-theme.css`) (Rule 5 & Rule 12)**:
  - Added dedicated styling rules for `.settings-tab-btn` across both dark and light theme stylesheets.
  - Implemented crisp SVG fill rules (`-fx-fill: -dse-text` default, semantic accent on hover, and pure `#ffffff` on active selection).
  - Enforced zero button jump (`-fx-translate-y: 0px`) across default, hover, focused, and pressed states, eliminating jitter or layout shift during navigation.
- **Button Role Isolation & Protection (`UiDesignSystem.java`, `IconFactory.java`, `SettingsController.java`) (Rule 4, Rule 8 & Rule 10)**:
  - Protected `.settings-tab-btn` from generic design system transformations and unwanted button role cascades.
  - Preserved active section selection states seamlessly without stylesheet thrashing.

# What's New in DSE ERP v11.0.57

### UI Cleanliness & AI Copilot Decoupling
- **Clean Dashboard Top Bar & Login Screen Restoration (`Dashboard.fxml`, `DashboardController.java`, `Login.fxml`, `LoginController.java`) (Rule 4, Rule 5 & Rule 12)**:
  - Removed top-bar AI Copilot button and `menuUser` copilot menu item from `Dashboard.fxml`, restoring the application header to its standard 6-button layout (Theme, Sync, Notifications, Email, WhatsApp, Diagnostics, Profile Menu).
  - Removed the `[AI Subscription & Setup Guide]` button from `Login.fxml` and `LoginController.java`, keeping the login interface focused, clean, and uncluttered.
  - Retained internal self-healing diagnostic helpers and PII masking libraries (`ActiveViewContextService.java`) for background diagnostic integrity without invasive UI controls.

### General Ledger & Indian GST Accounting Core (ICAI & GST Compliance)
- **Spring Boot General Ledger API Integration (`GeneralLedgerApiClient.java`, `GeneralLedgerController.java`) (Rule 4 & Rule 17)**:
  - Connected `Jasvi-Desktop` General Ledger to the Spring Boot REST API (`/api/accounting`) via typed client.
  - Eliminated all mock numbers, in-memory placeholders (`cashOnHand = 25000.0`, `bankBalance = 100000.0`, fallback inventory, hardcoded arrays) in compliance with Rule 17 (Zero Mock Data).
  - Authentic Trial Balance, Chart of Accounts, and Financial Statements (Assets, Liabilities, Revenue, Expense, Net Profit) are loaded directly from PostgreSQL persistence.
- **Indian GST Sub-Ledger Double-Entry Splitting (Rule 4, Rule 11 & Rule 17)**:
  - Aligned double-entry posting with Indian Accounting Standards (ICAI) and GST legal requirements:
    - Replaced the single lumped `"Domestic Sales Revenue + Output GST"` entry with legally compliant account breakdown:
      - Intra-State Sales: Dr `1040 Sundry Debtors`, Cr `4010 Domestic Sales Revenue` (taxable value), Cr `2081 Output CGST Payable` (50%), Cr `2082 Output SGST Payable` (50%).
      - Inter-State Sales: Dr `1040 Sundry Debtors`, Cr `4020 Inter-State Sales Revenue` (taxable value), Cr `2083 Output IGST Payable`.
      - Inward Purchases: Cr `2010 Sundry Creditors`, Dr `5020 Raw Material Purchases` (taxable value), Dr `1081 Input CGST Pool` (50%), Dr `1082 Input SGST Pool` (50%) or Dr `1083 Input IGST Pool`.
- **DRAFT vs POSTED General Ledger State Machine & 1-Click Posting Action (Rule 4, Rule 8, Rule 9 & Rule 11)**:
  - Enhanced `GeneralLedgerService.java` to support `status` (`DRAFT` vs `POSTED`). Draft vouchers do not alter general ledger account balances until explicitly posted.
  - Added `@PostMapping("/journal-entries/{id}/post")` endpoint on the Spring Boot backend.
  - Added primary **"Post to Ledger"** button with standardized `check` icon inside the Journal Voucher Detail dialog for all DRAFT records, posting the voucher and updating financial statements in real time.

### System Settings Flags & Operational Automations
- **Customer Credit Limit Hard-Stop Enforcement (`SalesController.java`) (Rule 4 & Rule 12)**:
  - Wired `module.automation.creditHardStop` (`credit_control.hard_stop`) in `SalesController.saveSale()`.
  - When enabled, calculates total customer exposure (current outstanding + new invoice balance). If the customer credit limit is exceeded, presents a clean, theme-styled `warningConfirm` dialog allowing authorized operators to review exposure details and choose to **Override & Save** or **Cancel Sale**.
- **User Notification Category Preference Gating (`NotificationService.java`) (Rule 4 & Rule 10)**:
  - Enforced user-selected category preferences via `NotificationPreferenceService.current().categoryEnabled(category)`.
  - Deselected or disabled notification categories are strictly filtered before system alert creation, respecting user preferences across all 24 operational notification categories while adhering to architecture contract tests.
- **Automated Daily Executive Briefing (`ExecutiveBriefingScheduler.java`) (Rule 4 & Rule 17)**:
  - Added Spring scheduled service `@Scheduled(cron = "${dse.briefing.cron:0 0 20 * * *}")` executing daily at 8:00 PM.
  - Governed by `module.briefing.daily` setting to compile day's sales, collections, purchases, payables, and low stock warnings into an automated executive briefing.

### Universal Protected Bank Statement Automated Decryption, Preamble Extraction & Multi-Bank Ingestion
- **Automated Bank Footer & Summary Exclusion (`UniversalBankStatementParser.java`) (Rule 4 & Rule 17)**:
  - Added intelligent bank statement footer and metadata filtering (`Generated On:`, `State account branch`, `GSTIN`, `STATEMENT SUMMARY`, `computer generated statement`, `Contents of this statement`, `Registered Office Address`, `--- End Of Statement ---`, `*Closing balance includes`).
  - Automatically excludes trailing non-transaction metadata, completely eliminating spurious `INVALID_ERROR` date parsing failures on Indian bank statement exports (such as HDFC Bank NetBanking `.xls`/`.csv` files).
- **Preamble Bank Identity & Account Mismatch Guard (`UniversalBankStatementParser.java`, `UniversalBankStatementImportDialog.java`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Added multi-cell regex detection for bank account numbers (`Account No :<digits>`) and bank identity detection (`HDFC Bank`, `Kotak Mahindra Bank`, `ICICI Bank`, `Axis Bank`, `State Bank of India`, `Canara Bank`, `Bank of Baroda`, `Punjab National Bank`).
  - If the selected target account in the wizard does not match the bank account found in the statement file, the dialog flags a warning badge and prompts with 1-click **"Auto-Switch Bank"** alignment.
- **Partial Batch Ingestion (Import Valid Rows & Skip Error Rows) (`UniversalBankStatementImportDialog.java`) (Rule 4, Rule 8, Rule 11 & Rule 17)**:
  - Eliminated the all-or-nothing blocking barrier when a batch has both valid and error records.
  - When valid transactions exist alongside error rows, enables **"Import Valid Rows (X)"** with explicit confirmation, shipping only verified transactions to the server while skipping error records.
  - Backed by transaction fingerprinting and server-side deduplication so operators can fix and re-upload the remaining rows later without duplicate postings.
- **98% Full-Screen Workspace, Status Filter & Zero Column Truncation (`UniversalBankStatementImportDialog.java`) (Rule 5, Rule 7, Rule 9 & Rule 12)**:
  - Sized the wizard dialog dynamically to 98% of the monitor's usable bounds, maximizing table space.
  - Added a status filter dropdown above the preflight validation table (`All Records`, `Errors Only`, `Valid Only`) allowing operators with large statements (1,000+ records) to jump directly to error rows.
  - Sized and enabled wrapping on the `Validation Message` column with instant tooltips, enforcing Rule 12 (Zero Truncation Guarantee).
- **Automated Silent Decryption for Standard Bank Excel Exports (`ImportWorkbookBridge.java`) (Rule 4 & Rule 17)**:
  - Added transparent two-stage silent decryption fallback in `ImportWorkbookBridge.openWorkbook()`:
    - Automatically tests empty password (`""`) and Microsoft's default read-only token (`"VelvetSweatshop"`) upon catching `EncryptedDocumentException`.
    - Allows encrypted compound statement packages (such as Kotak Mahindra Bank NetBanking `.xlsx` exports) to decrypt and load seamlessly with zero user intervention, mirroring Microsoft Excel's native behavior.
- **Interactive Password Modal & Immediate Re-Try (`UniversalBankStatementImportDialog.java`, `UniversalBankStatementParser.java`) (Rule 4, Rule 5, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - When statements are genuinely protected by custom bank passwords (such as Kotak CRN, Date of Birth in `DDMMYYYY`, Company PAN, or Account Number), the Data Shipping Wizard displays a clean theme-styled `OwnedTextInputDialog` modal with helpful password hint formatting.
  - Upon password submission, the parser immediately unlocks and populates the preflight validation table, turning the status badge green (`status-positive`) and enabling the **Start Data Shipping** button.
  - If an incorrect password is typed, provides an immediate non-destructive warning and re-prompts without requiring the operator to re-browse or re-drag the file.

### Super Admin Commercial Catalog & Subscription Plan Deletion Alignment
- **PostgreSQL Table Relation Alignment (`ClientRegistryService.java`) (Rule 4 & Rule 17)**:
  - Corrected table reference in `deletePlan()` from `licensed_client` to `licensed_client_registry`.
  - Resolves `ERROR: relation "licensed_client" does not exist` when Super Admin removes obsolete or inactive subscription plans (e.g. `BILL_TO_TALLY`), while maintaining strict protection preventing deletion of plans with active client licenses assigned.

# What's New in DSE ERP v11.0.56

### Universal Statement 2-Digit Year Parsing, Asterisk Divider Filtering, Password Decryption & Real-Time AI Error Diagnostics
- **Resilient 2-Digit Year (`yy`) & Bank Divider Normalization (`UniversalBankStatementParser.java`) (Rule 4, Rule 7 & Rule 17)**:
  - Added support for 2-digit year formats (`dd/MM/yy`, `d/M/yy`, `dd-MM-yy`, `d-M-yy`, `MM/dd/yy`, `M/d/yy`, `yy-MM-dd`) with dynamic century conversion (e.g. `03/04/26` to `2026-04-03`).
  - Added automatic detection and skipping for bank privacy divider lines and asterisk rows (e.g. `********` in HDFC Bank statements), eliminating spurious preflight validation errors.
- **Interactive Password Decryption for Protected Statements (`ImportWorkbookBridge.java`, `UniversalBankStatementImportDialog.java`) (Rule 4, Rule 11 & Rule 12)**:
  - Added encrypted workbook detection and interactive statement password dialog prompting the operator for statement decryption password/DOB/PAN/account, seamlessly decrypting and loading transactions without manual Excel unprotecting.
- **Contextual Antigravity AI Error Diagnostics Assistant (`AiDiagnosisDialog.java`, `ErpAgentService.java`, `AppDialogService.java`) (Rule 4, Rule 5, Rule 8, Rule 9 & Rule 12)**:
  - Transformed the `[ AI Diagnose ]` error popup button into a dedicated, rich AI Diagnostic Assistant Modal.
  - Contextually analyzes error messages, calling components, and root causes via Google Antigravity Agent (Gemini) or offline deterministic expert heuristics, presenting clear root causes, recommended fixes, and 1-click clipboard export.

### Financial Year Date Standardization & Statement History Workflow Enhancements
- **Centralized Fiscal Year Calculation & Automatic Range Defaulting (`BusinessClock.java`) (Rule 4 & Rule 13)**:
  - Added `BusinessClock.startOfCurrentFinancialYear()` computing April 1st of the active Indian fiscal year.
  - Standardized date filters across **Bank Statement History** (`BankStatementController.java`), **Sales Returns** (`SalesReturnsController.java`), **Purchase Returns** (`PurchaseReturnsController.java`), **Sales Register** (`SalesListController.java`), and **Purchase Register** (`PurchaseListController.java`) to default from April 1st to as of today (`BusinessClock.today()`), both on initial load and upon filter reset.
- **Statement History Table Selection & Action Activation (`BankStatementController.java`) (Rule 8, Rule 9 & Rule 11)**:
  - Configured `loadStatementHistory()` to auto-select the first statement import batch upon loading, immediately activating **"Delete Statement"** and **"Open Statement"** buttons with full theme styling.
  - Added double-click row handler and right-click context menu (`Open Statement`, `Delete Statement`) with standardized icons.
- **Import Wizard Modal Confirmation Layering (`UniversalBankStatementImportDialog.java`) (Rule 12)**:
  - Eliminated the window layering trap where the success alert rendered behind the closing import wizard modal by unblocking the dialog stage via `close()` and scheduling `AppDialogService.success(...)` on the main workspace scene root via `Platform.runLater`.

### Universal Statement Ingestion Wizard Space Optimization & Screen Guide Reclaim
- **High-Efficiency Wizard Redesign & 75%+ Table Workspace (`UniversalBankStatementImportDialog.java`) (Rule 5, Rule 7 & Rule 12)**:
  - Consolidated the target bank account selection and template download/file ingestion controls into a single, compact configuration toolbar.
  - Eliminated the standalone 70px dashed dropzone box in favor of an integrated compact drop-strip, and added direct drag-and-drop capability across the entire `TableView` workspace.
  - Sized the preflight validation table to occupy over 75% of the dialog height, expanding visible rows from ~3 rows to 15–20+ transaction records.
- **Dynamic File Status Semantic Badges (`UniversalBankStatementImportDialog.java`, `ImportController.java`) (Rule 5, Rule 9 & Rule 11)**:
  - Upgraded file selection status labels from plain monochrome text into dynamic semantic theme badges:
    - Initial state: Warning badge (`status-warning`, `badge-pill`) with `alert-circle` icon (`No statement file selected`).
    - File selected: Vibrant success badge (`status-positive`, `badge-pill`) with `check` icon (`<filename> (<size> KB)`).
    - Parse exception: Negative badge (`status-negative`, `badge-pill`) with `alert-triangle` icon.
- **Bank Statement Table Space Reclaim (`BankStatement.fxml`, `BankStatementController.java`, `ScreenGuidanceRegistry.java`) (Rule 7, Rule 9 & Rule 12)**:
  - Relocated the static bottom `"How Matching Works"` panel from the main `BankStatement.fxml` layout into the rich modal Screen Guide registry (`BANK_STATEMENT`).
  - Gained ~45px of vertical screen height for the main transaction table, allowing more bank statement transactions to be visible simultaneously without scrolling.

### Universal Table Pagination Rollout Across Master Registers
- **Customer & Supplier Master Live Pagination (`PartyMasterController.java`, `Customer.fxml`, `Suppliers.fxml`) (Rule 4, Rule 7 & Rule 10)**:
  - Added full pagination controls (`Rows [25, 50, 100, 200]`, `[< Previous]`, `Page X of Y`, `[Next >]`, and `Showing X to Y of Z records`) to both Customer Directory and Suppliers Directory.
  - Slices cached/filtered party records in memory with zero network delay on page traversal and dynamic page calculation.
- **Item Master Live Pagination (`ItemMasterController.java`, `ItemMaster.fxml`) (Rule 4, Rule 7 & Rule 10)**:
  - Equipped Item Master with standardized pagination toolbar (`Rows` selector, page counter, prev/next buttons), providing clean chunking for extensive parts catalogs.
- **Bank & Expense Dynamic Page Sizing (`BankExpenseController.java`, `BankExpense.fxml`) (Rule 7 & Rule 10)**:
  - Added `Rows` page-size dropdown selector (`10, 25, 50, 100`) to Bank Entry and Expense registers, dynamically binding to server-side paginated queries.

### Chronological System Diagnostics Ledger & Interactive KPI Triage Engine
- **Timezone-Aware Instant Sorting Engine (`SystemDiagnosticsDialog.java`) (Rule 4, Rule 11 & Rule 12)**:
  - Fixed the timestamp inversion bug where UTC desktop log timestamps (`...Z`) sorted behind local offset server logs (`...+05:30`) due to lexicographical string comparison.
  - Implemented resilient `parseInstant(raw)` helper parsing UTC ISO-8601, offset timestamps, and space-separated local timestamps into epoch milliseconds, guaranteeing that the newest diagnostic events and errors always appear as **Row #1 at the top of Page 1**.
  - Upgraded display formatting so all timestamps render consistently in clean, localized `dd MMM yyyy hh:mm:ss a` format.
- **Authoritative Live Log Path Resolution (`SystemDiagnosticsDialog.java`, `DesktopLog.java`) (Rule 4 & Rule 17)**:
  - Aligned desktop log file discovery to check `DesktopLog.path()` directly from the running JVM, ensuring live desktop logs from `D:\DSE Production\Logs\Desktop\desktop.log` are inspected with zero risk of reading stale cache logs.
- **Interactive 1-Click Diagnostic KPI Filtering (`SystemDiagnosticsDialog.java`) (Rule 5, Rule 6, Rule 8 & Rule 12)**:
  - Transformed the System Diagnostics KPI cards into interactive quick-filters:
    - Clicking **`Critical & Errors`** (`kpi-red`) filters immediately to `ERROR Only`.
    - Clicking **`System Warnings`** (`kpi-orange`) filters immediately to `WARN Only`.
    - Clicking **`Desktop Client`** (`kpi-teal`) isolates `DESKTOP` logs.
    - Clicking **`Server Platform`** (`kpi-purple`) isolates `SERVER` logs.
    - Clicking **`Total Events`** resets filters to `All Levels` and `All Sources`.

### Resilient Partial Return Engine, Shorthand Type Normalization & Context-Aware Reasons
- **Shorthand Type Normalization & Defensive Endpoint Protection (`ReturnService.java`) (Rule 4 & Rule 17)**:
  - Enhanced `ReturnService.normalizeType()` so Spring Boot gracefully accepts both shorthand (`"PURCHASE"`, `"SALE"`, `"SALES"`) and canonical (`"PURCHASE RETURN"`, `"SALES RETURN"`) type tokens without throwing `IllegalArgumentException`.
  - Relaxed the sequential return lock in `requireNoOpenReturn` so operators can create successive partial returns for remaining invoice stock without being blocked by open refund settlement balances, while maintaining strict protection against concurrent unapproved returns.
- **Dual-Tab Return Fetch Query Alignment (`DebitNoteRegisterController.java`, `CreditNoteRegisterController.java`) (Rule 4, Rule 8 & Rule 10)**:
  - Aligned `DebitNoteRegisterController` and `CreditNoteRegisterController` to query `"PURCHASE RETURN"` and `"SALES RETURN"` explicitly, eliminating background fetch exceptions and preventing autonomous `DiagnosticAutoScanner` error popups.
- **Type-Aware Return Reasons & Zero Cross-Leakage (`ReturnEditorService.java`) (Rule 4, Rule 11 & Rule 12)**:
  - Refactored `ReturnEditorService` to pass transaction `Type` into the table and reason editors.
  - Purchase returns now load supplier-specific reasons (`"Defective Material"`, `"Goods returned to supplier"`, `"Transit Damage"`, etc.), completely eliminating the defect where purchase bills defaulted to `"Sales Return"`.
- **Reason Code Humanization & Filter Alignment in Note Registers (`DebitNoteRegisterController.java`, `CreditNoteRegisterController.java`) (Rule 5, Rule 7 & Rule 11)**:
  - Added `formatReason()` in both Note registers so database codes (`PURCHASE_RETURN`, `SALES_RETURN`) display as clean, professional text (`Purchase Return`, `Sales Return`).
  - Normalized filter comparison in `applyFilters()` so selecting `"Purchase Return"` or `"Sales Return"` in the reason dropdown matches and displays auto-generated notes seamlessly.

### Return Approvals Action Modernization & 1-Click Settlement Integration
- **Context-Aware Return Action Lifecycle (`DebitNoteRegisterController.java`, `CreditNoteRegisterController.java`) (Rule 5, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - Eliminated the redundant and unpopulated `Create Debit Note` / `Create Credit Note` action dialog from Tab 2 (`Return Approvals`), recognizing that financial notes are already generated and posted to GL upon Admin return approval.
  - Equipped Tab 2 action menus with dynamic, status-sensitive workflows:
    - **Pending Approval (`PENDING APPROVAL`)**: Surfaces `Approve Return`, `Reject Return` (with cancellation reason prompt), and `Inspect Details`.
    - **Approved & Unsettled (`APPROVED` & `PENDING` / `PARTIAL` Refund)**: Surfaces `Record Refund Payment` (navigating to the dedicated `ReturnRefund.fxml` workspace with auto-selected return context), `Quick Apply (Offset Bills / Invoices)` (1-click automated allocation to outstanding open documents in FIFO order), `View Linked Note` (switching to Tab 1 with automatic invoice filtering), and `Inspect Details`.
    - **Fully Settled (`REFUNDED`)**: Surfaces `View Linked Note` and `Inspect Details`, cleanly disabling payment/offset triggers.
- **Universal 1-Click Quick Apply Settlement Engine (`ReturnApiClient.java`, `ReturnService.java`, `PurchaseReturnsController.java`, `SalesReturnsController.java`) (Rule 4, Rule 8 & Rule 17)**:
  - Exposed `/api/returns/{no}/quick-apply` in `ReturnApiClient`, allowing operators to automatically offset return credit balances against outstanding purchase bills or sales invoices in 1 click without manual journal entries.
  - Rolled out `Quick Apply (Offset Bills)` and `Quick Apply (Offset Invoices)` to the action menus of both `PurchaseReturnsController` and `SalesReturnsController`.

### Closed-Loop Bidirectional Document Linkages (Purchases <===> Returns <===> Debit Notes)
- **Comprehensive Document Linkages Tab Architecture (`InvoicePaymentDetailsDialog.java`, `PurchaseDocumentInspectionDialog.java`, `SalesDocumentInspectionDialog.java`) (Rule 4, Rule 5, Rule 7, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - Transformed Tab 3 (*Linked Records*) in both Purchase and Sales inspection modals into an enterprise two-tab linkage suite:
    - **Sub-Tab 1 (`Returns & Financial Notes`)**: Asynchronously queries and displays all linked Purchase Returns and Debit Notes (or Sales Returns and Credit Notes) matching that invoice, featuring Document Type, Document No (hyperlink), Date, Party, Reason, Amount, Document Status, Refund Status, and an **`[ Open ]`** action button that launches the rich inspection modal directly.
    - **Sub-Tab 2 (`Bank & Statement Reconciliations`)**: Preserves all existing bank statement allocations, PRF payment references, bank entries, and expense vouchers with 1-click ledger drill-down.
  - In Tab 2 (*Payments & Allocations*), payment rows settled via debit or credit notes now display a prominent semantic pill (`[ Debit Note Offset ]` / `[ Credit Note Offset ]`) with a return icon.
- **Header Hero Clickable Original Document Badge (`ReturnDocumentInspectionDialog.java`) (Rule 5, Rule 8, Rule 9 & Rule 12)**:
  - Elevated the original bill reference into a prominent, clickable hyperlink badge (`[ Purchase: PUR/... ]` / `[ Sale: ... ]`) directly inside the top Header Hero of the Return inspection modal.
  - Clicking this badge closes the return popup and navigates directly to that purchase bill or sales invoice in the register.
- **Return Approvals Action Expansion & Direct Inspection Wiring (`DebitNoteRegisterController.java`, `CreditNoteRegisterController.java`) (Rule 5, Rule 8 & Rule 9)**:
  - Replaced the outdated plain-text alert in `Inspect Details` with `ReturnDocumentInspectionDialog.show()`, granting operators access to the complete 3D modal with itemized lines, refund ledger, and original document cards.
  - Added **`View Original Purchase`** / **`View Original Sale`** to the row actions in Tab 2 (*Return Approvals*) for 1-click return-to-invoice navigation.
  - Added **`View Payments & Refunds`** to inspect existing refund dispatches and payment receipts.

# What's New in DSE ERP v11.0.55

### Dual-Tab Return Approvals & Registers, Paid Transaction Document Attachments & Deep Navigation
- **Dual-Tab Return & Note Architecture (`DebitNoteRegister.fxml`, `DebitNoteRegisterController`, `CreditNoteRegister.fxml`, `CreditNoteRegisterController`) (Rule 4, Rule 5, Rule 7, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - Upgraded both Note registers into a high-efficiency Dual-Tab workspace:
    - **Tab 1: Issued Notes & Vouchers** (`Issued Debit Notes` / `Issued Credit Notes`): Complete note listings, reasons, stock impact, ITC/GST reversal cards, and filters.
    - **Tab 2: Return Approvals** (`Return Approvals`): Surfaces pending and processed physical goods returns directly from `ReturnApiClient.list()` with a live pending badge count (e.g. `Return Approvals (1)`).
  - Itemized return records display Return No, Date, Purchase/Sales Invoice No, Supplier/Customer, Total Amount, Refund Amount, Return Status, Refund Status, and standard contextual `Actions` (`Approve Return`, `Reject Return` with reason dialog, `Inspect Details`, and `Create Debit/Credit Note`).
  - Directly bound to `ReturnWorkflowService.approve()` and `ReturnWorkflowService.reject()`, ensuring seamless stock re-entry and supplier/customer ledger synchronization.
- **Paid Transaction Attachment Management & Row Action Attachment Engine (`PurchaseDocumentInspectionDialog`, `SalesDocumentInspectionDialog`, `PurchaseListController`, `SalesListController`) (Rule 4, Rule 5, Rule 8, Rule 9 & Rule 17)**:
  - Solved the operational challenge where financially locked `PAID` transactions disabled the editor `Save` button, leaving operators unable to attach late vendor bills or receipts.
  - Added dedicated **`[ Upload Document ]`** button to the top toolbar of the `Attachments` tab in both Purchase and Sales inspection modals, saving attachments directly to `supportApi.addDocumentAttachment()` without needing to edit or re-save the invoice.
  - Added **`Attach Document...`** directly into the table row `Actions` menu on both `Purchase Register` and `Sales Register`.
  - Added direct deep-linking on the `Return Status` table column and row menu (`View Returns & Approvals`): 1-click navigation directly to Tab 2 (`Return Approvals`) of the corresponding Note Register with the invoice searched and highlighted.

### Agreement-Based Dynamic Licensing, Super Admin Custom Entitlements & Two-Tier Authority Engine
- **Super Admin Custom Agreement Feature Matrix (`ClientRegistryController`, `ClientRegistry.fxml`) (Rule 4, Rule 5, Rule 8, Rule 9 & Rule 17)**:
  - Upgraded Client Registration and Renewal in Super Admin Client Registry with an interactive dynamic Feature Entitlement Matrix.
  - Allows Super Admin to choose a starting plan template (`TRIAL`, `SILVER`, `GOLD`, `PLATINUM`, `CUSTOM`), customize user seats quota and validity duration, and independently toggle individual capabilities (`CORE_FINANCE`, `PRINT_EXPORT`, `DATA_IMPORTER`, `EWAY_BILL`, `CLOUD_BACKUP`, `WHATSAPP_ROUTING`, `BANK_RECON`, `TALLY_SYNC`, `MULTI_BRANCH`, `OFFLINE_SYNC`).
- **Cryptographic Ed25519 Custom Feature Array Tokenization (`ClientRegistryService`, `LicenseVerifierService`, `LicensePayload`) (Rule 4, Rule 10 & Rule 17)**:
  - Embedded contract-negotiated feature tags into cryptographic `LicensePayload`, signed with Ed25519 private keys.
  - Exposes `features` in `LicenseStatus` and validates feature authorization before allowing module execution.
- **Two-Tier Access Enforcement & Permission Matrix Protection (`PermissionService`, `PermissionMatrixController`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Re-architected `PermissionService.allowed(permissionKey)` to enforce the Two-Key rule: Company Subscription Entitlement ∩ User Role RBAC.
  - In `PermissionMatrixController`, unsubscribed modules are locked and badged (`[🔒 Not Subscribed in Agreement]`), preventing local company admins from assigning unpurchased features to employees.
- **Content-Adaptive Agreement Upgrade Shield Dialog (`AgreementUpgradeShieldDialog`) (Rule 5, Rule 11 & Rule 12)**:
  - Non-intrusive modal shield providing clear feature explanation and direct 1-click WhatsApp upgrade request targeting Jasvi Support (`+91 95375 44008`).
- **Full-Width iOS Toggle Permission Matrix & Hierarchical Role Governance (`PermissionMatrix.fxml`, `PermissionMatrixController`, `AdminService`, `PermissionAuthorityService`, `PermissionService`, `DashboardController`, `light-theme.css`, `dark-theme.css`) (Rule 4, Rule 5, Rule 7, Rule 11 & Rule 12)**:
  - Removed the redundant right-side `Effective Access Preview` panel and `SplitPane`, expanding the Permission Matrix table to 100% full viewport width and relocating `Back to Roles`, `Reset Changes`, and `Save Permissions` into the top header bar.
  - Replaced all cell checkboxes, column header batch toggles, and filter checkboxes with iPhone/iOS-style sliding toggle switches (`.ios-toggle-switch` — Emerald Green ON, Slate OFF, Muted Locked when not in plan) across both Light and Dark themes.
  - Enforced strict 3-tier role governance: `SUPER_ADMIN` has 100% unrestricted access and governs only `Company Administrator (ADMIN)`; `ADMIN` obeys the ceiling granted by `SUPER_ADMIN`, has zero visibility into `SUPER_ADMIN` screens (`ClientRegistry.fxml`), and governs operational staff roles (`MANAGER`, `SALES`, `PURCHASE`, etc.).
  - Closed all 4 screen navigation coverage gaps (`ClientsDirectory.fxml`, `ClientTemplate.fxml`, `RoleManagement.fxml`, `PermissionMatrix.fxml`, `RegistrationApprovals.fxml`, `EmailSettings.fxml`, `GlobalAudit.fxml`) while keeping `Profile.fxml` (`My Profile`) and personal notifications universally accessible by default to all signed-in users.
  - Upgraded plan feature resolution across `ClientRegistryController`, `PermissionService`, `ClientRegistryService`, and `LicenseVerifierService` to query user-defined plans dynamically from `licensing_plan` in PostgreSQL.

- **Autonomous Deep Defect Remediation & Screen Navigation Hardening (`SalesDocumentInspectionDialog`, `DashboardController`, `app.js`) (Rule 4, Rule 5, Rule 10 & Rule 12)**:
  - Corrected broken sales editor navigation in `SalesDocumentInspectionDialog.java`: aligned target FXML from non-existent `/fxml/pages/Sales.fxml` to authentic `/fxml/pages/Sale.fxml`, eliminating `IllegalStateException` crashes on invoice inspection.
  - Eliminated stale prewarm reference in `DashboardController.java`: replaced non-existent `/fxml/pages/DeliveryChallan.fxml` with high-frequency `/fxml/pages/CreditNoteRegister.fxml`.
  - Optimized Web Admin boot performance in `Jasvi-Admin/js/app.js`: removed speculative 404 request to `/api/settings/company` by directly fetching `/api/support/settings?prefix=company.`.

- **Side Panel Streamlining, Distinct Semantic Category Styling & Zero-Scroll Payment QR Architecture (`Dashboard.fxml`, `DashboardController`, `PaymentSettingsPanel.fxml`, `IconFactory`, `UiSemanticRegistry`, `light-theme.css`, `dark-theme.css`) (Rule 4, Rule 5, Rule 7, Rule 8, Rule 9 & Rule 12)**:
  - Removed the redundant 11-button collapsible sub-menu under `Settings` on the side panel, eliminating vertical sidebar clutter and making Settings a clean, direct single-click navigation.
  - Modernized the Settings category navigation strip with distinct, vibrant semantic colors across all 12 tabs: Company & Profile (Blue), Payment & Bank (Cyan), Invoice & Delivery (Orange), Email Configuration (Sky), WhatsApp & WAHA (Emerald Green), Notifications (Amber), Security & Session (Coral), Workspace & Storage (Teal), Keyboard Shortcuts (Purple), Application Updates (Indigo), Module Activation (Pink), and 3D Showcase (Mint), with 100% Light/Dark theme symmetry and zero controller color leaks.
  - Re-architected `UPI Payment QR Code` in `PaymentSettingsPanel.fxml` into a fluid horizontal layout (135×135 QR box on left, status, wrapping actions, and guidance card on right) and integrated Bank Reconciliation round-off tolerance into Row 2 of the primary bank details grid, shrinking total panel height from ~620px to ~360px and completely eliminating unnecessary vertical scrolling.

- **Unified Sales/Purchase Return & Credit/Debit Note Architecture, Live Statutory Impact Cards & Operational Guidance (`Dashboard.fxml`, `DashboardController`, `CreditNoteRegister.fxml`, `CreditNoteRegisterController`, `DebitNoteRegister.fxml`, `DebitNoteRegisterController`, `ScreenGuidanceRegistry`) (Rule 4, Rule 5, Rule 7, Rule 8, Rule 9, Rule 11 & Rule 12)**:
  - Eliminated navigation redundancy and operational double entry by consolidating separate Return and Note menus into single, unified enterprise registers: **`Sales Return / Credit Note`** and **`Purchase Return / Debit Note`**.
  - Enhanced Note creation dialogs with a clear operational category selector: **`Physical Goods Return (Restock items into Inventory)`** vs. **`Price / Rate / Discount Adjustment (Financial Only — No Stock Movement)`**.
  - Added dedicated semantic **`Stock Impact`** column and badges (📦 `Restocked` / `Deducted` vs. 🚫 `Financial Only`), maintaining 100% General Ledger journal automation, GST tax reversals, and 1-click invoice offset capabilities.
  - **Live Dynamic Reason Guidance Callout Box (`lblReasonHelp`)**: Displays instant statutory and warehouse explanations whenever an operator selects a reason (e.g. damaged goods vs. rate difference vs. post-sale discount vs. clerical correction).
  - **Live Statutory & Ledger Impact Summary Card (`impactCard`)**: Calculates and previews real-time stock movement, customer/supplier ledger balance adjustments, and exact statutory GST reversals (GSTR-1 Table 9B Output Tax reversal for Credit Notes; GSTR-3B Table 4B(2) Input Tax Credit reversal for Debit Notes).
  - **Pre-Dispatch Error-Prevention Confirmation Modal**: Prompts the user with a comprehensive itemized summary of Party, Amounts, Stock Movement, and GST Reversal before creating any note, ensuring zero operator errors.
  - **Comprehensive Screen Guidance Integration**: Registered `"CREDIT_NOTE"` and `"DEBIT_NOTE"` operational blueprints in `ScreenGuidanceRegistry` and surfaced them via dedicated `[ How It Works ]` header buttons in both registers.

- **Super Admin Dynamic Subscription Plans with iOS Module Toggles, Unconditional Super Admin Access & Rule 22 Screen Registration Safeguard (`PermissionCatalog`, `PermissionService`, `AdminService`, `ClientRegistryController`, `ClientRegistryService`, `LicenseVerifierService`, `DashboardController`, `PermissionArchitectureTest`) (Rule 4, Rule 5, Rule 8, Rule 9, Rule 10, Rule 12 & Rule 17)**:
  - Replaced the free-text `Features` field and legacy checkboxes in Add/Edit Plan and Register/Edit Client with categorized iPhone/iOS ON/OFF module toggles and a master `Turn All Modules ON / OFF` switch, driven entirely by `PermissionCatalog.subscriptionModules()` with zero hardcoded module lists.
  - `SUPER_ADMIN` is now never blocked by client subscription tiers (fixes `Bill to Tally`, `Data Import`, `Communication` and `Document Studio` access denials for the platform creator).
  - `AdminService.ensurePermissions()` automatically seeds every catalog module into the Permission Matrix and grants it to `SUPER_ADMIN`; the new `PermissionArchitectureTest` contract fails the build if any protected screen is missing from the catalog.
- **Zero-Scroll, Zero-Overlap Plan & Client Access Dialogs (`ClientRegistryController`, `PopupTableWorkspace`, `WindowUtilsFx`, `UiDesignSystem`, `app-dialog.css`, `light-theme.css`, `dark-theme.css`) (Rule 5, Rule 10 & Rule 12)**:
  - Removed the inner scroll area and laid all modules out in a 4-column compact pill grid inside a wider content-adaptive dialog, so every module is visible at once.
  - Fixed iOS toggle switches overflowing card edges by excluding `CheckBox`/`RadioButton` from the global icon-button sizing rule.
- **Standard Actions Menu for Subscription Plans (`ClientRegistryController`, `ClientRegistryApiClient`, server `ClientRegistryController`, `ClientRegistryService`) (Rule 8, Rule 9 & Rule 17)**:
  - Replaced the single `Edit Plan` button with the standard `Actions` menu: View, Edit, Duplicate / Clone, Add New Plan, Activate / Deactivate and Delete Plan.
  - Added `DELETE /api/license/registry/plans/{id}` (Super Admin only), which refuses deletion while active clients are assigned to the plan.

# What's New in DSE ERP v11.0.54

### Ambient Activity Spinner Debounce, Real-Time Bulk Loader Progress, Large-Dataset Pagination & Review Toolbar Modernization
- **Live Workstation Connectivity & Cloud Sync Status Badge (`DashboardController`, `Dashboard.fxml`, `OfflineSyncWorker`, `SyncApiClient`, `light-theme.css`, `dark-theme.css`) (Rule 4, Rule 5, Rule 11 & Rule 12)**:
  - Installed a live network reachability and cloud synchronization status card (`shellSyncStatusCard`) in the top navigation bar header right beside the live business clock.
  - Features real-time semantic states: 🟢 **`Cloud Synced`** (online with cloud server), 🔴 **`Offline Mode`** (disconnected or unreachable), 🔄 **`Synchronizing…`** (active outbox push), and ⚪ **`Awaiting Sign-in`** (pre-login state).
  - Displays a dynamic amber queue pill badge (`lblSyncPendingPill`) whenever offline transactions are queued in the outbox awaiting connection restoration.
  - Interactive click-to-refresh: Clicking the sync badge instantly triggers an asynchronous network reachability probe and sync outbox flush via `NetworkConnectivityService.checkNowAsync()` and `OfflineSyncWorker.triggerSyncNow()`.
  - Added pre-login session guard in `OfflineSyncWorker.runSyncCycle()`: skips unauthenticated batch push attempts when no user is signed in, eliminating spurious HTTP 401 `AUTH_TOKEN_MISSING` warning events.
  - Full Light and Dark theme styling parity with semantic status indicator colors and zero controller color leaks.
- **Plan Paid Details Pop-Up Modal & Full-Height Catalog Expansion (`ClientRegistryController`, `ClientRegistry.fxml`, `IconFactory`) (Rule 5, Rule 11 & Rule 12)**:
  - Relocated embedded Cloud Commercial & UPI Billing Configuration from Tab 3 into a spacious, resizable 880px pop-up modal dialog launched via the dedicated 'Plan Paid Details' button just before '+ Add New Plan'.
  - The Commercial Subscription Plans catalog table now expands 100% vertically without requiring any page scrolling on Tab 3.
  - The modal provides generous 580px+ width and multi-row height for automated WhatsApp response and license issuance templates, ensuring dynamic placeholders (`{CompanyName}`, `{ContactPerson}`, `{MachineId}`, `{ValidUntil}`) and UPI details are completely legible with zero clipping.
- **Active Loader Breadcrumb & Dynamic Wizard Identity (`ImportController`, `Import.fxml`) (Rule 5, Rule 11 & Rule 12)**:
  - Installed a prominent, colorized active loader badge (`lblActiveLoaderBadge`) in the header next to the page title (e.g. `[🛒 Purchases Loader]`), guaranteeing users always know which loader is selected across Steps 2, 3, and 4.
  - Dynamically updated Step 1 subtitle in the wizard bar (*"Selected: Purchases"*) and step subtitles across mapping and review stages.
- **Top Review & Mapping Control Toolbars & 100% Vertical Table Expansion (`Import.fxml`, `ImportController`) (Rule 5 & Rule 12)**:
  - Reclaimed 140px+ of vertical space for Step 3 (`stepMap`) and Step 4 (`stepReview`) by relocating action buttons (`Auto Map`, `Reset Mapping`, `Back`, `Continue`, `Existing records`, `[x] Validate only`, `Run Pre-Validation`, `Import Records`) into modern top toolbars.
  - Tables now expand to the full vertical height of the viewport, eliminating cramped scrolling.
- **Large-Dataset Pagination, Real-Time Search & Status Filtering (`ImportController`, `ImportPreviewService`) (Rule 4, Rule 7 & Rule 12)**:
  - Lifted the hardcoded 50-row preview limit in `ImportPreviewService` to 10,000 records.
  - Added an instant text search bar (`txtSearchRecords`) filtering across Invoice Reference, Row #, and Error message in real time.
  - Added a status filter dropdown (`All Records`, `Failed Only`, `Passed Only`, `Skipped Only`) and a smooth pagination toolbar (`« ‹ Page X of Y › »` with configurable page sizes: 50, 100, 250, 500, All).
- **Colorized Semantic Validation Summary KPI Badges (`ImportController`, `Import.fxml`, `light-theme.css`, `dark-theme.css`) (Rule 6, Rule 11 & Rule 12)**:
  - Replaced plain monochrome text with vibrant theme KPI pills: `[ 5,149 Checked ]`, `[ 0 Passed ]`, `[ 0 Failed ]`, `[ 5,149 Skipped ]`.
- **Preflight Existing Records Protection & Interactive Dry-Run Testing (`ImportService`, `ImportController`) (Rule 4, Rule 10 & Rule 17)**:
  - Corrected preflight validation so existing posted documents in PostgreSQL are reported as `SKIPPED (Protected)` rather than fatal `FAILED` errors under skip policy, preventing false import blocking.
  - Dynamic button mode: Checking `Validate only (do not save)` immediately updates the button to `Test Validation (Dry Run)` and keeps it clickable on demand.
  - Added a dedicated `Run Pre-Validation` button on the top toolbar for one-click re-validation without navigating back.
- **Top-Bar Ambient Activity Spinner 1-Second Debounce & Dynamic Title (`DashboardController`, `UiTaskExecutor`, `Dashboard.fxml`) (Rule 4, Rule 5 & Rule 12)**:
  - Installed a smooth 800ms – 1.0s grace period / debounce timer on the dashboard top-bar ambient activity card (`shellActivityCard`) located between the live business clock and global search bar.
  - Sub-second operations (< 1s) remain completely tranquil without visual flicker or distracting pop-ins, while long-running operations (> 1s) gracefully reveal the rotating indicator card.
  - Upgraded task feedback from a static "Working…" to dynamic, context-aware operational descriptions (*"Refreshing…", "Sending Email…", "Sending WhatsApp…", "Generating PDF…", "Importing Data…"*) driven by `UiTaskExecutor.activeDescriptionProperty()`.
- **Two-Phase Real-Time Progress Tracking for Enterprise Bulk Loading (`ImportService`, `BankStatementImportCoordinator`) (Rule 4, Rule 10 & Rule 17)**:
  - Re-architected data import execution across all ERP modules (Purchases, Sales, Items, Customers, Suppliers, Master Categories, Bank Statements) into an explicit two-phase progress model.
  - **Phase 1 (Workbook Pre-Validation)**: Real-time row-by-row scanning, reference normalization, and validation progress reporting.
  - **Phase 2 (Live Database Ledger Booking)**: Solved the frozen progress bar defect where saving thousands of records occurred in silence after sheet parsing. Every single document saved to PostgreSQL now dispatches live transactional progress (*"Booking Purchase 1,240 of 5,100 (Invoice: PUR-2026-0812) • 24%"*).
  - Enhanced `BankStatementImportCoordinator` to stream multi-stage progress (*"Parsing Statement"*, *"Shipping Batch to Server"*, *"Reconciling Transactions"*) during CSV statement ingestion.
- **Dedicated Modal Import Guard Shield & Global Navigation Lockout (`ImportController`, `Import.fxml`, `light-theme.css`, `dark-theme.css`) (Rule 5 & Rule 12)**:
  - Introduced a full-pane glassmorphism modal shield (`importShieldOverlay`) over the data import workspace that consumes all mouse and keyboard events during active transactional imports.
  - Features the centralized 3D dual-ring glowing gyroscope spinner (`LoadingOverlayHelper.createGyroscope`), live record counter, percentage tracker, and guidance notice (*"Navigation is temporarily locked. Please do not close or leave this screen until data import completes safely"*).
  - Enforced strict navigation locking via `UnsavedChangesManager`, preventing accidental Back-button clicks, tab switching, or state corruption while database commits are in-flight.
- **Enterprise Multi-Department WhatsApp Routing & Real-Time QR Scanner Pairing (`SecuritySettingsPanel.fxml`, `SettingsController`, `BusinessWhatsappService`, `BusinessWhatsappController`, `WahaApiClient`) (Rule 4, Rule 5, Rule 11 & Rule 17)**:
  - Added Department Channel Routing matrix ComboBoxes in System Settings (`SecuritySettingsPanel.fxml`) allowing independent or shared WhatsApp channel assignments across Sales, Purchases, Quotations, and General communications.
  - Resolved secondary WhatsApp pairing freeze on workstation scanners: distinguished WAHA `ENGINE_STARTING` from `AUTHENTICATING` states and added active session startup (`POST /api/sessions/{session}/start`).
  - Added dynamic document type routing in voucher dispatch flows (`SalesListController`, `PurchaseListController`, `QuotationController`), displaying real-time "Sending via: <channel>" indicator labels.
- **Option B Universal Modal Immunity & Zero Window Occlusion Guarantee (Rule 4, Rule 5, Rule 10 & Rule 12)**:
  - Eliminated the native Win32 Desktop Window Manager Z-order inversion bug where closing child modal dialogs caused success popups to hide behind the main window, locking the workstation until `[Esc]` was pressed.
  - Re-architected `PartyDialogController` and `LookupDialogController` to close cleanly and return saved records to parent callers (`PartyMasterController`, `SalesController`, `PurchaseController`, `Customer360Controller`, `Supplier360Controller`, `MasterDataController`).
  - Parent callers now dispatch top-level, non-occluded success toasts via `Platform.runLater(() -> AppDialogService.success(...))` across all 7 screens with 100% theme contrast and zero window occlusion.
- **Customer 360° & Supplier 360° Optional Symbol Modernization (`Customer360Controller`, `Supplier360Controller`) (Rule 4 & Rule 10)**:
  - Resolved `Optional<Party>` javac lookup symbol definitions in both 360° controller compilation targets for seamless workstation IDE and CI builds.
- **Offline PostgreSQL Outbox Synchronization Engine & Protocol (`OfflineSyncWorker`, `SyncApiClient`, `SyncService`, `SyncController`) (Rule 4, Rule 10 & Rule 17)**:
  - Established offline transactional sync architecture with dedicated Flyway migration `V11_0_50_1__offline_postgresql_sync_schema.sql`, audit entities, and outbox batch pipelines.

# What's New in DSE ERP v11.0.53

### Universal 3D Loading Overlay, Post-Payment Attachment Retention & Context Menu Modernization
- **Universal 3D Animated Loading Overlay Across All Communication & Operations (`LoadingOverlayHelper`, `UiTaskExecutor`, `CommunicationCenterController`, `SalesListController`, `PurchaseListController`, `QuotationController`) (Rule 4, Rule 5 & Rule 12)**:
  - Integrated the 3D dual-ring glowing gyro/orbital spinner (`LoadingOverlayHelper`) into `UiTaskExecutor` via `submitActionWithOverlay` and `submitLatestWithOverlay`, providing immediate visual feedback during background tasks.
  - Attached real-time loading feedback to all Email and WhatsApp transmission pipelines across the application (*"Preparing WhatsApp transmission…"*, *"Preparing email draft…"*, *"Generating tax invoice PDF…"*) so users are never left wondering if an operation is running in the background.
  - Bound the 3D loading overlay to sales and purchase register pagination and filtering, replacing static text placeholders with fluid, animated glassmorphism progress cards.
- **Paid & Settled Invoice Attachment Decoupling & Immediate Persistence (`SalesController`, `PurchaseController`, `SalesDocumentInspectionDialog`) (Rule 4, Rule 10 & Rule 17)**:
  - Decoupled document attachment persistence from the primary financial voucher editing pipeline (`saveSale()` / `savePurchase()`). Previously, when an invoice was paid or financially locked, saving was disabled, leaving newly selected attachments unpersisted in memory only and lost upon navigation.
  - In `SalesController`, attaching or removing files on an already-persisted sale immediately dispatches an upload or deletion via `supportApi.uploadDocumentAttachment` / `deletePrimaryDocumentAttachment` with the 3D loading overlay, saving attachments directly to PostgreSQL and cloud file storage without requiring financial voucher re-submission.
  - In `PurchaseController`, enabled multi-attachment management for paid/locked purchase orders with immediate background uploading via `supportApi.addDocumentAttachment` / `deleteDocumentAttachment`.
  - In `SalesDocumentInspectionDialog`, introduced a direct **"Upload Document"** toolbar action in the Attachments tab so accounts and warehouse staff can attach signed LR copies, delivery challans, and payment receipts directly while viewing an invoice.
- **Action Context Menu Hover Styling & Pill Modernization (`light-theme.css`, `dark-theme.css`) (Rule 5 & Rule 8)**:
  - Restyled `.context-menu .menu-item:focused` and `.menu-item:hover` with subtle 8% background tint, 6px rounded pill corners, and `1px 4px` insets.
  - Eliminated the solid highlight rectangle that was obscuring text and icons, maintaining 100% semantic color contrast across orange, purple, green, and red action items in both Light and Dark themes.

### Notification Center Dialog, Full-Width Shortcuts Redesign, Universal Tooltip Parity & Colorful Action Surfaces
- **Interactive Popup Notification Center, Header Deduplication & Dual-Theme Contrast Modernization (`NotificationCenterDialog`, `NotificationCenterController`, `NotificationCenter.fxml`, `light-theme.css`, `dark-theme.css`) (Rule 5, Rule 6, Rule 9, Rule 11 & Rule 12)**:
  - Transitioned the Notification Center from an embedded full-page FXML view to a responsive, content-adaptive modal dialog (`NotificationCenterDialog.java`). Replicates the high-performance Sales Register popup inspection architecture with dynamic 88% screen bounds, non-blocking window dragging, filter segmented pills (`All`, `Unread`, `High Priority`), mark-as-read toggles, and instant deep-linking into document vouchers with automatic dialog closing.
  - **Header Deduplication & Redundant Close Elimination**: Eliminated the duplicate "Notification Center" header row and circular bell icon from `NotificationCenter.fxml`, allowing the canonical `DocumentInspectionScaffold` header to anchor the dialog. Streamlined top actions into a single clean toolbar (*Mark All Read*, *Refresh*, *Clear History*) and removed redundant top and bottom Close buttons.
  - **KPI Summary Card Modernization & Duplicate Value Icon De-Conflict (Rule 6)**: Suppressed duplicate mini-icons (`≡ 4`, `[bell] 3`, `[bell] 0`) from appearing inside KPI value numbers by attaching `erp-kpi-value` and explicit `erp.value.icon.skip` flags. Standardized icons (replacing the misleading `@` email symbol on Unread with a notification bell, and inbox icon on All). Styled labels, icons, and values in theme semantic Blue, Purple, and Amber.
  - **High-Contrast Dual-Theme Parity (Rule 5 & Rule 11)**: Eliminated washed-out text in Light Mode by replacing dark-mode pastel text with crisp, high-contrast colors (`#1d4ed8` on `#dbeafe` for `NEW` badges, `#6b21a8` on `#f3e8ff` for category count pills, `#475569` for metadata), boosting contrast ratio from 1.6:1 to > 7:1. Polished dark mode category counts (`#e9d5ff` on `rgba(147, 51, 234, 0.24)`) and list cell separation.
  - **Smart System Diagnostic Action Routing**: Added `isDiagnosticAlert` detection so that selecting a System Diagnostic Alert automatically transforms "Open Record" into an active **"Inspect Diagnostics"** button that directly launches `SystemDiagnosticsDialog.show(...)`, while cleanly disabling and flagging "No Linked Record" on unreferenced alerts.
- **Shortcuts Screen Full-Width Redesign & Cursor Performance Overhaul (`SettingsController`, `ShortcutsSettingsPanel.fxml`, `light-theme.css`, `dark-theme.css`) (Rule 5, Rule 7 & Rule 11)**:
  - **Cramped Side Drawer Removal**: Completely eliminated the 410px side drawer in `ShortcutsSettingsPanel.fxml`, transitioning the layout into a spacious, full-width single-pane table view with dedicated columns for Action Name, Scope, Shortcut Keycap, iPhone-style Active Toggle, and Quick Reset.
  - **Cursor Tracking & Lag Elimination**: Decoupled item selection listeners from heavyweight conflict validation across all 34 shortcuts. Replaced the aggressive solid blue full-row selection rectangle with lightweight, theme-respecting row hover and subtle 4px left accent borders (`#2563eb` / `#3b82f6`), mirroring the smooth performance of the Sales Register.
  - **Status Filter Segmentation (`All`, `Active / ON`, `Disabled / OFF`)**: Added dedicated segmented status pills to the filter toolbar, enabling one-click filtering between active and disabled shortcuts alongside existing category groups.
  - **Intuitive Key Assignment Affordance (`+ Assign Key`)**: Styled unassigned shortcut slots with an interactive, dashed accent button `[ + Assign Key ]` (`.shortcut-key-unassigned-btn`) that launches the keystroke capture dialog directly on click (`promptKeyCapture`), consuming event clicks to prevent row selection interference.
- **Universal Tooltip Parity Across All 74+ Screens (`ThemeManager`, `light-theme.css`, `dark-theme.css`) (Rule 5)**:
  - Fixed the universal JavaFX popup owner resolution in `ThemeManager.installWindowHook`, ensuring all `Tooltip` and `PopupWindow` instances inspect `popup.getOwnerWindow()` to inherit the exact active theme stylesheet of their parent window.
  - Added centralized high-contrast styling (`.tooltip`, `.tooltip .label, .tooltip .text { -fx-text-fill: #f8fafc; }`, `-fx-max-width: 480px`, `-fx-wrap-text: true`), permanently eliminating the black-on-black (Light Mode) and white-on-white (Dark Mode) hover defect application-wide.
  - Enhanced `ThemeManager.toggle` to cascade theme changes across all open windows and dialog stages synchronously.
- **Vibrant Modern Button Styling & Theme De-Blending (`Dashboard.fxml`, `Login.fxml`, `light-theme.css`, `dark-theme.css`) (Rule 5 & Rule 8)**:
  - Upgraded Dashboard submenu buttons (`btnBankEntry`, `btnExpenseEntry`, `btnBankStatement`, `btnPurchaseRecon`, `btnReconSupplier`) with distinct, high-contrast 3D gradients (`approved-cyan-button`, `approved-orange-button`, `approved-sky-button`, `approved-teal-button`, `approved-indigo-button`), stopping them from blending into the background theme.
  - Overhauled Login secondary action buttons with colorful, tactile styles (`.btn-register-emerald`, `.btn-license-purple`, `.btn-email-sky`, `.btn-forgot-amber`) with 100% Light and Dark theme line symmetry verified by `audit-modern-ui-symmetry.py`.

# What's New in DSE ERP v11.0.52

### Universal Table Header Presentation, Dynamic Table Geometry & Content-Adaptive Dialog Modernization
- **Universal Table Header Presentation & Duplicate Text Elimination (`SalesController`, `PurchaseController`, `ProfessionalUiEnhancer`) (Rule 4, Rule 5, Rule 7 & Rule 11)**:
  - **Dynamic Tax Column Header Decoupling**: Resolved JavaFX header rendering collision where dynamic tax changes (`GST %` / `IGST %` and `GST Amount (₹)` / `IGST Amount (₹)`) invoked `column.setText(...)` on pre-decorated columns, causing JavaFX `TableColumnHeader` to paint both the graphic and text side-by-side (`% GST % GST %` and trailing `GST Amount (₹) G`). Replaced raw text assignments with clean `erp-header-label` property updates and canonical `IconFactory.tableHeader(label, "tax")` graphics while keeping `column.setText("")`.
  - **Universal Global Header Interceptor (`ProfessionalUiEnhancer.decorateColumns`)**: Installed a permanent, non-reentrant listener on `column.textProperty()` across all enhanced table columns application-wide. Automatically catches programmatic `column.setText(...)` calls, clears the native text, and updates the composite header graphic, providing an ecosystem-wide guarantee against duplicated or overflowing header text.
- **Dynamic Table Column Residual Distribution (`DynamicTableLayoutManager`) (Rule 7)**:
  - Upgraded `DynamicTableLayoutManager.closeResidual` to distribute negative width deficits proportionally across all scalable columns instead of dumping the entire remainder onto the rightmost amount column (`colTotal`), guaranteeing at least 82px minimum width and permanently eliminating column amount clipping across all screen resolutions.
- **Content-Adaptive Dialog Bounds & Button Anti-Clipping (`WindowUtilsFx`, `AppDialogRenderer`, `app-dialog.css`) (Rule 5 & Rule 12)**:
  - Overhauled `WindowUtilsFx.fitCompactDialogToOwnerScreen` to compute dynamic layout width from `DialogPane.prefWidth(-1)` (including all ButtonBar actions) clamped to usable screen bounds, removing arbitrary 620px cutoff caps.
  - Set `-fx-pref-width: -1; -fx-max-width: Infinity;` on `.app-dialog-shell` and disabled `ButtonBar.setButtonUniformSize(button, false)`, ensuring failure modals, action dialogs, and alert boxes render with zero button truncation across multi-monitor and high-DPI displays.
- **CSS Variable Lookup Resolution (`light-theme.css`, `dark-theme.css`) (Rule 5)**:
  - Corrected `*.sales-entry-actions-card *.button` to `-fx-min-width: use-pref-size;` in both Light and Dark stylesheets, resolving JavaFX CSS lookup warnings during startup.

# What's New in DSE ERP v11.0.51

### Universal Keyboard Workflow Navigation, High-Speed Login Flow & Searchable Dropdown Modernization
- **Universal Keyboard Workflow Navigation, High-Speed Login Flow & Searchable Dropdown Modernization (`LoginController`, `WorkflowFocusManager`, `SearchableComboBoxHelper`, `AppDialogRenderer`, `SalesController`, `PurchaseController`, `dark-theme.css`, `light-theme.css` & `app-dialog.css`) (Rule 4, Rule 5, Rule 7 & Rule 12)**:
  - **Universal Instant Popup Search Dropdowns Across All Screens & Popups (`SearchableComboBoxHelper` & `AppDialogRenderer`)**: Resolved the critical focus target flaw where editable comboboxes checked `comboBox.isFocused()` rather than the active text editor, which prevented the popup from dropping down upon typing. Restored instant automatic dropdown opening on the first keystroke across 199 comboboxes application-wide. Implemented dynamic `comboBox.itemsProperty()` synchronization so that asynchronously populated dropdowns (via Spring Boot REST services) re-bind their backing master list automatically upon `setItems()`. Integrated `SearchableComboBoxHelper.makeAllSearchable` natively into `AppDialogRenderer` during `DIALOG_SHOWING` and `DIALOG_SHOWN`, extending instant search to all programmatic modal popups (Credit Notes, Debit Notes, E-Way Bill, Bulk Move to Expense, Bulk Move to Bank Entry, Additional Charges, Universal Bank Statement Import, Barcode Studio, Audit Trail, and System Diagnostics).
  - **Login Role Tabbing & Debounce Elimination (`LoginController`, `WorkflowFocusManager` & `SearchableComboBoxHelper`)**: Resolved focus skipping of the role selector (`cmbRole`) during Tab traversal caused by asynchronous role initialization. Installed explicit login workflow chain (`txtUsername` -> `txtPassword` -> `cmbRole` -> `btnLogin` / `txtOtp`), excluded secondary recovery and styling controls from Tab, and guaranteed instant focus acquisition on screen display. Exempted `cmbRole` from editable searchable combobox transformations, permanently eliminating the 80ms keystroke debounce, partial text wiping, and login resets when typing initial letters (e.g. `'A'` for Admin) or arrowing through roles. Configured seamless single-stroke Enter submission on `cmbRole` and `txtPassword` (`erp.focus.advance.on.enter = false`), ensuring rapid mouse-free credential authentication.
  - **Dropdown Down-Arrow Selection Preservation & Instant Highlighting (`SearchableComboBoxHelper` & `WorkflowFocusManager`)**: Fixed customer and supplier searchable dropdowns across Sales and Purchase vouchers where pressing Down Arrow previously wiped the selected party or converted it to raw `Object.toString()`. Rebound item extraction to `DocumentLookupPolicy.partyDisplay` and `StringConverter`, halting debouncers when typed text matches an existing item.
  - **Universal Item Search Shell Glow & Arrow Key De-Conflict (`SalesController`, `PurchaseController`, `WorkflowFocusManager`, `dark-theme.css`, `light-theme.css` & `app-dialog.css`)**: Added active focus illumination (`.sales-entry-item-search-shell` and `.erp-item-search-shell` with teal/emerald glow) across Light and Dark themes, giving clear visual cues when item search is focused. Decoupled Down Arrow in `WorkflowFocusManager` from stealing navigation when search suggestions popups or multi-control voucher rows are active.
  - **Intelligent Tax Focus Preservation (`SalesController` & `PurchaseController`)**: Updated `suggestGstTypeFromGstin` in both Sales and Purchase vouchers so that auto-suggesting GST/IGST maintains active keyboard focus in the customer field rather than jumping focus across the screen.
  - **Streamlined In-App What's New Architecture (`ReleaseHighlights.java`)**: Pruned 850+ lines of 40 dead historical release blocks from `ReleaseHighlights.java`, streamlining the class to 45 lines. Bound `forVersion(version)` dynamically to the active running build (`BuildInfo.version()`) so the in-app What's New dialog reliably presents the current flagship feature set without showing stale text from legacy versions.

# What's New in DSE ERP v11.0.50

### Universal Modal Modernization Suite, Dynamic Dialog Geometry & Toast Elimination
- **Universal Modal Loading Overlay Engine & Async Task Protection (`LoadingOverlayHelper`, `UiTaskExecutor`, `DashboardController`, `dark-theme.css`, `light-theme.css` & `app-dialog.css`) (Rule 4, Rule 5, Rule 11 & Rule 12)**: Implemented a universal modal loading overlay engine providing instant background feedback and double-click/spam protection across all 79 FXML pages and modal dialogs. Features a non-blocking semi-transparent dimming backdrop (`.erp-loading-overlay`), elevated 3D frosted floating card (`.erp-loading-card`), spinning indeterminate circular loader (`.erp-loading-spinner`), and vibrant dynamic typography (`.erp-loading-text`) with 100% Light and Dark theme symmetry. Integrated natively into `UiTaskExecutor.submitLatestWithOverlay` and `UiTaskExecutor.submitActionWithOverlay` for seamless 1-line async integration with zero FXML bloat, plus central application shell control via `DashboardController.showGlobalLoading` and `hideGlobalLoading`.
- **Complete Ecosystem Dialog & Drawer Unification (`DocumentInspectionScaffold`, `ActivityTimelineDialog`, `SystemDiagnosticsDialog`, `UserDialog`, `LookupDialog`, `UserAccessController`, `MasterDataController`, `RegisterDetailDrawer`, `dark-theme.css`, `light-theme.css` & `app-dialog.css`) (Rule 4, Rule 5, Rule 7, Rule 11 & Rule 12)**: Unified all transactional and administrative dialogs to the flagship canonical `.dse-dialog-shell` standard.
  - **Audit Trail Content-Adaptive Viewport Sizing (`ActivityTimelineDialog` & `PopupTableWorkspace`)**: Upgraded `ActivityTimelineDialog.show` to `DocumentInspectionScaffold.createAdaptiveShell` and implemented `PopupTableWorkspace.applyAdaptiveInspectionSizing(dialog, owner, expectedRows)`. Replaced the rigid 88% screen height override (`targetH = bounds.getHeight() * 0.88`) that previously left a massive 80% empty black void on 1–7 row audit trails with a dynamic content-adaptive calculation (`260px base chrome + rowCount * 38px`, min 380px, max 840px / 84% screen bounds). Dynamically re-sizes when server audit records arrive and calls `stage.sizeToScene()`, providing a tailored, polished viewport with zero void across Sales, Purchase, Customer, and Supplier audit ledgers.
  - **System Diagnostics & Technical Incident Modal Modernization (`SystemDiagnosticsDialog`)**: Migrated the raw unstyled floating diagnostic event inspector to `DocumentInspectionScaffold.createAdaptiveShell(owner, "Diagnostic Incident — " + row.friendlyTitle(), "diagnostic-incident-modal", 8)`. Upgraded the popup with top 5px blue gradient accent bar, circular semantic diagnostics icon box, category kicker (`"Enterprise Log Ledger • Diagnostics"`), draggable window header, and standardized close button. Completely eliminated 12 hardcoded inline hex colors (`#0d1527`, `#cbd5e1`, `#38bdf8`, `#94a3b8`, `#f87171`, `#fbbf24`, etc.) and controller `setStyle` color leaks, rebinding all typography, incident reasons, recommended guidance, trace monospace logs, and AI Copilot diagnosis cards to dedicated CSS classes with 100% Light and Dark theme visual parity.
  - **User Profile & Security Privilege 3-Tier Wizard View Mode (`UserDialog`, `UserDialogController` & `UserAccessController`)**: Eliminated the legacy, flat `RegisterDetailDrawer` popup from `UserAccessController` by implementing `UserDialog.showView(ownerNode, userId)` with `setViewMode(true)`. Viewing a user account now opens the flagship 3-modular wizard layout: `1. Employee Identity & Organizational Placement`, `2. Role Hierarchy & Access Privileges`, and `3. Credentials & MFA Authentication Security`. Automatically sets form inputs to read-only, hides password creation inputs, switches the actions dock to a clean Close action, and locks in status pills. Wired table row double-click and the "View User" context action directly to `UserDialog.showView`, permanently resolving the clipped `Close` button defect.
  - **Master Lookup Value Wizard View Mode (`LookupDialog`, `LookupDialogController` & `MasterDataController`)**: Upgraded `MasterDataController` to route "View Master" and row double-click to `LookupDialog.showView(tblLookup, lookup)`, presenting master values and display orders inside the canonical 2-card wizard modal.
  - **Register Detail Drawer Generous Bounds & Button Anti-Clipping (`RegisterDetailDrawer`)**: Upgraded `RegisterDetailDrawer` default bounds to `prefSize(980, 640)` (min 860x540) with `USE_PREF_SIZE` action locks, ensuring action buttons never crowd out or truncate the dialog dismiss button.
- **Universal Interactive Input Focus Highlighting, Top-Shell Keystroke Decoupling & Double-Box Elimination (`DashboardController`, `WorkflowFocusManager`, `ThemeManager`, `ItemDialogController`, `light-theme.css`, `dark-theme.css` & `app-dialog.css`) (Rule 4, Rule 5, Rule 11 & Rule 12)**: Solved inconsistent input field highlighting across all 79 FXML screens and 97 dialog/popup workflows. Upgraded `WorkflowFocusManager.isFocusableInputField` to natively support `TextArea`, `PasswordField`, and `ChoiceBox`, and enhanced `collectInteractiveControls` with deep recursion across `TabPane`, `ScrollPane`, `TitledPane`, `Accordion`, and `SplitPane`. Decoupled top navbar shell search (`txtSearch` in `DashboardController`) from premature 180ms keystroke debouncing that previously wiped typed queries and forced unexpected page navigation mid-typing; bound search execution strictly to explicit user confirmation via ENTER key and ESCAPE clearing with blank query protection, guaranteeing all background tabs and active user entry remain completely undisturbed. Permanently eliminated the "box-inside-a-box" double nested focus glow on editable `ComboBox`, `DatePicker`, `Spinner`, and all search shell containers (`GlobalSearch`, `NotificationCenter`, `BankExpense`, `Reports`, `ClientRegistry`) by extending `WorkflowFocusManager.isInternalChildEditor` and enforcing transparent inner editor backgrounds, borders, and null dropshadows in `light-theme.css`, `dark-theme.css`, and `app-dialog.css`. Resolved the critical multi-line `TextArea` squashing defect by replacing the 40px height clamp with a comfortable `min-height: 74px; pref-height: 84px`, ensuring complete prompt visibility, legible text input, and unblocking the mandatory `Remarks & Specifications *` validation in `Itemdialog.fxml` and across all catalog dialogs. Integrated `txtRemarks` directly into the keyboard tab traversal chain in `ItemDialogController`, delivering 100% Light and Dark theme visual parity and zero-jitter focus illumination across 100% of interactive user entry fields application-wide.
- **Privacy-Hardened Enterprise Workstation Remote Gateway (`GatewayLandingController` & `SecurityConfig`) (Rule 4, Rule 10 & Rule 17)**: Implemented a responsive, hardened HTML5 gateway status portal at `GET /` and `GET /gateway`. Browsing the Cloudflare tunnel endpoint in Chrome or clicking "Open in Browser" in the desktop app now displays an encrypted gateway status dashboard featuring active ERP version, PostgreSQL database connectivity status, TLS 1.3 transport protocol verification, server business timestamp, and a dedicated notice for authorized branch workstation desktop computers. Completely sanitized the gateway landing page by eliminating all personal domains (`jasviindustries.in`), personal web/mobile portal links, internal database names (`dse_erp`), and local host ports (`58080`), permanently eliminating confusing raw `401 AUTH_TOKEN_MISSING` errors for browser visitors while keeping all backend operational APIs (`/api/**`) securely locked with JWT Bearer authentication.
- **Company Admin Custom Domain & Tunnel Token Configuration Studio (`RemoteAccessDialog.fxml` & `RemoteAccessDialogController`) (Rule 4, Rule 10 & Rule 17)**: Empowered customer company administrators to configure their own custom corporate domain/URL (`gateway.custom.url`) and optional Cloudflare Tunnel Token (`gateway.cloudflare.token`) directly from the Remote Access dialog before starting remote sharing. Branch desktop workstations can connect directly using the company's designated domain name or automated tunnel address.
- **Automatic Super Admin Remote Telemetry Dispatch for Instant Troubleshooting (`RemoteAccessDialogController` & `ClientRegistryApiClient`) (Rule 4 & Rule 10)**: Whenever a company administrator starts the Cloudflare tunnel or saves a custom corporate domain, the live remote URL is automatically transmitted via license heartbeat (`licensed_client_registry.remote_url`) to the central licensing registry. This enables the Super Admin to remotely inspect, verify, and troubleshoot client connectivity via Master Licensor Studio (`ClientRegistry.fxml` -> "Test Remote URL") without requiring manual domain reporting from the customer.
- **Relocation of Remote Gateway Launcher to Administrator Menu (`Dashboard.fxml`, `DashboardController`, `Settings.fxml` & `SettingsController`) (Rule 8, Rule 10 & Rule 19)**: Removed the cluttering "Remote Access" button from the top header of `Settings.fxml` across all 11 settings sub-pages. Re-anchored the feature securely inside the top-right User Profile / Administrator menu (`menuRemoteAccess` under `menuUser`), strictly gated by `SessionService.isAdmin()` so that only authorized company administrators can view, configure, or launch remote branch connectivity.
- **Real-Time Connected User Telemetry & Capacity Monitoring (`ClientRegistryController` & `ClientRegistryService`) (Rule 6, Rule 11 & Rule 17)**: Upgraded Master Licensor Studio's Live Telemetry column (`colLiveStatus`) to prominently display the real-time connected company user ratio (e.g. `🟢 Online • 3/5 Users` or `🟡 At Limit • 5/5 Users`) instead of only rendering the application version string. `ClientRegistryService.recordHeartbeat` now dynamically resolves the live concurrent session count from `auth_session` (`SELECT COUNT(DISTINCT user_id) FROM auth_session WHERE expires_at > CURRENT_TIMESTAMP`) and persists the authoritative count into `licensed_client_registry.active_users_count`. Application version, last heartbeat timestamp, and detailed session counts remain instantly accessible via semantic hover tooltips, giving the Super Admin complete real-time visibility into company workstation usage and licensing compliance.
- **Cloudflare Tunnel Gateway Dynamic Port Alignment & 502 Bad Gateway Elimination (`CloudflareTunnelService`, `RemoteAccessController` & `RemoteAccessApiClient`) (Rule 4 & Rule 10)**: Synchronized Cloudflare tunnel reverse-proxy binding from hardcoded port 8080 to the active Spring Boot application port (`58080`, `http://127.0.0.1:58080`). `RemoteAccessApiClient` now dynamically parses the live port from `ConfigManager.getDataApiBaseUrl()` (with fallback to 58080), and `CloudflareTunnelService` binds directly to `127.0.0.1:58080`, permanently eliminating the `502 Bad Gateway (Host Error)` on `trycloudflare.com` edge nodes. Resolved key mismatch (`"status"` / `"active"` and `"liveUrl"` / `"url"`) between backend tunnel service and desktop dialog controller. Expanded initial Cloudflare quick tunnel detection wait to 8 seconds, ensuring immediate `ONLINE` badge activation, live URL display, dynamic QR code rendering, and uptime tracking upon clicking "Start Remote Sharing".
- **Document Inspection Window Canonical Shell Unification (`DocumentInspectionScaffold`) (Rule 5, Rule 10 & Rule 12)**: Modernized `DocumentInspectionScaffold.createShell` to wrap all transactional document inspection dialogs (Sales Invoice, Purchase Bill, Quotation, Returns, Credit/Debit Notes) inside the canonical desktop window shell (`.dse-dialog-shell`). Upgraded dialogs now feature the top 5px blue gradient accent bar (`.dse-dialog-accent`), standardized draggable window header bar (`.dse-dialog-header`) with circular semantic icon box (`.dse-dialog-icon-box`), category kicker (`.dse-dialog-kicker`), document title (`.dse-dialog-title`), and standard top-right close `(X)` button (`.dse-dialog-close`), achieving 100% visual parity with the Customer View pop-up in both Light and Dark themes.
- **Inner Document Hero Harmonization (`DocumentInspectionScaffold.buildHeaderHero`) (Rule 5 & Rule 11)**: Harmonized the document overview card banner across all inspection screens. Removed the redundant duplicate inner close button, elevated the hero card with subtle border and rounded radius (`.inspection-hero-bar`), and aligned status pills (`APPROVED`, `PAID`, `FULLY RETURNED`) to the right margin with theme-colored semantic badges.
- **Unification of Customer & Supplier View Mode (`PartyDialog.showView`) (Rule 10 & Rule 12)**: Eliminated the legacy `RegisterDetailDrawer` popup on Customer and Supplier registers by routing "View Customer" and "View Supplier" in `PartyMasterController` to `PartyDialog.showView`. Viewing a customer or supplier now presents the complete 3-tier modular wizard in read-only mode with statutory GST validation chip, contact personnel, and dedicated Edit/Audit Trail/Close action dock.
- **Unification of Item View Mode (`ItemDialog.showView`) (Rule 10 & Rule 12)**: Eliminated the legacy fragmented "Item Details" drawer popup by routing "View Item" in both `ItemMasterController` and `InventoryController` to `ItemDialog.showView`. Viewing an item now presents the identical 3-tier modular wizard with real-time profit margin chip, warehouse inventory rules, and dedicated Edit/Audit Trail/Close action dock.
- **Elevated Vibrant Button Palette & Brand Pill (Rule 5 & Rule 8)**: Replaced low-contrast muddy grey `#1a2436` buttons with a luminous semantic palette: `Jasvi Platform Creator` upgraded to an elegant indigo/blue brand pill with hover glow; `.approved-secondary-button` elevated to high-contrast slate gradient; and all modal Cancel buttons upgraded to `.approved-cancel-button` featuring crisp crimson ghost styling.
- **Top Navbar Clock & Typography Harmonization (Rule 5 & Rule 11)**: Removed discordant monospace terminal font (`Consolas`) and neon cyan text from `.shell-clock-text`, harmonizing with the application-wide clean sans-serif typography and neutral slate palette.
- **Unified `OwnedDialog` Architecture for All Master Creators (Rule 10 & Rule 12)**: Standardized `ItemDialog`, `PartyDialog`, `UserDialog`, `LookupDialog`, and `RemoteAccessDialog` on first-class `OwnedDialog` extensions with window-modal ownership, resizable stages, and header drag physics (`DocumentInspectionScaffold.installDragPhysics`).
- **Dynamic Content-Adaptive Dialog Geometry (Rule 12)**: Replaced rigid 88% screen width override with native `AppDialogRenderer` dynamic sizing via `stage.sizeToScene()` and `maxWidth="Infinity"`, eliminating right-side empty space and providing a tailored, non-clipping viewport for every form.
- **Universal TextArea Font & Fill Legibility (Rule 5 & Rule 11)**: Resolved invisible text input in TextArea controls under Dark Mode by binding `-fx-control-inner-background`, `-fx-text-inner-color: #f8fafc;`, and `.text-area .text { -fx-fill: #f8fafc; }` (with light theme parity at `#0f172a`), ensuring typed specifications, remarks, addresses, and messages are crisp, vibrant, and 100% legible.
- **Party Specification & CRM Wizard (`PartyDialog`)**: Replaced raw `Stage` with `PartyDialog extends OwnedDialog<Party>`. Redesigned FXML into 3 modular visual cards: `1. LEGAL IDENTITY & CONTACT PERSONNEL`, `2. STATUTORY TAXATION & FINANCIAL BALANCES` (with live 15-char GSTIN pattern validation chip), and `3. BILLING, SHIPPING & LOGISTICS`.
- **User Identity & Security Access Wizard (`UserDialog`)**: Replaced raw `Stage` with `UserDialog extends OwnedDialog<AdminApiClient.UserDto>`. Redesigned into 3 modular cards: `1. EMPLOYEE IDENTITY & PLACEMENT`, `2. ROLE HIERARCHY & PRIVILEGES`, and `3. CREDENTIALS & MFA AUTHENTICATION` (with password visibility reveal toggles).
- **Master Lookup Value Wizard (`LookupDialog`)**: Replaced raw `Stage` with `LookupDialog extends OwnedDialog<Lookup>`. Structured into 2 modular cards for Code/Value specification and Display Order/Availability.
- **Remote & Multi-Branch Cloudflare Tunnel Wizard (`RemoteAccessDialog`)**: Standardized on `RemoteAccessDialog extends OwnedDialog<Void>` with encrypted endpoint card, live QR mobile connection card, and active uptime monitoring.
- **Item Specification & Catalog Wizard Modernization (Rule 10 & Rule 12)**: Standardized `ItemDialog extends OwnedDialog<Item>` with 3 modular cards (Basic Info, Statutory Taxation with live margin chip, and Warehouse Inventory with stock control badges).
- **100% Universal Toast-to-Dialog Conversion (Rule 10 & Rule 12)**: Extended the central toast bridge to convert 100% of feedback messages (`SUCCESS`, `INFO`, `WARNING`, `ERROR`) to standard application-owned modal dialogs. Floating popup toasts have been completely deactivated across all 61 desktop controllers.
- **Universal Error & Warning Dialog Bridge (Rule 10 & Rule 12)**: Replaced transient 7-second auto-dismissing toast notifications for all system errors and warnings with standard application-owned modal dialogs (`AppDialogService.error` and `AppDialogService.warning`). Guarantees zero technical failure amnesia and provides one-click AI Diagnostics Trace.
- **Flexible Dialog Owner Resolution (Rule 4)**: Extended `DialogOwnerResolver.resolve(Object target)` and `OwnedDialog` to seamlessly bind dialog owners from either `Node` or `Window` references across asynchronous worker threads.

# What's New in DSE ERP v11.0.48

### Universal Dynamic Table Layout Restoration, Master Button Safety Architecture & Typed Double-Confirmation Engine
- **Universal Dynamic Table Viewport Restoration (Rule 7 & Rule 12)**: Restored the canonical 2-pulse settle loop (`SETTLE_PASSES = 1`) in `DynamicTableLayoutManager` and re-enabled `UiViewportLayoutCoordinator.request` in `ProfessionalUiEnhancer` on cached and navigated pages. Completely eliminated the 700px empty dark margin and text truncation dots across all 103 `TableView` controls application-wide (including 14-column `Sales Register`, 13-column `Purchase Register`, `BillToTally`, and `BankStatement`), dynamically distributing 100% of available viewport width across visible columns.
- **Dynamic Tab Switching Layout Synchronization (Rule 7)**: Wired `WorkspaceTabManager.activateTab` to automatically dispatch `DynamicTableLayoutManager.requestLayoutIn` upon tab activation, ensuring previously loaded screens instantly adapt their table geometry when returning from background tabs.
- **Canonical Typed Double-Confirmation Engine (Rule 15 & Rule 19)**: Implemented `AppDialogService.doubleConfirmation(owner, keyword, title, heading, message)` using `OwnedTextInputDialog`. High-impact, irreversible operations now mandate explicit user entry of designated keywords (`"RESTORE"`, `"ROLLBACK"`, `"REVOKE"`, `"DELETE"`) before execution.
- **Catastrophic Action Safeguards**:
  - `BackupRestoreController`: Database restoration now mandates typing `"RESTORE"`, permanently preventing accidental overwrites of the live company database.
  - `SafeRollbackController`: Workstation binary rollback mandates typing `"ROLLBACK"`.
  - `ClientRegistryController`: Enterprise workstation license revocation mandates typing `"REVOKE"`.
  - `ItemMasterController`: Bulk deletion of verified inventory items mandates typing `"DELETE"`.
  - `CreditDebitNoteInspectionDialog`: Irreversible statutory tax credit reversals mandate typing `"REVERSE"`.
- **Elimination of Silent Deletions (Rule 15)**: Guarded instant row and blueprint deletions in `ClientTemplateController` (`removeRow`), `SalesController` (`removeLine`, `removeAttachment`), `PurchaseController` (`removeLine`, `removeAttachment`), and `NotificationCenterController` (`deleteSelected`) with upfront `AppDialogService.destructive` confirmation dialogs.
- **Centralized Semantic Dialog Consolidation (Rule 5 & Rule 8)**: Unified hand-rolled raw `OwnedAlert` instances across `PartyMasterController` (Customer/Suppliers), `ItemMasterController`, `BankExpenseController`, `ClientsDirectoryController`, `UserAccessController`, `Customer360Controller`, and `Supplier360Controller` into canonical `AppDialogService.destructive` and `AppDialogService.confirm`, delivering 100% visual parity across Light and Dark themes.

# What's New in DSE ERP v11.0.47

### Dynamic OCR Blueprint Engine, Explicit Completion Confirmation, Zero-Mock GST & Bill to Tally Versioning
- **Dynamic OCR Blueprint Extraction (Rule 4 & Rule 17)**: Upgraded `ClientTemplateController` to dynamically scan uploaded sample invoices/bills (PNG, JPG, PDF, Excel), extracting all high-level document headers and item-level table columns into live blueprint tables without hardcoded constraints.
- **Explicit Modal OCR Completion Confirmation (Rule 12)**: Replaced the transient 3-second toast with a dedicated, professional `OwnedDialog` ("OCR Blueprint Extraction Completed") summarizing detected document headers count, table columns count, and guidance before saving.
- **Bill to Tally Version Dropdown & Dynamic Table Blueprint (Rule 7 & Rule 17)**: Wired `cmbClientProfile` to `applyTemplateForClient`, populating `cmbTemplateVersion` with client template versions and dynamically rebuilding both `tblBills` and `tblLineItems` matching the active version's blueprint with dynamic responsive column width binding.
- **Elimination of Navigation Concurrency Errors (Rule 20)**: Replaced `UiTaskExecutor.submitAction` with `submitLatest` across `ClientTemplateController` and `BillToTallyController`, permanently resolving spurious `"Load Clients Error: This action is already in progress"` toast notifications.
- **Zero Mock GST Intelligence Data Guarantee (Rule 17)**: Removed all hardcoded synthetic filings and static HSN lists from `GstFullDetailsDialog` and `TallyAutomationService`. Return filings and business activities are parsed directly from authentic PostgreSQL records or live portal verification, displaying clear empty-state placeholders when unfiled.

# What's New in DSE ERP v11.0.46

### Complete Licensing Architecture Streamline, Zero-Scrollbar Modals, Auto-Binding Host Engine & Full UI Parity
- **Elimination of Screen Load Race Condition (Rule 20)**: Removed premature data loading from `ClientRegistryController.initialize()`, delegating data loading strictly to `onScreenShown()`, guarded with atomic `UiTaskExecutor.actionInProgress()` verification to permanently prevent "This action is already in progress" error modals.
- **Canonical ERP Actions MenuButton (Rule 8 & Rule 9)**: Replaced disparate mini-buttons in Client Registry table with the standard `MenuButton("Actions")` featuring `table-action-menu`, `approved-row-action`, and canonical icons (`Renew +1 Year`, `Custom Renewal Days...`, `Copy License Token`, `Export .jlic File`, `Send via WhatsApp`, `Revoke License`).
- **Flagship Dashboard KPI Parity (Rule 6)**: Transformed Client Registry KPI summaries into canonical horizontal cards (`standard-kpi-card,sales-metric-card,kpi-blue/green/orange/purple`) featuring left-aligned icons, caption labels, trend pills, prominent metric values, and descriptive subtitles.
- **Zero Truncation Guarantee on Machine Hardware IDs (Rule 12)**: Adjusted column widths in Client Registry to allocate 20% to `colMachineId`, ensuring 19-character hardware IDs (`XXXX-XXXX-XXXX-XXXX`) render fully without ellipsis dots (`...`).
- **Settings-Driven Date Formatting (Rule 13)**: Replaced hardcoded ISO dates in Client Registry with user-configured date formatting via `BusinessClock.formatDate()`.
- **Dedicated Single-View Subscription Dialog (Rule 12 & Rule 20)**: Eliminated tabs and ScrollPane from `LicenseRenewalDialog.fxml`, creating a spacious, modern 2-card layout (`960x720`) with **zero scrollbars**. Features dynamic Bharat UPI QR renewal, live hardware status, and 1-click computer activation.
- **1-Click Host Computer Auto-Binding & Activation**: Wired `[Activate on This Computer Now]` to read the active machine hardware ID directly, generate and cryptographically sign an authentic license, apply it to `app_license`, and activate immediately without hardware lock rejections.
- **Clean Navigation Separation (Rule 20)**: Separated user subscription renewal from Master Licensor Studio. "Subscription & Licensing" opens the focused single-view dialog; "Master Licensor Studio" routes directly to the full-screen `ClientRegistry.fxml` hub.
- **Hardware Display ID Sanitization**: Updated `formatDisplayId()` across `LicenseVerifierService` and `HardwareFingerprintUtil` to strip hyphens and non-hex characters before chunking, permanently eliminating mangled strings like `"F12D--C2C-0-AA-DE-1"`.
- **Header Icon Normalization (Rule 9)**: Mapped `"shield"` alias to `fas-shield-alt` in `IconFactory`, resolving the fallback question mark `?` icon.
- **Full GST Intelligence & Composite Address Assembly**: Fixed Registered Address box in `GstFullDetailsDialog` to display full physical premises addresses, and expanded dialog bounds to `1200x860` with zero content clipping.
- **Clean Architecture & Dead Code Elimination (Rule 17)**: Removed obsolete `handleNewClientProfile()` stub and hardcoded sample GSTINs from `BillToTallyController`.

# What's New in DSE ERP v11.0.45

### Super Admin Client Registry, Zero-Cost Cloudflare Tunnel Remote Sync, Hardware Mismatch Fix, and Dynamic Client Templates
- **Master Client Companies Registry (Super Admin Hub)**: Dedicated management screen (`ClientRegistry.fxml`) with 4 colorized KPI cards (Total Sold, Active Licenses, Expiring in 30 Days, ARR), percentage-based dynamic table, and 1-click renewal actions (`Renew +1 Year`, `Custom Days`, `Copy Token`, `Export .jlic`, `WhatsApp Renewal`, `Revoke`).
- **Zero-Config Cloudflare Tunnel Remote Multi-User Access**: Integrated `CloudflareTunnelService` managing `cloudflared` daemon in a virtual thread. Added `RemoteAccessDialog.fxml` under Settings allowing client companies to sync remote branch offices over HTTPS with zero VPN setup, zero static IPs, and ₹0 server cost.
- **Hardware-Locked Machine Fingerprint Enforcement & Self-Activation**: Installed strict host hardware validation in `LicenseVerifierService.activateLicense()` before writing to DB, rejecting cross-machine activations with clear error feedback. Added 1-click helper buttons (`[Use Current Machine ID]`, `[Use My Company]`, and `[Activate on This Computer Now]`) to Master Licensor Studio.
- **Distinct Profile Menu Routing**: "Subscription & Licensing" opens Tab 0 (*Subscription & Machine Activation*); "Master Licensor Studio" opens Tab 1 (*Master Licensor Studio*); "Master Client Registry" opens the client management hub (restricted strictly to `SUPER_ADMIN`).
- **Client Template Intelligent Regex OCR & Zero Scrollbars**: Replaced static mock rows with intelligent regex OCR detection matching real invoice headers and item columns. Converted the cramped stacked cards into a clean 2-Tab blueprint layout eliminating all internal table scrollbars. Added `[✕ Delete Version]` button.
- **GST Full Details Dialog — High-Contrast Address & Zero Scrollbars**: Fixed dark theme `-fx-text-fill` for `.text-area`, replaced address box with high-contrast label, and expanded dialog bounds to `1150 x 820` with balanced side-by-side layout eliminating all vertical scrollbars.
- **Add Client Modal — Complete GST Dossier (880px Layout)**: Expanded the "Add Client via GSTIN" dialog to an 880px two-column layout showing the full GST dossier (Legal Name, Trade Name, GSTIN, Constitution, Taxpayer Type, Dates, Jurisdictions, Address, Goods & Services) with zero scrollbar.
- **Bill to Tally — Clutter Removal & Dynamic Template Version Selector**: Removed redundant `[+ New Profile]` button. Added `cmbTemplateVersion` dropdown allowing users to select which client template version governs extraction, dynamically generating table columns directly from the active template blueprint with zero mock data.

# What's New in DSE ERP v11.0.44

### Authoritative Live GST Taxpayer Intelligence, High-Level Document Header Blueprints, 2-Tab Licensor Studio & Multi-Format Licensing
- **Authoritative Live GSTIN Intelligence & Form Auto-Fill**: Integrated live GST taxpayer profile resolution. When onboarding new vendors or clients via GSTIN, clicking "Get Live GST Data" automatically populates Trade Name, Legal Firm Name, and Principal Place of Business into the onboarding modal, eliminating manual typing.
- **Full GST Taxpayer Dossier with Goods & Services HSN Table**: Upgraded the GST intelligence modal to display the complete statutory profile: Legal Name of Business, Trade Name, Registration Date, Constitution, GST Status, Taxpayer Type, Central & State Jurisdictions, Principal Place of Business, and the complete "Dealing in Goods and Services" HSN table (HSN Code, Description, and Goods/Services classification).
- **High-Level Document Header Blueprint in Client Templates**: Upgraded the Client Template Builder from a simple tag cloud into a structured, responsive `TableView` for Document Header Extraction (`Invoice No`, `Invoice Date`, `Due Date`, `PO No`, `E-Way Bill No`, `Taxable Amount`, `Taxes`, `Total`), matching the visual fidelity and precision of the Item-Level Column blueprint table.
- **Modern 2-Tab Subscription & Licensing Studio**: Restructured `LicenseRenewalDialog` into a clean two-tab experience: Tab 1 ("Subscription & Machine Activation") for client UPI QR renewals, hardware ID inspection, and file activation; Tab 2 ("Master Licensor Studio", Super Admin only) for issuing new signed licenses with zero scrolling clutter.
- **Universal Multi-Format License Compatibility (`.jlic`, `.lic`, `.json`)**: Fixed file chooser extension filtering to natively recognize `.jlic`, `.lic`, and `.json` files. The Licensor Studio can now export in `.jlic`, `.lic`, or `.json` formats, and paste activation accepts both raw JSON and Base64 tokens.
- **Cryptographic Signature Fix & Accurate 365-Day Countdown**: Corrected the seeded Ed25519 cryptographic signature in database migration, restoring the verified `ACTIVE (GOLD)` green status badge and accurate 365-day validity countdown.
- **Master Client Companies Registry (Super Admin Hub)**: Added persistent in-app client tracking schema and interface allowing the software owner to manage all licensed customer companies, plan tiers, machine IDs, and execute 1-click annual renewals.

# What's New in DSE ERP v11.0.43

### Enterprise Machine-Bound Licensing, Ed25519 Cryptography, Dynamic UPI QR Code & System Super Admin Shield
- **Native Java 25 Ed25519 Cryptographic Signatures**: Integrated enterprise asymmetric digital signature verification (`Ed25519CryptoUtil`) into the desktop core. License leases are digitally signed with the vendor's private key and verified locally using the baked-in platform public key, eliminating keygens and forged license files.
- **Hardware-Locked Machine Fingerprint Binding**: Upgraded `HardwareFingerprintUtil` to capture immutable Windows hardware identifiers (Motherboard UUID, CPU Processor ID, and Primary OS Drive Serial) hashed with SHA-256. Prevents copying the application across unauthorized PCs.
- **Dynamic Bharat UPI QR Code Renewal Dialog**: Added `LicenseRenewalDialog` in `desktop` rendering a dynamic UPI QR code (`com.itextpdf.barcodes.BarcodeQRCode`) directly on screen for instant renewal via Google Pay, PhonePe, and Paytm with 0% transaction fees. Includes 1-click clipboard copy for Machine ID and payment strings, as well as an offline `jasvi.lic` file loader.
- **Protected System Super Admin (`SUPER_ADMIN`) Role**: Created an immutable `SUPER_ADMIN` system role and default master developer account (`superadmin`) via Flyway migration `V11_0_43__system_super_admin_and_licensing.sql`. Filtered out from `RoleManagementController` and `PermissionMatrixController` so customer admins can never view, edit, or grant Super Admin rights.
- **Anti-Clock-Tampering Guard**: Installed an automated database guard in `LicenseVerifierService` comparing the system clock against `SELECT MAX(created_at) FROM sales_header`. Rolling back the computer clock immediately locks write operations.
- **Dual-Tier Spring Boot Security Interceptor**: Enforces "Read-Only Compliance Mode" via `LicenseSecurityInterceptor` across mutating ERP endpoints (`/api/invoices/**`, `/api/vouchers/**`, `/api/inventory/**`), guaranteeing that past invoices and financial statements remain readable and printable even if a license expires.
- **Master License Studio CLI**: Added developer tool `scripts/license_studio.py` and `LicenseStudioCli` to inspect machine IDs, issue cryptographically signed licenses, and verify license files.

# What's New in DSE ERP v11.0.42

### Comprehensive GST Portal Live Taxpayer Intelligence, Full Filing History & Dynamic Template Columns
- **Live GST Taxpayer Profile Intelligence**: Upgraded `verifyGstin()` to extract complete, genuine taxpayer compliance details: Legal Name of Business, Trade Name, Live GSTIN Status (`ACTIVE`, `CANCELLED`, `SUSPENDED`), Date of Registration (Effective Date), Taxpayer Type (`Regular`, `Composition`, `SEZ Unit`), Constitution of Business (`Proprietorship`, `Partnership`, `Private Limited Company`, `HUF`), State & Center Jurisdictions (Ward / Circle / Range), Principal Place of Business (Full Address), and Nature of Core Business Activities (`Manufacturer`, `Trader`, `Service Provider`).
- **Comprehensive "View Full GST Details" Dialog**: Added a dedicated dialog accessible from both Clients Directory and Invoice Template Builder displaying all 9 core taxpayer facts along with a real-time **Return Filing Status Table** showing filing dates, tax periods, and statuses (`FILED`, `PENDING`) for GSTR-1 and GSTR-3B across recent financial years.
- **Dynamic Table Column Architecture in Bill to Tally**: In `BillToTallyController`, selecting a client dynamically reconstructs both `tblBills` (top document table) and `tblLineItems` (bottom inventory table) matching the client's locked template version headers and item blueprints, providing true template-driven extraction.
- **Enhanced Sample File Header Extraction**: In `ClientTemplateController`, uploading sample bills (`.png`, `.jpg`, `.pdf`, `.xlsx`, `.csv`) now dynamically extracts both High-Level Document Headers (`Invoice No`, `Date`, `Vendor Name`, `GSTIN`, `Taxable Amount`, `Taxes`, `Total`) and Item-Level Column Blueprints.
- **Standardized Purple Action Menus (Rule 8)**: Standardized table actions in `ClientsDirectoryController` into the canonical Jasvi ERP purple `MenuButton` (`table-action-menu`) with styled items (`Manage Templates`, `View Full GST Details`, `Edit Client`, `Delete Client`) and zero truncated buttons.
- **Universal Dialog Window Controls & Freedom of Movement**: Upgraded `TallyDocumentInspectionDialog` and GST Dialogs with header mouse-drag movement across the screen, double-click to maximize/restore, and native minimize capabilities.
- **Colorized Semantic Labels with Distinct Icons (Rule 5 & Rule 9)**: Refactored client profile cards to eliminate generic user icons and assign distinct semantic theme colors and dedicated icons (`building` for company, `id-card` for GSTIN, `location` for address, `shield` for status, `calendar` for registration date, `tax` for taxpayer type).
- **Concurrent Task Loading Safety**: Eliminated spurious `"This action is already in progress"` error toasts by installing atomic loading guards across `ClientsDirectoryController` and `ClientTemplateController`.

# What's New in DSE ERP v11.0.41

### Intelligent Document Processing (IDP) Suite: Live GSTIN Registry, 3-Panel Schema Definition & Strict Quality Gate
- **Live GSTIN Master Driver & Dedicated Clients Screen**: Established GSTIN as the authoritative root identity. Added a dedicated `Clients` directory screen displaying live verified client records, legal firm names, trade names, registered addresses, and real-time GST status (`ACTIVE`, `CANCELLED`). Integrated `+ Add Client via GSTIN` with instant auto-fill and validation from the GST portal.
- **3-Panel Templates Schema Definition & Version Locking**: Introduced dedicated `Templates` screen to define document schemas without touching transactional data. Panel 1 shows the verified client profile; Panel 2 configures document headers (`Invoice No`, `Date`, `CGST`, `SGST`, `IGST`, `Total`); Panel 3 provides an interactive item-level column blueprint (`No`, `Item Name`, `HSN/SAC`, `Qty`, `Price`, `GST%`, `Discount`, `Net Amt`) with manual column additions, sample file testing, and version locking (`v1`, `v2`).
- **Sidebar Menu Reorganization**: Relocated `Bill to Tally` out of `Bank & Expense` into its own top-level menu group placed directly below `Bank & Expense`, providing three clean submenus: `Bill to Tally`, `Clients`, and `Templates`.
- **Dynamic Template-Driven Extraction (Zero Dummy Data)**: In `Bill to Tally`, uploaded invoices automatically detect the vendor's GSTIN, match the locked template version, and dynamically construct `TableView` columns according to the template blueprint, extracting 100% real line items and document totals.
- **Strict Mathematical Quality Gate & Export Blocker**: Enforces automated two-level reconciliation ($\sum \text{items} = \text{taxable}$ and $\text{taxable} + \text{taxes} = \text{total}$). If mathematical discrepancies exist, vouchers are flagged as `NEEDS_REVIEW` and exports (`Export GST Portal JSON`, `Push to TallyPrime`) are strictly blocked with explicit diagnostic mismatch alerts.
- **Universal Multi-Format Document Inspection Dialog**: Enhanced `TallyDocumentInspectionDialog` to preview all formats (`.pdf`, `.png`, `.jpg`, `.jpeg`, `.xlsx`, `.xls`, `.csv`) with embedded Apache POI spreadsheet grid, zoom/rotation controls, and native OS window minimize, maximize, and restore capabilities, accessible anytime from both screens.

# What's New in DSE ERP v11.0.40

### Bill-to-Tally Native Windows OCR Extraction, Scanned PDF Fallback, Multi-Format Export Previews & Automatic Downloads
- **Native Windows WinRT OCR Extraction**: Integrated Windows native OCR (`Windows.Media.Ocr.OcrEngine`) via `WindowsOcrEngine`, enabling automated text and data extraction from image invoices (`.png`, `.jpg`, `.jpeg`). Eliminates manual summary fallbacks and successfully parses real invoices, GSTINs, vendor names, dates, financial amounts, and line items.
- **Scanned Image-Only PDF Fallback**: Upgraded `TallyDocumentParser` to detect scanned/image-only PDFs where digital text extraction yields insufficient text. Automatically renders the document pages to high-resolution bitmaps and routes them through the native OCR engine.
- **Robust Multi-Line & Columnar Item Extraction**: Enhanced regex parsers to recognize multiline label/value sequences and tabular columnar structures, accurately extracting item names, HSN codes, quantities, rates, and tax amounts.
- **Interactive Export & Push Preview Dialogs**: Added `TallyExportPreviewDialog` for all 4 export and push actions (`Export Tally JSON`, `Export GST Portal JSON`, `Export Tally Excel`, and `Push to TallyPrime`). Users can review formatted JSON, GST Portal structures, Excel row summaries, and Tally XML request payloads before transmission.
- **Frictionless Direct Downloads (Zero FileChooser Prompts)**: Replaced painful OS `FileChooser` location prompts with direct automatic downloads to the user's standard `Downloads` folder (`~/Downloads/`), auto-generating clean timestamped files and triggering non-intrusive toast notifications.

# What's New in DSE ERP v11.0.39

### WhatsApp Transaction Isolation, Communication Center Dual-Channel Re-send, Bill-to-Tally Automation Streamlining & iText TableWidths Silencing
- **WhatsApp Transaction Isolation & Rollback Prevention**: Decoupled outbound HTTP network transmission in `BusinessWhatsappService` from active database transactions, eliminating `UnexpectedRollbackException` and ensuring messages sent via WAHA are not falsely reported as failed. Isolated audit log persistence into independent `REQUIRES_NEW` transactions with safe entity resolution.
- **Communication Center Dual-Channel Re-Send with Live Previews**: Added interactive `Re-send` buttons for both Email and WhatsApp in Communication Center. Resending now launches `WhatsappTransmissionDialog` and `EmailTransmissionDialog` with draft previews and monitors execution via `LiveOperationDialog` with multi-stage progress reporting.
- **Bill-to-Tally UI Streamlining & Purged Mock Data**: Purged all placeholder/mock data (`Logitech`, `Keychron`, `INV-9584`, `10000.00`) from `TallyDocumentParser`. Streamlined screen into two full-width tables (`Extracted Bills & Vouchers` and `Line Items`) without side panes or KPI cards. Added dedicated `GSTIN`, `GST`, `IGST`, and `Actions` columns, and integrated the full-size `TallyDocumentInspectionDialog` modal popup with high-resolution zooming, rotation, and paging.
- **iText TableWidths Warning Elimination**: Implemented strict percent array normalization in `ScheduledReportExportService`, `UnifiedReportExportService`, `ProfessionalDocumentRenderer`, and `TaxInvoicePdfGenerator`, ensuring all table column widths sum strictly <= 100.0% and eliminating server warnings.
- **CI Test Runner Memory Hardening**: Configured `maven-surefire-plugin` in root `pom.xml` with explicit JVM heap bounds (`-Xmx1024m -XX:+UseG1GC`) and single-fork execution to guarantee stable, deterministic CI execution on Windows runners.

# What's New in DSE ERP v11.0.38

### WhatsApp Multi-Channel Live Auto-Fallback, Hibernate Session Protection & Protocol Governance
- **WhatsApp Live Health-Aware Auto-Fallback**: Upgraded `BusinessWhatsappService` to inspect live WAHA session statuses across all channels. If a preferred or active sender channel is un-paired or stuck in initializing status (`STARTING`, `STOPPED`, `FAILED`), outgoing tax invoices and document dispatches automatically fall back to an active, authenticated `WORKING` channel (e.g. `session_9099939193`), preventing document delivery disruption.
- **Hibernate AssertionFailure (`HHH000099`) Prevention**: Resolved unique key constraint collision on `whatsapp_sender_channel_channel_code_key` by querying channels by unique channel code rather than filtering only active rows. Inactive channels are safely reactivated and updated, eliminating duplicate insert attempts and protecting Hibernate session integrity.
- **Full Transactional Dispatch Safety**: Hardened `sendDocument()` and `sendText()` boundaries with `@Transactional`, guaranteeing that entity resolution, communication audit logs, and `sales_header.whatsapp_sent` flags commit atomically without `TransactionRequiredException`.
- **Actionable WAHA QR Error Messaging**: Replaced generic and misleading "wait 5 seconds" alerts with actionable pairing guidance directing operators to authenticate in Settings > WhatsApp when no active sessions are paired.
- **Jasvi Ecosystem Master Protocol & Oracle Cloud Decoupling**: Unified the Jasvi ERP 4-Tier Operational Lifecycle across all repositories, codified the 15 Canonical Engineering & UI/UX Rules, decoupled Oracle OCI and Caddy specifications into `oracle.md`, and deployed the permanent universal synchronizer `scripts/sync-to-all.py`.

# What's New in DSE ERP v11.0.37

### Multi-Format Bill-to-Tally Automation Rebuild & WhatsApp Dispatch Resilience
- **Multi-Format Bill-to-Tally Automation Rebuild**: Rebuilt the Bill-to-Tally interface with standard enterprise KPI metric cards (Total Bills, Ready to Export, Needs Review, Exported, and Batch Gross Value). Added interactive inline editing for invoice numbers, Tally party ledgers, taxable amounts, and mapped stock items with real-time accuracy scoring and persistence.
- **WAHA Fast Non-Blocking Polling & Startup Resilience**: Optimized QR code retrieval and connection checks to return immediately during session initialization (`STARTING`), preventing reverse-proxy and desktop client timeouts (`request timed out`). Added automated retry logic when dispatching documents during headless browser warmup.
- **WhatsApp Communication Audit Transaction Safety**: Wrapped post-transmission audit logging and invoice status tracking in an active transaction, resolving `TransactionRequiredException` and ensuring `communication_log` records and `sales_header.whatsapp_sent` status are reliably committed.
- **iText PDF Column Width Normalization**: Normalized dynamic transport facts widths to sum to exactly 100%, silencing `TableWidths: Sum of table columns is greater than 100%` server warnings while preserving exact visual PDF formatting.

# What's New in DSE ERP v11.0.24

### Unified Bank Statement Engine, Payment Reference (`PRF/...`) Deep-Linking & Standardized Master Reference Formats
- **Unified Bank Statement Import Engine (`UniversalBankStatementParser`)**: Consolidated all bank statement ingestion and preflight validation under a single universal parser, added full Light Mode parity, normalized valid status badges to `PASSED`, and enabled multi-format template downloads (`.xlsx`, `.xls`, `.csv`, and All 3 Formats) with 5-color semantic headers.
- **Auto-Generated Statement Reference (`BST/...`) & Payment Reference (`PRF/...`)**: Added `Statement Ref` (`BST/DD-MM-YYYY/XXXX`) column to Bank Statement and Purchase Recon `# Linked Ref`, removed duplicate `Value Date`, and implemented auto-generated `Payment Ref` (`PRF/DD-MM-YYYY/XXXX`) across manual and bank-matched settlements with 2-way deep-link traversal and manual settlement warnings.
- **Standardized `PREFIX/DD-MM-YYYY/XXXX` Across All Master & Note Categories**: Standardized Business Type (`BUS/...`), Industry (`IND/...`), Currency (`CCY/...`), Time Zone (`TIM/...`), Date Format (`DAT/...`), Time Format (`TMF/...`), Reference Scheme (`RFS/...`), Credit/Debit Note Reasons (`CNR/...`, `DNR/...`), and Credit/Debit Notes (`CN/...`, `DN/...`) under the master `REFERENCE_FORMAT` engine.
- **2-Way Document Inspection Linkages & Deep-Link Isolation**: Added **"Linked Records"** tab and **"View Linkages"** actions to Sales and Purchase inspection modals and registers, fixed Expense Entry deep-link isolation, and enhanced Move to Expense / Bank Entry dialog ergonomics.

# What's New in DSE ERP v11.0.16

### Google Antigravity SDK Ecosystem, Glassmorphism Defect Highlighting & AI Copilot Diagnostics
- **Google Antigravity Java SDK Integration**: Integrated official `io.github.glaforge.antigravity:antigravity-sdk-wrapper:0.2.17` directly into the JavaFX 25 desktop application runtime, enabling autonomous agent and copilot capabilities.
- **Asynchronous, Non-Blocking Architecture (`ErpAgentService`)**: Built a thread-safe singleton managing the agent harness and system prompts, executing all agent interactions asynchronously via `CompletableFuture` with safety timeouts to keep the JavaFX UI 100% smooth at 60fps.
- **Dynamic Glassmorphic Defect Highlighting**: Implemented dynamic `installGlassDefectRowFactory` for JavaFX `TableView` components, applying translucent glass-red (`rgba(239, 68, 68, 0.16)`) for critical defects and glass-amber (`rgba(245, 158, 11, 0.14)`) for warnings with custom accent borders without interfering with row selection or hover transitions.
- **AI Defect Analysis in System Diagnostics**: Embedded an **"AI Defect Analysis"** action button and glassmorphic response card inside `SystemDiagnosticsDialog.java`, providing instant automated root cause analysis and actionable remediation advice for runtime exceptions and log events.
- **Deterministic Heuristic Fallback**: Implemented an automated offline analysis fallback ensuring enterprise-grade stability and zero crashes when running in air-gapped workstations or when external API keys are not configured.

# What's New in DSE ERP v11.0.15

### Top Bar Ergonomics, Light Mode Glassmorphism & Cloud Server Diagnostics
- **Top Bar Ergonomics & Decluttering**: Permanently removed WhatsApp and keyboard shortcut action buttons from the main shell top bar; System Diagnostics badge dynamically hides when no active alerts/errors are present.
- **Light Mode Glassmorphism Parity**: Register inspection drawers and modal windows (`RegisterDetailDrawer`) dynamically adapt to Light Mode using pearl acrylic glassmorphism styling, `#0f172a` deep slate typography, and high-contrast jewel tones (`#047857` Emerald, `#be123c` Crimson, `#b45309` Amber, `#0369a1` Slate/Teal).
- **Linux Cloud Server Diagnostics**: `AdminService` upgraded with robust cross-platform log discovery supporting Ubuntu/OCI Linux hosts (`/srv/dse-erp/uat/...`, `/var/log/...`, and systemd `journalctl -u dse-erp-uat.service`).
- **Real-Time Global Audit Trail**: Instant incremental filtering on search bar text changes and user dropdown selection without requiring manual Enter/Apply triggers.
- **Design System Ownership Parity**: Restored CSS class ownership in settings sub-cards and status badges to satisfy `SharedUiOwnershipContractTest`.

# What's New in DSE ERP v11.0.14

### Headless Public Showcase & Dual-Client 3D Showcase Studio
- **Dynamic 3D Machinery Showcase Engine**: Empowered administrators to manage public 3D coverflow workstations, machinery photography, precision tolerance specs, hero metrics, marquee ticker, and contact information dynamically from both the Web Admin Studio and Desktop ERP Client without code redeployment.
- **High-Performance Headless REST APIs**: Implemented sub-10ms in-memory cached endpoints (`GET /api/public/showcase`, `GET /api/public/showcase/media/{key}`, and `POST /api/public/showcase/rfq`) with SHA-256 ETag binary caching, backed safely by existing PostgreSQL `application_setting` and `server_resource` tables without altering database schema.
- **Desktop Company Settings Showcase Dock**: Integrated 1-click administrative launch dock directly into `CompanySettingsPanel.fxml`, keeping exact FXML count at 72 files and preserving full release audit compliance.

# What's New in DSE ERP v11.0.13

### Centralized Core Architecture & Master Protocol Section 3.3
- **Centralized System Standards**: Formally documented the 6 centralized core systems in `dse-erp-master-protocol.md` (High-Speed Document Inspection Modals, Unified SVG UI Design System, Concurrency & Freeze Prevention Thread Pools, Multi-Tab Workspace Navigation, RBAC Security & API Runtime, and Universal Document Studio Exporters).
- **Strict Clean Root Mandate**: Permanently purged historical `CHANGELOG-*.md` files and obsolete legacy protocols from repository roots, standardizing all release history exclusively in `release-notes.md`.
- **Ponytail Minimalist Architecture**: Integrated Ponytail (YAGNI / minimal diff ladder) to eliminate over-engineering, protect JavaFX memory heap, and ensure maximum desktop responsiveness.
