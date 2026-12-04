package org.example.controller;

import javafx.scene.shape.Circle;
import org.example.chat.TeamChatDockOverlay;
import org.example.chat.TeamChatManager;
import org.example.chat.TeamChatRosterPopup;
import org.example.api.ApiSession;
import org.example.util.AppDialogService;
import org.example.util.DesktopLog;

import org.example.navigation.ScreenLifecycle;
import org.example.util.BusinessClock;

import org.example.util.OwnedAlert;
import org.example.util.OwnedDialog;



import javafx.fxml.FXML;
import javafx.event.EventHandler;
import javafx.scene.control.Button;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Alert;
import javafx.scene.control.Tooltip;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ListView;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.Dialog;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.ComboBox;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.StageStyle;
import javafx.stage.Screen;
import javafx.scene.Node;
import javafx.scene.Cursor;
import javafx.scene.shape.Circle;
import org.example.api.sync.OfflineSyncWorker;
import org.example.api.sync.NetworkConnectivityService;
import javafx.application.Platform;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.animation.RotateTransition;
import javafx.animation.PauseTransition;
import javafx.animation.FadeTransition;
import javafx.scene.control.ProgressIndicator;
import javafx.util.Duration;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.KeyCode;
import org.example.navigation.NavigationManager;
import org.example.theme.ThemeManager;
import org.example.util.ClockService;
import org.example.util.PerformanceMonitor;
import org.example.util.UiTaskExecutor;
import org.example.service.DiagnosticAutoScanner;
import org.example.util.ShellIndicatorBus;
import org.example.util.PlatformUiSupport;

import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import org.example.service.SessionService;
import org.example.service.UserService;
import org.example.service.NotificationService;
import org.example.service.GlobalSearchService;
import org.example.service.GlobalSearchService.SearchResult;
import org.example.service.PermissionService;
import org.example.util.IconFactory;
import org.example.util.UiActionIcons;
import org.example.config.ConfigManager;
import org.example.api.insights.InsightsApiClient;
import org.example.shortcut.ShortcutRegistry;
import org.example.shortcut.ApplicationCommandDispatcher;
import org.example.shortcut.ShortcutRegistry.Action;
import org.example.update.UpdateDialogs;

public class DashboardController implements ScreenLifecycle {
    private static volatile DashboardController CURRENT;
    private final InsightsApiClient insightsApi = new InsightsApiClient();

    /** Periodically refreshes the unread badge while the main shell is open. */
    private Timeline notificationRefresh;
    private Timeline clientHeartbeatTimeline;
    private Timeline idlePrewarm;
    private final Runnable shellIndicatorListener = this::refreshShellIndicatorsAsync;
    private final Runnable permissionChangeListener = this::refreshRolePermissionsOnFxThread;
    private final AtomicBoolean indicatorRefreshRunning = new AtomicBoolean();
    private Scene shortcutScene;
    private final EventHandler<KeyEvent> dynamicShortcutHandler = this::handleDynamicShortcut;


    public Button btnRunImport;
    public Button btnImport;
    @FXML
    private Button btnDashboard;
    @FXML
    private Button btnMasters;

    @FXML
    private Button btnInventory;

    @FXML
    private Button btnPurchase;

    @FXML
    private Button btnSales;
    @FXML private Button btnSalesRegister;
    @FXML private Button btnCreateSale;
    @FXML private Button btnSalesReturn;
    @FXML private Button btnCreditNote;
    @FXML private Button btnQuotation;
    @FXML private Button btnEnquiries;
    @FXML private Button btnPurchaseRegister;
    @FXML private Button btnCreatePurchase;
    @FXML private Button btnPurchaseReturn;
    @FXML private Button btnDebitNote;
    @FXML private Button btnBankEntry;
    @FXML private Button btnExpenseEntry;
    @FXML private Button btnBankStatement;
    @FXML private Button btnPurchaseRecon;
    @FXML private Button btnReconSupplier;
    @FXML private Button btnBillToTallyNav;
    @FXML private Label lblBillToTallyChevron;
    @FXML private VBox billToTallySubmenu;
    @FXML private Button btnBillToTally;
    @FXML private Button btnClientsDirectory;
    @FXML private Button btnClientTemplate;
    @FXML private VBox salesSubmenu;
    @FXML private VBox purchaseSubmenu;
    @FXML private VBox bankExpenseSubmenu;
    @FXML private VBox financeSubmenu;
    @FXML private VBox gstSubmenu;
    @FXML private VBox documentStudioSubmenu;
    @FXML private VBox settingsSubmenu;
    @FXML private Label lblSalesChevron;
    @FXML private Label lblPurchaseChevron;
    @FXML private Label lblBankExpenseChevron;
    @FXML private Label lblFinanceChevron;
    @FXML private Label lblGstChevron;
    @FXML private Label lblDocumentStudioChevron;
    @FXML private Label lblSettingsChevron;
    @FXML private Button btnBankExpense;
    @FXML private Button btnFinance;
    @FXML private Button btnGst;
    @FXML private Button btnFinancialStatements;
    @FXML private Button btnAgingAnalysis;
    @FXML private Button btnEWayBill;
    @FXML private Button btnBarcodeStudio;
    @FXML private Button btnReminders;
    @FXML private Button btnUserAccess;
    @FXML private Button btnAuditTrail;
    @FXML private Button btnSystemDiagnosticsNav;
    @FXML private Button btnCommunication;
    @FXML private Button btnDocumentStudio;
    @FXML private Button btnExcelStudio;
    @FXML private Button btnBackup;
    @FXML private Button btnSafeRollback;

    @FXML
    private Button btnReports;

    @FXML
    private Button btnSettings;
    @FXML private Button btnSettingsCompany;
    @FXML private Button btnSettingsPayment;
    @FXML private Button btnSettingsInvoice;
    @FXML private Button btnSettingsNotifications;
    @FXML private Button btnSettingsEmail;
    @FXML private Button btnSettingsSecurity;
    @FXML private Button btnSettingsWorkspace;
    @FXML private Button btnSettingsShortcuts;
    @FXML private Button btnSettingsUpdates;
    @FXML private Button btnSettingsModules;
    @FXML private Button btnGeneralLedger;
    @FXML private Button btnGstCompliance;
    @FXML private Button btnAutomationCenter;

    @FXML
    private Label lblPageTitle;
    @FXML private Label lblBreadcrumb;
    @FXML private StackPane shellPageIcon;
    @FXML private Label lblSidebarUser;

    @FXML
    private Button btnItem;

    @FXML
    private Button btnCustomer;

    @FXML
    private Button btnSupplier;

    @FXML
    private Label lblClock;
    @FXML private HBox shellSyncStatusCard;
    @FXML private Circle syncStatusIndicator;
    @FXML private Label lblSyncStatus;
    @FXML private Label lblSyncPendingPill;
    @FXML private HBox shellActivityCard;
    @FXML private ProgressIndicator shellActivitySpinner;
    @FXML private Label lblActivityStatus;

    /** Shared footer populated from values maintained in Settings. */
    @FXML
    private Label lblCompanyFooter;
    @FXML private BorderPane shellRoot;
    @FXML private VBox sidebarRoot;
    @FXML private HBox topBar;

    private final PauseTransition hoverHideDelay = new PauseTransition(Duration.millis(250));
    private boolean hoverPeekActive = false;
    private boolean hoverDrawerInstalled = false;
    private static final double HOVER_EDGE_TRIGGER_X = 14.0;

    @FXML
    private TextField txtSearch;

    @FXML
    private ToggleButton btnTheme;

    @FXML private Label lblNotificationBadge;
    @FXML private Label lblEmailBadge;
    @FXML private Label lblWhatsappBadge;
    @FXML private Label lblDiagnosticsBadge;
    @FXML private Label lblReminderBadge;
    @FXML private Button btnReminderTop;
    @FXML private Button btnNotifications;
    @FXML private Button btnEmailCenter;
    @FXML private StackPane chatOverlayLayer;
    @FXML private Button btnSystemDiagnostics;
    @FXML private Button btnSidebarToggle;
    @FXML private Button shellNewSale;
    @FXML private HBox sidebarBrandHeader;
    @FXML private StackPane sidebarBrandLogoBox;
    @FXML private ImageView imgSidebarBrandLogo;
    @FXML private Label lblSidebarBrandName;
    @FXML private Label lblSidebarBrandSubtitle;
    @FXML private StackPane topBarBrandLogoBox;
    @FXML private ImageView imgTopBarBrandLogo;
    private volatile boolean hasMenuBarBrandLogo;
    private record MenuBarBrandState(String companyName, String subtitle, Image logo) {}

    @FXML
    private MenuButton menuUser;
    @FXML
    private MenuItem menuRemoteAccess;

    public void initialize() {
        DashboardController previous = CURRENT;
        if (previous != null && previous != this) previous.stopRecurringTasks();
        CURRENT = this;
        DiagnosticAutoScanner.start();
        applyBadge(lblDiagnosticsBadge, DiagnosticAutoScanner.getUninspectedCount());
        ShellIndicatorBus.subscribe(shellIndicatorListener);
        PermissionService.addChangeListener(permissionChangeListener);

        ClockService.start(lblClock);
        initializeActivityIndicator();
        initializeSyncStatusIndicator();
        OfflineSyncWorker.getInstance().triggerSyncNow();
        // Company details do not change every second. Refreshing the complete
        // footer from the clock listener caused repeated ConfigManager reads and
        // layout pulses, especially on macOS Retina displays.
        refreshCompanyFooter();
        refreshMenuBarBrandIdentity();
        org.example.service.BrandImagePresenter.applyPanelBackground(workspaceContentHost, true, contentPane);


        navigationManager = new NavigationManager(contentPane);
        org.example.navigation.WorkspaceTabManager.bind(workspaceTabContainer, contentPane);
        initializeTeamChat();
        configureWorkspaceShortcutHint();
        initializeSidebarAccordion();
        applySidebarVisibility(loadSidebarVisiblePreference(), false);

        Platform.runLater(() -> {
            String landingPath = PermissionService.allowed("DASHBOARD.VIEW") ? "/fxml/pages/DashboardHome.fxml" : "/fxml/pages/Profile.fxml";
            String landingTitle = PermissionService.allowed("DASHBOARD.VIEW") ? "Dashboard" : "My Profile";
            if (navigationManager.loadPage(landingPath)) {
                applyScreenIdentity(landingTitle);
                selectMenu("Dashboard".equals(landingTitle) ? btnDashboard : null);
            }
        });
        updateThemeButton();
        refreshShellIndicatorsAsync();
        if (SessionService.current() != null) {
            menuUser.setText(SessionService.current().getFullName());
            if (lblSidebarUser != null) lblSidebarUser.setText(SessionService.current().getFullName());
            if (SessionService.isSuperAdmin()) {
                javafx.scene.control.MenuItem superRegistryItem = new javafx.scene.control.MenuItem("Master Client Registry");
                superRegistryItem.setOnAction(e -> openClientRegistry());
                superRegistryItem.setGraphic(IconFactory.compactIcon("users", 15));
                menuUser.getItems().add(0, superRegistryItem);
            }
        }
        configureProfileMenuIcons();
        markNavigationControls();
        applyNavigationSemanticIcons();
        bindShortcutLabels();
        if (txtSearch != null) {
            txtSearch.textProperty().addListener((obs, oldVal, newVal) -> {
                // Realtime global shell search tracker
            });
            txtSearch.setOnAction(evt -> search());
            txtSearch.setOnKeyPressed(evt -> {
                if (evt.getCode() == KeyCode.ENTER) {
                    search();
                    evt.consume();
                } else if (evt.getCode() == KeyCode.ESCAPE) {
                    txtSearch.clear();
                    if (contentPane != null) contentPane.requestFocus();
                    evt.consume();
                }
            });
        }
        Platform.runLater(() -> {
            bindShellControls();
            if (contentPane != null && contentPane.getScene() != null) {
                org.example.navigation.WorkspaceTabManager.installAccelerators(contentPane.getScene());
                UpdateDialogs.showWhatsNewOnce(contentPane.getScene().getWindow());
                installHoverPeekDrawer(contentPane.getScene());
            }
            try {
                org.example.config.SharedAssetBridge.syncAllAsync();
            } catch (Exception ignored) {
                java.lang.System.getLogger("org.example.controller").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored);
            }
        });
        if (contentPane != null) {
            contentPane.sceneProperty().addListener((obs, oldScene, newScene) -> {
                if (newScene != null) installHoverPeekDrawer(newScene);
            });
        }
        applyRolePermissions();
        idlePrewarm = new Timeline(
            new KeyFrame(Duration.millis(10000), evt -> {
                NavigationManager.prewarmPage("/fxml/pages/SalesList.fxml");
                NavigationManager.prewarmPage("/fxml/pages/PurchaseList.fxml");
                java.util.concurrent.CompletableFuture.runAsync(() -> {
                    try {
                        new org.example.api.master.MasterApiClient().parties("CUSTOMER");
                        new org.example.api.master.MasterApiClient().parties("SUPPLIER");
                    } catch (Exception ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
                });
            }),
            new KeyFrame(Duration.millis(18000), evt -> {
                NavigationManager.prewarmPage("/fxml/pages/Quotations.fxml");
                NavigationManager.prewarmPage("/fxml/pages/QuotationEditor.fxml");
                NavigationManager.prewarmPage("/fxml/pages/Inventory.fxml");
                NavigationManager.prewarmPage("/fxml/pages/CreditNoteRegister.fxml");
                java.util.concurrent.CompletableFuture.runAsync(() -> {
                    try {
                        new org.example.api.master.MasterApiClient().items();
                    } catch (Exception ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
                });
            }),
            new KeyFrame(Duration.millis(26000), evt -> {
                NavigationManager.prewarmPage("/fxml/pages/Customer.fxml");
                NavigationManager.prewarmPage("/fxml/pages/Suppliers.fxml");
                NavigationManager.prewarmPage("/fxml/pages/Reports.fxml");
            })
        );
        idlePrewarm.setCycleCount(1);
        idlePrewarm.play();

        notificationRefresh = new Timeline(
            new KeyFrame(Duration.seconds(3), event -> { PerformanceMonitor.event("recurring-task", "shell-indicators"); refreshShellIndicatorsAsync(); }));
        notificationRefresh.setCycleCount(Timeline.INDEFINITE);
        notificationRefresh.play();

        sendClientHeartbeatAsync(0L, false, true);
        clientHeartbeatTimeline = new Timeline(
            new KeyFrame(Duration.seconds(30), event -> sendClientHeartbeatAsync(30L, false, false)));
        clientHeartbeatTimeline.setCycleCount(Timeline.INDEFINITE);
        clientHeartbeatTimeline.play();

        ApiSession.setSessionRevocationListener(this::handleSessionRevocationNotice);
    }



    /** Explicitly identifies navigation before generic button-role classification runs. */
    private void markNavigationControls() {
        for (Button button : navigationButtons()) IconFactory.markNavigationControl(button);
    }

    /** Explicit business semantics prevent parent/submenu and import/export actions from sharing generic glyphs. */
    private void applyNavigationSemanticIcons() {
        UiActionIcons.apply(btnDashboard,"dashboard","Dashboard");
        UiActionIcons.apply(btnSales,"sale","Sales");
        UiActionIcons.apply(btnSalesRegister,"sale","Sales Register");
        UiActionIcons.apply(btnCreateSale,"add","Create Sale");
        UiActionIcons.apply(btnSalesReturn,"return","Sales Return");
        UiActionIcons.apply(btnQuotation,"quotation","Quotations");
        if (btnEnquiries != null) UiActionIcons.apply(btnEnquiries, "communication", "Website Enquiries");
        UiActionIcons.apply(btnPurchase,"purchase","Purchase");
        UiActionIcons.apply(btnPurchaseRegister,"purchase","Purchase Register");
        UiActionIcons.apply(btnCreatePurchase,"add","Create Purchase");
        UiActionIcons.apply(btnPurchaseReturn,"return","Purchase Return");
        UiActionIcons.apply(btnItem,"item","Item Master");
        UiActionIcons.apply(btnMasters,"master","Master Data");
        UiActionIcons.apply(btnBankExpense,"bank","Bank & Expense");
        UiActionIcons.apply(btnImport,"import","Data Import");
        UiActionIcons.apply(btnInventory,"inventory","Inventory");
        UiActionIcons.apply(btnCustomer,"customer","Customers");
        UiActionIcons.apply(btnSupplier,"supplier","Suppliers");
        UiActionIcons.apply(btnReports,"report","Reports");
        UiActionIcons.apply(btnReminders,"reminder","Reminder Center");
        UiActionIcons.apply(btnUserAccess,"permission","User Access");
        UiActionIcons.apply(btnAuditTrail,"history","Audit Trail");
        if (btnSystemDiagnosticsNav != null) UiActionIcons.apply(btnSystemDiagnosticsNav, "diagnostic", "System Diagnostics");
        UiActionIcons.apply(btnCommunication,"communication","Communication");
        UiActionIcons.apply(btnDocumentStudio,"document","Document Studio");
        UiActionIcons.apply(btnSettings,"settings","Settings");
        UiActionIcons.apply(btnSettingsSecurity,"security","Security & Session");
        UiActionIcons.apply(btnSafeRollback,"rollback","Safe Rollback");
        UiActionIcons.apply(btnBackup,"backup","Backup & Restore");
        if (btnFinance != null) UiActionIcons.apply(btnFinance, "finance", "Finance & Accounts");
        if (btnGst != null) UiActionIcons.apply(btnGst, "tax", "GST & Compliance");
        if (btnBarcodeStudio != null) UiActionIcons.apply(btnBarcodeStudio, "barcode", "Barcode Studio");
        if (btnGeneralLedger != null) UiActionIcons.apply(btnGeneralLedger, "ledger", "General Ledger");
        if (btnFinancialStatements != null) UiActionIcons.apply(btnFinancialStatements, "report", "Financial Statements");
        if (btnAgingAnalysis != null) UiActionIcons.apply(btnAgingAnalysis, "wallet", "Aging Analysis");
        if (btnGstCompliance != null) UiActionIcons.apply(btnGstCompliance, "tax", "GST Compliance");
        if (btnEWayBill != null) UiActionIcons.apply(btnEWayBill, "delivery", "E-Way Bill & E-Invoice");
        if (btnAutomationCenter != null) UiActionIcons.apply(btnAutomationCenter, "automation", "Automation Center");
        if (btnSettingsModules != null) UiActionIcons.apply(btnSettingsModules, "module", "Module Activation");
    }

    /** Keeps visible shell/navigation labels synchronized with the user shortcut registry. */
    private void bindShortcutLabels() {
        org.example.shortcut.ShortcutRegistry.bindLabel(shellNewSale, org.example.shortcut.ShortcutRegistry.Action.NEW_SALE, "New Sale");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnCreateSale, org.example.shortcut.ShortcutRegistry.Action.NEW_SALE, "Create Sale");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnCreatePurchase, org.example.shortcut.ShortcutRegistry.Action.NEW_PURCHASE, "Create Purchase");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnDashboard, org.example.shortcut.ShortcutRegistry.Action.DASHBOARD, "Dashboard");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnSalesRegister, org.example.shortcut.ShortcutRegistry.Action.SALES_REGISTER, "Sales Register");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnSalesReturn, org.example.shortcut.ShortcutRegistry.Action.SALES_RETURN, "Sales Return");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnQuotation, org.example.shortcut.ShortcutRegistry.Action.QUOTATION_REGISTER, "Quotation");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnPurchaseRegister, org.example.shortcut.ShortcutRegistry.Action.PURCHASE_REGISTER, "Purchase Register");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnPurchaseReturn, org.example.shortcut.ShortcutRegistry.Action.PURCHASE_RETURN, "Purchase Return");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnItem, org.example.shortcut.ShortcutRegistry.Action.ITEM_MASTER, "Item Master");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnInventory, org.example.shortcut.ShortcutRegistry.Action.INVENTORY, "Inventory");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnCustomer, org.example.shortcut.ShortcutRegistry.Action.CUSTOMERS, "Customers");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnSupplier, org.example.shortcut.ShortcutRegistry.Action.SUPPLIERS, "Suppliers");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnMasters, org.example.shortcut.ShortcutRegistry.Action.MASTERS, "Master Data");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnBankStatement, org.example.shortcut.ShortcutRegistry.Action.BANK_STATEMENT, "Bank Statement");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnBankEntry, org.example.shortcut.ShortcutRegistry.Action.BANK_ENTRY, "Bank Entry");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnExpenseEntry, org.example.shortcut.ShortcutRegistry.Action.EXPENSE_ENTRY, "Expense Entry");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnReminders, org.example.shortcut.ShortcutRegistry.Action.REMINDERS, "Reminder Center");
        org.example.shortcut.ShortcutRegistry.bindLabel(btnUserAccess, org.example.shortcut.ShortcutRegistry.Action.USER_ACCESS, "User Access");
    }

    /** Reads all four shell counters off the JavaFX thread in one database round-trip. */
    private void refreshShellIndicatorsAsync() {
        if (!indicatorRefreshRunning.compareAndSet(false, true)) return;
        CompletableFuture.supplyAsync(() -> {
            try { var c=insightsApi.shellCounts(); return new int[]{c.notifications(),c.email(),c.whatsapp(),c.reminders()}; }
            catch(Exception ignored) { return new int[]{0,0,0,0}; }
        }).whenComplete((counts, error) -> Platform.runLater(() -> {
            try {
                if (counts != null) {
                    applyBadge(lblNotificationBadge, counts[0]);
                    applyBadge(lblEmailBadge, counts[1]);
                    applyBadge(lblWhatsappBadge, counts[2]);
                    applyBadge(lblReminderBadge, counts[3]);
                    applyBadge(lblDiagnosticsBadge, DiagnosticAutoScanner.getUninspectedCount());
                }
            } finally { indicatorRefreshRunning.set(false); }
        }));
    }

    /** Reports machine telemetry and tunnel health quietly in the background (non-blocking). */
    private void sendClientHeartbeatAsync() {
        sendClientHeartbeatAsync(30L, false);
    }

    private void sendClientHeartbeatAsync(long durationSeconds, boolean isLogout) {
        sendClientHeartbeatAsync(durationSeconds, isLogout, false);
    }

    private void sendClientHeartbeatAsync(long durationSeconds, boolean isLogout, boolean isNewLogin) {
        var currentUser = SessionService.current();
        String currentUsername = currentUser != null ? currentUser.getUsername() : null;
        String currentRole = SessionService.currentRole();
        Thread.ofVirtual().name("client-heartbeat-worker").start(() -> {
            try {
                String machineId = org.example.shared.licensing.HardwareFingerprintUtil.getDisplayMachineId();
                String ver = org.example.update.BuildInfo.version();
                String remoteUrl = null;
                try {
                    var tunnelStatus = new org.example.api.licensing.RemoteAccessApiClient().getStatus();
                    if ("ONLINE".equalsIgnoreCase(String.valueOf(tunnelStatus.get("status")))) {
                        remoteUrl = String.valueOf(tunnelStatus.get("liveUrl"));
                    }
                } catch (Exception ignored) {}

                String companyName = org.example.service.BrandingService.companyName();

                java.util.List<java.util.Map<String, Object>> users = new java.util.ArrayList<>();
                if (currentUsername != null && !currentUsername.isBlank()) {
                    java.util.Map<String, Object> userEntry = new java.util.LinkedHashMap<>();
                    userEntry.put("username", currentUsername);
                    userEntry.put("roleCode", currentRole != null ? currentRole : "USER");
                    userEntry.put("durationSeconds", Math.max(0L, durationSeconds));
                    userEntry.put("workDate", java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString());
                    userEntry.put("isActive", !isLogout);
                    userEntry.put("isLogout", isLogout);
                    userEntry.put("isNewLogin", isNewLogin);
                    userEntry.put("deploymentMode", org.example.config.ConfigManager.isSharedClient() ? "SHARED" : "LOCAL");
                    users.add(userEntry);
                }

                var resp = new org.example.api.licensing.ClientRegistryApiClient().sendHeartbeat(
                        machineId, ver, isLogout ? 0 : 1, remoteUrl, companyName, users
                );

                if (!isLogout && resp != null && resp.get("features") != null) {
                    String rawFeatures = String.valueOf(resp.get("features")).trim();
                    if (!rawFeatures.isBlank() && !"null".equalsIgnoreCase(rawFeatures)) {
                        var remoteSet = org.example.shared.PermissionCatalog.expandFeatureTokens(java.util.List.of(rawFeatures));
                        if (!remoteSet.isEmpty() && !remoteSet.equals(org.example.service.PermissionService.getSubscribedFeatures())) {
                            org.example.service.PermissionService.refresh();
                        }
                    }
                }

                if (!isLogout && resp != null && "BLOCKED".equalsIgnoreCase(String.valueOf(resp.get("status")))) {
                    javafx.application.Platform.runLater(() -> {
                        AppDialogService.error(
                                shellRoot != null ? shellRoot : contentPane,
                                "Access Suspended",
                                "Workstation Suspended by Licensor",
                                "This workstation has been locked by Jasvi Platform Authority. Please contact Jasvi Industries."
                        );
                        logout();
                    });
                }
            } catch (Exception ex) {
                if (!isLogout && isAuthenticationRevoked(ex)) {
                    DesktopLog.info("DashboardController", "HEARTBEAT_AUTH_REVOKED", "Heartbeat detected revoked session: " + ex.getMessage());
                    ApiSession.notifySessionRevoked("Account signed in from another computer.");
                }
            }
        });
    }

    private void handleSessionRevocationNotice(String reason) {
        javafx.application.Platform.runLater(() -> {
            stopRecurringTasks();
            DesktopLog.info("DashboardController", "SESSION_SUPERSEDED", "User session was terminated: " + reason);
            try {
                AppDialogService.warning(
                        shellRoot != null ? shellRoot : contentPane,
                        "Session Terminated",
                        "Signed In from Another Workstation",
                        "Your account was signed in from another computer. This workstation has been safely signed out to protect your company data."
                );
            } catch (Exception ignored) {}
            forceSignOutToLogin();
        });
    }

    private void forceSignOutToLogin() {
        stopRecurringTasks();
        ApiSession.setSessionRevocationListener(null);
        org.example.util.UiTaskExecutor.cancelAllReads();
        org.example.navigation.NavigationManager.clearGlobalCache();
        org.example.navigation.WorkspaceTabManager.reset();
        try { new org.example.service.UserService().logout(); } catch (Exception ignored) {}
        finally { SessionService.clear(); }
        org.example.util.SceneManager.showLogin();
    }

    private static boolean isAuthenticationRevoked(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof org.example.api.ApiSession.AuthenticationRequiredException) {
                return true;
            }
            String msg = current.getMessage();
            if (msg != null && (msg.contains("Please sign in again") || msg.contains("401") || msg.contains("AUTHENTICATION_REJECTED") || msg.contains("REVOKED"))) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private void applyBadge(Label badge, int count) {
        if (badge == null) return;
        badge.setText(count > 99 ? "99+" : Integer.toString(count));
        badge.setVisible(count > 0);
        badge.setManaged(count > 0);
    }

    /** Stops timers owned by an ERP shell that is no longer visible. */
    private void stopRecurringTasks() {
        DiagnosticAutoScanner.stop();
        ShellIndicatorBus.unsubscribe(shellIndicatorListener);
        PermissionService.removeChangeListener(permissionChangeListener);
        if (shortcutScene != null) {
            shortcutScene.removeEventFilter(KeyEvent.KEY_PRESSED, dynamicShortcutHandler);
            if (shortcutScene.getProperties().get("dse.dynamic-shortcuts.owner") == this)
                shortcutScene.getProperties().remove("dse.dynamic-shortcuts.owner");
            shortcutScene = null;
        }
        if (idlePrewarm != null) {
            idlePrewarm.stop();
            idlePrewarm = null;
        }
        if (notificationRefresh != null) {
            notificationRefresh.stop();
            notificationRefresh = null;
        }
        if (clientHeartbeatTimeline != null) {
            clientHeartbeatTimeline.stop();
            clientHeartbeatTimeline = null;
        }
        TeamChatManager.getInstance().stop();
        ApiSession.setSessionRevocationListener(null);
    }

    /** Re-applies permission state immediately after a permission cache refresh. */
    private void refreshRolePermissionsOnFxThread() {
        Runnable apply = () -> {
            if (CURRENT == this) applyRolePermissions();
        };
        if (Platform.isFxApplicationThread()) apply.run(); else Platform.runLater(apply);
    }

    /** Refreshes the shell footer from the current company configuration without blocking the JavaFX thread. */
    private void initializeActivityIndicator() {
        if (shellActivityCard == null) return;
        Tooltip.install(shellActivityCard, new Tooltip("Jasvi ERP background tasks active"));
        PauseTransition showDelay = new PauseTransition(Duration.millis(800));
        showDelay.setOnFinished(e -> {
            if (UiTaskExecutor.isBusy()) {
                if (lblActivityStatus != null) {
                    lblActivityStatus.setText(UiTaskExecutor.getActiveDescription());
                }
                shellActivityCard.setVisible(true);
                shellActivityCard.setManaged(true);
                FadeTransition ft = new FadeTransition(Duration.millis(180), shellActivityCard);
                ft.setFromValue(shellActivityCard.getOpacity());
                ft.setToValue(1.0);
                ft.play();
            }
        });

        UiTaskExecutor.activeDescriptionProperty().addListener((obs, oldDesc, newDesc) -> {
            Platform.runLater(() -> {
                if (lblActivityStatus != null && newDesc != null && !newDesc.isBlank()) {
                    lblActivityStatus.setText(newDesc);
                }
            });
        });

        UiTaskExecutor.busyProperty().addListener((obs, wasBusy, isBusy) -> {
            Platform.runLater(() -> {
                if (Boolean.TRUE.equals(isBusy)) {
                    showDelay.playFromStart();
                } else {
                    showDelay.stop();
                    PauseTransition pause = new PauseTransition(Duration.millis(250));
                    pause.setOnFinished(e -> {
                        if (!UiTaskExecutor.isBusy()) {
                            FadeTransition ft = new FadeTransition(Duration.millis(150), shellActivityCard);
                            ft.setFromValue(shellActivityCard.getOpacity());
                            ft.setToValue(0.0);
                            ft.setOnFinished(ev -> {
                                shellActivityCard.setVisible(false);
                                shellActivityCard.setManaged(false);
                            });
                            ft.play();
                        }
                    });
                    pause.play();
                }
            });
        });
    }

    private void initializeSyncStatusIndicator() {
        if (shellSyncStatusCard == null || lblSyncStatus == null) return;
        Tooltip.install(shellSyncStatusCard, new Tooltip("Workstation Network & Cloud Sync Status (Click to re-check)"));

        OfflineSyncWorker worker = OfflineSyncWorker.getInstance();
        lblSyncStatus.textProperty().bind(worker.syncStatusMessageProperty());

        worker.syncStatusMessageProperty().addListener((obs, oldVal, newVal) -> {
            Platform.runLater(() -> updateSyncBadgeStyle(newVal));
        });
        updateSyncBadgeStyle(worker.syncStatusMessageProperty().get());

        worker.pendingCountProperty().addListener((obs, oldVal, newVal) -> {
            Platform.runLater(() -> {
                int count = newVal == null ? 0 : newVal.intValue();
                if (lblSyncPendingPill != null) {
                    if (count > 0) {
                        lblSyncPendingPill.setText(String.valueOf(count));
                        lblSyncPendingPill.setVisible(true);
                        lblSyncPendingPill.setManaged(true);
                    } else {
                        lblSyncPendingPill.setVisible(false);
                        lblSyncPendingPill.setManaged(false);
                    }
                }
            });
        });
    }

    private void updateSyncBadgeStyle(String status) {
        if (shellSyncStatusCard == null || syncStatusIndicator == null) return;
        shellSyncStatusCard.getStyleClass().removeAll("sync-card-online", "sync-card-offline", "sync-card-syncing", "sync-card-awaiting");
        syncStatusIndicator.getStyleClass().removeAll("sync-indicator-online", "sync-indicator-offline", "sync-indicator-syncing", "sync-indicator-awaiting");

        if (status == null || status.isBlank() || status.contains("Synced") || status.contains("Online")) {
            shellSyncStatusCard.getStyleClass().add("sync-card-online");
            syncStatusIndicator.getStyleClass().add("sync-indicator-online");
        } else if (status.contains("Offline") || status.contains("Pending")) {
            shellSyncStatusCard.getStyleClass().add("sync-card-offline");
            syncStatusIndicator.getStyleClass().add("sync-indicator-offline");
        } else if (status.contains("Sync") || status.contains("Synchronizing")) {
            shellSyncStatusCard.getStyleClass().add("sync-card-syncing");
            syncStatusIndicator.getStyleClass().add("sync-indicator-syncing");
        } else {
            shellSyncStatusCard.getStyleClass().add("sync-card-awaiting");
            syncStatusIndicator.getStyleClass().add("sync-indicator-awaiting");
        }
    }

    @FXML
    private void handleSyncCardClick() {
        Thread.startVirtualThread(() -> {
            NetworkConnectivityService.getInstance().checkNowAsync();
            OfflineSyncWorker.getInstance().triggerSyncNow();
        });
    }

    private void refreshCompanyFooter() {
        if (lblCompanyFooter == null) return;
        UiTaskExecutor.submitLatest("dashboard-company-footer",
                DashboardController::readCompanyFooter,
                this::applyCompanyFooter,
                failure -> System.err.println("[Dashboard] Company footer unavailable: " + dashboardSafeMessage(failure)));
    }

    private static CompanyFooter readCompanyFooter() {
        String company = ConfigManager.get("company.name", "").trim();
        if (company.isBlank()) company = ConfigManager.get("application.displayName", "").trim();
        if (company.isBlank()) company = org.example.service.BrandingService.technicalProductName();
        return new CompanyFooter(company,
                ConfigManager.get("company.phone", "").trim(),
                ConfigManager.get("company.email", "").trim(),
                ConfigManager.get("company.website", "").trim(),
                ConfigManager.get("company.gstin", "").trim(),
                ConfigManager.get("company.address", "").trim());
    }

    private void applyCompanyFooter(CompanyFooter footer) {
        if (lblCompanyFooter == null || footer == null) return;
        List<String> details = new java.util.ArrayList<>();
        if (!footer.phone().isBlank()) details.add("Phone: " + footer.phone());
        if (!footer.email().isBlank()) details.add("Email: " + footer.email());
        if (!footer.website().isBlank()) details.add("Website: " + footer.website());
        if (!footer.gstin().isBlank()) details.add("GSTIN: " + footer.gstin());
        if (!footer.address().isBlank()) details.add("Address: " + footer.address().replaceAll("[\r\n]+", ", "));
        lblCompanyFooter.setText(footer.company() + (details.isEmpty() ? "" : "   •   " + String.join("   •   ", details)));
    }

    private void refreshMenuBarBrandIdentity() {
        if (sidebarBrandHeader == null && topBarBrandLogoBox == null) return;
        if (imgSidebarBrandLogo != null && imgSidebarBrandLogo.getImage() == null) {
            applyMenuBarBrandState(new MenuBarBrandState(
                    org.example.service.BrandingService.companyName(),
                    org.example.service.BrandingService.tagline(),
                    org.example.service.BrandingService.bundledMarkImage()
            ));
        }
        UiTaskExecutor.submitLatest("dashboard-menubar-brand",
                DashboardController::readMenuBarBrandState,
                this::applyMenuBarBrandState,
                failure -> System.err.println("[Dashboard] Menu bar brand unavailable: " + dashboardSafeMessage(failure)));
    }

    private static MenuBarBrandState readMenuBarBrandState() {
        return new MenuBarBrandState(
                org.example.service.BrandingService.companyName(),
                org.example.service.BrandingService.tagline(),
                org.example.service.BrandingService.effectiveMarkImage()
        );
    }

    private void applyMenuBarBrandState(MenuBarBrandState state) {
        if (state == null) return;
        if (lblSidebarBrandName != null && state.companyName() != null && !state.companyName().isBlank()) {
            lblSidebarBrandName.setText(state.companyName());
        }
        if (lblSidebarBrandSubtitle != null && state.subtitle() != null && !state.subtitle().isBlank()) {
            lblSidebarBrandSubtitle.setText(state.subtitle());
        }
        Image logo = state.logo();
        boolean available = logo != null && !logo.isError();
        hasMenuBarBrandLogo = available;
        if (imgSidebarBrandLogo != null) {
            imgSidebarBrandLogo.setImage(available ? logo : null);
        }
        if (sidebarBrandLogoBox != null) {
            sidebarBrandLogoBox.setManaged(available);
            sidebarBrandLogoBox.setVisible(available);
        }
        if (imgTopBarBrandLogo != null) {
            imgTopBarBrandLogo.setImage(available ? logo : null);
        }
        boolean sidebarManaged = sidebarRoot == null || sidebarRoot.isManaged();
        updateTopBarBrandBadgeVisibility(sidebarManaged);
    }

    private void updateTopBarBrandBadgeVisibility(boolean sidebarVisible) {
        if (topBarBrandLogoBox == null) return;
        boolean showTopBadge = !sidebarVisible && hasMenuBarBrandLogo;
        topBarBrandLogoBox.setManaged(showTopBadge);
        topBarBrandLogoBox.setVisible(showTopBadge);
    }

    private static String dashboardSafeMessage(Throwable error) {
        if (error == null || error.getMessage() == null || error.getMessage().isBlank()) return "Unexpected error";
        return error.getMessage();
    }

    private record CompanyFooter(String company, String phone, String email, String website, String gstin, String address) { }

    /** Hides protected navigation modules and top-bar/user-menu shortcuts when the signed-in role lacks access. */
    private void applyRolePermissions() {
        setNavVisible(btnDashboard, PermissionService.allowed("DASHBOARD.VIEW"));
        protect(btnItem, "INVENTORY.VIEW");
        protect(btnInventory, "INVENTORY.VIEW");
        protect(btnBarcodeStudio, "BARCODE.VIEW");
        protect(btnCustomer, "CUSTOMERS.VIEW");
        protect(btnSupplier, "SUPPLIERS.VIEW");
        protect(btnMasters, "MASTERS.VIEW");
        protect(btnReports, "REPORTS.VIEW");
        boolean remindersAllowed = PermissionService.allowed("REMINDERS.VIEW");
        setNavVisible(btnReminders, remindersAllowed);
        applyTopBarWrapperVisibility(btnReminderTop, remindersAllowed);

        boolean usersAllowed = PermissionService.allowed("USERS.VIEW");
        setNavVisible(btnUserAccess, usersAllowed);

        boolean auditAllowed = PermissionService.allowed("AUDIT.VIEW") || PermissionService.allowed("AUDIT.GLOBAL");
        setNavVisible(btnAuditTrail, auditAllowed);

        boolean backupAllowed = PermissionService.allowed("BACKUP.VIEW");
        setNavVisible(btnBackup, backupAllowed);

        boolean settingsAllowed = PermissionService.allowed("SETTINGS.VIEW");
        setNavVisible(btnSettings, settingsAllowed);
        protect(btnSafeRollback, "SAFE_ROLLBACK.VIEW");

        boolean importAllowed = PermissionService.allowed("IMPORT.VIEW");
        setNavVisible(btnImport, importAllowed);

        boolean communicationAllowed = PermissionService.allowed("COMMUNICATION.VIEW");
        setNavVisible(btnCommunication, communicationAllowed);
        applyTopBarWrapperVisibility(btnEmailCenter, communicationAllowed);

        protect(btnAutomationCenter, "AUTOMATION.VIEW");

        boolean systemAllowed = PermissionService.allowed("SYSTEM.VIEW");
        setNavVisible(btnSystemDiagnosticsNav, systemAllowed);
        applyTopBarWrapperVisibility(btnSystemDiagnostics, systemAllowed);

        // Sales accordion
        boolean salesAllowed = PermissionService.allowed("SALES.VIEW");
        boolean salesCreateAllowed = PermissionService.allowed("SALES.CREATE");
        boolean quotationAllowed = PermissionService.allowed("QUOTATION.VIEW");
        boolean creditAllowed = PermissionService.allowed("CREDIT_NOTE.VIEW");
        setNavVisible(shellNewSale, salesCreateAllowed);
        applyGroupVisibility(NavGroup.SALES, btnSales, salesSubmenu,
                salesAllowed || salesCreateAllowed || quotationAllowed || creditAllowed);
        setNavVisible(btnSalesRegister, salesAllowed);
        setNavVisible(btnCreateSale, salesCreateAllowed);
        setNavVisible(btnSalesReturn, creditAllowed);
        setNavVisible(btnQuotation, quotationAllowed);
        setNavVisible(btnEnquiries, salesAllowed || quotationAllowed);
        setNavVisible(btnCreditNote, creditAllowed);

        // Purchase accordion
        boolean purchaseAllowed = PermissionService.allowed("PURCHASE.VIEW");
        boolean purchaseCreateAllowed = PermissionService.allowed("PURCHASE.CREATE");
        boolean debitAllowed = PermissionService.allowed("DEBIT_NOTE.VIEW");
        applyGroupVisibility(NavGroup.PURCHASE, btnPurchase, purchaseSubmenu,
                purchaseAllowed || purchaseCreateAllowed || debitAllowed);
        setNavVisible(btnPurchaseRegister, purchaseAllowed);
        setNavVisible(btnCreatePurchase, purchaseCreateAllowed);
        setNavVisible(btnPurchaseReturn, debitAllowed);
        setNavVisible(btnDebitNote, debitAllowed);

        // Bank & Expense + Bill to Tally accordions
        boolean bankEntryAllowed = PermissionService.allowed("BANK_EXPENSE.ENTRY") || PermissionService.allowed("BANK_EXPENSE.VIEW");
        boolean bankExpenseAllowed = PermissionService.allowed("BANK_EXPENSE.EXPENSE") || PermissionService.allowed("BANK_EXPENSE.VIEW");
        boolean bankStatementAllowed = PermissionService.allowed("BANK_EXPENSE.STATEMENT") || PermissionService.allowed("BANK_EXPENSE.VIEW");
        boolean purchaseReconAllowed = PermissionService.allowed("PURCHASE_RECON.VIEW");
        boolean reconSupplierAllowed = PermissionService.allowed("RECON_SUPPLIER.VIEW");
        boolean tallyAllowed = PermissionService.allowed("TALLY.VIEW");
        applyGroupVisibility(NavGroup.BANK_EXPENSE, btnBankExpense, bankExpenseSubmenu,
                bankEntryAllowed || bankExpenseAllowed || bankStatementAllowed || purchaseReconAllowed || reconSupplierAllowed);
        setNavVisible(btnBankEntry, bankEntryAllowed);
        setNavVisible(btnExpenseEntry, bankExpenseAllowed);
        setNavVisible(btnBankStatement, bankStatementAllowed);
        setNavVisible(btnPurchaseRecon, purchaseReconAllowed);
        setNavVisible(btnReconSupplier, reconSupplierAllowed);

        applyGroupVisibility(NavGroup.BILL_TO_TALLY, btnBillToTallyNav, billToTallySubmenu, tallyAllowed);
        setNavVisible(btnBillToTally, tallyAllowed);
        setNavVisible(btnClientsDirectory, tallyAllowed);
        setNavVisible(btnClientTemplate, tallyAllowed);

        // Finance & Accounts accordion: Super Admin has full access. Admin and other roles obey Permission Matrix.
        boolean isSuperAdmin = SessionService.isSuperAdmin();
        boolean glEnabled = isSuperAdmin || ConfigManager.getBoolean("module.gl.enabled", ConfigManager.getBoolean("accounting.gl.enabled", true));
        boolean glAllowed = isSuperAdmin || (PermissionService.allowed("GENERAL_LEDGER.VIEW") && glEnabled);
        boolean finAllowed = isSuperAdmin || PermissionService.allowed("FINANCIAL_STATEMENTS.VIEW");
        boolean agingAllowed = isSuperAdmin || PermissionService.allowed("AGING_ANALYSIS.VIEW");
        applyGroupVisibility(NavGroup.FINANCE, btnFinance, financeSubmenu, glAllowed || finAllowed || agingAllowed);
        setNavVisible(btnGeneralLedger, glAllowed);
        setNavVisible(btnFinancialStatements, finAllowed);
        setNavVisible(btnAgingAnalysis, agingAllowed);

        // GST & Compliance accordion: Super Admin has full access. Admin and other roles obey Permission Matrix.
        boolean gstEnabled = isSuperAdmin || ConfigManager.getBoolean("module.gst.enabled", ConfigManager.getBoolean("compliance.gst.enabled", true));
        boolean gstAllowed = isSuperAdmin || (PermissionService.allowed("GST_COMPLIANCE.VIEW") && gstEnabled);
        boolean ewayAllowed = isSuperAdmin || PermissionService.allowed("EWAY_BILL.VIEW");
        applyGroupVisibility(NavGroup.GST, btnGst, gstSubmenu, gstAllowed || ewayAllowed);
        setNavVisible(btnGstCompliance, gstAllowed);
        setNavVisible(btnEWayBill, ewayAllowed);

        // Document Studio accordion
        boolean docStudioAllowed = PermissionService.allowed("DOCUMENT_STUDIO.VIEW");
        applyGroupVisibility(NavGroup.DOCUMENT_STUDIO, btnDocumentStudio, documentStudioSubmenu, docStudioAllowed);
        setNavVisible(btnExcelStudio, docStudioAllowed);

        applyUserMenuPermissions(settingsAllowed, backupAllowed, remindersAllowed, usersAllowed, importAllowed, docStudioAllowed);
        // Settings permissions are managed directly by btnSettings; sub-menu buttons removed from side panel.
    }

    private void protect(Button button, String permission) {
        setNavVisible(button, PermissionService.allowed(permission));
    }

    private void setNavVisible(javafx.scene.Node node, boolean allowed) {
        if (node == null) return;
        node.setDisable(!allowed);
        node.setVisible(allowed);
        node.setManaged(allowed);
    }

    private void applyTopBarWrapperVisibility(Button button, boolean allowed) {
        if (button == null) return;
        setNavVisible(button, allowed);
        if (button.getParent() instanceof StackPane wrapper
                && wrapper.getStyleClass().contains("notification-button-wrap")) {
            wrapper.setVisible(allowed);
            wrapper.setManaged(allowed);
        }
    }

    private void applyGroupVisibility(NavGroup group, Button parent, VBox submenu, boolean groupAllowed) {
        if (parent == null) return;
        setNavVisible(parent, groupAllowed);
        if (!groupAllowed) {
            setGroupExpanded(group, false, false);
        }
        if (parent.getParent() != null && parent.getParent().getParent() instanceof VBox navGroup
                && navGroup.getStyleClass().contains("nav-group")) {
            navGroup.setVisible(groupAllowed);
            navGroup.setManaged(groupAllowed);
        } else if (submenu != null && !groupAllowed) {
            submenu.setVisible(false);
            submenu.setManaged(false);
        }
    }

    private void applyUserMenuPermissions(boolean settingsAllowed, boolean backupAllowed,
                                          boolean remindersAllowed, boolean usersAllowed,
                                          boolean importAllowed, boolean docStudioAllowed) {
        if (menuRemoteAccess != null) {
            menuRemoteAccess.setVisible(SessionService.isAdmin());
        }
        if (menuUser == null) return;
        for (MenuItem item : menuUser.getItems()) {
            if (item == null || item == menuRemoteAccess || item instanceof javafx.scene.control.SeparatorMenuItem) continue;
            String text = item.getText() == null ? "" : item.getText().trim().toLowerCase(java.util.Locale.ROOT);
            switch (text) {
                case "settings" -> item.setVisible(settingsAllowed);
                case "backup & restore" -> item.setVisible(backupAllowed);
                case "reminder center" -> item.setVisible(remindersAllowed);
                case "user access" -> item.setVisible(usersAllowed);
                case "data import" -> item.setVisible(importAllowed);
                case "document studio" -> item.setVisible(docStudioAllowed);
                default -> {}
            }
        }
    }

    private void bindShellControls() {
        if (contentPane.getScene() == null) return;
        PlatformUiSupport.installResponsiveClasses(contentPane.getScene());
        if (lblCompanyFooter != null) PlatformUiSupport.configureTextOverflow(lblCompanyFooter);
        installDynamicShortcuts(contentPane.getScene());
        Node sidebarUser = contentPane.getScene().lookup(".sidebar-user");
        if (sidebarUser != null) {
            sidebarUser.setCursor(Cursor.HAND);
            sidebarUser.setOnMouseClicked(e -> showProfile());
        }
        // Decorate only the persistent shell. Loaded page buttons are owned by their
        // controllers/SharedUiFramework and must not be re-inferred from visible text here.
        if (sidebarRoot != null) {
            for (Node node : sidebarRoot.lookupAll(".button")) if (node instanceof Button b) applyIcon(b);
        }
        // The top bar is icon-density constrained and must never receive the larger
        // navigation/KPI tile graphics.  Earlier generic applyIcon(...) calls installed
        // 32px tiles into 44px buttons whose padding left less than 20px of content,
        // so JavaFX clipped Reminder/Notification/Email/WhatsApp/Menu graphics entirely.
        // Keep shell actions explicit and compact; sidebar navigation continues to use tiles.
        applyShellSemanticIcons();
        for (Node node : contentPane.getScene().getRoot().lookupAll(".toolbar-menu")) {
            if (node instanceof Button button) UiActionIcons.apply(button, "menu", "Menu");
        }
        refreshSidebarTogglePresentation();
        if (btnDocumentStudio != null) {
            btnDocumentStudio.setGraphic(IconFactory.icon("document", 18));
            btnDocumentStudio.getProperties().put("erp.icon.semantic", "document");
            btnDocumentStudio.setContentDisplay(ContentDisplay.LEFT);
            btnDocumentStudio.setGraphicTextGap(10);
        }
    }

    /**
     * Single owner for persistent top-bar icon semantics.  Shell actions use compact
     * glyphs so their geometry remains stable at 100-200% display scaling; large
     * coloured tiles remain reserved for navigation, KPI and page identity surfaces.
     */
    private void applyShellSemanticIcons() {
        UiActionIcons.apply(btnSidebarToggle, "menu", "Toggle navigation");
        UiActionIcons.apply(shellNewSale, "add", "Create sale");
        UiActionIcons.apply(btnReminderTop, "reminder", "Reminder Center");
        UiActionIcons.apply(btnNotifications, "notification", "Notifications");
        UiActionIcons.apply(btnEmailCenter, "email", "Email centre");
        if (btnSystemDiagnostics != null) UiActionIcons.apply(btnSystemDiagnostics, "diagnostic", "System Logs & Application Diagnostics");
        UiActionIcons.apply(menuUser, "user", "User menu");
        refreshUserMenuAvatar();
        updateThemeButton();
    }

    public static void refreshCurrentUserAvatar() {
        DashboardController ctrl = CURRENT;
        if (ctrl != null) {
            Platform.runLater(ctrl::refreshUserMenuAvatar);
        }
    }

    private void refreshUserMenuAvatar() {
        if (menuUser == null) return;
        var current = SessionService.current();
        if (current != null && current.getFullName() != null && !current.getFullName().isBlank()) {
            menuUser.setText(current.getFullName());
        }
        Node avatar = current == null ? null : org.example.util.AvatarViewSupport.createCircularAvatar(current.getAvatarData(), 24.0);
        if (avatar != null) {
            menuUser.setGraphic(avatar);
            menuUser.setContentDisplay(javafx.scene.control.ContentDisplay.LEFT);
            menuUser.setGraphicTextGap(8);
        } else {
            UiActionIcons.apply(menuUser, "user", "User menu");
        }
    }

    @FXML
    private void showShortcutInfo() {
        Dialog<ButtonType> dialog = new OwnedDialog<>(contentPane);
        String heading = "Quick navigation from anywhere in " + org.example.service.BrandingService.applicationName();
        org.example.util.AppDialogRenderer.configureWorkspace(dialog, "info", "Keyboard Shortcuts", heading, "", "");

        // Vibrant Workspace Tab Shortcuts strip right at top
        Label wsTitle = new Label("Workspace Tab Shortcuts");
        wsTitle.getStyleClass().add("workspace-shortcut-title");
        HBox wsHeader = new HBox(7, IconFactory.compactIcon("shortcut", 14), wsTitle);
        wsHeader.setAlignment(Pos.CENTER_LEFT);
        HBox wsPills = new HBox(
                18,
                workspaceShortcutRow("Ctrl+Tab", "workspace-shortcut-key-switch", "Switch active tab"),
                workspaceShortcutRow("Alt+W", "workspace-shortcut-key-close", "Close current tab"),
                workspaceShortcutRow("Ctrl+T", "workspace-shortcut-key-search", "Quick tab search")
        );
        wsPills.setAlignment(Pos.CENTER_LEFT);
        VBox wsStrip = new VBox(8, wsHeader, wsPills);
        wsStrip.getStyleClass().add("approved-highlight-strip");

        // Clean 2-column responsive Global Shortcuts grid
        GridPane shortcuts = new GridPane();
        shortcuts.setHgap(20);
        shortcuts.setVgap(10);
        shortcuts.getStyleClass().add("shortcut-info-grid");
        javafx.scene.layout.ColumnConstraints cKeyL = new javafx.scene.layout.ColumnConstraints();
        javafx.scene.layout.ColumnConstraints cNameL = new javafx.scene.layout.ColumnConstraints();
        cNameL.setHgrow(Priority.ALWAYS);
        javafx.scene.layout.ColumnConstraints cKeyR = new javafx.scene.layout.ColumnConstraints();
        javafx.scene.layout.ColumnConstraints cNameR = new javafx.scene.layout.ColumnConstraints();
        cNameR.setHgrow(Priority.ALWAYS);
        shortcuts.getColumnConstraints().addAll(cKeyL, cNameL, cKeyR, cNameR);

        List<Action> entries = ShortcutRegistry.actions(ShortcutRegistry.Scope.GLOBAL);
        int half = (entries.size() + 1) / 2;
        for (int i = 0; i < entries.size(); i++) {
            Action action = entries.get(i);
            Label key = new Label(ShortcutRegistry.display(action));
            key.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            key.getStyleClass().add("shortcut-info-key");
            Label name = new Label(action.label());
            name.getStyleClass().add("shortcut-info-name");
            int colOffset = i < half ? 0 : 2;
            int row = i < half ? i : (i - half);
            shortcuts.add(key, colOffset, row);
            shortcuts.add(name, colOffset + 1, row);
        }

        Label intro = new Label("Current global shortcuts (configure them in Settings → Keyboard Shortcuts):");
        intro.setWrapText(true);
        intro.getStyleClass().add("muted-label");

        VBox content = new VBox(10, intro, shortcuts);
        content.getStyleClass().add("shortcut-info-content");

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setPannable(true);
        scroll.getStyleClass().add("shortcut-info-scroll");
        scroll.setMinHeight(340);
        scroll.setPrefViewportWidth(820);
        scroll.setPrefViewportHeight(520);
        scroll.setPrefHeight(420);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        VBox rootContent = new VBox(12, wsStrip, scroll);
        rootContent.setMinWidth(760);
        rootContent.setPrefWidth(840);
        rootContent.setMinHeight(430);
        rootContent.setPrefHeight(510);

        javafx.stage.Window owner = contentPane != null && contentPane.getScene() != null ? contentPane.getScene().getWindow() : null;
        javafx.geometry.Rectangle2D screenBounds = org.example.util.WindowUtilsFx.visualBoundsFor(owner);
        double targetW = Math.min(Math.max(760, screenBounds.getWidth() - 48), 880);
        double targetH = Math.min(Math.max(480, screenBounds.getHeight() - 64), 640);

        DialogPane pane = dialog.getDialogPane();
        pane.setContent(rootContent);
        pane.setMinWidth(Math.min(760, targetW));
        pane.setPrefWidth(targetW);
        pane.setMinHeight(Math.min(480, targetH));
        pane.setPrefHeight(targetH);
        pane.getButtonTypes().add(ButtonType.CLOSE);
        dialog.setResizable(true);
        dialog.setOnShown(event -> Platform.runLater(() -> {
            var window = pane.getScene() == null ? null : pane.getScene().getWindow();
            if (window == null) return;
            var activeScreen = Screen.getScreensForRectangle(window.getX(), window.getY(), Math.max(1, window.getWidth()), Math.max(1, window.getHeight()))
                    .stream().findFirst().orElse(Screen.getPrimary());
            double maxHeight = Math.max(480, activeScreen.getVisualBounds().getHeight() * 0.84);
            if (window instanceof javafx.stage.Stage stage) {
                org.example.util.WindowUtilsFx.fitDialogToOwnerScreen(stage, owner);
            }
            window.setHeight(Math.min(Math.max(window.getHeight(), Math.min(targetH, maxHeight)), maxHeight));
            window.centerOnScreen();
        }));
        dialog.showAndWait();
    }

    private void installDynamicShortcuts(Scene scene) {
        if (scene == null) return;
        if (shortcutScene != null && shortcutScene != scene) shortcutScene.removeEventFilter(KeyEvent.KEY_PRESSED, dynamicShortcutHandler);
        shortcutScene = scene;
        // Keep a single shell-owned filter. Scoped editors suppress these global commands and handle their own bindings.
        Object marker = scene.getProperties().get("dse.dynamic-shortcuts.owner");
        if (marker != this) {
            scene.getProperties().put("dse.dynamic-shortcuts.owner", this);
            scene.addEventFilter(KeyEvent.KEY_PRESSED, dynamicShortcutHandler);
        }
    }

    private void handleDynamicShortcut(KeyEvent event) {
        if (event == null || event.isConsumed() || ShortcutRegistry.isEditorTarget(event.getTarget())) return;
        // Shell-owned actions are catalog entries whose product/default scope is global. Users may
        // narrow those actions to a module/screen; configured scope is checked before execution.
        for (Action action : ShortcutRegistry.actions()) {
            if (action.scope() == ShortcutRegistry.Scope.EXCEL_STUDIO) continue;
            if (!ShortcutRegistry.matches(event, action)) continue;
            if (!ShortcutRegistry.permitted(action) || !ShortcutRegistry.scopeActive(action, event.getTarget())) continue;
            if (ShortcutRegistry.textInputBlocked(action, event.getTarget())) continue;
            if (ShortcutRegistry.requireSelection(action) && !ApplicationCommandDispatcher.hasSelection()) continue;
            runShortcutAction(action);
            event.consume();
            return;
        }
    }

    private void runShortcutAction(Action action) {
        switch (action) {
            case GLOBAL_SEARCH -> search();
            case TOGGLE_SIDEBAR -> toggleSidebar();
            case SAVE_CURRENT, EDIT_CURRENT, REFRESH_CURRENT, NEW_CURRENT, OPEN_SELECTED, DELETE_SELECTED, PRINT_CURRENT, EXPORT_CURRENT, CLOSE_BACK,
                 MASTER_DELETE, MASTER_EDIT, MASTER_REFRESH, MASTER_NEW -> ApplicationCommandDispatcher.execute(action);
            case NEW_SALE -> createSale();
            case NEW_PURCHASE -> createPurchase();
            case NEW_QUOTATION -> createQuotationFromShortcut();
            case NEW_CUSTOMER -> { openCustomers(); ApplicationCommandDispatcher.execute(Action.NEW_CURRENT); }
            case NEW_SUPPLIER -> { openSupplier(); ApplicationCommandDispatcher.execute(Action.NEW_CURRENT); }
            case NEW_MASTER -> { openMasters(); ApplicationCommandDispatcher.execute(Action.MASTER_NEW); }
            case DASHBOARD -> openDashboard();
            case SALES_REGISTER -> openSales();
            case SALES_RETURN -> openReturns();
            case QUOTATION_REGISTER -> openQuotations();
            case PURCHASE_REGISTER -> openPurchase();
            case PURCHASE_RETURN -> openPurchaseReturns();
            case ITEM_MASTER -> openItemMaster();
            case INVENTORY -> openInventory();
            case CUSTOMERS -> openCustomers();
            case SUPPLIERS -> openSupplier();
            case MASTERS -> openMasters();
            case BANK_STATEMENT -> openBankStatement();
            case BANK_ENTRY -> openBankEntry();
            case EXPENSE_ENTRY -> openExpenseEntry();
            case REMINDERS -> openReminderCenter();
            case USER_ACCESS -> openUserAccess();
            case NOTIFICATION_CENTER -> showNotifications();
            case MY_PROFILE -> showProfile();
            case CHANGE_PASSWORD -> changePassword();
            case TOGGLE_THEME -> toggleTheme();
            case SHORTCUT_HELP -> showShortcutInfo();
            case LOGOUT -> logout();
            case REPORTS -> openReports();
            case DATA_IMPORT -> openImport();
            case COMMUNICATION -> openCommunication();
            case EMAIL_CENTER -> openEmailCenter();
            case WHATSAPP_CENTER -> openWhatsappCenter();
            case EXCEL_STUDIO_OPEN -> openExcelStudio();
            case BACKUP_RESTORE -> openBackup();
            case SAFE_ROLLBACK -> openSafeRollback();
            case SETTINGS_COMPANY -> openSettingsCompany();
            case SETTINGS_PAYMENT -> openSettingsPayment();
            case SETTINGS_INVOICE -> openSettingsInvoice();
            case SETTINGS_NOTIFICATIONS -> openSettingsNotifications();
            case SETTINGS_EMAIL -> openSettingsEmail();
            case SETTINGS_WORKSPACE -> openSettingsWorkspace();
            case SETTINGS_SHORTCUTS -> openSettingsShortcuts();
            case SETTINGS_UPDATES -> openSettingsUpdates();
            default -> { }
        }
    }

    private void createQuotationFromShortcut() {
        QuotationEditorContext.open(null);
        openPage(btnQuotation, "Create Quotation", "/fxml/pages/QuotationEditor.fxml");
        if (lblBreadcrumb != null) lblBreadcrumb.setText("ERP  >  Quotations");
    }

    /** Applies the shared vector icon vocabulary to shell and navigation buttons. */
    private void applyIcon(Button button) {
        String text = button.getText() == null ? "" : button.getText().toLowerCase(Locale.ROOT);
        String icon = text.contains("dashboard") ? "dashboard"
            : text.contains("quotation") ? "quotation"
            : text.contains("import") ? "import"
            : text.contains("credit note") ? "credit_note"
            : text.contains("debit note") ? "debit_note"
            : text.contains("sale") ? "sale"
            : text.contains("purchase") ? "purchase"
            : text.contains("barcode") ? "barcode"
            : text.contains("inventory") ? "inventory"
            : text.contains("item") ? "item"
            : text.contains("master") ? "master"
            : text.contains("customer") || text.contains("crm") ? "customer"
            : text.contains("supplier") || text.contains("hrm") ? "supplier"
            : text.contains("bank") || text.contains("expense") ? "bank"
            : text.contains("aging") ? "wallet"
            : text.contains("financial statement") ? "report"
            : text.contains("finance") ? "wallet"
            : text.contains("eway") || text.contains("e-way") ? "delivery"
            : text.contains("gst") ? "tax"
            : text.contains("pdf studio") ? "pdf"
            : text.contains("excel studio") ? "excel"
            : text.contains("report") ? "report"
            : text.contains("email") || text.contains("communication") ? "email"
            : text.contains("document studio") ? "document"
            : text.contains("company") ? "business"
            : text.contains("invoice") || text.contains("delivery") ? "document"
            : text.contains("workspace") || text.contains("storage") ? "workspace"
            : text.contains("application update") ? "update"
            : text.contains("keyboard shortcut") ? "shortcut"
            : text.contains("notification") ? "notification"
            : text.contains("reminder") ? "reminder"
            : text.contains("rollback") ? "rollback"
            : text.contains("backup") ? "save"
            : text.contains("user access") ? "users"
            : text.contains("setting") ? "settings"
            : null;
        if (icon != null) button.setGraphic(IconFactory.icon(icon));
    }

    @FXML
    private StackPane workspaceContentHost;

    @FXML
    private StackPane contentPane;

    @FXML
    private HBox workspaceTabBar;

    @FXML
    private HBox workspaceTabContainer;

    @FXML
    private Button btnWorkspaceShortcutHint;

    private NavigationManager navigationManager;

    private void configureWorkspaceShortcutHint() {
        if (btnWorkspaceShortcutHint == null) return;
        btnWorkspaceShortcutHint.getProperties().put("erp-icon-preserve", true);
        btnWorkspaceShortcutHint.setGraphic(IconFactory.compactIcon("shortcut", 14));

        Label title = new Label("Workspace Tab Shortcuts");
        title.getStyleClass().add("workspace-shortcut-title");
        HBox header = new HBox(7, IconFactory.compactIcon("shortcut", 13), title);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("workspace-shortcut-header");

        VBox card = new VBox(
                7,
                header,
                workspaceShortcutRow("Ctrl+Tab", "workspace-shortcut-key-switch", "Switch active tab"),
                workspaceShortcutRow("Alt+W", "workspace-shortcut-key-close", "Close current tab"),
                workspaceShortcutRow("Ctrl+T", "workspace-shortcut-key-search", "Quick tab search"),
                workspaceShortcutFooter("Click icon to open all shortcuts")
        );
        card.getStyleClass().add("workspace-shortcut-tooltip-card");

        Tooltip tip = new Tooltip();
        tip.setGraphic(card);
        tip.setShowDelay(javafx.util.Duration.millis(120));
        tip.setShowDuration(javafx.util.Duration.seconds(12));
        tip.setHideDelay(javafx.util.Duration.millis(150));
        tip.getStyleClass().addAll("erp-tooltip", "workspace-shortcut-tooltip");
        btnWorkspaceShortcutHint.setTooltip(tip);
    }

    private HBox workspaceShortcutRow(String keys, String badgeStyleClass, String description) {
        Label keyBadge = new Label(keys);
        keyBadge.getStyleClass().addAll("workspace-shortcut-key", badgeStyleClass);
        Label desc = new Label(description);
        desc.getStyleClass().add("workspace-shortcut-desc");
        HBox row = new HBox(10, keyBadge, desc);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("workspace-shortcut-row");
        return row;
    }

    private Label workspaceShortcutFooter(String text) {
        Label footer = new Label(text);
        footer.getStyleClass().add("workspace-shortcut-footer");
        return footer;
    }

    @FXML
    private void showWorkspaceShortcuts() {
        showShortcutInfo();
    }


    @FXML
    private void toggleTheme() {

        ThemeManager.toggle(btnTheme.getScene());
        updateThemeButton();
        TeamChatManager.getInstance().refreshThemeEverywhere();

    }

    private void updateThemeButton() {
        boolean dark = ThemeManager.getCurrentTheme() == ThemeManager.Theme.DARK;
        btnTheme.setSelected(dark);
        btnTheme.setText(dark ? "Dark" : "Light");
        UiActionIcons.apply(btnTheme, dark ? "moon" : "sun", dark ? "Dark theme" : "Light theme");
    }


    @FXML
    private void toggleSidebar() {
        boolean visible = sidebarRoot == null || !sidebarRoot.isManaged();
        applySidebarVisibility(visible, true);
    }

    private void applySidebarVisibility(boolean visible, boolean persist) {
        if (sidebarRoot == null) return;
        hoverHideDelay.stop();
        hoverPeekActive = false;
        sidebarRoot.getStyleClass().remove("sidebar-floating-peek");
        sidebarRoot.setManaged(visible);
        sidebarRoot.setVisible(visible);
        if (persist) ConfigManager.set(sidebarPreferenceKey(), Boolean.toString(visible));
        refreshSidebarTogglePresentation();
        updateTopBarBrandBadgeVisibility(visible);
        if (contentPane != null) {
            contentPane.requestLayout();
            if (contentPane.getParent() != null) {
                contentPane.getParent().requestLayout();
                if (contentPane.getParent().getParent() != null) {
                    contentPane.getParent().getParent().requestLayout();
                }
            }
            if (btnSidebarToggle != null && btnSidebarToggle.getScene() != null && btnSidebarToggle.getScene().getRoot() != null) {
                btnSidebarToggle.getScene().getRoot().requestLayout();
            }
            org.example.util.RegisterUiSupport.reflowAfterShellResize(contentPane);
        }
    }

    private void showHoverPeekSidebar() {
        if (sidebarRoot == null || sidebarRoot.isManaged()) return;
        hoverHideDelay.stop();
        if (hoverPeekActive && sidebarRoot.isVisible()) return;

        BorderPane root = shellRoot != null ? shellRoot : (sidebarRoot.getParent() instanceof BorderPane bp ? bp : null);
        if (root == null) return;

        double topOffset = topBar != null ? topBar.getBoundsInParent().getMaxY() : 0.0;
        double bottomOffset = 0.0;
        if (root.getBottom() != null && root.getBottom().isVisible()) {
            bottomOffset = root.getBottom().getBoundsInParent().getHeight();
        }
        double availableHeight = root.getHeight() - topOffset - bottomOffset;
        if (availableHeight <= 0) availableHeight = 600.0;
        double prefW = sidebarRoot.prefWidth(-1);
        if (prefW <= 0) prefW = 215.0;

        sidebarRoot.toFront();
        sidebarRoot.relocate(0, topOffset);
        sidebarRoot.resize(prefW, availableHeight);
        if (!sidebarRoot.getStyleClass().contains("sidebar-floating-peek")) {
            sidebarRoot.getStyleClass().add("sidebar-floating-peek");
        }
        sidebarRoot.setVisible(true);
        hoverPeekActive = true;
    }

    private void updateHoverPeekDimensions() {
        if (sidebarRoot == null || sidebarRoot.isManaged() || !hoverPeekActive) return;
        BorderPane root = shellRoot != null ? shellRoot : (sidebarRoot.getParent() instanceof BorderPane bp ? bp : null);
        if (root == null) return;
        double topOffset = topBar != null ? topBar.getBoundsInParent().getMaxY() : 0.0;
        double bottomOffset = 0.0;
        if (root.getBottom() != null && root.getBottom().isVisible()) {
            bottomOffset = root.getBottom().getBoundsInParent().getHeight();
        }
        double availableHeight = root.getHeight() - topOffset - bottomOffset;
        if (availableHeight <= 0) availableHeight = 600.0;
        double prefW = sidebarRoot.prefWidth(-1);
        if (prefW <= 0) prefW = 215.0;
        sidebarRoot.relocate(0, topOffset);
        sidebarRoot.resize(prefW, availableHeight);
    }

    private void hideHoverPeekSidebar() {
        hoverHideDelay.stop();
        if (sidebarRoot == null || sidebarRoot.isManaged()) return;
        sidebarRoot.setVisible(false);
        sidebarRoot.getStyleClass().remove("sidebar-floating-peek");
        hoverPeekActive = false;
    }

    private void scheduleHoverHide() {
        if (sidebarRoot == null || sidebarRoot.isManaged() || !hoverPeekActive) return;
        hoverHideDelay.setOnFinished(e -> hideHoverPeekSidebar());
        hoverHideDelay.playFromStart();
    }

    private void installHoverPeekDrawer(Scene scene) {
        if (scene == null || hoverDrawerInstalled) return;
        hoverDrawerInstalled = true;

        scene.addEventFilter(MouseEvent.MOUSE_MOVED, event -> {
            if (sidebarRoot == null || sidebarRoot.isManaged()) return;

            double mouseX = event.getSceneX();
            double mouseY = event.getSceneY();

            if (!hoverPeekActive) {
                if (mouseX <= HOVER_EDGE_TRIGGER_X) {
                    showHoverPeekSidebar();
                }
            } else {
                double sidebarWidth = sidebarRoot.getWidth() > 0 ? sidebarRoot.getWidth() : 215.0;
                boolean insideSidebar = mouseX <= sidebarWidth && mouseY >= (topBar != null ? topBar.getHeight() : 0);
                boolean overToggleButton = btnSidebarToggle != null && btnSidebarToggle.localToScene(btnSidebarToggle.getBoundsInLocal()).contains(mouseX, mouseY);

                if (insideSidebar || overToggleButton) {
                    hoverHideDelay.stop();
                } else {
                    scheduleHoverHide();
                }
            }
        });

        if (btnSidebarToggle != null) {
            btnSidebarToggle.setOnMouseEntered(e -> {
                if (sidebarRoot != null && !sidebarRoot.isManaged()) {
                    showHoverPeekSidebar();
                }
            });
        }

        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (hoverPeekActive && sidebarRoot != null && !sidebarRoot.isManaged()) {
                double sidebarWidth = sidebarRoot.getWidth() > 0 ? sidebarRoot.getWidth() : 215.0;
                if (event.getSceneX() > sidebarWidth) {
                    hideHoverPeekSidebar();
                }
            }
        });

        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (hoverPeekActive && event.getCode() == KeyCode.ESCAPE) {
                hideHoverPeekSidebar();
                event.consume();
            }
        });

        BorderPane root = shellRoot != null ? shellRoot : (sidebarRoot != null && sidebarRoot.getParent() instanceof BorderPane bp ? bp : null);
        if (root != null) {
            root.heightProperty().addListener((obs, oldH, newH) -> {
                if (hoverPeekActive && sidebarRoot != null && !sidebarRoot.isManaged()) {
                    updateHoverPeekDimensions();
                }
            });
        }
    }

    private boolean loadSidebarVisiblePreference() {
        return Boolean.parseBoolean(ConfigManager.get(sidebarPreferenceKey(), "true"));
    }

    private String sidebarPreferenceKey() {
        String username = SessionService.current() == null ? "" : SessionService.current().getUsername();
        if (username == null || username.isBlank()) return "ui.sidebar.visible";
        String safe = username.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
        return "ui.user." + safe + ".sidebar.visible";
    }

    private void refreshSidebarTogglePresentation() {
        if (btnSidebarToggle == null) return;
        boolean pinned = sidebarRoot != null && sidebarRoot.isManaged();
        String tooltipText = pinned ? "Auto-hide navigation" : "Pin navigation";
        UiActionIcons.apply(btnSidebarToggle, "menu", tooltipText);
        btnSidebarToggle.setAccessibleText(tooltipText);
        if (btnSidebarToggle.getTooltip() != null) {
            String shortcut = ShortcutRegistry.display(Action.TOGGLE_SIDEBAR);
            String suffix = "Disabled".equals(shortcut) ? "" : " (" + shortcut + ")";
            btnSidebarToggle.getTooltip().setText(tooltipText + suffix);
        }
    }

    private void selectMenu(Button button) {
        clearSelection();
        if (button != null && !button.getStyleClass().contains("menu-selected")) button.getStyleClass().add("menu-selected");
    }

    private enum NavGroup { NONE, SALES, PURCHASE, BANK_EXPENSE, BILL_TO_TALLY, FINANCE, GST, DOCUMENT_STUDIO, SETTINGS }

    /** Initializes the sidebar in a compact state so a new login shows only top-level modules. */
    private void initializeSidebarAccordion() {
        configureChevron(lblSalesChevron);
        configureChevron(lblPurchaseChevron);
        configureChevron(lblBankExpenseChevron);
        configureChevron(lblBillToTallyChevron);
        configureChevron(lblFinanceChevron);
        configureChevron(lblGstChevron);
        configureChevron(lblDocumentStudioChevron);
        configureChevron(lblSettingsChevron);
        setGroupExpanded(NavGroup.SALES, false, false);
        setGroupExpanded(NavGroup.PURCHASE, false, false);
        setGroupExpanded(NavGroup.BANK_EXPENSE, false, false);
        setGroupExpanded(NavGroup.BILL_TO_TALLY, false, false);
        setGroupExpanded(NavGroup.FINANCE, false, false);
        setGroupExpanded(NavGroup.GST, false, false);
        setGroupExpanded(NavGroup.DOCUMENT_STUDIO, false, false);
        setGroupExpanded(NavGroup.SETTINGS, false, false);
    }

    private void configureChevron(Label chevron) {
        if (chevron == null) return;
        chevron.setText("");
        chevron.setGraphic(IconFactory.compactIcon("chevron", 13));
        chevron.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
    }

    @FXML private void toggleSalesMenu() { toggleGroup(NavGroup.SALES); }
    @FXML private void togglePurchaseMenu() { toggleGroup(NavGroup.PURCHASE); }
    @FXML private void toggleBankExpenseMenu() { toggleGroup(NavGroup.BANK_EXPENSE); }
    @FXML private void toggleBillToTallyMenu() { toggleGroup(NavGroup.BILL_TO_TALLY); }
    @FXML private void toggleFinanceMenu() { toggleGroup(NavGroup.FINANCE); }
    @FXML private void toggleGstMenu() { toggleGroup(NavGroup.GST); }
    @FXML private void toggleDocumentStudioMenu() { toggleGroup(NavGroup.DOCUMENT_STUDIO); }
    @FXML private void toggleSettingsMenu() { toggleGroup(NavGroup.SETTINGS); }

    private void toggleGroup(NavGroup group) {
        if (isGroupDisabled(group)) return;
        boolean willOpen = !isGroupExpanded(group);
        collapseAllSubmenus(group);
        setGroupExpanded(group, willOpen, true);
    }

    private boolean isGroupDisabled(NavGroup group) {
        Button parent = parentButton(group);
        return parent != null && parent.isDisable();
    }

    private boolean isGroupExpanded(NavGroup group) {
        VBox submenu = submenuFor(group);
        return submenu != null && submenu.isManaged();
    }

    private void collapseAllSubmenus(NavGroup except) {
        for (NavGroup group : new NavGroup[]{NavGroup.SALES, NavGroup.PURCHASE, NavGroup.BANK_EXPENSE, NavGroup.BILL_TO_TALLY, NavGroup.FINANCE, NavGroup.GST, NavGroup.DOCUMENT_STUDIO, NavGroup.SETTINGS}) {
            if (group != except) setGroupExpanded(group, false, true);
        }
    }

    private void collapseAllSubmenus() { collapseAllSubmenus(NavGroup.NONE); }

    private void setGroupExpanded(NavGroup group, boolean expanded, boolean animateChevron) {
        VBox submenu = submenuFor(group);
        Label chevron = chevronFor(group);
        Button parent = parentButton(group);
        if (submenu == null) return;

        submenu.setManaged(expanded);
        submenu.setVisible(expanded);
        if (parent != null) {
            if (expanded && !parent.getStyleClass().contains("nav-expanded")) parent.getStyleClass().add("nav-expanded");
            if (!expanded) parent.getStyleClass().remove("nav-expanded");
        }
        if (chevron != null) {
            double target = expanded ? 90.0 : 0.0;
            if (animateChevron && chevron.getScene() != null) {
                RotateTransition rt = new RotateTransition(Duration.millis(130), chevron);
                rt.setToAngle(target);
                rt.play();
            } else chevron.setRotate(target);
        }
    }

    private VBox submenuFor(NavGroup group) {
        return switch (group) {
            case SALES -> salesSubmenu;
            case PURCHASE -> purchaseSubmenu;
            case BANK_EXPENSE -> bankExpenseSubmenu;
            case BILL_TO_TALLY -> billToTallySubmenu;
            case FINANCE -> financeSubmenu;
            case GST -> gstSubmenu;
            case DOCUMENT_STUDIO -> documentStudioSubmenu;
            case SETTINGS -> null;
            default -> null;
        };
    }

    private Label chevronFor(NavGroup group) {
        return switch (group) {
            case SALES -> lblSalesChevron;
            case PURCHASE -> lblPurchaseChevron;
            case BANK_EXPENSE -> lblBankExpenseChevron;
            case BILL_TO_TALLY -> lblBillToTallyChevron;
            case FINANCE -> lblFinanceChevron;
            case GST -> lblGstChevron;
            case DOCUMENT_STUDIO -> lblDocumentStudioChevron;
            case SETTINGS -> null;
            default -> null;
        };
    }

    private Button parentButton(NavGroup group) {
        return switch (group) {
            case SALES -> btnSales;
            case PURCHASE -> btnPurchase;
            case BANK_EXPENSE -> btnBankExpense;
            case BILL_TO_TALLY -> btnBillToTallyNav;
            case FINANCE -> btnFinance;
            case GST -> btnGst;
            case DOCUMENT_STUDIO -> btnDocumentStudio;
            case SETTINGS -> null;
            default -> null;
        };
    }

    private NavGroup groupFor(Button button, String fxmlPath) {
        if (button == btnSales || button == btnSalesRegister || button == btnCreateSale || button == btnSalesReturn || button == btnCreditNote || button == btnQuotation || button == btnEnquiries)
            return NavGroup.SALES;
        if (button == btnPurchase || button == btnPurchaseRegister || button == btnCreatePurchase || button == btnPurchaseReturn || button == btnDebitNote)
            return NavGroup.PURCHASE;
        if (button == btnBankExpense || button == btnBankEntry || button == btnExpenseEntry || button == btnBankStatement || button == btnPurchaseRecon || button == btnReconSupplier)
            return NavGroup.BANK_EXPENSE;
        if (button == btnBillToTallyNav || button == btnBillToTally || button == btnClientsDirectory || button == btnClientTemplate)
            return NavGroup.BILL_TO_TALLY;
        if (button == btnFinance || button == btnGeneralLedger || button == btnFinancialStatements || button == btnAgingAnalysis)
            return NavGroup.FINANCE;
        if (button == btnGst || button == btnGstCompliance || button == btnEWayBill)
            return NavGroup.GST;
        if (button == btnDocumentStudio || button == btnExcelStudio)
            return NavGroup.DOCUMENT_STUDIO;
        if (button == btnSettings)
            return NavGroup.NONE;
        String path = fxmlPath == null ? "" : fxmlPath.toLowerCase(Locale.ROOT);
        if (path.contains("enquirieslist") || path.contains("quotation") || path.contains("saleslist") || path.contains("salesreturns") || path.contains("creditnoteregister") || path.endsWith("/sale.fxml")) return NavGroup.SALES;
        if (path.contains("purchaselist") || path.contains("purchasereturns") || path.contains("debitnoteregister") || path.endsWith("/purchase.fxml")) return NavGroup.PURCHASE;
        if (path.contains("bankexpense") || path.contains("bankstatement") || path.contains("purchaserecon") || path.contains("reconsupplier")) return NavGroup.BANK_EXPENSE;
        if (path.contains("billtotally") || path.contains("clientsdirectory") || path.contains("clienttemplate")) return NavGroup.BILL_TO_TALLY;
        if (path.contains("generalledger") || path.contains("financialstatements") || path.contains("aginganalysis")) return NavGroup.FINANCE;
        if (path.contains("gstcompliance") || path.contains("ewaybill")) return NavGroup.GST;
        if (path.contains("documentstudio") || path.contains("exceldesigner")) return NavGroup.DOCUMENT_STUDIO;
        if (path.contains("settings")) return NavGroup.NONE;
        return NavGroup.NONE;
    }

    private Button selectionButtonFor(Button button, String fxmlPath) {
        String path = fxmlPath == null ? "" : fxmlPath.toLowerCase(Locale.ROOT);
        if (path.contains("saleslist")) return btnSalesRegister;
        if (path.endsWith("/sale.fxml")) return btnCreateSale;
        if (path.contains("salesreturns")) return btnSalesReturn;
        if (path.contains("creditnoteregister")) return btnCreditNote;
        if (path.contains("enquirieslist")) return btnEnquiries;
        if (path.contains("quotation")) return btnQuotation;
        if (path.contains("purchaselist")) return btnPurchaseRegister;
        if (path.endsWith("/purchase.fxml")) return btnCreatePurchase;
        if (path.contains("purchasereturns")) return btnPurchaseReturn;
        if (path.contains("debitnoteregister")) return btnDebitNote;
        if (path.contains("bankstatement")) return btnBankStatement;
        if (path.contains("purchaserecon")) return btnPurchaseRecon;
        if (path.contains("reconsupplier")) return btnReconSupplier;
        if (path.contains("billtotally")) return btnBillToTally;
        if (path.contains("clientsdirectory")) return btnClientsDirectory;
        if (path.contains("clienttemplate")) return btnClientTemplate;
        if (path.contains("generalledger")) return btnGeneralLedger;
        if (path.contains("financialstatements")) return btnFinancialStatements;
        if (path.contains("aginganalysis")) return btnAgingAnalysis;
        if (path.contains("gstcompliance")) return btnGstCompliance;
        if (path.contains("ewaybill")) return btnEWayBill;
        if (path.contains("barcodestudio")) return btnBarcodeStudio;
        if (path.contains("exceldesigner")) return btnExcelStudio;
        return button;
    }

    private void synchronizeSidebar(NavGroup group) {
        if (group == NavGroup.NONE) collapseAllSubmenus();
        else {
            collapseAllSubmenus(group);
            setGroupExpanded(group, true, true);
        }
    }

    private void markGroupActive(NavGroup group) {
        Button parent = parentButton(group);
        if (parent != null && !parent.getStyleClass().contains("menu-group-active")) parent.getStyleClass().add("menu-group-active");
    }


    private List<Button> navigationButtons() {
        return java.util.stream.Stream.of(
                btnDashboard,
                btnSales, btnSalesRegister, btnCreateSale, btnSalesReturn, btnCreditNote, btnQuotation, btnEnquiries,
                btnPurchase, btnPurchaseRegister, btnCreatePurchase, btnPurchaseReturn, btnDebitNote,
                btnItem, btnMasters, btnBankExpense, btnBankEntry, btnExpenseEntry, btnBankStatement, btnPurchaseRecon, btnReconSupplier, btnBillToTallyNav, btnBillToTally, btnClientsDirectory, btnClientTemplate,
                btnFinance, btnGeneralLedger, btnFinancialStatements, btnAgingAnalysis,
                btnGst, btnGstCompliance, btnEWayBill,
                btnImport, btnInventory, btnBarcodeStudio, btnCustomer, btnSupplier, btnReports, btnReminders, btnUserAccess, btnAuditTrail, btnSystemDiagnosticsNav, btnCommunication,
                btnDocumentStudio, btnExcelStudio, btnSettings, btnSettingsCompany, btnSettingsPayment,
                btnSettingsInvoice, btnSettingsNotifications, btnSettingsEmail, btnSettingsSecurity, btnSettingsWorkspace,
                btnSettingsShortcuts, btnSettingsUpdates, btnSettingsModules,
                btnAutomationCenter,
                btnSafeRollback, btnBackup)
            .filter(java.util.Objects::nonNull)
            .toList();
    }

    private void clearSelection() {
        for (Button button : navigationButtons()) button.getStyleClass().remove("menu-selected");
        for (Button parent : new Button[]{btnSales, btnPurchase, btnBankExpense, btnFinance, btnGst, btnDocumentStudio, btnSettings}) {
            if (parent != null) parent.getStyleClass().remove("menu-group-active");
        }
    }

    private String currentUserName() {
        var user = SessionService.current();
        if (user == null || user.getFullName() == null || user.getFullName().isBlank()) return "User";
        return user.getFullName().trim();
    }

    /**
     * Keeps the shell page icon synchronized with the destination page.
     * The semantic is derived centrally from the page title, so individual FXML
     * screens never hardcode a second copy of their navigation icon.
     */
    private void updateShellPageIcon(String pageTitle) {
        if (shellPageIcon == null) return;
        String semantic = IconFactory.semanticForPageTitle(pageTitle);
        shellPageIcon.getChildren().setAll(IconFactory.icon(semantic, 28));
    }

    /** Applies one centrally owned company/environment/screen identity to the persistent shell. */
    private void applyScreenIdentity(String pageTitle) {
        String title = pageTitle == null || pageTitle.isBlank() ? "Dashboard" : pageTitle.trim();
        if (lblPageTitle != null) {
            lblPageTitle.setText(title);
            lblPageTitle.getStyleClass().removeIf(style -> style != null && style.startsWith("screen-title-"));
            String semantic = org.example.util.ScreenIdentity.styleClass(title);
            if (!lblPageTitle.getStyleClass().contains(semantic)) lblPageTitle.getStyleClass().add(semantic);
        }
        updateShellPageIcon(title);
        if (lblBreadcrumb != null) {
            String company = org.example.service.BrandingService.companyName();
            String environment = ConfigManager.getDeploymentEnvironment();
            String identity = "LOCAL".equals(environment) ? company : company + " • " + environment;
            lblBreadcrumb.setText(title.equals("Dashboard")
                    ? identity + " • Welcome back, " + currentUserName() + "!"
                    : identity + " • ERP  >  " + title);
        }
        org.example.util.SceneManager.updateScreenTitle(title);
    }

    private void openPage(Button button,
                          String pageTitle,
                          String fxmlPath) {
        if (hoverPeekActive) {
            hideHoverPeekSidebar();
        }

        if (fxmlPath != null && fxmlPath.toLowerCase(Locale.ROOT).contains("clientregistry") && !SessionService.isSuperAdmin()) {
            new OwnedAlert(Alert.AlertType.WARNING, "Access denied: Master Client Registry is restricted to Super Admin.").showAndWait();
            return;
        }

        String requiredPermission = permissionForPage(fxmlPath);
        if (requiredPermission != null && !PermissionService.allowed(requiredPermission)) {
            new OwnedAlert(Alert.AlertType.WARNING, "You do not have permission to open " + pageTitle + ". Required: " + requiredPermission).showAndWait();
            return;
        }
        if (navigationManager.loadPage(fxmlPath)) {
            NavGroup group = groupFor(button, fxmlPath);
            Button selectedButton = selectionButtonFor(button, fxmlPath);
            synchronizeSidebar(group);
            selectMenu(selectedButton);
            markGroupActive(group);
            applyScreenIdentity(pageTitle);
            org.example.ai.ActiveViewContextService.getInstance().updateActiveView(pageTitle, fxmlPath, contentPane);
        }
    }

    private String permissionForPage(String fxmlPath) {
        String path = fxmlPath == null ? "" : fxmlPath.toLowerCase(Locale.ROOT);
        if (path.contains("profile.fxml") || path.contains("notificationcenter") || path.contains("globalsearch")) return null;
        if (path.contains("dashboardhome")) return "DASHBOARD.VIEW";
        if (path.contains("enquirieslist")) return "QUOTATION.VIEW";
        if (path.contains("quotation")) return "QUOTATION.VIEW";
        if (path.contains("saleslist")) return "SALES.VIEW";
        if (path.endsWith("/sale.fxml")) return "SALES.CREATE";
        if (path.contains("salesreturns")) return "CREDIT_NOTE.VIEW";
        if (path.contains("purchaselist")) return "PURCHASE.VIEW";
        if (path.endsWith("/purchase.fxml")) return "PURCHASE.CREATE";
        if (path.contains("purchaserurns") || path.contains("purchasereturns")) return "DEBIT_NOTE.VIEW";
        if (path.contains("itemmaster") || path.contains("inventory")) return "INVENTORY.VIEW";
        if (path.contains("customer.fxml")) return "CUSTOMERS.VIEW";
        if (path.contains("suppliers.fxml")) return "SUPPLIERS.VIEW";
        if (path.contains("masterdata")) return "MASTERS.VIEW";
        if (path.contains("reports") || path.contains("reportviewer")) return "REPORTS.VIEW";
        if (path.contains("reminder")) return "REMINDERS.VIEW";
        if (path.contains("rolemanagement")) return PermissionService.allowed("USERS.MANAGE_ROLES") ? "USERS.MANAGE_ROLES" : "USERS.VIEW";
        if (path.contains("permissionmatrix")) return PermissionService.allowed("USERS.MANAGE_PERMISSIONS") ? "USERS.MANAGE_PERMISSIONS" : "USERS.VIEW";
        if (path.contains("registrationapprovals") || path.contains("useraccess")) return "USERS.VIEW";
        if (path.contains("backuprestore")) return "BACKUP.VIEW";
        if (path.contains("emailsettings")) return PermissionService.allowed("COMMUNICATION.VIEW") ? "COMMUNICATION.VIEW" : "SETTINGS.VIEW";
        if (path.contains("settings")) return "SETTINGS.VIEW";
        if (path.contains("saferollback")) return "SAFE_ROLLBACK.VIEW";
        if (path.contains("documentstudio") || path.contains("pdfdesigner") || path.contains("exceldesigner")) return "DOCUMENT_STUDIO.VIEW";
        if (path.contains("import.fxml")) return "IMPORT.VIEW";
        if (path.contains("communication")) return "COMMUNICATION.VIEW";
        if (path.contains("bankstatement")) return PermissionService.allowed("BANK_EXPENSE.STATEMENT") ? "BANK_EXPENSE.STATEMENT" : "BANK_EXPENSE.VIEW";
        if (path.contains("bankexpense")) return PermissionService.allowed("BANK_EXPENSE.ENTRY") ? "BANK_EXPENSE.ENTRY" : "BANK_EXPENSE.VIEW";
        if (path.contains("expenseentry")) return PermissionService.allowed("BANK_EXPENSE.EXPENSE") ? "BANK_EXPENSE.EXPENSE" : "BANK_EXPENSE.VIEW";
        if (path.contains("purchaserecon")) return "PURCHASE_RECON.VIEW";
        if (path.contains("reconsupplier")) return "RECON_SUPPLIER.VIEW";
        if (path.contains("billtotally") || path.contains("clientsdirectory") || path.contains("clienttemplate")) return "TALLY.VIEW";
        if (path.contains("generalledger")) return "GENERAL_LEDGER.VIEW";
        if (path.contains("financialstatements")) return "FINANCIAL_STATEMENTS.VIEW";
        if (path.contains("aginganalysis")) return "AGING_ANALYSIS.VIEW";
        if (path.contains("creditnoteregister")) return "CREDIT_NOTE.VIEW";
        if (path.contains("debitnoteregister")) return "DEBIT_NOTE.VIEW";
        if (path.contains("gstcompliance")) return "GST_COMPLIANCE.VIEW";
        if (path.contains("ewaybillcenter") || path.contains("ewaybill")) return "EWAY_BILL.VIEW";
        if (path.contains("barcodestudio")) return "BARCODE.VIEW";
        if (path.contains("globalaudit")) return PermissionService.allowed("AUDIT.VIEW") ? "AUDIT.VIEW" : "AUDIT.GLOBAL";
        if (path.contains("customer360")) return "CUSTOMERS.VIEW";
        if (path.contains("supplier360")) return "SUPPLIERS.VIEW";
        if (path.contains("automationcenter")) return "AUTOMATION.VIEW";
        return null;
    }

    @FXML
    private void openDashboard() {

        openPage(
            btnDashboard,
            "Dashboard",
            "/fxml/pages/DashboardHome.fxml"
        );

    }


    @FXML
    private void openItemMaster() {

        openPage(
            btnItem,
            "Item Master",
            "/fxml/pages/ItemMaster.fxml"
        );

    }

    @FXML
    private void openCustomers() {

        openPage(
            btnCustomer,
            "Customers",
            "/fxml/pages/Customer.fxml"
        );

    }

    @FXML
    private void openSupplier() {

        openPage(btnSupplier,
            "Suppliers",
            "/fxml/pages/Suppliers.fxml");

    }

    @FXML
    private void openInventory() {

        openPage(btnInventory,
            "Inventory",
            "/fxml/pages/Inventory.fxml");

    }

    @FXML
    private void openPurchase() {
        openPage(btnPurchaseRegister,
            "Purchase",
            "/fxml/pages/PurchaseList.fxml");

    }

    @FXML
    private void openSales() {
        openPage(btnSalesRegister,
            "Sales",
            "/fxml/pages/SalesList.fxml");

    }

    @FXML
    private void openQuotations() {
        openPage(btnQuotation, "Quotation Register", "/fxml/pages/Quotations.fxml");
    }

    @FXML
    private void openEnquiries() {
        openPage(btnEnquiries, "Website Enquiries", "/fxml/pages/EnquiriesList.fxml");
    }

    @FXML private void openBankEntry() {
        BankExpenseController.requestMode(BankExpenseController.Mode.BANK);
        openPage(btnBankEntry, "Bank Entry", "/fxml/pages/BankExpense.fxml");
    }

    @FXML private void openExpenseEntry() {
        BankExpenseController.requestMode(BankExpenseController.Mode.EXPENSE);
        openPage(btnExpenseEntry, "Expense Entry", "/fxml/pages/BankExpense.fxml");
    }

    @FXML private void openBankStatement() {
        openPage(btnBankStatement, "Bank Statement", "/fxml/pages/BankStatement.fxml");
    }

    @FXML private void openPurchaseRecon() {
        openPage(btnPurchaseRecon, "Purchase Recon", "/fxml/pages/PurchaseRecon.fxml");
    }

    @FXML private void openReconSupplier() {
        openPage(btnReconSupplier, "Recon Supplier", "/fxml/pages/ReconSupplier.fxml");
    }

    @FXML private void openBillToTally() {
        openPage(btnBillToTally, "Bill to Tally", "/fxml/pages/BillToTally.fxml");
    }

    @FXML private void openClientsDirectory() {
        openPage(btnClientsDirectory, "Clients", "/fxml/pages/ClientsDirectory.fxml");
    }

    @FXML private void openClientTemplate() {
        openPage(btnClientTemplate, "Templates", "/fxml/pages/ClientTemplate.fxml");
    }

    /** Refreshes company/environment identity after Company Settings are saved. */
    public static void refreshBranding() {
        DashboardController c = CURRENT;
        if (c == null) return;
        javafx.application.Platform.runLater(() -> {
            c.refreshCompanyFooter();
            c.refreshMenuBarBrandIdentity();
            org.example.service.BrandImagePresenter.applyPanelBackground(c.workspaceContentHost, true, c.contentPane);
            c.applyScreenIdentity(c.lblPageTitle == null ? "Dashboard" : c.lblPageTitle.getText());
            org.example.util.SceneManager.applyStageIcon(org.example.util.SceneManager.primaryStage);
        });
    }

    /** Lets administration child pages navigate inside the existing ERP shell. */
    public static void navigateFromChildPage(String title, String fxmlPath) {
        DashboardController c = currentVisibleShell();
        if (c == null) {
            javafx.application.Platform.runLater(() -> NavigationManager.navigateOrReport(fxmlPath));
            return;
        }
        javafx.application.Platform.runLater(() -> c.openPage(c.btnUserAccess, title, fxmlPath));
    }

    /** Lets Document Studio child pages keep the shell title and menu selection synchronized. */
    public static void navigateFromDocumentStudio(String title, String fxmlPath) {
        DashboardController c = currentVisibleShell();
        if (c == null) {
            javafx.application.Platform.runLater(() -> NavigationManager.navigateOrReport(fxmlPath));
            return;
        }
        javafx.application.Platform.runLater(() -> {
            Button target = c.btnExcelStudio;
            c.openPage(target == null ? c.btnDocumentStudio : target, title, fxmlPath);
        });
    }

    /** Lets a feature page navigate through the existing cached ERP shell. */
    public static void navigateFromChild(String title, String fxmlPath, BankExpenseController.Mode mode) {
        DashboardController c = currentVisibleShell();
        if (mode != null) BankExpenseController.requestMode(mode);
        if (c == null) {
            javafx.application.Platform.runLater(() -> NavigationManager.navigateOrReport(fxmlPath));
            return;
        }
        Button target = mode == BankExpenseController.Mode.EXPENSE ? c.btnExpenseEntry
            : mode == BankExpenseController.Mode.BANK ? c.btnBankEntry
            : fxmlPath != null && fxmlPath.endsWith("/PurchaseRecon.fxml") ? c.btnPurchaseRecon
            : fxmlPath != null && fxmlPath.endsWith("/BankStatement.fxml") ? c.btnBankStatement
            : c.btnBankExpense;
        javafx.application.Platform.runLater(() -> c.openPage(target, title, fxmlPath));
    }

    private static DashboardController currentVisibleShell() {
        DashboardController c = CURRENT;
        if (c == null || c.contentPane == null || c.contentPane.getScene() == null
                || c.contentPane.getScene().getWindow() == null
                || !c.contentPane.getScene().getWindow().isShowing()) return null;
        return c;
    }

    public static void showGlobalLoading(String message) {
        DashboardController c = currentVisibleShell();
        if (c != null && c.contentPane != null) {
            org.example.util.LoadingOverlayHelper.show(c.contentPane, message);
        }
    }

    public static void hideGlobalLoading() {
        DashboardController c = currentVisibleShell();
        if (c != null && c.contentPane != null) {
            org.example.util.LoadingOverlayHelper.hide(c.contentPane);
        }
    }

    @FXML private void createSale() { openPage(btnCreateSale, "Create Sale", "/fxml/pages/Sale.fxml"); }
    public static void createSaleFromWorkflow() {
        DashboardController c = currentVisibleShell();
        if (c == null) { NavigationManager.navigateOrReport("/fxml/pages/Sale.fxml"); return; }
        javafx.application.Platform.runLater(() -> c.openPage(c.btnCreateSale, "Create Sale", "/fxml/pages/Sale.fxml"));
    }

    public static void createPurchaseFromWorkflow() {
        DashboardController c = currentVisibleShell();
        if (c == null) { NavigationManager.navigateOrReport("/fxml/pages/Purchase.fxml"); return; }
        javafx.application.Platform.runLater(() -> c.openPage(c.btnCreatePurchase, "Create Purchase", "/fxml/pages/Purchase.fxml"));
    }

    public static void createQuotationFromWorkflow() {
        DashboardController c = currentVisibleShell();
        if (c == null) {
            QuotationEditorContext.open(null);
            NavigationManager.navigateOrReport("/fxml/pages/QuotationEditor.fxml");
            return;
        }
        javafx.application.Platform.runLater(c::createQuotationFromShortcut);
    }
    @FXML private void createPurchase() { openPage(btnCreatePurchase, "Create Purchase", "/fxml/pages/Purchase.fxml"); }
    @FXML private void openReturns() { openCreditNotes(); }
    @FXML private void openPurchaseReturns() { openDebitNotes(); }
    @FXML private void openReminderCenter() {
        openPage(btnReminders, "Reminder Center", "/fxml/pages/ReminderCenter.fxml");
        refreshReminderBadge();
    }
    @FXML private void openUserAccess() { openPage(btnUserAccess, "User Access & Permissions", "/fxml/pages/UserAccess.fxml"); }
    @FXML private void openAuditTrail() { openPage(btnAuditTrail, "Global Audit Trail", "/fxml/pages/GlobalAudit.fxml"); }
    @FXML private void openCommunication() {
        CommunicationScreenContext.select(null);
        openPage(btnCommunication, "Communication Center", "/fxml/pages/CommunicationCenter.fxml");
    }
    @FXML private void openDocumentStudio() { openExcelStudio(); }
    @FXML private void openExcelStudio() {
        org.example.documentstudio.controller.DocumentStudioContext.selectMode(org.example.documentstudio.controller.DocumentStudioContext.Mode.EXCEL);
        openPage(btnExcelStudio, "Excel Studio", "/fxml/pages/DocumentStudio.fxml");
    }
    @FXML private void openEmailCenter() {
        markCommunicationRead("EMAIL");
        CommunicationScreenContext.select("EMAIL");
        refreshEmailBadge();
        openPage(null, "Email Center", "/fxml/pages/CommunicationCenter.fxml");
    }

    /** Opens authoritative Enterprise System Logs & Application Diagnostics viewer. */
    @FXML private void openSystemDiagnostics() {
        if (!PermissionService.allowed("SYSTEM.VIEW")) {
            AppDialogService.warning(shellRoot, "Access Restricted", "Permission Required", "Your role is not authorized to inspect System Diagnostics.");
            return;
        }
        Node owner = btnSystemDiagnostics != null ? btnSystemDiagnostics : (btnSystemDiagnosticsNav != null ? btnSystemDiagnosticsNav : shellRoot);
        DiagnosticAutoScanner.markAllInspected();
        applyBadge(lblDiagnosticsBadge, 0);
        org.example.util.SystemDiagnosticsDialog.show(owner);
    }

    /** Opens only WhatsApp delivery activity and clears its own unread badge. */
    @FXML private void openWhatsappCenter() {
        markCommunicationRead("WHATSAPP");
        CommunicationScreenContext.select("WHATSAPP");
        refreshWhatsappBadge();
        openPage(null, "WhatsApp Activity", "/fxml/pages/CommunicationCenter.fxml");
    }

    private void markCommunicationRead(String channel) {
        try { insightsApi.markCommunicationRead(channel); }
        catch (Exception ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
    }

    @FXML
    private void openReports() {
        openPage(btnReports,
            "Reports",
            "/fxml/pages/Reports.fxml");

    }

    @FXML
    private void openImport() {
        openPage(btnImport,
            "Import",
            "/fxml/pages/Import.fxml");

    }

    @FXML
    private void openSettings() {
        openPage(btnSettings, "Settings", "/fxml/pages/Settings.fxml");
    }

    @FXML private void openSettingsCompany() {
        openSettingsSection(btnSettingsCompany, SettingsController.Section.COMPANY, "Company & Billing");
    }

    @FXML private void openSettingsPayment() {
        openSettingsSection(btnSettingsPayment, SettingsController.Section.PAYMENT, "Payment & Bank");
    }

    @FXML private void openSettingsInvoice() {
        openSettingsSection(btnSettingsInvoice, SettingsController.Section.INVOICE, "Invoice & Delivery");
    }

    @FXML private void openSettingsNotifications() {
        openSettingsSection(btnSettingsNotifications, SettingsController.Section.NOTIFICATIONS, "Notifications");
    }

    @FXML private void openSettingsEmail() {
        openSettingsSection(btnSettingsEmail, SettingsController.Section.EMAIL, "Email Settings");
    }

    @FXML private void openSettingsSecurity() {
        openSettingsSection(btnSettingsSecurity, SettingsController.Section.SECURITY, "Security & Session");
    }

    @FXML private void openSettingsWorkspace() {
        openSettingsSection(btnSettingsWorkspace, SettingsController.Section.WORKSPACE, "Workspace & Storage");
    }

    @FXML private void openSettingsShortcuts() {
        openSettingsSection(btnSettingsShortcuts, SettingsController.Section.SHORTCUTS, "Keyboard Shortcuts");
    }

    @FXML private void openSettingsUpdates() {
        openSettingsSection(btnSettingsUpdates, SettingsController.Section.UPDATES, "Application Updates");
    }

    @FXML private void openSettingsModules() {
        openSettingsSection(btnSettingsModules, SettingsController.Section.MODULES, "Module Activation");
    }

    private void initializeTeamChat() {
        TeamChatManager chat = TeamChatManager.getInstance();
        TeamChatRosterPopup rosterPopup = new TeamChatRosterPopup();
        if (chatOverlayLayer != null) {
            new TeamChatDockOverlay(chatOverlayLayer, rosterPopup, this::navigateFromChatRecord);
        }
        chat.start();
    }

    private void navigateFromChatRecord(String module) {
        switch (module == null ? "" : module) {
            case "SALE" -> openSales();
            case "PURCHASE" -> openPurchase();
            case "JOURNAL" -> openGeneralLedger();
            case "QUOTATION" -> openQuotations();
            case "CREDIT_NOTE" -> openCreditNotes();
            case "DEBIT_NOTE" -> openDebitNotes();
            case "CUSTOMER" -> openCustomers();
            case "SUPPLIER" -> openSupplier();
            default -> openSales();
        }
    }

    @FXML private void openGeneralLedger() {
        openPage(btnGeneralLedger, "General Ledger & Accounting", "/fxml/pages/GeneralLedger.fxml");
    }

    @FXML private void openFinancialStatements() {
        openPage(btnFinancialStatements, "Financial Statements", "/fxml/pages/FinancialStatements.fxml");
    }

    @FXML private void openAgingAnalysis() {
        openPage(btnAgingAnalysis, "AR / AP Aging Analysis", "/fxml/pages/AgingAnalysis.fxml");
    }

    @FXML private void openCreditNotes() {
        openPage(btnCreditNote, "Returns & Credit Notes", "/fxml/pages/CreditNoteRegister.fxml");
    }

    @FXML private void openDebitNotes() {
        openPage(btnDebitNote, "Returns & Debit Notes", "/fxml/pages/DebitNoteRegister.fxml");
    }

    @FXML private void openGstCompliance() {
        openPage(btnGstCompliance, "GST Compliance Center", "/fxml/pages/GstComplianceCenter.fxml");
    }

    @FXML private void openEWayBill() {
        openPage(btnEWayBill, "E-Way Bill & E-Invoice", "/fxml/pages/EWayBillCenter.fxml");
    }

    @FXML private void openBarcodeStudio() {
        openPage(btnBarcodeStudio, "Barcode Studio", "/fxml/pages/BarcodeStudio.fxml");
    }

    @FXML private void openAutomationCenter() {
        openPage(btnAutomationCenter, "Smart Automation Center", "/fxml/pages/AutomationCenter.fxml");
    }

    private void openSettingsSection(Button selectedButton, SettingsController.Section section, String title) {
        SettingsController.requestSection(section);
        openPage(selectedButton, "Settings • " + title, "/fxml/pages/Settings.fxml");
    }

    @FXML
    private void openSafeRollback() {
        openPage(btnSafeRollback, "Safe Rollback", "/fxml/pages/SafeRollback.fxml");
    }

    @FXML
    private void openBackup() {
        openPage(btnBackup, "Backup & Restore", "/fxml/pages/BackupRestore.fxml");
    }

    @FXML
    private void openMasters() {

        openPage(
            btnMasters,
            "Masters",
            "/fxml/pages/Masterdata.fxml"
        );

    }

    @FXML
    private void search() {
        String query = txtSearch.getText() == null ? "" : txtSearch.getText().trim();
        if (query.isBlank()) {
            return;
        }
        txtSearch.clear();
        GlobalSearchContext.open(query);
        openPage(null, "Global Search", "/fxml/pages/GlobalSearch.fxml");
    }

    /** Opens the selected result and preserves its document reference for detail screens. */

    /** Selects a semantic SVG icon for each search result module. */

    @FXML
    private void showNotifications() {
        Node owner = btnNotifications != null ? btnNotifications : shellRoot;
        org.example.util.NotificationCenterDialog.show(owner, this::refreshShellIndicatorsAsync);
    }




    /** Refreshes the red unread counter beside the header notification button. */

    /** Refreshes the unread email-delivery activity badge in the application header. */
    private void refreshEmailBadge() {
        if (lblEmailBadge == null) return;
        int count = 0; try { count = insightsApi.shellCounts().email(); } catch (Exception ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
        lblEmailBadge.setText(count > 99 ? "99+" : Integer.toString(count));
        lblEmailBadge.setVisible(count > 0); lblEmailBadge.setManaged(count > 0);
    }

    /** Displays unread WhatsApp communication records in the shared application header. */
    private void refreshWhatsappBadge() {
        if (lblWhatsappBadge == null) return;
        int count = 0; try { count = insightsApi.shellCounts().whatsapp(); } catch (Exception ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
        lblWhatsappBadge.setText(count > 99 ? "99+" : Integer.toString(count));
        lblWhatsappBadge.setVisible(count > 0); lblWhatsappBadge.setManaged(count > 0);
    }

    /** Shows the number of currently open or overdue reminders in the header. */
    private void refreshReminderBadge() {
        if (lblReminderBadge == null) return;
        int count = 0; try { count = insightsApi.shellCounts().reminders(); } catch (Exception ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
        lblReminderBadge.setText(count > 99 ? "99+" : Integer.toString(count));
        lblReminderBadge.setVisible(count > 0); lblReminderBadge.setManaged(count > 0);
    }


    private void configureProfileMenuIcons() {
        if (menuUser == null) return;
        for (javafx.scene.control.MenuItem item : menuUser.getItems()) {
            if (item instanceof javafx.scene.control.SeparatorMenuItem) continue;
            String text = item.getText() == null ? "" : item.getText().toLowerCase(java.util.Locale.ROOT);
            String semantic = text.contains("registry") || text.contains("client") ? "master"
                : text.contains("profile") ? "user"
                : text.contains("setting") ? "settings"
                : text.contains("licensing") || text.contains("licensor") ? "shield"
                : text.contains("backup") ? "backup"
                : text.contains("reminder") ? "reminder"
                : text.contains("user access") ? "security"
                : text.contains("import") ? "import"
                : text.contains("document studio") ? "document"
                : text.contains("password") ? "lock"
                : text.contains("logout") ? "exit"
                : "document";
            item.getProperties().put("erp.icon.semantic", semantic);
        }
        IconFactory.decorateMenuItemsOnly(menuUser);
    }

    @FXML
    private void showProfile() {
        openPage(null, "My Profile", "/fxml/pages/Profile.fxml");
    }

    @FXML private void openBackupRestore() { openPage(null, "Backup & Restore", "/fxml/pages/BackupRestore.fxml"); }
    @FXML private void openDataImport() { openPage(null, "Data Import", "/fxml/pages/Import.fxml"); }
    @FXML private void openLicenseRenewalDialog() {
        LicenseRenewalDialogController.show(contentPane != null && contentPane.getScene() != null ? contentPane.getScene().getWindow() : null);
    }

    @FXML private void openClientRegistry() {
        openPage(null, "Client Registry", "/fxml/pages/ClientRegistry.fxml");
    }

    @FXML private void openRemoteAccessDialog() {
        RemoteAccessDialogController.show(contentPane != null && contentPane.getScene() != null ? contentPane.getScene().getWindow() : null);
    }

    @FXML
    private void changePassword() {
        if (SessionService.current() == null) {
            return;
        }

        Dialog<ButtonType> dialog = new OwnedDialog<>();
        dialog.setTitle("Change Password");
        dialog.setHeaderText("Set a new password");

        PasswordField newPassword = new PasswordField();
        PasswordField confirmPassword = new PasswordField();
        PasswordField currentPassword = new PasswordField();
        currentPassword.setPromptText("Current password");
        newPassword.setPromptText("New password");
        confirmPassword.setPromptText("Confirm new password");

        GridPane form = new GridPane();
        form.setHgap(10);
        form.setVgap(10);
        form.addRow(0, new Label("Current password:"), currentPassword);
        form.addRow(1, new Label("New password:"), newPassword);
        form.addRow(2, new Label("Confirm password:"), confirmPassword);

        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> {
            String password = newPassword.getText();
            if (password.isBlank()) {
                new OwnedAlert(Alert.AlertType.WARNING, "Password cannot be empty.").showAndWait();
                return;
            }
            if (!password.equals(confirmPassword.getText())) {
                new OwnedAlert(Alert.AlertType.WARNING, "The passwords do not match.").showAndWait();
                return;
            }

            new UserService().changePassword(SessionService.current().getId(), currentPassword.getText(), password);
            NotificationService.add("Your account password was changed.");
            org.example.util.AppDialogService.success(contentPane,"Password changed","Password changed successfully.");
        });
    }

    @FXML
    private void logout() {
        if (!org.example.navigation.UnsavedChangesManager.allowExit("sign out")) return;
        stopRecurringTasks();
        ApiSession.setSessionRevocationListener(null);
        sendClientHeartbeatAsync(0L, true);
        org.example.util.UiTaskExecutor.cancelAllReads();
        org.example.navigation.NavigationManager.clearGlobalCache();
        org.example.navigation.WorkspaceTabManager.reset();
        try { new org.example.service.UserService().logout(); }
        finally { SessionService.clear(); }
        org.example.util.SceneManager.showLogin();
    }


    @Override
    public void onScreenHidden() {
        GlobalSearchContext.clear();
    }
}
