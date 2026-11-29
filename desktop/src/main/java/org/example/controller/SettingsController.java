package org.example.controller;
import javafx.scene.Node;
import javafx.geometry.Pos;
import javafx.scene.control.TableColumn;
import javafx.geometry.Insets;
import java.util.Optional;
import java.time.LocalDate;
import org.example.shared.ReferenceFormatRules;
import org.example.util.AppDialogService;
import org.example.util.ExportFeedbackManager;
import javafx.scene.control.Separator;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TableView;
import org.example.util.UiTaskExecutor;
import javafx.scene.control.Tooltip;

import org.example.config.SettingsFieldSupport;
import org.example.service.SettingsAssetPreviewLoader;
import org.example.service.WorkspaceSettingsService;

import org.example.util.BusinessClock;
import org.example.util.DatePickerFormatter;
import org.example.navigation.ScreenLifecycle;

import org.example.util.OwnedAlert;
import org.example.util.OwnedDialog;
import org.example.util.AppDialogRenderer;
import org.example.util.DynamicTableLayoutManager;
import org.example.util.PopupTableWorkspace;
import org.example.util.SemanticTableCells;
import org.example.service.BrandingService;

import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ListView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.control.ListCell;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.layout.StackPane;
import javafx.stage.FileChooser;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;
import org.example.config.ConfigManager;
import org.example.config.WorkspaceManager;
import org.example.config.DeploymentMode;
import org.example.config.SettingsValidationSupport;
import org.example.api.runtime.DeploymentConnectionService;
import org.example.service.EmailService;
import org.example.service.EmailFailureMessages;
import org.example.service.DiagnosticBundleService;
import org.example.service.BrandAssetPolicy;
import org.example.service.BrandImagePresenter;
import org.example.service.SettingsAssetService;
import org.example.service.NotificationService;
import org.example.service.NotificationPreferenceService;
import org.example.service.SessionService;
import org.example.ui.SharedApplicationFooter;
import org.example.update.UpdateDialogs;
import org.example.update.UpdateService;
import org.example.update.BuildInfo;
import org.example.util.IconFactory;
import org.example.util.PerformanceMonitor;
import org.example.shortcut.ShortcutRegistry;
import org.example.shortcut.ShortcutRegistry.Action;
import org.example.shortcut.SettingsShortcutSupport;
import org.example.util.UiTaskExecutor;
import org.example.util.UiDiagnostics;
import org.example.service.MessageTemplateService;
import org.example.util.LiveOperationDialog;
import javafx.application.Platform;

import java.io.File;
import java.awt.Desktop;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Settings entered here are persisted locally.
 *
 * The controller preserves the existing settings persistence logic while sidebar
 * navigation chooses the active panel, including user-defined keyboard shortcuts.
 */
public class SettingsController implements ScreenLifecycle {
    public enum Section {
        COMPANY, PAYMENT, INVOICE, NOTIFICATIONS, EMAIL, WHATSAPP, SECURITY, WORKSPACE, SHORTCUTS, UPDATES, MODULES, SHOWCASE
    }

    private static volatile Section requestedSection = Section.COMPANY;
    private boolean batchingSettingsSave;
    private org.example.api.authority.BusinessEmailClient.Settings pendingSharedEmailSettings;
    private long assetPreviewRevision;
    private boolean rootInitialized;
    private boolean fragmentLoading;
    private final EnumMap<Section, VBox> loadedPanels = new EnumMap<>(Section.class);
    private final EnumSet<Section> loadingSections = EnumSet.noneOf(Section.class);
    private final EnumSet<Section> readySections = EnumSet.noneOf(Section.class);
    private final Map<String, PendingAsset> pendingAssets = new LinkedHashMap<>();
    private Section activeSection = Section.COMPANY;
    private VBox trackedSettingsPanel;
    private final EnumMap<Action, String> shortcutDraftValues = new EnumMap<>(Action.class);
    private final EnumMap<Action, ShortcutRegistry.Scope> shortcutDraftScopes = new EnumMap<>(Action.class);
    private Action selectedShortcutAction;
    private boolean shortcutUiLoading;
    private String shortcutCategoryFilter = "Application Actions";

    public static void requestSection(Section section) {
        requestedSection = section == null ? Section.COMPANY : section;
    }

    private record PendingAsset(String baseName, BrandAssetPolicy.Role role,
                                SettingsAssetService.Selection selection,
                                String previousConfiguredPath, boolean remove) { }


    @FXML private StackPane panelHost;
    @FXML private ScrollPane panelScroll;

    @FXML private Button btnCheckUpdates,btnTestEmail,btnSaveSettings,btnSectionGuide;
    @FXML private Button btnOpenEmailTemplates, btnOpenWhatsappTemplates, btnOpenWhatsappTemplatesInline;
    @FXML private Label lblActiveDepartmentBadge;
    private boolean isUpdatingActivityUi = false;
    @FXML private Button btnTabCompany, btnTabPayment, btnTabInvoice, btnTabEmail, btnTabWhatsapp, btnTabNotifications,
            btnTabSecurity, btnTabWorkspace, btnTabShortcuts, btnTabUpdates, btnTabModules, btnTabShowcase;
    @FXML private VBox panelSecurity, superAdminMfaBox;
    @FXML private TextField txtSessionTimeoutMinutes, txtSessionWarningMinutes;
    @FXML private ComboBox<String> cmbMfaPolicy;
    @FXML private CheckBox chkUiDiagnostics, chkSuperAdminMfa;
    @FXML private StackPane securityHeaderIcon;

    /* =========================================================
       COMPANY FIELDS
       ========================================================= */

    @FXML
    private TextField txtCompanyName;

    @FXML
    private TextField txtPhone;

    @FXML
    private TextField txtEmail;

    @FXML
    private TextField txtGstin;

    @FXML
    private TextField txtCompanyPan;

    @FXML
    private ComboBox<String> cmbBusinessType;

    @FXML
    private ComboBox<String> cmbIndustry;

    @FXML
    private DatePicker dpFinancialYearStart;

    @FXML private TextField txtApplicationName;
    @FXML private TextField txtApplicationTagline;
    @FXML private TextField txtApplicationStartingText;
    @FXML private CheckBox chkBackgroundEnabled;
    @FXML private ComboBox<String> cmbBackgroundScope;
    @FXML private ComboBox<String> cmbBackgroundIntensity;

    /* =========================================================
       PAYMENT FIELDS
       ========================================================= */

    @FXML
    private TextField txtUpiId;

    @FXML
    private TextField txtAccountHolder;

    @FXML
    private TextField txtBankName;

    @FXML
    private TextField txtAccountNumber;

    @FXML
    private TextField txtIfsc;

    @FXML
    private TextField txtBranch;

    @FXML
    private ComboBox<String> cmbAccountType;

    @FXML
    private TextField txtBankMatchRoundingTolerance;

    /* =========================================================
       INVOICE FIELDS
       ========================================================= */

    @FXML
    private TextField txtCompanyState;

    @FXML
    private TextField txtCompanyWebsite;

    @FXML
    private TextField txtPublicPortalUrl;

    @FXML
    private TextField txtCompanyTagline;

    @FXML
    private TextArea txtCompanyAddress;

    @FXML
    private TextArea txtShipAddress;

    @FXML
    private TextArea txtInvoiceTerms;

    @FXML
    private Label lblActiveRefFormat;

    @FXML
    private ComboBox<String> cmbCurrency;

    @FXML
    private ComboBox<String> cmbTimeZone;

    @FXML
    private ComboBox<String> cmbDateFormat;

    @FXML
    private ComboBox<String> cmbTimeFormat;

    /* =========================================================
       EMAIL FIELDS
       ========================================================= */

    @FXML
    private TextField txtSmtpEmail;

    @FXML
    private PasswordField txtSmtpPassword;

    @FXML
    private TextField txtSmtpHost;

    @FXML
    private TextField txtSmtpPort;

    @FXML private ToggleButton tglActivityRouting;
    @FXML private VBox boxActivityRoutingSection;
    @FXML private ComboBox<String> cmbActivityProfileSelect;
    @FXML private Button btnDeptSales, btnDeptQuotes, btnDeptPurchases, btnDeptReturns, btnDeptAccounts;
    @FXML private CheckBox chkEnableDedicatedProfile;
    @FXML private TextField txtProfileSenderName;
    @FXML private TextField txtProfileSenderEmail;
    @FXML private PasswordField txtProfileSenderPassword;
    @FXML private TextField txtProfileSenderHost;
    @FXML private TextField txtProfileSenderPort;
    @FXML private TextArea txtProfileCustomSignature;
    @FXML private Button btnTestActivityProfile;
    @FXML private ToggleButton tglPaymentConfirmationEmail;
    @FXML private ToggleButton tglPromptBankMatch;
    @FXML private Label lblPromptBankMatchInfo;
    @FXML private TextField txtWahaEndpoint;
    @FXML private TextField txtWhatsappDisconnectedMessage;
    @FXML private PasswordField txtWahaApiKey;
    @FXML private CheckBox chkWahaEnabled;
    @FXML private ComboBox<String> cmbActiveWhatsappSender;
    @FXML private ComboBox<String> cmbWhatsappSalesChannel;
    @FXML private ComboBox<String> cmbWhatsappPurchaseChannel;
    @FXML private ComboBox<String> cmbWhatsappQuotationChannel;
    @FXML private ToggleButton tglPaymentConfirmationWhatsapp;
    @FXML private Button btnWhatsappTest;
    @FXML private Button btnStartWaha;
    @FXML private Button btnWhatsappInfo;
    @FXML private Button btnManageWhatsappChannels;

    @FXML private TextArea txtEmailSignature;
    @FXML private Label lblSignatureImageStatus;
    @FXML private ImageView imgSignaturePreview;
    @FXML private Button btnBrowseSignatureImage;
    @FXML private Button btnPreviewSignatureImage;
    @FXML private Button btnClearSignatureImage;
    @FXML private ToggleButton tglAttachSignatureEmail;
    @FXML private ToggleButton tglAttachSignatureWhatsapp;
    @FXML private Button btnEmailSecurityInfo;
    @FXML private ComboBox<org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode> cmbEmailFormatMode;
    @FXML private TextField txtDefaultEmailCc;
    @FXML private TextField txtDefaultEmailBcc;
    @FXML private ToggleButton tglEmailOutboxRetry;
    @FXML private Button btnOpenEmailOutbox;
    @FXML private Button btnLivePreview;
    @FXML private ComboBox<String> cmbMessageTemplateDoc;
    @FXML private Button btnOpenTemplateStudio;
    @FXML private VBox boxEmailSubject;
    @FXML private TextField txtMessageTemplateSubject;
    @FXML private TextArea txtMessageTemplateBody;
    @FXML private Label lblTemplatePreview;
    @FXML private Button btnTokenCustomer, btnTokenDocNo, btnTokenDate, btnTokenTotal, btnTokenBalance, btnTokenSignature, btnResetTemplate;

    private String selectedSignatureImagePath = "";
    private Tooltip livePreviewTooltip;
    private String currentPreviewText = "";

    private final Map<String, String> templateSubjectDrafts = new HashMap<>();
    private final Map<String, String> templateBodyDrafts = new HashMap<>();
    private final Map<String, org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode> templateFormatDrafts = new HashMap<>();
    private String currentSelectedTemplateDoc = "Sales Invoice (Email)";

    /* =========================================================
       NOTIFICATIONS
       ========================================================= */

    @FXML private CheckBox chkNotifications;
    @FXML private CheckBox chkNotificationToasts;
    @FXML private CheckBox chkNotifySales;
    @FXML private CheckBox chkNotifyPurchases;
    @FXML private CheckBox chkNotifyQuotations;
    @FXML private CheckBox chkNotifyReturns;
    @FXML private CheckBox chkNotifyPayments;
    @FXML private CheckBox chkNotifyInventory;
    @FXML private CheckBox chkNotifyBanking;
    @FXML private CheckBox chkNotifyReports;
    @FXML private CheckBox chkNotifyReminders;
    @FXML private CheckBox chkNotifyCommunication;
    @FXML private CheckBox chkNotifyApproval;
    @FXML private CheckBox chkNotifyImports;
    @FXML private CheckBox chkNotifyBackup;
    @FXML private CheckBox chkNotifyUpdate;
    @FXML private CheckBox chkNotifySecurity;
    @FXML private CheckBox chkNotifySystem;
    @FXML private CheckBox chkNotifyGst;
    @FXML private CheckBox chkNotifyEway;
    @FXML private CheckBox chkNotifyTally;
    @FXML private CheckBox chkNotifyLedger;
    @FXML private CheckBox chkNotifyCrm;
    @FXML private CheckBox chkNotifyBarcode;
    @FXML private CheckBox chkNotifyLicensing;
    @FXML private CheckBox chkNotifySync;

    /* =========================================================
       IMAGE PREVIEWS
       ========================================================= */

    @FXML
    private ImageView imgCompanyLogo;

    @FXML private ImageView imgApplicationBrand;
    @FXML private ImageView imgApplicationMark;
    @FXML private ImageView imgApplicationBackground;
    @FXML private StackPane applicationBrandPreview;
    @FXML private StackPane applicationMarkPreview;
    @FXML private StackPane applicationBackgroundPreview;
    @FXML private StackPane companyLogoPreview;
    @FXML private StackPane signaturePreview;
    @FXML private StackPane paymentQrPreview;

    @FXML
    private ImageView imgSignature;

    @FXML
    private ImageView imgPaymentQr;

    @FXML
    private VBox placeholderCompanyLogo;

    @FXML private VBox placeholderApplicationBrand;
    @FXML private VBox placeholderApplicationMark;
    @FXML private VBox placeholderApplicationBackground;

    @FXML
    private VBox placeholderSignature;

    @FXML
    private VBox placeholderPaymentQr;

    @FXML
    private Label lblLogoFile;

    @FXML private Label lblApplicationBrandFile;
    @FXML private Label lblApplicationMarkFile;
    @FXML private Label lblApplicationBackgroundFile;

    @FXML
    private Label lblSignatureFile;

    @FXML
    private Label lblQrFile;

    /* =========================================================
       NAVIGATION
       ========================================================= */

    @FXML
    private HBox navCompany;

    @FXML
    private HBox navPayment;

    @FXML
    private HBox navInvoice;

    @FXML
    private HBox navNotifications;

    @FXML
    private HBox navEmail;

    @FXML
    private VBox panelCompany;

    @FXML
    private VBox panelPayment;

    @FXML
    private VBox panelInvoice;

    @FXML
    private VBox panelNotifications;

    @FXML
    private VBox panelEmail;

    /* =========================================================
       APPLICATION UPDATES
       ========================================================= */

    @FXML private HBox navUpdates;
    @FXML private VBox panelUpdates;
    @FXML private ComboBox<String> cmbUpdateChannel;
    @FXML private CheckBox chkUpdateAtStartup;
    @FXML private CheckBox chkDownloadInBackground;
    @FXML private Label lblCurrentVersion;
    @FXML private Label lblCurrentBuild;
    @FXML private Label lblLatestVersion;
    @FXML private Label lblUpdateStatus;
    @FXML private Label lblLastChecked;

    /* =========================================================
       WORKSPACE & STORAGE
       ========================================================= */
    @FXML private HBox navWorkspace;
    @FXML private VBox panelWorkspace;
    @FXML private Label lblWorkspacePath;
    @FXML private Label lblWorkspaceStatus;
    @FXML private VBox deploymentSection;
    @FXML private ComboBox<String> cmbDeploymentMode;
    @FXML private ComboBox<String> cmbDeploymentEnvironment;
    @FXML private TextField txtCompanyServerUrl;
    @FXML private Label lblCompanyServerStatus;
    @FXML private Button btnTestCompanyServer;
    @FXML private VBox storageRetentionSection;
    @FXML private TextField txtLogRetentionDays;
    @FXML private TextField txtReportRetentionDays;
    @FXML private TextField txtExportRetentionDays;
    @FXML private TextField txtDiagnosticRetentionDays;
    @FXML private TextField txtImportResultRetentionDays;
    @FXML private TextField txtTempRetentionDays;
    @FXML private CheckBox chkCompressOldLogs;
    @FXML private Label lblStorageDocuments;
    @FXML private Label lblStorageAttachments;
    @FXML private Label lblStorageReportsExports;
    @FXML private Label lblStorageLogsTemp;
    @FXML private Label lblStorageBackups;
    @FXML private Label lblStorageLocalClient;
    @FXML private Label lblStorageTotal;
    @FXML private Label lblLastCleanup;
    @FXML private Label lblTelemetryTargetBadge;
    @FXML private Label lblTelemetryStatusBadge;
    @FXML private Button btnRefreshTelemetry;
    @FXML private ProgressBar pbTelemetryDisk;
    @FXML private Label lblTelemetryDiskUsage;
    @FXML private Label lblTelemetryDiskTotal;
    @FXML private Label lblTelemetryDiskFree;
    @FXML private Label lblTelemetryDiskUsed;
    @FXML private ProgressBar pbTelemetryRam;
    @FXML private Label lblTelemetryRamUsage;
    @FXML private Label lblTelemetryRamTotal;
    @FXML private Label lblTelemetryRamAvailable;
    @FXML private Label lblTelemetryRamActive;
    private String validatedCompanyServerUrl;
    private DeploymentMode loadedDeploymentMode;
    private String loadedCompanyServerUrl = "";
    private String loadedDeploymentEnvironment = "LOCAL";
    private boolean localToSharedConnectionConfirmed;
    private boolean deploymentRestartRequired;

    /* =========================================================
       KEYBOARD SHORTCUTS
       ========================================================= */
    @FXML private VBox panelShortcuts;
    @FXML private ListView<Action> lstShortcutActions;
    @FXML private TextField txtShortcutSearch;
    @FXML private TextField txtShortcutKeys;
    @FXML private ComboBox<String> cmbShortcutScope;
    @FXML private ComboBox<Action> cmbShortcutAction;
    @FXML private TextArea txtShortcutDescription;
    @FXML private ToggleButton chkShortcutActive;
    @FXML private CheckBox chkShortcutAllowTextInput;
    @FXML private CheckBox chkShortcutRequireSelection;
    @FXML private VBox shortcutDrawer;
    @FXML private VBox shortcutConflictBox;
    @FXML private Button btnShortcutApplication;
    @FXML private Button btnShortcutQuickCreate;
    @FXML private Button btnShortcutNavigation;
    @FXML private Button btnStatusAll;
    @FXML private Button btnStatusActive;
    @FXML private Button btnStatusDisabled;
    private String shortcutStatusFilter = "ALL";
    @FXML private StackPane shortcutHeaderIcon;
    @FXML private StackPane shortcutDrawerIcon;
    @FXML private StackPane shortcutKpiTotalIcon;
    @FXML private StackPane shortcutKpiCustomIcon;
    @FXML private StackPane shortcutKpiConflictIcon;
    @FXML private StackPane shortcutKpiCategoryIcon;
    @FXML private Label lblShortcutValidation;
    @FXML private Label lblShortcutTotal;
    @FXML private Label lblShortcutCustom;
    @FXML private Label lblShortcutConflicts;
    @FXML private Label lblShortcutCategories;
    @FXML private Label lblShortcutDrawerTitle;
    @FXML private Label lblShortcutConflict;
    @FXML private Label lblShortcutScopeHint;
    @FXML private HBox settingsPageHeader;

    /* =========================================================
       MODULE ACTIVATION & FEATURE FLAGS
       ========================================================= */
    @FXML private HBox navModules;
    @FXML private VBox panelModules;
    @FXML private CheckBox chkGlEnabled;
    @FXML private CheckBox chkGlAutoPost;
    @FXML private CheckBox chkGlTrialBalance;
    @FXML private CheckBox chkGstEnabled;
    @FXML private CheckBox chkGstAuto2bMatch;
    @FXML private CheckBox chkGstPosGating;
    @FXML private CheckBox chkTdsEnabled;
    @FXML private CheckBox chkThreeWayMatch;
    @FXML private CheckBox chkAutoDraftDebitNote;
    @FXML private CheckBox chkStockAutoReorder;
    @FXML private CheckBox chkCreditHardStop;
    @FXML private CheckBox chkDailyBriefing;
    @FXML private CheckBox chkBriefingWa;
    @FXML private CheckBox chkBriefingEmail;
    @FXML private VBox vboxBriefingPhone;
    @FXML private VBox vboxBriefingEmail;
    @FXML private TextField txtBriefingPhone;
    @FXML private TextField txtBriefingEmails;
    @FXML private CheckBox chkCadenceDaily;
    @FXML private CheckBox chkCadenceWeekly;
    @FXML private CheckBox chkCadenceMonthly;
    @FXML private CheckBox chkCadenceQuarterly;
    @FXML private CheckBox chkCadenceHalfYearly;
    @FXML private CheckBox chkCadenceYearly;
    @FXML private ComboBox<String> cmbBriefingPeriodMode;
    @FXML private VBox vboxCustomPeriodStart;
    @FXML private ComboBox<String> cmbBriefingCustomStart;
    @FXML private Label lblActivePeriodNotice;
    @FXML private TextField txtBriefingPortalUrl;
    @FXML private Button btnTestBriefing;
    @FXML private CheckBox chkBatchSerialTracking;
    @FXML private CheckBox chkCollectionsEnabled;
    @FXML private CheckBox chkCollectionsWhatsapp;
    @FXML private CheckBox chkCollectionsEmail;
    @FXML private CheckBox chkCollectionsAttachPdf;
    @FXML private ComboBox<String> cmbCollectionsCooldownHours;
    @FXML private CheckBox chkBankRulesEnabled;
    @FXML private CheckBox chkBankRulesSuggestOnImport;
    @FXML private CheckBox chkBankRulesAutoApplyOnImport;
    @FXML private CheckBox chkBankRulesPromptSave;
    @FXML private Button btnGuideGl;
    @FXML private Button btnGuideGst;
    @FXML private Button btnGuideAutomations;
    @FXML private Button btnGuideBriefing;
    @FXML private Button btnGuideBatchSerial;
    @FXML private Button btnGuideCollections;
    @FXML private Button btnGuideBankRules;

    /* =========================================================
       CONFIGURATION KEYS
       ========================================================= */

    private static final String LOGO_PATH_KEY =
        "company.logoPath";

    private static final String APPLICATION_BRAND_PATH_KEY =
        "application.brandImagePath";

    private static final String APPLICATION_MARK_PATH_KEY =
        "application.markImagePath";

    private static final String APPLICATION_BACKGROUND_PATH_KEY =
        BrandingService.PANEL_BACKGROUND_PATH_KEY;

    private static final String SIGNATURE_PATH_KEY =
        "company.signaturePath";

    private static final String QR_PATH_KEY =
        "payment.qrImagePath";

    /* =========================================================
       INITIALIZATION
       ========================================================= */

    @FXML
    public void initialize() {
        // Every lazily loaded fragment injects into this same controller and
        // invokes initialize(). Only the root Settings.fxml performs startup.
        if (fragmentLoading || rootInitialized) return;
        rootInitialized = true;
        if(btnTestEmail!=null) org.example.util.UiActionIcons.apply(btnTestEmail,"email","Test Email");
        if(btnSaveSettings!=null) org.example.util.UiActionIcons.apply(btnSaveSettings,"save","Save Company");
        showRequestedSection();
    }

    private VBox ensureSectionLoaded(Section section) {
        VBox cached = loadedPanels.get(section);
        if (cached != null) return cached;
        if (section == Section.SHOWCASE) {
            VBox panel = buildShowcaseStudioPanel();
            loadedPanels.put(section, panel);
            initializeLoadedSection(section);
            return panel;
        }
        String file = switch (section) {
            case COMPANY -> "CompanySettingsPanel.fxml";
            case PAYMENT -> "PaymentSettingsPanel.fxml";
            case INVOICE -> "InvoiceSettingsPanel.fxml";
            case NOTIFICATIONS -> "NotificationsSettingsPanel.fxml";
            case EMAIL -> "EmailSettingsPanel.fxml";
            case WHATSAPP -> "WhatsappSettingsPanel.fxml";
            case SECURITY -> "SecuritySettingsPanel.fxml";
            case WORKSPACE -> "WorkspaceSettingsPanel.fxml";
            case SHORTCUTS -> "ShortcutsSettingsPanel.fxml";
            case UPDATES -> "UpdatesSettingsPanel.fxml";
            case MODULES -> "ModulesSettingsPanel.fxml";
            default -> "";
        };
        try {
            FXMLLoader loader = new FXMLLoader(org.example.util.ResourceLocator.require("/fxml/pages/settings/" + file));
            loader.setController(this);
            fragmentLoading = true;
            VBox panel = loader.load();
            org.example.util.ProfessionalUiEnhancer.enhance(panel);
            loadedPanels.put(section, panel);
            initializeLoadedSection(section);
            return panel;
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to load Settings section " + section + ": " + exception.getMessage(), exception);
        } finally {
            fragmentLoading = false;
        }
    }

    private void initializeLoadedSection(Section section) {
        switch (section) {
            case SHOWCASE -> loadShowcaseData();
            case COMPANY -> {
                populateLookupDropdown(cmbBusinessType, "BUSINESS_TYPE", List.of("Proprietorship","Partnership","Private Limited Company","Public Limited Company","Limited Liability Partnership","Trust","Society","Other"));
                populateLookupDropdown(cmbIndustry, "INDUSTRY", List.of("Manufacturing","Trading","Retail","Wholesale","Construction","Engineering","Textile","Automotive","Information Technology","Professional Services","Logistics","Healthcare","Food & Beverage","Other"));
                BrandImagePresenter.applicationBannerPreview(imgApplicationBrand, applicationBrandPreview);
                BrandImagePresenter.contain(imgApplicationMark, applicationMarkPreview);
                BrandImagePresenter.panelBackgroundPreview(imgApplicationBackground, applicationBackgroundPreview);
                if (cmbBackgroundScope != null) {
                    cmbBackgroundScope.setItems(FXCollections.observableArrayList(
                            "All Screens (Startup, Auth & Workspace)",
                            "Pre-Login Screens Only (Splash, Login, Registration, Email)"));
                }
                if (cmbBackgroundIntensity != null) {
                    cmbBackgroundIntensity.setItems(FXCollections.observableArrayList(
                            "Subtle (15%)",
                            "Soft (25%)",
                            "Balanced (40%)",
                            "Vivid (55%)"));
                }
                if (txtCompanyName != null && txtApplicationName != null) {
                    txtCompanyName.textProperty().addListener((obs, oldVal, newVal) -> {
                        String appName = newVal == null || newVal.isBlank()
                                ? org.example.service.BrandingService.technicalProductName()
                                : newVal.trim();
                        txtApplicationName.setText(appName);
                    });
                    txtApplicationName.setTooltip(new Tooltip("Inherited automatically from Company Name above"));
                }
                refreshAllAssetPreviewsAsync();
                loadSectionDataAsync(section);
            }
            case PAYMENT -> {
                BrandImagePresenter.contain(imgPaymentQr, paymentQrPreview);
                refreshAllAssetPreviewsAsync();
                loadSectionDataAsync(section);
            }
            case INVOICE -> {
                populateLookupDropdown(cmbCurrency, "CURRENCY", List.of("INR - Indian Rupee","USD - US Dollar","EUR - Euro","GBP - British Pound","AED - UAE Dirham"));
                populateLookupDropdown(cmbTimeZone, "TIME_ZONE", List.of("Asia/Kolkata","Asia/Dubai","Europe/London","America/New_York","America/Los_Angeles","UTC"));
                populateLookupDropdown(cmbDateFormat, "DATE_FORMAT", List.of("dd/MM/yyyy","dd-MM-yyyy","yyyy-MM-dd","MM/dd/yyyy","dd MMM yyyy"));
                if (cmbTimeFormat != null) {
                    populateLookupDropdown(cmbTimeFormat, "TIME_FORMAT", List.of("hh:mm a","hh:mm:ss a","HH:mm","HH:mm:ss"));
                }
                BrandImagePresenter.contain(imgCompanyLogo, companyLogoPreview);
                BrandImagePresenter.contain(imgSignature, signaturePreview);
                refreshAllAssetPreviewsAsync();
                loadSectionDataAsync(section);
            }
            case NOTIFICATIONS -> {
                applyNotificationPreferences(NotificationPreferenceService.current());
                chkNotifications.selectedProperty().addListener((obs, oldValue, enabled) -> setNotificationCategoriesDisabled(!enabled));
                setNotificationCategoriesDisabled(!chkNotifications.isSelected());
                readySections.add(section);
                UiTaskExecutor.submitLatest("notification-preferences-load",
                        NotificationPreferenceService::refreshStrict,
                        this::applyNotificationPreferences,
                        failure -> System.err.println("[Settings] Notification preferences unavailable: " + failure.getMessage()));
            }
            case EMAIL -> {
                if (btnEmailSecurityInfo != null) {
                    btnEmailSecurityInfo.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
                    btnEmailSecurityInfo.setText("");
                    btnEmailSecurityInfo.setGraphic(org.example.util.IconFactory.compactIcon("info", 16));
                    btnEmailSecurityInfo.setTooltip(new Tooltip("Email Account & SMTP Security Guidance"));
                }
                initEmailTemplatesAndSignature();
                loadSectionDataAsync(section);
            }
            case WHATSAPP -> {
                if (btnWhatsappInfo != null) {
                    btnWhatsappInfo.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
                    btnWhatsappInfo.setText("");
                    btnWhatsappInfo.setGraphic(org.example.util.IconFactory.compactIcon("info", 16));
                    btnWhatsappInfo.setTooltip(new Tooltip("WAHA Docker Engine & WhatsApp Integration Guidance"));
                }
                initWhatsappSettings();
                populateWhatsappSendersDropdown();
                loadSectionDataAsync(section);
            }
            case SECURITY -> {
                if (cmbMfaPolicy != null) cmbMfaPolicy.getItems().setAll("Required", "Admin Controlled", "Disabled");
                boolean isSuperAdmin = SessionService.isSuperAdmin();
                if (superAdminMfaBox != null) {
                    superAdminMfaBox.setVisible(isSuperAdmin);
                    superAdminMfaBox.setManaged(isSuperAdmin);
                }
                if (chkSuperAdminMfa != null && !Boolean.TRUE.equals(chkSuperAdminMfa.getProperties().get("erp.toggle.initialized"))) {
                    chkSuperAdminMfa.getProperties().put("erp.toggle.initialized", true);
                    chkSuperAdminMfa.selectedProperty().addListener((obs, oldV, newV) -> updateSuperAdminMfaSwitchLabel(Boolean.TRUE.equals(newV)));
                }
                if (chkUiDiagnostics != null) chkUiDiagnostics.setSelected(UiDiagnostics.isEnabled());
                if (securityHeaderIcon != null) securityHeaderIcon.getChildren().setAll(IconFactory.icon("security", 22));
                refreshCloudTelemetry();
                loadSectionDataAsync(section);
            }
            case WORKSPACE -> {
                refreshWorkspacePanel();
                boolean admin = SessionService.isAdmin();
                if (deploymentSection != null) { deploymentSection.setVisible(admin); deploymentSection.setManaged(admin); }
                if (storageRetentionSection != null) storageRetentionSection.setDisable(!admin);
                configureRetentionInputs();
                refreshStorageUsage();
                if (admin) {
                    loadedDeploymentMode = ConfigManager.getDeploymentMode();
                    loadedDeploymentEnvironment = ConfigManager.getConfiguredDeploymentEnvironment();
                    loadedCompanyServerUrl = normalizedServerUrl(ConfigManager.getConfiguredServerUrl());
                    cmbDeploymentMode.setItems(FXCollections.observableArrayList("This PC only", "Connect to company server"));
                    if (cmbDeploymentEnvironment != null) {
                        cmbDeploymentEnvironment.setItems(FXCollections.observableArrayList("LOCAL", "UAT", "PROD"));
                        cmbDeploymentEnvironment.getSelectionModel().select(loadedDeploymentEnvironment);
                        cmbDeploymentEnvironment.valueProperty().addListener((o,a,b)-> { validatedCompanyServerUrl=null; updateDeploymentSettingsControls(); });
                    }
                    cmbDeploymentMode.getSelectionModel().select(ConfigManager.isSharedClient() ? 1 : 0);
                    txtCompanyServerUrl.setText(ConfigManager.getConfiguredServerUrl());
                    txtCompanyServerUrl.textProperty().addListener((o,a,b)-> { if (!normalizedServerUrl(b).equals(loadedCompanyServerUrl)) validatedCompanyServerUrl=null; });
                    cmbDeploymentMode.valueProperty().addListener((o,a,b)->updateDeploymentSettingsControls());
                    updateDeploymentSettingsControls();
                }
                loadSectionDataAsync(section);
            }
            case SHORTCUTS -> { initializeShortcutSettings(); readySections.add(section); }
            case UPDATES -> {
                cmbUpdateChannel.setItems(FXCollections.observableArrayList("STABLE", "BETA"));
                selectComboValue(cmbUpdateChannel, ConfigManager.getEffectiveUpdateChannel());
                boolean managedUpdateChannel = ConfigManager.isUpdateChannelManagedByEnvironment();
                cmbUpdateChannel.setDisable(managedUpdateChannel);
                cmbUpdateChannel.setTooltip(new Tooltip(managedUpdateChannel
                        ? ("UAT".equals(ConfigManager.getDeploymentEnvironment())
                            ? "Managed automatically by UAT environment: BETA receives prereleases."
                            : "Managed automatically by PROD environment: STABLE receives approved releases only.")
                        : "LOCAL installations may choose STABLE or BETA manually."));
                chkUpdateAtStartup.setSelected(Boolean.parseBoolean(ConfigManager.get("update.checkAtStartup", "true")));
                chkDownloadInBackground.setSelected(Boolean.parseBoolean(ConfigManager.get("update.downloadInBackground", "false")));
                refreshUpdateSummary();
                if (btnCheckUpdates != null) { btnCheckUpdates.setGraphic(IconFactory.icon("update", 16)); btnCheckUpdates.getProperties().put("erp-icon-preserve", true); }
                readySections.add(section);
            }
            case MODULES -> {
                loadModulesSettings();
                readySections.add(section);
            }
        }
        updateSectionReadyState();
        PerformanceMonitor.event("controller-phase", "settings-section-loaded | " + section);
    }

    private boolean needsAsyncSectionData(Section section) {
        return switch (section) {
            case COMPANY, PAYMENT, INVOICE, EMAIL, WHATSAPP, SECURITY, WORKSPACE -> true;
            default -> false;
        };
    }

    private void loadSectionDataAsync(Section section) {
        if (!needsAsyncSectionData(section) || loadingSections.contains(section) || readySections.contains(section)) return;
        loadingSections.add(section);
        VBox panel = loadedPanels.get(section);
        if (panel != null) panel.setDisable(true);
        updateSectionReadyState();
        UiTaskExecutor.submitLatest("settings-section-" + section.name().toLowerCase(Locale.ROOT),
                () -> readSectionSnapshot(section),
                snapshot -> {
                    try {
                        applySectionSnapshot(section, snapshot);
                        readySections.add(section);
                        if (panel != null) panel.setDisable(false);
                        if (section == activeSection && panel != null) {
                            Platform.runLater(() -> installSettingsTracker(panel));
                        }
                    } finally {
                        loadingSections.remove(section);
                        updateSectionReadyState();
                    }
                },
                error -> {
                    loadingSections.remove(section);
                    if (panel != null) panel.setDisable(true);
                    updateSectionReadyState();
                    System.err.println("[Settings] " + section + " settings unavailable: " + safeMessage(error));
                });
    }

    private Object readSectionSnapshot(Section section) {
        return switch (section) {
            case COMPANY -> new CompanySettingsSnapshot(
                    ConfigManager.get("company.name", ""), ConfigManager.get("company.phone", ""),
                    ConfigManager.get("company.email", ""), ConfigManager.get("company.gstin", ""),
                    ConfigManager.get("company.pan", ""), ConfigManager.get("application.displayName", ""),
                    ConfigManager.get("application.tagline", "Business Management Suite"),
                    ConfigManager.get("application.startingText", ""), ConfigManager.get("company.businessType", "Proprietorship"),
                    ConfigManager.get("company.industry", "Manufacturing"), ConfigManager.get("company.financialYearStart", ""),
                    ConfigManager.get(BrandingService.PANEL_BACKGROUND_ENABLED_KEY, "true"),
                    ConfigManager.get(BrandingService.PANEL_BACKGROUND_SCOPE_KEY, "ALL_PANELS"),
                    ConfigManager.get(BrandingService.PANEL_BACKGROUND_OPACITY_KEY, "0.25"));
            case PAYMENT -> {
                String configuredType = ConfigManager.get("payment.accountType", "").trim();
                LinkedHashSet<String> accountTypes = new LinkedHashSet<>();
                try { accountTypes.addAll(new org.example.api.master.MasterApiClient().lookupValuesByCategoryCode("ACCOUNT_TYPE")); }
                catch (RuntimeException ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
                if (!configuredType.isBlank()) accountTypes.add(configuredType);
                yield new PaymentSettingsSnapshot(
                        ConfigManager.get("payment.upiId", ""), ConfigManager.get("payment.accountHolder", ""),
                        ConfigManager.get("payment.bankName", ""), ConfigManager.get("payment.accountNumber", ""),
                        ConfigManager.get("payment.ifsc", ""), ConfigManager.get("payment.branch", ""), configuredType,
                        List.copyOf(accountTypes), ConfigManager.get("payment.bankMatchRoundingTolerance", "1.00"));
            }
            case INVOICE -> new InvoiceSettingsSnapshot(
                    ConfigManager.get("company.address", ""), ConfigManager.get("company.state", ""),
                    ConfigManager.get("company.website", ""), ConfigManager.get("company.publicPortalUrl", ""),
                    ConfigManager.get("company.tagline", "Business Solution - Simplified"),
                    ConfigManager.get("company.shipAddress", ""), ConfigManager.get("company.terms", ""),
                    ConfigManager.get("company.currency", "INR - Indian Rupee"),
                    ConfigManager.get("company.timeZone", BusinessClock.zone().getId()),
                    ConfigManager.get("company.dateFormat", "dd/MM/yyyy"),
                    ConfigManager.get("company.timeFormat", "hh:mm a"));
            case EMAIL -> readEmailSettingsSnapshot();
            case SECURITY -> {
                var support = new org.example.api.support.SupportApiClient();
                String ep = ConfigManager.get("whatsapp.waha.endpoint", "http://localhost:3000");
                boolean en = Boolean.parseBoolean(ConfigManager.get("whatsapp.waha.enabled", "false"));
                String sender = ConfigManager.get("whatsapp.active_sender_number", "");
                if (ConfigManager.isSharedClient() && SessionService.isAdmin()) {
                    try {
                        var wahaSettings = new org.example.api.whatsapp.BusinessWhatsappApiClient().getSettings();
                        if (wahaSettings != null) {
                            if (wahaSettings.endpoint() != null && !wahaSettings.endpoint().isBlank()) ep = wahaSettings.endpoint();
                            en = wahaSettings.enabled();
                        }
                    } catch (Exception ignored) {}
                }
                yield new SecuritySettingsSnapshot(
                        support.setting("security.session.timeout.minutes", "10"),
                        support.setting("security.session.warning.minutes", "2"),
                        support.setting("security.auth.mfa.policy", "REQUIRED"),
                        SessionService.isSuperAdmin() ? support.setting("security.superadmin.mfa.enabled", "NO") : "NO",
                        ep, en, sender);
            }
            case WORKSPACE -> {
                var support = new org.example.api.support.SupportApiClient();
                yield new StorageRetentionSnapshot(
                        support.setting("storage.logs.retentionDays", "30"),
                        support.setting("storage.reports.retentionDays", "365"),
                        support.setting("storage.exports.retentionDays", "90"),
                        support.setting("storage.diagnostics.retentionDays", "30"),
                        support.setting("storage.importResults.retentionDays", "90"),
                        support.setting("storage.temp.retentionDays", "7"),
                        Boolean.parseBoolean(support.setting("storage.logs.compress", "true")));
            }
            case WHATSAPP -> {
                String ep = ConfigManager.get("whatsapp.waha.endpoint", "http://localhost:3000");
                boolean enabled = Boolean.parseBoolean(ConfigManager.get("whatsapp.waha.enabled",
                        ConfigManager.get("whatsapp.enabled", "false")));
                String discMsg = ConfigManager.get("whatsapp.waha.disconnected_message", "");
                if (SessionService.isAdmin() && (ConfigManager.isSharedClient() || org.example.api.ApiSession.isEstablished())) {
                    try {
                        var live = new org.example.api.whatsapp.BusinessWhatsappApiClient().getSettings();
                        if (live != null) {
                            if (live.endpoint() != null && !live.endpoint().isBlank()) ep = live.endpoint();
                            enabled = live.enabled();
                            if (live.disconnectedMessage() != null) discMsg = live.disconnectedMessage();
                        }
                    } catch (Exception ignored) {}
                }
                yield new WhatsappSettingsSnapshot(
                        ep,
                        enabled,
                        ConfigManager.get("whatsapp.active_sender_number", ""),
                        ConfigManager.get("whatsapp.channel.sales_name", ""),
                        ConfigManager.get("whatsapp.channel.purchase_name", ""),
                        ConfigManager.get("whatsapp.channel.quotation_name", ""),
                        discMsg);
            }
            default -> null;
        };
    }

    private EmailSettingsSnapshot readEmailSettingsSnapshot() {
        String wahaEndpoint = ConfigManager.get("whatsapp.waha.endpoint", "http://localhost:3000");
        boolean wahaEnabled = Boolean.parseBoolean(ConfigManager.get("whatsapp.waha.enabled", "false"));
        if (ConfigManager.isSharedClient()) {
            if (!SessionService.isAdmin()) return new EmailSettingsSnapshot("", "", "", "587", false, false, wahaEndpoint, wahaEnabled);
            var smtp = new org.example.api.authority.BusinessEmailClient().settings();
            try {
                var waha = new org.example.api.whatsapp.BusinessWhatsappApiClient().getSettings();
                if (waha != null) {
                    wahaEndpoint = waha.endpoint();
                    wahaEnabled = waha.enabled();
                }
            } catch (Exception ignored) {}
            return new EmailSettingsSnapshot(smtp.email(), "", smtp.host(), smtp.port() == null ? "587" : Integer.toString(smtp.port()), smtp.passwordConfigured(), true, wahaEndpoint, wahaEnabled);
        }
        String pwd = ConfigManager.getSmtpPassword();
        boolean hasPassword = pwd != null && !pwd.isBlank();
        return new EmailSettingsSnapshot(ConfigManager.getSmtpEmail(), "",
                ConfigManager.getSmtpHost(), ConfigManager.getSmtpPort(), hasPassword, true, wahaEndpoint, wahaEnabled);
    }

    private void applySectionSnapshot(Section section, Object snapshot) {
        switch (section) {
            case COMPANY -> {
                CompanySettingsSnapshot value = (CompanySettingsSnapshot) snapshot;
                txtCompanyName.setText(value.companyName()); txtPhone.setText(value.phone()); txtEmail.setText(value.email());
                txtGstin.setText(value.gstin()); txtCompanyPan.setText(value.pan());
                String applicationName = value.companyName().isBlank() ? value.legacyApplicationName().trim() : value.companyName().trim();
                if (applicationName.isBlank()) applicationName = org.example.service.BrandingService.technicalProductName();
                txtApplicationName.setText(applicationName); txtApplicationTagline.setText(value.applicationTagline());
                String starting = value.applicationStartingText();
                if (starting == null || starting.isBlank() || starting.equalsIgnoreCase("Starting DSE ERP...") || starting.equalsIgnoreCase("Starting DSE ERP…"))
                    starting = "Starting " + applicationName + "...";
                else starting = starting.replace(org.example.service.BrandingService.technicalProductName(), applicationName);
                txtApplicationStartingText.setText(starting);
                selectComboValue(cmbBusinessType, value.businessType()); selectComboValue(cmbIndustry, value.industry());
                DatePickerFormatter.attach(dpFinancialYearStart);
                dpFinancialYearStart.setValue(parseDate(value.financialYearStart()));
                if (chkBackgroundEnabled != null) {
                    boolean enabled = !"false".equalsIgnoreCase(value.backgroundEnabled()) && !"no".equalsIgnoreCase(value.backgroundEnabled());
                    chkBackgroundEnabled.setSelected(enabled);
                }
                if (cmbBackgroundScope != null) {
                    String scopeLabel = "AUTH_ONLY".equalsIgnoreCase(value.backgroundScope())
                            ? "Pre-Login Screens Only (Splash, Login, Registration, Email)"
                            : "All Screens (Startup, Auth & Workspace)";
                    selectComboValue(cmbBackgroundScope, scopeLabel);
                }
                if (cmbBackgroundIntensity != null) {
                    selectComboValue(cmbBackgroundIntensity, backgroundIntensityLabel(value.backgroundOpacity()));
                }
            }
            case PAYMENT -> {
                PaymentSettingsSnapshot value = (PaymentSettingsSnapshot) snapshot;
                txtUpiId.setText(value.upiId()); txtAccountHolder.setText(value.accountHolder()); txtBankName.setText(value.bankName());
                txtAccountNumber.setText(value.accountNumber()); txtIfsc.setText(value.ifsc()); txtBranch.setText(value.branch());
                cmbAccountType.setItems(FXCollections.observableArrayList(value.accountTypes()));
                selectComboValue(cmbAccountType, value.accountType());
                txtBankMatchRoundingTolerance.setText(value.roundingTolerance());
            }
            case INVOICE -> {
                InvoiceSettingsSnapshot value = (InvoiceSettingsSnapshot) snapshot;
                txtCompanyAddress.setText(value.address()); txtCompanyState.setText(value.state()); txtCompanyWebsite.setText(value.website());
                if (txtPublicPortalUrl != null) txtPublicPortalUrl.setText(value.publicPortalUrl());
                txtCompanyTagline.setText(value.tagline()); txtShipAddress.setText(value.shipAddress()); txtInvoiceTerms.setText(value.terms());
                selectComboValue(cmbCurrency, value.currency()); selectComboValue(cmbTimeZone, value.timeZone()); selectComboValue(cmbDateFormat, value.dateFormat());
                if (cmbTimeFormat != null) selectComboValue(cmbTimeFormat, value.timeFormat());
                if (lblActiveRefFormat != null) {
                    try {
                        java.util.Map<String, String> fmts = new org.example.api.master.MasterApiClient().referenceFormats();
                        String sales = fmts.getOrDefault("REF_SALES", "IN/DD-MM-YYYY/XXXX");
                        String sample = org.example.shared.ReferenceFormatRules.format(sales, 1, java.time.LocalDate.now());
                        lblActiveRefFormat.setText(sales + " (e.g., " + sample + ")");
                    } catch (Exception ignored) {
                        lblActiveRefFormat.setText("PREFIX / DD-MM-YYYY / XXXX");
                    }
                }
            }
            case EMAIL -> {
                EmailSettingsSnapshot value = (EmailSettingsSnapshot) snapshot;
                txtSmtpEmail.setText(value.email()); txtSmtpPassword.clear(); txtSmtpHost.setText(value.host()); txtSmtpPort.setText(value.port());
                txtSmtpPassword.setPromptText(value.passwordConfigured() ? "Configured — leave blank to keep current password" : "Enter email app password");
                boolean editable = value.editable();
                txtSmtpEmail.setDisable(!editable); txtSmtpPassword.setDisable(!editable); txtSmtpHost.setDisable(!editable); txtSmtpPort.setDisable(!editable);
                if (txtWahaEndpoint != null) txtWahaEndpoint.setText(value.wahaEndpoint());
                if (chkWahaEnabled != null) chkWahaEnabled.setSelected(value.wahaEnabled());
                if (cmbActiveWhatsappSender != null) {
                    populateLookupDropdown(cmbActiveWhatsappSender, "WHATSAPP_SENDER", List.of());
                    String activeSender = ConfigManager.get("whatsapp.active_sender_number", "");
                    if (!activeSender.isBlank()) {
                        cmbActiveWhatsappSender.setValue(activeSender);
                    } else if (!cmbActiveWhatsappSender.getItems().isEmpty()) {
                        cmbActiveWhatsappSender.getSelectionModel().selectFirst();
                    }
                }
            }
            case SECURITY -> {
                SecuritySettingsSnapshot value = (SecuritySettingsSnapshot) snapshot;
                txtSessionTimeoutMinutes.setText(value.timeout()); txtSessionWarningMinutes.setText(value.warning());
                if (cmbMfaPolicy != null) {
                    String policy = value.mfaPolicy().trim().toUpperCase(Locale.ROOT);
                    cmbMfaPolicy.setValue("ADMIN_CONTROLLED".equals(policy) ? "Admin Controlled" : "DISABLED".equals(policy) ? "Disabled" : "Required");
                }
                boolean editable = SessionService.isAdmin();
                boolean isSuperAdmin = SessionService.isSuperAdmin();
                txtSessionTimeoutMinutes.setDisable(!editable); txtSessionWarningMinutes.setDisable(!editable); if (cmbMfaPolicy != null) cmbMfaPolicy.setDisable(!editable);
                if (superAdminMfaBox != null) {
                    superAdminMfaBox.setVisible(isSuperAdmin);
                    superAdminMfaBox.setManaged(isSuperAdmin);
                }
                if (chkSuperAdminMfa != null) {
                    String saVal = value.superAdminMfa() == null ? "NO" : value.superAdminMfa().trim().toUpperCase(Locale.ROOT);
                    boolean saEnabled = "YES".equals(saVal) || "TRUE".equals(saVal) || "1".equals(saVal);
                    chkSuperAdminMfa.setSelected(saEnabled);
                    updateSuperAdminMfaSwitchLabel(saEnabled);
                    chkSuperAdminMfa.setDisable(!isSuperAdmin);
                }
                if (txtWahaEndpoint != null) txtWahaEndpoint.setText(value.wahaEndpoint());
                if (chkWahaEnabled != null) chkWahaEnabled.setSelected(value.wahaEnabled());
                populateWhatsappSendersDropdown();
                if (cmbActiveWhatsappSender != null) {
                    String sender = value.activeSender();
                    if (!sender.isBlank()) {
                        String match = cmbActiveWhatsappSender.getItems().stream().filter(it -> it.contains(sender)).findFirst().orElse(sender);
                        cmbActiveWhatsappSender.setValue(match);
                    }
                }
            }
            case WORKSPACE -> {
                StorageRetentionSnapshot value = (StorageRetentionSnapshot) snapshot;
                if (txtLogRetentionDays != null) {
                    txtLogRetentionDays.setText(value.logs()); txtReportRetentionDays.setText(value.reports()); txtExportRetentionDays.setText(value.exports());
                    txtDiagnosticRetentionDays.setText(value.diagnostics()); txtImportResultRetentionDays.setText(value.importResults()); txtTempRetentionDays.setText(value.temp());
                    chkCompressOldLogs.setSelected(value.compressOldLogs());
                }
            }
            case WHATSAPP -> {
                WhatsappSettingsSnapshot value = (WhatsappSettingsSnapshot) snapshot;
                if (txtWahaEndpoint != null) txtWahaEndpoint.setText(value.wahaEndpoint());
                if (txtWhatsappDisconnectedMessage != null) txtWhatsappDisconnectedMessage.setText(value.disconnectedMessage());
                if (chkWahaEnabled != null) chkWahaEnabled.setSelected(value.wahaEnabled());
                if (cmbActiveWhatsappSender != null) selectComboValue(cmbActiveWhatsappSender, value.activeSender());
                if (cmbWhatsappSalesChannel != null) selectComboValue(cmbWhatsappSalesChannel, value.salesChannel());
                if (cmbWhatsappPurchaseChannel != null) selectComboValue(cmbWhatsappPurchaseChannel, value.purchaseChannel());
                if (cmbWhatsappQuotationChannel != null) selectComboValue(cmbWhatsappQuotationChannel, value.quotationChannel());
                if (tglPaymentConfirmationWhatsapp != null) {
                    boolean paymentWahaActive = ConfigManager.getBoolean("whatsapp.paymentConfirmation.enabled", true);
                    tglPaymentConfirmationWhatsapp.setSelected(paymentWahaActive);
                    tglPaymentConfirmationWhatsapp.setText(paymentWahaActive ? "Payment Receipts: ON" : "Payment Receipts: OFF");
                }
            }
            default -> { }
        }
    }

    private void updateSectionReadyState() {
        if (btnSaveSettings == null) return;
        btnSaveSettings.setDisable(needsAsyncSectionData(activeSection) && !readySections.contains(activeSection));
    }

    private record CompanySettingsSnapshot(String companyName, String phone, String email, String gstin, String pan,
                                           String legacyApplicationName, String applicationTagline, String applicationStartingText,
                                           String businessType, String industry, String financialYearStart,
                                           String backgroundEnabled, String backgroundScope, String backgroundOpacity) { }
    private record PaymentSettingsSnapshot(String upiId, String accountHolder, String bankName, String accountNumber, String ifsc,
                                           String branch, String accountType, List<String> accountTypes, String roundingTolerance) { }
    private record InvoiceSettingsSnapshot(String address, String state, String website, String publicPortalUrl, String tagline, String shipAddress,
                                           String terms, String currency, String timeZone, String dateFormat, String timeFormat) { }
    private record EmailSettingsSnapshot(String email, String password, String host, String port, boolean passwordConfigured, boolean editable, String wahaEndpoint, boolean wahaEnabled) { }
    private record WhatsappSettingsSnapshot(String wahaEndpoint, boolean wahaEnabled, String activeSender,
                                            String salesChannel, String purchaseChannel, String quotationChannel,
                                            String disconnectedMessage) { }
    private record SecuritySettingsSnapshot(String timeout, String warning, String mfaPolicy, String superAdminMfa, String wahaEndpoint, boolean wahaEnabled, String activeSender) { }
    private record StorageRetentionSnapshot(String logs, String reports, String exports, String diagnostics, String importResults,
                                            String temp, boolean compressOldLogs) { }

    @Override
    public void onScreenShown(boolean reusedFromCache) {
        showRequestedSection();
    }

    private void showRequestedSection() {
        Section target = requestedSection;
        if (!org.example.service.PermissionService.allowedSubSection("SETTINGS", target.name())) {
            for (Section candidate : Section.values()) {
                if (org.example.service.PermissionService.allowedSubSection("SETTINGS", candidate.name())) {
                    target = candidate;
                    break;
                }
            }
        }
        switch (target) {
            case PAYMENT -> showPayment();
            case INVOICE -> showInvoice();
            case NOTIFICATIONS -> showNotifications();
            case EMAIL -> showEmail();
            case WHATSAPP -> showWhatsapp();
            case SECURITY -> showSecurity();
            case WORKSPACE -> showWorkspace();
            case SHORTCUTS -> showShortcuts();
            case UPDATES -> showUpdates();
            case MODULES -> showModules();
            case SHOWCASE -> showShowcase();
            case COMPANY -> showCompany();
        }
    }
    private void selectComboValue(ComboBox<String> comboBox, String configuredValue) {
        if (configuredValue == null || configuredValue.isBlank()) return;
        if (!comboBox.getItems().contains(configuredValue)) comboBox.getItems().add(configuredValue);
        comboBox.setValue(configuredValue);
    }
    private void populateLookupDropdown(ComboBox<String> box, String categoryCode, List<String> fallback) {
        if (box == null) return;
        List<String> values = new ArrayList<>();
        try {
            org.example.service.LookupService service = new org.example.service.LookupService();
            List<String> lookupValues = service.getValuesByCategoryCode(categoryCode);
            if (lookupValues != null && !lookupValues.isEmpty()) {
                values.addAll(lookupValues);
            }
            if (values.isEmpty()) {
                List<String> byType = service.getValues(categoryCode);
                if (byType != null && !byType.isEmpty()) values.addAll(byType);
            }
        } catch (Exception ignored) {}
        if (values.isEmpty()) {
            values.addAll(fallback);
        }
        String current = box.getValue();
        if (current != null && !current.isBlank() && !values.contains(current)) {
            values.add(current);
        }
        box.setItems(FXCollections.observableArrayList(values));
        if (current != null && !current.isBlank()) {
            box.setValue(current);
        }
    }

    private void populateWhatsappSendersDropdown() {
        if (cmbActiveWhatsappSender == null) return;
        List<String> items = new ArrayList<>();
        try {
            org.example.service.LookupService service = new org.example.service.LookupService();
            List<org.example.model.Lookup> lookups = service.getByCategoryCode("WHATSAPP_SENDER");
            if (lookups == null || lookups.isEmpty()) {
                lookups = service.getByType("WhatsApp");
            }
            if (lookups == null || lookups.isEmpty()) {
                lookups = service.getByType("WHATSAPP_SENDER");
            }
            if (lookups != null) {
                for (var l : lookups) {
                    if (l.isActive() && l.getLookupValue() != null && !l.getLookupValue().isBlank()) {
                        String code = l.getLookupCode() == null ? "" : l.getLookupCode().trim();
                        String val = normalizeTenDigitPhone(l.getLookupValue().trim());
                        String label = code.isBlank() ? val : code + " - " + val;
                        if (!items.contains(label)) items.add(label);
                    }
                }
            }
        } catch (Exception ignored) {}
        cmbActiveWhatsappSender.setItems(FXCollections.observableArrayList(items));
        String saved = ConfigManager.get("whatsapp.active_sender_number", "");
        if (!saved.isBlank()) {
            String normSaved = normalizeTenDigitPhone(saved);
            String match = items.stream().filter(it -> it.contains(normSaved)).findFirst().orElse(normSaved);
            cmbActiveWhatsappSender.setValue(match);
        } else if (!items.isEmpty()) {
            cmbActiveWhatsappSender.getSelectionModel().selectFirst();
        }

        List<String> deptOptions = new ArrayList<>();
        deptOptions.add("⭐ Default (Use Primary Company WhatsApp)");
        deptOptions.addAll(items);

        List<String> quoteOptions = new ArrayList<>();
        quoteOptions.add("⭐ Default (Use Primary Company WhatsApp)");
        quoteOptions.add("🔗 Same as Sales Channel");
        quoteOptions.addAll(items);

        if (cmbWhatsappSalesChannel != null) {
            cmbWhatsappSalesChannel.setItems(FXCollections.observableArrayList(deptOptions));
            String salesVal = ConfigManager.get("whatsapp.channel.sales_name", "⭐ Default (Use Primary Company WhatsApp)");
            cmbWhatsappSalesChannel.setValue(deptOptions.contains(salesVal) ? salesVal : "⭐ Default (Use Primary Company WhatsApp)");
        }
        if (cmbWhatsappPurchaseChannel != null) {
            cmbWhatsappPurchaseChannel.setItems(FXCollections.observableArrayList(deptOptions));
            String purchVal = ConfigManager.get("whatsapp.channel.purchase_name", "⭐ Default (Use Primary Company WhatsApp)");
            cmbWhatsappPurchaseChannel.setValue(deptOptions.contains(purchVal) ? purchVal : "⭐ Default (Use Primary Company WhatsApp)");
        }
        if (cmbWhatsappQuotationChannel != null) {
            cmbWhatsappQuotationChannel.setItems(FXCollections.observableArrayList(quoteOptions));
            String quoteVal = ConfigManager.get("whatsapp.channel.quotation_name", "🔗 Same as Sales Channel");
            cmbWhatsappQuotationChannel.setValue(quoteOptions.contains(quoteVal) ? quoteVal : "🔗 Same as Sales Channel");
        }
    }

    private String normalizeTenDigitPhone(String raw) {
        if (raw == null) return "";
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            return digits.substring(2);
        }
        if (digits.length() == 11 && digits.startsWith("0")) {
            return digits.substring(1);
        }
        return digits;
    }
    private LocalDate parseDate(String value) { return SettingsFieldSupport.parseDate(value); }



    /* =========================================================
       IMAGE UPLOAD ACTIONS
       ========================================================= */

    @FXML
    private void uploadApplicationBrand() {
        selectAndStoreImage(APPLICATION_BRAND_PATH_KEY, "application-brand", imgApplicationBrand, placeholderApplicationBrand, lblApplicationBrandFile, BrandAssetPolicy.Role.APPLICATION_BANNER);
    }

    @FXML
    private void previewApplicationBrand() { previewConfiguredAsset(APPLICATION_BRAND_PATH_KEY, "application branding image"); }

    @FXML
    private void removeApplicationBrand() {
        removeConfiguredAsset(APPLICATION_BRAND_PATH_KEY, imgApplicationBrand, placeholderApplicationBrand, lblApplicationBrandFile);
    }

    @FXML
    private void uploadApplicationMark() {
        selectAndStoreImage(APPLICATION_MARK_PATH_KEY, "application-mark", imgApplicationMark, placeholderApplicationMark, lblApplicationMarkFile, BrandAssetPolicy.Role.APPLICATION_MARK);
    }

    @FXML
    private void previewApplicationMark() { previewConfiguredAsset(APPLICATION_MARK_PATH_KEY, "application mark"); }

    @FXML
    private void removeApplicationMark() {
        removeConfiguredAsset(APPLICATION_MARK_PATH_KEY, imgApplicationMark, placeholderApplicationMark, lblApplicationMarkFile);
    }

    @FXML
    private void uploadApplicationBackground() {
        selectAndStoreImage(APPLICATION_BACKGROUND_PATH_KEY, "application-background", imgApplicationBackground, placeholderApplicationBackground, lblApplicationBackgroundFile, BrandAssetPolicy.Role.PANEL_BACKGROUND);
    }

    @FXML
    private void previewApplicationBackground() { previewConfiguredAsset(APPLICATION_BACKGROUND_PATH_KEY, "screen panel background image"); }

    @FXML
    private void removeApplicationBackground() {
        removeConfiguredAsset(APPLICATION_BACKGROUND_PATH_KEY, imgApplicationBackground, placeholderApplicationBackground, lblApplicationBackgroundFile);
    }

    @FXML
    private void showRefFormatInfoDialog() {
        org.example.util.AppDialogService.info(
            lblActiveRefFormat,
            "Document Reference Formats Guide",
            "Deterministic Auto-Numbering & Supported Tokens",
            "Reference formats control document and entity codes generated across the ERP:\n\n" +
            "• YY-YYYY : Indian Financial Year (e.g. 24-2025)\n" +
            "• YYYY-YYYY : Full Indian Financial Year (e.g. 2024-2025)\n" +
            "• YYYY-YY : Short Indian Financial Year (e.g. 2024-25)\n" +
            "• YY-YY : 2-digit Indian Financial Year (e.g. 24-25)\n" +
            "• DD-MM-YYYY : Indian Calendar Date (Day-Month-Year)\n" +
            "• MM-YYYY : Month and Year\n" +
            "• YYYY : 4-digit Calendar Year\n" +
            "• XXXX : Zero-padded sequence numbers (0001, 0002...)\n\n" +
            "GST Rule 46(b) recommends keeping tax invoice numbers under 16 characters."
        );
    }

    @FXML
    private void handleRefFormatSyncAction() {
        showRefFormatSyncDialog();
    }

    private void showRefFormatSyncDialog() {
        OwnedDialog<ButtonType> dlg = new OwnedDialog<>(lblActiveRefFormat);
        dlg.setTitle("Synchronize Document Reference Formats");
        dlg.setHeaderText("Standardize All 27 Document & Master Reference Formats");
        DialogPane pane = dlg.getDialogPane();
        pane.getStyleClass().addAll("approved-dialog", "erp-screen-root");
        pane.getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        pane.setPrefWidth(760);
        pane.setMinWidth(720);

        VBox root = new VBox(12);
        root.setPadding(new Insets(14));

        Label info = new Label("Select the canonical format scheme to synchronize all 27 reference formats uniformly across Sales, Purchases, Masters, Lookups, and Bank Statements. Existing issued documents remain strictly immutable for statutory compliance.");
        info.setWrapText(true);
        info.getStyleClass().add("muted-label");

        Button btnHowItWorks = new Button("How Reference Synchronization Works", IconFactory.compactIcon("info", 15));
        btnHowItWorks.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnHowItWorks.setOnAction(e -> {
            org.example.util.AppDialogService.info(
                pane,
                "Reference Numbering Guide",
                "How Synchronization & Formats Work",
                "Reference Numbering Configuration Guide:\n\n" +
                "1. Synchronization Scope: When you click 'Synchronize All Formats', all 27 document types (Sales, Purchase, Payments, Bank Statements, Quotations, Returns, Masters) will adopt this exact Scheme, Delimiter, and Sequence Width with their respective module prefixes (e.g. IN, PUR, PRF, BST, QT).\n\n" +
                "2. Statutory Immutability: Any invoices or vouchers already generated and issued remain 100% untouched to ensure statutory and audit compliance.\n\n" +
                "3. GST Compliance: Indian GST Rule 46(b) recommends keeping consecutive invoice numbers under 16 alphanumeric characters.\n\n" +
                "4. Tokens:\n" +
                "   • DD-MM-YYYY : Full calendar date (e.g. 02-11-2026)\n" +
                "   • YY-YYYY : Indian Financial Year (e.g. 26-2027)\n" +
                "   • NONE : Prefix and sequence only (e.g. IN/0001)\n" +
                "   • XXXX / XXXXXX : Configures leading zero padding."
            );
        });

        ComboBox<String> cmbScheme = new ComboBox<>();
        cmbScheme.getItems().addAll(
            "DD-MM-YYYY",
            "DD-YYYY-MM",
            "MM-DD-YYYY",
            "MM-YYYY-DD",
            "YYYY-DD-MM",
            "YYYY-MM-DD",
            "YY-YYYY",
            "YYYY-YY",
            "DD-YYYY",
            "YYYY-DD",
            "MM-YYYY",
            "YYYY-MM",
            "NONE"
        );
        cmbScheme.setValue("DD-MM-YYYY");
        cmbScheme.setMaxWidth(Double.MAX_VALUE);

        ComboBox<String> cmbDelim = new ComboBox<>();
        cmbDelim.getItems().addAll("/", "-", " ");
        cmbDelim.setValue("/");
        cmbDelim.setPrefWidth(120);

        ComboBox<String> cmbSeq = new ComboBox<>();
        cmbSeq.getItems().addAll("XXXX (4 Digits)", "XXXXX (5 Digits)", "XXXXXX (6 Digits)");
        cmbSeq.setValue("XXXX (4 Digits)");
        cmbSeq.setPrefWidth(180);

        Label lblSample = new Label("Preview: IN/01-11-2026/0001");
        lblSample.getStyleClass().add("section-title");
        lblSample.setWrapText(true);
        lblSample.setMaxWidth(Double.MAX_VALUE);

        Runnable updatePreview = () -> {
            String sch = cmbScheme.getValue();
            String del = cmbDelim.getValue();
            String sq = cmbSeq.getValue() != null && cmbSeq.getValue().startsWith("XXXXXX") ? "XXXXXX" : (cmbSeq.getValue() != null && cmbSeq.getValue().startsWith("XXXXX") ? "XXXXX" : "XXXX");
            String fmt = "NONE".equalsIgnoreCase(sch) ? "IN" + del + sq : "IN" + del + sch + del + sq;
            String ex = ReferenceFormatRules.format(fmt, 1, LocalDate.now());
            lblSample.setText("Pattern:  " + fmt + "   \nSample:   " + ex);
        };

        cmbScheme.setOnAction(e -> updatePreview.run());
        cmbDelim.setOnAction(e -> updatePreview.run());
        cmbSeq.setOnAction(e -> updatePreview.run());
        updatePreview.run();

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.add(new Label("Date / Year Scheme:"), 0, 0);
        grid.add(cmbScheme, 1, 0, 2, 1);
        grid.add(new Label("Delimiter:"), 0, 1);
        grid.add(cmbDelim, 1, 1);
        grid.add(new Label("Sequence Width:"), 0, 2);
        grid.add(cmbSeq, 1, 2);
        grid.add(lblSample, 0, 3, 3, 1);

        root.getChildren().addAll(info, btnHowItWorks, grid);
        pane.setContent(root);

        Button btnOk = (Button) pane.lookupButton(ButtonType.OK);
        if (btnOk != null) btnOk.setText("Synchronize All Formats");

        Optional<ButtonType> res = dlg.showAndWait();
        if (res.isPresent() && res.get() == ButtonType.OK) {
            try {
                String sch = cmbScheme.getValue();
                String del = cmbDelim.getValue();
                String sq = cmbSeq.getValue() != null && cmbSeq.getValue().startsWith("XXXXXX") ? "XXXXXX" : (cmbSeq.getValue() != null && cmbSeq.getValue().startsWith("XXXXX") ? "XXXXX" : "XXXX");
                new org.example.api.master.MasterApiClient().syncAllReferenceFormats(sch, del, sq);
                if (lblActiveRefFormat != null) {
                    String fmt = "NONE".equalsIgnoreCase(sch) ? "IN" + del + sq : "IN" + del + sch + del + sq;
                    String ex = ReferenceFormatRules.format(fmt, 1, LocalDate.now());
                    lblActiveRefFormat.setText(fmt + " (e.g., " + ex + ")");
                }
                AppDialogService.success(lblActiveRefFormat, "Synchronization Complete", "Synchronized all 27 reference formats to " + sch + " successfully.");
            } catch (Exception ex) {
                AppDialogService.error(lblActiveRefFormat, "Sync Error", "Reference Synchronization Failed", "Failed to standardize reference formats: " + ex.getMessage());
            }
        }
    }

    private void legacyHandleRefFormatSyncAction() {
        boolean confirmed = org.example.util.AppDialogService.confirm(
            lblActiveRefFormat,
            "Double Confirmation: Reference Format Modification",
            "Review Operational & Statutory Impact",
            "Reconfiguring reference formats impacts ERP sequences:\n\n" +
            "1. Historical Invoices: Existing documents remain unchanged for statutory and tax audit compliance.\n" +
            "2. Next Sequences: Newly created documents will adopt the updated format.\n" +
            "3. Import Templates: Excel templates will reflect the updated format samples.\n" +
            "4. GST Length Limit: Verify that total document number length stays within 16 characters.\n\n" +
            "Do you want to proceed to Master Data Reference Formats to apply changes?",
            "Proceed to Master Data"
        );
        if (confirmed) {
            MasterDataController.requestCategory("REFERENCE_FORMAT");
            DashboardController.navigateFromChildPage("Master Data", "/fxml/pages/Masterdata.fxml");
        }
    }

    @FXML
    private void uploadCompanyLogo() {

        selectAndStoreImage(
            LOGO_PATH_KEY,
            "company-logo",
            imgCompanyLogo,
            placeholderCompanyLogo,
            lblLogoFile,
            BrandAssetPolicy.Role.COMPANY_LOGO
        );
    }

    @FXML
    private void previewCompanyLogo() { previewConfiguredAsset(LOGO_PATH_KEY, "company logo"); }

    @FXML
    private void removeCompanyLogo() {

        removeConfiguredAsset(
            LOGO_PATH_KEY,
            imgCompanyLogo,
            placeholderCompanyLogo,
            lblLogoFile
        );
    }

    @FXML
    private void uploadSignature() {

        selectAndStoreImage(
            SIGNATURE_PATH_KEY,
            "signature",
            imgSignature,
            placeholderSignature,
            lblSignatureFile,
            BrandAssetPolicy.Role.SIGNATURE
        );
    }

    @FXML
    private void previewSignature() { previewConfiguredAsset(SIGNATURE_PATH_KEY, "authorized signature"); }

    @FXML
    private void removeSignature() {

        removeConfiguredAsset(
            SIGNATURE_PATH_KEY,
            imgSignature,
            placeholderSignature,
            lblSignatureFile
        );
    }

    @FXML
    private void uploadPaymentQr() {

        selectAndStoreImage(
            QR_PATH_KEY,
            "payment-qr",
            imgPaymentQr,
            placeholderPaymentQr,
            lblQrFile,
            BrandAssetPolicy.Role.PAYMENT_QR
        );
    }

    @FXML
    private void previewPaymentQr() { previewConfiguredAsset(QR_PATH_KEY, "payment QR image"); }

    @FXML
    private void removePaymentQr() {

        removeConfiguredAsset(
            QR_PATH_KEY,
            imgPaymentQr,
            placeholderPaymentQr,
            lblQrFile
        );
    }
    private void previewConfiguredAsset(String configKey, String label) {
        try {
            PendingAsset pending = pendingAssets.get(configKey);
            if (pending != null) {
                if (pending.remove() || pending.selection() == null) throw new IllegalStateException("No " + label + " is attached in the current unsaved page.");
                if (!Desktop.isDesktopSupported()) throw new IllegalStateException("Preview is not supported on this computer.");
                Desktop.getDesktop().open(pending.selection().path().toFile());
                return;
            }
            SettingsAssetService.openConfigured(configKey, label);
        } catch (Exception error) {
            showError(safeMessage(error));
        }
    }


    private void selectAndStoreImage(
        String configKey,
        String baseName,
        ImageView imageView,
        VBox placeholder,
        Label fileLabel,
        BrandAssetPolicy.Role role
    ) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose Image");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "Image files", "*.png", "*.jpg", "*.jpeg"));

        Window owner = resolveAssetChooserOwner(imageView);
        File selected = chooser.showOpenDialog(owner);
        if (selected == null) return;

        Path selectedPath = selected.toPath().toAbsolutePath().normalize();
        UiTaskExecutor.cancel("settings-asset-store-" + configKey);
        UiTaskExecutor.cancel("settings-asset-stage-" + configKey);
        String taskKey = "settings-asset-inspect-" + configKey;
        UiTaskExecutor.submitLatest(
            taskKey,
            () -> SettingsAssetService.inspect(selectedPath, role),
            selection -> {
                if (selection.inspection().hasWarnings()
                        && !confirmImageWarnings(role, selection.inspection())) {
                    return;
                }
                storeSelectedImageAsync(configKey, baseName, imageView, placeholder,
                        fileLabel, role, selection);
            },
            error -> showError("The image could not be inspected: " + safeMessage(error))
        );
    }

    private void storeSelectedImageAsync(
        String configKey,
        String baseName,
        ImageView imageView,
        VBox placeholder,
        Label fileLabel,
        BrandAssetPolicy.Role role,
        SettingsAssetService.Selection selection
    ) {
        // Stage only. The selected Settings page owns the commit transaction and a different
        // Settings page must never persist this image as a side effect of its Save action.
        String previousConfiguredPath = ConfigManager.get(configKey, "");
        String taskKey = "settings-asset-stage-" + configKey;
        UiTaskExecutor.submitLatest(
            taskKey,
            () -> SettingsAssetService.previewSelection(selection, role),
            preview -> {
                pendingAssets.put(configKey, new PendingAsset(baseName, role, selection, previousConfiguredPath, false));
                ++assetPreviewRevision;
                applyImagePreview(preview.path(), preview.image(), preview.inspection(), imageView, placeholder, fileLabel);
            },
            error -> showError("The image could not be staged: " + safeMessage(error))
        );
    }
    private boolean confirmImageWarnings(BrandAssetPolicy.Role role, BrandAssetPolicy.Inspection inspection) {
        StringBuilder message = new StringBuilder();
        message.append("Image: ").append(inspection.dimensions())
                .append(" • ").append(inspection.ratioLabel()).append("\n\n");
        for (String warning : inspection.warnings()) message.append("• ").append(warning).append("\n");
        message.append("\n").append(BrandAssetPolicy.recommendation(role))
                .append("\n\nUse this image anyway?");
        return new OwnedAlert(
                Alert.AlertType.CONFIRMATION,
                message.toString(),
                ButtonType.YES,
                ButtonType.NO
        ).showAndWait().orElse(ButtonType.NO) == ButtonType.YES;
    }
    private void removeConfiguredAsset(
        String configKey,
        ImageView imageView,
        VBox placeholder,
        Label fileLabel
    ) {

        UiTaskExecutor.cancel("settings-asset-inspect-" + configKey);
        UiTaskExecutor.cancel("settings-asset-store-" + configKey);
        UiTaskExecutor.cancel("settings-asset-stage-" + configKey);

        String configuredPath = ConfigManager.get(configKey, "");
        pendingAssets.put(configKey, new PendingAsset("", null, null, configuredPath, true));

        imageView.setImage(null);

        imageView.setVisible(false);
        imageView.setManaged(false);

        placeholder.setVisible(true);
        placeholder.setManaged(true);

        fileLabel.setText(
            "No image selected"
        );

        // The configured asset is intentionally kept until this page is explicitly saved.
    }

    private void refreshAllAssetPreviewsAsync() {
        long revision = ++assetPreviewRevision;
        List<AssetPreviewRequest> requests = new ArrayList<>();
        if (imgApplicationBrand != null && placeholderApplicationBrand != null && lblApplicationBrandFile != null)
            requests.add(new AssetPreviewRequest(APPLICATION_BRAND_PATH_KEY, imgApplicationBrand, placeholderApplicationBrand, lblApplicationBrandFile, BrandAssetPolicy.Role.APPLICATION_BANNER));
        if (imgApplicationMark != null && placeholderApplicationMark != null && lblApplicationMarkFile != null)
            requests.add(new AssetPreviewRequest(APPLICATION_MARK_PATH_KEY, imgApplicationMark, placeholderApplicationMark, lblApplicationMarkFile, BrandAssetPolicy.Role.APPLICATION_MARK));
        if (imgApplicationBackground != null && placeholderApplicationBackground != null && lblApplicationBackgroundFile != null)
            requests.add(new AssetPreviewRequest(APPLICATION_BACKGROUND_PATH_KEY, imgApplicationBackground, placeholderApplicationBackground, lblApplicationBackgroundFile, BrandAssetPolicy.Role.PANEL_BACKGROUND));
        if (imgCompanyLogo != null && placeholderCompanyLogo != null && lblLogoFile != null)
            requests.add(new AssetPreviewRequest(LOGO_PATH_KEY, imgCompanyLogo, placeholderCompanyLogo, lblLogoFile, BrandAssetPolicy.Role.COMPANY_LOGO));
        if (imgSignature != null && placeholderSignature != null && lblSignatureFile != null)
            requests.add(new AssetPreviewRequest(SIGNATURE_PATH_KEY, imgSignature, placeholderSignature, lblSignatureFile, BrandAssetPolicy.Role.SIGNATURE));
        if (imgPaymentQr != null && placeholderPaymentQr != null && lblQrFile != null)
            requests.add(new AssetPreviewRequest(QR_PATH_KEY, imgPaymentQr, placeholderPaymentQr, lblQrFile, BrandAssetPolicy.Role.PAYMENT_QR));
        if (requests.isEmpty()) return;
        UiTaskExecutor.submitLatest(
            "settings-asset-previews",
            () -> loadAssetPreviews(requests),
            results -> {
                if (revision == assetPreviewRevision) applyAssetPreviews(results);
            },
            error -> PerformanceMonitor.event("background-work-failed", "settings-asset-previews | " + safeMessage(error))
        );
    }

    private List<AssetPreviewResult> loadAssetPreviews(List<AssetPreviewRequest> requests) {
        if (org.example.api.ApiSession.isEstablished()) {
            try {
                org.example.config.SharedAssetBridge.syncAll();
            } catch (Exception ignored) {
                java.lang.System.getLogger("org.example.controller").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored);
            }
        }
        Map<String, AssetPreviewRequest> byKey = new LinkedHashMap<>();
        List<SettingsAssetPreviewLoader.Request> work = new ArrayList<>();
        for (AssetPreviewRequest request : requests) {
            byKey.put(request.configKey(), request);
            work.add(new SettingsAssetPreviewLoader.Request(request.configKey(), request.role()));
        }
        List<AssetPreviewResult> results = new ArrayList<>();
        for (SettingsAssetPreviewLoader.Result loaded : SettingsAssetPreviewLoader.load(work)) {
            AssetPreviewRequest request = byKey.get(loaded.request().configKey());
            SettingsAssetService.Preview preview = loaded.preview();
            results.add(new AssetPreviewResult(request, preview.image(), preview.path(), preview.inspection()));
        }
        return results;
    }


    private void applyAssetPreviews(List<AssetPreviewResult> results) {
        if (results == null) return;
        for (AssetPreviewResult result : results) {
            AssetPreviewRequest request = result.request();
            if (result.image() == null || result.path() == null || result.inspection() == null) {
                clearImagePreview(request.imageView(), request.placeholder(), request.fileLabel());
                continue;
            }
            request.imageView().setImage(result.image());
            request.imageView().setVisible(true);
            request.imageView().setManaged(true);
            request.placeholder().setVisible(false);
            request.placeholder().setManaged(false);
            request.fileLabel().setText(result.path().getFileName() + " • " + result.inspection().dimensions());
        }
    }
    private Window resolveAssetChooserOwner(ImageView imageView) {
        if (imageView != null && imageView.getScene() != null) {
            return imageView.getScene().getWindow();
        }
        if (panelHost != null && panelHost.getScene() != null) {
            return panelHost.getScene().getWindow();
        }
        return null;
    }
    private void applyImagePreview(
        Path path,
        Image image,
        BrandAssetPolicy.Inspection inspection,
        ImageView imageView,
        VBox placeholder,
        Label fileLabel
    ) {
        imageView.setImage(image);
        imageView.setVisible(true);
        imageView.setManaged(true);
        placeholder.setVisible(false);
        placeholder.setManaged(false);
        fileLabel.setText(path.getFileName() + " • " + inspection.dimensions());
    }

    private static String safeMessage(Throwable error) {
        if (error == null) return "unknown error";
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.toString() : message;
    }
private record AssetPreviewRequest(
        String configKey,
        ImageView imageView,
        VBox placeholder,
        Label fileLabel,
        BrandAssetPolicy.Role role
    ) { }

    private record AssetPreviewResult(
        AssetPreviewRequest request,
        Image image,
        Path path,
        BrandAssetPolicy.Inspection inspection
    ) { }
    private void clearImagePreview(ImageView imageView, VBox placeholder, Label fileLabel) {
        imageView.setImage(null);
        imageView.setVisible(false); imageView.setManaged(false);
        placeholder.setVisible(true); placeholder.setManaged(true);
        fileLabel.setText("No image selected");
    }


    /* =========================================================
       TAB NAVIGATION
       ========================================================= */
    private void selectSection(Section section, HBox selectedNavigation, VBox selectedPanel) {
        Section target = section == null ? Section.COMPANY : section;
        if (activeSection != null && target != activeSection && trackedSettingsPanel != null) {
            boolean wasDirty = org.example.navigation.UnsavedChangesManager.hasUnsavedChanges();
            if (!org.example.navigation.UnsavedChangesManager.allowNavigation("Settings — " + saveLabel(target))) {
                return;
            }
            if (wasDirty) {
                revertSection(activeSection);
            }
        }
        activeSection = target;
        if (needsAsyncSectionData(activeSection) && !readySections.contains(activeSection) && !loadingSections.contains(activeSection)) {
            loadSectionDataAsync(activeSection);
        }
        updateSaveButtonLabel();
        boolean emailSection = activeSection == Section.EMAIL;
        if (btnTestEmail != null) {
            btnTestEmail.setVisible(emailSection);
            btnTestEmail.setManaged(emailSection);
        }
        if (btnOpenEmailTemplates != null) {
            btnOpenEmailTemplates.setVisible(emailSection);
            btnOpenEmailTemplates.setManaged(emailSection);
        }
        if (btnOpenWhatsappTemplates != null) {
            boolean waSection = activeSection == Section.WHATSAPP;
            btnOpenWhatsappTemplates.setVisible(waSection);
            btnOpenWhatsappTemplates.setManaged(waSection);
        }
        updateCategoryTabStyles();
        updateSectionReadyState();
        HBox[] navigationItems = {navCompany, navPayment, navInvoice, navNotifications, navEmail, navWorkspace, navUpdates, navModules};
        for (HBox item : navigationItems) if (item != null) item.getStyleClass().remove("settings-navigation-item-selected");
        if (selectedNavigation != null && !selectedNavigation.getStyleClass().contains("settings-navigation-item-selected")) {
            selectedNavigation.getStyleClass().add("settings-navigation-item-selected");
        }
        if (selectedPanel == null || panelHost == null) return;
        selectedPanel.setVisible(true); selectedPanel.setManaged(true);
        if (panelHost.getChildren().size() != 1 || panelHost.getChildren().getFirst() != selectedPanel) panelHost.getChildren().setAll(selectedPanel);
        boolean shortcutMode = selectedPanel == panelShortcuts;
        if (settingsPageHeader != null) { settingsPageHeader.setVisible(!shortcutMode); settingsPageHeader.setManaged(!shortcutMode); }
        if (panelScroll != null) {
            panelScroll.setVbarPolicy(shortcutMode ? ScrollPane.ScrollBarPolicy.NEVER : ScrollPane.ScrollBarPolicy.AS_NEEDED);
            Platform.runLater(() -> panelScroll.setVvalue(0.0));
        }
        if (readySections.contains(activeSection) || !needsAsyncSectionData(activeSection)) {
            Platform.runLater(() -> installSettingsTracker(selectedPanel));
        }
    }

    private void updateCategoryTabStyles() {
        Button[] tabButtons = {btnTabCompany, btnTabPayment, btnTabInvoice, btnTabEmail, btnTabWhatsapp,
                btnTabNotifications, btnTabSecurity, btnTabWorkspace, btnTabShortcuts, btnTabUpdates,
                btnTabModules, btnTabShowcase};
        Section[] sections = {Section.COMPANY, Section.PAYMENT, Section.INVOICE, Section.EMAIL, Section.WHATSAPP,
                Section.NOTIFICATIONS, Section.SECURITY, Section.WORKSPACE, Section.SHORTCUTS, Section.UPDATES,
                Section.MODULES, Section.SHOWCASE};
        for (int i = 0; i < tabButtons.length; i++) {
            Button btn = tabButtons[i];
            if (btn == null) continue;
            boolean permitted = org.example.service.PermissionService.allowedSubSection("SETTINGS", sections[i].name());
            btn.setVisible(permitted);
            btn.setManaged(permitted);
            boolean selected = activeSection == sections[i];
            btn.getStyleClass().remove("settings-tab-selected");
            if (selected) {
                btn.getStyleClass().add("settings-tab-selected");
            }
        }
    }

    private void installSettingsTracker(VBox panel) {
        if (panel == null || panel.getScene() == null) return;
        trackedSettingsPanel = panel;
        org.example.navigation.UnsavedChangesManager.Tracker tracker = org.example.navigation.UnsavedChangesManager.track(
                panel, "Settings — " + saveLabel(activeSection));
        tracker.resetBaseline();
    }

    private void markActiveSettingsClean() {
        if (trackedSettingsPanel != null) org.example.navigation.UnsavedChangesManager.markClean(trackedSettingsPanel);
    }

    private void updateSaveButtonLabel() {
        if (btnSaveSettings == null) return;
        String label = switch (activeSection) {
            case COMPANY -> "Save Company";
            case PAYMENT -> "Save Payment";
            case INVOICE -> "Save Invoice";
            case NOTIFICATIONS -> "Save Notifications";
            case EMAIL -> "Save Email";
            case WHATSAPP -> "Save WhatsApp";
            case SECURITY -> "Save Security";
            case WORKSPACE -> "Save Workspace";
            case SHORTCUTS -> "Save Shortcuts";
            case UPDATES -> "Save Updates";
            case MODULES -> "Save Modules";
            case SHOWCASE -> "Publish Showcase";
        };
        btnSaveSettings.setText(label);
        btnSaveSettings.setAccessibleText(label);
        btnSaveSettings.setTooltip(new Tooltip(label + " only"));
        if (btnSectionGuide != null) {
            btnSectionGuide.setText("");
            btnSectionGuide.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            btnSectionGuide.setTooltip(new Tooltip("Operational guidance for " + saveLabel(activeSection)));
            btnSectionGuide.setAccessibleText("Section Guide");
        }
    }

    private void revertSection(Section section) {
        if (section == null) return;
        Object cleanSnapshot = readSectionSnapshot(section);
        if (cleanSnapshot != null) {
            applySectionSnapshot(section, cleanSnapshot);
        } else {
            revertUnsnapshottedSection(section);
        }
        for (String key : assetKeys(section)) {
            pendingAssets.remove(key);
        }
        if (section == Section.COMPANY || section == Section.PAYMENT || section == Section.INVOICE) {
            refreshAllAssetPreviewsAsync();
        }
    }

    private void revertUnsnapshottedSection(Section section) {
        switch (section) {
            case NOTIFICATIONS -> {
                var prefs = org.example.service.NotificationPreferenceService.current();
                applyNotificationPreferences(prefs);
                if (chkNotifications != null) {
                    chkNotifications.setSelected(prefs.enabled());
                    setNotificationCategoriesDisabled(!prefs.enabled());
                }
            }
            case SHORTCUTS -> initializeShortcutSettings();
            case UPDATES -> {
                if (chkUpdateAtStartup != null) chkUpdateAtStartup.setSelected(Boolean.parseBoolean(ConfigManager.get("update.checkAtStartup", "true")));
                if (chkDownloadInBackground != null) chkDownloadInBackground.setSelected(Boolean.parseBoolean(ConfigManager.get("update.downloadInBackground", "false")));
                refreshUpdateSummary();
            }
            case MODULES -> loadModulesSettings();
            case SHOWCASE -> loadShowcaseData();
            default -> {}
        }
    }

    @FXML private void showCompany() { selectSection(Section.COMPANY, navCompany, ensureSectionLoaded(Section.COMPANY)); }
    @FXML private void showPayment() { selectSection(Section.PAYMENT, navPayment, ensureSectionLoaded(Section.PAYMENT)); }
    @FXML private void showInvoice() { selectSection(Section.INVOICE, navInvoice, ensureSectionLoaded(Section.INVOICE)); }
    @FXML private void showNotifications() { selectSection(Section.NOTIFICATIONS, navNotifications, ensureSectionLoaded(Section.NOTIFICATIONS)); }
    @FXML private void showEmail() { selectSection(Section.EMAIL, navEmail, ensureSectionLoaded(Section.EMAIL)); }
    @FXML private void showWhatsapp() {
        selectSection(Section.WHATSAPP, null, ensureSectionLoaded(Section.WHATSAPP));
        initWhatsappSettings();
        populateWhatsappSendersDropdown();
    }
    @FXML private void showSecurity() {
        selectSection(Section.SECURITY, null, ensureSectionLoaded(Section.SECURITY));
        refreshCloudTelemetry();
    }
    @FXML private void showModules() { selectSection(Section.MODULES, navModules, ensureSectionLoaded(Section.MODULES)); }
    @FXML private void showShowcase() { selectSection(Section.SHOWCASE, null, ensureSectionLoaded(Section.SHOWCASE)); }



    @FXML
    private void showWorkspace() {
        selectSection(Section.WORKSPACE, navWorkspace, ensureSectionLoaded(Section.WORKSPACE));
        refreshWorkspacePanel();
    }

    @FXML
    private void openWorkspaceFolder() {
        try {
            WorkspaceSettingsService.openWorkspaceFolder();
        } catch (Exception exception) {
            showError("The workspace folder could not be opened: " + exception.getMessage());
        }
    }

    @FXML
    private void openDocumentsFolder() {
        try { WorkspaceSettingsService.openDocumentsFolder(); }
        catch (Exception exception) { showError("The Documents folder could not be opened: " + exception.getMessage()); }
    }

    @FXML
    private void openReportsFolder() {
        try { WorkspaceSettingsService.openReportsFolder(); }
        catch (Exception exception) { showError("The Reports folder could not be opened: " + exception.getMessage()); }
    }

    @FXML
    private void openLogsFolder() {
        try { WorkspaceSettingsService.openLogsFolder(); }
        catch (Exception exception) { showError("The Logs folder could not be opened: " + exception.getMessage()); }
    }

    @FXML
    private void openSystemDiagnostics() {
        org.example.util.SystemDiagnosticsDialog.show(panelHost != null ? panelHost : panelScroll);
    }

    @FXML
    private void refreshStorageUsage() {
        refreshCloudTelemetry();
        if (lblStorageTotal == null) return;
        lblStorageTotal.setText("Total managed storage: Loading…");
        UiTaskExecutor.submitLatest("settings-storage-status",
                WorkspaceSettingsService::storageStatus,
                this::applyStorageStatus,
                error -> {
                    lblStorageTotal.setText("Total managed storage: unavailable");
                    if (lblLastCleanup != null) lblLastCleanup.setText("Storage status unavailable: " + safeMessage(error));
                });
    }

    @FXML
    private void previewStorageCleanup() {
        if (!SessionService.isAdmin()) { warn("Storage cleanup can be previewed only by an administrator."); return; }
        UiTaskExecutor.submitAction("settings-storage-cleanup-preview",
                () -> {
                    var server = WorkspaceSettingsService.previewCleanup();
                    var local = WorkspaceSettingsService.previewLocalCleanup(null);
                    return new Object[]{server, local};
                },
                pair -> {
                    var result = (org.example.api.storage.StorageApiClient.CleanupResult) pair[0];
                    var local = (org.example.service.LocalClientStorageCleaner.LocalCleanupResult) pair[1];
                    StringBuilder msg = new StringBuilder();
                    msg.append("Server (Oracle VM / Active Server):\n")
                            .append("• Files eligible for deletion: ").append(result.filesDeleted()).append("\n")
                            .append("• Log files eligible for compression: ").append(result.filesCompressed()).append("\n")
                            .append("• Potential space recovery: ").append(formatBytes(result.bytesReclaimed()));
                    if (local.executed()) {
                        msg.append("\n\nThis PC (SharedClient Local Cache):\n")
                                .append("• Files eligible for deletion: ").append(local.filesDeleted()).append("\n")
                                .append("• Log files eligible for compression: ").append(local.filesCompressed()).append("\n")
                                .append("• Potential space recovery: ").append(formatBytes(local.bytesReclaimed()));
                    }
                    msg.append("\n\nDocuments, attachments, backups, Config and database files are strictly protected.");
                    OwnedAlert alert = new OwnedAlert(Alert.AlertType.INFORMATION, msg.toString(), ButtonType.OK);
                    alert.setHeaderText("Safe storage cleanup preview");
                    alert.showAndWait();
                },
                error -> showError("Cleanup preview failed: " + safeMessage(error)));
    }

    @FXML
    private void cleanStorageNow() {
        if (!SessionService.isAdmin()) { warn("Storage cleanup can be run only by an administrator."); return; }
        UiTaskExecutor.submitAction("settings-storage-cleanup-confirm-preview",
                () -> {
                    var server = WorkspaceSettingsService.previewCleanup();
                    var local = WorkspaceSettingsService.previewLocalCleanup(null);
                    return new Object[]{server, local};
                },
                pair -> {
                    var preview = (org.example.api.storage.StorageApiClient.CleanupResult) pair[0];
                    var localPreview = (org.example.service.LocalClientStorageCleaner.LocalCleanupResult) pair[1];
                    int totalFiles = preview.filesDeleted() + (localPreview.executed() ? localPreview.filesDeleted() : 0);
                    int totalCompressed = preview.filesCompressed() + (localPreview.executed() ? localPreview.filesCompressed() : 0);
                    long totalBytes = preview.bytesReclaimed() + (localPreview.executed() ? localPreview.bytesReclaimed() : 0);
                    ButtonType clean = new ButtonType("Clean Now", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
                    OwnedAlert confirm = new OwnedAlert(Alert.AlertType.CONFIRMATION,
                            "The current retention policy makes " + totalFiles + " files eligible for deletion"
                                    + (totalCompressed > 0 ? " and " + totalCompressed + " old logs eligible for compression" : "")
                                    + (localPreview.executed() ? " (across Server + This PC SharedClient)" : "")
                                    + ".\n\nEstimated space recovery: " + formatBytes(totalBytes)
                                    + "\n\nInvoices, attachments, payment proofs, backups, Config and database records will NOT be touched.",
                            ButtonType.CANCEL, clean);
                    confirm.setHeaderText("Run safe workspace cleanup?");
                    if (confirm.showAndWait().orElse(ButtonType.CANCEL) != clean) return;
                    UiTaskExecutor.submitAction("settings-storage-cleanup-run",
                            () -> {
                                var serverRes = WorkspaceSettingsService.cleanNow();
                                var localRes = WorkspaceSettingsService.cleanLocalNow(null);
                                return new Object[]{serverRes, localRes};
                            },
                            resPair -> {
                                var result = (org.example.api.storage.StorageApiClient.CleanupResult) resPair[0];
                                var localResult = (org.example.service.LocalClientStorageCleaner.LocalCleanupResult) resPair[1];
                                String summary = localResult.executed()
                                        ? "Server: " + result.summary() + "\n" + localResult.summary()
                                        : result.summary();
                                org.example.util.AppDialogService.success(panelWorkspace, "Storage cleanup completed", summary);
                                refreshStorageUsage();
                            },
                            error -> showError("Storage cleanup failed: " + safeMessage(error)));
                },
                error -> showError("Cleanup preview failed: " + safeMessage(error)));
    }

    @FXML
    private void exportDiagnostics() {
        try {
            Path bundle = WorkspaceSettingsService.exportDiagnostics();
            new OwnedAlert(Alert.AlertType.INFORMATION,
                    "Diagnostic package created successfully.\n\n" + bundle +
                    "\n\nIt contains version/runtime information and recent logs only; database and business documents are not included.",
                    ButtonType.OK).showAndWait();
        } catch (Exception exception) {
            showError("The diagnostic package could not be created: " + exception.getMessage());
        }
    }

    @FXML
    private void selectExistingWorkspace() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Existing " + org.example.service.BrandingService.applicationName() + " Workspace");
        try {
            File current = WorkspaceManager.getWorkspaceRoot().toFile();
            if (current.isDirectory()) chooser.setInitialDirectory(current);
        } catch (Exception ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
        File selected = chooser.showDialog(panelWorkspace.getScene().getWindow());
        if (selected == null) return;

        Path chosen = selected.toPath().toAbsolutePath().normalize();
        Path current = WorkspaceManager.getWorkspaceRoot().toAbsolutePath().normalize();
        if (chosen.equals(current)) {
            org.example.util.AppDialogService.info(panelWorkspace, "Workspace unchanged",
                    "The selected folder is already the active application workspace.");
            return;
        }

        WorkspaceManager.ExistingWorkspaceInspection inspection = WorkspaceSettingsService.inspectExisting(chosen);
        if (!inspection.valid()) {
            showError(inspection.message());
            return;
        }

        ButtonType switchWorkspace = new ButtonType("Switch Workspace", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        OwnedAlert confirmation = new OwnedAlert(Alert.AlertType.CONFIRMATION,
                "Current workspace:\n" + current +
                "\n\nSelected existing workspace:\n" + inspection.root() +
                "\n\n" + org.example.service.BrandingService.applicationName() + " will validate and save this existing workspace without copying or overwriting its business data. " +
                "The application will then close so every database connection, service and screen can reopen cleanly against the selected workspace.",
                ButtonType.CANCEL, switchWorkspace);
        confirmation.setHeaderText("Switch to existing workspace?");
        if (confirmation.showAndWait().orElse(ButtonType.CANCEL) != switchWorkspace) return;

        try {
            WorkspaceSettingsService.configureExisting(inspection.root());
            lblWorkspacePath.setText(inspection.root().toString());
            lblWorkspaceStatus.setText("Existing workspace selected. Reopen " + org.example.service.BrandingService.applicationName() + " to connect using this workspace.");
            lblWorkspaceStatus.getStyleClass().removeAll("workspace-status-ok", "workspace-status-warning");
            lblWorkspaceStatus.getStyleClass().add("workspace-status-warning");
            OwnedAlert done = new OwnedAlert(Alert.AlertType.INFORMATION,
                    "The existing workspace has been selected successfully.\n\n" + org.example.service.BrandingService.applicationName() + " will close now. Reopen the application to start with:\n" + inspection.root(),
                    ButtonType.OK);
            done.setHeaderText("Workspace selected");
            done.showAndWait();
            Platform.exit();
        } catch (Exception exception) {
            showError("The existing workspace could not be selected: " + exception.getMessage());
        }
    }

    @FXML
    private void moveWorkspace() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose New Application Workspace");
        File selected = chooser.showDialog(panelWorkspace.getScene().getWindow());
        if (selected == null) return;
        try {
            WorkspaceSettingsService.stageMove(selected.toPath());
            lblWorkspaceStatus.setText("Move scheduled. Close and reopen " + org.example.service.BrandingService.applicationName() + " to copy and verify the workspace. The current workspace will be retained as a recovery copy.");
            lblWorkspaceStatus.getStyleClass().removeAll("workspace-status-ok", "workspace-status-warning");
            lblWorkspaceStatus.getStyleClass().add("workspace-status-warning");
            new OwnedAlert(Alert.AlertType.INFORMATION,
                    "The workspace move is scheduled for the next application start.\n\n" +
                    org.example.service.BrandingService.applicationName() + " will copy the workspace while managed services are stopped, verify the destination, and retain the current workspace as a safety copy.",
                    ButtonType.OK).showAndWait();
        } catch (Exception exception) {
            showError("The workspace move could not be scheduled: " + exception.getMessage());
        }
    }

    private void refreshWorkspacePanel() {
        if (lblWorkspacePath == null || lblWorkspaceStatus == null) return;
        WorkspaceSettingsService.Status workspace = WorkspaceSettingsService.status();
        boolean managedShared = ConfigManager.isSharedClient() && WorkspaceManager.isManagedSharedClientWorkspace();
        lblWorkspacePath.setText(managedShared ? "Application-managed shared-client storage" : workspace.root().toString());
        boolean pending = workspace.pendingMove();
        lblWorkspaceStatus.setText(managedShared
                ? "Business data, documents and backups are on the company server. This local folder is only for client configuration, logs, cache and temporary files."
                : pending
                ? "A workspace move is pending and will run before the database opens on the next start."
                : "Workspace is available and writable. Application updates do not replace this folder.");
        lblWorkspaceStatus.getStyleClass().removeAll("workspace-status-ok", "workspace-status-warning");
        lblWorkspaceStatus.getStyleClass().add(pending ? "workspace-status-warning" : "workspace-status-ok");
    }

    private void loadStorageRetentionSettings() {
        if (txtLogRetentionDays == null) return;
        try {
            var support = new org.example.api.support.SupportApiClient();
            txtLogRetentionDays.setText(support.setting("storage.logs.retentionDays", "30"));
            txtReportRetentionDays.setText(support.setting("storage.reports.retentionDays", "365"));
            txtExportRetentionDays.setText(support.setting("storage.exports.retentionDays", "90"));
            txtDiagnosticRetentionDays.setText(support.setting("storage.diagnostics.retentionDays", "30"));
            txtImportResultRetentionDays.setText(support.setting("storage.importResults.retentionDays", "90"));
            txtTempRetentionDays.setText(support.setting("storage.temp.retentionDays", "7"));
            chkCompressOldLogs.setSelected(Boolean.parseBoolean(support.setting("storage.logs.compress", "true")));
        } catch (Exception error) {
            if (lblLastCleanup != null) lblLastCleanup.setText("Retention policy could not be loaded: " + safeMessage(error));
        }
    }

    private void saveStorageRetentionSettings() {
        if (txtLogRetentionDays == null || !SessionService.isAdmin()) return;
        java.util.Map<String,String> values = new java.util.LinkedHashMap<>();
        values.put("storage.logs.retentionDays", Integer.toString(retentionDays(txtLogRetentionDays, "Logs", 1, 3650)));
        values.put("storage.reports.retentionDays", Integer.toString(retentionDays(txtReportRetentionDays, "Reports", 1, 3650)));
        values.put("storage.exports.retentionDays", Integer.toString(retentionDays(txtExportRetentionDays, "Exports", 1, 3650)));
        values.put("storage.diagnostics.retentionDays", Integer.toString(retentionDays(txtDiagnosticRetentionDays, "Diagnostic ZIPs", 1, 3650)));
        values.put("storage.importResults.retentionDays", Integer.toString(retentionDays(txtImportResultRetentionDays, "Import results", 1, 3650)));
        values.put("storage.temp.retentionDays", Integer.toString(retentionDays(txtTempRetentionDays, "Temporary files", 1, 365)));
        values.put("storage.logs.compress", Boolean.toString(chkCompressOldLogs != null && chkCompressOldLogs.isSelected()));
        new org.example.api.support.SupportApiClient().setSettings(values);
    }

    private void configureRetentionInputs() {
        configureRetentionInput(txtLogRetentionDays, "1–3650 days");
        configureRetentionInput(txtReportRetentionDays, "1–3650 days");
        configureRetentionInput(txtExportRetentionDays, "1–3650 days");
        configureRetentionInput(txtDiagnosticRetentionDays, "1–3650 days");
        configureRetentionInput(txtImportResultRetentionDays, "1–3650 days");
        configureRetentionInput(txtTempRetentionDays, "1–365 days");
    }

    private static void configureRetentionInput(TextField field, String help) {
        if (field == null || field.getTextFormatter() != null) return;
        field.setTextFormatter(new TextFormatter<String>(change -> change.getControlNewText().matches("\\d{0,4}") ? change : null));
        field.setTooltip(new Tooltip(help));
    }

    private static int retentionDays(TextField field, String label, int min, int max) {
        try {
            int value = Integer.parseInt(field.getText().trim());
            if (value < min || value > max) throw new NumberFormatException();
            return value;
        } catch (Exception error) {
            throw new IllegalArgumentException(label + " retention must be between " + min + " and " + max + " days.");
        }
    }

    private void applyStorageStatus(org.example.api.storage.StorageApiClient.Status status) {
        if (status == null) return;
        if (lblStorageDocuments != null) lblStorageDocuments.setText(formatBytes(status.documentsBytes()));
        if (lblStorageAttachments != null) lblStorageAttachments.setText(formatBytes(status.attachmentsBytes()));
        if (lblStorageReportsExports != null) lblStorageReportsExports.setText(formatBytes(status.reportsBytes() + status.exportsBytes()));
        if (lblStorageLogsTemp != null) lblStorageLogsTemp.setText(formatBytes(status.logsBytes() + status.tempBytes()));
        if (lblStorageBackups != null) lblStorageBackups.setText(formatBytes(status.backupsBytes()));
        if (lblStorageLocalClient != null) {
            if (ConfigManager.isSharedClient()) {
                lblStorageLocalClient.setText("Measuring…");
                UiTaskExecutor.submitLatest("settings-local-storage-usage",
                        WorkspaceSettingsService::localStorageUsage,
                        local -> lblStorageLocalClient.setText(formatBytes(local.totalOperationalBytes()) + " (Exports/Logs/Temp)"),
                        err -> lblStorageLocalClient.setText("Unavailable"));
            } else {
                lblStorageLocalClient.setText("Shared with Server (Local)");
            }
        }
        if (lblStorageTotal != null) lblStorageTotal.setText("Total managed storage: " + formatBytes(status.totalManagedBytes()));
        if (lblLastCleanup != null) {
            String when = status.lastCleanupAt() == null || status.lastCleanupAt().isBlank() ? "Never run" : status.lastCleanupAt();
            lblLastCleanup.setText("Last cleanup: " + when + " • " + (status.lastCleanupSummary() == null ? "" : status.lastCleanupSummary()));
        }
    }

    @FXML
    private void refreshCloudTelemetry() {
        if (!SessionService.isAdmin()) return;
        if (btnRefreshTelemetry != null) btnRefreshTelemetry.setDisable(true);
        UiTaskExecutor.submitAction(
            "fetch-cloud-telemetry",
            () -> new org.example.api.system.ServerTelemetryApiClient().getTelemetry(),
            telemetry -> {
                if (btnRefreshTelemetry != null) btnRefreshTelemetry.setDisable(false);
                applyCloudTelemetry(telemetry);
            },
            err -> {
                if (btnRefreshTelemetry != null) btnRefreshTelemetry.setDisable(false);
                if (lblTelemetryStatusBadge != null) {
                    lblTelemetryStatusBadge.setText("🔴 SERVER UNREACHABLE");
                    lblTelemetryStatusBadge.getStyleClass().removeAll("telemetry-badge-healthy", "telemetry-badge-warning", "telemetry-badge-critical");
                    lblTelemetryStatusBadge.getStyleClass().add("telemetry-badge-critical");
                }
            }
        );
    }

    private void applyCloudTelemetry(org.example.api.system.ServerTelemetryApiClient.TelemetryDto t) {
        if (t == null) return;
        if (lblTelemetryTargetBadge != null) {
            lblTelemetryTargetBadge.setText("[ " + t.environment() + " - " + t.serverIp() + " ]");
        }
        if (lblTelemetryStatusBadge != null) {
            lblTelemetryStatusBadge.getStyleClass().removeAll("telemetry-badge-healthy", "telemetry-badge-warning", "telemetry-badge-critical");
            if ("CRITICAL".equalsIgnoreCase(t.status())) {
                lblTelemetryStatusBadge.setText("🔴 CRITICAL HEADROOM");
                lblTelemetryStatusBadge.getStyleClass().add("telemetry-badge-critical");
            } else if ("WARNING".equalsIgnoreCase(t.status())) {
                lblTelemetryStatusBadge.setText("🟡 WARNING ELEVATED");
                lblTelemetryStatusBadge.getStyleClass().add("telemetry-badge-warning");
            } else {
                lblTelemetryStatusBadge.setText("🟢 NORMAL & HEALTHY");
                lblTelemetryStatusBadge.getStyleClass().add("telemetry-badge-healthy");
            }
        }

        // Disk metrics
        if (pbTelemetryDisk != null) {
            pbTelemetryDisk.setProgress(Math.min(1.0, Math.max(0.0, t.diskUsagePercent() / 100.0)));
            pbTelemetryDisk.getStyleClass().removeAll("telemetry-bar-healthy", "telemetry-bar-warning", "telemetry-bar-critical");
            if (t.diskUsagePercent() >= 85.0) pbTelemetryDisk.getStyleClass().add("telemetry-bar-critical");
            else if (t.diskUsagePercent() >= 75.0) pbTelemetryDisk.getStyleClass().add("telemetry-bar-warning");
            else pbTelemetryDisk.getStyleClass().add("telemetry-bar-healthy");
        }
        if (lblTelemetryDiskUsage != null) {
            lblTelemetryDiskUsage.setText(String.format(java.util.Locale.ROOT, "%.1f%% Used", t.diskUsagePercent()));
        }
        long totalDiskGb = t.totalDiskBytes() / (1024 * 1024 * 1024);
        long freeDiskGb = t.freeDiskBytes() / (1024 * 1024 * 1024);
        long usedDiskGb = Math.max(0, (t.totalDiskBytes() - t.freeDiskBytes()) / (1024 * 1024 * 1024));
        double freePercent = Math.max(0.0, 100.0 - t.diskUsagePercent());
        if (lblTelemetryDiskTotal != null) lblTelemetryDiskTotal.setText("Total: " + totalDiskGb + " GB");
        if (lblTelemetryDiskFree != null) lblTelemetryDiskFree.setText(String.format(java.util.Locale.ROOT, "Free: %d GB (%.0f%%)", freeDiskGb, freePercent));
        if (lblTelemetryDiskUsed != null) lblTelemetryDiskUsed.setText(String.format(java.util.Locale.ROOT, "Used: %d GB (%.1f%%)", usedDiskGb, t.diskUsagePercent()));

        // RAM metrics
        if (pbTelemetryRam != null) {
            pbTelemetryRam.setProgress(Math.min(1.0, Math.max(0.0, t.ramUsagePercent() / 100.0)));
            pbTelemetryRam.getStyleClass().removeAll("telemetry-bar-healthy", "telemetry-bar-warning", "telemetry-bar-critical");
            if (t.ramUsagePercent() >= 92.0) pbTelemetryRam.getStyleClass().add("telemetry-bar-critical");
            else if (t.ramUsagePercent() >= 85.0) pbTelemetryRam.getStyleClass().add("telemetry-bar-warning");
            else pbTelemetryRam.getStyleClass().add("telemetry-bar-healthy");
        }
        if (lblTelemetryRamUsage != null) {
            lblTelemetryRamUsage.setText(String.format(java.util.Locale.ROOT, "%.1f%% Used", t.ramUsagePercent()));
        }
        double totalRamGib = (double) t.totalRamBytes() / (1024.0 * 1024.0 * 1024.0);
        double availRamGib = (double) t.availableRamBytes() / (1024.0 * 1024.0 * 1024.0);
        double activeRamGib = Math.max(0.0, (double) (t.totalRamBytes() - t.availableRamBytes()) / (1024.0 * 1024.0 * 1024.0));
        double availPercent = Math.max(0.0, 100.0 - t.ramUsagePercent());
        if (lblTelemetryRamTotal != null) lblTelemetryRamTotal.setText(String.format(java.util.Locale.ROOT, "Shape Total: %.1f GiB", totalRamGib));
        if (lblTelemetryRamAvailable != null) lblTelemetryRamAvailable.setText(String.format(java.util.Locale.ROOT, "Available: %.1f GiB (%.0f%%)", availRamGib, availPercent));
        if (lblTelemetryRamActive != null) lblTelemetryRamActive.setText(String.format(java.util.Locale.ROOT, "Active: %.1f GiB (%.1f%%)", activeRamGib, t.ramUsagePercent()));
    }

    private static String formatBytes(long bytes) {
        double value = Math.max(0, bytes);
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int unit = 0;
        while (value >= 1024.0 && unit < units.length - 1) { value /= 1024.0; unit++; }
        return unit == 0 ? String.format(Locale.ROOT, "%.0f %s", value, units[unit])
                : String.format(Locale.ROOT, "%.1f %s", value, units[unit]);
    }

    @FXML
    private void showShortcuts() {
        selectSection(Section.SHORTCUTS, null, ensureSectionLoaded(Section.SHORTCUTS));
        refreshShortcutValidation();
    }

    @FXML
    private void resetAllShortcuts() {
        ensureSectionLoaded(Section.SHORTCUTS);
        for (Action action : SettingsShortcutSupport.managerActions()) {
            shortcutDraftValues.put(action, action.defaultBinding());
            shortcutDraftScopes.put(action, action.scope());
            ShortcutRegistry.saveOptions(action, action.scope(), false,
                    action == Action.EDIT_CURRENT || action == Action.OPEN_SELECTED || action == Action.DELETE_SELECTED);
        }
        ShortcutRegistry.saveActions(shortcutManagerDraft(), shortcutManagerScopeDraft(), SettingsShortcutSupport.managerActions());
        refreshShortcutWorkspace();
        if (selectedShortcutAction != null) openShortcutEditor(selectedShortcutAction);
        org.example.util.AppDialogService.success(panelHost, "Shortcuts reset", "All keyboard shortcuts were restored to product defaults.");
    }

    @FXML
    private void showUpdates() {
        selectSection(Section.UPDATES, navUpdates, ensureSectionLoaded(Section.UPDATES));
        refreshUpdateSummary();
    }

    private void refreshUpdateSummary() {
        if (lblCurrentVersion != null) lblCurrentVersion.setText(BuildInfo.version());
        if (lblCurrentBuild != null) {
            String revision = BuildInfo.buildRevision();
            lblCurrentBuild.setText("Build " + (revision.isBlank() ? BuildInfo.version() : revision));
        }
        if (lblLatestVersion != null) lblLatestVersion.setText(org.example.update.UpdateState.latestVersionDisplay());
        if (lblUpdateStatus != null) lblUpdateStatus.setText(org.example.update.UpdateState.statusText());
        if (lblLastChecked != null) {
            String stamp = org.example.update.UpdateState.lastRefreshFailed()
                    ? org.example.update.UpdateState.lastCheckAttempt()
                    : ConfigManager.get("update.lastChecked", "");
            lblLastChecked.setText(formatUpdateTimestamp(stamp));
        }
    }

    @FXML
    private void checkForUpdates() {
        org.example.service.PermissionService.require("APPLICATION_UPDATES.CHECK", "check for application updates");
        saveUpdateSettings();
        UpdateDialogs.checkForUpdates(panelUpdates.getScene().getWindow(), false, this::refreshUpdateSummary);
    }

    @FXML
    private void showWhatsNew() {
        UpdateDialogs.showWhatsNew(panelUpdates.getScene().getWindow());
    }

    @FXML
    private void viewUpdateHistory() {
        UpdateDialogs.showHistory(panelUpdates.getScene().getWindow());
    }

    @FXML
    private void installOfflineUpdate() {
        org.example.service.PermissionService.require("APPLICATION_UPDATES.INSTALL", "install an application update");
        saveUpdateSettings();
        UpdateDialogs.showOfflineUpdate(panelUpdates.getScene().getWindow());
    }

    @FXML
    private void showSystemHealth() {
        UpdateDialogs.showSystemHealth(panelUpdates.getScene().getWindow());
    }

    @FXML
    private void showLicenseRenewalDialog() {
        LicenseRenewalDialogController.show(panelUpdates != null && panelUpdates.getScene() != null ? panelUpdates.getScene().getWindow() : null);
    }

    private void putSetting(String key, String value) {
        if (batchingSettingsSave) ConfigManager.setWithoutSaving(key, value);
        else ConfigManager.set(key, value);
    }

    private void initializeShortcutSettings() {
        if (panelShortcuts == null || txtShortcutSearch == null || lstShortcutActions == null || cmbShortcutAction == null) return;

        shortcutDraftValues.clear();
        shortcutDraftScopes.clear();
        for (Action action : ShortcutRegistry.actions()) {
            shortcutDraftValues.put(action, ShortcutRegistry.configuredBinding(action));
            shortcutDraftScopes.put(action, ShortcutRegistry.configuredScope(action));
        }

        installShortcutIcons();
        configureShortcutActionConverter();
        configureShortcutList();

        shortcutUiLoading = true;
        cmbShortcutAction.setItems(FXCollections.observableArrayList(SettingsShortcutSupport.managerActions()));
        cmbShortcutScope.setItems(FXCollections.observableArrayList(
                java.util.Arrays.stream(ShortcutRegistry.Scope.values()).map(ShortcutRegistry.Scope::label).toList()));
        shortcutUiLoading = false;

        if (!Boolean.TRUE.equals(panelShortcuts.getProperties().get("dse.shortcut-manager.listeners"))) {
            panelShortcuts.getProperties().put("dse.shortcut-manager.listeners", Boolean.TRUE);
            txtShortcutSearch.textProperty().addListener((obs, oldValue, value) -> refreshShortcutWorkspace());
            lstShortcutActions.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, value) -> {
                if (!shortcutUiLoading && value != null && value != selectedShortcutAction) {
                    selectedShortcutAction = value;
                }
            });
            cmbShortcutAction.valueProperty().addListener((obs, oldValue, value) -> {
                if (!shortcutUiLoading && value != null && value != selectedShortcutAction) {
                    shortcutCategoryFilter = SettingsShortcutSupport.category(value);
                    refreshShortcutCategoryButtons();
                    openShortcutEditor(value);
                    refreshShortcutWorkspace();
                }
            });
            cmbShortcutScope.valueProperty().addListener((obs, oldValue, value) -> {
                if (!shortcutUiLoading && selectedShortcutAction != null) {
                    ShortcutRegistry.Scope scope = SettingsShortcutSupport.scopeFromLabel(value, selectedShortcutAction.scope());
                    if (lblShortcutScopeHint != null) lblShortcutScopeHint.setText(SettingsShortcutSupport.scopeHint(scope));
                    refreshSelectedShortcutConflict();
                }
            });
            chkShortcutActive.selectedProperty().addListener((obs, oldValue, active) -> {
                chkShortcutActive.setAlignment(active ? javafx.geometry.Pos.CENTER_RIGHT : javafx.geometry.Pos.CENTER_LEFT);
                if (!shortcutUiLoading) refreshSelectedShortcutConflict();
            });
            txtShortcutKeys.getProperties().put("dse.shortcut-capture", Boolean.TRUE);
            txtShortcutKeys.setOnMouseClicked(event -> focusShortcutCapture());
            txtShortcutKeys.setOnKeyPressed(this::captureShortcutDraft);
        }

        if (selectedShortcutAction == null || !SettingsShortcutSupport.managerActions().contains(selectedShortcutAction)) {
            selectedShortcutAction = SettingsShortcutSupport.managerActions().stream()
                    .filter(action -> "Application Actions".equals(SettingsShortcutSupport.category(action)))
                    .findFirst().orElse(SettingsShortcutSupport.managerActions().stream().findFirst().orElse(Action.SAVE_CURRENT));
        }
        shortcutCategoryFilter = SettingsShortcutSupport.category(selectedShortcutAction);
        refreshShortcutCategoryButtons();
        refreshShortcutWorkspace();
        openShortcutEditor(selectedShortcutAction);
    }

    private void installShortcutIcons() {
        setShortcutIcon(shortcutHeaderIcon, "adjust", 22);
        setShortcutIcon(shortcutDrawerIcon, "edit", 20);
        setShortcutIcon(shortcutKpiTotalIcon, "document", 20);
        setShortcutIcon(shortcutKpiCustomIcon, "edit", 20);
        setShortcutIcon(shortcutKpiConflictIcon, "warning", 20);
        setShortcutIcon(shortcutKpiCategoryIcon, "category", 20);
    }

    private void setShortcutIcon(StackPane target, String semantic, double size) {
        if (target == null) return;
        var icon = IconFactory.icon(semantic, size);
        icon.getProperties().put("erp-icon-preserve", true);
        target.getChildren().setAll(icon);
    }

    private void configureShortcutActionConverter() {
        if (cmbShortcutAction == null || !org.example.util.SearchableComboBoxHelper.isJavaFxDefaultConverter(cmbShortcutAction.getConverter())) return;
        cmbShortcutAction.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Action action) {
                return action == null ? "" : action.label();
            }
            @Override public Action fromString(String value) {
                if (value != null && !value.isBlank()) {
                    String trimmed = value.trim();
                    for (Action item : cmbShortcutAction.getItems()) {
                        if (item != null && item.label().equalsIgnoreCase(trimmed)) {
                            return item;
                        }
                    }
                }
                return cmbShortcutAction.getValue();
            }
        });
    }

    private void configureShortcutList() {
        if (lstShortcutActions == null || lstShortcutActions.getCellFactory() != null) return;
        lstShortcutActions.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(Action action, boolean empty) {
                super.updateItem(action, empty);
                if (empty || action == null) { setText(null); setGraphic(null); return; }

                StackPane iconBox = new StackPane();
                iconBox.getStyleClass().add("shortcut-list-icon");
                var icon = IconFactory.icon(SettingsShortcutSupport.categoryIcon(SettingsShortcutSupport.category(action)), 16);
                icon.getProperties().put("erp-icon-preserve", true);
                iconBox.getChildren().setAll(icon);

                Label name = new Label(action.label());
                name.getStyleClass().add("shortcut-list-name");
                Label category = new Label(SettingsShortcutSupport.description(action));
                category.getStyleClass().add("shortcut-list-category");
                category.setWrapText(true);
                VBox labels = new VBox(2, name, category);
                HBox.setHgrow(labels, javafx.scene.layout.Priority.ALWAYS);

                ShortcutRegistry.Scope configuredScope = shortcutDraftScopes.getOrDefault(action, ShortcutRegistry.configuredScope(action));
                Label scope = new Label(configuredScope.label());
                scope.getStyleClass().add("shortcut-scope-badge");
                scope.setPrefWidth(140);
                scope.setAlignment(javafx.geometry.Pos.CENTER);

                String raw = shortcutDraftValues.getOrDefault(action, ShortcutRegistry.configuredBinding(action));
                boolean active = raw != null && !raw.isBlank();

                Button keycap = new Button();
                if (active) {
                    keycap.setText("⌨ " + SettingsShortcutSupport.display(raw));
                    keycap.getStyleClass().addAll("shortcut-key-badge", "keyboard-keycap", "shortcut-key-assigned-btn");
                } else {
                    keycap.setText("+ Assign Key");
                    keycap.getStyleClass().addAll("shortcut-key-badge", "keyboard-keycap", "shortcut-key-unassigned-btn");
                }
                keycap.setPrefWidth(160);
                keycap.setAlignment(javafx.geometry.Pos.CENTER);
                keycap.setTooltip(new Tooltip(active ? "Click to change key assignment" : "Click to record and assign a shortcut key"));
                keycap.setOnAction(e -> {
                    e.consume();
                    promptKeyCapture(action);
                });

                ToggleButton toggle = new ToggleButton(active ? "ON" : "OFF");
                toggle.setSelected(active);
                toggle.getStyleClass().addAll("toggle-button", "apple-toggle-switch", "ios-toggle-switch");
                toggle.setPrefWidth(90);
                toggle.setAlignment(javafx.geometry.Pos.CENTER);
                toggle.setOnAction(e -> {
                    e.consume();
                    boolean newActive = toggle.isSelected();
                    toggle.setText(newActive ? "ON" : "OFF");
                    toggleShortcutActive(action, newActive);
                });

                Button btnReset = new Button();
                btnReset.setGraphic(IconFactory.compactIcon("refresh", 13));
                btnReset.getStyleClass().addAll("approved-button", "approved-secondary-button", "icon-button");
                btnReset.setTooltip(new Tooltip("Reset to default (" + SettingsShortcutSupport.display(action.defaultBinding()) + ")"));
                btnReset.setPrefWidth(46);
                btnReset.setOnAction(e -> {
                    e.consume();
                    resetShortcutToDefault(action);
                });

                HBox row = new HBox(12, iconBox, labels, scope, keycap, toggle, btnReset);
                row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
                row.getStyleClass().add("shortcut-list-row");
                setText(null);
                setGraphic(row);
            }
        });
    }

    private void toggleShortcutActive(Action action, boolean active) {
        if (action == null) return;
        String newBinding;
        if (active) {
            String existing = shortcutDraftValues.get(action);
            if (existing != null && !existing.isBlank()) {
                newBinding = existing;
            } else {
                newBinding = action.defaultBinding();
            }
            if (newBinding == null || newBinding.isBlank()) {
                promptKeyCapture(action);
                return;
            }
        } else {
            newBinding = "";
        }

        shortcutDraftValues.put(action, newBinding);
        ShortcutRegistry.Scope scope = shortcutDraftScopes.getOrDefault(action, ShortcutRegistry.configuredScope(action));
        ShortcutRegistry.saveActions(Map.of(action, newBinding), Map.of(action, scope), List.of(action));

        if (chkShortcutActive != null) chkShortcutActive.setSelected(active);
        if (txtShortcutKeys != null) txtShortcutKeys.setText(SettingsShortcutSupport.display(newBinding));

        refreshShortcutWorkspace();
        if (panelHost != null) {
            org.example.util.AppDialogService.info(panelHost, "Shortcut Updated", action.label() + (active ? " enabled (" + SettingsShortcutSupport.display(newBinding) + ")" : " disabled"));
        }
    }

    private void resetShortcutToDefault(Action action) {
        if (action == null) return;
        String defaultBinding = action.defaultBinding();
        ShortcutRegistry.Scope defaultScope = action.scope();
        shortcutDraftValues.put(action, defaultBinding);
        shortcutDraftScopes.put(action, defaultScope);
        ShortcutRegistry.saveActions(Map.of(action, defaultBinding), Map.of(action, defaultScope), List.of(action));

        if (txtShortcutKeys != null) txtShortcutKeys.setText(SettingsShortcutSupport.display(defaultBinding));
        if (chkShortcutActive != null) chkShortcutActive.setSelected(!defaultBinding.isBlank());
        if (cmbShortcutScope != null) cmbShortcutScope.getSelectionModel().select(defaultScope.label());

        refreshShortcutWorkspace();
        if (panelHost != null) {
            org.example.util.AppDialogService.info(panelHost, "Shortcut Reset", action.label() + " reset to default (" + SettingsShortcutSupport.display(defaultBinding) + ")");
        }
    }

    private void promptKeyCapture(Action action) {
        if (action == null || panelShortcuts == null) return;
        org.example.util.OwnedDialog<ButtonType> dialog = new org.example.util.OwnedDialog<>(panelShortcuts);
        dialog.setTitle("Set Shortcut Key — " + action.label());
        dialog.setHeaderText(null);
        dialog.setResizable(false);

        VBox content = new VBox(14);
        content.setPadding(new javafx.geometry.Insets(18, 20, 18, 20));
        content.setPrefWidth(440);
        content.getStyleClass().addAll("approved-card", "approved-surface", "erp-ui-standard");

        Label title = new Label("Assign Shortcut: " + action.label());
        title.getStyleClass().addAll("approved-card-title", "section-title");

        Label subtitle = new Label("Press the desired key combination on your keyboard (e.g. Ctrl+S, Alt+F1, F9).");
        subtitle.setWrapText(true);
        subtitle.getStyleClass().addAll("approved-page-subtitle", "field-help");

        TextField keyInput = new TextField(SettingsShortcutSupport.display(shortcutDraftValues.getOrDefault(action, action.defaultBinding())));
        keyInput.setEditable(false);
        keyInput.getStyleClass().addAll("approved-input", "shortcut-key-capture");
        keyInput.setAlignment(javafx.geometry.Pos.CENTER);

        Label conflictLabel = new Label("Press keys now…");
        conflictLabel.getStyleClass().add("shortcut-conflict-text");
        conflictLabel.setWrapText(true);

        java.util.concurrent.atomic.AtomicReference<String> capturedKey = new java.util.concurrent.atomic.AtomicReference<>(shortcutDraftValues.getOrDefault(action, ""));

        keyInput.setOnKeyPressed(event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
                return;
            }
            if ((event.getCode() == javafx.scene.input.KeyCode.BACK_SPACE || event.getCode() == javafx.scene.input.KeyCode.DELETE)
                    && !event.isControlDown() && !event.isMetaDown() && !event.isAltDown() && !event.isShiftDown()) {
                capturedKey.set("");
                keyInput.setText("(Disabled)");
                conflictLabel.setText("Shortcut will be cleared / unassigned.");
                event.consume();
                return;
            }
            String captured = ShortcutRegistry.fromEvent(event);
            if (!captured.isBlank()) {
                capturedKey.set(captured);
                keyInput.setText(SettingsShortcutSupport.display(captured));

                Map<Action, String> candidate = new LinkedHashMap<>(shortcutDraftValues);
                candidate.put(action, captured);
                Map<Action, ShortcutRegistry.Scope> candidateScopes = new LinkedHashMap<>(shortcutDraftScopes);
                List<String> errors = SettingsShortcutSupport.validate(candidate, candidateScopes);
                if (!errors.isEmpty()) {
                    conflictLabel.setText("⚠ Conflict: " + errors.get(0));
                } else {
                    conflictLabel.setText("✔ Valid shortcut key combination.");
                }
            }
            event.consume();
        });

        content.getChildren().addAll(title, subtitle, keyInput, conflictLabel);

        dialog.getDialogPane().setContent(content);
        ButtonType saveBtnType = new ButtonType("Save Key", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelBtnType = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().setAll(saveBtnType, cancelBtnType);

        javafx.application.Platform.runLater(keyInput::requestFocus);

        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isPresent() && result.get() == saveBtnType) {
            String newKey = capturedKey.get();
            shortcutDraftValues.put(action, newKey);
            ShortcutRegistry.Scope scope = shortcutDraftScopes.getOrDefault(action, ShortcutRegistry.configuredScope(action));
            ShortcutRegistry.saveActions(Map.of(action, newKey), Map.of(action, scope), List.of(action));
            refreshShortcutWorkspace();
            if (panelHost != null) {
                org.example.util.AppDialogService.info(panelHost, "Shortcut Updated", action.label() + " updated to " + (newKey.isBlank() ? "Disabled" : SettingsShortcutSupport.display(newKey)));
            }
        }
    }

    private Map<Action,String> shortcutManagerDraft() {
        Map<Action,String> values = new LinkedHashMap<>();
        for (Action action : SettingsShortcutSupport.managerActions()) {
            values.put(action, shortcutDraftValues.getOrDefault(action, ShortcutRegistry.configuredBinding(action)));
        }
        return values;
    }

    private Map<Action,ShortcutRegistry.Scope> shortcutManagerScopeDraft() {
        Map<Action,ShortcutRegistry.Scope> scopes = new LinkedHashMap<>();
        for (Action action : SettingsShortcutSupport.managerActions()) {
            scopes.put(action, shortcutDraftScopes.getOrDefault(action, ShortcutRegistry.configuredScope(action)));
        }
        return scopes;
    }

    @FXML
    private void showShortcutApplicationActions() {
        setShortcutCategoryFilter("Application Actions");
    }

    @FXML
    private void showShortcutQuickCreate() {
        setShortcutCategoryFilter("Quick Create");
    }

    @FXML
    private void showShortcutNavigation() {
        setShortcutCategoryFilter("Navigation");
    }

    private void setShortcutCategoryFilter(String category) {
        shortcutCategoryFilter = category;
        refreshShortcutCategoryButtons();
        refreshShortcutWorkspace();
    }

    private void refreshShortcutCategoryButtons() {
        updateShortcutCategoryButton(btnShortcutApplication, "Application Actions".equals(shortcutCategoryFilter));
        updateShortcutCategoryButton(btnShortcutQuickCreate, "Quick Create".equals(shortcutCategoryFilter));
        updateShortcutCategoryButton(btnShortcutNavigation, "Navigation".equals(shortcutCategoryFilter));
    }

    private void updateShortcutCategoryButton(Button button, boolean selected) {
        if (button == null) return;
        button.getStyleClass().remove("shortcut-group-selected");
        if (selected) button.getStyleClass().add("shortcut-group-selected");
    }

    @FXML
    private void filterShortcutsAll() {
        setShortcutStatusFilter("ALL");
    }

    @FXML
    private void filterShortcutsActive() {
        setShortcutStatusFilter("ACTIVE");
    }

    @FXML
    private void filterShortcutsDisabled() {
        setShortcutStatusFilter("DISABLED");
    }

    private void setShortcutStatusFilter(String filter) {
        this.shortcutStatusFilter = filter != null ? filter : "ALL";
        updateStatusFilterButtonStyles();
        refreshShortcutWorkspace();
    }

    private void updateStatusFilterButtonStyles() {
        if (btnStatusAll != null) {
            btnStatusAll.getStyleClass().remove("shortcut-status-active");
            if ("ALL".equalsIgnoreCase(shortcutStatusFilter)) btnStatusAll.getStyleClass().add("shortcut-status-active");
        }
        if (btnStatusActive != null) {
            btnStatusActive.getStyleClass().remove("shortcut-status-active");
            if ("ACTIVE".equalsIgnoreCase(shortcutStatusFilter)) btnStatusActive.getStyleClass().add("shortcut-status-active");
        }
        if (btnStatusDisabled != null) {
            btnStatusDisabled.getStyleClass().remove("shortcut-status-active");
            if ("DISABLED".equalsIgnoreCase(shortcutStatusFilter)) btnStatusDisabled.getStyleClass().add("shortcut-status-active");
        }
    }

    private void refreshShortcutWorkspace() {
        if (lstShortcutActions == null) return;
        String query = txtShortcutSearch == null || txtShortcutSearch.getText() == null
                ? "" : txtShortcutSearch.getText().trim().toLowerCase(java.util.Locale.ROOT);

        List<Action> filtered = SettingsShortcutSupport.managerActions().stream()
                .filter(action -> shortcutCategoryFilter.equals(SettingsShortcutSupport.category(action)))
                .filter(action -> {
                    String raw = shortcutDraftValues.getOrDefault(action, ShortcutRegistry.configuredBinding(action));
                    boolean active = raw != null && !raw.isBlank();
                    if ("ACTIVE".equalsIgnoreCase(shortcutStatusFilter)) return active;
                    if ("DISABLED".equalsIgnoreCase(shortcutStatusFilter)) return !active;
                    return true;
                })
                .filter(action -> {
                    if (query.isBlank()) return true;
                    String raw = shortcutDraftValues.getOrDefault(action, ShortcutRegistry.configuredBinding(action));
                    ShortcutRegistry.Scope scope = shortcutDraftScopes.getOrDefault(action, ShortcutRegistry.configuredScope(action));
                    String haystack = (action.label() + " " + SettingsShortcutSupport.category(action) + " "
                            + SettingsShortcutSupport.display(raw) + " " + scope.label()).toLowerCase(java.util.Locale.ROOT);
                    return haystack.contains(query);
                }).toList();

        shortcutUiLoading = true;
        lstShortcutActions.setItems(FXCollections.observableArrayList(filtered));
        if (selectedShortcutAction != null && filtered.contains(selectedShortcutAction)) {
            lstShortcutActions.getSelectionModel().select(selectedShortcutAction);
        } else if (!filtered.isEmpty()) {
            selectedShortcutAction = filtered.getFirst();
            lstShortcutActions.getSelectionModel().selectFirst();
        }
        shortcutUiLoading = false;

        refreshShortcutKpis();
        refreshShortcutValidation();
        if (selectedShortcutAction != null && filtered.contains(selectedShortcutAction)) openShortcutEditor(selectedShortcutAction);
    }

    private void refreshShortcutKpis() {
        if (lblShortcutTotal == null) return;
        int total = SettingsShortcutSupport.managerActions().size();
        int custom = 0;
        for (Action action : SettingsShortcutSupport.managerActions()) {
            String current = SettingsShortcutSupport.normalize(shortcutDraftValues.get(action));
            String defaults = SettingsShortcutSupport.normalize(action.defaultBinding());
            if (!current.equalsIgnoreCase(defaults)) custom++;
        }
        List<String> conflicts = SettingsShortcutSupport.validate(shortcutManagerDraft(), shortcutManagerScopeDraft());
        lblShortcutTotal.setText(Integer.toString(total));
        if (lblShortcutCustom != null) lblShortcutCustom.setText(Integer.toString(custom));
        if (lblShortcutConflicts != null) lblShortcutConflicts.setText(Integer.toString(conflicts.size()));
        if (lblShortcutCategories != null) lblShortcutCategories.setText("3");
    }

    private void openShortcutEditor(Action action) {
        if (action == null || cmbShortcutAction == null) return;
        selectedShortcutAction = action;
        shortcutUiLoading = true;
        cmbShortcutAction.getSelectionModel().select(action);
        String raw = shortcutDraftValues.getOrDefault(action, ShortcutRegistry.configuredBinding(action));
        if (txtShortcutKeys != null) txtShortcutKeys.setText(SettingsShortcutSupport.display(raw));
        if (chkShortcutActive != null) chkShortcutActive.setSelected(raw != null && !raw.isBlank());
        ShortcutRegistry.Scope configuredScope = shortcutDraftScopes.getOrDefault(action, ShortcutRegistry.configuredScope(action));
        List<ShortcutRegistry.Scope> allowedScopes = SettingsShortcutSupport.scopesForAction(action);
        if (cmbShortcutScope != null) {
            cmbShortcutScope.setItems(FXCollections.observableArrayList(allowedScopes.stream().map(ShortcutRegistry.Scope::label).toList()));
            if (!allowedScopes.contains(configuredScope)) configuredScope = action.scope();
            cmbShortcutScope.getSelectionModel().select(configuredScope.label());
            cmbShortcutScope.setDisable(allowedScopes.size() == 1);
        }
        if (txtShortcutDescription != null) txtShortcutDescription.setText(SettingsShortcutSupport.description(action));
        if (chkShortcutAllowTextInput != null) chkShortcutAllowTextInput.setSelected(ShortcutRegistry.allowInTextInput(action));
        if (chkShortcutRequireSelection != null) chkShortcutRequireSelection.setSelected(ShortcutRegistry.requireSelection(action));
        if (lblShortcutDrawerTitle != null) lblShortcutDrawerTitle.setText(action.label());
        if (lblShortcutScopeHint != null) lblShortcutScopeHint.setText(SettingsShortcutSupport.scopeHint(configuredScope));
        shortcutUiLoading = false;
        refreshSelectedShortcutConflict();
    }

    @FXML
    private void focusShortcutCapture() {
        if (txtShortcutKeys == null) return;
        txtShortcutKeys.requestFocus();
        txtShortcutKeys.selectAll();
    }

    private void captureShortcutDraft(KeyEvent event) {
        if (selectedShortcutAction == null || txtShortcutKeys == null) return;
        if (event.getCode() == KeyCode.ESCAPE) {
            txtShortcutKeys.setText(SettingsShortcutSupport.display(shortcutDraftValues.get(selectedShortcutAction)));
            event.consume();
            return;
        }
        if ((event.getCode() == KeyCode.BACK_SPACE || event.getCode() == KeyCode.DELETE)
                && !event.isControlDown() && !event.isMetaDown() && !event.isAltDown() && !event.isShiftDown()) {
            txtShortcutKeys.clear();
            if (chkShortcutActive != null) chkShortcutActive.setSelected(false);
            refreshSelectedShortcutConflict();
            event.consume();
            return;
        }
        String captured = ShortcutRegistry.fromEvent(event);
        if (!captured.isBlank()) {
            txtShortcutKeys.setText(SettingsShortcutSupport.display(captured));
            if (chkShortcutActive != null) chkShortcutActive.setSelected(true);
            refreshSelectedShortcutConflict();
        }
        event.consume();
    }

    @FXML
    private void disableSelectedShortcut() {
        if (selectedShortcutAction == null) return;
        shortcutDraftValues.put(selectedShortcutAction, "");
        ShortcutRegistry.Scope scope = shortcutDraftScopes.getOrDefault(selectedShortcutAction, ShortcutRegistry.configuredScope(selectedShortcutAction));
        ShortcutRegistry.saveActions(Map.of(selectedShortcutAction, ""), Map.of(selectedShortcutAction, scope), List.of(selectedShortcutAction));
        refreshShortcutWorkspace();
        openShortcutEditor(selectedShortcutAction);
        org.example.util.AppDialogService.success(panelHost, "Shortcut disabled", selectedShortcutAction.label() + " is disabled for this user.");
    }

    @FXML
    private void resetSelectedShortcut() {
        if (selectedShortcutAction == null) return;
        if (txtShortcutKeys != null) txtShortcutKeys.setText(SettingsShortcutSupport.display(selectedShortcutAction.defaultBinding()));
        if (chkShortcutActive != null) chkShortcutActive.setSelected(!selectedShortcutAction.defaultBinding().isBlank());
        ShortcutRegistry.Scope defaultScope = selectedShortcutAction.scope();
        if (cmbShortcutScope != null) cmbShortcutScope.getSelectionModel().select(defaultScope.label());
        if (chkShortcutAllowTextInput != null) chkShortcutAllowTextInput.setSelected(false);
        if (chkShortcutRequireSelection != null) chkShortcutRequireSelection.setSelected(
                selectedShortcutAction == Action.EDIT_CURRENT || selectedShortcutAction == Action.OPEN_SELECTED || selectedShortcutAction == Action.DELETE_SELECTED);
        refreshSelectedShortcutConflict();
    }

    @FXML
    private void saveSelectedShortcut() {
        if (selectedShortcutAction == null) return;
        String raw = chkShortcutActive != null && chkShortcutActive.isSelected()
                ? SettingsShortcutSupport.normalize(txtShortcutKeys == null ? "" : txtShortcutKeys.getText()) : "";
        ShortcutRegistry.Scope selectedScope = SettingsShortcutSupport.scopeFromLabel(
                cmbShortcutScope == null ? null : cmbShortcutScope.getValue(), selectedShortcutAction.scope());
        Map<Action,String> candidate = new LinkedHashMap<>(shortcutDraftValues);
        Map<Action,ShortcutRegistry.Scope> candidateScopes = new LinkedHashMap<>(shortcutDraftScopes);
        candidate.put(selectedShortcutAction, raw);
        candidateScopes.put(selectedShortcutAction, selectedScope);
        List<String> errors = SettingsShortcutSupport.validate(candidate, candidateScopes);
        if (!errors.isEmpty()) {
            refreshSelectedShortcutConflict();
            warn("Keyboard shortcut conflict:\n" + String.join("\n", errors));
            return;
        }
        shortcutDraftValues.put(selectedShortcutAction, raw);
        shortcutDraftScopes.put(selectedShortcutAction, selectedScope);
        ShortcutRegistry.saveActions(shortcutManagerDraft(), shortcutManagerScopeDraft(), SettingsShortcutSupport.managerActions());
        ShortcutRegistry.saveOptions(selectedShortcutAction, selectedScope,
                chkShortcutAllowTextInput != null && chkShortcutAllowTextInput.isSelected(),
                chkShortcutRequireSelection != null && chkShortcutRequireSelection.isSelected());
        ShortcutRegistry.refreshBoundLabels();
        refreshShortcutWorkspace();
        openShortcutEditor(selectedShortcutAction);
        org.example.util.AppDialogService.success(panelHost, "Shortcut saved", selectedShortcutAction.label() + " shortcut updated.");
    }

    private void refreshSelectedShortcutConflict() {
        if (selectedShortcutAction == null || lblShortcutConflict == null) return;
        String raw = chkShortcutActive != null && chkShortcutActive.isSelected()
                ? SettingsShortcutSupport.normalize(txtShortcutKeys == null ? "" : txtShortcutKeys.getText()) : "";
        Map<Action,String> candidate = new LinkedHashMap<>(shortcutDraftValues);
        Map<Action,ShortcutRegistry.Scope> candidateScopes = new LinkedHashMap<>(shortcutDraftScopes);
        candidate.put(selectedShortcutAction, raw);
        candidateScopes.put(selectedShortcutAction, SettingsShortcutSupport.scopeFromLabel(
                cmbShortcutScope == null ? null : cmbShortcutScope.getValue(), selectedShortcutAction.scope()));
        List<String> errors = SettingsShortcutSupport.validate(candidate, candidateScopes);
        String relevant = errors.stream()
                .filter(error -> error.contains(selectedShortcutAction.label()) || (!raw.isBlank() && error.toLowerCase(java.util.Locale.ROOT)
                        .contains(SettingsShortcutSupport.display(raw).toLowerCase(java.util.Locale.ROOT))))
                .findFirst().orElse("");
        boolean conflict = !relevant.isBlank();
        lblShortcutConflict.setText(conflict ? relevant : "No conflicts for this shortcut.");
        if (shortcutConflictBox != null) {
            shortcutConflictBox.getStyleClass().removeAll("shortcut-conflict-ok", "shortcut-conflict-warning");
            shortcutConflictBox.getStyleClass().add(conflict ? "shortcut-conflict-warning" : "shortcut-conflict-ok");
        }
    }


    private boolean validateShortcutSettings() {
        List<String> errors = SettingsShortcutSupport.validate(shortcutManagerDraft(), shortcutManagerScopeDraft());
        if (lblShortcutValidation != null) lblShortcutValidation.setText(errors.isEmpty() ? "No shortcut conflicts detected." : errors.getFirst());
        if (!errors.isEmpty()) {
            warn("Keyboard shortcut conflict:\n" + String.join("\n", errors));
            return false;
        }
        return true;
    }

    private void refreshShortcutValidation() {
        if (lblShortcutValidation == null) return;
        List<String> errors = SettingsShortcutSupport.validate(shortcutManagerDraft(), shortcutManagerScopeDraft());
        lblShortcutValidation.setText(errors.isEmpty() ? "No shortcut conflicts detected." : errors.getFirst());
        lblShortcutValidation.getStyleClass().removeAll("shortcut-validation-ok", "shortcut-validation-warning");
        lblShortcutValidation.getStyleClass().add(errors.isEmpty() ? "shortcut-validation-ok" : "shortcut-validation-warning");
    }

    private void saveShortcutSettings() {
        Map<Action,String> draft = shortcutManagerDraft();
        Map<Action,ShortcutRegistry.Scope> scopes = shortcutManagerScopeDraft();
        List<String> errors = SettingsShortcutSupport.validate(draft, scopes);
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("\n", errors));
        ShortcutRegistry.saveActions(draft, scopes, SettingsShortcutSupport.managerActions());
    }

    @FXML
    private void importShortcuts() {
        if (panelShortcuts == null || panelShortcuts.getScene() == null) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Import Shortcut Profile");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Shortcut profile (*.properties)", "*.properties"));
        File selected = chooser.showOpenDialog(panelShortcuts.getScene().getWindow());
        if (selected == null) return;
        try (var reader = Files.newBufferedReader(selected.toPath())) {
            Properties properties = new Properties();
            properties.load(reader);
            Map<Action,String> imported = new LinkedHashMap<>(shortcutDraftValues);
            Map<Action,ShortcutRegistry.Scope> importedScopes = new LinkedHashMap<>(shortcutDraftScopes);
            for (Action action : SettingsShortcutSupport.managerActions()) {
                String value = properties.getProperty(action.id());
                if (value != null) imported.put(action, SettingsShortcutSupport.normalize(value));
                String scopeValue = properties.getProperty(action.id() + ".scope");
                if (scopeValue != null) importedScopes.put(action, SettingsShortcutSupport.scopeFromLabel(scopeValue, action.scope()));
            }
            List<String> errors = SettingsShortcutSupport.validate(imported, importedScopes);
            if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("\n", errors));
            shortcutDraftValues.clear(); shortcutDraftValues.putAll(imported);
            shortcutDraftScopes.clear(); shortcutDraftScopes.putAll(importedScopes);
            ShortcutRegistry.saveActions(imported, importedScopes, SettingsShortcutSupport.managerActions());
            for (Action action : SettingsShortcutSupport.managerActions()) {
                boolean allowText = Boolean.parseBoolean(properties.getProperty(action.id() + ".allowText", Boolean.toString(ShortcutRegistry.allowInTextInput(action))));
                boolean requireSelection = Boolean.parseBoolean(properties.getProperty(action.id() + ".requireSelection", Boolean.toString(ShortcutRegistry.requireSelection(action))));
                ShortcutRegistry.saveOptions(action, importedScopes.getOrDefault(action, action.scope()), allowText, requireSelection);
            }
            refreshShortcutWorkspace();
            if (selectedShortcutAction != null) openShortcutEditor(selectedShortcutAction);
            org.example.util.AppDialogService.success(panelHost, "Shortcuts imported", "Shortcut profile imported successfully.");
        } catch (Exception exception) {
            showError("The shortcut profile could not be imported: " + exception.getMessage());
        }
    }

    @FXML
    private void exportShortcuts() {
        if (panelShortcuts == null || panelShortcuts.getScene() == null) return;
        File selected = ExportFeedbackManager.resolveWorkspaceExportFile("Settings", "dse-erp-shortcuts", "properties");
        if (selected == null) return;
        if (!ExportFeedbackManager.checkFileWriteable(panelHost, selected)) return;
        try (var writer = Files.newBufferedWriter(selected.toPath())) {
            Properties properties = new Properties();
            for (Action action : SettingsShortcutSupport.managerActions()) {
                properties.setProperty(action.id(), shortcutDraftValues.getOrDefault(action, ""));
                properties.setProperty(action.id() + ".scope", shortcutDraftScopes.getOrDefault(action, ShortcutRegistry.configuredScope(action)).name());
                properties.setProperty(action.id() + ".allowText", Boolean.toString(ShortcutRegistry.allowInTextInput(action)));
                properties.setProperty(action.id() + ".requireSelection", Boolean.toString(ShortcutRegistry.requireSelection(action)));
            }
            properties.store(writer, "DSE ERP keyboard shortcut profile");
            ExportFeedbackManager.notifyExportSuccess(panelHost, selected, "Shortcut Profile (.properties)");
        } catch (Exception exception) {
            showError("The shortcut profile could not be exported: " + exception.getMessage());
        }
    }
    /* =========================================================
       SAVE
       ========================================================= */

    @FXML
    private void save() {
        Section section = activeSection == null ? Section.COMPANY : activeSection;
        if (section == Section.WORKSPACE) {
            try {
                if (!saveValues(section)) return;
                if (deploymentRestartRequired) {
                    OwnedAlert done = new OwnedAlert(Alert.AlertType.INFORMATION,
                            "This PC is now configured to use the verified company server.\n\n"
                                    + "The previous local workspace was not modified and remains available as a recovery copy. "
                                    + org.example.service.BrandingService.applicationName() + " will close now so the next start uses only the saved company-server profile.",
                            ButtonType.OK);
                    done.setHeaderText("Company-server connection saved");
                    done.showAndWait();
                    markActiveSettingsClean();
                    Platform.exit();
                    return;
                }
                finishSettingsSaveUi(section);
            } catch (Exception exception) {
                deploymentRestartRequired = false;
                localToSharedConnectionConfirmed = false;
                showError(saveLabel(section) + " could not be saved: " + safeMessage(exception));
            }
            return;
        }

        Map<String, String> serverBatch;
        org.example.api.authority.BusinessEmailClient.Settings emailToSync;
        try {
            pendingSharedEmailSettings = null;
            ConfigManager.beginServerBatch();
            try {
                if (!saveValues(section)) return;
            } finally {
                serverBatch = ConfigManager.takeServerBatch();
                emailToSync = pendingSharedEmailSettings;
                pendingSharedEmailSettings = null;
            }
        } catch (Exception exception) {
            showError(saveLabel(section) + " could not be saved: " + safeMessage(exception));
            return;
        }

        final Map<String, String> batchSnapshot = serverBatch;
        final org.example.api.authority.BusinessEmailClient.Settings emailSnapshot = emailToSync;
        UiTaskExecutor.submitActionWithOverlay(
                panelHost,
                "Saving " + saveLabel(section) + "...",
                "settings-save-" + section.name().toLowerCase(Locale.ROOT),
                () -> {
                    if (emailSnapshot != null) {
                        new org.example.api.authority.BusinessEmailClient().saveSettings(emailSnapshot);
                    }
                    ConfigManager.flushServerBatch(batchSnapshot);
                    ConfigManager.save();
                    if (section == Section.SECURITY) {
                        org.example.service.SessionActivityManager.reloadPolicy();
                    }
                    return null;
                },
                ignored -> finishSettingsSaveUi(section),
                failure -> showError(saveLabel(section) + " could not be saved: " + safeMessage(failure)));
    }

    private void finishSettingsSaveUi(Section section) {
        if (section == Section.COMPANY) {
            org.example.service.BrandingService.invalidateSharedIdentity();
        }
        SharedApplicationFooter.refreshAll();
        DatePickerFormatter.refreshAll();
        if (section == Section.COMPANY || section == Section.INVOICE) {
            org.example.util.SceneManager.refreshApplicationTitle();
            DashboardController.refreshBranding();
        }
        if (section == Section.NOTIFICATIONS && chkNotifications != null && chkNotifications.isSelected()) {
            NotificationService.add("Notification settings were updated.");
        }
        markActiveSettingsClean();
        org.example.util.AppDialogService.success(panelHost, "Settings saved", saveLabel(section) + " saved successfully.");
    }

    private String saveLabel(Section section) {
        return switch (section) {
            case COMPANY -> "Company settings";
            case PAYMENT -> "Payment settings";
            case INVOICE -> "Invoice settings";
            case NOTIFICATIONS -> "Notification settings";
            case EMAIL -> "Email settings";
            case WHATSAPP -> "WhatsApp settings";
            case SECURITY -> "Security settings";
            case WORKSPACE -> "Workspace settings";
            case SHORTCUTS -> "Shortcut settings";
            case UPDATES -> "Update settings";
            case MODULES -> "Module activation settings";
            case SHOWCASE -> "Website & 3D Showcase settings";
        };
    }

    private boolean saveValues(Section section) {
        if (!validateSettings(section)) return false;

        boolean connectExistingServerOnly = section == Section.WORKSPACE
                && localToSharedConnectionConfirmed
                && effectiveLoadedDeploymentMode() == DeploymentMode.LOCAL
                && cmbDeploymentMode != null && cmbDeploymentMode.getSelectionModel().getSelectedIndex() == 1;

        batchingSettingsSave = true;
        try {
            if (connectExistingServerOnly) {
                saveDeploymentSettings();
                ConfigManager.save();
                return true;
            }

            switch (section) {
                case COMPANY -> { saveCompanyDetails(); commitPendingAssets(Section.COMPANY); }
                case PAYMENT -> { savePaymentDetails(); commitPendingAssets(Section.PAYMENT); }
                case INVOICE -> { saveInvoiceIdentity(); commitPendingAssets(Section.INVOICE); }
                case NOTIFICATIONS -> saveNotificationSettings();
                case EMAIL -> saveEmailSettings();
                case WHATSAPP -> saveWhatsappSettings();
                case SECURITY -> saveSecuritySettings();
                case WORKSPACE -> { saveDeploymentSettings(); saveStorageRetentionSettings(); }
                case SHORTCUTS -> saveShortcutSettings();
                case UPDATES -> saveUpdateSettings();
                case MODULES -> saveModulesSettings();
                case SHOWCASE -> saveShowcaseSettings();
            }
            ConfigManager.save();
        } finally {
            batchingSettingsSave = false;
        }
        return true;
    }

    private void commitPendingAssets(Section section) {
        for (String key : assetKeys(section)) {
            PendingAsset pending = pendingAssets.get(key);
            if (pending == null) continue;
            try {
                if (pending.remove()) {
                    putSetting(key, "");
                    SettingsAssetService.deleteConfiguredFile(pending.previousConfiguredPath());
                } else {
                    SettingsAssetService.store(key, pending.baseName(), pending.role(), pending.selection(), pending.previousConfiguredPath());
                }
                pendingAssets.remove(key);
            } catch (Exception error) {
                throw new IllegalStateException("Unable to save the staged image for " + key + ": " + safeMessage(error), error);
            }
        }
    }

    private List<String> assetKeys(Section section) {
        return switch (section) {
            case COMPANY -> List.of(APPLICATION_BRAND_PATH_KEY, APPLICATION_MARK_PATH_KEY, APPLICATION_BACKGROUND_PATH_KEY);
            case PAYMENT -> List.of(QR_PATH_KEY);
            case INVOICE -> List.of(LOGO_PATH_KEY, SIGNATURE_PATH_KEY);
            default -> List.of();
        };
    }

    private void saveSecuritySettings() {
        if (chkUiDiagnostics != null) UiDiagnostics.setEnabled(chkUiDiagnostics.isSelected());
        if (txtSessionTimeoutMinutes == null || txtSessionWarningMinutes == null || !SessionService.isAdmin()) return;
        int timeout; int warning;
        try { timeout = Integer.parseInt(txtSessionTimeoutMinutes.getText().trim()); warning = Integer.parseInt(txtSessionWarningMinutes.getText().trim()); }
        catch (Exception e) { throw new IllegalArgumentException("Session timeout and warning must be whole minutes."); }
        if (timeout < 5 || timeout > 120) throw new IllegalArgumentException("Session timeout must be between 5 and 120 minutes.");
        if (warning < 1 || warning >= timeout) throw new IllegalArgumentException("Session warning must be at least 1 minute and less than the timeout.");
        putSetting("security.session.timeout.minutes", Integer.toString(timeout));
        putSetting("security.session.warning.minutes", Integer.toString(warning));
        if (cmbMfaPolicy != null) {
            String selected=cmbMfaPolicy.getValue();
            String policy="Admin Controlled".equals(selected)?"ADMIN_CONTROLLED":"Disabled".equals(selected)?"DISABLED":"REQUIRED";
            putSetting("security.auth.mfa.policy", policy);
        }
        if (SessionService.isSuperAdmin() && chkSuperAdminMfa != null) {
            putSetting("security.superadmin.mfa.enabled", chkSuperAdminMfa.isSelected() ? "YES" : "NO");
        }
    }

    private void updateSuperAdminMfaSwitchLabel(boolean enabled) {
        if (chkSuperAdminMfa != null) {
            chkSuperAdminMfa.setText(enabled ? "YES — Super Admin Authenticator MFA ON" : "NO — Super Admin MFA OFF");
        }
    }

    private void saveDeploymentSettings() {
        if (!SessionService.isAdmin() || !deploymentSettingsChanged()) return;
        boolean shared = cmbDeploymentMode != null && cmbDeploymentMode.getSelectionModel().getSelectedIndex() == 1;
        DeploymentMode currentMode = effectiveLoadedDeploymentMode();
        if (currentMode == DeploymentMode.LOCAL && shared && !localToSharedConnectionConfirmed) {
            throw new IllegalArgumentException("Confirm whether this PC should connect to the existing company server. If this local company should become the server company instead, cancel and complete the Local to Server promotion process first.");
        }
        if (currentMode == DeploymentMode.SHARED_CLIENT && !shared) {
            throw new IllegalArgumentException("Create and verify a standalone company copy before disconnecting this PC from the company server.");
        }
        if (shared) {
            String normalized = DeploymentConnectionService.normalize(txtCompanyServerUrl.getText());
            if (!normalized.equals(validatedCompanyServerUrl))
                throw new IllegalArgumentException("Test the company server connection before saving a changed shared-client deployment.");
            String environment = cmbDeploymentEnvironment == null ? "UAT" : cmbDeploymentEnvironment.getValue();
            if (environment == null || "LOCAL".equals(environment)) throw new IllegalArgumentException("Select UAT or PROD before saving a company-server deployment.");

            try {
                if (currentMode == DeploymentMode.LOCAL) {
                    WorkspaceManager.connectToExistingSharedClient(normalized, environment);
                } else {
                    WorkspaceManager.updateManagedSharedClientConnection(normalized, environment);
                }
                ConfigManager.load();
            } catch (java.io.IOException exception) {
                throw new IllegalStateException("Could not save the shared-client connection profile: " + exception.getMessage(), exception);
            }

            if (!WorkspaceManager.isManagedSharedClientWorkspace() || !ConfigManager.isSharedClient()) {
                throw new IllegalStateException("The company-server profile was written but could not be activated safely.");
            }
            if (!environment.equals(ConfigManager.getConfiguredDeploymentEnvironment())
                    || !normalized.equals(normalizedServerUrl(ConfigManager.getConfiguredServerUrl()))) {
                throw new IllegalStateException("The saved company-server profile does not match the verified endpoint. No restart was performed.");
            }
            // LOCAL→Shared and Shared UAT↔PROD/URL changes both require a clean restart.
            deploymentRestartRequired = true;

            loadedDeploymentEnvironment = environment;
            loadedCompanyServerUrl = normalized;
            loadedDeploymentMode = DeploymentMode.SHARED_CLIENT;
            localToSharedConnectionConfirmed = false;
        } else {
            ConfigManager.setWithoutSaving("deployment.mode", DeploymentMode.LOCAL.name());
            ConfigManager.setWithoutSaving("deployment.environment", "LOCAL");
            ConfigManager.setWithoutSaving("server.baseUrl", "");
            loadedDeploymentEnvironment = "LOCAL";
            loadedCompanyServerUrl = "";
            loadedDeploymentMode = DeploymentMode.LOCAL;
            localToSharedConnectionConfirmed = false;
        }
        if (lblCompanyServerStatus != null) lblCompanyServerStatus.setText(deploymentRestartRequired
                ? "Connection saved. " + org.example.service.BrandingService.applicationName() + " will close so the next start uses the company server."
                : "Saved. Restart " + org.example.service.BrandingService.applicationName() + " to apply the deployment change.");
    }

    private DeploymentMode effectiveDeploymentMode() {
        return WorkspaceManager.isManagedSharedClientWorkspace()
                ? DeploymentMode.SHARED_CLIENT
                : ConfigManager.getDeploymentMode();
    }

    private DeploymentMode effectiveLoadedDeploymentMode() {
        if (WorkspaceManager.isManagedSharedClientWorkspace()) return DeploymentMode.SHARED_CLIENT;
        return loadedDeploymentMode == null ? ConfigManager.getDeploymentMode() : loadedDeploymentMode;
    }

    private boolean deploymentSettingsChanged() {
        if (cmbDeploymentMode == null) return false;
        DeploymentMode selected = cmbDeploymentMode.getSelectionModel().getSelectedIndex() == 1 ? DeploymentMode.SHARED_CLIENT : DeploymentMode.LOCAL;
        DeploymentMode baseline = effectiveLoadedDeploymentMode();
        String selectedUrl = selected == DeploymentMode.SHARED_CLIENT ? normalizedServerUrl(txtCompanyServerUrl == null ? "" : txtCompanyServerUrl.getText()) : "";
        String baselineUrl = baseline == DeploymentMode.SHARED_CLIENT ? loadedCompanyServerUrl : "";
        String selectedEnvironment = selected == DeploymentMode.SHARED_CLIENT && cmbDeploymentEnvironment != null ? String.valueOf(cmbDeploymentEnvironment.getValue()) : "LOCAL";
        return selected != baseline || !selectedUrl.equals(baselineUrl) || !selectedEnvironment.equals(loadedDeploymentEnvironment);
    }

    private static String normalizedServerUrl(String value) {
        try { return value == null || value.isBlank() ? "" : DeploymentConnectionService.normalize(value); }
        catch (Exception ignored) { return value == null ? "" : value.trim(); }
    }

    private void updateDeploymentSettingsControls() {
        boolean shared = cmbDeploymentMode != null && cmbDeploymentMode.getSelectionModel().getSelectedIndex() == 1;
        if (txtCompanyServerUrl != null) txtCompanyServerUrl.setDisable(!shared);
        if (btnTestCompanyServer != null) btnTestCompanyServer.setDisable(!shared);
        if (cmbDeploymentEnvironment != null) { cmbDeploymentEnvironment.setDisable(!shared); if (!shared) cmbDeploymentEnvironment.getSelectionModel().select("LOCAL"); }
        if (!shared && lblCompanyServerStatus != null) lblCompanyServerStatus.setText("Local mode: this PC starts its own database and services.");
    }

    @FXML private void testCompanyServer() {
        if (!SessionService.isAdmin()) return;
        if (btnTestCompanyServer == null) return;
        btnTestCompanyServer.setDisable(true);
        lblCompanyServerStatus.setText("Testing company server...");
        String candidate = txtCompanyServerUrl.getText();
        Thread worker = new Thread(() -> {
            try {
                String selectedEnvironment = cmbDeploymentEnvironment == null ? "LOCAL" : String.valueOf(cmbDeploymentEnvironment.getValue());
                var status = DeploymentConnectionService.test(candidate, selectedEnvironment);
                String normalized = DeploymentConnectionService.normalize(candidate);
                Platform.runLater(() -> {
                    validatedCompanyServerUrl = normalized;
                    lblCompanyServerStatus.setText("Connected: " + status.service() + " " + status.version() + " • " + status.environment() + " • Database " + status.databaseName());
                    btnTestCompanyServer.setDisable(false);
                });
            } catch (Exception exception) {
                Platform.runLater(() -> {
                    validatedCompanyServerUrl = null;
                    lblCompanyServerStatus.setText("Connection failed: " + exception.getMessage());
                    btnTestCompanyServer.setDisable(false);
                });
            }
        }, "dse-settings-server-test");
        worker.setDaemon(true); worker.start();
    }
    private void saveCompanyDetails() {
        putSetting("company.name", text(txtCompanyName));
        putSetting("company.phone", text(txtPhone));
        putSetting("company.email", text(txtEmail));
        putSetting("company.gstin", upper(txtGstin));
        putSetting("company.pan", upper(txtCompanyPan));
        putSetting("company.businessType", valueOrEmpty(cmbBusinessType));
        putSetting("company.industry", valueOrEmpty(cmbIndustry));
        putSetting("company.financialYearStart", dpFinancialYearStart.getValue() == null ? "" : dpFinancialYearStart.getValue().toString());
        putSetting("application.displayName", text(txtCompanyName));
        putSetting("application.tagline", text(txtApplicationTagline));
        putSetting("application.startingText", text(txtApplicationStartingText));
        if (chkBackgroundEnabled != null) {
            String enabled = chkBackgroundEnabled.isSelected() ? "true" : "false";
            putSetting(BrandingService.PANEL_BACKGROUND_ENABLED_KEY, enabled);
            ConfigManager.setLocalProperty(BrandingService.PANEL_BACKGROUND_ENABLED_KEY, enabled);
        }
        if (cmbBackgroundScope != null) {
            String selected = cmbBackgroundScope.getValue();
            String scope = selected != null && selected.startsWith("Pre-Login") ? "AUTH_ONLY" : "ALL_PANELS";
            putSetting(BrandingService.PANEL_BACKGROUND_SCOPE_KEY, scope);
            ConfigManager.setLocalProperty(BrandingService.PANEL_BACKGROUND_SCOPE_KEY, scope);
        }
        if (cmbBackgroundIntensity != null) {
            String opacity = backgroundOpacityValue(cmbBackgroundIntensity.getValue());
            putSetting(BrandingService.PANEL_BACKGROUND_OPACITY_KEY, opacity);
            ConfigManager.setLocalProperty(BrandingService.PANEL_BACKGROUND_OPACITY_KEY, opacity);
        }
    }

    private static String backgroundIntensityLabel(String rawOpacity) {
        try {
            double val = Double.parseDouble(rawOpacity == null ? "" : rawOpacity.trim());
            if (val <= 0.18) return "Subtle (15%)";
            if (val <= 0.32) return "Soft (25%)";
            if (val <= 0.48) return "Balanced (40%)";
            return "Vivid (55%)";
        } catch (NumberFormatException ignored) {
            return "Soft (25%)";
        }
    }

    private static String backgroundOpacityValue(String label) {
        if (label == null) return "0.25";
        if (label.contains("15%")) return "0.15";
        if (label.contains("40%")) return "0.40";
        if (label.contains("55%")) return "0.55";
        return "0.25";
    }
    private void savePaymentDetails() {
        putSetting("payment.upiId", text(txtUpiId));
        putSetting("payment.accountHolder", text(txtAccountHolder));
        putSetting("payment.bankName", text(txtBankName));
        putSetting("payment.accountNumber", text(txtAccountNumber));
        putSetting("payment.ifsc", upper(txtIfsc));
        putSetting("payment.branch", text(txtBranch));
        putSetting("payment.accountType", valueOrEmpty(cmbAccountType));
        putSetting("payment.bankMatchRoundingTolerance", text(txtBankMatchRoundingTolerance));
    }

    /**
     * Account Type is company master data, not a hard-coded Settings list.  The selected value
     * remains a server-authoritative payment.* setting so shared clients, Excel Studio and PDF
     * Studio all resolve the same company value.  A legacy configured value is preserved in the
     * combo even when it predates the ACCOUNT_TYPE master category.
     */
    private void loadPaymentAccountTypes() {
        if (cmbAccountType == null) return;
        String configured = ConfigManager.get("payment.accountType", "").trim();
        LinkedHashSet<String> values = new LinkedHashSet<>();
        try {
            values.addAll(new org.example.api.master.MasterApiClient().lookupValuesByCategoryCode("ACCOUNT_TYPE"));
        } catch (RuntimeException ignored) {
            // Settings must remain usable during a temporary master-data/API outage.  Do not
            // invent master values here; preserve only the already configured company value.
        }
        if (!configured.isBlank()) values.add(configured);
        cmbAccountType.setItems(FXCollections.observableArrayList(values));
        selectComboValue(cmbAccountType, configured);
    }
    private void saveInvoiceIdentity() {
        putSetting("company.address", text(txtCompanyAddress));
        putSetting("company.state", text(txtCompanyState));
        putSetting("company.website", text(txtCompanyWebsite));
        if (txtPublicPortalUrl != null) putSetting("company.publicPortalUrl", text(txtPublicPortalUrl));
        putSetting("company.tagline", text(txtCompanyTagline));
        putSetting("company.shipAddress", text(txtShipAddress));
        putSetting("company.terms", text(txtInvoiceTerms));
        putSetting("company.currency", valueOrEmpty(cmbCurrency));
        putSetting("company.timeZone", valueOrEmpty(cmbTimeZone));
        putSetting("company.dateFormat", valueOrEmpty(cmbDateFormat));
        if (cmbTimeFormat != null) putSetting("company.timeFormat", valueOrEmpty(cmbTimeFormat));
    }


    private void saveEmailSettings() {
        String email = txtSmtpEmail.getText() == null ? "" : txtSmtpEmail.getText().trim();
        String password = txtSmtpPassword.getText() == null ? "" : txtSmtpPassword.getText();
        String host = txtSmtpHost.getText() == null ? "" : txtSmtpHost.getText().trim();
        String portText = txtSmtpPort.getText() == null ? "587" : txtSmtpPort.getText().trim();
        int port = portText.isBlank() ? 587 : Integer.parseInt(portText);
        if (txtEmailSignature != null) {
            putSetting("email.signature", txtEmailSignature.getText() == null ? "" : txtEmailSignature.getText().trim());
        }
        if (selectedSignatureImagePath != null) {
            String cleanPath = selectedSignatureImagePath.trim();
            putSetting("email.signature.image", cleanPath);
            ConfigManager.setWithoutSaving("email.signature.image", cleanPath);
            MessageTemplateService.setSignatureImagePath(cleanPath);
        }
        saveActiveMessageTemplate();
        saveAllDraftMessageTemplates();
        if (tglAttachSignatureEmail != null) {
            boolean val = tglAttachSignatureEmail.isSelected();
            putSetting("email.signature.attachToEmail", String.valueOf(val));
            ConfigManager.setWithoutSaving("email.signature.attachToEmail", String.valueOf(val));
        }
        if (tglAttachSignatureWhatsapp != null) {
            boolean val = tglAttachSignatureWhatsapp.isSelected();
            putSetting("email.signature.attachToWhatsapp", String.valueOf(val));
            ConfigManager.setWithoutSaving("email.signature.attachToWhatsapp", String.valueOf(val));
        }
        if (cmbActivityProfileSelect != null && cmbActivityProfileSelect.getValue() != null) {
            saveActivityProfileFromUi(cmbActivityProfileSelect.getValue());
        }
        if (tglActivityRouting != null) {
            boolean routing = tglActivityRouting.isSelected();
            putSetting("email.activityRouting.enabled", String.valueOf(routing));
            ConfigManager.setWithoutSaving("email.activityRouting.enabled", String.valueOf(routing));
        }
        if (tglPaymentConfirmationEmail != null) {
            boolean payConf = tglPaymentConfirmationEmail.isSelected();
            putSetting("bank.paymentConfirmationEmail.enabled", String.valueOf(payConf));
            ConfigManager.setWithoutSaving("bank.paymentConfirmationEmail.enabled", String.valueOf(payConf));
        }
        if (tglPromptBankMatch != null) {
            boolean promptMatch = tglPromptBankMatch.isSelected();
            putSetting("bank.promptRemittanceOnMatch.enabled", String.valueOf(promptMatch));
            ConfigManager.setWithoutSaving("bank.promptRemittanceOnMatch.enabled", String.valueOf(promptMatch));
        }
        if (cmbEmailFormatMode != null && cmbEmailFormatMode.getValue() != null && SessionService.isAdmin()) {
            String modeVal = cmbEmailFormatMode.getValue().name();
            putSetting(org.example.shared.communication.NotificationTemplateCatalog.EMAIL_FORMAT_MODE_KEY, modeVal);
            ConfigManager.setWithoutSaving(org.example.shared.communication.NotificationTemplateCatalog.EMAIL_FORMAT_MODE_KEY, modeVal);
        }
        if (txtDefaultEmailCc != null) {
            String defCc = txtDefaultEmailCc.getText() == null ? "" : txtDefaultEmailCc.getText().trim();
            putSetting("email.default.cc", defCc);
            ConfigManager.setWithoutSaving("email.default.cc", defCc);
        }
        if (txtDefaultEmailBcc != null) {
            String defBcc = txtDefaultEmailBcc.getText() == null ? "" : txtDefaultEmailBcc.getText().trim();
            putSetting("email.default.bcc", defBcc);
            ConfigManager.setWithoutSaving("email.default.bcc", defBcc);
        }
        if (tglEmailOutboxRetry != null) {
            boolean retryOn = tglEmailOutboxRetry.isSelected();
            putSetting("email.outbox.enabled", String.valueOf(retryOn));
            ConfigManager.setWithoutSaving("email.outbox.enabled", String.valueOf(retryOn));
        }
        if (ConfigManager.isSharedClient()) {
            if (!SessionService.isAdmin()) return;
            pendingSharedEmailSettings = new org.example.api.authority.BusinessEmailClient.Settings(
                    email, password, host, port, !password.isBlank());
            return;
        }
        putSetting("smtp.email", email);
        if (!password.isBlank()) {
            putSetting("smtp.appPassword", password);
        }
        putSetting("smtp.host", host);
        putSetting("smtp.port", Integer.toString(port));
    }

    private void saveWhatsappSettings() {
        if (txtWahaEndpoint != null) {
            String endpoint = txtWahaEndpoint.getText() == null ? "" : txtWahaEndpoint.getText().trim();
            putSetting("whatsapp.waha.endpoint", endpoint);
            ConfigManager.setWithoutSaving("whatsapp.waha.endpoint", endpoint);
        }
        if (chkWahaEnabled != null) {
            boolean enabled = chkWahaEnabled.isSelected();
            putSetting("whatsapp.waha.enabled", String.valueOf(enabled));
            ConfigManager.setWithoutSaving("whatsapp.waha.enabled", String.valueOf(enabled));
        }
        if (cmbActiveWhatsappSender != null && cmbActiveWhatsappSender.getValue() != null && !cmbActiveWhatsappSender.getValue().isBlank()) {
            String val = cmbActiveWhatsappSender.getValue().trim();
            String sender = val.contains("—") ? val.substring(val.indexOf("—") + 1).trim() : (val.contains("-") ? val.substring(val.lastIndexOf("-") + 1).trim() : val);
            putSetting("whatsapp.active_sender_number", sender);
            ConfigManager.setWithoutSaving("whatsapp.active_sender_number", sender);
        }
        if (cmbWhatsappSalesChannel != null && cmbWhatsappSalesChannel.getValue() != null) {
            String val = cmbWhatsappSalesChannel.getValue();
            putSetting("whatsapp.channel.sales_name", val);
            ConfigManager.setWithoutSaving("whatsapp.channel.sales_name", val);
        }
        if (cmbWhatsappPurchaseChannel != null && cmbWhatsappPurchaseChannel.getValue() != null) {
            String val = cmbWhatsappPurchaseChannel.getValue();
            putSetting("whatsapp.channel.purchase_name", val);
            ConfigManager.setWithoutSaving("whatsapp.channel.purchase_name", val);
        }
        if (cmbWhatsappQuotationChannel != null && cmbWhatsappQuotationChannel.getValue() != null) {
            String val = cmbWhatsappQuotationChannel.getValue();
            putSetting("whatsapp.channel.quotation_name", val);
            ConfigManager.setWithoutSaving("whatsapp.channel.quotation_name", val);
        }
        if (tglPaymentConfirmationWhatsapp != null) {
            boolean payConfWaha = tglPaymentConfirmationWhatsapp.isSelected();
            putSetting("whatsapp.paymentConfirmation.enabled", String.valueOf(payConfWaha));
            ConfigManager.setWithoutSaving("whatsapp.paymentConfirmation.enabled", String.valueOf(payConfWaha));
        }
        if (SessionService.isAdmin()) {
            try {
                String ep = txtWahaEndpoint != null && txtWahaEndpoint.getText() != null && !txtWahaEndpoint.getText().isBlank() ? txtWahaEndpoint.getText().trim() : "http://localhost:3000";
                if (!ep.startsWith("http://") && !ep.startsWith("https://")) ep = "http://" + ep;
                String apiKey = txtWahaApiKey != null && txtWahaApiKey.getText() != null && !txtWahaApiKey.getText().isBlank()
                        ? txtWahaApiKey.getText().trim()
                        : null;
                boolean on = chkWahaEnabled != null && chkWahaEnabled.isSelected();
                String discMsg = txtWhatsappDisconnectedMessage != null && txtWhatsappDisconnectedMessage.getText() != null ? txtWhatsappDisconnectedMessage.getText().trim() : "";
                putSetting("whatsapp.waha.disconnected_message", discMsg);
                ConfigManager.setWithoutSaving("whatsapp.waha.disconnected_message", discMsg);
                var api = new org.example.api.whatsapp.BusinessWhatsappApiClient();
                api.saveSettings(
                    new org.example.api.whatsapp.BusinessWhatsappApiClient.WahaSettingsDto(ep, apiKey, on, null, discMsg)
                );
                // Also persist department routing mappings to server
                var channels = api.listChannels();
                Long salesChId = resolveChannelIdFromSelection(cmbWhatsappSalesChannel, channels);
                Long purchChId = resolveChannelIdFromSelection(cmbWhatsappPurchaseChannel, channels);
                Long quoteChId = resolveChannelIdFromSelection(cmbWhatsappQuotationChannel, channels);
                api.saveDepartmentRouting(new org.example.api.whatsapp.BusinessWhatsappApiClient.DepartmentRoutingDto(
                    null, salesChId, purchChId, quoteChId
                ));
            } catch (Exception ignored) {}
        }
    }

    @FXML
    private void testWhatsappConnection() {
        if (!SessionService.isAdmin()) {
            showInfoAlert("Permission Required", "Only administrators can test WhatsApp WAHA configuration.");
            return;
        }
        if (btnWhatsappTest != null) btnWhatsappTest.setDisable(true);
        UiTaskExecutor.submitAction(
            "test-waha-connection",
            () -> {
                String ep = txtWahaEndpoint != null && txtWahaEndpoint.getText() != null && !txtWahaEndpoint.getText().isBlank() ? txtWahaEndpoint.getText().trim() : "http://localhost:3000";
                if (!ep.startsWith("http://") && !ep.startsWith("https://")) ep = "http://" + ep;
                boolean on = chkWahaEnabled != null && chkWahaEnabled.isSelected();
                String discMsg = txtWhatsappDisconnectedMessage != null && txtWhatsappDisconnectedMessage.getText() != null
                        ? txtWhatsappDisconnectedMessage.getText().trim()
                        : null;
                var api = new org.example.api.whatsapp.BusinessWhatsappApiClient();
                api.saveSettings(new org.example.api.whatsapp.BusinessWhatsappApiClient.WahaSettingsDto(ep, null, on, null, discMsg));
                return api.testConnection();
            },
            health -> {
                if (btnWhatsappTest != null) btnWhatsappTest.setDisable(false);
                if (health != null && health.connected()) {
                    showInfoAlert("WAHA Connected", "Successfully connected to WhatsApp WAHA engine!\n\nVersion: " + health.serverVersion() + "\nStatus: " + health.message());
                } else {
                    String ep = txtWahaEndpoint != null && !txtWahaEndpoint.getText().isBlank() ? txtWahaEndpoint.getText().trim() : "http://localhost:3000";
                    String detail = (health != null && health.message() != null && !health.message().isBlank())
                            ? health.message()
                            : "WhatsApp engine is offline at " + ep;
                    showErrorAlert("WAHA Offline", detail);
                }
            },
            err -> {
                if (btnWhatsappTest != null) btnWhatsappTest.setDisable(false);
                String msg = err != null && err.getMessage() != null && !err.getMessage().isBlank()
                        ? err.getMessage()
                        : "Unable to reach WAHA engine.";
                showErrorAlert("Connection Failed", msg.contains("WAHA") ? msg : "Could not connect to WAHA server:\n" + msg);
            }
        );
    }

    private Long resolveChannelIdFromSelection(ComboBox<String> cmb, List<org.example.api.whatsapp.BusinessWhatsappApiClient.ChannelDto> channels) {
        if (cmb == null || cmb.getValue() == null || channels == null) return 0L;
        String val = cmb.getValue().trim();
        if (val.startsWith("⭐") || val.startsWith("🔗") || val.isBlank()) return 0L;
        String digits = val.replaceAll("[^0-9]", "");
        for (var ch : channels) {
            String chDigits = ch.phoneNumber() != null ? ch.phoneNumber().replaceAll("[^0-9]", "") : "";
            if (!digits.isBlank() && !chDigits.isBlank() && (digits.equals(chDigits) || digits.endsWith(chDigits) || chDigits.endsWith(digits))) {
                return ch.id();
            }
        }
        return 0L;
    }

    @FXML
    private void startWahaEngine() {
        if (!SessionService.isAdmin()) {
            showInfoAlert("Permission Required", "Only administrators can start the WhatsApp WAHA engine.");
            return;
        }
        if (btnStartWaha != null) btnStartWaha.setDisable(true);
        AppDialogService.info(txtWahaEndpoint, "Starting WAHA", "Sending container startup command to server...");
        UiTaskExecutor.submitAction(
            "start-waha-engine",
            () -> {
                var api = new org.example.api.whatsapp.BusinessWhatsappApiClient();
                return api.startDockerEngine();
            },
            health -> {
                if (btnStartWaha != null) btnStartWaha.setDisable(false);
                if (health != null && health.connected()) {
                    showInfoAlert("WAHA Engine Started", "Successfully started and connected to WAHA Docker engine!\n\nVersion: " + health.serverVersion() + "\nStatus: " + health.message());
                    NotificationService.createNotification(NotificationService.Category.COMMUNICATION, "WAHA Connected", "WhatsApp engine is active on server (v" + health.serverVersion() + ")", "INFO", "/fxml/pages/Settings.fxml", null);
                } else {
                    String detail = (health != null && health.message() != null && !health.message().isBlank())
                            ? health.message()
                            : "Startup command was sent, but the container is not responding on port 3000 yet.\n\n"
                                    + "Please ensure Docker is installed and running on your host, or execute manually:\n"
                                    + "docker run -d --name waha -p 3000:3000 devlikeapro/waha";
                    showErrorAlert("WAHA Startup Notice", detail);
                    NotificationService.createNotification(NotificationService.Category.COMMUNICATION, "WAHA Startup Notice", "WhatsApp Docker container is offline or requires server Docker setup.", "WARNING", "/fxml/pages/Settings.fxml", null);
                }
            },
            err -> {
                if (btnStartWaha != null) btnStartWaha.setDisable(false);
                showErrorAlert("Startup Failed", "Could not start WAHA Docker engine:\n" + err.getMessage());
            }
        );
    }

    @FXML
    private void showWhatsappGuidance() {
        org.example.util.ScreenGuidanceManager.showGuidance(btnWhatsappInfo != null ? btnWhatsappInfo : settingsPageHeader, "SETTINGS_WHATSAPP");
    }

    @FXML
    private void openWhatsappChannelDialog() {
        if (!SessionService.isAdmin()) {
            showInfoAlert("Permission Required", "Only administrators can manage WhatsApp channels.");
            return;
        }
        showWhatsappChannelManagerDialog();
    }

    private void showWhatsappChannelManagerDialog() {
        Dialog<ButtonType> dialog = new OwnedDialog<>();
        dialog.setTitle("WhatsApp Business Channels & QR Pairing");
        dialog.setHeaderText("Manage connected WhatsApp devices, scan QR code, or set the default sender channel.");

        VBox content = new VBox(12);
        content.setPrefWidth(680);
        content.setMinWidth(640);

        Label lblHelp = new Label("Manage connected WhatsApp sender numbers. Each channel represents one paired WhatsApp phone number used for automated document dispatch.");
        lblHelp.setWrapText(true);
        lblHelp.getStyleClass().add("settings-field-hint");

        TableView<org.example.api.whatsapp.BusinessWhatsappApiClient.ChannelDto> tbl = new TableView<>();
        tbl.setPrefHeight(220);
        PopupTableWorkspace.prepareTable(tbl, "erp-table-profile-dialog");

        TableColumn<org.example.api.whatsapp.BusinessWhatsappApiClient.ChannelDto, String> colCode = new TableColumn<>("Channel Code");
        colCode.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue().channelCode()));

        TableColumn<org.example.api.whatsapp.BusinessWhatsappApiClient.ChannelDto, String> colName = new TableColumn<>("Display Name");
        colName.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue().displayName()));

        TableColumn<org.example.api.whatsapp.BusinessWhatsappApiClient.ChannelDto, String> colPhone = new TableColumn<>("Phone Number");
        colPhone.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue().phoneNumber() == null ? "-" : d.getValue().phoneNumber()));

        TableColumn<org.example.api.whatsapp.BusinessWhatsappApiClient.ChannelDto, String> colStatus = new TableColumn<>("Status");
        colStatus.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue().connectionStatus()));
        colStatus.setCellFactory(c -> SemanticTableCells.status("whatsapp"));

        TableColumn<org.example.api.whatsapp.BusinessWhatsappApiClient.ChannelDto, String> colDefault = new TableColumn<>("Default");
        colDefault.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue().isDefault() ? "PRIMARY" : "-"));

        tbl.getColumns().setAll(colCode, colName, colPhone, colStatus, colDefault);
        DynamicTableLayoutManager.install(tbl);

        Button btnRefreshChannels = new Button("Refresh Channels");
        btnRefreshChannels.getStyleClass().add("secondary-button");

        Button btnScanQr = new Button("Scan QR Code to Pair");
        btnScanQr.getStyleClass().addAll("approved-button", "approved-primary-button");

        Button btnSetDefault = new Button("Set as Primary");
        btnSetDefault.getStyleClass().add("secondary-button");

        Button btnDeleteChannel = new Button("Delete Channel");
        btnDeleteChannel.getStyleClass().addAll("approved-button", "danger-button");

        HBox actions = new HBox(10, btnScanQr, btnSetDefault, btnRefreshChannels, new Region(), btnDeleteChannel);
        HBox.setHgrow(actions.getChildren().get(3), Priority.ALWAYS);

        Runnable loadChannels = () -> {
            UiTaskExecutor.submitAction(
                "load-waha-channels",
                () -> new org.example.api.whatsapp.BusinessWhatsappApiClient().listChannels(),
                list -> {
                    tbl.getItems().setAll(list == null ? List.of() : list);
                    if (!tbl.getItems().isEmpty() && tbl.getSelectionModel().getSelectedItem() == null) {
                        tbl.getSelectionModel().select(0);
                    }
                },
                err -> showErrorAlert("Load Failed", err.getMessage())
            );
        };

        btnRefreshChannels.setOnAction(e -> loadChannels.run());
        btnSetDefault.setOnAction(e -> {
            var selected = tbl.getSelectionModel().getSelectedItem();
            if (selected == null) {
                showInfoAlert("Select Channel", "Please select a channel to mark as primary default.");
                return;
            }
            UiTaskExecutor.submitAction(
                "set-default-channel",
                () -> {
                    new org.example.api.whatsapp.BusinessWhatsappApiClient().setDefaultChannel(selected.id());
                    return true;
                },
                ok -> {
                    showInfoAlert("Primary Channel Set", selected.displayName() + " is now the primary WhatsApp sender.");
                    loadChannels.run();
                },
                err -> showErrorAlert("Failed", err.getMessage())
            );
        });

        btnDeleteChannel.setOnAction(e -> {
            var selected = tbl.getSelectionModel().getSelectedItem();
            if (selected == null) {
                showInfoAlert("Select Channel", "Please select a channel to delete.");
                return;
            }
            UiTaskExecutor.submitAction(
                "delete-channel",
                () -> {
                    new org.example.api.whatsapp.BusinessWhatsappApiClient().deleteChannel(selected.id());
                    return true;
                },
                ok -> {
                    showInfoAlert("Channel Deleted", "WhatsApp channel was removed.");
                    loadChannels.run();
                },
                err -> showErrorAlert("Failed", err.getMessage())
            );
        });

        btnScanQr.setOnAction(e -> {
            var selected = tbl.getSelectionModel().getSelectedItem();
            String session = (selected != null && selected.sessionName() != null && !selected.sessionName().isBlank())
                    ? selected.sessionName() : "default";
            String title = (selected != null && selected.displayName() != null)
                    ? (selected.displayName() + " (" + (selected.phoneNumber() != null ? selected.phoneNumber() : "") + ")")
                    : "Primary WhatsApp";
            showWhatsappQrCodeModal(session, title, loadChannels);
        });

        content.getChildren().addAll(lblHelp, tbl, actions);
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        loadChannels.run();
        dialog.showAndWait();
    }

    private void showWhatsappQrCodeModal(String session, String channelTitle, Runnable onPairedCallback) {
        Dialog<ButtonType> qrDialog = new OwnedDialog<>();
        qrDialog.setTitle("Scan WhatsApp QR Code - " + channelTitle);
        qrDialog.setHeaderText("Open WhatsApp on your phone > Linked Devices > Link a Device, then scan this QR code.");

        VBox box = new VBox(14);
        box.setAlignment(Pos.CENTER);
        box.setPrefWidth(500);
        box.setMinWidth(480);
        box.setPadding(new Insets(16));

        ImageView qrView = new ImageView();
        qrView.setFitWidth(280);
        qrView.setFitHeight(280);
        qrView.setPreserveRatio(true);

        Label lblStatus = new Label("Connecting to WhatsApp engine and fetching fresh QR code...");
        lblStatus.getStyleClass().add("page-subtitle");
        lblStatus.setWrapText(true);
        lblStatus.setMaxWidth(460);
        lblStatus.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        lblStatus.setAlignment(Pos.CENTER);

        Button btnRefreshQr = new Button("Refresh QR Code");
        btnRefreshQr.getStyleClass().addAll("approved-button", "approved-secondary-button");

        final javafx.animation.Timeline pollTimeline = new javafx.animation.Timeline();

        Runnable fetchQr = () -> {
            UiTaskExecutor.submitAction(
                "fetch-waha-qr",
                () -> new org.example.api.whatsapp.BusinessWhatsappApiClient().getQrCode(session),
                qrResp -> {
                    if (qrResp != null && ("WORKING".equalsIgnoreCase(qrResp.status()) || "CONNECTED".equalsIgnoreCase(qrResp.status()))) {
                        pollTimeline.stop();
                        lblStatus.setText("✅ WhatsApp device paired successfully! Sender is now active and ready.");
                        lblStatus.getStyleClass().removeAll("status-success", "status-info", "status-warning");
                        lblStatus.getStyleClass().add("status-success");
                        if (onPairedCallback != null) onPairedCallback.run();
                    } else if (qrResp != null && qrResp.qrImageBase64() != null && !qrResp.qrImageBase64().isBlank()) {
                        try {
                            String b64 = qrResp.qrImageBase64();
                            if (b64.contains(",")) b64 = b64.substring(b64.indexOf(",") + 1);
                            byte[] imgBytes = java.util.Base64.getDecoder().decode(b64);
                            qrView.setImage(new javafx.scene.image.Image(new java.io.ByteArrayInputStream(imgBytes)));
                            lblStatus.setText("Status: Ready to scan • Open WhatsApp on your phone > Linked Devices > Link a Device.");
                            lblStatus.getStyleClass().removeAll("status-success", "status-info", "status-warning");
                            lblStatus.getStyleClass().add("status-info");
                        } catch (Exception ex) {
                            lblStatus.setText("Error decoding QR image: " + ex.getMessage());
                        }
                    } else if (qrResp != null && ("AUTHENTICATING".equalsIgnoreCase(qrResp.status()) || "PAIRING".equalsIgnoreCase(qrResp.status()))) {
                        lblStatus.setText("🔄 Scan detected! Establishing secure WhatsApp session with phone...");
                        lblStatus.getStyleClass().removeAll("status-success", "status-info", "status-warning");
                        lblStatus.getStyleClass().add("status-info");
                    } else if (qrResp != null && ("STARTING".equalsIgnoreCase(qrResp.status()) || "ENGINE_STARTING".equalsIgnoreCase(qrResp.status()))) {
                        lblStatus.setText("⏳ Starting WhatsApp engine for this channel... Preparing QR code (please wait ~5s)...");
                        lblStatus.getStyleClass().removeAll("status-success", "status-info", "status-warning");
                        lblStatus.getStyleClass().add("status-warning");
                    } else if (qrResp != null && qrResp.message() != null && !qrResp.message().isBlank()) {
                        lblStatus.setText(qrResp.message());
                    } else {
                        lblStatus.setText("Waiting for WhatsApp engine (WAHA) session...");
                    }
                },
                err -> lblStatus.setText("Could not reach WhatsApp engine: " + err.getMessage())
            );
        };

        btnRefreshQr.setOnAction(ev -> fetchQr.run());
        box.getChildren().addAll(qrView, lblStatus, btnRefreshQr);
        qrDialog.getDialogPane().setContent(box);
        qrDialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        // Install 2.5s live polling loop so user immediately sees scan detection and success
        pollTimeline.getKeyFrames().add(new javafx.animation.KeyFrame(javafx.util.Duration.millis(2500), ev -> fetchQr.run()));
        pollTimeline.setCycleCount(javafx.animation.Timeline.INDEFINITE);

        qrDialog.setOnShowing(ev -> {
            fetchQr.run();
            pollTimeline.play();
        });
        qrDialog.setOnHidden(ev -> {
            pollTimeline.stop();
            if (onPairedCallback != null) onPairedCallback.run();
        });

        qrDialog.showAndWait();
    }

    private static javafx.util.StringConverter<org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode> emailFormatModeConverter(
            ComboBox<org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode> combo,
            org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode defaultFallback) {
        return new javafx.util.StringConverter<>() {
            @Override
            public String toString(org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode mode) {
                return mode == null ? "" : mode.displayName();
            }

            @Override
            public org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode fromString(String value) {
                var parsed = org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.parse(value, null);
                if (parsed != null) return parsed;
                return combo != null && combo.getValue() != null ? combo.getValue() : defaultFallback;
            }
        };
    }

    private void initEmailTemplatesAndSignature() {
        if (cmbEmailFormatMode != null) {
            cmbEmailFormatMode.setConverter(emailFormatModeConverter(
                    cmbEmailFormatMode,
                    org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.HTML));
            cmbEmailFormatMode.setItems(FXCollections.observableArrayList(
                    org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.HTML,
                    org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.STANDARD
            ));
            cmbEmailFormatMode.setValue(MessageTemplateService.emailFormatMode());
            cmbEmailFormatMode.setDisable(!SessionService.isAdmin());
            cmbEmailFormatMode.valueProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal == null || oldVal == null || newVal == oldVal || !SessionService.isAdmin()) return;
                putSetting(org.example.shared.communication.NotificationTemplateCatalog.EMAIL_FORMAT_MODE_KEY, newVal.name());
                ConfigManager.setWithoutSaving(org.example.shared.communication.NotificationTemplateCatalog.EMAIL_FORMAT_MODE_KEY, newVal.name());
                ConfigManager.save();
            });
        }
        if (txtDefaultEmailCc != null) {
            txtDefaultEmailCc.setText(ConfigManager.get("email.default.cc", "").trim());
        }
        if (txtDefaultEmailBcc != null) {
            txtDefaultEmailBcc.setText(ConfigManager.get("email.default.bcc", "").trim());
        }
        if (tglEmailOutboxRetry != null && !Boolean.TRUE.equals(tglEmailOutboxRetry.getProperties().get("erp.toggle.initialized"))) {
            tglEmailOutboxRetry.getProperties().put("erp.toggle.initialized", true);
            boolean outboxActive = ConfigManager.getBoolean("email.outbox.enabled", true);
            tglEmailOutboxRetry.setSelected(outboxActive);
            tglEmailOutboxRetry.setText(outboxActive ? "Auto-Retry Outbox: ON" : "Auto-Retry Outbox: OFF");
            tglEmailOutboxRetry.selectedProperty().addListener((obs, oldVal, newVal) -> {
                tglEmailOutboxRetry.setText(newVal ? "Auto-Retry Outbox: ON" : "Auto-Retry Outbox: OFF");
                putSetting("email.outbox.enabled", String.valueOf(newVal));
                ConfigManager.setBoolean("email.outbox.enabled", newVal);
                ConfigManager.save();
            });
        }
        if (btnOpenEmailOutbox != null) {
            org.example.util.UiActionIcons.apply(btnOpenEmailOutbox, "email", "Open Email Outbox & Auto-Retry Queue");
        }

        if (cmbMessageTemplateDoc != null) {
            cmbMessageTemplateDoc.setItems(javafx.collections.FXCollections.observableArrayList(
                "Sales Invoice (Email)",
                "Quotation (Email)",
                "Purchase Bill (Email)",
                "Payment Receipt (Email)",
                "Supplier Remittance Advice (Email)",
                "Refund Settlement Confirmation (Email)",
                "Sales Return (Email)",
                "Purchase Return (Email)",
                "Sales Invoice (WhatsApp)",
                "Quotation (WhatsApp)"
            ));
        }

        if (txtEmailSignature != null) {
            txtEmailSignature.setText(MessageTemplateService.getSignature());
            txtEmailSignature.textProperty().addListener((obs, oldVal, newVal) -> updateTemplatePreview());
        }
        selectedSignatureImagePath = ConfigManager.get("email.signature.image", "").trim();
        updateSignatureImagePreview(selectedSignatureImagePath);
        if (tglAttachSignatureEmail != null) {
            boolean active = ConfigManager.getBoolean("email.signature.attachToEmail", true);
            tglAttachSignatureEmail.setSelected(active);
            tglAttachSignatureEmail.setText(active ? "Attach to Email: ON" : "Attach to Email: OFF");
            tglAttachSignatureEmail.selectedProperty().addListener((obs, oldVal, newVal) -> {
                tglAttachSignatureEmail.setText(newVal ? "Attach to Email: ON" : "Attach to Email: OFF");
                MessageTemplateService.setAttachSignatureToEmail(newVal);
                ConfigManager.setBoolean("email.signature.attachToEmail", newVal);
                ConfigManager.save();
            });
        }
        if (tglAttachSignatureWhatsapp != null) {
            boolean active = ConfigManager.getBoolean("email.signature.attachToWhatsapp", false);
            tglAttachSignatureWhatsapp.setSelected(active);
            tglAttachSignatureWhatsapp.setText(active ? "Attach to WhatsApp: ON" : "Attach to WhatsApp: OFF");
            tglAttachSignatureWhatsapp.selectedProperty().addListener((obs, oldVal, newVal) -> {
                tglAttachSignatureWhatsapp.setText(newVal ? "Attach to WhatsApp: ON" : "Attach to WhatsApp: OFF");
                MessageTemplateService.setAttachSignatureToWhatsapp(newVal);
                ConfigManager.setBoolean("email.signature.attachToWhatsapp", newVal);
                ConfigManager.save();
            });
        }

        // Feature Flag 1: Activity-Based Email Routing
        if (tglActivityRouting != null) {
            boolean routingActive = ConfigManager.getBoolean("email.activityRouting.enabled", false);
            tglActivityRouting.setSelected(routingActive);
            tglActivityRouting.setText(routingActive ? "Activity Routing: ON" : "Activity Routing: OFF");
            if (boxActivityRoutingSection != null) {
                boxActivityRoutingSection.setVisible(routingActive);
                boxActivityRoutingSection.setManaged(routingActive);
            }
            tglActivityRouting.selectedProperty().addListener((obs, oldVal, newVal) -> {
                tglActivityRouting.setText(newVal ? "Activity Routing: ON" : "Activity Routing: OFF");
                if (boxActivityRoutingSection != null) {
                    boxActivityRoutingSection.setVisible(newVal);
                    boxActivityRoutingSection.setManaged(newVal);
                }
                ConfigManager.setBoolean("email.activityRouting.enabled", newVal);
                ConfigManager.save();
            });
        }

        // Feature Flag 2: Bank Reconciliation Payment Receipts (Email)
        if (tglPaymentConfirmationEmail != null && !Boolean.TRUE.equals(tglPaymentConfirmationEmail.getProperties().get("erp.toggle.initialized"))) {
            tglPaymentConfirmationEmail.getProperties().put("erp.toggle.initialized", true);
            boolean paymentEmailActive = ConfigManager.getBoolean("bank.paymentConfirmationEmail.enabled", true);
            tglPaymentConfirmationEmail.setSelected(paymentEmailActive);
            tglPaymentConfirmationEmail.setText(paymentEmailActive ? "Payment Receipts: ON" : "Payment Receipts: OFF");
            tglPaymentConfirmationEmail.selectedProperty().addListener((obs, oldVal, newVal) -> {
                tglPaymentConfirmationEmail.setText(newVal ? "Payment Receipts: ON" : "Payment Receipts: OFF");
                ConfigManager.setBoolean("bank.paymentConfirmationEmail.enabled", newVal);
                ConfigManager.save();
            });
        }

        // Feature Flag 3: Bank Reconciliation Settlement Advice Prompt
        if (tglPromptBankMatch != null && !Boolean.TRUE.equals(tglPromptBankMatch.getProperties().get("erp.toggle.initialized"))) {
            tglPromptBankMatch.getProperties().put("erp.toggle.initialized", true);
            boolean promptMatchActive = ConfigManager.getBoolean("bank.promptRemittanceOnMatch.enabled", true);
            tglPromptBankMatch.setSelected(promptMatchActive);
            tglPromptBankMatch.setText(promptMatchActive ? "Bank Match Prompt: ON" : "Bank Match Prompt: OFF");
            tglPromptBankMatch.selectedProperty().addListener((obs, oldVal, newVal) -> {
                tglPromptBankMatch.setText(newVal ? "Bank Match Prompt: ON" : "Bank Match Prompt: OFF");
                ConfigManager.setBoolean("bank.promptRemittanceOnMatch.enabled", newVal);
                ConfigManager.save();
            });
        }
        if (lblPromptBankMatchInfo != null) {
            lblPromptBankMatchInfo.setTooltip(new Tooltip("When enabled (ON), matching an imported bank statement transaction displays a confirmation prompt to review and transmit remittance advice to the supplier or customer.\n\nWhen disabled (OFF), bank statement matches settle silently in the background without pop-up interruptions. You can still transmit payment advice anytime directly from the Purchase Payment or Sales Register screens."));
            lblPromptBankMatchInfo.setCursor(javafx.scene.Cursor.HAND);
        }

        if (cmbActivityProfileSelect != null) {
            cmbActivityProfileSelect.setItems(FXCollections.observableArrayList(
                "Sales & Invoices",
                "Quotations & RFQ",
                "Procurement & Purchases",
                "Customer Support & Returns",
                "Accounts & Payment Receipts"
            ));
            cmbActivityProfileSelect.setValue("Sales & Invoices");
            loadActivityProfileIntoUi("Sales & Invoices");
            cmbActivityProfileSelect.valueProperty().addListener((obs, o, n) -> {
                if (o != null) saveActivityProfileFromUi(o);
                if (n != null) loadActivityProfileIntoUi(n);
            });
        }

        if (chkEnableDedicatedProfile != null) {
            chkEnableDedicatedProfile.selectedProperty().addListener((obs, o, n) -> {
                if (!isUpdatingActivityUi && cmbActivityProfileSelect != null && cmbActivityProfileSelect.getValue() != null) {
                    saveActivityProfileFromUi(cmbActivityProfileSelect.getValue());
                }
            });
        }

        if (cmbMessageTemplateDoc != null) {
            cmbMessageTemplateDoc.setValue("Sales Invoice (Email)");
            loadTemplateIntoUi("Sales Invoice (Email)");

            cmbMessageTemplateDoc.valueProperty().addListener((obs, oldVal, newVal) -> {
                if (oldVal != null) {
                    saveTemplateFromUiToDraft(oldVal);
                }
                if (newVal != null) {
                    loadTemplateIntoUi(newVal);
                }
            });
        }

        if (txtMessageTemplateSubject != null) {
            txtMessageTemplateSubject.textProperty().addListener((obs, o, n) -> updateTemplatePreview());
        }
        if (txtMessageTemplateBody != null) {
            txtMessageTemplateBody.textProperty().addListener((obs, o, n) -> updateTemplatePreview());
        }
        updateTemplatePreview();
    }

    private void initWhatsappSettings() {
        // Feature Flag: Payment & Remittance WhatsApp Receipts
        if (tglPaymentConfirmationWhatsapp != null && !Boolean.TRUE.equals(tglPaymentConfirmationWhatsapp.getProperties().get("erp.toggle.initialized"))) {
            tglPaymentConfirmationWhatsapp.getProperties().put("erp.toggle.initialized", true);
            boolean paymentWahaActive = ConfigManager.getBoolean("whatsapp.paymentConfirmation.enabled", true);
            tglPaymentConfirmationWhatsapp.setSelected(paymentWahaActive);
            tglPaymentConfirmationWhatsapp.setText(paymentWahaActive ? "Payment Receipts: ON" : "Payment Receipts: OFF");
            tglPaymentConfirmationWhatsapp.selectedProperty().addListener((obs, oldVal, newVal) -> {
                tglPaymentConfirmationWhatsapp.setText(newVal ? "Payment Receipts: ON" : "Payment Receipts: OFF");
                ConfigManager.setBoolean("whatsapp.paymentConfirmation.enabled", newVal);
                ConfigManager.save();
            });
        }
    }

    private void saveTemplateFromUiToDraft(String docOption) {
        if (docOption == null) return;
        boolean isWhatsapp = docOption.contains("WhatsApp");
        if (!isWhatsapp && txtMessageTemplateSubject != null) {
            templateSubjectDrafts.put(docOption, txtMessageTemplateSubject.getText());
        }
        if (txtMessageTemplateBody != null) {
            templateBodyDrafts.put(docOption, txtMessageTemplateBody.getText());
        }
    }

    private void loadTemplateIntoUi(String docOption) {
        if (docOption == null) return;
        currentSelectedTemplateDoc = docOption;
        boolean isWhatsapp = docOption.contains("WhatsApp");
        if (boxEmailSubject != null) {
            boxEmailSubject.setVisible(!isWhatsapp);
            boxEmailSubject.setManaged(!isWhatsapp);
        }
        MessageTemplateService.DocumentType docType = resolveDocType(docOption);

        if (!isWhatsapp && txtMessageTemplateSubject != null) {
            String subj = templateSubjectDrafts.computeIfAbsent(docOption, k -> MessageTemplateService.getEmailSubject(docType));
            txtMessageTemplateSubject.setText(subj);
        }
        if (txtMessageTemplateBody != null) {
            String body = templateBodyDrafts.computeIfAbsent(docOption, k -> isWhatsapp ? MessageTemplateService.getWhatsappBody(docType) : MessageTemplateService.getEmailBody(docType));
            txtMessageTemplateBody.setText(body);
        }
        updateTemplatePreview();
    }

    private void saveActiveMessageTemplate() {
        if (currentSelectedTemplateDoc == null) return;
        saveTemplateFromUiToDraft(currentSelectedTemplateDoc);
    }

    private void saveAllDraftMessageTemplates() {
        java.util.Set<String> allDocs = new java.util.HashSet<>(templateBodyDrafts.keySet());
        allDocs.addAll(templateSubjectDrafts.keySet());
        allDocs.addAll(List.of(
            "Sales Invoice (Email)",
            "Quotation (Email)",
            "Purchase Bill (Email)",
            "Payment Receipt (Email)",
            "Supplier Remittance Advice (Email)",
            "Refund Settlement Confirmation (Email)",
            "Sales Return (Email)",
            "Purchase Return (Email)",
            "Sales Invoice (WhatsApp)",
            "Quotation (WhatsApp)",
            "Payment Receipt (WhatsApp)",
            "Supplier Remittance Advice (WhatsApp)"
        ));
        for (String docOption : allDocs) {
            boolean isWhatsapp = docOption.contains("WhatsApp");
            var matchedSpec = resolveSpecFromDraftKey(docOption);
            if (matchedSpec != null) {
                if (!isWhatsapp) {
                    String subj = templateSubjectDrafts.get(docOption);
                    String body = templateBodyDrafts.get(docOption);
                    if (subj != null) putSetting(matchedSpec.emailSubjectSettingKey(), subj.trim());
                    if (body != null) putSetting(matchedSpec.emailBodySettingKey(), body.trim());
                    var fmt = templateFormatDrafts.get(docOption);
                    if (fmt != null && SessionService.isAdmin()) {
                        putSetting(matchedSpec.emailFormatSettingKey(), fmt.name());
                    }
                } else {
                    String body = templateBodyDrafts.get(docOption);
                    if (body != null) putSetting(matchedSpec.whatsappBodySettingKey(), body.trim());
                }
                continue;
            }
            MessageTemplateService.DocumentType docType = resolveDocType(docOption);
            if (!isWhatsapp) {
                String subj = templateSubjectDrafts.get(docOption);
                String body = templateBodyDrafts.get(docOption);
                if (subj != null) putSetting("email.template." + docType.key() + ".subject", subj.trim());
                if (body != null) putSetting("email.template." + docType.key() + ".body", body.trim());
            } else {
                String body = templateBodyDrafts.get(docOption);
                if (body != null) putSetting("whatsapp.template." + docType.key() + ".body", body.trim());
            }
        }
    }

    private static org.example.shared.communication.NotificationTemplateCatalog.TemplateSpec resolveSpecFromDraftKey(String docOption) {
        if (docOption == null) return null;
        if (docOption.startsWith("SPEC:")) {
            int second = docOption.indexOf(':', 5);
            String key = second > 5 ? docOption.substring(5, second) : docOption.substring(5);
            return org.example.shared.communication.NotificationTemplateCatalog.byKey(key).orElse(null);
        }
        return null;
    }

    private static String draftKeyForSpec(org.example.shared.communication.NotificationTemplateCatalog.TemplateSpec spec, boolean isWa) {
        return "SPEC:" + spec.key() + ":" + (isWa ? "WhatsApp" : "Email");
    }

    private static MessageTemplateService.DocumentType resolveDocType(String option) {
        if (option == null) return MessageTemplateService.DocumentType.SALES_INVOICE;
        if (option.contains("Sales Invoice")) return MessageTemplateService.DocumentType.SALES_INVOICE;
        if (option.contains("Quotation")) return MessageTemplateService.DocumentType.QUOTATION;
        if (option.contains("Remittance") || option.contains("Supplier Remittance")) return MessageTemplateService.DocumentType.PURCHASE_REMITTANCE;
        if (option.contains("Refund Settlement") || option.contains("Refund")) return MessageTemplateService.DocumentType.REFUND_CONFIRMATION;
        if (option.contains("Purchase Return")) return MessageTemplateService.DocumentType.PURCHASE_RETURN;
        if (option.contains("Purchase")) return MessageTemplateService.DocumentType.PURCHASE_BILL;
        if (option.contains("Payment")) return MessageTemplateService.DocumentType.PAYMENT_RECEIPT;
        if (option.contains("Return")) return MessageTemplateService.DocumentType.SALES_RETURN;
        return MessageTemplateService.DocumentType.SALES_INVOICE;
    }

    private void updateTemplatePreview() {
        String selected = cmbMessageTemplateDoc == null ? "Sales Invoice (Email)" : cmbMessageTemplateDoc.getValue();
        boolean isWhatsapp = selected != null && selected.contains("WhatsApp");
        Map<String, String> tokens = MessageTemplateService.sampleTokens();
        if (txtEmailSignature != null && !txtEmailSignature.getText().isBlank()) {
            tokens.put("Signature", txtEmailSignature.getText().trim());
        }
        StringBuilder sb = new StringBuilder();
        if (!isWhatsapp && txtMessageTemplateSubject != null) {
            sb.append("Subject: ").append(MessageTemplateService.format(txtMessageTemplateSubject.getText(), tokens)).append("\n\n");
        }
        if (txtMessageTemplateBody != null) {
            sb.append(MessageTemplateService.format(txtMessageTemplateBody.getText(), tokens));
        }
        currentPreviewText = sb.toString();
        if (lblTemplatePreview != null) {
            lblTemplatePreview.setText(currentPreviewText);
        }
        if (livePreviewTooltip != null) {
            livePreviewTooltip.setText(currentPreviewText);
        } else if (btnLivePreview != null) {
            livePreviewTooltip = new Tooltip(currentPreviewText);
            livePreviewTooltip.setWrapText(true);
            btnLivePreview.setTooltip(livePreviewTooltip);
        }
    }

    @FXML
    private void browseSignatureImage() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose Signature / Stamp Image");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "Image files (*.png, *.jpg, *.jpeg)", "*.png", "*.jpg", "*.jpeg"));
        Window owner = resolveAssetChooserOwner(imgSignaturePreview);
        File selected = chooser.showOpenDialog(owner);
        if (selected != null) {
            try {
                Path assetsFolder = ConfigManager.getConfigurationFolder().resolve("assets");
                Files.createDirectories(assetsFolder);
                String name = selected.getName();
                String ext = name.contains(".") ? name.substring(name.lastIndexOf(".")) : ".png";
                Path dest = assetsFolder.resolve("email-signature" + ext);
                Files.copy(selected.toPath(), dest, StandardCopyOption.REPLACE_EXISTING);
                selectedSignatureImagePath = dest.toAbsolutePath().toString().replace('\\', '/');
            } catch (Exception ex) {
                selectedSignatureImagePath = selected.getAbsolutePath().replace('\\', '/');
            }
            putSetting("email.signature.image", selectedSignatureImagePath);
            ConfigManager.setWithoutSaving("email.signature.image", selectedSignatureImagePath);
            MessageTemplateService.setSignatureImagePath(selectedSignatureImagePath);
            updateSignatureImagePreview(selectedSignatureImagePath);
            updateTemplatePreview();
        }
    }

    @FXML
    private void previewSignatureImage() {
        try {
            if (selectedSignatureImagePath != null && !selectedSignatureImagePath.isBlank()) {
                File f = new File(selectedSignatureImagePath);
                if (f.exists()) {
                    if (!Desktop.isDesktopSupported()) throw new IllegalStateException("Preview is not supported on this computer.");
                    Desktop.getDesktop().open(f);
                    return;
                }
            }
            SettingsAssetService.openConfigured("email.signature.image", "company email signature image");
        } catch (Exception error) {
            showError(safeMessage(error));
        }
    }

    @FXML
    private void clearSignatureImage() {
        selectedSignatureImagePath = "";
        putSetting("email.signature.image", "");
        ConfigManager.setWithoutSaving("email.signature.image", "");
        MessageTemplateService.setSignatureImagePath("");
        updateSignatureImagePreview("");
        updateTemplatePreview();
    }

    private void updateSignatureImagePreview(String path) {
        if (path != null && !path.isBlank()) {
            File f = new File(path);
            if (f.exists()) {
                try {
                    if (imgSignaturePreview != null) {
                        imgSignaturePreview.setImage(new Image(f.toURI().toString()));
                    }
                    if (lblSignatureImageStatus != null) {
                        lblSignatureImageStatus.setText(f.getName());
                    }
                    return;
                } catch (Exception ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
            }
        }
        if (imgSignaturePreview != null) {
            imgSignaturePreview.setImage(null);
        }
        if (lblSignatureImageStatus != null) {
            lblSignatureImageStatus.setText("No signature image attached");
        }
    }

    @FXML
    private void showEmailSecurityInfo() {
        org.example.util.ScreenGuidanceManager.showGuidance(btnEmailSecurityInfo != null ? btnEmailSecurityInfo : settingsPageHeader, "SETTINGS_EMAIL");
    }

    @FXML
    private void showLivePreviewDialog() {
        saveActiveMessageTemplate();
        updateTemplatePreview();

        String selectedDoc = cmbMessageTemplateDoc == null ? "Sales Invoice (Email)" : cmbMessageTemplateDoc.getValue();
        if (selectedDoc == null) selectedDoc = "Sales Invoice (Email)";
        boolean isWhatsapp = selectedDoc.contains("WhatsApp");
        MessageTemplateService.DocumentType docType = resolveDocType(selectedDoc);
        org.example.documentstudio.model.DocumentType studioType = resolveStudioDocType(docType);

        Dialog<ButtonType> dialog = new OwnedDialog<>();
        dialog.setTitle("Live Output Preview");
        DialogPane pane = dialog.getDialogPane();
        pane.getButtonTypes().setAll(ButtonType.CLOSE);
        AppDialogRenderer.configureWorkspace(dialog, "info", "Live Output Preview",
                "Live Message & Output Preview: " + selectedDoc,
                "Preview real token substitution and attached signature image with live ERP records", "");

        VBox root = new VBox(14);
        root.setPrefWidth(680);
        root.getStyleClass().add("settings-preview-dialog");

        // Top bar: Record selector
        HBox selectorRow = new HBox(10);
        selectorRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Label lblRecord = new Label("Select ERP Record:");
        lblRecord.getStyleClass().add("settings-form-label");

        record DocumentChoice(String id, String label) {
            @Override public String toString() { return label; }
        }

        ComboBox<DocumentChoice> cmbRecords = new ComboBox<>();
        cmbRecords.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(cmbRecords, Priority.ALWAYS);
        cmbRecords.getStyleClass().add("approved-combo");

        List<DocumentChoice> choices = new ArrayList<>();
        choices.add(new DocumentChoice(null, "• Default Sample Record (Sample Tokens)"));

        try {
            List<org.example.documentstudio.model.DocumentSample> samples = org.example.documentstudio.service.DocumentDataService.listSamples(studioType);
            if (samples != null) {
                for (var s : samples) {
                    choices.add(new DocumentChoice(s.id(), s.label()));
                }
            }
        } catch (Exception ignored) {}

        cmbRecords.setItems(FXCollections.observableArrayList(choices));
        cmbRecords.getSelectionModel().selectFirst();

        selectorRow.getChildren().addAll(lblRecord, cmbRecords);

        // Subject box (if email)
        VBox subjectBox = new VBox(5);
        Label lblSubjectTitle = new Label("Rendered Email Subject:");
        lblSubjectTitle.getStyleClass().add("settings-form-label");
        TextField txtRenderedSubject = new TextField();
        txtRenderedSubject.setEditable(false);
        txtRenderedSubject.getStyleClass().add("approved-input");
        subjectBox.getChildren().addAll(lblSubjectTitle, txtRenderedSubject);
        if (isWhatsapp) {
            subjectBox.setVisible(false);
            subjectBox.setManaged(false);
        }

        // Body box
        VBox bodyBox = new VBox(5);
        Label lblBodyTitle = new Label("Rendered Message Body:");
        lblBodyTitle.getStyleClass().add("settings-form-label");
        TextArea txtRenderedBody = new TextArea();
        txtRenderedBody.setEditable(false);
        txtRenderedBody.setWrapText(true);
        txtRenderedBody.setPrefRowCount(10);
        txtRenderedBody.setMinHeight(200);
        txtRenderedBody.setPrefHeight(260);
        txtRenderedBody.getStyleClass().add("approved-input");
        VBox.setVgrow(txtRenderedBody, Priority.ALWAYS);
        VBox.setVgrow(bodyBox, Priority.ALWAYS);
        root.setMinHeight(520);
        bodyBox.getChildren().addAll(lblBodyTitle, txtRenderedBody);

        // Signature & Image Card
        VBox signatureCard = new VBox(8);
        signatureCard.getStyleClass().addAll("settings-subcard", "settings-signature-preview-card", "settings-preview-sig-card");

        HBox sigHeader = new HBox(8);
        sigHeader.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Label lblSigTitle = new Label("Email Signature & Attached Image Status");
        lblSigTitle.getStyleClass().add("settings-preview-sig-title");
        Region sigSpacer = new Region();
        HBox.setHgrow(sigSpacer, Priority.ALWAYS);
        Label lblSigStatusBadge = new Label();
        lblSigStatusBadge.getStyleClass().add("page-subtitle");
        sigHeader.getChildren().addAll(lblSigTitle, sigSpacer, lblSigStatusBadge);

        HBox sigContent = new HBox(12);
        sigContent.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        ImageView imgSigThumb = new ImageView();
        imgSigThumb.setFitHeight(48);
        imgSigThumb.setFitWidth(100);
        imgSigThumb.setPreserveRatio(true);
        imgSigThumb.setSmooth(true);

        StackPane imgWrapper = new StackPane(imgSigThumb);
        imgWrapper.setPrefSize(104, 52);
        imgWrapper.getStyleClass().add("settings-preview-img-wrapper");

        VBox sigDetails = new VBox(3);
        HBox.setHgrow(sigDetails, Priority.ALWAYS);
        Label lblSigPath = new Label();
        lblSigPath.getStyleClass().add("settings-preview-sig-path");
        Label lblSigNote = new Label("Appended inline automatically to all outgoing emails when {Signature} is evaluated.");
        lblSigNote.getStyleClass().add("settings-preview-sig-note");
        lblSigNote.setWrapText(true);
        sigDetails.getChildren().addAll(lblSigPath, lblSigNote);

        sigContent.getChildren().addAll(imgWrapper, sigDetails);
        signatureCard.getChildren().addAll(sigHeader, sigContent);

        final String activeSubjTpl = txtMessageTemplateSubject != null ? txtMessageTemplateSubject.getText() : "";
        final String activeBodyTpl = txtMessageTemplateBody != null ? txtMessageTemplateBody.getText() : "";
        final String activeSignatureText = txtEmailSignature != null ? txtEmailSignature.getText() : MessageTemplateService.getSignature();

        Runnable refreshPreview = () -> {
            DocumentChoice selected = cmbRecords.getValue();
            Map<String, String> tokens;
            if (selected == null || selected.id() == null) {
                tokens = MessageTemplateService.sampleTokens();
                if (activeSignatureText != null && !activeSignatureText.isBlank()) {
                    tokens.put("Signature", activeSignatureText.trim());
                }
            } else {
                try {
                    org.example.documentstudio.model.TemplateData data = org.example.documentstudio.service.DocumentDataService.load(studioType, selected.id());
                    tokens = extractPreviewTokens(data, activeSignatureText);
                } catch (Exception ex) {
                    tokens = MessageTemplateService.sampleTokens();
                    if (activeSignatureText != null && !activeSignatureText.isBlank()) {
                        tokens.put("Signature", activeSignatureText.trim());
                    }
                }
            }

            if (!isWhatsapp) {
                txtRenderedSubject.setText(MessageTemplateService.format(activeSubjTpl, tokens));
            }
            txtRenderedBody.setText(MessageTemplateService.format(activeBodyTpl, tokens));

            // Refresh signature image display
            String sigImgPath = selectedSignatureImagePath != null && !selectedSignatureImagePath.isBlank()
                    ? selectedSignatureImagePath
                    : MessageTemplateService.getSignatureImagePath();
            lblSigStatusBadge.getStyleClass().removeAll("settings-preview-badge-success", "settings-preview-badge-neutral", "settings-preview-badge-error");
            if (sigImgPath != null && !sigImgPath.isBlank()) {
                File sigFile = new File(sigImgPath);
                if (sigFile.exists() && sigFile.isFile()) {
                    try {
                        imgSigThumb.setImage(new Image(sigFile.toURI().toString()));
                        imgWrapper.setVisible(true);
                        imgWrapper.setManaged(true);
                        lblSigPath.setText(sigFile.getName());
                        lblSigStatusBadge.setText("IMAGE ATTACHED (" + (sigFile.length() / 1024) + " KB)");
                        lblSigStatusBadge.getStyleClass().add("settings-preview-badge-success");
                    } catch (Exception ex) {
                        imgSigThumb.setImage(null);
                        imgWrapper.setVisible(false);
                        imgWrapper.setManaged(false);
                        lblSigPath.setText("Image unreadable: " + sigFile.getName());
                        lblSigStatusBadge.setText("ERROR");
                        lblSigStatusBadge.getStyleClass().add("settings-preview-badge-error");
                    }
                } else {
                    imgSigThumb.setImage(null);
                    imgWrapper.setVisible(false);
                    imgWrapper.setManaged(false);
                    lblSigPath.setText("File not found on disk");
                    lblSigStatusBadge.setText("MISSING");
                    lblSigStatusBadge.getStyleClass().add("settings-preview-badge-error");
                }
            } else {
                imgSigThumb.setImage(null);
                imgWrapper.setVisible(false);
                imgWrapper.setManaged(false);
                lblSigPath.setText("No signature image attached");
                lblSigStatusBadge.setText("NO IMAGE");
                lblSigStatusBadge.getStyleClass().add("settings-preview-badge-neutral");
            }
        };

        cmbRecords.valueProperty().addListener((obs, oldV, newV) -> refreshPreview.run());
        refreshPreview.run();

        root.getChildren().addAll(selectorRow, subjectBox, bodyBox, signatureCard);
        pane.setContent(root);
        dialog.showAndWait();
    }

    private static org.example.documentstudio.model.DocumentType resolveStudioDocType(MessageTemplateService.DocumentType docType) {
        if (docType == null) return org.example.documentstudio.model.DocumentType.SALES_INVOICE;
        return switch (docType) {
            case SALES_INVOICE -> org.example.documentstudio.model.DocumentType.SALES_INVOICE;
            case QUOTATION -> org.example.documentstudio.model.DocumentType.QUOTATION;
            case PURCHASE_BILL, PURCHASE_REMITTANCE -> org.example.documentstudio.model.DocumentType.PURCHASE_INVOICE;
            case SALES_RETURN, REFUND_CONFIRMATION -> org.example.documentstudio.model.DocumentType.SALES_RETURN;
            case PURCHASE_RETURN -> org.example.documentstudio.model.DocumentType.PURCHASE_RETURN;
            case PAYMENT_RECEIPT -> org.example.documentstudio.model.DocumentType.SALES_INVOICE;
        };
    }

    private Map<String, String> extractPreviewTokens(org.example.documentstudio.model.TemplateData data, String signatureText) {
        if (data == null) return MessageTemplateService.sampleTokens();
        Map<String, String> tokens = new HashMap<>();
        String company = BrandingService.companyName();
        String phone = ConfigManager.get("company.phone", "").trim();
        String email = ConfigManager.get("company.email", "").trim();
        String sig = signatureText != null && !signatureText.isBlank() ? signatureText : MessageTemplateService.getSignature();
        sig = sig.replace("{CompanyName}", company)
                 .replace("{CompanyPhone}", phone)
                 .replace("{CompanyEmail}", email);

        String partyName = data.value("customer.name");
        if (partyName.isBlank()) partyName = data.value("supplier.name");
        if (partyName.isBlank()) partyName = data.value("party.name");
        if (partyName.isBlank()) partyName = "Customer";

        String docNo = data.value("sales.number");
        if (docNo.isBlank()) docNo = data.value("purchase.number");
        if (docNo.isBlank()) docNo = data.value("quotation.number");
        if (docNo.isBlank()) docNo = data.value("return.number");
        if (docNo.isBlank()) docNo = data.value("document.number");

        String docDate = data.value("sales.date");
        if (docDate.isBlank()) docDate = data.value("purchase.date");
        if (docDate.isBlank()) docDate = data.value("quotation.date");
        if (docDate.isBlank()) docDate = data.value("return.date");

        String total = data.value("totals.grandTotal");
        String paid = data.value("totals.paidAmount");
        String balance = data.value("totals.balanceAmount");

        tokens.put("CustomerName", partyName);
        tokens.put("PartyName", partyName);
        tokens.put("DocumentNo", docNo);
        tokens.put("DocumentDate", docDate);
        tokens.put("TotalAmount", total.isBlank() ? "₹0.00" : total);
        tokens.put("PaidAmount", paid.isBlank() ? "₹0.00" : paid);
        tokens.put("BalanceAmount", balance.isBlank() ? "₹0.00" : balance);
        tokens.put("CompanyName", company);
        tokens.put("CompanyPhone", phone);
        tokens.put("CompanyEmail", email);
        tokens.put("Signature", sig);
        return tokens;
    }

    private void insertToken(String token) {
        if (txtMessageTemplateBody == null) return;
        int caret = txtMessageTemplateBody.getCaretPosition();
        String current = txtMessageTemplateBody.getText() == null ? "" : txtMessageTemplateBody.getText();
        if (caret < 0 || caret > current.length()) caret = current.length();
        String updated = current.substring(0, caret) + token + current.substring(caret);
        txtMessageTemplateBody.setText(updated);
        txtMessageTemplateBody.positionCaret(caret + token.length());
        txtMessageTemplateBody.requestFocus();
    }

    @FXML private void insertTokenCustomer() { insertToken("{CustomerName}"); }
    @FXML private void insertTokenDocNo() { insertToken("{DocumentNo}"); }
    @FXML private void insertTokenDate() { insertToken("{DocumentDate}"); }
    @FXML private void insertTokenTotal() { insertToken("{TotalAmount}"); }
    @FXML private void insertTokenBalance() { insertToken("{BalanceAmount}"); }
    @FXML private void insertTokenPaidAmount() { insertToken("{PaidAmount}"); }
    @FXML private void insertTokenPaymentMode() { insertToken("{PaymentMode}"); }
    @FXML private void insertTokenPaymentRef() { insertToken("{PaymentReference}"); }
    @FXML private void insertTokenSignature() { insertToken("{Signature}"); }

    @FXML private void selectDeptSales() { selectActivityDepartment("Sales & Invoices", btnDeptSales); }
    @FXML private void selectDeptQuotes() { selectActivityDepartment("Quotations & RFQ", btnDeptQuotes); }
    @FXML private void selectDeptPurchases() { selectActivityDepartment("Procurement & Purchases", btnDeptPurchases); }
    @FXML private void selectDeptReturns() { selectActivityDepartment("Customer Support & Returns", btnDeptReturns); }
    @FXML private void selectDeptAccounts() { selectActivityDepartment("Accounts & Payment Receipts", btnDeptAccounts); }

    private void selectActivityDepartment(String deptName, Button activeBtn) {
        String current = (cmbActivityProfileSelect != null) ? cmbActivityProfileSelect.getValue() : null;
        if (current != null && !isUpdatingActivityUi) {
            saveActivityProfileFromUi(current);
        }
        if (cmbActivityProfileSelect != null) {
            cmbActivityProfileSelect.setValue(deptName);
        }
        loadActivityProfileIntoUi(deptName);
        if (lblActiveDepartmentBadge != null) {
            lblActiveDepartmentBadge.setText("Configuring: " + deptName);
        }
        for (Button b : List.of(btnDeptSales, btnDeptQuotes, btnDeptPurchases, btnDeptReturns, btnDeptAccounts)) {
            if (b != null) {
                b.getStyleClass().remove("settings-tab-selected");
                if (b == activeBtn) {
                    b.getStyleClass().add("settings-tab-selected");
                }
            }
        }
    }

    @FXML private void openEmailTemplateStudio() { openDedicatedTemplateStudio(false); }
    @FXML private void openWhatsappTemplateStudio() { openDedicatedTemplateStudio(true); }
    @FXML private void openTemplateStudio() { openDedicatedTemplateStudio(false); }

    private void openDedicatedTemplateStudio(boolean isWa) {
        Dialog<ButtonType> dialog = new OwnedDialog<>();
        dialog.setTitle(isWa ? "WhatsApp Message & Notification Studio" : "Email Message & Template Studio");
        DialogPane pane = dialog.getDialogPane();
        pane.getButtonTypes().setAll(ButtonType.CLOSE);
        AppDialogRenderer.configureWorkspace(dialog, isWa ? "message" : "email",
                isWa ? "WhatsApp Studio" : "Email Studio",
                isWa ? "WhatsApp Message & Notification Studio" : "Email Message & Template Studio",
                isWa ? "Customize all automated business & system WhatsApp templates with dynamic {Tokens} and live preview"
                     : "Customize all automated Email templates, choose HTML Card vs Standard Plain Text, and insert dynamic {Tokens}", "");

        Window ownerWindow = (panelWorkspace != null && panelWorkspace.getScene() != null)
                ? panelWorkspace.getScene().getWindow() : null;
        double studioWidth = ownerWindow != null ? Math.max(1220, ownerWindow.getWidth() * 0.94) : 1240;
        double studioHeight = ownerWindow != null ? Math.max(760, ownerWindow.getHeight() * 0.94) : 780;

        VBox content = new VBox(14);
        content.setPrefWidth(studioWidth - 40);
        content.setPrefHeight(studioHeight - 110);
        content.getStyleClass().add("settings-preview-dialog");
        pane.setPrefSize(studioWidth, studioHeight);
        pane.setMinSize(1100, 680);

        boolean adminAccess = SessionService.isAdmin();
        boolean superAdminAccess = SessionService.isSuperAdmin();
        var availableSpecs = org.example.shared.communication.NotificationTemplateCatalog
                .forChannelAndAccess(isWa, adminAccess, superAdminAccess);

        // Top Control Row: Category Filter + Template Selector + Per-Template Format Override + Reset
        HBox topRow = new HBox(10);
        topRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        Label lblCat = new Label("Category:");
        lblCat.getStyleClass().add("settings-form-label");
        ComboBox<String> cmbCategory = new ComboBox<>();
        cmbCategory.setPrefWidth(230);
        cmbCategory.getStyleClass().add("approved-combo");
        List<String> categoryNames = new java.util.ArrayList<>();
        categoryNames.add("All Categories");
        availableSpecs.stream()
                .map(s -> s.category().displayName())
                .distinct()
                .forEach(categoryNames::add);
        cmbCategory.setItems(FXCollections.observableArrayList(categoryNames));
        cmbCategory.setValue("All Categories");

        Label lblDoc = new Label("Template:");
        lblDoc.getStyleClass().add("settings-form-label");
        ComboBox<org.example.shared.communication.NotificationTemplateCatalog.TemplateSpec> cmbStudioDoc = new ComboBox<>();
        cmbStudioDoc.setPrefWidth(320);
        cmbStudioDoc.getStyleClass().add("approved-combo");
        cmbStudioDoc.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(org.example.shared.communication.NotificationTemplateCatalog.TemplateSpec spec) {
                return spec == null ? "" : spec.displayName();
            }

            @Override
            public org.example.shared.communication.NotificationTemplateCatalog.TemplateSpec fromString(String s) {
                return null;
            }
        });
        cmbStudioDoc.setItems(FXCollections.observableArrayList(availableSpecs));
        if (!availableSpecs.isEmpty()) {
            cmbStudioDoc.setValue(availableSpecs.getFirst());
        }

        Label lblFormatOverride = new Label("Format:");
        lblFormatOverride.getStyleClass().add("settings-form-label");
        lblFormatOverride.setVisible(!isWa);
        lblFormatOverride.setManaged(!isWa);
        ComboBox<org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode> cmbTemplateFormat = new ComboBox<>();
        cmbTemplateFormat.setPrefWidth(190);
        cmbTemplateFormat.getStyleClass().add("approved-combo");
        cmbTemplateFormat.setConverter(emailFormatModeConverter(
                cmbTemplateFormat,
                org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.INHERIT));
        cmbTemplateFormat.setItems(FXCollections.observableArrayList(
                org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.INHERIT,
                org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.HTML,
                org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.STANDARD
        ));
        cmbTemplateFormat.setDisable(!adminAccess);
        cmbTemplateFormat.setVisible(!isWa);
        cmbTemplateFormat.setManaged(!isWa);

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);

        Button btnResetTop = new Button("↺ Reset to Default");
        btnResetTop.getStyleClass().add("secondary-button");

        topRow.getChildren().addAll(lblCat, cmbCategory, lblDoc, cmbStudioDoc, lblFormatOverride, cmbTemplateFormat, topSpacer, btnResetTop);

        // Main Dual-Pane Split Area (50% Authoring on Left, 50% Live Preview on Right)
        HBox splitPane = new HBox(18);
        VBox.setVgrow(splitPane, Priority.ALWAYS);

        // ================= LEFT COLUMN: Authoring Engine =================
        VBox leftCol = new VBox(10);
        leftCol.prefWidthProperty().bind(splitPane.widthProperty().multiply(0.50));
        HBox.setHgrow(leftCol, Priority.ALWAYS);

        VBox boxSubject = new VBox(6);
        Label lblSubj = new Label("Email Subject Line:");
        lblSubj.getStyleClass().add("settings-form-label");
        TextField txtSubj = new TextField();
        txtSubj.getStyleClass().add("approved-input");
        boxSubject.getChildren().addAll(lblSubj, txtSubj);
        boxSubject.setVisible(!isWa);
        boxSubject.setManaged(!isWa);

        VBox tokenBox = new VBox(6);
        Label lblTokens = new Label("Insert Dynamic Tokens for this Event (Click to insert):");
        lblTokens.getStyleClass().add("page-subtitle");

        FlowPane tokenBar = new FlowPane(6, 6);
        tokenBar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        TextArea txtBody = new TextArea();
        txtBody.setWrapText(true);
        txtBody.setPrefRowCount(15);
        txtBody.setMinHeight(280);
        txtBody.getStyleClass().addAll("approved-input", "settings-template-body");
        VBox.setVgrow(txtBody, Priority.ALWAYS);

        tokenBox.getChildren().addAll(lblTokens, tokenBar);

        Label lblFormattingHint = new Label(isWa
                ? "WhatsApp Formatting: *bold*, _italic_, ~strikethrough~. Dynamic {Tokens} automatically inject live transaction/security data at send time."
                : "Email Modes: HTML Card wraps bullet points (• Label: Value) into styled executive tables; Standard sends clean Plain Text. Raw HTML (<html>...) is also supported.");
        lblFormattingHint.setWrapText(true);
        lblFormattingHint.getStyleClass().add("page-subtitle");

        leftCol.getChildren().addAll(boxSubject, tokenBox, txtBody, lblFormattingHint);

        // ================= RIGHT COLUMN: Executive Live Preview =================
        VBox rightCol = new VBox(10);
        rightCol.prefWidthProperty().bind(splitPane.widthProperty().multiply(0.50));
        rightCol.getStyleClass().add("settings-subcard");
        HBox.setHgrow(rightCol, Priority.ALWAYS);

        HBox previewHeaderBox = new HBox(8);
        previewHeaderBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Label lblPreviewHeader = new Label(isWa ? "WhatsApp Live Preview:" : "Live Email Preview:");
        lblPreviewHeader.getStyleClass().add("section-title");
        Label lblEffectiveMode = new Label();
        lblEffectiveMode.getStyleClass().add("page-subtitle");
        Region previewSpacer = new Region();
        HBox.setHgrow(previewSpacer, Priority.ALWAYS);

        Button btnPreviewBrowser = new Button("👁️ Preview Email in Browser");
        btnPreviewBrowser.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnPreviewBrowser.setMinWidth(210);
        btnPreviewBrowser.setVisible(!isWa);
        btnPreviewBrowser.setManaged(!isWa);
        previewHeaderBox.getChildren().addAll(lblPreviewHeader, lblEffectiveMode, previewSpacer, btnPreviewBrowser);

        Label lblPreviewSubject = new Label();
        lblPreviewSubject.setWrapText(true);
        lblPreviewSubject.getStyleClass().add("page-subtitle");
        lblPreviewSubject.setVisible(!isWa);
        lblPreviewSubject.setManaged(!isWa);

        Label lblPreviewContent = new Label();
        lblPreviewContent.setWrapText(true);
        lblPreviewContent.getStyleClass().add("settings-template-preview-text");

        ScrollPane scrollPreview = new ScrollPane(lblPreviewContent);
        scrollPreview.setFitToWidth(true);
        scrollPreview.getStyleClass().add("approved-scroll");
        VBox.setVgrow(scrollPreview, Priority.ALWAYS);

        java.util.function.Supplier<Boolean> resolveEffectiveHtml = () -> {
            if (isWa) return false;
            var override = cmbTemplateFormat.getValue();
            if (override == org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.HTML) return true;
            if (override == org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.STANDARD) return false;
            var global = cmbEmailFormatMode != null && cmbEmailFormatMode.getValue() != null
                    ? cmbEmailFormatMode.getValue()
                    : MessageTemplateService.emailFormatMode();
            return global != org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.STANDARD;
        };

        btnPreviewBrowser.setOnAction(e -> {
            try {
                var spec = cmbStudioDoc.getValue();
                if (spec == null) return;
                String sig = txtEmailSignature != null && !txtEmailSignature.getText().isBlank()
                        ? txtEmailSignature.getText().trim()
                        : MessageTemplateService.getSignature();
                Map<String, String> tokens = org.example.shared.communication.NotificationTemplateCatalog.sampleTokens(
                        BrandingService.companyName(),
                        BusinessClock.formatDate(LocalDate.now()),
                        sig
                );
                String rawBody = txtBody.getText() == null ? "" : txtBody.getText();
                boolean effectiveHtml = resolveEffectiveHtml.get();
                String html;
                if (!effectiveHtml) {
                    String resolvedSubj = MessageTemplateService.format(txtSubj.getText(), tokens);
                    String resolvedPlain = MessageTemplateService.format(rawBody, tokens);
                    html = MessageTemplateService.formatStandardPreviewHtml(resolvedSubj, resolvedPlain);
                } else if (org.example.shared.communication.TokenTemplateEngine.isHtmlContent(rawBody)) {
                    html = org.example.shared.communication.TokenTemplateEngine.formatHtmlEscaped(rawBody, tokens, java.util.Set.of());
                } else if (spec.category() == org.example.shared.communication.NotificationTemplateCatalog.Category.BUSINESS_DOCUMENTS) {
                    String body = MessageTemplateService.format(rawBody, tokens);
                    String sigBase64 = MessageTemplateService.getSignatureImageBase64();
                    String ourBankName = ConfigManager.get("payment.bankName", ConfigManager.get("company.bank.name", "")).trim();
                    String ourAccNo = ConfigManager.get("payment.accountNumber", ConfigManager.get("company.bank.account", "")).trim();
                    String ourIfsc = ConfigManager.get("payment.ifsc", ConfigManager.get("company.bank.ifsc", "")).trim();
                    boolean hasBank = !ourBankName.isBlank() || !ourAccNo.isBlank() || !ourIfsc.isBlank();
                    String statusUrl = MessageTemplateService.buildPublicPaymentStatusUrl(tokens.get("DocumentNo"), 125000.00);
                    var sampleCtx = new MessageTemplateService.RichEmailContext(
                            tokens.get("CustomerName"),
                            BusinessClock.formatDate(LocalDate.now()),
                            BusinessClock.formatDate(LocalDate.now().plusDays(15)),
                            tokens.getOrDefault("PartyGstin", "24ABCDE1234F1Z5"),
                            "NEFT / Bank Transfer",
                            tokens.get("PaymentReference"),
                            "INV-2026-0042",
                            105932.20,
                            19067.80,
                            "CGST 9% + SGST 9%",
                            List.of(
                                    new MessageTemplateService.LineItemPreview("Heavy Duty Lathe Assembly", "8458", "2 Nos", "₹ 45,000.00", "18% (₹ 16,200.00)", "₹ 1,06,200.00"),
                                    new MessageTemplateService.LineItemPreview("Precision Chuck Calibration", "9031", "1 Set", "₹ 15,932.20", "18% (₹ 2,867.80)", "₹ 18,800.00")
                            )
                    );
                    html = MessageTemplateService.formatExecutiveHtmlEmail(
                            spec.displayName(),
                            "PARTIAL",
                            tokens.get("DocumentNo"),
                            BusinessClock.formatDate(LocalDate.now()),
                            tokens.get("CustomerName"),
                            125000.00,
                            75000.00,
                            50000.00,
                            body,
                            "payment".equals(spec.key()) || "purchase_remittance".equals(spec.key()) || "refund_confirmation".equals(spec.key()) ? hasBank : false,
                            ourBankName,
                            ourAccNo,
                            ourIfsc,
                            tokens.get("CustomerName"),
                            tokens.get("PaymentReference"),
                            statusUrl,
                            sigBase64 != null && !sigBase64.isBlank(),
                            sigBase64,
                            sampleCtx
                    );
                } else if ("auth_otp".equals(spec.key())) {
                    html = MessageTemplateService.formatOtpEmailHtml(tokens.getOrDefault("UserName", "admin"), "Sign-In Verification", tokens.getOrDefault("OtpCode", "482910"));
                } else {
                    String resolvedPlain = MessageTemplateService.format(rawBody, tokens);
                    html = MessageTemplateService.buildTemplatePreviewCardHtml(
                            spec.category().displayName(),
                            spec.key(),
                            spec.displayName(),
                            resolvedPlain,
                            tokens.getOrDefault("CustomerName", BrandingService.companyName())
                    );
                }
                Path tempHtml = Files.createTempFile("dse-email-preview-", ".html");
                tempHtml.toFile().deleteOnExit();
                Files.writeString(tempHtml, html, java.nio.charset.StandardCharsets.UTF_8);
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(tempHtml.toUri());
                } else if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                    Desktop.getDesktop().open(tempHtml.toFile());
                } else {
                    new ProcessBuilder("cmd", "/c", "start", '\"' + tempHtml.toFile().getAbsolutePath() + '\"').start();
                }
            } catch (Exception ex) {
                org.example.util.AppDialogService.error(panelHost, "Browser Preview Error", "Failed to open browser preview: " + ex.getMessage());
            }
        });

        rightCol.getChildren().addAll(previewHeaderBox, lblPreviewSubject, scrollPreview);
        splitPane.getChildren().addAll(leftCol, rightCol);

        // Reactive Preview Update Engine
        Runnable updatePreview = () -> {
            var spec = cmbStudioDoc.getValue();
            if (spec == null) return;
            String sig = txtEmailSignature != null && !txtEmailSignature.getText().isBlank()
                    ? txtEmailSignature.getText().trim()
                    : MessageTemplateService.getSignature();
            Map<String, String> tokens = org.example.shared.communication.NotificationTemplateCatalog.sampleTokens(
                    BrandingService.companyName(),
                    BusinessClock.formatDate(LocalDate.now()),
                    sig
            );
            if (!isWa) {
                boolean effHtml = resolveEffectiveHtml.get();
                lblEffectiveMode.setText(effHtml ? "[Mode: HTML Card]" : "[Mode: Standard Plain Text]");
                lblPreviewSubject.setText("SUBJECT: " + MessageTemplateService.format(txtSubj.getText(), tokens));
            }
            lblPreviewContent.setText(MessageTemplateService.format(txtBody.getText(), tokens));
        };

        java.util.function.Consumer<org.example.shared.communication.NotificationTemplateCatalog.TemplateSpec> rebuildTokenButtons = spec -> {
            tokenBar.getChildren().clear();
            if (spec == null) return;
            for (String token : spec.tokens()) {
                Button btnTok = new Button(token);
                btnTok.getStyleClass().add("secondary-button");
                btnTok.setOnAction(e -> {
                    int pos = txtBody.getCaretPosition();
                    txtBody.insertText(pos, token);
                    txtBody.requestFocus();
                });
                tokenBar.getChildren().add(btnTok);
            }
        };

        java.util.function.Consumer<org.example.shared.communication.NotificationTemplateCatalog.TemplateSpec> loadStudioDoc = spec -> {
            if (spec == null) return;
            String draftKey = draftKeyForSpec(spec, isWa);
            if (!isWa) {
                String s = templateSubjectDrafts.computeIfAbsent(draftKey, k -> MessageTemplateService.getEmailSubject(spec.key()));
                txtSubj.setText(s);
                var fmt = templateFormatDrafts.computeIfAbsent(draftKey, k ->
                        org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.parse(
                                ConfigManager.get(spec.emailFormatSettingKey(), "INHERIT"),
                                org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.INHERIT));
                cmbTemplateFormat.setValue(fmt);
            }
            String b = templateBodyDrafts.computeIfAbsent(draftKey, k -> isWa
                    ? MessageTemplateService.getWhatsappBody(spec.key())
                    : MessageTemplateService.getEmailBody(spec.key()));
            txtBody.setText(b);
            rebuildTokenButtons.accept(spec);
            updatePreview.run();
        };

        cmbCategory.valueProperty().addListener((obs, o, newCat) -> {
            var filtered = availableSpecs.stream()
                    .filter(s -> "All Categories".equals(newCat) || s.category().displayName().equals(newCat))
                    .toList();
            var prev = cmbStudioDoc.getValue();
            if (prev != null) {
                String k = draftKeyForSpec(prev, isWa);
                if (!isWa) {
                    templateSubjectDrafts.put(k, txtSubj.getText());
                    if (cmbTemplateFormat.getValue() != null) templateFormatDrafts.put(k, cmbTemplateFormat.getValue());
                }
                templateBodyDrafts.put(k, txtBody.getText());
            }
            cmbStudioDoc.setItems(FXCollections.observableArrayList(filtered));
            if (!filtered.isEmpty()) {
                cmbStudioDoc.setValue(filtered.getFirst());
            }
        });

        cmbStudioDoc.valueProperty().addListener((obs, o, n) -> {
            if (o != null) {
                String k = draftKeyForSpec(o, isWa);
                if (!isWa) {
                    templateSubjectDrafts.put(k, txtSubj.getText());
                    if (cmbTemplateFormat.getValue() != null) templateFormatDrafts.put(k, cmbTemplateFormat.getValue());
                }
                templateBodyDrafts.put(k, txtBody.getText());
            }
            if (n != null) loadStudioDoc.accept(n);
        });

        cmbTemplateFormat.valueProperty().addListener((obs, o, n) -> updatePreview.run());
        txtSubj.textProperty().addListener((obs, o, n) -> updatePreview.run());
        txtBody.textProperty().addListener((obs, o, n) -> updatePreview.run());

        loadStudioDoc.accept(cmbStudioDoc.getValue());

        btnResetTop.setOnAction(e -> {
            var cur = cmbStudioDoc.getValue();
            if (cur == null) return;
            if (isWa) {
                txtBody.setText(cur.defaultWhatsappBody() == null ? "" : cur.defaultWhatsappBody());
            } else {
                txtSubj.setText(cur.defaultEmailSubject() == null ? "" : cur.defaultEmailSubject());
                txtBody.setText(cur.defaultEmailBody() == null ? "" : cur.defaultEmailBody());
                cmbTemplateFormat.setValue(org.example.shared.communication.NotificationTemplateCatalog.EmailFormatMode.INHERIT);
            }
            updatePreview.run();
        });

        // Bottom Bar
        HBox bottomBar = new HBox(12);
        bottomBar.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button btnClose = new Button("Close");
        btnClose.getStyleClass().add("secondary-button");
        btnClose.setOnAction(e -> dialog.close());

        Button btnSaveApply = new Button("💾 Save & Apply Templates");
        btnSaveApply.getStyleClass().addAll("approved-button", "approved-primary-button");
        btnSaveApply.setOnAction(e -> {
            var cur = cmbStudioDoc.getValue();
            if (cur != null) {
                String k = draftKeyForSpec(cur, isWa);
                if (!isWa) {
                    templateSubjectDrafts.put(k, txtSubj.getText());
                    if (cmbTemplateFormat.getValue() != null) templateFormatDrafts.put(k, cmbTemplateFormat.getValue());
                }
                templateBodyDrafts.put(k, txtBody.getText());
            }
            saveActiveMessageTemplate();
            saveAllDraftMessageTemplates();
            ConfigManager.save();
            dialog.close();
            Platform.runLater(() -> {
                Node ownerNode = panelHost != null ? panelHost : panelScroll;
                AppDialogService.success(ownerNode, "Templates Saved",
                        isWa ? "WhatsApp notification templates were saved and synced across the company."
                             : "Email templates & format preferences were saved and synced across the company.");
            });
        });

        bottomBar.getChildren().addAll(spacer, btnClose, btnSaveApply);

        content.getChildren().addAll(topRow, splitPane, bottomBar);
        pane.setContent(content);
        dialog.showAndWait();
    }

    @FXML private void resetCurrentTemplate() {
        if (cmbMessageTemplateDoc == null) return;
        String selected = cmbMessageTemplateDoc.getValue();
        if (selected == null) return;
        MessageTemplateService.DocumentType docType = resolveDocType(selected);
        boolean isWhatsapp = selected.contains("WhatsApp");
        if (isWhatsapp) {
            String defaultBody = MessageTemplateService.defaultWhatsappBody(docType);
            if (txtMessageTemplateBody != null) txtMessageTemplateBody.setText(defaultBody);
        } else {
            String defaultSubj = MessageTemplateService.defaultEmailSubject(docType);
            String defaultBody = MessageTemplateService.defaultEmailBody(docType);
            if (txtMessageTemplateSubject != null) txtMessageTemplateSubject.setText(defaultSubj);
            if (txtMessageTemplateBody != null) txtMessageTemplateBody.setText(defaultBody);
        }
        updateTemplatePreview();
    }

    private void saveNotificationSettings() {
        LinkedHashMap<String, Boolean> categories = new LinkedHashMap<>();
        categories.put("sales", selected(chkNotifySales));
        categories.put("purchases", selected(chkNotifyPurchases));
        categories.put("quotations", selected(chkNotifyQuotations));
        categories.put("returns", selected(chkNotifyReturns));
        categories.put("payments", selected(chkNotifyPayments));
        categories.put("inventory", selected(chkNotifyInventory));
        categories.put("banking", selected(chkNotifyBanking));
        categories.put("reports", selected(chkNotifyReports));
        categories.put("reminders", selected(chkNotifyReminders));
        categories.put("communication", selected(chkNotifyCommunication));
        categories.put("approval", selected(chkNotifyApproval));
        categories.put("imports", selected(chkNotifyImports));
        categories.put("backup", selected(chkNotifyBackup));
        categories.put("update", selected(chkNotifyUpdate));
        categories.put("security", true);
        categories.put("system", selected(chkNotifySystem));
        categories.put("gst", selected(chkNotifyGst));
        categories.put("eway", selected(chkNotifyEway));
        categories.put("tally", selected(chkNotifyTally));
        categories.put("ledger", selected(chkNotifyLedger));
        categories.put("crm", selected(chkNotifyCrm));
        categories.put("barcode", selected(chkNotifyBarcode));
        categories.put("licensing", selected(chkNotifyLicensing));
        categories.put("sync", selected(chkNotifySync));
        NotificationPreferenceService.save(new NotificationPreferenceService.Preferences(
                selected(chkNotifications), selected(chkNotificationToasts), categories));
    }

    private void applyNotificationPreferences(NotificationPreferenceService.Preferences preferences) {
        if (preferences == null) return;
        if (chkNotifications != null) chkNotifications.setSelected(preferences.enabled());
        if (chkNotificationToasts != null) chkNotificationToasts.setSelected(preferences.toasts());
        setNotificationCategory(chkNotifySales, preferences, "sales");
        setNotificationCategory(chkNotifyPurchases, preferences, "purchases");
        setNotificationCategory(chkNotifyQuotations, preferences, "quotations");
        setNotificationCategory(chkNotifyReturns, preferences, "returns");
        setNotificationCategory(chkNotifyPayments, preferences, "payments");
        setNotificationCategory(chkNotifyInventory, preferences, "inventory");
        setNotificationCategory(chkNotifyBanking, preferences, "banking");
        setNotificationCategory(chkNotifyReports, preferences, "reports");
        setNotificationCategory(chkNotifyReminders, preferences, "reminders");
        setNotificationCategory(chkNotifyCommunication, preferences, "communication");
        setNotificationCategory(chkNotifyApproval, preferences, "approval");
        setNotificationCategory(chkNotifyImports, preferences, "imports");
        setNotificationCategory(chkNotifyBackup, preferences, "backup");
        setNotificationCategory(chkNotifyUpdate, preferences, "update");
        setNotificationCategory(chkNotifySystem, preferences, "system");
        setNotificationCategory(chkNotifyGst, preferences, "gst");
        setNotificationCategory(chkNotifyEway, preferences, "eway");
        setNotificationCategory(chkNotifyTally, preferences, "tally");
        setNotificationCategory(chkNotifyLedger, preferences, "ledger");
        setNotificationCategory(chkNotifyCrm, preferences, "crm");
        setNotificationCategory(chkNotifyBarcode, preferences, "barcode");
        setNotificationCategory(chkNotifyLicensing, preferences, "licensing");
        setNotificationCategory(chkNotifySync, preferences, "sync");
        if (chkNotifySecurity != null) { chkNotifySecurity.setSelected(true); chkNotifySecurity.setDisable(true); }
        setNotificationCategoriesDisabled(!preferences.enabled());
    }

    private void setNotificationCategory(CheckBox box, NotificationPreferenceService.Preferences preferences, String category) {
        if (box != null) box.setSelected(preferences.categoryEnabled(category));
    }

    private boolean selected(CheckBox box) { return box != null && box.isSelected(); }

    private void setNotificationCategoriesDisabled(boolean disabled) {
        CheckBox[] boxes = {chkNotifySales, chkNotifyPurchases, chkNotifyQuotations, chkNotifyReturns, chkNotifyPayments,
                chkNotifyInventory, chkNotifyBanking, chkNotifyReports, chkNotifyReminders, chkNotifyCommunication,
                chkNotifyApproval, chkNotifyImports, chkNotifyBackup, chkNotifyUpdate, chkNotifySystem,
                chkNotifyGst, chkNotifyEway, chkNotifyTally, chkNotifyLedger, chkNotifyCrm, chkNotifyBarcode,
                chkNotifyLicensing, chkNotifySync};
        for (CheckBox box : boxes) if (box != null) box.setDisable(disabled);
        if (chkNotifySecurity != null) chkNotifySecurity.setDisable(true);
    }

    private String text(TextInputControl control) {
        return SettingsFieldSupport.text(control == null ? null : control.getText());
    }


    private String upper(TextInputControl control) {
        return SettingsFieldSupport.upper(control == null ? null : control.getText());
    }


    private String valueOrEmpty(ComboBox<String> comboBox) {
        return comboBox == null || comboBox.getValue() == null ? "" : comboBox.getValue().trim();
    }

    @FXML
    private void openRemoteAccessDialog() {
        RemoteAccessDialogController.show(panelHost != null && panelHost.getScene() != null ? panelHost.getScene().getWindow() : null);
    }

    @FXML
    private void openEmailOutbox() {
        org.example.util.EmailOutboxDialog.show(panelEmail != null ? panelEmail : settingsPageHeader);
    }

    /* =========================================================
       SECTION OPERATIONAL GUIDANCE
       ========================================================= */

    @FXML
    private void showSectionGuide() {
        String key = switch (activeSection) {
            case COMPANY -> "SETTINGS_COMPANY";
            case PAYMENT -> "SETTINGS_PAYMENT";
            case INVOICE -> "SETTINGS_INVOICE";
            case NOTIFICATIONS -> "SETTINGS_NOTIFICATIONS";
            case EMAIL -> "SETTINGS_EMAIL";
            case WHATSAPP -> "SETTINGS_WHATSAPP";
            case SECURITY -> "SETTINGS_SECURITY";
            case WORKSPACE -> "SETTINGS_WORKSPACE";
            case SHORTCUTS -> "SETTINGS_SHORTCUTS";
            case UPDATES -> "SETTINGS_UPDATES";
            case MODULES -> "SETTINGS_MODULES";
            case SHOWCASE -> "SETTINGS_SHOWCASE";
        };
        org.example.util.ScreenGuidanceManager.showGuidance(btnSectionGuide != null ? btnSectionGuide : settingsPageHeader, key);
    }

    @FXML private void showGlGuide() { org.example.util.ScreenGuidanceManager.showGuidance(btnGuideGl != null ? btnGuideGl : settingsPageHeader, "SETTINGS_MODULES_GL"); }
    @FXML private void showGstGuide() { org.example.util.ScreenGuidanceManager.showGuidance(btnGuideGst != null ? btnGuideGst : settingsPageHeader, "SETTINGS_MODULES_GST"); }
    @FXML private void showAutomationsGuide() { org.example.util.ScreenGuidanceManager.showGuidance(btnGuideAutomations != null ? btnGuideAutomations : settingsPageHeader, "SETTINGS_MODULES_AUTOMATIONS"); }
    @FXML private void showBriefingGuide() { org.example.util.ScreenGuidanceManager.showGuidance(btnGuideBriefing != null ? btnGuideBriefing : settingsPageHeader, "SETTINGS_MODULES_BRIEFING"); }
    @FXML private void showBatchSerialGuide() { org.example.util.ScreenGuidanceManager.showGuidance(btnGuideBatchSerial != null ? btnGuideBatchSerial : settingsPageHeader, "SETTINGS_MODULES_BATCH_SERIAL"); }
    @FXML private void showCollectionsGuide() { org.example.util.ScreenGuidanceManager.showGuidance(btnGuideCollections != null ? btnGuideCollections : settingsPageHeader, "SETTINGS_MODULES_COLLECTIONS"); }
    @FXML private void showBankRulesGuide() { org.example.util.ScreenGuidanceManager.showGuidance(btnGuideBankRules != null ? btnGuideBankRules : settingsPageHeader, "SETTINGS_MODULES_BANK_RULES"); }

    /* =========================================================
       EMAIL TEST
       ========================================================= */

    @FXML
    private void testEmail() {
        ensureSectionLoaded(Section.EMAIL);
        if (!saveValues(Section.EMAIL)) {
            return;
        }

        String recipient = txtSmtpEmail.getText() == null ? "" : txtSmtpEmail.getText().trim();
        if (recipient.isBlank()) {
            warn("Enter the sending email address first.");
            showEmail();
            return;
        }

        LiveOperationDialog.run(panelWorkspace, "Testing Email Delivery", "email",
            "Connecting to SMTP server and validating configuration...",
            reporter -> {
                reporter.stage(1, 3, "Validating SMTP credentials...");
                if (ConfigManager.isSharedClient()) {
                    new org.example.api.authority.BusinessEmailClient().test(recipient);
                } else {
                    reporter.stage(2, 3, "Connecting to SMTP server and transmitting message...");
                    EmailService.send(
                        recipient,
                        org.example.service.BrandingService.applicationName() + " email test",
                        "Your " + org.example.service.BrandingService.applicationName() + " email configuration is working correctly."
                    );
                }
                reporter.stage(3, 3, "Delivery confirmed.");
                reporter.log("Test email successfully delivered to " + recipient);
            },
            () -> {
                org.example.util.AppDialogService.success(panelWorkspace, "Test email sent",
                    "Test email sent successfully to " + recipient + ".");
            },
            failure -> {
                showError(EmailFailureMessages.forAdministrator((Exception) failure));
            }
        );
    }

    private String activityKeyForOption(String option) {
        if (option == null) return "sale";
        if (option.contains("Sales")) return "sale";
        if (option.contains("Quote") || option.contains("Quotation")) return "quote";
        if (option.contains("Purchase") || option.contains("Procurement")) return "purchase";
        if (option.contains("Return")) return "return";
        if (option.contains("Accounts") || option.contains("Payment")) return "accounts";
        return "sale";
    }

    private void loadActivityProfileIntoUi(String option) {
        isUpdatingActivityUi = true;
        try {
            String key = activityKeyForOption(option);
            String name = ConfigManager.get("email.profile." + key + ".name", "");
            String email = ConfigManager.get("email.profile." + key + ".email", "");
            String pwd = ConfigManager.get("email.profile." + key + ".password", "");
            if (org.example.shared.SecretValueCodec.isEncrypted(pwd)) {
                try { pwd = org.example.shared.SecretValueCodec.decrypt(pwd); } catch (Exception ignored) {}
            }
            String host = ConfigManager.get("email.profile." + key + ".host", "");
            String port = ConfigManager.get("email.profile." + key + ".port", "587");
            String sig = ConfigManager.get("email.signature." + key, "");

            if (txtProfileSenderName != null) txtProfileSenderName.setText(name);
            if (txtProfileSenderEmail != null) txtProfileSenderEmail.setText(email);
            if (txtProfileSenderPassword != null) {
                txtProfileSenderPassword.setText(pwd);
                txtProfileSenderPassword.setPromptText(pwd.isBlank() ? "Dedicated app password" : "Configured");
            }
            if (txtProfileSenderHost != null) txtProfileSenderHost.setText(host);
            if (txtProfileSenderPort != null) txtProfileSenderPort.setText(port.isBlank() ? "587" : port);
            if (txtProfileCustomSignature != null) txtProfileCustomSignature.setText(sig);
            if (chkEnableDedicatedProfile != null) {
                chkEnableDedicatedProfile.setSelected(!email.isBlank());
            }
        } finally {
            isUpdatingActivityUi = false;
        }
    }

    private void saveActivityProfileFromUi(String option) {
        if (isUpdatingActivityUi) return;
        String key = activityKeyForOption(option);
        if (txtProfileSenderEmail == null) return;
        boolean enabled = chkEnableDedicatedProfile != null && chkEnableDedicatedProfile.isSelected();
        String name = txtProfileSenderName == null ? "" : txtProfileSenderName.getText().trim();
        String email = enabled ? txtProfileSenderEmail.getText().trim() : "";
        String pwd = txtProfileSenderPassword == null ? "" : txtProfileSenderPassword.getText().trim();
        String host = txtProfileSenderHost == null ? "" : txtProfileSenderHost.getText().trim();
        String port = txtProfileSenderPort == null ? "587" : txtProfileSenderPort.getText().trim();
        String sig = txtProfileCustomSignature == null ? "" : txtProfileCustomSignature.getText().trim();

        putSetting("email.profile." + key + ".name", name);
        ConfigManager.setWithoutSaving("email.profile." + key + ".name", name);
        putSetting("email.profile." + key + ".email", email);
        ConfigManager.setWithoutSaving("email.profile." + key + ".email", email);

        if (!pwd.isBlank()) {
            String encrypted = org.example.shared.SecretValueCodec.encrypt(pwd);
            putSetting("email.profile." + key + ".password", encrypted);
            ConfigManager.setWithoutSaving("email.profile." + key + ".password", encrypted);
        }
        putSetting("email.profile." + key + ".host", host);
        ConfigManager.setWithoutSaving("email.profile." + key + ".host", host);
        putSetting("email.profile." + key + ".port", port.isBlank() ? "587" : port);
        ConfigManager.setWithoutSaving("email.profile." + key + ".port", port.isBlank() ? "587" : port);
        putSetting("email.signature." + key, sig);
        ConfigManager.setWithoutSaving("email.signature." + key, sig);
    }

    @FXML
    private void testActivityProfileEmail() {
        String option = cmbActivityProfileSelect == null ? "Sales & Invoices" : cmbActivityProfileSelect.getValue();
        String actKey = activityKeyForOption(option);
        saveActivityProfileFromUi(option);
        var profile = org.example.service.EmailService.resolveSenderProfile(actKey);
        String recipient = profile.email();
        if (recipient.isBlank()) {
            recipient = txtSmtpEmail != null ? txtSmtpEmail.getText().trim() : "";
        }
        if (recipient.isBlank()) {
            warn("Enter an email address for this department first.");
            return;
        }
        final String target = recipient;
        LiveOperationDialog.run(panelWorkspace, "Testing Department Email", "email",
            "Connecting to SMTP server for " + profile.displayName() + "...",
            reporter -> {
                reporter.stage(1, 2, "Connecting to SMTP server and validating credentials...");
                org.example.service.EmailService.send(target,
                    org.example.service.BrandingService.applicationName() + " " + profile.displayName() + " Email Test",
                    "Your " + profile.displayName() + " email configuration is functioning correctly.",
                    null, null, profile);
                reporter.stage(2, 2, "Test email delivered successfully.");
            },
            () -> org.example.util.AppDialogService.success(panelWorkspace, "Test Email Sent",
                    "Department test email was successfully delivered to " + target + "."),
            failure -> showError(failure.getMessage() == null ? "Department email test failed." : failure.getMessage())
        );
    }

    /* =========================================================
       VALIDATION
       ========================================================= */

    private boolean validateSettings(Section section) {
        if (SessionService.isAdmin() && section == Section.WORKSPACE && cmbDeploymentMode != null) {
            boolean requestedShared = cmbDeploymentMode.getSelectionModel().getSelectedIndex() == 1;
            DeploymentMode currentMode = effectiveDeploymentMode();
            if (currentMode == DeploymentMode.LOCAL && requestedShared) {
                String normalized;
                try { normalized = DeploymentConnectionService.normalize(txtCompanyServerUrl.getText()); }
                catch (IllegalArgumentException exception) { warn(exception.getMessage()); showWorkspace(); return false; }
                if (!normalized.equals(validatedCompanyServerUrl)) {
                    warn("Test the company server connection before changing this PC to shared-client mode.");
                    showWorkspace();
                    return false;
                }
                ButtonType connect = new ButtonType("Connect to Existing Server", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
                ButtonType cancel = new ButtonType("Cancel", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
                OwnedAlert confirmation = new OwnedAlert(Alert.AlertType.CONFIRMATION,
                        "This PC already has a local " + org.example.service.BrandingService.applicationName() + " company.\n\n"
                                + "Connect to Existing Server will NOT upload or overwrite the local company. "
                                + "The local workspace is preserved as a recovery copy, and after restart this PC will use the verified company server only.\n\n"
                                + "If this local company should become the server company instead, choose Cancel and complete the Local to Server promotion process first.",
                        cancel, connect);
                confirmation.setHeaderText("Local company detected");
                if (confirmation.showAndWait().orElse(cancel) != connect) { showWorkspace(); return false; }
                localToSharedConnectionConfirmed = true;
            }
            if (currentMode == DeploymentMode.SHARED_CLIENT && !requestedShared) {
                warn("A shared company cannot be changed back to local mode with a simple toggle. Create and verify a standalone company copy first.");
                showWorkspace();
                return false;
            }
        }
        if (SessionService.isAdmin() && section == Section.WORKSPACE
                && cmbDeploymentMode != null && cmbDeploymentMode.getSelectionModel().getSelectedIndex() == 1) {
            try {
                String normalized = DeploymentConnectionService.normalize(txtCompanyServerUrl.getText());
                if (!normalized.equals(validatedCompanyServerUrl)) {
                    warn("Test the company server connection before saving shared-client mode.");
                    showWorkspace();
                    return false;
                }
            } catch (IllegalArgumentException exception) {
                warn(exception.getMessage());
                showWorkspace();
                return false;
            }
        }
        if (SessionService.isAdmin() && section == Section.SECURITY && txtSessionTimeoutMinutes != null) {
            try {
                int timeout = Integer.parseInt(txtSessionTimeoutMinutes.getText().trim());
                int warning = Integer.parseInt(txtSessionWarningMinutes.getText().trim());
                if (timeout < 5 || timeout > 120) throw new IllegalArgumentException("Session timeout must be between 5 and 120 minutes.");
                if (warning < 1 || warning >= timeout) throw new IllegalArgumentException("Session warning must be at least 1 minute and less than the timeout.");
            } catch (NumberFormatException e) {
                warn("Session timeout and warning must be whole minutes."); showSecurity(); return false;
            } catch (IllegalArgumentException e) {
                warn(e.getMessage()); showSecurity(); return false;
            }
        }
        if (section == Section.PAYMENT && !validatePaymentDetails()) {
            showPayment();
            return false;
        }
        if (section == Section.EMAIL && !validateEmailSettings()) {
            showEmail();
            return false;
        }
        if (section == Section.SHORTCUTS && !validateShortcutSettings()) {
            showShortcuts();
            return false;
        }
        return true;
    }
    private boolean validatePaymentDetails() {
        SettingsValidationSupport.PaymentResult result = SettingsValidationSupport.validatePayment(
                txtUpiId.getText(), txtAccountNumber.getText(), txtIfsc.getText(),
                txtBankMatchRoundingTolerance.getText());
        if (!result.valid()) {
            warn(result.message());
            return false;
        }
        txtBankMatchRoundingTolerance.setText(result.normalizedTolerance());
        return true;
    }
    private boolean validateEmailSettings() {
        String error = SettingsValidationSupport.emailPortError(txtSmtpPort.getText());
        if (error != null) {
            warn(error);
            return false;
        }
        return true;
    }


    private void warn(String message) {

        new OwnedAlert(
            Alert.AlertType.WARNING,
            message,
            ButtonType.OK
        ).showAndWait();
    }

    private void showError(String message) {

        new OwnedAlert(
            Alert.AlertType.ERROR,
            message == null
                ? "An unexpected error occurred."
                : message,
            ButtonType.OK
        ).showAndWait();
    }

    private void saveUpdateSettings() {
        putSetting("update.channel", ConfigManager.isUpdateChannelManagedByEnvironment()
                ? ConfigManager.getEffectiveUpdateChannel()
                : (cmbUpdateChannel.getValue() == null ? "STABLE" : cmbUpdateChannel.getValue()));
        putSetting("update.checkAtStartup", String.valueOf(chkUpdateAtStartup.isSelected()));
        putSetting("update.downloadInBackground", String.valueOf(chkDownloadInBackground.isSelected()));
    }

    private String formatUpdateTimestamp(String raw) { return SettingsFieldSupport.formatUpdateTimestamp(raw); }

    private void loadModulesSettings() {
        if (chkGlEnabled != null) chkGlEnabled.setSelected(ConfigManager.getBoolean("module.gl.enabled", ConfigManager.getBoolean("accounting.gl.enabled", true)));
        if (chkGlAutoPost != null) chkGlAutoPost.setSelected(ConfigManager.getBoolean("module.gl.autoPost", true));
        if (chkGlTrialBalance != null) chkGlTrialBalance.setSelected(ConfigManager.getBoolean("module.gl.trialBalance", true));
        if (chkGstEnabled != null) chkGstEnabled.setSelected(ConfigManager.getBoolean("module.gst.enabled", ConfigManager.getBoolean("compliance.gst.enabled", true)));
        if (chkGstAuto2bMatch != null) chkGstAuto2bMatch.setSelected(ConfigManager.getBoolean("module.gst.auto2bMatch", true));
        if (chkGstPosGating != null) chkGstPosGating.setSelected(ConfigManager.getBoolean("module.gst.posGating", true));
        if (chkTdsEnabled != null) chkTdsEnabled.setSelected(ConfigManager.getBoolean("module.tds.enabled", true));
        if (chkThreeWayMatch != null) chkThreeWayMatch.setSelected(ConfigManager.getBoolean("module.automation.threeWayMatch", ConfigManager.getBoolean("automation.threeway.enabled", true)));
        if (chkAutoDraftDebitNote != null) chkAutoDraftDebitNote.setSelected(ConfigManager.getBoolean("module.automation.autoDraftDebitNote", true));
        if (chkStockAutoReorder != null) chkStockAutoReorder.setSelected(ConfigManager.getBoolean("module.automation.stockAutoReorder", ConfigManager.getBoolean("automation.reorder.enabled", true)));
        if (chkCreditHardStop != null) chkCreditHardStop.setSelected(ConfigManager.getBoolean("module.automation.creditHardStop", ConfigManager.getBoolean("credit_control.hard_stop", false)));
        if (chkDailyBriefing != null) chkDailyBriefing.setSelected(ConfigManager.getBoolean("module.briefing.daily", ConfigManager.getBoolean("automation.briefing.enabled", false)));
        if (chkBriefingWa != null) chkBriefingWa.setSelected(ConfigManager.getBoolean("module.briefing.whatsapp", true));
        if (chkBriefingEmail != null) chkBriefingEmail.setSelected(ConfigManager.getBoolean("module.briefing.email", true));
        if (txtBriefingPhone != null) txtBriefingPhone.setText(ConfigManager.get("module.briefing.phone", ""));
        if (txtBriefingEmails != null) txtBriefingEmails.setText(ConfigManager.get("module.briefing.emails", ""));

        if (txtBriefingPhone != null && vboxBriefingPhone != null && !Boolean.TRUE.equals(txtBriefingPhone.getProperties().get("chipbox.attached"))) {
            txtBriefingPhone.getProperties().put("chipbox.attached", Boolean.TRUE);
            org.example.util.RecipientChipBox.attach(vboxBriefingPhone, txtBriefingPhone, org.example.util.RecipientChipBox.ChannelType.WHATSAPP);
        }
        if (txtBriefingEmails != null && vboxBriefingEmail != null && !Boolean.TRUE.equals(txtBriefingEmails.getProperties().get("chipbox.attached"))) {
            txtBriefingEmails.getProperties().put("chipbox.attached", Boolean.TRUE);
            org.example.util.RecipientChipBox.attach(vboxBriefingEmail, txtBriefingEmails, org.example.util.RecipientChipBox.ChannelType.EMAIL);
        }

        if (chkCadenceDaily != null) chkCadenceDaily.setGraphic(IconFactory.compactIcon("calendar", 14));
        if (chkCadenceWeekly != null) chkCadenceWeekly.setGraphic(IconFactory.compactIcon("clock", 14));
        if (chkCadenceMonthly != null) chkCadenceMonthly.setGraphic(IconFactory.compactIcon("document", 14));
        if (chkCadenceQuarterly != null) chkCadenceQuarterly.setGraphic(IconFactory.compactIcon("analytics", 14));
        if (chkCadenceHalfYearly != null) chkCadenceHalfYearly.setGraphic(IconFactory.compactIcon("reports", 14));
        if (chkCadenceYearly != null) chkCadenceYearly.setGraphic(IconFactory.compactIcon("finance", 14));

        String cadences = ConfigManager.get("module.briefing.cadences", "DAILY").toUpperCase(Locale.ROOT);
        if (chkCadenceDaily != null) chkCadenceDaily.setSelected(cadences.contains("DAILY"));
        if (chkCadenceWeekly != null) chkCadenceWeekly.setSelected(cadences.contains("WEEKLY"));
        if (chkCadenceMonthly != null) chkCadenceMonthly.setSelected(cadences.contains("MONTHLY"));
        if (chkCadenceQuarterly != null) chkCadenceQuarterly.setSelected(cadences.contains("QUARTERLY"));
        if (chkCadenceHalfYearly != null) chkCadenceHalfYearly.setSelected(cadences.contains("HALF_YEARLY"));
        if (chkCadenceYearly != null) chkCadenceYearly.setSelected(cadences.contains("YEARLY"));

        if (cmbBriefingPeriodMode != null && cmbBriefingPeriodMode.getItems().isEmpty()) {
            cmbBriefingPeriodMode.getItems().setAll(
                    "Standard Indian Financial Year (01 April – 31 March)",
                    "Custom 12-Month Period (Start Date + 12 Months)"
            );
        }
        String periodMode = ConfigManager.get("module.briefing.period.mode", "INDIAN_FY");
        if (cmbBriefingPeriodMode != null) {
            cmbBriefingPeriodMode.setValue("CUSTOM_12M".equalsIgnoreCase(periodMode)
                    ? "Custom 12-Month Period (Start Date + 12 Months)"
                    : "Standard Indian Financial Year (01 April – 31 March)");
        }

        if (cmbBriefingCustomStart != null && cmbBriefingCustomStart.getItems().isEmpty()) {
            cmbBriefingCustomStart.getItems().setAll(
                    "01 January (Calendar Year)",
                    "01 February",
                    "01 March",
                    "01 April (Standard Indian FY)",
                    "01 May",
                    "01 June",
                    "01 July",
                    "01 August",
                    "01 September",
                    "01 October",
                    "01 November (Diwali / Samvat)",
                    "01 December"
            );
        }
        String customStart = ConfigManager.get("module.briefing.period.custom_start", "11-01");
        if (cmbBriefingCustomStart != null) {
            cmbBriefingCustomStart.setValue(switch (customStart) {
                case "01-01" -> "01 January (Calendar Year)";
                case "02-01" -> "01 February";
                case "03-01" -> "01 March";
                case "04-01" -> "01 April (Standard Indian FY)";
                case "05-01" -> "01 May";
                case "06-01" -> "01 June";
                case "07-01" -> "01 July";
                case "08-01" -> "01 August";
                case "09-01" -> "01 September";
                case "10-01" -> "01 October";
                case "12-01" -> "01 December";
                default -> "01 November (Diwali / Samvat)";
            });
        }

        Runnable updatePeriodNotice = () -> {
            boolean isCustom = cmbBriefingPeriodMode != null && cmbBriefingPeriodMode.getValue() != null
                    && cmbBriefingPeriodMode.getValue().startsWith("Custom");
            if (vboxCustomPeriodStart != null) {
                vboxCustomPeriodStart.setVisible(isCustom);
                vboxCustomPeriodStart.setManaged(isCustom);
            }
            if (lblActivePeriodNotice != null) {
                if (isCustom) {
                    String sel = cmbBriefingCustomStart != null && cmbBriefingCustomStart.getValue() != null
                            ? cmbBriefingCustomStart.getValue() : "01 November";
                    String startDesc = sel.contains("(") ? sel.substring(0, sel.indexOf("(")).trim() : sel;
                    lblActivePeriodNotice.setText("Active Annual Period: Custom 12-Month Cycle Starting " + startDesc + " (+12 Months)");
                } else {
                    lblActivePeriodNotice.setText("Active Annual Period: 01 April to 31 March (Standard Indian Financial Year)");
                }
            }
        };
        if (cmbBriefingPeriodMode != null && !Boolean.TRUE.equals(cmbBriefingPeriodMode.getProperties().get("sub.bound"))) {
            cmbBriefingPeriodMode.getProperties().put("sub.bound", Boolean.TRUE);
            cmbBriefingPeriodMode.valueProperty().addListener((o, oldV, newV) -> updatePeriodNotice.run());
        }
        if (cmbBriefingCustomStart != null && !Boolean.TRUE.equals(cmbBriefingCustomStart.getProperties().get("sub.bound"))) {
            cmbBriefingCustomStart.getProperties().put("sub.bound", Boolean.TRUE);
            cmbBriefingCustomStart.valueProperty().addListener((o, oldV, newV) -> updatePeriodNotice.run());
        }
        updatePeriodNotice.run();

        if (txtBriefingPortalUrl != null) {
            txtBriefingPortalUrl.setText(ConfigManager.get("company.publicPortalUrl", ""));
        }
        if (chkBatchSerialTracking != null) chkBatchSerialTracking.setSelected(ConfigManager.getBoolean("module.inventory.batchSerialTracking", true));

        if (cmbCollectionsCooldownHours != null && cmbCollectionsCooldownHours.getItems().isEmpty()) {
            cmbCollectionsCooldownHours.getItems().setAll("24 Hours", "48 Hours", "72 Hours");
        }
        if (chkCollectionsEnabled != null) chkCollectionsEnabled.setSelected(ConfigManager.getBoolean("module.collections.enabled", true));
        if (chkCollectionsWhatsapp != null) chkCollectionsWhatsapp.setSelected(ConfigManager.getBoolean("module.collections.whatsapp", true));
        if (chkCollectionsEmail != null) chkCollectionsEmail.setSelected(ConfigManager.getBoolean("module.collections.email", true));
        if (chkCollectionsAttachPdf != null) chkCollectionsAttachPdf.setSelected(ConfigManager.getBoolean("module.collections.attachStatementPdf", true));
        if (cmbCollectionsCooldownHours != null) {
            String hrs = ConfigManager.get("module.collections.cooldownHours", "48").trim();
            cmbCollectionsCooldownHours.setValue(switch (hrs) {
                case "24" -> "24 Hours";
                case "72" -> "72 Hours";
                default -> "48 Hours";
            });
        }
        if (chkBankRulesEnabled != null) chkBankRulesEnabled.setSelected(ConfigManager.getBoolean("module.bankRules.enabled", true));
        if (chkBankRulesSuggestOnImport != null) chkBankRulesSuggestOnImport.setSelected(ConfigManager.getBoolean("module.bankRules.suggestOnImport", true));
        if (chkBankRulesAutoApplyOnImport != null) chkBankRulesAutoApplyOnImport.setSelected(ConfigManager.getBoolean("module.bankRules.autoApplyOnImport", false));
        if (chkBankRulesPromptSave != null) chkBankRulesPromptSave.setSelected(ConfigManager.getBoolean("module.bankRules.promptSaveOnAction", true));

        setupModuleGuideButtonsAndTooltips();
        bindModuleSubToggleStates();
    }

    private void setupModuleGuideButtonsAndTooltips() {
        setupModuleGuideButton(btnGuideGl, "Operational guidance for General Ledger & Accounting");
        setupModuleGuideButton(btnGuideGst, "Operational guidance for GST Compliance & GSTR-2B");
        setupModuleGuideButton(btnGuideAutomations, "Operational guidance for Smart Automations Suite");
        setupModuleGuideButton(btnGuideBriefing, "Operational guidance for Executive Daily Briefing");
        setupModuleGuideButton(btnGuideBatchSerial, "Operational guidance for Warehouse, Batch & Serial Registry");
        setupModuleGuideButton(btnGuideCollections, "Operational guidance for Overdue Collections & Aging Dispatch");
        setupModuleGuideButton(btnGuideBankRules, "Operational guidance for Bank Statement Smart Rules");

        if (chkGlAutoPost != null) chkGlAutoPost.setTooltip(new Tooltip("Auto-posts Dr/Cr Journal Vouchers on invoice creation.\nExample: Tax Invoice ₹1,18,000 auto-posts Dr. Customer ₹1,18,000 | Cr. Sales ₹1,00,000 | Cr. GST ₹18,000."));
        if (chkGlTrialBalance != null) chkGlTrialBalance.setTooltip(new Tooltip("Maintains live real-time Trial Balance debit/credit equality.\nExample: Every voucher immediately recalculates ledger balances for instant export."));
        if (chkGstAuto2bMatch != null) chkGstAuto2bMatch.setTooltip(new Tooltip("Auto-reconciles Purchase Bills against government GSTR-2B JSON.\nExample: Fuzzy-matches GSTIN, bill no, and tax amounts within ₹1 tolerance."));
        if (chkGstPosGating != null) chkGstPosGating.setTooltip(new Tooltip("Strict Place of Supply tax determination gating.\nExample: Blocks IGST on intra-state customer GSTINs to prevent audit penalties."));
        if (chkTdsEnabled != null) chkTdsEnabled.setTooltip(new Tooltip("Section 194Q & 206C TDS/TCS auto-withholding.\nExample: Deducts 0.1% TDS on cumulative vendor purchases exceeding ₹50 Lakhs in FY."));
        if (chkThreeWayMatch != null) chkThreeWayMatch.setTooltip(new Tooltip("Smart 3-way matching between PO, GRN, and Purchase Bill.\nExample: Flags quantity variances (short goods) and price hikes before payment authorization."));
        if (chkAutoDraftDebitNote != null) chkAutoDraftDebitNote.setTooltip(new Tooltip("Auto-drafts debit note for short shipments or damaged items.\nExample: PO 50 units, GRN 45 units -> drafts ₹2,500 Debit Note for 5 missing units."));
        if (chkStockAutoReorder != null) chkStockAutoReorder.setTooltip(new Tooltip("Dynamic safety stock monitoring with reorder alerts.\nExample: Stock reaches 28 units (7-day buffer) -> triggers dashboard alert and draft PO."));
        if (chkCreditHardStop != null) chkCreditHardStop.setTooltip(new Tooltip("Blocks sales invoicing when customer has overdue bills or exceeds credit limit.\nExample: Overdue bill of ₹1,15,000 pending > 30 days -> F9 invoice creation is hard-blocked."));
    }

    private void setupModuleGuideButton(Button btn, String tip) {
        if (btn == null) return;
        btn.setText("");
        btn.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
        btn.setTooltip(new Tooltip(tip));
        btn.setAccessibleText(tip);
    }

    private void bindModuleSubToggleStates() {
        Runnable syncCollections = () -> {
            boolean on = chkCollectionsEnabled == null || chkCollectionsEnabled.isSelected();
            if (chkCollectionsWhatsapp != null) chkCollectionsWhatsapp.setDisable(!on);
            if (chkCollectionsEmail != null) chkCollectionsEmail.setDisable(!on);
            if (chkCollectionsAttachPdf != null) chkCollectionsAttachPdf.setDisable(!on);
            if (cmbCollectionsCooldownHours != null) cmbCollectionsCooldownHours.setDisable(!on);
        };
        if (chkCollectionsEnabled != null && !Boolean.TRUE.equals(chkCollectionsEnabled.getProperties().get("sub.bound"))) {
            chkCollectionsEnabled.getProperties().put("sub.bound", Boolean.TRUE);
            chkCollectionsEnabled.selectedProperty().addListener((obs, o, n) -> syncCollections.run());
        }
        syncCollections.run();

        Runnable syncBankRules = () -> {
            boolean on = chkBankRulesEnabled == null || chkBankRulesEnabled.isSelected();
            if (chkBankRulesSuggestOnImport != null) chkBankRulesSuggestOnImport.setDisable(!on);
            if (chkBankRulesAutoApplyOnImport != null) chkBankRulesAutoApplyOnImport.setDisable(!on);
            if (chkBankRulesPromptSave != null) chkBankRulesPromptSave.setDisable(!on);
        };
        if (chkBankRulesEnabled != null && !Boolean.TRUE.equals(chkBankRulesEnabled.getProperties().get("sub.bound"))) {
            chkBankRulesEnabled.getProperties().put("sub.bound", Boolean.TRUE);
            chkBankRulesEnabled.selectedProperty().addListener((obs, o, n) -> syncBankRules.run());
        }
        syncBankRules.run();
    }

    private void saveModulesSettings() {
        if (chkGlEnabled != null) {
            String val = String.valueOf(chkGlEnabled.isSelected());
            putSetting("module.gl.enabled", val);
            putSetting("accounting.gl.enabled", val);
        }
        if (chkGlAutoPost != null) putSetting("module.gl.autoPost", String.valueOf(chkGlAutoPost.isSelected()));
        if (chkGlTrialBalance != null) putSetting("module.gl.trialBalance", String.valueOf(chkGlTrialBalance.isSelected()));
        if (chkGstEnabled != null) {
            String val = String.valueOf(chkGstEnabled.isSelected());
            putSetting("module.gst.enabled", val);
            putSetting("compliance.gst.enabled", val);
        }
        if (chkGstAuto2bMatch != null) putSetting("module.gst.auto2bMatch", String.valueOf(chkGstAuto2bMatch.isSelected()));
        if (chkGstPosGating != null) putSetting("module.gst.posGating", String.valueOf(chkGstPosGating.isSelected()));
        if (chkTdsEnabled != null) putSetting("module.tds.enabled", String.valueOf(chkTdsEnabled.isSelected()));
        if (chkThreeWayMatch != null) {
            String val = String.valueOf(chkThreeWayMatch.isSelected());
            putSetting("module.automation.threeWayMatch", val);
            putSetting("automation.threeway.enabled", val);
        }
        if (chkAutoDraftDebitNote != null) putSetting("module.automation.autoDraftDebitNote", String.valueOf(chkAutoDraftDebitNote.isSelected()));
        if (chkStockAutoReorder != null) {
            String val = String.valueOf(chkStockAutoReorder.isSelected());
            putSetting("module.automation.stockAutoReorder", val);
            putSetting("automation.reorder.enabled", val);
        }
        if (chkCreditHardStop != null) {
            String val = String.valueOf(chkCreditHardStop.isSelected());
            putSetting("module.automation.creditHardStop", val);
            putSetting("credit_control.hard_stop", val);
        }
        if (chkDailyBriefing != null) {
            String val = String.valueOf(chkDailyBriefing.isSelected());
            putSetting("module.briefing.daily", val);
            putSetting("automation.briefing.enabled", val);
        }
        if (chkBriefingWa != null) putSetting("module.briefing.whatsapp", String.valueOf(chkBriefingWa.isSelected()));
        if (chkBriefingEmail != null) putSetting("module.briefing.email", String.valueOf(chkBriefingEmail.isSelected()));
        if (txtBriefingPhone != null) putSetting("module.briefing.phone", text(txtBriefingPhone));
        if (txtBriefingEmails != null) putSetting("module.briefing.emails", text(txtBriefingEmails));

        List<String> activeCadences = new ArrayList<>();
        if (chkCadenceDaily != null && chkCadenceDaily.isSelected()) activeCadences.add("DAILY");
        if (chkCadenceWeekly != null && chkCadenceWeekly.isSelected()) activeCadences.add("WEEKLY");
        if (chkCadenceMonthly != null && chkCadenceMonthly.isSelected()) activeCadences.add("MONTHLY");
        if (chkCadenceQuarterly != null && chkCadenceQuarterly.isSelected()) activeCadences.add("QUARTERLY");
        if (chkCadenceHalfYearly != null && chkCadenceHalfYearly.isSelected()) activeCadences.add("HALF_YEARLY");
        if (chkCadenceYearly != null && chkCadenceYearly.isSelected()) activeCadences.add("YEARLY");
        putSetting("module.briefing.cadences", activeCadences.isEmpty() ? "DAILY" : String.join(",", activeCadences));

        if (cmbBriefingPeriodMode != null && cmbBriefingPeriodMode.getValue() != null) {
            boolean isCustom = cmbBriefingPeriodMode.getValue().startsWith("Custom");
            putSetting("module.briefing.period.mode", isCustom ? "CUSTOM_12M" : "INDIAN_FY");
        }
        if (cmbBriefingCustomStart != null && cmbBriefingCustomStart.getValue() != null) {
            String val = cmbBriefingCustomStart.getValue();
            String code = val.startsWith("01 Jan") ? "01-01"
                    : (val.startsWith("01 Feb") ? "02-01"
                    : (val.startsWith("01 Mar") ? "03-01"
                    : (val.startsWith("01 Apr") ? "04-01"
                    : (val.startsWith("01 May") ? "05-01"
                    : (val.startsWith("01 Jun") ? "06-01"
                    : (val.startsWith("01 Jul") ? "07-01"
                    : (val.startsWith("01 Aug") ? "08-01"
                    : (val.startsWith("01 Sep") ? "09-01"
                    : (val.startsWith("01 Oct") ? "10-01"
                    : (val.startsWith("01 Dec") ? "12-01" : "11-01"))))))))));
            putSetting("module.briefing.period.custom_start", code);
        }
        if (txtBriefingPortalUrl != null) {
            putSetting("company.publicPortalUrl", text(txtBriefingPortalUrl));
        }
        if (chkBatchSerialTracking != null) putSetting("module.inventory.batchSerialTracking", String.valueOf(chkBatchSerialTracking.isSelected()));
        if (chkCollectionsEnabled != null) putSetting("module.collections.enabled", String.valueOf(chkCollectionsEnabled.isSelected()));
        if (chkCollectionsWhatsapp != null) putSetting("module.collections.whatsapp", String.valueOf(chkCollectionsWhatsapp.isSelected()));
        if (chkCollectionsEmail != null) putSetting("module.collections.email", String.valueOf(chkCollectionsEmail.isSelected()));
        if (chkCollectionsAttachPdf != null) putSetting("module.collections.attachStatementPdf", String.valueOf(chkCollectionsAttachPdf.isSelected()));
        if (cmbCollectionsCooldownHours != null) {
            String sel = cmbCollectionsCooldownHours.getValue();
            String hours = sel != null && sel.startsWith("24") ? "24" : (sel != null && sel.startsWith("72") ? "72" : "48");
            putSetting("module.collections.cooldownHours", hours);
        }
        if (chkBankRulesEnabled != null) putSetting("module.bankRules.enabled", String.valueOf(chkBankRulesEnabled.isSelected()));
        if (chkBankRulesSuggestOnImport != null) putSetting("module.bankRules.suggestOnImport", String.valueOf(chkBankRulesSuggestOnImport.isSelected()));
        if (chkBankRulesAutoApplyOnImport != null) putSetting("module.bankRules.autoApplyOnImport", String.valueOf(chkBankRulesAutoApplyOnImport.isSelected()));
        if (chkBankRulesPromptSave != null) putSetting("module.bankRules.promptSaveOnAction", String.valueOf(chkBankRulesPromptSave.isSelected()));
    }

    @FXML private void testExecutiveBriefingNow() {
        saveModulesSettings();
        String cadence = "DAILY";
        if (chkCadenceDaily != null && chkCadenceDaily.isSelected()) {
            cadence = "DAILY";
        } else if (chkCadenceWeekly != null && chkCadenceWeekly.isSelected()) {
            cadence = "WEEKLY";
        } else if (chkCadenceMonthly != null && chkCadenceMonthly.isSelected()) {
            cadence = "MONTHLY";
        } else if (chkCadenceQuarterly != null && chkCadenceQuarterly.isSelected()) {
            cadence = "QUARTERLY";
        } else if (chkCadenceHalfYearly != null && chkCadenceHalfYearly.isSelected()) {
            cadence = "HALF_YEARLY";
        } else if (chkCadenceYearly != null && chkCadenceYearly.isSelected()) {
            cadence = "YEARLY";
        }
        final String targetCadence = cadence;
        if (btnTestBriefing != null) btnTestBriefing.setDisable(true);
        org.example.util.UiTaskExecutor.submitAction(
                "executive-briefing-test",
                () -> new org.example.api.support.SupportApiClient().triggerExecutiveBriefing(true, targetCadence),
                res -> {
                    if (btnTestBriefing != null) btnTestBriefing.setDisable(false);
                    if (res != null && res.success()) {
                        new OwnedAlert(Alert.AlertType.INFORMATION, "Executive Briefing (" + targetCadence + ") Test Dispatched!\n\n" + res.message(), ButtonType.OK).showAndWait();
                    } else {
                        String msg = res != null ? res.message() : "Unknown response from server";
                        new OwnedAlert(Alert.AlertType.WARNING, "Executive Briefing Test Result:\n\n" + msg, ButtonType.OK).showAndWait();
                    }
                },
                err -> {
                    if (btnTestBriefing != null) btnTestBriefing.setDisable(false);
                    new OwnedAlert(Alert.AlertType.ERROR, "Failed to dispatch executive briefing:\n\n" + err.getMessage(), ButtonType.OK).showAndWait();
                }
        );
    }


    @FXML private void previewShowcaseInBrowser() {
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create("http://localhost:8089/index.html"));
        } catch (Exception ex) {
            new OwnedAlert(Alert.AlertType.INFORMATION, "Showcase preview URL: http://localhost:8089/index.html\nEnsure preview server is running.", ButtonType.OK).showAndWait();
        }
    }

    @FXML private void launchShowcaseStudio() {
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create("https://web-uat.jasviindustries.in/admin/#view-settings-showcase"));
        } catch (Exception ex) {
            new OwnedAlert(Alert.AlertType.INFORMATION, "Launch 3D Showcase Studio URL: https://web-uat.jasviindustries.in/admin/#view-settings-showcase", ButtonType.OK).showAndWait();
        }
    }


    /* =========================================================
       WEBSITE & 3D SHOWCASE STUDIO
       ========================================================= */
    private TextField txtShowcaseCompanyName;
    private TextField txtShowcaseTagline;
    private TextField txtShowcasePortalUrl;
    private TextField txtShowcaseHeroBadge;
    private TextField txtShowcaseHeroHeadline;
    private TextArea txtShowcaseHeroLead;
    private TextField txtShowcasePrimaryCtaLabel;
    private TextField txtShowcasePrimaryCtaAnchor;
    private TextField txtShowcaseSecondaryCtaLabel;
    private TextField txtShowcaseSecondaryCtaAnchor;
    private Label lblShowcaseServerUrl;
    private VBox machineryContainer;
    private final List<ShowcaseMachineRow> showcaseMachines = new ArrayList<>();

    private static class ShowcaseMachineRow {
        String id;
        TextField txtTitle = new TextField();
        TextField txtBadge = new TextField();
        TextArea txtDesc = new TextArea();
        TextField txtImage = new TextField();
        TextField txtSpec1Key = new TextField();
        TextField txtSpec1Val = new TextField();
        TextField txtSpec2Key = new TextField();
        TextField txtSpec2Val = new TextField();
        CheckBox chkActive = new CheckBox("Active on Website");
        VBox cardNode;
    }

    private VBox buildShowcaseStudioPanel() {
        VBox root = new VBox(16);
        root.setMaxWidth(Double.MAX_VALUE);
        root.getStyleClass().addAll("settings-card", "settings-card-tall-compact");

        // 1. Header Card with Quick Actions
        VBox headerBox = new VBox(8);
        HBox topRow = new HBox(12);
        topRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        VBox titleCol = new VBox(3);
        HBox.setHgrow(titleCol, javafx.scene.layout.Priority.ALWAYS);
        Label title = new Label("Website & 3D Showcase Studio");
        title.getStyleClass().add("settings-section-title");
        Label desc = new Label("Live 3D interactive machinery catalog, specifications, and website hero section.");
        desc.setWrapText(true);
        desc.getStyleClass().add("settings-section-description");
        titleCol.getChildren().addAll(title, desc);

        Button btnLaunchShowcase = new Button("Launch 3D Showcase (Browser)");
        btnLaunchShowcase.setGraphic(org.example.util.IconFactory.compactIcon("showcase", 14));
        btnLaunchShowcase.getStyleClass().addAll("approved-button", "approved-indigo-button");
        btnLaunchShowcase.setOnAction(e -> openBrowserUrl("http://localhost:8089/index.html"));

        Button btnOpenWebAdmin = new Button("Open Web Admin Studio");
        btnOpenWebAdmin.setGraphic(org.example.util.IconFactory.compactIcon("admin", 14));
        btnOpenWebAdmin.getStyleClass().addAll("approved-button", "approved-purple-button");
        btnOpenWebAdmin.setOnAction(e -> openBrowserUrl("http://localhost:8089/admin/index.html#/settings"));

        Button btnReload = new Button("Reload from Server");
        btnReload.setGraphic(org.example.util.IconFactory.compactIcon("refresh", 14));
        btnReload.getStyleClass().addAll("approved-button", "approved-teal-button");
        btnReload.setOnAction(e -> loadShowcaseData());

        Button btnPublish = new Button("Publish Showcase");
        btnPublish.setGraphic(org.example.util.IconFactory.compactIcon("cloud-upload", 14));
        btnPublish.getStyleClass().addAll("approved-button", "approved-primary-button");
        btnPublish.setOnAction(e -> save());

        topRow.getChildren().addAll(titleCol, btnLaunchShowcase, btnOpenWebAdmin, btnReload, btnPublish);

        HBox serverStatusRow = new HBox(8);
        serverStatusRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Label serverDot = new Label("●");
        serverDot.getStyleClass().addAll("status-positive", "settings-field-hint", "showcase-server-dot");
        lblShowcaseServerUrl = new Label("Showcase Web Server Active: http://localhost:8089 (Live interactive 3D model viewer)");
        lblShowcaseServerUrl.getStyleClass().addAll("page-subtitle", "settings-field-hint", "showcase-server-url");
        serverStatusRow.getChildren().addAll(serverDot, lblShowcaseServerUrl);

        headerBox.getChildren().addAll(topRow, serverStatusRow);
        root.getChildren().addAll(headerBox, new Separator());

        // 2. Hero Section Card
        VBox heroCard = new VBox(10);
        heroCard.getStyleClass().add("settings-subcard");
        Label heroTitle = new Label("Hero Section & Website Branding");
        heroTitle.getStyleClass().addAll("settings-form-label", "bold-label");
        Label heroDesc = new Label("Configure the primary headline, company identity, and call-to-action buttons on the public website.");
        heroDesc.getStyleClass().add("settings-field-hint");

        GridPane heroGrid = new GridPane();
        heroGrid.setHgap(16);
        heroGrid.setVgap(10);

        txtShowcaseCompanyName = new TextField();
        txtShowcaseCompanyName.setPromptText("Company Name (e.g. JASVI INDUSTRIES)");
        txtShowcaseCompanyName.getStyleClass().add("approved-input");

        txtShowcaseTagline = new TextField();
        txtShowcaseTagline.setPromptText("Tagline (e.g. Precision Engineering)");
        txtShowcaseTagline.getStyleClass().add("approved-input");

        txtShowcasePortalUrl = new TextField();
        txtShowcasePortalUrl.setPromptText("Portal URL");
        txtShowcasePortalUrl.getStyleClass().add("approved-input");

        txtShowcaseHeroBadge = new TextField();
        txtShowcaseHeroBadge.setPromptText("Hero Badge (e.g. Next-Gen Industrial Digital Engineering)");
        txtShowcaseHeroBadge.getStyleClass().add("approved-input");

        txtShowcaseHeroHeadline = new TextField();
        txtShowcaseHeroHeadline.setPromptText("Headline (e.g. Precision Machining. Zero Compromise.)");
        txtShowcaseHeroHeadline.getStyleClass().add("approved-input");

        txtShowcaseHeroLead = new TextArea();
        txtShowcaseHeroLead.setPrefRowCount(2);
        txtShowcaseHeroLead.setWrapText(true);
        txtShowcaseHeroLead.setPromptText("Lead description text for public visitors");
        txtShowcaseHeroLead.getStyleClass().add("approved-input");

        txtShowcasePrimaryCtaLabel = new TextField();
        txtShowcasePrimaryCtaLabel.setPromptText("Primary Button Text");
        txtShowcasePrimaryCtaLabel.getStyleClass().add("approved-input");

        txtShowcasePrimaryCtaAnchor = new TextField();
        txtShowcasePrimaryCtaAnchor.setPromptText("Primary Target Anchor (e.g. #rfq)");
        txtShowcasePrimaryCtaAnchor.getStyleClass().add("approved-input");

        txtShowcaseSecondaryCtaLabel = new TextField();
        txtShowcaseSecondaryCtaLabel.setPromptText("Secondary Button Text");
        txtShowcaseSecondaryCtaLabel.getStyleClass().add("approved-input");

        txtShowcaseSecondaryCtaAnchor = new TextField();
        txtShowcaseSecondaryCtaAnchor.setPromptText("Secondary Target Anchor (e.g. #showcase-3d)");
        txtShowcaseSecondaryCtaAnchor.getStyleClass().add("approved-input");

        heroGrid.add(new Label("Company Name:"), 0, 0);
        heroGrid.add(txtShowcaseCompanyName, 1, 0);
        heroGrid.add(new Label("Tagline:"), 2, 0);
        heroGrid.add(txtShowcaseTagline, 3, 0);

        heroGrid.add(new Label("Hero Badge:"), 0, 1);
        heroGrid.add(txtShowcaseHeroBadge, 1, 1);
        heroGrid.add(new Label("Portal URL:"), 2, 1);
        heroGrid.add(txtShowcasePortalUrl, 3, 1);

        heroGrid.add(new Label("Main Headline:"), 0, 2);
        heroGrid.add(txtShowcaseHeroHeadline, 1, 2, 3, 1);

        heroGrid.add(new Label("Lead Text:"), 0, 3);
        heroGrid.add(txtShowcaseHeroLead, 1, 3, 3, 1);

        heroGrid.add(new Label("Primary CTA:"), 0, 4);
        heroGrid.add(txtShowcasePrimaryCtaLabel, 1, 4);
        heroGrid.add(new Label("Target Anchor:"), 2, 4);
        heroGrid.add(txtShowcasePrimaryCtaAnchor, 3, 4);

        heroGrid.add(new Label("Secondary CTA:"), 0, 5);
        heroGrid.add(txtShowcaseSecondaryCtaLabel, 1, 5);
        heroGrid.add(new Label("Target Anchor:"), 2, 5);
        heroGrid.add(txtShowcaseSecondaryCtaAnchor, 3, 5);

        heroCard.getChildren().addAll(heroTitle, heroDesc, heroGrid);
        root.getChildren().addAll(heroCard, new Separator());

        // 3. Workstations & 3D Machinery Catalog
        VBox machCard = new VBox(10);
        machCard.getStyleClass().add("settings-subcard");
        HBox machHeaderRow = new HBox(12);
        machHeaderRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        VBox machTitleCol = new VBox(2);
        HBox.setHgrow(machTitleCol, javafx.scene.layout.Priority.ALWAYS);
        Label machTitle = new Label("Workstations & 3D Interactive Models Catalog");
        machTitle.getStyleClass().addAll("settings-form-label", "bold-label");
        Label machDesc = new Label("Manage high-precision CNC stations, metrology suites, technical specifications, and 3D preview assets.");
        machDesc.getStyleClass().add("settings-field-hint");
        machTitleCol.getChildren().addAll(machTitle, machDesc);

        Button btnAddMachine = new Button("+ Add Workstation");
        btnAddMachine.setGraphic(org.example.util.IconFactory.compactIcon("plus", 14));
        btnAddMachine.getStyleClass().addAll("approved-button", "approved-emerald-button");
        btnAddMachine.setOnAction(e -> {
            var mRow = new ShowcaseMachineRow();
            mRow.id = "mach-" + System.currentTimeMillis();
            mRow.txtTitle.setText("New Industrial Workstation");
            mRow.txtBadge.setText("Precision Unit");
            mRow.txtDesc.setText("Industrial manufacturing equipment specifications.");
            mRow.txtImage.setText("assets/images/machine_vmc_5axis.jpg");
            mRow.txtSpec1Key.setText("Accuracy");
            mRow.txtSpec1Val.setText("±0.005 mm");
            mRow.chkActive.setSelected(true);
            renderMachineCard(mRow);
            showcaseMachines.add(mRow);
        });

        machHeaderRow.getChildren().addAll(machTitleCol, btnAddMachine);

        machineryContainer = new VBox(12);
        machCard.getChildren().addAll(machHeaderRow, machineryContainer);
        root.getChildren().add(machCard);

        return root;
    }

    private void renderMachineCard(ShowcaseMachineRow row) {
        VBox card = new VBox(8);
        card.getStyleClass().addAll("settings-subcard", "card", "approved-card");
        row.cardNode = card;

        HBox top = new HBox(10);
        top.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        Label lblName = new Label("Workstation:");
        lblName.getStyleClass().addAll("bold-value-label", "field-label");
        row.txtTitle.setPromptText("Machine Name");
        row.txtTitle.getStyleClass().add("approved-input");
        HBox.setHgrow(row.txtTitle, javafx.scene.layout.Priority.ALWAYS);

        row.txtBadge.setPromptText("Badge (e.g. 5-Axis VMC)");
        row.txtBadge.getStyleClass().add("approved-input");
        row.txtBadge.setPrefWidth(160);

        row.chkActive.getStyleClass().add("approved-checkbox");

        Button btnDelete = new Button("Remove");
        btnDelete.setGraphic(org.example.util.IconFactory.compactIcon("delete", 13));
        btnDelete.getStyleClass().addAll("approved-button", "approved-danger-button");
        btnDelete.setOnAction(e -> {
            showcaseMachines.remove(row);
            if (machineryContainer != null) machineryContainer.getChildren().remove(card);
        });

        top.getChildren().addAll(lblName, row.txtTitle, row.txtBadge, row.chkActive, btnDelete);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(6);

        row.txtDesc.setPrefRowCount(2);
        row.txtDesc.setWrapText(true);
        row.txtDesc.setPromptText("Description of the machine and capabilities");
        row.txtDesc.getStyleClass().add("approved-input");

        row.txtImage.setPromptText("Image / 3D Asset URL (e.g. assets/images/machine_vmc_5axis.jpg)");
        row.txtImage.getStyleClass().add("approved-input");

        row.txtSpec1Key.setPromptText("Spec 1 Name (e.g. Working Area)");
        row.txtSpec1Key.getStyleClass().add("approved-input");
        row.txtSpec1Val.setPromptText("Spec 1 Value (e.g. 1200 x 800 mm)");
        row.txtSpec1Val.getStyleClass().add("approved-input");

        row.txtSpec2Key.setPromptText("Spec 2 Name (e.g. Spindle Speed)");
        row.txtSpec2Key.getStyleClass().add("approved-input");
        row.txtSpec2Val.setPromptText("Spec 2 Value (e.g. 15,000 RPM)");
        row.txtSpec2Val.getStyleClass().add("approved-input");

        grid.add(new Label("Description:"), 0, 0);
        grid.add(row.txtDesc, 1, 0, 3, 1);

        grid.add(new Label("Asset URL:"), 0, 1);
        grid.add(row.txtImage, 1, 1, 3, 1);

        grid.add(new Label("Specification 1:"), 0, 2);
        grid.add(row.txtSpec1Key, 1, 2);
        grid.add(row.txtSpec1Val, 2, 2);

        grid.add(new Label("Specification 2:"), 0, 3);
        grid.add(row.txtSpec2Key, 1, 3);
        grid.add(row.txtSpec2Val, 2, 3);

        card.getChildren().addAll(top, grid);
        if (machineryContainer != null) machineryContainer.getChildren().add(card);
    }

    private void addMachineCardFromNode(com.fasterxml.jackson.databind.JsonNode mNode) {
        ShowcaseMachineRow row = new ShowcaseMachineRow();
        row.id = mNode.path("id").asText("mach-" + System.currentTimeMillis());
        row.txtTitle.setText(mNode.path("title").asText(""));
        row.txtBadge.setText(mNode.path("badge").asText(""));
        row.txtDesc.setText(mNode.path("description").asText(""));
        row.txtImage.setText(mNode.path("image").asText(""));
        row.chkActive.setSelected(mNode.path("active").asBoolean(true));

        var specs = mNode.path("specs");
        if (specs.isArray() && specs.size() > 0) {
            row.txtSpec1Key.setText(specs.get(0).path("key").asText(""));
            row.txtSpec1Val.setText(specs.get(0).path("value").asText(""));
        }
        if (specs.isArray() && specs.size() > 1) {
            row.txtSpec2Key.setText(specs.get(1).path("key").asText(""));
            row.txtSpec2Val.setText(specs.get(1).path("value").asText(""));
        }

        renderMachineCard(row);
        showcaseMachines.add(row);
    }

    private void loadShowcaseData() {
        try {
            String jsonStr = "";
            try {
                jsonStr = new org.example.api.admin.AdminApiClient().getShowcase();
            } catch (Exception ignored) {}

            if (jsonStr == null || jsonStr.isBlank()) {
                jsonStr = ConfigManager.get("showcase.content", "");
            }
            if (jsonStr == null || jsonStr.isBlank()) {
                try (var is = getClass().getResourceAsStream("/showcase/default-showcase.json")) {
                    if (is != null) jsonStr = new String(is.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                } catch (Exception ignored) {}
            }
            if (jsonStr != null && !jsonStr.isBlank()) {
                com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                com.fasterxml.jackson.databind.JsonNode root = mapper.readTree(jsonStr);

                var branding = root.path("branding");
                if (txtShowcaseCompanyName != null) txtShowcaseCompanyName.setText(branding.path("companyName").asText("JASVI INDUSTRIES"));
                if (txtShowcaseTagline != null) txtShowcaseTagline.setText(branding.path("tagline").asText("Precision Engineering"));
                if (txtShowcasePortalUrl != null) txtShowcasePortalUrl.setText(branding.path("portalUrl").asText("https://erp.jasviindustries.in/"));

                var hero = root.path("hero");
                if (txtShowcaseHeroBadge != null) txtShowcaseHeroBadge.setText(hero.path("badge").asText("Next-Gen Industrial Digital Engineering"));
                if (txtShowcaseHeroHeadline != null) txtShowcaseHeroHeadline.setText(hero.path("headline").asText("Precision Machining. Zero Compromise."));
                if (txtShowcaseHeroLead != null) txtShowcaseHeroLead.setText(hero.path("leadParagraph").asText(""));

                var pCta = hero.path("primaryCta");
                if (txtShowcasePrimaryCtaLabel != null) txtShowcasePrimaryCtaLabel.setText(pCta.path("label").asText("Instant Blueprint RFQ"));
                if (txtShowcasePrimaryCtaAnchor != null) txtShowcasePrimaryCtaAnchor.setText(pCta.path("anchor").asText("#rfq"));

                var sCta = hero.path("secondaryCta");
                if (txtShowcaseSecondaryCtaLabel != null) txtShowcaseSecondaryCtaLabel.setText(sCta.path("label").asText("Explore 3D Machinery"));
                if (txtShowcaseSecondaryCtaAnchor != null) txtShowcaseSecondaryCtaAnchor.setText(sCta.path("anchor").asText("#showcase-3d"));

                var machinery = root.path("machinery");
                if (machinery.isArray()) {
                    showcaseMachines.clear();
                    if (machineryContainer != null) machineryContainer.getChildren().clear();
                    for (var mNode : machinery) {
                        addMachineCardFromNode(mNode);
                    }
                }
            }
        } catch (Exception ex) {
            System.err.println("Failed to load showcase data: " + ex.getMessage());
        }
    }

    private void saveShowcaseSettings() {
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            var root = mapper.createObjectNode();
            root.put("version", 1);
            root.put("lastModified", java.time.Instant.now().toString());

            var branding = root.putObject("branding");
            branding.put("companyName", txtShowcaseCompanyName != null ? txtShowcaseCompanyName.getText() : "JASVI INDUSTRIES");
            branding.put("tagline", txtShowcaseTagline != null ? txtShowcaseTagline.getText() : "Precision Engineering");
            branding.put("portalUrl", txtShowcasePortalUrl != null ? txtShowcasePortalUrl.getText() : "");
            branding.put("badgeText", txtShowcaseHeroBadge != null ? txtShowcaseHeroBadge.getText() : "");

            var hero = root.putObject("hero");
            hero.put("badge", txtShowcaseHeroBadge != null ? txtShowcaseHeroBadge.getText() : "");
            hero.put("headline", txtShowcaseHeroHeadline != null ? txtShowcaseHeroHeadline.getText() : "");
            hero.put("leadParagraph", txtShowcaseHeroLead != null ? txtShowcaseHeroLead.getText() : "");

            var pCta = hero.putObject("primaryCta");
            pCta.put("label", txtShowcasePrimaryCtaLabel != null ? txtShowcasePrimaryCtaLabel.getText() : "Instant Blueprint RFQ");
            pCta.put("anchor", txtShowcasePrimaryCtaAnchor != null ? txtShowcasePrimaryCtaAnchor.getText() : "#rfq");

            var sCta = hero.putObject("secondaryCta");
            sCta.put("label", txtShowcaseSecondaryCtaLabel != null ? txtShowcaseSecondaryCtaLabel.getText() : "Explore 3D Machinery");
            sCta.put("anchor", txtShowcaseSecondaryCtaAnchor != null ? txtShowcaseSecondaryCtaAnchor.getText() : "#showcase-3d");

            var machArray = root.putArray("machinery");
            int sort = 1;
            for (var row : showcaseMachines) {
                var m = machArray.addObject();
                m.put("id", row.id != null && !row.id.isBlank() ? row.id : "mach-" + sort);
                m.put("badge", row.txtBadge.getText());
                m.put("title", row.txtTitle.getText());
                m.put("description", row.txtDesc.getText());
                m.put("image", row.txtImage.getText());
                m.put("active", row.chkActive.isSelected());
                m.put("sortOrder", sort++);
                var specs = m.putArray("specs");
                if (row.txtSpec1Key != null && !row.txtSpec1Key.getText().isBlank()) {
                    var s1 = specs.addObject();
                    s1.put("key", row.txtSpec1Key.getText());
                    s1.put("value", row.txtSpec1Val.getText());
                }
                if (row.txtSpec2Key != null && !row.txtSpec2Key.getText().isBlank()) {
                    var s2 = specs.addObject();
                    s2.put("key", row.txtSpec2Key.getText());
                    s2.put("value", row.txtSpec2Val.getText());
                }
            }

            String jsonPayload = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
            try {
                new org.example.api.admin.AdminApiClient().saveShowcase(jsonPayload);
            } catch (Exception apiEx) {
                System.err.println("Remote showcase save warning: " + apiEx.getMessage());
            }
            putSetting("showcase.content", jsonPayload);
            ConfigManager.save();
            org.example.util.AppDialogService.success(panelHost, "Showcase Published", "Website & 3D Showcase content published successfully.");
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to save showcase settings: " + ex.getMessage(), ex);
        }
    }

        private void showInfoAlert(String title, String message) {
        OwnedAlert alert = new OwnedAlert(Alert.AlertType.INFORMATION, message);
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    private void showErrorAlert(String title, String message) {
        OwnedAlert alert = new OwnedAlert(Alert.AlertType.ERROR, message);
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    private void openBrowserUrl(String url) {
        try {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
            } else {
                new ProcessBuilder("cmd", "/c", "start", url).start();
            }
        } catch (Exception e) {
            showError("Could not open browser for " + url + ": " + e.getMessage());
        }
    }

}
