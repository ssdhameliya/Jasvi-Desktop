package org.example.controller;

import org.example.util.AppDialogService;

import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import org.example.api.licensing.ClientRegistryApiClient;
import org.example.navigation.ScreenLifecycle;
import org.example.shared.licensing.HardwareFingerprintUtil;
import org.example.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.DecimalFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ClientRegistryController implements ScreenLifecycle {
    private static final Logger log = LoggerFactory.getLogger(ClientRegistryController.class);
    private static final DecimalFormat CURRENCY_FMT = new DecimalFormat("#,##0.00");

    @FXML private StackPane pageIcon;
    @FXML private Button btnRegisterClient;
    @FXML private Button btnRefresh;
    @FXML private Button btnTestAlert;
    @FXML private Button btnRunWatchdog;

    @FXML private StackPane kpiTotalIcon;
    @FXML private StackPane kpiActiveIcon;
    @FXML private StackPane kpiPendingLeadsIcon;
    @FXML private StackPane kpiArrIcon;
    @FXML private Label lblKpiTotal;
    @FXML private Label lblKpiActive;
    @FXML private Label lblKpiPendingLeads;
    @FXML private Label lblKpiPendingTrend;
    @FXML private Label lblKpiArr;

    @FXML private TabPane registryTabPane;
    @FXML private Tab tabClients;
    @FXML private Tab tabLeads;
    @FXML private Tab tabPlans;

    // Tab 1: Clients Table
    @FXML private TextField txtSearch;
    @FXML private ComboBox<String> cmbFilterStatus;
    @FXML private Button btnResetFilter;
    @FXML private TableView<Map<String, Object>> tableClients;
    @FXML private TableColumn<Map<String, Object>, String> colStatus;
    @FXML private TableColumn<Map<String, Object>, String> colCompany;
    @FXML private TableColumn<Map<String, Object>, String> colPurchased;
    @FXML private TableColumn<Map<String, Object>, String> colMachineId;
    @FXML private TableColumn<Map<String, Object>, String> colRemoteUrl;
    @FXML private TableColumn<Map<String, Object>, String> colLiveStatus;
    @FXML private TableColumn<Map<String, Object>, String> colPendingRegs;
    @FXML private TableColumn<Map<String, Object>, String> colContact;
    @FXML private TableColumn<Map<String, Object>, String> colTier;
    @FXML private TableColumn<Map<String, Object>, String> colAnnualFee;
    @FXML private TableColumn<Map<String, Object>, String> colValidUntil;
    @FXML private TableColumn<Map<String, Object>, Void> colActions;

    // Tab 2: Leads Table
    @FXML private TextField txtLeadSearch;
    @FXML private ComboBox<String> cmbLeadFilterStatus;
    @FXML private Button btnResetLeadFilter;
    @FXML private TableView<Map<String, Object>> tableLeads;
    @FXML private TableColumn<Map<String, Object>, String> colLeadStatus;
    @FXML private TableColumn<Map<String, Object>, String> colLeadCompany;
    @FXML private TableColumn<Map<String, Object>, String> colLeadContact;
    @FXML private TableColumn<Map<String, Object>, String> colLeadPhone;
    @FXML private TableColumn<Map<String, Object>, String> colLeadMachineId;
    @FXML private TableColumn<Map<String, Object>, String> colLeadTier;
    @FXML private TableColumn<Map<String, Object>, String> colLeadUtr;
    @FXML private TableColumn<Map<String, Object>, String> colLeadAmount;
    @FXML private TableColumn<Map<String, Object>, String> colLeadDate;
    @FXML private TableColumn<Map<String, Object>, Void> colLeadActions;

    // Tab 3: Plans Table & Commercial Settings
    @FXML private Button btnAddPlan;
    @FXML private TableView<Map<String, Object>> tablePlans;
    @FXML private TableColumn<Map<String, Object>, String> colPlanCode;
    @FXML private TableColumn<Map<String, Object>, String> colPlanName;
    @FXML private TableColumn<Map<String, Object>, String> colPlanFee;
    @FXML private TableColumn<Map<String, Object>, String> colPlanUsers;
    @FXML private TableColumn<Map<String, Object>, String> colPlanDays;
    @FXML private TableColumn<Map<String, Object>, String> colPlanFeatures;
    @FXML private TableColumn<Map<String, Object>, String> colPlanStatus;
    @FXML private TableColumn<Map<String, Object>, Void> colPlanActions;
    @FXML private Button btnPlanPaidDetails;

    @FXML private TextField txtCommPhone;
    @FXML private TextField txtCommVpa;
    @FXML private TextField txtCommPayee;
    @FXML private TextField txtCommGst;
    @FXML private TextArea txtCommLeadTpl;
    @FXML private TextArea txtCommIssuedTpl;
    @FXML private Button btnSaveCommercialSettings;

    private Map<String, Object> currentCommercialSettings = new java.util.HashMap<>();

    private final ClientRegistryApiClient api = new ClientRegistryApiClient();

    private final ObservableList<Map<String, Object>> masterList = FXCollections.observableArrayList();
    private FilteredList<Map<String, Object>> filteredList;

    private final ObservableList<Map<String, Object>> leadsMasterList = FXCollections.observableArrayList();
    private FilteredList<Map<String, Object>> leadsFilteredList;

    private final ObservableList<Map<String, Object>> plansList = FXCollections.observableArrayList();

    @FXML
    public void initialize() {
        if (pageIcon != null) pageIcon.getChildren().setAll(IconFactory.icon("shield", 22));
        if (kpiTotalIcon != null) kpiTotalIcon.getChildren().setAll(IconFactory.icon("customer", 18));
        if (kpiActiveIcon != null) kpiActiveIcon.getChildren().setAll(IconFactory.icon("active", 18));
        if (kpiPendingLeadsIcon != null) kpiPendingLeadsIcon.getChildren().setAll(IconFactory.icon("clock", 18));
        if (kpiArrIcon != null) kpiArrIcon.getChildren().setAll(IconFactory.icon("dollar", 18));

        if (btnRegisterClient != null) btnRegisterClient.setGraphic(IconFactory.compactIcon("add", 14));
        if (btnRunWatchdog != null) btnRunWatchdog.setGraphic(IconFactory.compactIcon("clock", 14));
        if (btnTestAlert != null) btnTestAlert.setGraphic(IconFactory.compactIcon("alert", 14));
        if (btnRefresh != null) btnRefresh.setGraphic(IconFactory.compactIcon("refresh", 14));
        if (btnResetFilter != null) btnResetFilter.setGraphic(IconFactory.compactIcon("reset", 14));
        if (btnResetLeadFilter != null) btnResetLeadFilter.setGraphic(IconFactory.compactIcon("reset", 14));
        if (btnAddPlan != null) btnAddPlan.setGraphic(IconFactory.compactIcon("add", 14));
        if (btnSaveCommercialSettings != null) btnSaveCommercialSettings.setGraphic(IconFactory.compactIcon("settings", 14));

        if (cmbFilterStatus != null) {
            cmbFilterStatus.setItems(FXCollections.observableArrayList("All Statuses", "ACTIVE", "EXPIRING", "EXPIRED", "BLOCKED", "RELEASED", "REVOKED"));
            cmbFilterStatus.setValue("All Statuses");
            cmbFilterStatus.valueProperty().addListener((obs, o, n) -> applyFilters());
        }

        if (cmbLeadFilterStatus != null) {
            cmbLeadFilterStatus.setItems(FXCollections.observableArrayList("All Statuses", "PENDING", "APPROVED", "REJECTED"));
            cmbLeadFilterStatus.setValue("All Statuses");
            cmbLeadFilterStatus.valueProperty().addListener((obs, o, n) -> applyLeadFilters());
        }

        setupTableColumns();
        setupFiltering();

        setupLeadTableColumns();
        setupLeadFiltering();

        setupPlanTableColumns();
    }

    // ==========================================
    // TAB 1: REGISTERED CLIENTS SETUP
    // ==========================================

    private void setupTableColumns() {
        if (tableClients == null) return;
        DynamicTableLayoutManager.install(tableClients);
        tableClients.setFixedCellSize(46.0);

        colStatus.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("status", "ACTIVE"))));
        colStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label badge = new Label(status);
                badge.getStyleClass().add("status-badge");
                String upper = status.toUpperCase(Locale.ROOT);
                if ("ACTIVE".equals(upper)) {
                    badge.getStyleClass().addAll("status-positive", "badge-active");
                } else if ("REVOKED".equals(upper)) {
                    badge.getStyleClass().addAll("status-negative", "badge-cancelled");
                } else {
                    badge.getStyleClass().addAll("status-warning", "badge-warning");
                }
                setGraphic(badge);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setAlignment(Pos.CENTER);
            }
        });

        colCompany.setCellValueFactory(cell -> {
            String name = String.valueOf(cell.getValue().getOrDefault("company_name", "-"));
            Object rawCode = cell.getValue().get("company_code");
            String code = rawCode == null || "null".equalsIgnoreCase(rawCode.toString().trim()) ? "" : rawCode.toString().trim();
            return new SimpleStringProperty(code.isBlank() ? name : name + "\nCode: " + code);
        });

        if (colPurchased != null) {
            colPurchased.setCellValueFactory(cell -> {
                Object p = cell.getValue().get("is_purchased");
                boolean isPurchased = (p == null || Boolean.TRUE.equals(p) || "true".equalsIgnoreCase(p.toString()));
                String tier = String.valueOf(cell.getValue().getOrDefault("tier", "GOLD"));
                return new SimpleStringProperty(isPurchased ? "PURCHASED|" + tier : "TRIAL|" + tier);
            });
            colPurchased.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(String val, boolean empty) {
                    super.updateItem(val, empty);
                    if (empty || val == null) {
                        setGraphic(null);
                        setText(null);
                        return;
                    }
                    String[] parts = val.split("\\|", 2);
                    boolean isPurchased = "PURCHASED".equalsIgnoreCase(parts[0]);
                    String tier = parts.length > 1 ? parts[1] : "GOLD";
                    Label badge = new Label(isPurchased ? "✅ " + tier + " • Purchased" : "🟡 " + tier + " • Unpaid/Trial");
                    badge.getStyleClass().addAll("status-badge", isPurchased ? "status-positive" : "status-warning");
                    setGraphic(badge);
                    setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                    setAlignment(Pos.CENTER);
                }
            });
        }

        colMachineId.setCellValueFactory(cell -> {
            String m = String.valueOf(cell.getValue().getOrDefault("machine_id", ""));
            if (m.length() == 16) {
                m = String.format("%s-%s-%s-%s", m.substring(0, 4), m.substring(4, 8), m.substring(8, 12), m.substring(12, 16));
            }
            return new SimpleStringProperty(m);
        });

        colRemoteUrl.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("remote_url", ""))));
        colRemoteUrl.setCellFactory(col -> new TableCell<>() {
            private final Hyperlink link = new Hyperlink();
            private final Tooltip tooltip = new Tooltip();
            private String activeUrl;
            {
                link.setGraphic(IconFactory.compactIcon("link", 13));
                link.getStyleClass().add("table-hyperlink");
                link.setTooltip(tooltip);
                link.setOnAction(e -> {
                    if (activeUrl == null || activeUrl.isBlank()) return;
                    try {
                        if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                            java.awt.Desktop.getDesktop().browse(URI.create(activeUrl));
                        }
                    } catch (Exception ex) {
                        AppDialogService.error(tableClients, "Browser Error", "Could not open URL", ex.getMessage());
                    }
                });
            }

            @Override
            protected void updateItem(String url, boolean empty) {
                super.updateItem(url, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    activeUrl = null;
                    setGraphic(null);
                    setText(null);
                    return;
                }
                if (url == null || url.isBlank() || "null".equalsIgnoreCase(url)) {
                    activeUrl = null;
                    setGraphic(null);
                    setText("⚪ No Tunnel");
                    setContentDisplay(ContentDisplay.TEXT_ONLY);
                    setAlignment(Pos.CENTER);
                    return;
                }
                if (!url.equals(activeUrl)) {
                    activeUrl = url;
                    link.setText(url);
                    tooltip.setText("Click to test or open remote support endpoint:\n" + url);
                }
                setText(null);
                if (getGraphic() != link) {
                    setGraphic(link);
                }
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setAlignment(Pos.CENTER_LEFT);
            }
        });

        colLiveStatus.setMinWidth(190);
        colLiveStatus.setCellValueFactory(cell -> {
            Object hb = cell.getValue().get("last_heartbeat_at");
            Object ver = cell.getValue().get("client_version");
            Object activeUsers = cell.getValue().get("active_users_count");
            Object maxUsers = cell.getValue().get("max_users");
            Object todaySecObj = cell.getValue().get("today_total_seconds");
            Object todayUsersObj = cell.getValue().get("today_users_count");
            String hbStr = (hb != null && !"null".equalsIgnoreCase(hb.toString())) ? hb.toString() : "";
            String v = (ver != null && !ver.toString().isBlank() && !"null".equalsIgnoreCase(ver.toString())) ? ver.toString() : "";
            int act = parseIntVal(activeUsers, 0);
            int max = Math.max(1, parseIntVal(maxUsers, 1));
            long todaySec = parseLongVal(todaySecObj, 0L);
            int todayUsers = parseIntVal(todayUsersObj, 0);
            return new SimpleStringProperty(hbStr + "|" + v + "|" + act + "|" + max + "|" + todaySec + "|" + todayUsers);
        });
        colLiveStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String raw, boolean empty) {
                super.updateItem(raw, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                if (raw == null || raw.isBlank()) {
                    Label offline = new Label("⚪ Offline • Today 0m");
                    offline.getStyleClass().addAll("status-badge", "status-neutral");
                    setGraphic(offline);
                    setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                    setAlignment(Pos.CENTER);
                    return;
                }
                String[] parts = raw.split("\\|", 6);
                String hbStr = parts[0];
                String ver = parts.length > 1 ? parts[1] : "";
                int activeCount = parts.length > 2 ? parseIntVal(parts[2], 0) : 0;
                int maxUsers = parts.length > 3 ? Math.max(1, parseIntVal(parts[3], 1)) : 1;
                long todaySec = parts.length > 4 ? parseLongVal(parts[4], 0L) : 0L;
                int todayUsers = parts.length > 5 ? parseIntVal(parts[5], 0) : 0;

                Instant hbTime = null;
                try {
                    hbTime = Instant.parse(hbStr);
                } catch (Exception ignored) {
                    try {
                        hbTime = java.time.LocalDateTime.parse(hbStr.replace(" ", "T")).atZone(java.time.ZoneId.systemDefault()).toInstant();
                    } catch (Exception ignored2) {}
                }

                String compactToday = formatCompactWorkDuration(todaySec);
                Label badge;
                if (activeCount > 0 || (hbTime != null && Duration.between(hbTime, Instant.now()).toMinutes() <= 15)) {
                    int liveCount = Math.max(activeCount, 0);
                    String text = (liveCount > 0 ? liveCount + "/" + maxUsers + " Online" : "Online") + " • Today " + compactToday;
                    if (maxUsers > 0 && liveCount >= maxUsers) {
                        badge = new Label("🟡 " + text);
                        badge.getStyleClass().addAll("status-badge", "status-warning");
                    } else {
                        badge = new Label("🟢 " + text);
                        badge.getStyleClass().addAll("status-badge", "status-positive", "badge-active");
                    }
                } else if (hbTime != null && Duration.between(hbTime, Instant.now()).toHours() < 24) {
                    long hours = Duration.between(hbTime, Instant.now()).toHours();
                    String seenText = hours == 0 ? "Recent" : hours + "h ago";
                    badge = new Label("🟡 " + seenText + " • Today " + compactToday);
                    badge.getStyleClass().addAll("status-badge", "status-warning");
                } else {
                    String offlineTail = todaySec > 0 ? ("Today " + compactToday) : (hbStr.length() > 10 ? hbStr.substring(0, 10) : "Offline");
                    badge = new Label("⚪ " + (todaySec > 0 ? "Offline • " + offlineTail : "Offline" + (offlineTail.equals("Offline") ? "" : " • " + offlineTail)));
                    badge.getStyleClass().addAll("status-badge", "status-neutral");
                }

                badge.setMinWidth(Region.USE_PREF_SIZE);
                badge.setCursor(javafx.scene.Cursor.HAND);
                badge.setOnMouseClicked(event -> {
                    if (getTableRow() != null && getTableRow().getItem() != null) {
                        showUserTelemetryDialog(getTableRow().getItem());
                    }
                    event.consume();
                });

                String tooltipText = "Active Connected Users Now: " + activeCount + " of " + maxUsers +
                        "\nUsers Worked Today: " + todayUsers +
                        "\nTotal Work Today (All Users): " + formatWorkDuration(todaySec) +
                        (ver.isBlank() ? "" : "\nERP Client Version: " + ver) +
                        (hbStr.isBlank() ? "" : "\nLast Live Heartbeat: " + hbStr) +
                        "\n\n👉 Click to open Day-Wise & User Work-Hours Telemetry";
                Tooltip tooltip = new Tooltip(tooltipText);
                Tooltip.install(badge, tooltip);

                setGraphic(badge);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setAlignment(Pos.CENTER);
            }
        });

        if (colPendingRegs != null) {
            colPendingRegs.setCellValueFactory(cell -> {
                int count = parseIntVal(cell.getValue().get("pending_registrations_count"), 0);
                Object rawSummary = cell.getValue().get("pending_registrations_summary");
                String summary = rawSummary == null || "null".equalsIgnoreCase(rawSummary.toString().trim()) ? "" : rawSummary.toString().trim();
                return new SimpleStringProperty(count + "|" + summary);
            });
            colPendingRegs.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(String raw, boolean empty) {
                    super.updateItem(raw, empty);
                    if (empty || raw == null) {
                        setGraphic(null);
                        setText(null);
                        return;
                    }
                    String[] parts = raw.split("\\|", 2);
                    int count = parseIntVal(parts[0], 0);
                    String summary = parts.length > 1 ? parts[1] : "";
                    Label badge = new Label(count > 0 ? "🔔 " + count + " Pending" : "0 Pending");
                    badge.getStyleClass().addAll("status-badge", count > 0 ? "status-warning" : "status-neutral");
                    badge.setMinWidth(Region.USE_PREF_SIZE);
                    if (!summary.isBlank()) {
                        Tooltip tip = new Tooltip("Pending User Registrations awaiting Admin approval:\n" + summary);
                        tip.setWrapText(true);
                        tip.setMaxWidth(420);
                        Tooltip.install(badge, tip);
                    } else if (count == 0) {
                        Tooltip.install(badge, new Tooltip("No pending user registrations reported from this client node."));
                    }
                    setGraphic(badge);
                    setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                    setAlignment(Pos.CENTER);
                }
            });
        }

        colContact.setCellValueFactory(cell -> {
            Object rawPerson = cell.getValue().get("contact_person");
            Object rawPhone = cell.getValue().get("phone");
            String person = rawPerson == null || "null".equalsIgnoreCase(rawPerson.toString().trim()) ? "" : rawPerson.toString().trim();
            String phone = rawPhone == null || "null".equalsIgnoreCase(rawPhone.toString().trim()) ? "" : rawPhone.toString().trim();
            String combined = person.isBlank() ? phone : (phone.isBlank() ? person : person + "\n" + phone);
            return new SimpleStringProperty(combined.isBlank() ? "-" : combined);
        });
        installWrappingTextCell(colContact, "phone");

        colTier.setCellValueFactory(cell -> {
            String tier = String.valueOf(cell.getValue().getOrDefault("tier", "GOLD"));
            Object maxUsers = cell.getValue().get("max_users");
            return new SimpleStringProperty(tier + "\n(" + (maxUsers != null ? maxUsers : 5) + " Users)");
        });
        installWrappingTextCell(colTier, "user");

        colAnnualFee.setCellValueFactory(cell -> {
            Object fee = cell.getValue().get("annual_fee");
            if (fee instanceof Number n) {
                return new SimpleStringProperty("₹" + CURRENCY_FMT.format(n.doubleValue()));
            }
            return new SimpleStringProperty("₹3,500.00");
        });

        colValidUntil.setCellValueFactory(cell -> {
            Object vu = cell.getValue().get("valid_until");
            if (vu != null) {
                String str = vu.toString();
                try {
                    return new SimpleStringProperty(BusinessClock.formatDate(str));
                } catch (Exception ignored) {
                    return new SimpleStringProperty(str.length() > 10 ? str.substring(0, 10) : str);
                }
            }
            return new SimpleStringProperty("-");
        });

        colActions.setCellFactory(col -> new TableCell<>() {
            private final MenuButton actionsBtn = new MenuButton("Actions");

            {
                actionsBtn.getStyleClass().addAll("table-action-menu", "approved-row-action");
                actionsBtn.setGraphic(IconFactory.compactIcon("actions", 14));
                actionsBtn.setContentDisplay(ContentDisplay.LEFT);
                actionsBtn.setGraphicTextGap(6);

                MenuItem miLiveUsers = new MenuItem("Inspect Live Users & Work Hours");
                miLiveUsers.setGraphic(IconFactory.compactIcon("users", 13));
                miLiveUsers.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) showUserTelemetryDialog(item);
                });

                MenuItem miKickUsers = new MenuItem("Kick Active User Sessions");
                miKickUsers.setGraphic(IconFactory.compactIcon("delete", 13));
                miKickUsers.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) handleKickAllClientSessions(item);
                });

                MenuItem miEditAccess = new MenuItem("Edit Plan & Module Access");
                miEditAccess.setGraphic(IconFactory.compactIcon("edit", 13));
                miEditAccess.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) showClientLicenseDialog(item);
                });

                MenuItem miLinkTemplates = new MenuItem("Link Document Templates");
                miLinkTemplates.setGraphic(IconFactory.compactIcon("document", 13));
                miLinkTemplates.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) showCompanyTemplateLinkDialog(item);
                });

                MenuItem miRenew = new MenuItem("Renew (+1 Year)");
                miRenew.setGraphic(IconFactory.compactIcon("refresh", 13));
                miRenew.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) handleRenewClient(item, 365);
                });

                MenuItem miRenewCustom = new MenuItem("Custom Renewal Days...");
                miRenewCustom.setGraphic(IconFactory.compactIcon("calendar", 13));
                miRenewCustom.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) promptCustomRenewal(item);
                });

                MenuItem miCopyToken = new MenuItem("Copy License Token");
                miCopyToken.setGraphic(IconFactory.compactIcon("copy", 13));
                miCopyToken.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) copyLicenseToken(item);
                });

                MenuItem miExport = new MenuItem("Export .jlic File");
                miExport.setGraphic(IconFactory.compactIcon("download", 13));
                miExport.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) exportLicenseFile(item);
                });

                MenuItem miEmail = new MenuItem("Send via Email");
                miEmail.setGraphic(IconFactory.compactIcon("email", 13));
                miEmail.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) sendEmail(item);
                });

                MenuItem miWhatsApp = new MenuItem("Send via WhatsApp");
                miWhatsApp.setGraphic(IconFactory.compactIcon("share", 13));
                miWhatsApp.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) sendWhatsApp(item);
                });

                MenuItem miDispatchAll = new MenuItem("Multi-Channel Dispatch");
                miDispatchAll.setGraphic(IconFactory.compactIcon("dispatch", 13));
                miDispatchAll.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) dispatchAll(item);
                });

                MenuItem miTestUrl = new MenuItem("Test Remote URL");
                miTestUrl.setGraphic(IconFactory.compactIcon("link", 13));
                miTestUrl.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) testRemoteUrl(item);
                });

                MenuItem miRelease = new MenuItem("Release Workstation Seat");
                miRelease.setGraphic(IconFactory.compactIcon("refresh", 13));
                miRelease.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) handleReleaseWorkstation(item);
                });

                MenuItem miRevoke = new MenuItem("Revoke License");
                miRevoke.setGraphic(IconFactory.compactIcon("delete", 13));
                miRevoke.setOnAction(e -> {
                    Map<String, Object> item = getTableView().getItems().get(getIndex());
                    if (item != null) handleRevokeClient(item);
                });

                actionsBtn.getItems().addAll(miLiveUsers, miRelease, miKickUsers, miEditAccess, miLinkTemplates, miRenew, miRenewCustom, miCopyToken, miExport, miEmail, miWhatsApp, miDispatchAll, miTestUrl, new SeparatorMenuItem(), miRevoke);
                IconFactory.decorateActionMenu(actionsBtn);
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : actionsBtn);
            }
        });

        tableClients.setRowFactory(tv -> {
            TableRow<Map<String, Object>> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (row.isEmpty() || e.getButton() != javafx.scene.input.MouseButton.PRIMARY || e.getClickCount() != 2
                        || org.example.util.RegisterUiSupport.isInteractiveTableTarget(e.getPickResult().getIntersectedNode(), row)) return;
                Map<String, Object> item = row.getItem();
                tableClients.getSelectionModel().select(item);
                openClientInspectionDialog(item);
                e.consume();
            });
            return row;
        });
    }

    private void setupFiltering() {
        filteredList = new FilteredList<>(masterList, p -> true);
        tableClients.setItems(filteredList);

        if (txtSearch != null) {
            txtSearch.textProperty().addListener((obs, o, n) -> applyFilters());
        }
    }

    private void applyFilters() {
        String query = txtSearch != null ? txtSearch.getText().trim().toLowerCase(Locale.ROOT) : "";
        String status = cmbFilterStatus != null ? cmbFilterStatus.getValue() : "All Statuses";

        filteredList.setPredicate(item -> {
            if (status != null && !"All Statuses".equalsIgnoreCase(status)) {
                String itemStatus = String.valueOf(item.getOrDefault("status", "ACTIVE")).trim().toUpperCase(Locale.ROOT);
                java.time.Instant vu = parseInstantLenient(item.get("valid_until"));
                java.time.Instant now = java.time.Instant.now();
                boolean matches = switch (status.trim().toUpperCase(Locale.ROOT)) {
                    case "EXPIRING" -> "ACTIVE".equals(itemStatus) && vu != null && !vu.isBefore(now)
                            && vu.isBefore(now.plus(30, java.time.temporal.ChronoUnit.DAYS));
                    case "EXPIRED" -> "EXPIRED".equals(itemStatus) || ("ACTIVE".equals(itemStatus) && vu != null && vu.isBefore(now));
                    default -> status.equalsIgnoreCase(itemStatus);
                };
                if (!matches) return false;
            }

            if (!query.isBlank()) {
                String comp = String.valueOf(item.getOrDefault("company_name", "")).toLowerCase(Locale.ROOT);
                String code = String.valueOf(item.getOrDefault("company_code", "")).toLowerCase(Locale.ROOT);
                String mach = String.valueOf(item.getOrDefault("machine_id", "")).toLowerCase(Locale.ROOT);
                String cont = String.valueOf(item.getOrDefault("contact_person", "")).toLowerCase(Locale.ROOT);
                String ph = String.valueOf(item.getOrDefault("phone", "")).toLowerCase(Locale.ROOT);
                return comp.contains(query) || code.contains(query) || mach.contains(query) || cont.contains(query) || ph.contains(query);
            }

            return true;
        });
    }

    // ==========================================
    // TAB 2: INBOUND LEADS / APPROVAL REQUESTS
    // ==========================================

    private void setupLeadTableColumns() {
        if (tableLeads == null) return;
        DynamicTableLayoutManager.install(tableLeads);

        colLeadStatus.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("status", "PENDING"))));
        colLeadStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label badge = new Label(status);
                badge.getStyleClass().add("status-badge");
                String upper = status.toUpperCase(Locale.ROOT);
                if ("APPROVED".equals(upper)) {
                    badge.getStyleClass().addAll("status-positive", "badge-active");
                } else if ("REJECTED".equals(upper)) {
                    badge.getStyleClass().addAll("status-negative", "badge-cancelled");
                } else {
                    badge.getStyleClass().addAll("status-warning", "badge-warning");
                }
                setGraphic(badge);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setAlignment(Pos.CENTER);
            }
        });

        colLeadCompany.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("company_name", "-"))));
        colLeadContact.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("contact_person", "-"))));
        colLeadPhone.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("phone", "-"))));

        colLeadMachineId.setCellValueFactory(cell -> {
            String m = String.valueOf(cell.getValue().getOrDefault("machine_id", ""));
            if (m.length() == 16) {
                m = String.format("%s-%s-%s-%s", m.substring(0, 4), m.substring(4, 8), m.substring(8, 12), m.substring(12, 16));
            }
            return new SimpleStringProperty(m);
        });

        colLeadTier.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("requested_tier", "GOLD"))));

        if (colLeadUtr != null) {
            colLeadUtr.setCellValueFactory(cell -> {
                Object raw = cell.getValue().get("utr_reference");
                String utr = (raw != null && !"null".equalsIgnoreCase(raw.toString()) && !raw.toString().isBlank())
                        ? raw.toString().trim() : "-";
                return new SimpleStringProperty(utr);
            });
        }
        if (colLeadAmount != null) {
            colLeadAmount.setCellValueFactory(cell -> {
                Object raw = cell.getValue().get("payment_amount");
                String amt = (raw instanceof Number n && n.doubleValue() > 0)
                        ? String.format(java.util.Locale.ENGLISH, "₹ %.2f", n.doubleValue()) : "-";
                return new SimpleStringProperty(amt);
            });
        }

        colLeadDate.setCellValueFactory(cell -> {
            Object dt = cell.getValue().get("created_at");
            if (dt != null) {
                try {
                    return new SimpleStringProperty(BusinessClock.formatDate(dt.toString()));
                } catch (Exception ignored) {
                    return new SimpleStringProperty(dt.toString().substring(0, Math.min(10, dt.toString().length())));
                }
            }
            return new SimpleStringProperty("-");
        });

        colLeadActions.setCellFactory(col -> new TableCell<>() {
            private final MenuButton actionsBtn = new MenuButton("Actions");
            private final MenuItem miView = new MenuItem("View Request Details");
            private final MenuItem miApprove = new MenuItem("Approve & Issue License");
            private final MenuItem miReject = new MenuItem("Reject Request");
            private final MenuItem miCopyMachine = new MenuItem("Copy Machine Hardware ID");
            private final MenuItem miWhatsApp = new MenuItem("Send via WhatsApp");
            private final MenuItem miEmail = new MenuItem("Send via Email");
            private final MenuItem miDelete = new MenuItem("Delete Request Lead");

            {
                actionsBtn.getStyleClass().addAll("table-action-menu", "approved-row-action");
                actionsBtn.setGraphic(IconFactory.compactIcon("actions", 14));
                actionsBtn.setContentDisplay(ContentDisplay.LEFT);
                actionsBtn.setGraphicTextGap(6);

                miView.setGraphic(IconFactory.compactIcon("view", 13));
                miView.setOnAction(e -> {
                    Map<String, Object> lead = getTableView().getItems().get(getIndex());
                    if (lead != null) showLeadDetailsDialog(lead);
                });

                miApprove.setGraphic(IconFactory.compactIcon("check", 13));
                miApprove.setOnAction(e -> {
                    Map<String, Object> lead = getTableView().getItems().get(getIndex());
                    if (lead != null) handleApproveLead(lead);
                });

                miReject.setGraphic(IconFactory.compactIcon("delete", 13));
                miReject.setOnAction(e -> {
                    Map<String, Object> lead = getTableView().getItems().get(getIndex());
                    if (lead != null) handleRejectLead(lead);
                });

                miCopyMachine.setGraphic(IconFactory.compactIcon("copy", 13));
                miCopyMachine.setOnAction(e -> {
                    Map<String, Object> lead = getTableView().getItems().get(getIndex());
                    if (lead != null) copyMachineId(String.valueOf(lead.get("machine_id")));
                });

                miWhatsApp.setGraphic(IconFactory.compactIcon("share", 13));
                miWhatsApp.setOnAction(e -> {
                    Map<String, Object> lead = getTableView().getItems().get(getIndex());
                    if (lead != null) sendWhatsAppLead(lead);
                });

                miEmail.setGraphic(IconFactory.compactIcon("email", 13));
                miEmail.setOnAction(e -> {
                    Map<String, Object> lead = getTableView().getItems().get(getIndex());
                    if (lead != null) sendEmailLead(lead);
                });

                miDelete.setGraphic(IconFactory.compactIcon("delete", 13));
                miDelete.setOnAction(e -> {
                    Map<String, Object> lead = getTableView().getItems().get(getIndex());
                    if (lead != null) handleDeleteLead(lead);
                });

                actionsBtn.getItems().addAll(
                        miView,
                        miApprove,
                        miReject,
                        miCopyMachine,
                        miWhatsApp,
                        miEmail,
                        new SeparatorMenuItem(),
                        miDelete
                );
                IconFactory.decorateActionMenu(actionsBtn);
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getIndex() >= getTableView().getItems().size()) {
                    setGraphic(null);
                    return;
                }
                Map<String, Object> lead = getTableView().getItems().get(getIndex());
                String status = String.valueOf(lead.getOrDefault("status", "PENDING"));
                boolean pending = "PENDING".equalsIgnoreCase(status);
                miApprove.setDisable(!pending);
                miReject.setDisable(!pending);
                setGraphic(actionsBtn);
            }
        });

        tableLeads.setRowFactory(tv -> {
            TableRow<Map<String, Object>> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (row.isEmpty() || e.getButton() != javafx.scene.input.MouseButton.PRIMARY || e.getClickCount() != 2
                        || org.example.util.RegisterUiSupport.isInteractiveTableTarget(e.getPickResult().getIntersectedNode(), row)) return;
                Map<String, Object> lead = row.getItem();
                tableLeads.getSelectionModel().select(lead);
                openLeadInspectionDialog(lead);
                e.consume();
            });
            return row;
        });
    }

    private void setupLeadFiltering() {
        leadsFilteredList = new FilteredList<>(leadsMasterList, p -> true);
        tableLeads.setItems(leadsFilteredList);

        if (txtLeadSearch != null) {
            txtLeadSearch.textProperty().addListener((obs, o, n) -> applyLeadFilters());
        }
    }

    private void applyLeadFilters() {
        String query = txtLeadSearch != null ? txtLeadSearch.getText().trim().toLowerCase(Locale.ROOT) : "";
        String status = cmbLeadFilterStatus != null ? cmbLeadFilterStatus.getValue() : "All Statuses";

        leadsFilteredList.setPredicate(item -> {
            if (status != null && !"All Statuses".equalsIgnoreCase(status)) {
                String itemStatus = String.valueOf(item.getOrDefault("status", "PENDING"));
                if (!status.equalsIgnoreCase(itemStatus)) return false;
            }

            if (!query.isBlank()) {
                String comp = String.valueOf(item.getOrDefault("company_name", "")).toLowerCase(Locale.ROOT);
                String mach = String.valueOf(item.getOrDefault("machine_id", "")).toLowerCase(Locale.ROOT);
                String cont = String.valueOf(item.getOrDefault("contact_person", "")).toLowerCase(Locale.ROOT);
                String ph = String.valueOf(item.getOrDefault("phone", "")).toLowerCase(Locale.ROOT);
                String utr = String.valueOf(item.getOrDefault("utr_reference", "")).toLowerCase(Locale.ROOT);
                return comp.contains(query) || mach.contains(query) || cont.contains(query) || ph.contains(query) || utr.contains(query);
            }

            return true;
        });
    }

    private void handleApproveLead(Map<String, Object> lead) {
        Long id = ((Number) lead.get("id")).longValue();
        String company = String.valueOf(lead.getOrDefault("company_name", "Client"));
        String defaultTier = String.valueOf(lead.getOrDefault("requested_tier", "GOLD"));

        Dialog<Map<String, Object>> dialog = new OwnedDialog<>(tableLeads);
        dialog.setTitle("Approve Lead & Issue License");
        dialog.setHeaderText("Issue cryptographically signed license for " + company);

        ButtonType btnApprove = new ButtonType("Approve & Issue", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnApprove, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 24, 20, 24));

        ComboBox<String> cmbTier = new ComboBox<>(activePlanTierCodes());
        cmbTier.setValue(cmbTier.getItems().contains(defaultTier) ? defaultTier : (cmbTier.getItems().isEmpty() ? defaultTier : cmbTier.getItems().getFirst()));
        TextField txtDays = new TextField("365");

        String utrRef = lead.get("utr_reference") != null && !String.valueOf(lead.get("utr_reference")).isBlank()
                && !"null".equalsIgnoreCase(String.valueOf(lead.get("utr_reference")))
                ? String.valueOf(lead.get("utr_reference")).trim() : "-";
        String payAmount = lead.get("payment_amount") instanceof Number n && n.doubleValue() > 0
                ? String.format(java.util.Locale.ENGLISH, "₹ %.2f", n.doubleValue()) : "-";

        grid.add(new Label("Company:"), 0, 0);
        grid.add(new Label(company), 1, 0);
        grid.add(new Label("Machine ID:"), 0, 1);
        grid.add(new Label(String.valueOf(lead.get("machine_id"))), 1, 1);
        grid.add(new Label("Payment UTR Ref:"), 0, 2);
        grid.add(new Label(utrRef), 1, 2);
        grid.add(new Label("Reported Amount:"), 0, 3);
        grid.add(new Label(payAmount), 1, 3);
        grid.add(new Label("License Tier *:"), 0, 4);
        grid.add(cmbTier, 1, 4);
        grid.add(new Label("Validity (Days) *:"), 0, 5);
        grid.add(txtDays, 1, 5);

        dialog.getDialogPane().setContent(grid);
        PopupTableWorkspace.prepareDialog(dialog, 600);
        dialog.setResultConverter(b -> {
            if (b == btnApprove) {
                int days = 365;
                try { days = Integer.parseInt(txtDays.getText().trim()); } catch (Exception ignored) {}
                return Map.of("tier", cmbTier.getValue(), "days", days);
            }
            return null;
        });

        dialog.showAndWait().ifPresent(req -> {
            UiTaskExecutor.submitActionWithOverlay(
                    tableLeads,
                    "Approving Registration Lead & Generating License...",
                    "approve-lead-" + id,
                    () -> api.approveLead(id, String.valueOf(req.get("tier")), (Integer) req.get("days")),
                    res -> {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> dispatch = (Map<String, Object>) res.get("dispatch");
                        boolean waSent = dispatch != null && Boolean.TRUE.equals(dispatch.get("whatsappSent"));
                        boolean emSent = dispatch != null && Boolean.TRUE.equals(dispatch.get("emailSent"));

                        if (waSent) {
                            AppDialogService.success(tableLeads, "Lead Approved & Dispatched",
                                    "License issued and dispatched automatically via WhatsApp to " + company + "!" +
                                            (emSent ? " (and official email sent)" : ""));
                        } else {
                            AppDialogService.success(tableLeads, "Lead Approved", "License issued for " + company + ". Opening WhatsApp Web...");
                            openManualWhatsApp(res);
                        }
                        loadDataAsync();
                    },
                    err -> AppDialogService.error(tableLeads, "Approval Error", "Could not approve lead", err.getMessage())
            );
        });
    }

    private void handleRejectLead(Map<String, Object> lead) {
        Long id = ((Number) lead.get("id")).longValue();
        String company = String.valueOf(lead.getOrDefault("company_name", "Client"));
        String utrRef = lead.get("utr_reference") != null && !String.valueOf(lead.get("utr_reference")).isBlank()
                && !"null".equalsIgnoreCase(String.valueOf(lead.get("utr_reference")))
                ? String.valueOf(lead.get("utr_reference")).trim() : "-";

        Dialog<String> dialog = new OwnedDialog<>(tableLeads);
        dialog.setTitle("Reject Activation Request — " + company);
        dialog.setHeaderText("Decline request #" + id + " for " + company + " (UTR: " + utrRef + ")");

        ButtonType btnDecline = new ButtonType("Confirm Rejection", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnDecline, ButtonType.CANCEL);

        VBox box = new VBox(10);
        box.setPadding(new Insets(16, 20, 16, 20));
        Label prompt = new Label("Remarks / Reason (sent to Client Company & Super Admin confirmation email):");
        prompt.setWrapText(true);
        TextArea txtReason = new TextArea();
        txtReason.setPromptText("e.g. UTR reference not matched in bank statement / incorrect amount");
        txtReason.setPrefRowCount(3);
        txtReason.setWrapText(true);
        box.getChildren().addAll(prompt, txtReason);
        dialog.getDialogPane().setContent(box);
        PopupTableWorkspace.prepareDialog(dialog, 580);
        dialog.setResultConverter(b -> b == btnDecline ? (txtReason.getText() == null ? "" : txtReason.getText().trim()) : null);

        dialog.showAndWait().ifPresent(reason -> UiTaskExecutor.submitActionWithOverlay(
                tableLeads,
                "Rejecting Registration Lead & Notifying Client...",
                "reject-lead-" + id,
                () -> api.rejectLead(id, reason),
                res -> {
                    AppDialogService.info(tableLeads, "Lead Rejected",
                            "Request for " + company + " marked declined; client and Super Admin confirmation emails queued.");
                    loadDataAsync();
                },
                err -> AppDialogService.error(tableLeads, "Reject Error", "Could not reject lead", err.getMessage())
        ));
    }

    private void copyToClipboard(String text, String successMsg) {
        if (text == null || text.isBlank() || "-".equals(text)) return;
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
        javafx.scene.Node owner = (tableClients != null && tableClients.getScene() != null) ? tableClients : tableLeads;
        AppDialogService.info(owner, "Copied", successMsg + ":\n" + text);
    }

    private void copyMachineId(String machineId) {
        if (machineId == null || machineId.isBlank()) return;
        String clean = machineId.replace("-", "").toUpperCase(Locale.ROOT);
        String formatted = clean.length() == 16
                ? String.format("%s-%s-%s-%s", clean.substring(0, 4), clean.substring(4, 8), clean.substring(8, 12), clean.substring(12, 16))
                : clean;
        copyToClipboard(formatted, "Machine Hardware ID copied to clipboard");
    }

    private void copyRemoteUrl(String remoteUrl) {
        copyToClipboard(remoteUrl, "Remote Tunnel URL copied to clipboard");
    }

    private void showLeadDetailsDialog(Map<String, Object> lead) {
        String company = String.valueOf(lead.getOrDefault("company_name", "Client"));
        String contact = String.valueOf(lead.getOrDefault("contact_person", "-"));
        String phone = String.valueOf(lead.getOrDefault("phone", "-"));
        String email = String.valueOf(lead.getOrDefault("email", "-"));
        String machine = String.valueOf(lead.getOrDefault("machine_id", "-"));
        if (machine.length() == 16) {
            machine = String.format("%s-%s-%s-%s", machine.substring(0, 4), machine.substring(4, 8), machine.substring(8, 12), machine.substring(12, 16));
        }
        String tier = String.valueOf(lead.getOrDefault("requested_tier", "GOLD"));
        String status = String.valueOf(lead.getOrDefault("status", "PENDING"));
        String utrRef = lead.get("utr_reference") != null && !String.valueOf(lead.get("utr_reference")).isBlank()
                && !"null".equalsIgnoreCase(String.valueOf(lead.get("utr_reference")))
                ? String.valueOf(lead.get("utr_reference")) : "-";
        String payAmount = lead.get("payment_amount") instanceof Number n && n.doubleValue() > 0
                ? String.format(java.util.Locale.ENGLISH, "₹ %.2f", n.doubleValue()) : "-";
        String reqDays = lead.get("requested_days") instanceof Number n && n.intValue() > 0
                ? (n.intValue() + " Days") : "Standard (365 Days)";
        String notes = String.valueOf(lead.getOrDefault("notes", "-"));
        String remoteUrl = String.valueOf(lead.getOrDefault("remote_url", "-"));
        String createdAt = String.valueOf(lead.getOrDefault("created_at", "-"));

        Dialog<Void> dialog = new OwnedDialog<>(tableLeads);
        dialog.setTitle("Registration Lead Dossier - " + company);
        dialog.setHeaderText("Inbound Activation Lead Details for " + company);

        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(12);
        grid.setPadding(new Insets(20, 24, 20, 24));

        Label lblStatusBadge = new Label(status);
        lblStatusBadge.getStyleClass().add("status-badge");
        if ("APPROVED".equalsIgnoreCase(status)) {
            lblStatusBadge.getStyleClass().addAll("status-positive", "badge-active");
        } else if ("REJECTED".equalsIgnoreCase(status)) {
            lblStatusBadge.getStyleClass().addAll("status-negative", "badge-cancelled");
        } else {
            lblStatusBadge.getStyleClass().addAll("status-warning", "badge-warning");
        }

        int r = 0;
        grid.add(new Label("Status:"), 0, r);
        grid.add(lblStatusBadge, 1, r++);
        grid.add(new Label("Company Name:"), 0, r);
        grid.add(new Label(company), 1, r++);
        grid.add(new Label("Contact Person:"), 0, r);
        grid.add(new Label(contact), 1, r++);
        grid.add(new Label("Phone / WhatsApp:"), 0, r);
        grid.add(new Label(phone), 1, r++);
        grid.add(new Label("Email Address:"), 0, r);
        grid.add(new Label(email), 1, r++);
        grid.add(new Label("Machine Hardware ID:"), 0, r);
        grid.add(new Label(machine), 1, r++);
        grid.add(new Label("Requested Tier:"), 0, r);
        grid.add(new Label(tier), 1, r++);
        grid.add(new Label("Requested Validity:"), 0, r);
        grid.add(new Label(reqDays), 1, r++);
        grid.add(new Label("Payment UTR Ref:"), 0, r);
        grid.add(new Label(utrRef), 1, r++);
        grid.add(new Label("Reported Amount Paid:"), 0, r);
        grid.add(new Label(payAmount), 1, r++);
        grid.add(new Label("Remote Cloud URL:"), 0, r);
        grid.add(new Label(remoteUrl), 1, r++);
        grid.add(new Label("Submission Date:"), 0, r);
        grid.add(new Label(createdAt), 1, r++);
        grid.add(new Label("Notes / Telemetry:"), 0, r);
        grid.add(new Label(notes), 1, r++);

        dialog.getDialogPane().setContent(grid);
        PopupTableWorkspace.prepareDialog(dialog, 620);
        dialog.showAndWait();
    }

    private void handleDeleteLead(Map<String, Object> lead) {
        Long id = ((Number) lead.get("id")).longValue();
        String company = String.valueOf(lead.getOrDefault("company_name", "Client"));

        boolean confirmed = AppDialogService.confirm(
                tableLeads,
                "Delete Request Lead",
                "Permanently delete inbound registration lead for " + company + "?",
                "This action cannot be undone."
        );
        if (!confirmed) return;

        UiTaskExecutor.submitActionWithOverlay(
                tableLeads,
                "Deleting Registration Lead...",
                "delete-lead-" + id,
                () -> api.deleteLead(id),
                res -> {
                    AppDialogService.info(tableLeads, "Lead Deleted", "Registration lead for " + company + " deleted.");
                    loadDataAsync();
                },
                err -> AppDialogService.error(tableLeads, "Delete Error", "Could not delete lead", err.getMessage())
        );
    }

    private void sendEmailLead(Map<String, Object> lead) {
        String email = String.valueOf(lead.getOrDefault("email", "")).trim();
        if (email.isBlank()) {
            AppDialogService.warning(tableLeads, "Email Missing", "No email address registered for this lead.");
            return;
        }
        String company = String.valueOf(lead.getOrDefault("company_name", "Client"));
        String machine = String.valueOf(lead.getOrDefault("machine_id", ""));
        String status = String.valueOf(lead.getOrDefault("status", "PENDING"));

        String subject = "Jasvi ERP License Request - " + company;
        String body = "Dear " + company + " Team,\n\n" +
                ("APPROVED".equalsIgnoreCase(status)
                        ? "Your Jasvi ERP activation request for Terminal ID: " + machine + " has been approved! Please restart your Jasvi application to activate."
                        : "We have received your registration for Terminal ID: " + machine + " and our team is currently processing it.") +
                "\n\nBest Regards,\nJasvi ERP Support Team";

        try {
            String mailto = "mailto:" + URLEncoder.encode(email, StandardCharsets.UTF_8) +
                    "?subject=" + URLEncoder.encode(subject, StandardCharsets.UTF_8) +
                    "&body=" + URLEncoder.encode(body, StandardCharsets.UTF_8);
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(URI.create(mailto));
            }
        } catch (Exception ex) {
            AppDialogService.error(tableLeads, "Email Error", "Could not open default mail client", ex.getMessage());
        }
    }

    private void sendWhatsAppLead(Map<String, Object> lead) {
        String phone = String.valueOf(lead.getOrDefault("phone", "")).replaceAll("[^0-9]", "");
        String company = String.valueOf(lead.getOrDefault("company_name", "Client"));
        String machine = String.valueOf(lead.getOrDefault("machine_id", ""));
        String status = String.valueOf(lead.getOrDefault("status", "PENDING"));

        String text;
        if ("APPROVED".equalsIgnoreCase(status)) {
            text = "Dear " + company + ",\n\nYour Jasvi ERP activation request for Terminal ID: " +
                    machine + " has been APPROVED!\nPlease restart your Jasvi ERP or click 'Check Status' to auto-activate.\n\nThank you for choosing Jasvi ERP!";
        } else {
            text = "Dear " + company + ",\n\nWe have received your Jasvi ERP activation request for Terminal ID: " +
                    machine + ".\nOur team is reviewing your registration.\n\nThank you for choosing Jasvi ERP!";
        }

        try {
            String url = "https://wa.me/" + (phone.isBlank() ? "" : (phone.startsWith("91") ? phone : "91" + phone)) +
                    "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8);
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception ex) {
            AppDialogService.error(tableLeads, "WhatsApp Error", "Could not open browser", ex.getMessage());
        }
    }

    // ==========================================
    // TAB 3: SUBSCRIPTION PLANS & COMMERCIAL SETTINGS
    // ==========================================

    private void setupPlanTableColumns() {
        if (tablePlans == null) return;
        DynamicTableLayoutManager.install(tablePlans);
        tablePlans.setItems(plansList);

        colPlanCode.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("tier_code", "-"))));
        colPlanName.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("plan_name", "-"))));

        colPlanFee.setCellValueFactory(cell -> {
            Object fee = cell.getValue().get("annual_fee");
            if (fee instanceof Number n) {
                return new SimpleStringProperty("₹" + CURRENCY_FMT.format(n.doubleValue()));
            }
            return new SimpleStringProperty("₹0.00");
        });

        colPlanUsers.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("max_users", "5")) + " Users"));
        colPlanDays.setCellValueFactory(cell -> new SimpleStringProperty(String.valueOf(cell.getValue().getOrDefault("validity_days", "365")) + " Days"));
        colPlanFeatures.setCellValueFactory(cell -> {
            String raw = String.valueOf(cell.getValue().getOrDefault("features", ""));
            var allMods = org.example.shared.PermissionCatalog.subscriptionModules();
            java.util.Set<String> expanded = org.example.shared.PermissionCatalog.expandFeatureTokens(List.of(raw));
            long activeCount = allMods.stream().filter(m -> expanded.contains(m.key())).count();
            return new SimpleStringProperty(activeCount + " / " + allMods.size() + " Modules Active");
        });
        colPlanFeatures.setCellFactory(col -> new TableCell<>() {
            private final Hyperlink link = new Hyperlink();
            {
                link.setGraphic(IconFactory.compactIcon("permission", 12));
                link.getStyleClass().addAll("feature-hyperlink", "metric-hyperlink");
                link.setCursor(javafx.scene.Cursor.HAND);
                link.setOnAction(e -> {
                    if (getTableRow() != null && getTableRow().getItem() != null) {
                        showPlanEditDialog(getTableRow().getItem(), true);
                    }
                });
            }
            @Override
            protected void updateItem(String val, boolean empty) {
                super.updateItem(val, empty);
                if (empty || val == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    link.setText(val);
                    setGraphic(link);
                    setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                    setAlignment(Pos.CENTER_LEFT);
                }
            }
        });

        colPlanStatus.setCellValueFactory(cell -> {
            Object act = cell.getValue().get("is_active");
            boolean isActive = act == null || Boolean.TRUE.equals(act) || "1".equals(String.valueOf(act));
            return new SimpleStringProperty(isActive ? "Active" : "Inactive");
        });
        colPlanStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label badge = new Label("● " + status);
                badge.getStyleClass().addAll("status-badge", "Active".equalsIgnoreCase(status) ? "status-positive" : "status-negative");
                setGraphic(badge);
                setAlignment(Pos.CENTER);
            }
        });

        colPlanActions.setCellFactory(col -> new TableCell<>() {
            private final MenuButton actionsBtn = new MenuButton("Actions");
            private final MenuItem miView = new MenuItem("View Plan & Modules");
            private final MenuItem miEdit = new MenuItem("Edit Plan & Modules");
            private final MenuItem miDuplicate = new MenuItem("Duplicate / Clone Plan");
            private final MenuItem miAdd = new MenuItem("Add New Plan");
            private final MenuItem miToggleStatus = new MenuItem("Activate / Deactivate Plan");
            private final MenuItem miDelete = new MenuItem("Delete Plan");

            {
                actionsBtn.getStyleClass().addAll("table-action-menu", "approved-row-action");
                actionsBtn.setGraphic(IconFactory.compactIcon("actions", 14));
                actionsBtn.setContentDisplay(ContentDisplay.LEFT);
                actionsBtn.setGraphicTextGap(6);

                miView.setGraphic(IconFactory.compactIcon("view", 13));
                miView.setOnAction(e -> {
                    Map<String, Object> plan = getTableView().getItems().get(getIndex());
                    if (plan != null) showPlanEditDialog(plan, true);
                });

                miEdit.setGraphic(IconFactory.compactIcon("edit", 13));
                miEdit.setOnAction(e -> {
                    Map<String, Object> plan = getTableView().getItems().get(getIndex());
                    if (plan != null) handleEditPlan(plan);
                });

                miDuplicate.setGraphic(IconFactory.compactIcon("copy", 13));
                miDuplicate.setOnAction(e -> {
                    Map<String, Object> plan = getTableView().getItems().get(getIndex());
                    if (plan != null) handleDuplicatePlan(plan);
                });

                miAdd.setGraphic(IconFactory.compactIcon("add", 13));
                miAdd.setOnAction(e -> handleAddPlan());

                miToggleStatus.setGraphic(IconFactory.compactIcon("refresh", 13));
                miToggleStatus.setOnAction(e -> {
                    Map<String, Object> plan = getTableView().getItems().get(getIndex());
                    if (plan != null) handleTogglePlanActive(plan);
                });

                miDelete.setGraphic(IconFactory.compactIcon("delete", 13));
                miDelete.setOnAction(e -> {
                    Map<String, Object> plan = getTableView().getItems().get(getIndex());
                    if (plan != null) handleDeletePlan(plan);
                });

                actionsBtn.getItems().addAll(
                        miView,
                        miEdit,
                        miDuplicate,
                        miAdd,
                        new SeparatorMenuItem(),
                        miToggleStatus,
                        miDelete
                );
            }
            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : actionsBtn);
                setAlignment(Pos.CENTER);
            }
        });

        tablePlans.setRowFactory(tv -> {
            TableRow<Map<String, Object>> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (row.isEmpty() || e.getButton() != javafx.scene.input.MouseButton.PRIMARY || e.getClickCount() != 2
                        || org.example.util.RegisterUiSupport.isInteractiveTableTarget(e.getPickResult().getIntersectedNode(), row)) return;
                Map<String, Object> plan = row.getItem();
                tablePlans.getSelectionModel().select(plan);
                openPlanInspectionDialog(plan);
                e.consume();
            });
            return row;
        });
    }

    @FXML
    private void handleAddPlan() {
        showPlanEditDialog(null, false);
    }

    private void handleEditPlan(Map<String, Object> plan) {
        showPlanEditDialog(plan, false);
    }

    private void handleDuplicatePlan(Map<String, Object> sourcePlan) {
        if (sourcePlan == null) return;
        Map<String, Object> copy = new java.util.LinkedHashMap<>(sourcePlan);
        copy.remove("id");
        copy.put("tier_code", String.valueOf(sourcePlan.getOrDefault("tier_code", "CUSTOM")) + "_PLUS");
        copy.put("plan_name", String.valueOf(sourcePlan.getOrDefault("plan_name", "Custom Plan")) + " (Copy)");
        showPlanEditDialog(copy, false);
    }

    private void handleTogglePlanActive(Map<String, Object> plan) {
        if (plan == null) return;
        Object act = plan.get("is_active");
        boolean currentlyActive = act == null || Boolean.TRUE.equals(act) || "1".equals(String.valueOf(act));
        boolean nextActive = !currentlyActive;
        Map<String, Object> req = new java.util.HashMap<>();
        if (plan.get("id") != null) req.put("id", plan.get("id"));
        req.put("tierCode", String.valueOf(plan.getOrDefault("tier_code", "")).trim().toUpperCase(Locale.ROOT));
        req.put("planName", String.valueOf(plan.getOrDefault("plan_name", "")).trim());
        req.put("annualFee", plan.getOrDefault("annual_fee", new BigDecimal("3500.00")));
        req.put("maxUsers", plan.getOrDefault("max_users", 5));
        req.put("validityDays", plan.getOrDefault("validity_days", 365));
        req.put("features", String.valueOf(plan.getOrDefault("features", "")));
        req.put("isActive", nextActive);

        UiTaskExecutor.submitActionWithOverlay(
                tablePlans,
                (nextActive ? "Activating " : "Deactivating ") + req.get("tierCode") + " Plan...",
                "toggle-plan-status",
                () -> api.savePlan(req),
                res -> {
                    org.example.service.PermissionService.refresh();
                    AppDialogService.success(tablePlans, "Plan Status Updated",
                            "Plan '" + req.get("tierCode") + "' is now " + (nextActive ? "Active" : "Inactive") + ".");
                    loadDataAsync();
                },
                err -> AppDialogService.error(tablePlans, "Status Error", "Could not update plan status", err.getMessage())
        );
    }

    private void handleDeletePlan(Map<String, Object> plan) {
        if (plan == null || plan.get("id") == null) return;
        Long id = ((Number) plan.get("id")).longValue();
        String tierCode = String.valueOf(plan.getOrDefault("tier_code", "PLAN"));
        String planName = String.valueOf(plan.getOrDefault("plan_name", tierCode));
        boolean confirmed = AppDialogService.destructive(
                tablePlans,
                "Delete Subscription Plan",
                "Delete plan '" + planName + "' (" + tierCode + ")?",
                "This removes the subscription tier from the commercial catalog. Active client licenses cannot be deleted.",
                "Delete Plan"
        );
        if (!confirmed) return;

        UiTaskExecutor.submitActionWithOverlay(
                tablePlans,
                "Deleting Subscription Plan " + tierCode + "...",
                "delete-plan-" + id,
                () -> api.deletePlan(id),
                res -> {
                    org.example.service.PermissionService.refresh();
                    AppDialogService.success(tablePlans, "Plan Deleted", "Deleted subscription plan '" + planName + "' (" + tierCode + ").");
                    loadDataAsync();
                },
                err -> AppDialogService.error(tablePlans, "Delete Blocked", "Could not delete subscription plan", err.getMessage())
        );
    }

    private void showPlanEditDialog(Map<String, Object> plan) {
        showPlanEditDialog(plan, false);
    }

    private void showPlanEditDialog(Map<String, Object> plan, boolean readOnly) {
        boolean isEdit = plan != null && plan.get("id") != null;
        boolean hasSeed = plan != null;
        Dialog<Map<String, Object>> dialog = new OwnedDialog<>(tablePlans);
        dialog.setTitle(readOnly
                ? "View Subscription Plan & Modules (Super Admin)"
                : (isEdit ? "Edit Subscription Plan (Super Admin)" : "Create New Subscription Plan (Super Admin)"));
        dialog.setHeaderText(readOnly
                ? "Inspect commercial pricing, user quota, and included ERP modules for " + plan.getOrDefault("plan_name", "")
                : (isEdit
                        ? "Configure commercial pricing, user quota, and turn ERP modules ON or OFF for " + plan.get("plan_name")
                        : "Create a dynamic subscription tier and turn ERP modules ON or OFF"));

        ButtonType btnSave = new ButtonType("Save Plan", ButtonBar.ButtonData.OK_DONE);
        if (readOnly) {
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        } else {
            dialog.getDialogPane().getButtonTypes().addAll(btnSave, ButtonType.CANCEL);
        }

        VBox rootBox = new VBox(10);
        rootBox.setPadding(new Insets(4, 6, 4, 6));

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        grid.setMinHeight(Region.USE_PREF_SIZE);
        applyBalancedSixColumnFormGrid(grid);

        TextField txtCode = new TextField(hasSeed ? String.valueOf(plan.getOrDefault("tier_code", "")) : "");
        txtCode.setPromptText("e.g. GOLD, PLATINUM, DIAMOND");
        txtCode.setPrefWidth(220);
        TextField txtName = new TextField(hasSeed ? String.valueOf(plan.getOrDefault("plan_name", "")) : "");
        txtName.setPromptText("e.g. Gold Standard");
        txtName.setPrefWidth(220);
        TextField txtFee = new TextField(hasSeed && plan.get("annual_fee") != null ? String.valueOf(plan.get("annual_fee")) : "3500.00");
        TextField txtUsers = new TextField(hasSeed && plan.get("max_users") != null ? String.valueOf(plan.get("max_users")) : "5");
        TextField txtDays = new TextField(hasSeed && plan.get("validity_days") != null ? String.valueOf(plan.get("validity_days")) : "365");

        Object actObj = hasSeed ? plan.get("is_active") : Boolean.TRUE;
        boolean initialActive = actObj == null || Boolean.TRUE.equals(actObj) || "1".equals(String.valueOf(actObj));
        CheckBox chkActivePlan = new CheckBox("Active Plan");
        chkActivePlan.getStyleClass().add("ios-toggle-switch");
        chkActivePlan.setSelected(initialActive);
        chkActivePlan.setMinWidth(Region.USE_PREF_SIZE);

        Label lblCode = new Label("Tier Code *:");
        lblCode.setMinWidth(Region.USE_PREF_SIZE);
        Label lblName = new Label("Plan Name *:");
        lblName.setMinWidth(Region.USE_PREF_SIZE);
        Label lblStatus = new Label("Plan Status:");
        lblStatus.setMinWidth(Region.USE_PREF_SIZE);
        Label lblFee = new Label("Annual Price (₹) *:");
        lblFee.setMinWidth(Region.USE_PREF_SIZE);
        Label lblUsers = new Label("Max Concurrent Users *:");
        lblUsers.setMinWidth(Region.USE_PREF_SIZE);
        Label lblDays = new Label("Validity (Days) *:");
        lblDays.setMinWidth(Region.USE_PREF_SIZE);

        grid.add(lblCode, 0, 0);
        grid.add(txtCode, 1, 0);
        grid.add(lblName, 2, 0);
        grid.add(txtName, 3, 0);
        grid.add(lblStatus, 4, 0);
        grid.add(chkActivePlan, 5, 0);

        grid.add(lblFee, 0, 1);
        grid.add(txtFee, 1, 1);
        grid.add(lblUsers, 2, 1);
        grid.add(txtUsers, 3, 1);
        grid.add(lblDays, 4, 1);
        grid.add(txtDays, 5, 1);

        GridPane.setHgrow(txtCode, Priority.ALWAYS);
        GridPane.setHgrow(txtName, Priority.ALWAYS);
        GridPane.setHgrow(txtFee, Priority.ALWAYS);
        GridPane.setHgrow(txtUsers, Priority.ALWAYS);
        GridPane.setHgrow(txtDays, Priority.ALWAYS);

        java.util.Map<String, CheckBox> moduleToggles = new java.util.LinkedHashMap<>();
        List<String> initialModules = hasSeed
                ? resolvePlanFeatures(String.valueOf(plan.getOrDefault("tier_code", "GOLD")), plan)
                : org.example.service.PermissionService.defaultAllFeatures();

        VBox moduleSection = buildIosModuleTogglePanel(moduleToggles, initialModules);
        if (readOnly) {
            txtCode.setEditable(false);
            txtName.setEditable(false);
            txtFee.setEditable(false);
            txtUsers.setEditable(false);
            txtDays.setEditable(false);
            chkActivePlan.setDisable(true);
            moduleSection.setDisable(true);
        }
        VBox.setVgrow(moduleSection, Priority.ALWAYS);
        rootBox.getChildren().addAll(grid, new Separator(), moduleSection);

        dialog.getDialogPane().setContent(rootBox);
        PopupTableWorkspace.applyWideWorkspace90(dialog, tablePlans);
        dialog.setResultConverter(b -> {
            if (b == btnSave) {
                java.util.Map<String, Object> req = new java.util.HashMap<>();
                if (isEdit && plan.get("id") != null) req.put("id", plan.get("id"));
                req.put("tierCode", txtCode.getText().trim().toUpperCase(Locale.ROOT));
                req.put("planName", txtName.getText().trim());
                try { req.put("annualFee", new BigDecimal(txtFee.getText().trim())); } catch (Exception e) { req.put("annualFee", BigDecimal.ZERO); }
                try { req.put("maxUsers", Integer.parseInt(txtUsers.getText().trim())); } catch (Exception e) { req.put("maxUsers", 5); }
                try { req.put("validityDays", Integer.parseInt(txtDays.getText().trim())); } catch (Exception e) { req.put("validityDays", 365); }
                List<String> selected = new java.util.ArrayList<>();
                moduleToggles.forEach((key, toggle) -> {
                    if (toggle.isSelected()) selected.add(key);
                });
                req.put("features", String.join(",", selected));
                req.put("isActive", chkActivePlan.isSelected());
                return req;
            }
            return null;
        });

        dialog.showAndWait().ifPresent(req -> {
            if (String.valueOf(req.getOrDefault("tierCode", "")).isBlank()) {
                AppDialogService.warning(tablePlans, "Validation", "Tier Code is required (e.g. GOLD, PLATINUM, CUSTOM).");
                return;
            }
            UiTaskExecutor.submitActionWithOverlay(
                    tablePlans,
                    "Saving Commercial Subscription Plan...",
                    "save-plan",
                    () -> api.savePlan(req),
                    res -> {
                        org.example.service.PermissionService.refresh();
                        AppDialogService.success(tablePlans, "Plan Saved", "Subscription plan and module access updated!");
                        loadDataAsync();
                    },
                    err -> AppDialogService.error(tablePlans, "Save Error", "Could not save plan", err.getMessage())
            );
        });
    }

    @FXML
    private void handleOpenPlanPaidDetails() {
        Dialog<Map<String, Object>> dialog = new OwnedDialog<>(tablePlans);
        dialog.setTitle("Commercial & Platform Security Settings");
        dialog.setHeaderText("Configure SuperAdmin security alerts, UPI payments, and client messaging templates");
        dialog.setResizable(true);

        DialogPane pane = dialog.getDialogPane();
        pane.setMinWidth(920);
        pane.setPrefWidth(960);
        pane.setMinHeight(720);
        pane.setPrefHeight(760);

        ButtonType btnSave = new ButtonType("Save Commercial & Security Settings", ButtonBar.ButtonData.OK_DONE);
        pane.getButtonTypes().addAll(btnSave, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(12);
        grid.setPadding(new Insets(18, 24, 18, 24));

        ColumnConstraints colLabel = new ColumnConstraints();
        colLabel.setMinWidth(300);
        colLabel.setPrefWidth(320);

        ColumnConstraints colInput = new ColumnConstraints();
        colInput.setHgrow(Priority.ALWAYS);
        colInput.setMinWidth(520);
        colInput.setFillWidth(true);

        grid.getColumnConstraints().addAll(colLabel, colInput);

        Map<String, Object> comm = currentCommercialSettings != null ? currentCommercialSettings : Map.of();

        // 1. Platform Server & Security Endpoint Configuration
        TextField serverUrlField = new TextField(String.valueOf(comm.getOrDefault("serverPublicUrl", "https://erp.jasviindustries.in")));
        serverUrlField.setPromptText("e.g. http://localhost:8080 (Local), https://api-uat.jasviindustries.in (UAT), or https://erp.jasviindustries.in (PROD)");
        serverUrlField.getStyleClass().add("approved-input");
        String tipServerUrl = "Public HTTPS server base URL used to construct instant 1-click kick/block links in security alerts.";
        serverUrlField.setTooltip(new Tooltip(tipServerUrl));

        boolean signingConfigured = Boolean.TRUE.equals(comm.get("signingKeyConfigured"));
        String signingSource = String.valueOf(comm.getOrDefault("signingKeySource", "NONE"));
        boolean signingEditable = !comm.containsKey("signingKeyEditable") || Boolean.TRUE.equals(comm.get("signingKeyEditable"));
        String signingHint = String.valueOf(comm.getOrDefault("signingKeyStorageHint", ""));

        Label signingStatusBadge = new Label(signingConfigured
                ? "Configured (" + signingSource + ")"
                : "Not Configured — License Issuance Blocked");
        signingStatusBadge.getStyleClass().addAll(
                "status-badge",
                signingConfigured ? "status-positive" : "status-warning",
                signingConfigured ? "badge-active" : "badge-warning"
        );
        Label signingHintLabel = new Label(signingHint);
        signingHintLabel.setWrapText(true);
        signingHintLabel.getStyleClass().add("settings-help-text");
        VBox signingStatusBox = new VBox(4, signingStatusBadge, signingHintLabel);

        PasswordField signingKeyField = new PasswordField();
        signingKeyField.getStyleClass().add("approved-input");
        signingKeyField.setPromptText(signingEditable
                ? (signingConfigured
                        ? "Leave blank to keep existing key, or paste new PKCS#8 Ed25519 Base64 private key"
                        : "Paste Master Ed25519 PKCS#8 Base64 private key (verified & stored locally)")
                : "Managed by server environment variable JASVI_LICENSE_PRIVATE_KEY");
        signingKeyField.setDisable(!signingEditable);
        String tipSigningKey = "Write-only Ed25519 PKCS#8 private key verified against this build's Master Public Key and stored strictly in this host's restricted Config file (never returned over HTTP or committed to source).";
        signingKeyField.setTooltip(new Tooltip(tipSigningKey));

        Button btnImportSigningKey = new Button("Import Key File...");
        btnImportSigningKey.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnImportSigningKey.setMinWidth(Region.USE_PREF_SIZE);
        UiActionIcons.apply(btnImportSigningKey, "folder", "Import Master Signing Key File");
        btnImportSigningKey.setDisable(!signingEditable);
        btnImportSigningKey.setOnAction(ev -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Select Master Ed25519 Signing Key File");
            chooser.getExtensionFilters().addAll(
                    new FileChooser.ExtensionFilter("Master Signing Key (*.key, *.txt)", "*.key", "*.txt"),
                    new FileChooser.ExtensionFilter("All Files", "*.*")
            );
            File chosen = chooser.showOpenDialog(pane.getScene() != null ? pane.getScene().getWindow() : null);
            if (chosen != null) {
                try {
                    signingKeyField.setText(Files.readString(chosen.toPath(), StandardCharsets.UTF_8).replaceAll("\\s+", ""));
                } catch (Exception ex) {
                    AppDialogService.error(tablePlans, "Read Error", "Could not read key file", ex.getMessage());
                }
            }
        });

        java.nio.file.Path localSigningKeyPath = !org.example.config.ConfigManager.isSharedClient()
                && org.example.config.WorkspaceManager.isConfigured()
                ? org.example.config.WorkspaceManager.getConfigurationFolder().resolve("master-license-signing.key")
                : null;
        boolean canBackupLocalKey = localSigningKeyPath != null && Files.isRegularFile(localSigningKeyPath);
        Button btnBackupSigningKey = new Button("Backup Local Key...");
        btnBackupSigningKey.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnBackupSigningKey.setMinWidth(Region.USE_PREF_SIZE);
        UiActionIcons.apply(btnBackupSigningKey, "download", "Save Backup Copy of Local Signing Key");
        btnBackupSigningKey.setManaged(canBackupLocalKey);
        btnBackupSigningKey.setVisible(canBackupLocalKey);
        btnBackupSigningKey.setOnAction(ev -> {
            if (localSigningKeyPath == null || !Files.isRegularFile(localSigningKeyPath)) {
                AppDialogService.warning(tablePlans, "Unavailable", "Local signing key file was not found on this workstation.");
                return;
            }
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Save Encrypted Drive Backup Copy of Master Signing Key");
            chooser.setInitialFileName("master-license-signing-backup.key");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Signing Key File (*.key)", "*.key"));
            File target = chooser.showSaveDialog(pane.getScene() != null ? pane.getScene().getWindow() : null);
            if (target != null) {
                try {
                    Files.copy(localSigningKeyPath, target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    AppDialogService.success(tablePlans, "Backup Saved", "Saved local signing key backup to " + target.getAbsolutePath());
                } catch (Exception ex) {
                    AppDialogService.error(tablePlans, "Backup Failed", "Could not write signing key backup", ex.getMessage());
                }
            }
        });

        HBox signingInputRow = new HBox(8, signingKeyField, btnImportSigningKey, btnBackupSigningKey);
        HBox.setHgrow(signingKeyField, Priority.ALWAYS);

        // 2. Commercial UPI Payments & Billing
        TextField phoneField = new TextField(String.valueOf(comm.getOrDefault("supportPhone", "9537544008")));
        phoneField.setPromptText("e.g. 9537544008");
        phoneField.getStyleClass().add("approved-input");
        String tipPhone = "Public WhatsApp customer support hotline displayed on client lock screens, renewal prompts, and invoices.";
        phoneField.setTooltip(new Tooltip(tipPhone));

        TextField vpaField = new TextField(String.valueOf(comm.getOrDefault("upiVpa", "jasviindustries@icici")));
        vpaField.setPromptText("e.g. jasviindustries@icici");
        vpaField.getStyleClass().add("approved-input");
        String tipVpa = "Unified Payments Interface (UPI) VPA ID for dynamic client payment QR codes on invoices and renewal modals.";
        vpaField.setTooltip(new Tooltip(tipVpa));

        TextField payeeField = new TextField(String.valueOf(comm.getOrDefault("payeeName", "Jasvi Industries")));
        payeeField.setPromptText("e.g. Jasvi Industries");
        payeeField.getStyleClass().add("approved-input");
        String tipPayee = "Official registered business name encoded into UPI dynamic payment intent strings and printed on invoices.";
        payeeField.setTooltip(new Tooltip(tipPayee));

        TextField gstField = new TextField(String.valueOf(comm.getOrDefault("gstRate", "18.00")));
        gstField.setPromptText("e.g. 18.00");
        gstField.getStyleClass().add("approved-input");
        String tipGst = "Default Goods and Services Tax (GST) rate applied to commercial subscription plans and invoices.";
        gstField.setTooltip(new Tooltip(tipGst));

        // 3. Automated Messaging Templates
        TextArea leadTplArea = new TextArea(String.valueOf(comm.getOrDefault("whatsappTemplateLead", "")));
        leadTplArea.setPromptText("Template for new inbound client lead notification...");
        leadTplArea.setPrefRowCount(3);
        leadTplArea.setMinHeight(84);
        leadTplArea.setWrapText(true);
        leadTplArea.getStyleClass().add("approved-input");
        String tipLeadTpl = "Automated template sent to prospective client inquiries. Placeholders: {CompanyName}, {ContactPerson}, {Phone}, {MachineId}.";
        leadTplArea.setTooltip(new Tooltip(tipLeadTpl));

        TextArea issuedTplArea = new TextArea(String.valueOf(comm.getOrDefault("whatsappTemplateIssued", "")));
        issuedTplArea.setPromptText("Template for license issuance message sent to client...");
        issuedTplArea.setPrefRowCount(3);
        issuedTplArea.setMinHeight(84);
        issuedTplArea.setWrapText(true);
        issuedTplArea.getStyleClass().add("approved-input");
        String tipIssuedTpl = "Automated template sent when license is approved/renewed. Placeholders: {CompanyName}, {Tier}, {MachineId}, {ValidUntil}.";
        issuedTplArea.setTooltip(new Tooltip(tipIssuedTpl));

        int row = 0;

        // Header Section 1: Platform Security & Server Endpoint
        Label sec1 = new Label("🛡️ Platform Security & Server Endpoint");
        sec1.getStyleClass().addAll("section-title", "erp-popup-metric-accent");
        grid.add(sec1, 0, row++, 2, 1);

        grid.add(createFieldLabelWithInfo("Platform Public URL (Kick/Block Link Base) *:", tipServerUrl), 0, row);
        grid.add(serverUrlField, 1, row++);

        grid.add(createFieldLabelWithInfo("Master Signing Key Status:", tipSigningKey), 0, row);
        grid.add(signingStatusBox, 1, row++);

        grid.add(createFieldLabelWithInfo("Configure Master Signing Key (Write-Only):", tipSigningKey), 0, row);
        grid.add(signingInputRow, 1, row++);

        // Header Section 2: Commercial UPI Payments & Billing
        Label sec2 = new Label("💳 Commercial UPI Payments & Billing Details");
        sec2.getStyleClass().addAll("section-title", "erp-popup-metric-accent");
        grid.add(sec2, 0, row++, 2, 1);

        grid.add(createFieldLabelWithInfo("Client Support WhatsApp Hotline *:", tipPhone), 0, row);
        grid.add(phoneField, 1, row++);

        grid.add(createFieldLabelWithInfo("Merchant UPI VPA (Payment QR Code) *:", tipVpa), 0, row);
        grid.add(vpaField, 1, row++);

        grid.add(createFieldLabelWithInfo("Payee Commercial Business Name:", tipPayee), 0, row);
        grid.add(payeeField, 1, row++);

        grid.add(createFieldLabelWithInfo("GST Taxation Rate (%):", tipGst), 0, row);
        grid.add(gstField, 1, row++);

        // Header Section 3: Automated WhatsApp Messaging Templates
        Label sec3 = new Label("💬 Automated WhatsApp Messaging Templates");
        sec3.getStyleClass().addAll("section-title", "erp-popup-metric-accent");
        grid.add(sec3, 0, row++, 2, 1);

        grid.add(createFieldLabelWithInfo("Inbound Client Lead Response Template:", tipLeadTpl), 0, row);
        grid.add(leadTplArea, 1, row++);

        grid.add(createFieldLabelWithInfo("Client License Approved & Issued Template:", tipIssuedTpl), 0, row);
        grid.add(issuedTplArea, 1, row++);

        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        pane.setContent(scroll);

        dialog.setResultConverter(clicked -> {
            if (clicked == btnSave) {
                Map<String, Object> reqMap = new java.util.LinkedHashMap<>();
                reqMap.put("serverPublicUrl", serverUrlField.getText() != null ? serverUrlField.getText().trim() : "");
                reqMap.put("supportPhone", phoneField.getText() != null ? phoneField.getText().trim() : "");
                reqMap.put("upiVpa", vpaField.getText() != null ? vpaField.getText().trim() : "");
                reqMap.put("payeeName", payeeField.getText() != null ? payeeField.getText().trim() : "");
                reqMap.put("gstRate", gstField.getText() != null ? gstField.getText().trim() : "18.00");
                reqMap.put("whatsappTemplateLead", leadTplArea.getText() != null ? leadTplArea.getText().trim() : "");
                reqMap.put("whatsappTemplateIssued", issuedTplArea.getText() != null ? issuedTplArea.getText().trim() : "");
                String rawKey = signingKeyField.getText() != null ? signingKeyField.getText().trim() : "";
                if (!rawKey.isBlank()) {
                    reqMap.put("signingPrivateKey", rawKey);
                }
                return reqMap;
            }
            return null;
        });

        dialog.showAndWait().ifPresent(req -> {
            if (String.valueOf(req.get("serverPublicUrl")).isBlank()) {
                AppDialogService.warning(tablePlans, "Validation", "Platform Public Server URL is required.");
                return;
            }
            if (String.valueOf(req.get("supportPhone")).isBlank()) {
                AppDialogService.warning(tablePlans, "Validation", "Primary Support WhatsApp hotline is required.");
                return;
            }
            if (String.valueOf(req.get("upiVpa")).isBlank()) {
                AppDialogService.warning(tablePlans, "Validation", "Merchant UPI VPA is required.");
                return;
            }

            UiTaskExecutor.submitActionWithOverlay(
                    registryTabPane != null ? registryTabPane : tablePlans,
                    "Saving Settings & Updating Cloud Catalog...",
                    "save-comm-settings",
                    () -> api.saveCommercialSettings(req),
                    res -> {
                        Map<String, Object> sanitized = new java.util.LinkedHashMap<>(req);
                        sanitized.remove("signingPrivateKey");
                        if (res != null) {
                            if (res.containsKey("signingKeyConfigured")) sanitized.put("signingKeyConfigured", res.get("signingKeyConfigured"));
                            if (res.containsKey("signingKeySource")) sanitized.put("signingKeySource", res.get("signingKeySource"));
                            if (res.containsKey("signingKeyEditable")) sanitized.put("signingKeyEditable", res.get("signingKeyEditable"));
                            if (res.containsKey("signingKeyStorageHint")) sanitized.put("signingKeyStorageHint", res.get("signingKeyStorageHint"));
                        }
                        currentCommercialSettings = sanitized;
                        populateCommercialSettings(sanitized);
                        AppDialogService.success(tablePlans, "Settings Saved", "Commercial & Platform Security settings updated and synced with cloud catalog!");
                    },
                    err -> AppDialogService.error(tablePlans, "Save Error", "Could not save settings", err.getMessage())
            );
        });
    }

    private HBox createFieldLabelWithInfo(String text, String tooltipText) {
        Label lbl = new Label(text);
        lbl.getStyleClass().add("field-label");
        Node infoIcon = IconFactory.compactIcon("info", 14);
        if (infoIcon != null) {
            Tooltip tip = new Tooltip(tooltipText);
            tip.setWrapText(true);
            tip.setMaxWidth(380);
            Tooltip.install(infoIcon, tip);
        }
        HBox box = new HBox(6, lbl, infoIcon != null ? infoIcon : new Label(""));
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    @FXML
    private void handleSaveCommercialSettings() {
        Map<String, Object> req = Map.of(
                "supportPhone", txtCommPhone.getText() != null ? txtCommPhone.getText().trim() : "",
                "upiVpa", txtCommVpa.getText() != null ? txtCommVpa.getText().trim() : "",
                "payeeName", txtCommPayee.getText() != null ? txtCommPayee.getText().trim() : "",
                "gstRate", txtCommGst.getText() != null ? txtCommGst.getText().trim() : "18.00",
                "whatsappTemplateLead", txtCommLeadTpl.getText() != null ? txtCommLeadTpl.getText().trim() : "",
                "whatsappTemplateIssued", txtCommIssuedTpl.getText() != null ? txtCommIssuedTpl.getText().trim() : ""
        );

        UiTaskExecutor.submitActionWithOverlay(
                registryTabPane,
                "Saving Settings & Updating Cloud Catalog...",
                "save-comm-settings",
                () -> api.saveCommercialSettings(req),
                res -> AppDialogService.success(registryTabPane, "Settings Saved", "Commercial settings updated and synced with cloud catalog!"),
                err -> AppDialogService.error(registryTabPane, "Save Error", "Could not save settings", err.getMessage())
        );
    }

    // ==========================================
    // DATA LOADING & KPIS
    // ==========================================

    private void loadDataAsync() {
        if (UiTaskExecutor.actionInProgress("load-client-registry")) {
            return;
        }
        UiTaskExecutor.submitActionWithOverlay(
                tableClients,
                "Loading Enterprise Client Registry...",
                "load-client-registry",
                () -> {
                    var list = api.getClients(null, null);
                    var stats = api.getStats();
                    var leads = api.getLeads();
                    var plans = api.getPlans();
                    var comm = api.getCommercialSettings();
                    return Map.of("list", list, "stats", stats, "leads", leads, "plans", plans, "comm", comm);
                },
                res -> {
                    @SuppressWarnings("unchecked")
                    var list = (List<Map<String, Object>>) res.get("list");
                    @SuppressWarnings("unchecked")
                    var stats = (Map<String, Object>) res.get("stats");
                    @SuppressWarnings("unchecked")
                    var leads = (List<Map<String, Object>>) res.get("leads");
                    @SuppressWarnings("unchecked")
                    var plans = (List<Map<String, Object>>) res.get("plans");
                    @SuppressWarnings("unchecked")
                    var comm = (Map<String, Object>) res.get("comm");

                    if (list != null) masterList.setAll(list);
                    if (leads != null) leadsMasterList.setAll(leads);
                    if (plans != null) plansList.setAll(plans);

                    updateKpis(stats, leads);
                    populateCommercialSettings(comm);
                },
                err -> AppDialogService.error(tableClients != null ? tableClients : registryTabPane, "Registry Load Error", "Could not load client registry", err.getMessage())
        );
    }

    private void updateKpis(Map<String, Object> stats, List<Map<String, Object>> leads) {
        if (lblKpiTotal != null) lblKpiTotal.setText(String.valueOf(stats.getOrDefault("totalClients", masterList.size())));
        if (lblKpiActive != null) lblKpiActive.setText(String.valueOf(stats.getOrDefault("activeClients", 0)));

        long pendingLeads = leads != null ? leads.stream().filter(l -> "PENDING".equalsIgnoreCase(String.valueOf(l.get("status")))).count() : 0;
        if (lblKpiPendingLeads != null) lblKpiPendingLeads.setText(String.valueOf(pendingLeads));
        if (lblKpiPendingTrend != null) lblKpiPendingTrend.setText(pendingLeads > 0 ? pendingLeads + " Pending" : "Up to date");

        if (tabLeads != null) {
            tabLeads.setText(pendingLeads > 0 ? "Approval Requests (" + pendingLeads + ")" : "Approval Requests");
        }

        if (lblKpiArr != null) {
            Object arr = stats.get("arr");
            if (arr instanceof Number n) {
                lblKpiArr.setText("₹" + CURRENCY_FMT.format(n.doubleValue()));
            } else {
                lblKpiArr.setText("₹0.00");
            }
        }
    }

    private void populateCommercialSettings(Map<String, Object> comm) {
        if (comm == null) return;
        this.currentCommercialSettings = new java.util.HashMap<>(comm);
        if (txtCommPhone != null) txtCommPhone.setText(String.valueOf(comm.getOrDefault("supportPhone", "9537544008")));
        if (txtCommVpa != null) txtCommVpa.setText(String.valueOf(comm.getOrDefault("upiVpa", "jasviindustries@icici")));
        if (txtCommPayee != null) txtCommPayee.setText(String.valueOf(comm.getOrDefault("payeeName", "Jasvi Industries")));
        if (txtCommGst != null) txtCommGst.setText(String.valueOf(comm.getOrDefault("gstRate", "18.00")));
        if (txtCommLeadTpl != null) txtCommLeadTpl.setText(String.valueOf(comm.getOrDefault("whatsappTemplateLead", "")));
        if (txtCommIssuedTpl != null) txtCommIssuedTpl.setText(String.valueOf(comm.getOrDefault("whatsappTemplateIssued", "")));
    }

    // ==========================================
    // ACTION HANDLERS
    // ==========================================

    @FXML
    private void handleRefresh() {
        loadDataAsync();
    }

    @FXML
    private void handleResetFilter() {
        if (txtSearch != null) txtSearch.clear();
        if (cmbFilterStatus != null) cmbFilterStatus.setValue("All Statuses");
    }

    @FXML
    private void handleResetLeadFilter() {
        if (txtLeadSearch != null) txtLeadSearch.clear();
        if (cmbLeadFilterStatus != null) cmbLeadFilterStatus.setValue("All Statuses");
    }

    @FXML
    private void handleRegisterClient() {
        showClientLicenseDialog(null);
    }

    private void showClientLicenseDialog(Map<String, Object> existingClient) {
        boolean isEdit = existingClient != null;
        Dialog<Map<String, Object>> dialog = new OwnedDialog<>(tableClients);
        dialog.setTitle(isEdit ? "Edit Client Plan & Module Access" : "Register New Client Company");
        dialog.setHeaderText(isEdit
                ? "Modify subscription tier and turn ERP modules ON or OFF for " + existingClient.getOrDefault("company_name", "Client")
                : "Issue cryptographically signed license bound to client computer");

        ButtonType btnSave = new ButtonType(isEdit ? "Update & Re-Sign License" : "Issue License", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnSave, ButtonType.CANCEL);

        VBox rootBox = new VBox(10);
        rootBox.setPadding(new Insets(4, 6, 4, 6));

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        grid.setMinHeight(Region.USE_PREF_SIZE);
        applyBalancedSixColumnFormGrid(grid);

        TextField txtComp = new TextField(isEdit ? String.valueOf(existingClient.getOrDefault("company_name", "")) : "");
        txtComp.setPromptText("e.g. Surat Silk Mills Pvt Ltd");

        TextField txtMachine = new TextField(isEdit ? String.valueOf(existingClient.getOrDefault("machine_id", "")) : "");
        txtMachine.setPromptText("e.g. 16-hex Machine ID or click Use Current");

        Button btnUseCurrentMachine = new Button("Use Current Machine ID");
        btnUseCurrentMachine.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnUseCurrentMachine.setMinWidth(Region.USE_PREF_SIZE);
        btnUseCurrentMachine.setOnAction(e -> txtMachine.setText(HardwareFingerprintUtil.getDisplayMachineId()));

        if (isEdit) {
            txtMachine.setEditable(false);
            txtMachine.setFocusTraversable(false);
            txtMachine.getStyleClass().add("locked-input");
            btnUseCurrentMachine.setVisible(false);
            btnUseCurrentMachine.setManaged(false);
        }

        HBox machineRow = new HBox(8, txtMachine, btnUseCurrentMachine);
        HBox.setHgrow(txtMachine, Priority.ALWAYS);

        TextField txtContact = new TextField(isEdit && existingClient.get("contact_person") != null ? String.valueOf(existingClient.get("contact_person")) : "");
        txtContact.setPromptText("e.g. Ramesh Patel");

        TextField txtPhone = new TextField(isEdit && existingClient.get("phone") != null ? String.valueOf(existingClient.get("phone")) : "");
        txtPhone.setPromptText("e.g. 9825012345");

        TextField txtEmail = new TextField(isEdit && existingClient.get("email") != null ? String.valueOf(existingClient.get("email")) : "");
        txtEmail.setPromptText("e.g. accounts@suratsilk.com");

        ComboBox<String> cmbTier = new ComboBox<>(activePlanTierCodes());
        cmbTier.setMaxWidth(Double.MAX_VALUE);
        String currentTier = isEdit && existingClient.get("tier") != null
                ? String.valueOf(existingClient.get("tier")).trim().toUpperCase(Locale.ROOT)
                : (cmbTier.getItems().contains("GOLD") ? "GOLD" : (cmbTier.getItems().isEmpty() ? "GOLD" : cmbTier.getItems().getFirst()));
        if (!cmbTier.getItems().contains(currentTier)) {
            cmbTier.getItems().add(currentTier);
        }
        cmbTier.setValue(currentTier);

        TextField txtUsers = new TextField(isEdit && existingClient.get("max_users") != null ? String.valueOf(existingClient.get("max_users")) : "5");
        TextField txtFee = new TextField(isEdit && existingClient.get("annual_fee") != null ? String.valueOf(existingClient.get("annual_fee")) : "3500.00");
        String initialDaysValue = "365";
        if (isEdit && existingClient.get("valid_until") != null) {
            java.time.Instant existingVu = parseInstantLenient(existingClient.get("valid_until"));
            if (existingVu != null) {
                long remDays = Math.max(0L, java.time.temporal.ChronoUnit.DAYS.between(java.time.Instant.now(), existingVu));
                initialDaysValue = Long.toString(remDays);
            }
        }
        final String originalDaysStr = initialDaysValue;
        TextField txtDays = new TextField(initialDaysValue);

        boolean initialPurchased = !isEdit || !"false".equalsIgnoreCase(String.valueOf(existingClient.getOrDefault("is_purchased", "true")));
        CheckBox chkIsPurchased = new CheckBox(initialPurchased ? "Purchased (Paid)" : "Unpaid / Trial");
        chkIsPurchased.getStyleClass().add("ios-toggle-switch");
        chkIsPurchased.setSelected(initialPurchased);
        chkIsPurchased.selectedProperty().addListener((o, ov, nv) ->
                chkIsPurchased.setText(nv ? "Purchased (Paid)" : "Unpaid / Trial"));

        TextField txtRemoteUrl = new TextField(isEdit && existingClient.get("remote_url") != null ? String.valueOf(existingClient.get("remote_url")) : "");
        txtRemoteUrl.setPromptText("e.g. https://client-a.jasviindustries.in or https://...trycloudflare.com");

        TextField txtCompCode = new TextField(isEdit && existingClient.get("company_code") != null && !"null".equalsIgnoreCase(String.valueOf(existingClient.get("company_code")))
                ? String.valueOf(existingClient.get("company_code")) : "");
        txtCompCode.setPromptText("Auto-generated if blank (e.g. JASV-001)");

        java.util.Map<String, CheckBox> moduleToggles = new java.util.LinkedHashMap<>();
        List<String> initialModules;
        if (isEdit && existingClient.get("features") != null && !String.valueOf(existingClient.get("features")).isBlank()) {
            initialModules = List.copyOf(org.example.shared.PermissionCatalog.expandFeatureTokens(
                    List.of(String.valueOf(existingClient.get("features")))));
        } else {
            initialModules = resolvePlanFeatures(currentTier, findPlanByTierCode(currentTier));
        }

        VBox moduleSection = buildIosModuleTogglePanel(moduleToggles, initialModules);

        java.util.function.Consumer<String> applyTierDefaults = tier -> {
            Map<String, Object> matchedPlan = findPlanByTierCode(tier);
            if (matchedPlan != null) {
                if (matchedPlan.get("max_users") != null) txtUsers.setText(String.valueOf(matchedPlan.get("max_users")));
                if (matchedPlan.get("annual_fee") != null) txtFee.setText(String.valueOf(matchedPlan.get("annual_fee")));
                if (matchedPlan.get("validity_days") != null) txtDays.setText(String.valueOf(matchedPlan.get("validity_days")));
            }
            java.util.Set<String> defaults = new java.util.HashSet<>(resolvePlanFeatures(tier, matchedPlan));
            moduleToggles.forEach((tag, chk) -> chk.setSelected(defaults.contains(tag)));
        };

        if (!isEdit) {
            applyTierDefaults.accept(currentTier);
        }

        cmbTier.valueProperty().addListener((obs, oldV, newV) -> {
            if (newV != null) applyTierDefaults.accept(newV);
        });

        Label lblComp = new Label("Company Name *:");
        lblComp.setMinWidth(Region.USE_PREF_SIZE);
        Label lblMachine = new Label("Machine Hardware ID *:");
        lblMachine.setMinWidth(Region.USE_PREF_SIZE);
        Label lblContact = new Label("Contact Person *:");
        lblContact.setMinWidth(Region.USE_PREF_SIZE);
        Label lblPhone = new Label("Phone / WhatsApp *:");
        lblPhone.setMinWidth(Region.USE_PREF_SIZE);
        Label lblEmail = new Label("Email *:");
        lblEmail.setMinWidth(Region.USE_PREF_SIZE);

        boolean isMasterOrg = isEdit && ("JASVI INDUSTRIES".equalsIgnoreCase(String.valueOf(existingClient.getOrDefault("company_name", "")))
                || HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").equalsIgnoreCase(
                        String.valueOf(existingClient.getOrDefault("machine_id", "")).replace("-", "")));

        HBox boxContact = new HBox(4, lblContact);
        boxContact.setAlignment(Pos.CENTER_LEFT);
        HBox boxPhone = new HBox(4, lblPhone);
        boxPhone.setAlignment(Pos.CENTER_LEFT);
        HBox boxEmail = new HBox(4, lblEmail);
        boxEmail.setAlignment(Pos.CENTER_LEFT);

        if (isMasterOrg) {
            String tipMaster = "👑 Master Organization Contact: Updates here dynamically synchronize the SuperAdmin user profile, security WhatsApp alerts, and emergency email ecosystem-wide.";
            Node infoContact = IconFactory.compactIcon("info", 14);
            if (infoContact != null) {
                Tooltip tip = new Tooltip(tipMaster);
                tip.setWrapText(true);
                tip.setMaxWidth(380);
                Tooltip.install(infoContact, tip);
                boxContact.getChildren().add(infoContact);
            }

            Node infoPhone = IconFactory.compactIcon("info", 14);
            if (infoPhone != null) {
                Tooltip tip = new Tooltip("👑 Master Emergency Phone: Receives instant rogue workstation WhatsApp alerts and 1-click kick/block notifications.");
                tip.setWrapText(true);
                tip.setMaxWidth(380);
                Tooltip.install(infoPhone, tip);
                boxPhone.getChildren().add(infoPhone);
            }

            Node infoEmail = IconFactory.compactIcon("info", 14);
            if (infoEmail != null) {
                Tooltip tip = new Tooltip("👑 Master Emergency Email: Receives critical security reports and password reset OTPs.");
                tip.setWrapText(true);
                tip.setMaxWidth(380);
                Tooltip.install(infoEmail, tip);
                boxEmail.getChildren().add(infoEmail);
            }
        }

        Label lblTier = new Label("Subscription Plan *:");
        lblTier.setMinWidth(Region.USE_PREF_SIZE);
        Label lblUsers = new Label("Max Concurrent Users *:");
        lblUsers.setMinWidth(Region.USE_PREF_SIZE);
        Label lblFee = new Label("Annual Fee (₹) *:");
        lblFee.setMinWidth(Region.USE_PREF_SIZE);
        Label lblDays = new Label("Validity (Days) *:");
        lblDays.setMinWidth(Region.USE_PREF_SIZE);
        Label lblPurchased = new Label("Billing / Payment Status:");
        lblPurchased.setMinWidth(Region.USE_PREF_SIZE);
        Label lblRemote = new Label("Remote Support URL:");
        lblRemote.setMinWidth(Region.USE_PREF_SIZE);
        Label lblCompCode = new Label("Company Code:");
        lblCompCode.setMinWidth(Region.USE_PREF_SIZE);

        grid.add(lblComp, 0, 0);
        grid.add(txtComp, 1, 0);
        grid.add(lblMachine, 2, 0);
        grid.add(machineRow, 3, 0, 3, 1);

        grid.add(boxContact, 0, 1);
        grid.add(txtContact, 1, 1);
        grid.add(boxPhone, 2, 1);
        grid.add(txtPhone, 3, 1);
        grid.add(boxEmail, 4, 1);
        grid.add(txtEmail, 5, 1);

        grid.add(lblTier, 0, 2);
        grid.add(cmbTier, 1, 2);
        grid.add(lblUsers, 2, 2);
        grid.add(txtUsers, 3, 2);
        grid.add(lblFee, 4, 2);
        grid.add(txtFee, 5, 2);

        grid.add(lblDays, 0, 3);
        grid.add(txtDays, 1, 3);
        grid.add(lblPurchased, 2, 3);
        grid.add(chkIsPurchased, 3, 3, 3, 1);

        grid.add(lblCompCode, 0, 4);
        grid.add(txtCompCode, 1, 4);
        grid.add(lblRemote, 2, 4);
        grid.add(txtRemoteUrl, 3, 4, 3, 1);

        GridPane.setHgrow(txtComp, Priority.ALWAYS);
        GridPane.setHgrow(txtCompCode, Priority.ALWAYS);
        GridPane.setHgrow(machineRow, Priority.ALWAYS);
        GridPane.setHgrow(txtContact, Priority.ALWAYS);
        GridPane.setHgrow(txtPhone, Priority.ALWAYS);
        GridPane.setHgrow(txtEmail, Priority.ALWAYS);
        GridPane.setHgrow(cmbTier, Priority.ALWAYS);
        GridPane.setHgrow(txtUsers, Priority.ALWAYS);
        GridPane.setHgrow(txtFee, Priority.ALWAYS);
        GridPane.setHgrow(txtDays, Priority.ALWAYS);
        GridPane.setHgrow(txtRemoteUrl, Priority.ALWAYS);

        VBox.setVgrow(moduleSection, Priority.ALWAYS);
        rootBox.getChildren().addAll(grid, new Separator(), moduleSection);
        dialog.getDialogPane().setContent(rootBox);
        PopupTableWorkspace.applyWideWorkspace90(dialog, tableClients);
        dialog.setResultConverter(btn -> {
            if (btn == btnSave) {
                java.util.Map<String, Object> reqMap = new java.util.HashMap<>();
                if (isEdit && existingClient.get("id") != null) {
                    reqMap.put("id", existingClient.get("id"));
                }
                reqMap.put("companyName", txtComp.getText().trim());
                reqMap.put("machineId", txtMachine.getText().trim().replace("-", ""));
                reqMap.put("contactPerson", txtContact.getText().trim());
                reqMap.put("phone", txtPhone.getText().trim());
                reqMap.put("email", txtEmail.getText().trim());
                reqMap.put("tier", cmbTier.getValue());
                try { reqMap.put("maxUsers", Integer.parseInt(txtUsers.getText().trim())); } catch (Exception e) { reqMap.put("maxUsers", 5); }
                try { reqMap.put("annualFee", new BigDecimal(txtFee.getText().trim())); } catch (Exception e) { reqMap.put("annualFee", BigDecimal.ZERO); }
                try { reqMap.put("days", Integer.parseInt(txtDays.getText().trim())); } catch (Exception e) { reqMap.put("days", 365); }
                if (isEdit && txtDays.getText().trim().equals(originalDaysStr)) {
                    reqMap.put("preserveValidity", true);
                }
                reqMap.put("isPurchased", chkIsPurchased.isSelected());
                String compCodeVal = txtCompCode.getText() == null ? "" : txtCompCode.getText().trim().toUpperCase(Locale.ROOT);
                if (!compCodeVal.isBlank()) {
                    reqMap.put("companyCode", compCodeVal);
                }
                reqMap.put("remoteUrl", txtRemoteUrl.getText().trim());
                reqMap.put("notes", isEdit ? "Updated via SuperAdmin Plan & Access Editor" : "Direct SuperAdmin issuance");

                List<String> selectedFeatures = new java.util.ArrayList<>();
                moduleToggles.forEach((tag, chk) -> {
                    if (chk.isSelected()) selectedFeatures.add(tag);
                });
                reqMap.put("features", selectedFeatures);
                return reqMap;
            }
            return null;
        });

        dialog.showAndWait().ifPresent(req -> {
            if (String.valueOf(req.get("companyName")).isBlank() || String.valueOf(req.get("machineId")).isBlank()
                    || String.valueOf(req.get("contactPerson")).isBlank() || String.valueOf(req.get("phone")).isBlank()
                    || String.valueOf(req.get("email")).isBlank()) {
                AppDialogService.warning(tableClients, "Validation", "Company Name, Machine ID, Contact Person, Phone, and Email are all required fields.");
                return;
            }

            UiTaskExecutor.submitActionWithOverlay(
                    tableClients,
                    isEdit ? "Updating Client Plan & Re-Signing License..." : "Issuing License & Registering Client...",
                    "register-client",
                    () -> api.registerClient(req),
                    client -> {
                        org.example.service.PermissionService.refresh();
                        AppDialogService.success(tableClients, isEdit ? "License Updated" : "License Issued",
                                (isEdit ? "Updated plan and module access for " : "Registered ") + req.get("companyName") + "!");
                        loadDataAsync();
                    },
                    err -> AppDialogService.error(tableClients, "Issuance Failed", "Could not save client license", err.getMessage())
            );
        });
    }

    VBox buildIosModuleTogglePanel(java.util.Map<String, CheckBox> moduleToggles, java.util.Collection<String> initialSelected) {
        var allModules = org.example.shared.PermissionCatalog.subscriptionModules();
        java.util.Set<String> activeInitial = org.example.shared.PermissionCatalog.expandFeatureTokens(initialSelected);

        Label lblSummary = new Label();
        lblSummary.getStyleClass().add("section-title");

        Label lblAll = new Label("Turn All Modules ON / OFF:");
        CheckBox masterToggle = new CheckBox();
        masterToggle.getStyleClass().add("ios-toggle-switch");

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        Button btnSalesOnly = new Button("Sales Only");
        btnSalesOnly.getStyleClass().add("secondary-btn");
        btnSalesOnly.setMinWidth(Region.USE_PREF_SIZE);
        Button btnPurchaseOnly = new Button("Purchase Only");
        btnPurchaseOnly.getStyleClass().add("secondary-btn");
        btnPurchaseOnly.setMinWidth(Region.USE_PREF_SIZE);
        Button btnFinanceOnly = new Button("Finance Only");
        btnFinanceOnly.getStyleClass().add("secondary-btn");
        btnFinanceOnly.setMinWidth(Region.USE_PREF_SIZE);
        HBox presetRow = new HBox(8, btnSalesOnly, btnPurchaseOnly, btnFinanceOnly);
        presetRow.setAlignment(Pos.CENTER_LEFT);
        HBox headerRow = new HBox(10, IconFactory.compactIcon("permission", 16), lblSummary, headerSpacer, lblAll, masterToggle);
        headerRow.setAlignment(Pos.CENTER_LEFT);

        boolean[] syncing = {false};
        Runnable updateCounts = () -> {
            if (syncing[0]) return;
            syncing[0] = true;
            try {
                long onCount = moduleToggles.values().stream().filter(CheckBox::isSelected).count();
                lblSummary.setText("Included ERP Modules & Capabilities (" + onCount + " / " + allModules.size() + " Active)");
                masterToggle.setSelected(onCount == allModules.size() && !allModules.isEmpty());
            } finally {
                syncing[0] = false;
            }
        };

        java.util.function.Consumer<java.util.Set<String>> applyPreset = keys -> {
            syncing[0] = true;
            try {
                moduleToggles.forEach((tag, chk) -> chk.setSelected(keys.contains(tag)));
            } finally {
                syncing[0] = false;
            }
            updateCounts.run();
        };
        btnSalesOnly.setOnAction(e -> applyPreset.accept(java.util.Set.of(
                "SALES", "SALES_CREATE", "SALES_RETURNS", "QUOTATION", "CUSTOMERS", "CREDIT_NOTE", "COMMUNICATION", "REMINDERS", "REPORTS")));
        btnPurchaseOnly.setOnAction(e -> applyPreset.accept(java.util.Set.of(
                "PURCHASE", "PURCHASE_CREATE", "PURCHASE_RETURNS", "SUPPLIERS", "DEBIT_NOTE", "ITEM_MASTER", "INVENTORY", "REPORTS")));
        btnFinanceOnly.setOnAction(e -> applyPreset.accept(java.util.Set.of(
                "BANK_ENTRY", "EXPENSE_ENTRY", "BANK_STATEMENT", "BANK_EXPENSE", "GST_COMPLIANCE", "EWAY_BILL",
                "PURCHASE_RECON", "RECON_SUPPLIER", "GENERAL_LEDGER", "FINANCIAL_STATEMENTS", "AGING_ANALYSIS", "REPORTS")));

        masterToggle.setOnAction(e -> {
            if (syncing[0]) return;
            boolean target = masterToggle.isSelected();
            syncing[0] = true;
            try {
                moduleToggles.values().forEach(chk -> chk.setSelected(target));
            } finally {
                syncing[0] = false;
            }
            updateCounts.run();
        });

        java.util.Map<String, List<org.example.shared.PermissionCatalog.ModuleMeta>> grouped = new java.util.LinkedHashMap<>();
        grouped.put("Sales, Billing & CRM", new java.util.ArrayList<>());
        grouped.put("Purchase, Inventory & Operations", new java.util.ArrayList<>());
        grouped.put("Finance, GST Compliance & Enterprise Add-Ons", new java.util.ArrayList<>());

        for (var meta : allModules) {
            String cat = meta.category() == null ? "" : meta.category().toLowerCase(Locale.ROOT);
            if (cat.contains("sale") || cat.contains("dashboard")) {
                grouped.get("Sales, Billing & CRM").add(meta);
            } else if (cat.contains("purchase") || cat.contains("inventory") || cat.contains("master")) {
                grouped.get("Purchase, Inventory & Operations").add(meta);
            } else {
                grouped.get("Finance, GST Compliance & Enterprise Add-Ons").add(meta);
            }
        }

        VBox categoriesBox = new VBox(6);
        categoriesBox.setPadding(new Insets(2, 0, 2, 0));
        categoriesBox.setMinHeight(Region.USE_PREF_SIZE);

        final int columns = 4;
        for (var entry : grouped.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            Label groupTitle = new Label(entry.getKey());
            groupTitle.getStyleClass().add("module-category-header");
            groupTitle.setMinHeight(Region.USE_PREF_SIZE);

            GridPane groupGrid = new GridPane();
            groupGrid.setHgap(10);
            groupGrid.setVgap(5);
            groupGrid.setMinHeight(Region.USE_PREF_SIZE);

            int idx = 0;
            for (var meta : entry.getValue()) {
                CheckBox toggle = new CheckBox();
                toggle.getStyleClass().add("ios-toggle-switch");
                toggle.setSelected(activeInitial.contains(meta.key()));
                toggle.setMinWidth(Region.USE_PREF_SIZE);
                toggle.selectedProperty().addListener((obs, o, n) -> updateCounts.run());
                moduleToggles.put(meta.key(), toggle);

                Label nameLbl = new Label(meta.label());
                nameLbl.setMinWidth(Region.USE_PREF_SIZE);
                Region sp = new Region();
                HBox.setHgrow(sp, Priority.ALWAYS);

                HBox cellBox = new HBox(6, IconFactory.compactIcon(meta.iconKey(), 13), nameLbl, sp, toggle);
                cellBox.setAlignment(Pos.CENTER_LEFT);
                cellBox.setMinHeight(Region.USE_PREF_SIZE);
                cellBox.getStyleClass().add("module-toggle-pill");
                GridPane.setHgrow(cellBox, Priority.ALWAYS);

                groupGrid.add(cellBox, idx % columns, idx / columns);
                idx++;
            }

            for (int col = 0; col < columns; col++) {
                ColumnConstraints cc = new ColumnConstraints();
                cc.setPercentWidth(100.0 / columns);
                cc.setHgrow(Priority.ALWAYS);
                groupGrid.getColumnConstraints().add(cc);
            }

            categoriesBox.getChildren().addAll(groupTitle, groupGrid);
        }

        updateCounts.run();

        ScrollPane moduleScroll = new ScrollPane(categoriesBox);
        moduleScroll.setFitToWidth(true);
        moduleScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        moduleScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        moduleScroll.getStyleClass().addAll("edge-to-edge", "dse-dialog-scroll");
        moduleScroll.setMinHeight(120);
        moduleScroll.setPrefViewportHeight(380);
        VBox.setVgrow(moduleScroll, Priority.ALWAYS);

        headerRow.setMinHeight(Region.USE_PREF_SIZE);
        presetRow.setMinHeight(Region.USE_PREF_SIZE);
        VBox wrapper = new VBox(8, headerRow, presetRow, moduleScroll);
        wrapper.setMinHeight(160);
        VBox.setVgrow(wrapper, Priority.ALWAYS);
        return wrapper;
    }

    static void applyBalancedSixColumnFormGrid(GridPane grid) {
        grid.getColumnConstraints().clear();
        for (int i = 0; i < 6; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            if (i % 2 == 0) {
                cc.setHgrow(Priority.NEVER);
                cc.setMinWidth(Region.USE_PREF_SIZE);
            } else {
                cc.setHgrow(Priority.ALWAYS);
                cc.setMinWidth(175);
                cc.setPrefWidth(240);
            }
            grid.getColumnConstraints().add(cc);
        }
    }

    private void handleRenewClient(Map<String, Object> item, int days) {
        handleRenewClient(item, days, null, null);
    }

    private void handleRenewClient(Map<String, Object> item, int days, String utrReference, Double amountPaid) {
        Long id = ((Number) item.get("id")).longValue();
        String company = String.valueOf(item.get("company_name"));

        UiTaskExecutor.submitActionWithOverlay(
                tableClients,
                "Renewing Client License & Generating Signature...",
                "renew-client-" + id,
                () -> api.renewClient(id, days, utrReference, amountPaid),
                res -> {
                    AppDialogService.success(tableClients, "License Renewed", "Added " + days + " days to " + company + " (receipt dispatched if email configured).");
                    loadDataAsync();
                },
                err -> AppDialogService.error(tableClients, "Renewal Error", "Could not renew license", err.getMessage())
        );
    }

    private void promptCustomRenewal(Map<String, Object> item) {
        String company = String.valueOf(item.get("company_name"));

        OwnedDialog<ButtonType> d = new OwnedDialog<>(tableClients);
        d.setTitle("Custom Renewal Period");
        d.setHeaderText("Extend License & Record Payment for " + company);
        ButtonType applyType = new ButtonType("Renew License", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().setAll(applyType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPadding(new Insets(16, 20, 16, 20));
        TextField txtDays = new TextField("365");
        TextField txtUtr = new TextField();
        txtUtr.setPromptText("Optional UTR / Bank Reference");
        TextField txtAmount = new TextField();
        txtAmount.setPromptText("Optional INR Amount Paid");
        grid.add(new Label("Extension Days *:"), 0, 0);
        grid.add(txtDays, 1, 0);
        grid.add(new Label("Payment / UTR Ref:"), 0, 1);
        grid.add(txtUtr, 1, 1);
        grid.add(new Label("Amount Paid (INR):"), 0, 2);
        grid.add(txtAmount, 1, 2);
        d.getDialogPane().setContent(grid);

        d.showAndWait().ifPresent(btn -> {
            if (btn != applyType) return;
            try {
                int days = Integer.parseInt(txtDays.getText().trim());
                if (days <= 0) throw new IllegalArgumentException("Days must be > 0");
                String utr = txtUtr.getText() == null ? "" : txtUtr.getText().trim();
                Double amt = null;
                if (txtAmount.getText() != null && !txtAmount.getText().isBlank()) {
                    amt = Double.parseDouble(txtAmount.getText().trim());
                    if (amt < 0) throw new IllegalArgumentException("Amount must be >= 0");
                }
                handleRenewClient(item, days, utr, amt);
            } catch (Exception ex) {
                AppDialogService.error(tableClients, "Invalid Input", "Invalid renewal parameters", ex.getMessage());
            }
        });
    }

    private void copyLicenseToken(Map<String, Object> item) {
        String payload = String.valueOf(item.getOrDefault("license_payload_enc", ""));
        if (!payload.isBlank()) {
            ClipboardContent content = new ClipboardContent();
            content.putString(payload);
            Clipboard.getSystemClipboard().setContent(content);
            AppDialogService.info(tableClients, "Copied", "Cryptographic license token copied to clipboard!");
        } else {
            AppDialogService.warning(tableClients, "Unavailable", "No license token generated for this client.");
        }
    }

    private void exportLicenseFile(Map<String, Object> item) {
        Long id = ((Number) item.get("id")).longValue();
        String company = String.valueOf(item.getOrDefault("company_name", "client")).replaceAll("[^a-zA-Z0-9_-]", "_");

        File target = ExportFeedbackManager.resolveWorkspaceExportFile("Licenses", company, "jlic");
        if (target != null) {
            if (!ExportFeedbackManager.checkFileWriteable(tableClients, target)) return;
            UiTaskExecutor.submitActionWithOverlay(
                    tableClients,
                    "Exporting Dual License Package (.jlic & .json)...",
                    "download-license",
                    () -> api.downloadLicenseFile(id),
                    bytes -> {
                        try {
                            Files.write(target.toPath(), bytes);
                            // Also save companion readable JSON certificate in the same directory
                            File jsonTarget = new File(target.getParentFile(), company + "-license.json");
                            Files.write(jsonTarget.toPath(), bytes);
                            ExportFeedbackManager.notifyExportSuccess(tableClients, target, "Jasvi License Package (.jlic & .json for " + company + ")");
                        } catch (Exception e) {
                            AppDialogService.error(tableClients, "Save Error", "Could not save file", e.getMessage());
                        }
                    },
                    err -> AppDialogService.error(tableClients, "Export Error", "Could not download license file", err.getMessage())
            );
        }
    }

    private void sendEmail(Map<String, Object> item) {
        Long id = item.get("id") instanceof Number n ? n.longValue() : null;
        String email = String.valueOf(item.getOrDefault("email", "")).trim();
        String company = String.valueOf(item.getOrDefault("company_name", "Client"));
        if (id == null) {
            AppDialogService.warning(tableClients, "Missing Client ID", "Cannot dispatch email without valid client ID.", "");
            return;
        }
        if (email.isBlank() || "null".equalsIgnoreCase(email)) {
            AppDialogService.warning(tableClients, "No Email Address", "No registered email found for " + company, "Please edit the client profile or provide an email address.");
            return;
        }

        UiTaskExecutor.submitActionWithOverlay(
                tableClients,
                "Connecting to SMTP & Dispatching Dual License Package...",
                "dispatch-email-" + id,
                () -> api.dispatchEmail(id),
                res -> {
                    boolean emSent = Boolean.TRUE.equals(res.get("emailSent"));
                    String emErr = String.valueOf(res.getOrDefault("emailError", ""));
                    if (emSent) {
                        AppDialogService.success(tableClients, "License Email Dispatched",
                                "Official license files (.jlic & .json) dispatched to " + email);
                    } else {
                        AppDialogService.error(tableClients, "Email Delivery Notice",
                                "Failed to send license email to " + email,
                                (emErr.isBlank() ? "SMTP server unavailable" : emErr));
                    }
                },
                err -> AppDialogService.error(tableClients, "Email Error", "Could not dispatch email", err.getMessage())
        );
    }

    private void sendWhatsApp(Map<String, Object> item) {
        Long id = item.get("id") instanceof Number n ? n.longValue() : null;
        if (id == null) {
            openManualWhatsApp(item);
            return;
        }

        UiTaskExecutor.submitActionWithOverlay(
                tableClients,
                "Connecting to WhatsApp Gateway & Transmitting License...",
                "dispatch-whatsapp-" + id,
                () -> api.dispatchWhatsApp(id),
                res -> {
                    boolean waSent = Boolean.TRUE.equals(res.get("whatsappSent"));
                    String waErr = String.valueOf(res.getOrDefault("whatsappError", ""));

                    if (waSent) {
                        AppDialogService.success(tableClients, "WhatsApp Dispatched",
                                "Official license files (.jlic & .json) and activation message dispatched via WhatsApp to " + item.getOrDefault("company_name", "client"));
                    } else {
                        AppDialogService.warning(tableClients, "WhatsApp Channel Notice",
                                (waErr.isBlank() ? "WAHA channel unavailable" : waErr) + ". Opening WhatsApp Web in browser...");
                        openManualWhatsApp(item);
                    }
                },
                err -> openManualWhatsApp(item)
        );
    }

    private void dispatchAll(Map<String, Object> item) {
        Long id = item.get("id") instanceof Number n ? n.longValue() : null;
        if (id == null) return;
        UiTaskExecutor.submitActionWithOverlay(
                tableClients,
                "Dispatching Multi-Channel License (Email + WhatsApp)...",
                "dispatch-all-" + id,
                () -> api.dispatchChannels(id),
                res -> {
                    boolean waSent = Boolean.TRUE.equals(res.get("whatsappSent"));
                    boolean emSent = Boolean.TRUE.equals(res.get("emailSent"));
                    String summary = (waSent ? "✓ WhatsApp Sent (.jlic & .json)" : "✗ WhatsApp Failed") + " | " +
                            (emSent ? "✓ Email Sent (.jlic & .json attached)" : "✗ Email Failed");
                    if (waSent || emSent) {
                        AppDialogService.success(tableClients, "Multi-Channel Dispatch", summary);
                    } else {
                        AppDialogService.warning(tableClients, "Dispatch Notice", summary, "Neither channel could complete delivery. Please check WAHA and SMTP configurations.");
                    }
                },
                err -> AppDialogService.error(tableClients, "Dispatch Error", "Could not complete multi-channel dispatch", err.getMessage())
        );
    }

    private void openManualWhatsApp(Map<String, Object> item) {
        String phone = String.valueOf(item.getOrDefault("phone", "")).replaceAll("[^0-9]", "");
        String company = String.valueOf(item.getOrDefault("company_name", "Valued Client"));
        String payload = String.valueOf(item.getOrDefault("license_payload_enc", item.getOrDefault("licensePayload", "")));

        String text = "Dear " + company + ",\n\nYour Jasvi ERP License is active.\nMachine ID: " +
                item.getOrDefault("machine_id", item.getOrDefault("machineHash", "")) +
                "\nValid Until: " + item.getOrDefault("valid_until", item.getOrDefault("validUntil", "")) +
                "\n\nLicense Payload:\n" + payload + "\n\nThank you for choosing Jasvi ERP!";

        try {
            String url = "https://wa.me/" + (phone.isBlank() ? "" : (phone.startsWith("91") ? phone : "91" + phone)) +
                    "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8);
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception ex) {
            AppDialogService.error(tableClients, "WhatsApp Error", "Could not open browser", ex.getMessage());
        }
    }

    private void testRemoteUrl(Map<String, Object> item) {
        String url = String.valueOf(item.getOrDefault("remote_url", ""));
        if (url == null || url.isBlank() || "null".equalsIgnoreCase(url)) {
            AppDialogService.warning(tableClients, "No Remote URL",
                    "This client has not registered or connected via Cloudflare Tunnel yet.",
                    "Remote URL will appear automatically when the client starts Remote Access.");
            return;
        }
        try {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception ex) {
            AppDialogService.error(tableClients, "Browser Error", "Could not open URL", ex.getMessage());
        }
    }

    private void handleRevokeClient(Map<String, Object> item) {
        Long id = ((Number) item.get("id")).longValue();
        String company = String.valueOf(item.get("company_name"));

        boolean confirmed = AppDialogService.doubleConfirmation(
                tableClients,
                "REVOKE",
                "Revoke Client License",
                "Revoke enterprise license for " + company + "?",
                "All workstations registered under " + company + " will be immediately deactivated and denied system access."
        );
        if (!confirmed) return;

        UiTaskExecutor.submitActionWithOverlay(
                tableClients,
                "Revoking Client License & Updating Registry...",
                "revoke-client-" + id,
                () -> api.revokeClient(id),
                res -> {
                    AppDialogService.info(tableClients, "Revoked", "Client " + company + " revoked.");
                    loadDataAsync();
                },
                err -> AppDialogService.error(tableClients, "Revoke Error", "Could not revoke client", err.getMessage())
        );
    }

    private ObservableList<String> activePlanTierCodes() {
        List<String> codes = new java.util.ArrayList<>();
        for (Map<String, Object> plan : plansList) {
            if (plan == null) continue;
            Object activeObj = plan.get("is_active");
            boolean active = activeObj == null || "1".equals(String.valueOf(activeObj)) || Boolean.TRUE.equals(activeObj);
            if (!active) continue;
            String code = String.valueOf(plan.getOrDefault("tier_code", "")).trim().toUpperCase(Locale.ROOT);
            if (!code.isEmpty() && !"NULL".equals(code) && !codes.contains(code)) {
                codes.add(code);
            }
        }
        if (codes.isEmpty()) {
            codes.addAll(List.of("SILVER", "GOLD", "PLATINUM"));
        }
        return FXCollections.observableArrayList(codes);
    }

    private Map<String, Object> findPlanByTierCode(String tierCode) {
        if (tierCode == null || tierCode.isBlank()) return null;
        String target = tierCode.trim().toUpperCase(Locale.ROOT);
        for (Map<String, Object> plan : plansList) {
            if (plan == null) continue;
            String code = String.valueOf(plan.getOrDefault("tier_code", "")).trim().toUpperCase(Locale.ROOT);
            if (target.equals(code)) return plan;
        }
        return null;
    }

    private List<String> resolvePlanFeatures(String tier, Map<String, Object> plan) {
        if (plan != null && plan.get("features") != null) {
            String raw = String.valueOf(plan.get("features")).trim();
            if (!raw.isEmpty() && !"null".equalsIgnoreCase(raw)) {
                java.util.Set<String> expanded = org.example.shared.PermissionCatalog.expandFeatureTokens(List.of(raw));
                if (!expanded.isEmpty()) return List.copyOf(expanded);
            }
        }
        return org.example.service.PermissionService.fallbackFeaturesForTier(tier);
    }

    private void handleKickAllClientSessions(Map<String, Object> client) {
        if (client == null) return;
        String rawMachine = String.valueOf(client.getOrDefault("machine_id", ""));
        String company = String.valueOf(client.getOrDefault("company_name", "Client"));
        boolean confirm = AppDialogService.confirm(
                tableClients,
                "Kick Active Sessions",
                "Terminate active sessions for " + company + "?",
                "This will immediately invalidate all active sessions for terminal ID: " + rawMachine + " and force all logged-in users to disconnect."
        );
        if (!confirm) return;
        Thread.ofVirtual().name("kick-client-sessions-worker").start(() -> {
            try {
                api.kickClientUser(rawMachine, "ALL");
                Platform.runLater(() -> {
                    AppDialogService.success(
                            tableClients,
                            "Sessions Terminated",
                            "All active user sessions on workstation '" + company + "' have been terminated successfully."
                    );
                    loadDataAsync();
                });
            } catch (Exception ex) {
                Platform.runLater(() -> AppDialogService.error(
                        tableClients,
                        "Action Failed",
                        "Could Not Kick Sessions",
                        ex.getMessage()
                ));
            }
        });
    }

    @FXML
    private void handleTestRogueAlert() {
        boolean confirm = AppDialogService.confirm(
                tableClients,
                "Test Rogue Security Alert",
                "Dispatch Simulated Rogue Alert?",
                "This will trigger an authentic security alert (Email + WhatsApp) with a live 1-click Kick URL to Super Admin."
        );
        if (!confirm) return;
        Thread.ofVirtual().name("test-rogue-alert-worker").start(() -> {
            try {
                api.triggerTestRogueAlert();
                Platform.runLater(() -> AppDialogService.success(
                        tableClients,
                        "Security Alert Dispatched",
                        "A simulated unauthorized workstation alert with a 1-click Remote Kill link has been sent to Super Admin's Email and WhatsApp."
                ));
            } catch (Exception ex) {
                Platform.runLater(() -> AppDialogService.error(
                        tableClients,
                        "Alert Dispatch Failed",
                        "Could Not Dispatch Test Alert",
                        ex.getMessage()
                ));
            }
        });
    }

    @FXML
    private void handleRunWatchdog() {
        boolean confirm = AppDialogService.confirm(
                tableClients,
                "Run Subscription Lifecycle Watchdog",
                "Scan all registered clients for expiry warnings, seat utilization, and offline alerts?",
                "Dispatches due Email & WhatsApp notices (30/15/7/1 days & expired/grace) with idempotency protection."
        );
        if (!confirm) return;
        UiTaskExecutor.submitActionWithOverlay(
                tableClients,
                "Running Subscription Expiry Watchdog...",
                "run-subscription-watchdog",
                api::runWatchdog,
                res -> {
                    AppDialogService.success(tableClients, "Watchdog Completed",
                            "Subscription watchdog scan finished. Alerts dispatched: " + res.getOrDefault("alertsDispatched", 0));
                    loadDataAsync();
                },
                err -> AppDialogService.error(tableClients, "Watchdog Failed", "Could not run subscription watchdog", err.getMessage())
        );
    }

    private void showUserTelemetryDialog(Map<String, Object> client) {
        if (client == null) return;
        String rawMachine = String.valueOf(client.getOrDefault("machine_id", ""));
        String company = String.valueOf(client.getOrDefault("company_name", "Client"));
        String tier = String.valueOf(client.getOrDefault("tier", "GOLD"));
        boolean isPurchased = !"false".equalsIgnoreCase(String.valueOf(client.getOrDefault("is_purchased", "true")));

        Dialog<Void> dialog = new OwnedDialog<>(tableClients);
        dialog.setTitle("Live Users & Work-Hours Telemetry — " + company);
        dialog.setHeaderText("Real-time active sessions, daily login/logout timestamps, and work hours for " + company);

        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.setResizable(true);

        VBox rootBox = new VBox(12);
        rootBox.setPadding(new Insets(10, 14, 10, 14));
        rootBox.setMinWidth(0);
        rootBox.setMinHeight(460);

        // Telemetry Table
        TableView<Map<String, Object>> tableUsers = new TableView<>();
        tableUsers.setPrefHeight(440);
        tableUsers.setMinHeight(260);
        VBox.setVgrow(tableUsers, Priority.ALWAYS);
        tableUsers.getStyleClass().addAll("approved-table", "clients-directory-table");

        // Row 1: Enterprise Identity & Session Metrics Strip (Responsive Wrapping FlowPane)
        FlowPane heroBar = createWrappingTelemetryStrip(rootBox);
        heroBar.setPadding(new Insets(10, 14, 10, 14));

        Label lblComp = new Label(company);
        lblComp.getStyleClass().addAll("header-title", "metric-label");
        lblComp.setMinWidth(Region.USE_PREF_SIZE);

        Label lblMach = new Label("Terminal ID: " + rawMachine);
        lblMach.getStyleClass().addAll("metric-label", "code-label");
        lblMach.setMinWidth(Region.USE_PREF_SIZE);

        Label lblPlan = new Label("Plan: " + tier + (isPurchased ? " • Purchased" : " • Trial"));
        lblPlan.getStyleClass().addAll("status-badge", isPurchased ? "status-positive" : "status-warning");
        lblPlan.setMinWidth(Region.USE_PREF_SIZE);

        int maxSeatsVal = Math.max(1, parseIntVal(client.get("max_users"), 5));
        int initialActiveSeats = parseIntVal(client.get("active_users_count"), 0);
        Label lblSeats = new Label(initialActiveSeats + " / " + maxSeatsVal + " Workstation Seats Active");
        lblSeats.getStyleClass().addAll("status-badge", initialActiveSeats > 0 ? "status-positive" : "status-neutral");
        lblSeats.setMinWidth(Region.USE_PREF_SIZE);

        String rawRemoteUrl = String.valueOf(client.getOrDefault("remote_url", ""));
        boolean hasRemoteTunnel = rawRemoteUrl != null && !rawRemoteUrl.isBlank() && !"null".equalsIgnoreCase(rawRemoteUrl.trim());
        boolean isCloudGateway = isWorkstationCloudConnected();
        Label lblConnectionChannel = new Label(isCloudGateway ? "Cloud Gateway" : "Local Workstation");
        lblConnectionChannel.setGraphic(IconFactory.compactIcon(isCloudGateway ? "cloud" : "hardware", 12));
        lblConnectionChannel.getStyleClass().addAll("status-badge", isCloudGateway ? "status-info" : "status-positive");
        lblConnectionChannel.setMinWidth(Region.USE_PREF_SIZE);
        if (isCloudGateway) {
            Tooltip.install(lblConnectionChannel, new Tooltip("Connected via Central Cloud Gateway" + (hasRemoteTunnel ? ": " + rawRemoteUrl.trim() : "")));
        } else {
            Tooltip.install(lblConnectionChannel, new Tooltip("Direct on-premise local workstation connection (127.0.0.1 / LAN)"
                    + (hasRemoteTunnel ? "\nRemote Access Gateway: " + rawRemoteUrl.trim() : "")));
        }

        HBox heroBadgesGroup = new HBox(8, lblPlan, lblSeats);
        heroBadgesGroup.setAlignment(Pos.CENTER_LEFT);
        heroBadgesGroup.setMinWidth(Region.USE_PREF_SIZE);

        heroBar.getChildren().addAll(lblComp, lblMach, lblConnectionChannel, heroBadgesGroup);

        // Row 2: Dedicated Filter & Action Toolbar (Responsive Wrapping FlowPane — Zero Button Clipping)
        FlowPane filterCard = createWrappingTelemetryStrip(rootBox);

        Label lblFromPrompt = new Label("From:");
        lblFromPrompt.getStyleClass().addAll("form-field-caption", "inspection-card-caption");
        lblFromPrompt.getProperties().put("erp.label.icon.skip", true);
        lblFromPrompt.setMinWidth(Region.USE_PREF_SIZE);

        DatePicker dpFrom = DatePickerFormatter.attach(new DatePicker(LocalDate.now()));
        dpFrom.getStyleClass().add("approved-datepicker");
        dpFrom.setMinWidth(140);
        dpFrom.setPrefWidth(145);

        Label lblToPrompt = new Label("To:");
        lblToPrompt.getStyleClass().addAll("form-field-caption", "inspection-card-caption");
        lblToPrompt.getProperties().put("erp.label.icon.skip", true);
        lblToPrompt.setMinWidth(Region.USE_PREF_SIZE);

        DatePicker dpTo = DatePickerFormatter.attach(new DatePicker(LocalDate.now()));
        dpTo.getStyleClass().add("approved-datepicker");
        dpTo.setMinWidth(140);
        dpTo.setPrefWidth(145);

        DatePickerFormatter.attachAll(dpFrom, dpTo);

        Button btnToday = new Button("Today");
        btnToday.setGraphic(IconFactory.compactIcon("calendar", 12));
        btnToday.setMinWidth(Region.USE_PREF_SIZE);
        btnToday.getStyleClass().addAll("approved-button", "approved-primary-button");

        Button btnYesterday = new Button("Yesterday");
        btnYesterday.setGraphic(IconFactory.compactIcon("calendar", 12));
        btnYesterday.setMinWidth(Region.USE_PREF_SIZE);
        btnYesterday.getStyleClass().addAll("approved-button", "approved-secondary-button");

        Button btnThisWeek = new Button("This Week");
        btnThisWeek.setGraphic(IconFactory.compactIcon("calendar", 12));
        btnThisWeek.setMinWidth(Region.USE_PREF_SIZE);
        btnThisWeek.getStyleClass().addAll("approved-button", "approved-secondary-button");

        Button btnThisMonth = new Button("This Month");
        btnThisMonth.setGraphic(IconFactory.compactIcon("calendar", 12));
        btnThisMonth.setMinWidth(Region.USE_PREF_SIZE);
        btnThisMonth.getStyleClass().addAll("approved-button", "approved-secondary-button");

        List<Button> presetButtons = List.of(btnToday, btnYesterday, btnThisWeek, btnThisMonth);
        java.util.function.Consumer<Button> highlightPreset = activeBtn -> {
            for (Button b : presetButtons) {
                applyToggleRoleStyle(b, b == activeBtn);
            }
        };

        final String[] viewModeHolder = { "DAILY" };
        Button btnDailyView = new Button("Day-Wise");
        btnDailyView.setGraphic(IconFactory.compactIcon("check", 13));
        btnDailyView.setMinWidth(Region.USE_PREF_SIZE);
        applyToggleRoleStyle(btnDailyView, true);
        Tooltip.install(btnDailyView, new Tooltip("📅 Day-Wise View: Showing individual login/logout sessions per user for each active day."));

        Button btnSummaryView = new Button("User Summary");
        btnSummaryView.setGraphic(IconFactory.compactIcon("users", 13));
        btnSummaryView.setMinWidth(Region.USE_PREF_SIZE);
        applyToggleRoleStyle(btnSummaryView, false);
        Tooltip.install(btnSummaryView, new Tooltip("👥 Consolidated User Summary: Aggregating all work hours, total sessions, and active days into 1 row per user."));

        java.util.function.Consumer<String> updateViewToggle = mode -> {
            boolean isDaily = "DAILY".equalsIgnoreCase(mode);
            viewModeHolder[0] = isDaily ? "DAILY" : "SUMMARY";
            applyToggleRoleStyle(btnDailyView, isDaily);
            btnDailyView.setGraphic(IconFactory.compactIcon(isDaily ? "check" : "calendar", 13));
            applyToggleRoleStyle(btnSummaryView, !isDaily);
            btnSummaryView.setGraphic(IconFactory.compactIcon(isDaily ? "users" : "check", 13));
        };

        Runnable syncPresetFromDates = () -> {
            LocalDate now = LocalDate.now();
            LocalDate f = dpFrom.getValue();
            LocalDate t = dpTo.getValue();
            if (now.equals(f) && now.equals(t)) {
                highlightPreset.accept(btnToday);
            } else if (now.minusDays(1).equals(f) && now.minusDays(1).equals(t)) {
                highlightPreset.accept(btnYesterday);
            } else if (now.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).equals(f) && now.equals(t)) {
                highlightPreset.accept(btnThisWeek);
            } else if (now.withDayOfMonth(1).equals(f) && now.equals(t)) {
                highlightPreset.accept(btnThisMonth);
            } else {
                highlightPreset.accept(null);
            }
        };

        btnToday.setOnAction(e -> {
            highlightPreset.accept(btnToday);
            dpFrom.setValue(LocalDate.now());
            dpTo.setValue(LocalDate.now());
        });
        btnYesterday.setOnAction(e -> {
            highlightPreset.accept(btnYesterday);
            dpFrom.setValue(LocalDate.now().minusDays(1));
            dpTo.setValue(LocalDate.now().minusDays(1));
        });
        btnThisWeek.setOnAction(e -> {
            highlightPreset.accept(btnThisWeek);
            dpFrom.setValue(LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)));
            dpTo.setValue(LocalDate.now());
        });
        btnThisMonth.setOnAction(e -> {
            highlightPreset.accept(btnThisMonth);
            dpFrom.setValue(LocalDate.now().withDayOfMonth(1));
            dpTo.setValue(LocalDate.now());
        });

        Label lblViewModePrompt = new Label("View:");
        lblViewModePrompt.getStyleClass().addAll("form-field-caption", "inspection-card-caption");
        lblViewModePrompt.getProperties().put("erp.label.icon.skip", true);
        lblViewModePrompt.setMinWidth(Region.USE_PREF_SIZE);

        HBox dateRangeGroup = new HBox(6, lblFromPrompt, dpFrom, lblToPrompt, dpTo);
        dateRangeGroup.setAlignment(Pos.CENTER_LEFT);
        dateRangeGroup.setMinWidth(Region.USE_PREF_SIZE);

        HBox presetsGroup = new HBox(6, btnToday, btnYesterday, btnThisWeek, btnThisMonth);
        presetsGroup.setAlignment(Pos.CENTER_LEFT);
        presetsGroup.setMinWidth(Region.USE_PREF_SIZE);

        HBox viewToggleGroup = new HBox(6, lblViewModePrompt, btnDailyView, btnSummaryView);
        viewToggleGroup.setAlignment(Pos.CENTER_LEFT);
        viewToggleGroup.setMinWidth(Region.USE_PREF_SIZE);

        Button btnMonthlyArchive = new Button("Monthly Archive");
        btnMonthlyArchive.setGraphic(IconFactory.compactIcon("calendar", 12));
        btnMonthlyArchive.setMinWidth(Region.USE_PREF_SIZE);
        applyToggleRoleStyle(btnMonthlyArchive, false);
        btnMonthlyArchive.setOnAction(e -> showMonthlyArchiveDialog(company, rawMachine));

        Button btnRefreshUsers = new Button("Refresh Telemetry");
        btnRefreshUsers.setGraphic(IconFactory.compactIcon("refresh", 12));
        btnRefreshUsers.setMinWidth(Region.USE_PREF_SIZE);
        btnRefreshUsers.getStyleClass().addAll("approved-button", "approved-emerald-button", "erp-button-role-emerald");

        HBox actionsGroup = new HBox(8, btnMonthlyArchive, btnRefreshUsers);
        actionsGroup.setAlignment(Pos.CENTER_LEFT);
        actionsGroup.setMinWidth(Region.USE_PREF_SIZE);

        filterCard.getChildren().addAll(dateRangeGroup, presetsGroup, viewToggleGroup, actionsGroup);

        TableColumn<Map<String, Object>, String> colWorkDate = new TableColumn<>("Work Date");
        colWorkDate.setCellValueFactory(c -> {
            LocalDate d = parseWorkDate(c.getValue().get("work_date"));
            return new SimpleStringProperty(d != null ? BusinessClock.formatDate(d) : "-");
        });
        colWorkDate.setMinWidth(110);

        TableColumn<Map<String, Object>, String> colUser = new TableColumn<>("Username");
        colUser.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getOrDefault("username", "-"))));
        colUser.setMinWidth(110);

        TableColumn<Map<String, Object>, String> colRole = new TableColumn<>("Role");
        colRole.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getOrDefault("role_code", "USER"))));
        colRole.setMinWidth(110);

        TableColumn<Map<String, Object>, String> colFirstLogin = new TableColumn<>("First Login (Day)");
        colFirstLogin.setCellValueFactory(c -> {
            Object fl = c.getValue().get("first_login_today");
            return new SimpleStringProperty(fl != null ? BusinessClock.formatTimestamp(fl.toString()) : "-");
        });
        colFirstLogin.setMinWidth(140);

        TableColumn<Map<String, Object>, Object> colLastLogout = new TableColumn<>("Last Logout / Active");
        colLastLogout.setCellValueFactory(c -> new javafx.beans.property.SimpleObjectProperty<>(c.getValue()));
        colLastLogout.setMinWidth(145);
        colLastLogout.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Object item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || !(item instanceof Map<?, ?> map)) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                boolean active = Boolean.TRUE.equals(map.get("is_active_now"));
                if (active) {
                    Label badge = new Label("Active Now");
                    badge.setGraphic(IconFactory.compactIcon("online", 10));
                    badge.getStyleClass().addAll("status-badge", "status-positive");
                    badge.setMinWidth(Region.USE_PREF_SIZE);
                    setGraphic(badge);
                    setText(null);
                } else {
                    Object fl = map.get("first_login_today");
                    Object lo = map.get("last_logout_today");
                    setGraphic(null);
                    setText(lo != null ? BusinessClock.formatTimestamp(lo.toString()) : (fl == null ? "Not Logged In" : "Disconnected"));
                }
                setAlignment(Pos.CENTER_LEFT);
            }
        });

        TableColumn<Map<String, Object>, String> colSessions = new TableColumn<>("Sessions");
        colSessions.setCellValueFactory(c -> {
            int count = parseIntVal(c.getValue().get("session_count"), 0);
            if (count <= 0 && (c.getValue().get("first_login_today") != null || parseLongVal(c.getValue().get("total_seconds_today"), 0L) > 0)) {
                count = 1;
            }
            return new SimpleStringProperty(count == 1 ? "1 time" : count + " times");
        });
        colSessions.setMinWidth(85);

        TableColumn<Map<String, Object>, String> colHours = new TableColumn<>("Total Work (Day)");
        colHours.setCellValueFactory(c -> {
            long totalSec = parseLongVal(c.getValue().get("total_seconds_today"), 0L);
            String timeText = formatWorkDuration(totalSec);
            if ("SUMMARY".equalsIgnoreCase(viewModeHolder[0])) {
                int days = Math.max(1, parseIntVal(c.getValue().get("days_active"), 1));
                return new SimpleStringProperty(timeText + " (" + days + (days == 1 ? " day active)" : " days active)"));
            }
            return new SimpleStringProperty(timeText);
        });
        colHours.setCellFactory(col -> new TableCell<>() {
            private final Hyperlink link = new Hyperlink();
            {
                link.getStyleClass().addAll("table-hyperlink", "erp-table-link-cell");
                link.setTooltip(new Tooltip("Click to inspect login/logoff times (From Time → To Time) for every session"));
                link.setOnAction(e -> {
                    if (getTableRow() != null && getTableRow().getItem() != null) {
                        Map<String, Object> rowItem = getTableRow().getItem();
                        LocalDate clickedDay = "DAILY".equalsIgnoreCase(viewModeHolder[0]) ? parseWorkDate(rowItem.get("work_date")) : null;
                        showUserDailyWorkBreakdownDialog(client, rowItem, clickedDay, dpFrom.getValue(), dpTo.getValue());
                    }
                });
            }

            @Override
            protected void updateItem(String text, boolean empty) {
                super.updateItem(text, empty);
                if (empty || text == null || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                link.setText(text);
                link.setGraphic(IconFactory.compactIcon("calendar", 11));
                setGraphic(link);
                setText(null);
                setAlignment(Pos.CENTER_LEFT);
            }
        });
        colHours.setMinWidth(135);

        TableColumn<Map<String, Object>, String> colActiveStatus = new TableColumn<>("Status");
        colActiveStatus.setCellValueFactory(c -> {
            boolean active = Boolean.TRUE.equals(c.getValue().get("is_active_now"));
            if (!active) return new SimpleStringProperty("OFFLINE");
            String depMode = String.valueOf(c.getValue().getOrDefault("deployment_mode", c.getValue().getOrDefault("deploymentMode", "")));
            boolean userIsCloud = "SHARED".equalsIgnoreCase(depMode) || "CLOUD".equalsIgnoreCase(depMode) || isCloudGateway;
            return new SimpleStringProperty(userIsCloud ? "ONLINE_CLOUD" : "ONLINE_LOCAL");
        });
        colActiveStatus.setMinWidth(155);
        colActiveStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || s == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                String text;
                String semantic;
                String styleClass;
                if ("ONLINE_CLOUD".equalsIgnoreCase(s)) {
                    text = "Online • Cloud";
                    semantic = "cloud";
                    styleClass = "status-info";
                } else if ("ONLINE_LOCAL".equalsIgnoreCase(s)) {
                    text = "Online • Local";
                    semantic = "check";
                    styleClass = "status-positive";
                } else {
                    text = "Offline";
                    semantic = "cancel";
                    styleClass = "status-neutral";
                }
                Label badge = new Label(text);
                badge.setGraphic(IconFactory.compactIcon(semantic, 11));
                badge.getStyleClass().addAll("status-badge", styleClass);
                badge.setMinWidth(Region.USE_PREF_SIZE);
                setGraphic(badge);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setAlignment(Pos.CENTER);
            }
        });

        Runnable reloadUsers = () -> {
            syncPresetFromDates.run();
            loadUserTelemetry(tableUsers, colWorkDate, colFirstLogin, colLastLogout, colHours, lblSeats, maxSeatsVal, rawMachine, dpFrom.getValue(), dpTo.getValue(), viewModeHolder[0]);
        };
        dpFrom.valueProperty().addListener((obs, oldV, newV) -> reloadUsers.run());
        dpTo.valueProperty().addListener((obs, oldV, newV) -> reloadUsers.run());
        btnRefreshUsers.setOnAction(e -> reloadUsers.run());

        btnDailyView.setOnAction(e -> {
            updateViewToggle.accept("DAILY");
            reloadUsers.run();
        });
        btnSummaryView.setOnAction(e -> {
            updateViewToggle.accept("SUMMARY");
            reloadUsers.run();
        });

        TableColumn<Map<String, Object>, Void> colUserActions = new TableColumn<>("Actions");
        colUserActions.setMinWidth(135);
        colUserActions.setCellFactory(col -> new TableCell<>() {
            private final MenuButton actionsBtn = new MenuButton("Actions");
            {
                actionsBtn.getStyleClass().addAll("table-action-menu", "approved-row-action");
                actionsBtn.setGraphic(IconFactory.compactIcon("actions", 12));
                actionsBtn.setContentDisplay(ContentDisplay.LEFT);
                actionsBtn.setGraphicTextGap(4);
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                } else {
                    Map<String, Object> user = getTableRow().getItem();
                    String uName = String.valueOf(user.get("username"));
                    int lockedVal = user.get("is_locked") instanceof Number n ? n.intValue() : 0;
                    boolean isLocked = lockedVal == 1;
                    int activeVal = user.get("is_user_active") instanceof Number n ? n.intValue() : 1;
                    boolean isUserActive = activeVal == 1;

                    MenuItem miKick = new MenuItem("Kick Session");
                    miKick.setGraphic(IconFactory.compactIcon("delete", 12));
                    miKick.setOnAction(e -> {
                        boolean confirm = AppDialogService.confirm(tableClients, "Kick Session", "Kick user " + uName + "?", "This will terminate the active session immediately.");
                        if (confirm) {
                            Thread.ofVirtual().start(() -> {
                                try {
                                    api.kickClientUser(rawMachine, uName);
                                    Platform.runLater(() -> {
                                        AppDialogService.success(tableClients, "User Kicked", "Active session for " + uName + " terminated.");
                                        reloadUsers.run();
                                    });
                                } catch (Exception ex) {
                                    Platform.runLater(() -> AppDialogService.error(tableClients, "Kick Failed", ex.getMessage()));
                                }
                            });
                        }
                    });

                    MenuItem miLockUnlock;
                    if (isLocked) {
                        miLockUnlock = new MenuItem("Unlock Account");
                        miLockUnlock.setGraphic(IconFactory.compactIcon("check", 12));
                        miLockUnlock.setOnAction(e -> {
                            boolean confirm = AppDialogService.confirm(tableClients, "Unlock User", "Unlock account " + uName + "?", "This will allow the user to log in again.");
                            if (confirm) {
                                Thread.ofVirtual().start(() -> {
                                    try {
                                        api.unlockClientUser(rawMachine, uName);
                                        Platform.runLater(() -> {
                                            AppDialogService.success(tableClients, "User Unlocked", "Account " + uName + " is now unlocked.");
                                            reloadUsers.run();
                                        });
                                    } catch (Exception ex) {
                                        Platform.runLater(() -> AppDialogService.error(tableClients, "Unlock Failed", ex.getMessage()));
                                    }
                                });
                            }
                        });
                    } else {
                        miLockUnlock = new MenuItem("Lock Account");
                        miLockUnlock.setGraphic(IconFactory.compactIcon("lock", 12));
                        miLockUnlock.setOnAction(e -> {
                            boolean confirm = AppDialogService.confirm(tableClients, "Lock User", "Lock account " + uName + "?", "This will block login access until unlocked.");
                            if (confirm) {
                                Thread.ofVirtual().start(() -> {
                                    try {
                                        api.lockClientUser(rawMachine, uName);
                                        Platform.runLater(() -> {
                                            AppDialogService.success(tableClients, "User Locked", "Account " + uName + " is now locked.");
                                            reloadUsers.run();
                                        });
                                    } catch (Exception ex) {
                                        Platform.runLater(() -> AppDialogService.error(tableClients, "Lock Failed", ex.getMessage()));
                                    }
                                });
                            }
                        });
                    }

                    MenuItem miActiveToggle;
                    if (isUserActive) {
                        miActiveToggle = new MenuItem("Deactivate User");
                        miActiveToggle.setGraphic(IconFactory.compactIcon("cancel", 12));
                        miActiveToggle.setOnAction(e -> {
                            boolean confirm = AppDialogService.confirm(tableClients, "Deactivate User", "Deactivate user " + uName + "?", "This disables the account and kicks all sessions.");
                            if (confirm) {
                                Thread.ofVirtual().start(() -> {
                                    try {
                                        api.setUserActiveStatus(rawMachine, uName, false);
                                        Platform.runLater(() -> {
                                            AppDialogService.success(tableClients, "User Deactivated", "Account " + uName + " has been deactivated.");
                                            reloadUsers.run();
                                        });
                                    } catch (Exception ex) {
                                        Platform.runLater(() -> AppDialogService.error(tableClients, "Deactivation Failed", ex.getMessage()));
                                    }
                                });
                            }
                        });
                    } else {
                        miActiveToggle = new MenuItem("Activate User");
                        miActiveToggle.setGraphic(IconFactory.compactIcon("check", 12));
                        miActiveToggle.setOnAction(e -> {
                            boolean confirm = AppDialogService.confirm(tableClients, "Activate User", "Activate user " + uName + "?", "This will re-enable the user account.");
                            if (confirm) {
                                Thread.ofVirtual().start(() -> {
                                    try {
                                        api.setUserActiveStatus(rawMachine, uName, true);
                                        Platform.runLater(() -> {
                                            AppDialogService.success(tableClients, "User Activated", "Account " + uName + " is now active.");
                                            reloadUsers.run();
                                        });
                                    } catch (Exception ex) {
                                        Platform.runLater(() -> AppDialogService.error(tableClients, "Activation Failed", ex.getMessage()));
                                    }
                                });
                            }
                        });
                    }

                    MenuItem miDailyBreakdown = new MenuItem("View Session Breakdown");
                    miDailyBreakdown.setGraphic(IconFactory.compactIcon("calendar", 12));
                    miDailyBreakdown.setOnAction(e -> {
                        LocalDate clickedDay = "DAILY".equalsIgnoreCase(viewModeHolder[0]) ? parseWorkDate(user.get("work_date")) : null;
                        showUserDailyWorkBreakdownDialog(client, user, clickedDay, dpFrom.getValue(), dpTo.getValue());
                    });

                    actionsBtn.getItems().setAll(miDailyBreakdown, new SeparatorMenuItem(), miKick, miLockUnlock, miActiveToggle);
                    setGraphic(actionsBtn);
                    setAlignment(Pos.CENTER);
                }
            }
        });

        tableUsers.getColumns().addAll(colWorkDate, colUser, colRole, colFirstLogin, colLastLogout, colSessions, colHours, colActiveStatus, colUserActions);

        DynamicTableLayoutManager.install(tableUsers);

        reloadUsers.run();

        rootBox.getChildren().addAll(heroBar, filterCard, tableUsers);
        dialog.getDialogPane().setContent(rootBox);
        PopupTableWorkspace.applyWideWorkspace90(dialog, tableClients);
        Platform.runLater(syncPresetFromDates);
        dialog.showAndWait();
    }

    private void showMonthlyArchiveDialog(String company, String rawMachine) {
        Dialog<Void> archiveDialog = new OwnedDialog<>(tableClients);
        archiveDialog.setTitle("Monthly Telemetry Archive — " + company);
        archiveDialog.setHeaderText("Consolidated monthly work-hour rollups preserved beyond 30-day session purge");
        archiveDialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        archiveDialog.setResizable(true);

        TableView<Map<String, Object>> tblArchive = new TableView<>();
        tblArchive.getStyleClass().addAll("approved-table", "clients-directory-table");
        tblArchive.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        tblArchive.setPrefHeight(380);
        VBox.setVgrow(tblArchive, Priority.ALWAYS);

        TableColumn<Map<String, Object>, String> cMonth = new TableColumn<>("Month");
        cMonth.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getOrDefault("year_month", "-"))));
        TableColumn<Map<String, Object>, String> cUsers = new TableColumn<>("Distinct Users");
        cUsers.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(parseIntVal(c.getValue().get("distinct_users"), 0))));
        TableColumn<Map<String, Object>, String> cDays = new TableColumn<>("Active Days");
        cDays.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(parseIntVal(c.getValue().get("active_days"), 0))));
        TableColumn<Map<String, Object>, String> cSess = new TableColumn<>("Sessions");
        cSess.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(parseIntVal(c.getValue().get("session_count"), 0))));
        TableColumn<Map<String, Object>, String> cHours = new TableColumn<>("Total Work Hours");
        cHours.setCellValueFactory(c -> new SimpleStringProperty(formatCompactWorkDuration(parseLongVal(c.getValue().get("total_work_seconds"), 0L))));
        TableColumn<Map<String, Object>, String> cUpdated = new TableColumn<>("Last Archived");
        cUpdated.setCellValueFactory(c -> {
            Object u = c.getValue().get("archived_at") != null ? c.getValue().get("archived_at") : c.getValue().get("updated_at");
            return new SimpleStringProperty(u != null ? BusinessClock.formatTimestamp(u.toString()) : "-");
        });
        tblArchive.getColumns().addAll(cMonth, cUsers, cDays, cSess, cHours, cUpdated);
        DynamicTableLayoutManager.install(tblArchive);

        VBox box = new VBox(10, tblArchive);
        box.setPadding(new Insets(10, 14, 10, 14));
        box.setPrefWidth(880);
        archiveDialog.getDialogPane().setContent(box);
        PopupTableWorkspace.prepareDialog(archiveDialog, 920);

        UiTaskExecutor.submitAction(
                "client-monthly-archive-" + rawMachine,
                () -> api.getClientMonthlySummary(rawMachine),
                rows -> tblArchive.setItems(FXCollections.observableArrayList(rows != null ? rows : List.of())),
                err -> Platform.runLater(() -> AppDialogService.error(tableClients, "Archive Load Failed", err.getMessage()))
        );
        archiveDialog.showAndWait();
    }

    private int parseIntVal(Object val, int fallback) {
        if (val instanceof Number n) return n.intValue();
        if (val != null) {
            try { return Integer.parseInt(val.toString().trim()); } catch (Exception ignored) {}
        }
        return fallback;
    }

    private long parseLongVal(Object val, long fallback) {
        if (val instanceof Number n) return n.longValue();
        if (val != null) {
            try { return Long.parseLong(val.toString().trim()); } catch (Exception ignored) {}
        }
        return fallback;
    }

    private LocalDate parseWorkDate(Object val) {
        if (val == null) return null;
        String s = val.toString().trim();
        if (s.isBlank() || "null".equalsIgnoreCase(s)) return null;
        try {
            return LocalDate.parse(s.substring(0, Math.min(10, s.length())));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void installWrappingTextCell(TableColumn<Map<String, Object>, String> col, String fallbackSemantic) {
        if (col == null) return;
        col.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeIf(style -> style != null && style.startsWith("erp-table-value-colour-"));
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                } else {
                    Object headerSemantic = col.getProperties().get("erp-header-semantic");
                    String semantic = headerSemantic instanceof String s && !s.isBlank() ? s : fallbackSemantic;
                    if (semantic != null && !semantic.isBlank()) {
                        getStyleClass().add("erp-table-value-colour-" + IconFactory.semanticColour(semantic));
                    }
                    setText(item);
                    setWrapText(true);
                    setTooltip(new Tooltip(item.replace('\n', ' ')));
                }
            }
        });
    }

    private static java.time.Instant parseInstantLenient(Object obj) {
        if (obj == null) return null;
        if (obj instanceof java.time.Instant inst) return inst;
        String s = obj.toString().trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) return null;
        try { return java.time.Instant.parse(s); } catch (Exception ignored) {}
        try { return java.time.OffsetDateTime.parse(s).toInstant(); } catch (Exception ignored) {}
        try { return java.time.LocalDateTime.parse(s.replace(' ', 'T')).atZone(java.time.ZoneId.systemDefault()).toInstant(); } catch (Exception ignored) {}
        try { return java.time.LocalDate.parse(s.substring(0, Math.min(10, s.length()))).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant(); } catch (Exception ignored) {}
        return null;
    }

    private String formatCompactWorkDuration(long totalSec) {
        long safe = Math.max(0L, totalSec);
        long hrs = safe / 3600;
        long mins = (safe % 3600) / 60;
        if (hrs == 0 && mins == 0) {
            return safe > 0 ? "<1m" : "0m";
        } else if (hrs == 0) {
            return mins + "m";
        } else if (mins == 0) {
            return hrs + "h";
        }
        return String.format("%dh %dm", hrs, mins);
    }

    private String formatWorkDuration(long totalSec) {
        long hrs = Math.max(0L, totalSec) / 3600;
        long mins = (Math.max(0L, totalSec) % 3600) / 60;
        if (hrs == 0 && mins == 0) {
            return totalSec > 0 ? "< 1 min" : "0 mins";
        } else if (hrs == 0) {
            return mins + " mins";
        }
        return String.format("%d hrs %d mins", hrs, mins);
    }

    private void showUserDailyWorkBreakdownDialog(Map<String, Object> client,
                                                  Map<String, Object> userRow,
                                                  LocalDate clickedWorkDate,
                                                  LocalDate fromDate,
                                                  LocalDate toDate) {
        if (client == null || userRow == null) return;
        String rawMachine = String.valueOf(client.getOrDefault("machine_id", ""));
        String company = String.valueOf(client.getOrDefault("company_name", "Client"));
        String username = String.valueOf(userRow.getOrDefault("username", "User"));
        String roleCode = String.valueOf(userRow.getOrDefault("role_code", "USER"));

        LocalDate periodFrom = fromDate != null ? fromDate : LocalDate.now().withDayOfMonth(1);
        LocalDate periodTo = toDate != null ? toDate : LocalDate.now();
        if (periodFrom.isAfter(periodTo)) {
            LocalDate tmp = periodFrom;
            periodFrom = periodTo;
            periodTo = tmp;
        }
        final LocalDate fullFrom = periodFrom;
        final LocalDate fullTo = periodTo;

        Dialog<Void> breakdownDialog = new OwnedDialog<>(tableClients);
        breakdownDialog.setTitle("Login & Logoff Session Breakdown — " + username);
        breakdownDialog.setHeaderText("Session-by-session login/logout intervals (From Time → To Time) and work duration for " + username + " (" + company + ")");
        breakdownDialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        breakdownDialog.setResizable(true);

        VBox root = new VBox(12);
        root.setPadding(new Insets(10, 14, 10, 14));
        root.setMinWidth(0);
        root.setMinHeight(460);

        FlowPane summaryBar = createWrappingTelemetryStrip(root);
        summaryBar.setPadding(new Insets(10, 14, 10, 14));

        Label lblUser = new Label("User: " + username);
        lblUser.getStyleClass().addAll("header-title", "metric-label");
        lblUser.setMinWidth(Region.USE_PREF_SIZE);

        Label lblRole = new Label("Role: " + roleCode);
        lblRole.getStyleClass().addAll("status-badge", "status-neutral");
        lblRole.setMinWidth(Region.USE_PREF_SIZE);

        boolean startSelectedDay = clickedWorkDate != null && !fullFrom.equals(fullTo);
        LocalDate initialFrom = startSelectedDay ? clickedWorkDate : (clickedWorkDate != null ? clickedWorkDate : fullFrom);
        LocalDate initialTo = startSelectedDay ? clickedWorkDate : (clickedWorkDate != null ? clickedWorkDate : fullTo);

        Label lblRange = new Label("Period: " + (initialFrom.equals(initialTo)
                ? BusinessClock.formatDate(initialFrom)
                : BusinessClock.formatDate(initialFrom) + " → " + BusinessClock.formatDate(initialTo)));
        lblRange.getStyleClass().addAll("metric-label", "code-label");
        lblRange.setMinWidth(Region.USE_PREF_SIZE);

        Button btnSelectedDay = new Button(clickedWorkDate != null ? "Selected Day" : "Active Day");
        btnSelectedDay.setGraphic(IconFactory.compactIcon("calendar", 12));
        btnSelectedDay.setMinWidth(Region.USE_PREF_SIZE);

        Button btnFullPeriod = new Button("Full Period");
        btnFullPeriod.setGraphic(IconFactory.compactIcon("calendar", 12));
        btnFullPeriod.setMinWidth(Region.USE_PREF_SIZE);

        boolean showScopeButtons = clickedWorkDate != null && !fullFrom.equals(fullTo);
        btnSelectedDay.setVisible(showScopeButtons);
        btnSelectedDay.setManaged(showScopeButtons);
        btnFullPeriod.setVisible(showScopeButtons);
        btnFullPeriod.setManaged(showScopeButtons);

        long initialRangeSec = parseLongVal(userRow.get("total_seconds_today"), 0L);
        Label lblTotalBadge = new Label("Total Work: " + formatWorkDuration(initialRangeSec));
        lblTotalBadge.getStyleClass().addAll("status-badge", "status-positive");
        lblTotalBadge.setMinWidth(Region.USE_PREF_SIZE);

        HBox userIdentityGroup = new HBox(8, lblUser, lblRole);
        userIdentityGroup.setAlignment(Pos.CENTER_LEFT);
        userIdentityGroup.setMinWidth(Region.USE_PREF_SIZE);

        HBox scopeGroup = new HBox(8, lblRange, btnSelectedDay, btnFullPeriod);
        scopeGroup.setAlignment(Pos.CENTER_LEFT);
        scopeGroup.setMinWidth(Region.USE_PREF_SIZE);

        summaryBar.getChildren().addAll(userIdentityGroup, scopeGroup, lblTotalBadge);

        TableView<Map<String, Object>> tableDaily = new TableView<>();
        tableDaily.setPrefHeight(440);
        tableDaily.setMinHeight(260);
        VBox.setVgrow(tableDaily, Priority.ALWAYS);
        tableDaily.getStyleClass().addAll("approved-table", "clients-directory-table");

        TableColumn<Map<String, Object>, String> colSessionNo = new TableColumn<>("Session #");
        colSessionNo.setCellValueFactory(c -> new SimpleStringProperty("Session " + parseIntVal(c.getValue().get("session_number"), 1)));
        colSessionNo.setMinWidth(95);

        TableColumn<Map<String, Object>, String> colDate = new TableColumn<>("Work Date");
        colDate.setCellValueFactory(c -> {
            LocalDate d = parseWorkDate(c.getValue().get("work_date"));
            return new SimpleStringProperty(d != null ? BusinessClock.formatDate(d) : "-");
        });
        colDate.setMinWidth(115);

        TableColumn<Map<String, Object>, String> colFromTime = new TableColumn<>("From Time (Login)");
        colFromTime.setCellValueFactory(c -> {
            Object fl = c.getValue().get("session_start");
            if (fl == null) fl = c.getValue().get("first_login_today");
            return new SimpleStringProperty(fl != null ? BusinessClock.formatTimestamp(fl.toString()) : "-");
        });
        colFromTime.setMinWidth(160);

        TableColumn<Map<String, Object>, String> colToTime = new TableColumn<>("To Time (Logout / Active)");
        colToTime.setCellValueFactory(c -> {
            boolean active = Boolean.TRUE.equals(c.getValue().get("is_active_now"));
            Object endObj = c.getValue().get("session_end");
            if (endObj == null) endObj = c.getValue().get("effective_end_time");
            if (endObj == null) endObj = c.getValue().get("last_logout_today");
            if (endObj == null) endObj = c.getValue().get("last_heartbeat");
            String formattedEnd = endObj != null ? BusinessClock.formatTimestamp(endObj.toString()) : "-";
            return new SimpleStringProperty(active ? "Active Now (" + formattedEnd + ")" : formattedEnd);
        });
        colToTime.setMinWidth(175);

        TableColumn<Map<String, Object>, String> colWindow = new TableColumn<>("Time Window (From → To)");
        colWindow.setCellValueFactory(c -> {
            Object fl = c.getValue().get("session_start");
            if (fl == null) fl = c.getValue().get("first_login_today");
            Object endObj = c.getValue().get("session_end");
            if (endObj == null) endObj = c.getValue().get("effective_end_time");
            if (endObj == null) endObj = c.getValue().get("last_logout_today");
            if (endObj == null) endObj = c.getValue().get("last_heartbeat");
            boolean active = Boolean.TRUE.equals(c.getValue().get("is_active_now"));
            String fromClock = extractClockPortion(fl != null ? BusinessClock.formatTimestamp(fl.toString()) : "-");
            String toClock = active ? "Active Now" : extractClockPortion(endObj != null ? BusinessClock.formatTimestamp(endObj.toString()) : "-");
            return new SimpleStringProperty(fromClock + " → " + toClock);
        });
        colWindow.setMinWidth(165);

        TableColumn<Map<String, Object>, String> colDuration = new TableColumn<>("Work Duration");
        colDuration.setCellValueFactory(c -> {
            Object d = c.getValue().get("duration_seconds");
            if (d == null) d = c.getValue().get("total_seconds_today");
            return new SimpleStringProperty(formatWorkDuration(parseLongVal(d, 0L)));
        });
        colDuration.setMinWidth(115);

        TableColumn<Map<String, Object>, String> colDayStatus = new TableColumn<>("Status");
        colDayStatus.setCellValueFactory(c -> {
            boolean active = Boolean.TRUE.equals(c.getValue().get("is_active_now"));
            return new SimpleStringProperty(active ? "ONLINE" : "LOGGED_OUT");
        });
        colDayStatus.setMinWidth(140);
        colDayStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || s == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                boolean on = "ONLINE".equalsIgnoreCase(s);
                Label badge = new Label(on ? "Active Now" : "Logged Out");
                badge.setGraphic(IconFactory.compactIcon(on ? "online" : "check", 11));
                badge.getStyleClass().addAll("status-badge", on ? "status-positive" : "status-neutral");
                badge.setMinWidth(Region.USE_PREF_SIZE);
                setGraphic(badge);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setAlignment(Pos.CENTER);
            }
        });

        tableDaily.getColumns().addAll(colSessionNo, colDate, colFromTime, colToTime, colWindow, colDuration, colDayStatus);
        DynamicTableLayoutManager.install(tableDaily);

        java.util.function.BiConsumer<LocalDate, LocalDate> loadSessions = (loadFrom, loadTo) -> {
            lblRange.setText("Period: " + (loadFrom.equals(loadTo)
                    ? BusinessClock.formatDate(loadFrom)
                    : BusinessClock.formatDate(loadFrom) + " → " + BusinessClock.formatDate(loadTo)));
            boolean isDayMode = clickedWorkDate != null && loadFrom.equals(clickedWorkDate) && loadTo.equals(clickedWorkDate);
            applyToggleRoleStyle(btnSelectedDay, isDayMode);
            applyToggleRoleStyle(btnFullPeriod, !isDayMode);

            Thread.ofVirtual().start(() -> {
                try {
                    List<Map<String, Object>> history = api.getClientUserDailyHistory(rawMachine, username, loadFrom.toString(), loadTo.toString());
                    List<Map<String, Object>> rows = history != null ? history : List.of();
                    long sumSec = 0L;
                    for (Map<String, Object> r : rows) {
                        Object d = r.get("duration_seconds");
                        if (d == null) d = r.get("total_seconds_today");
                        sumSec += parseLongVal(d, 0L);
                    }
                    final long finalSumSec = sumSec;
                    final int finalCount = rows.size();
                    Platform.runLater(() -> {
                        tableDaily.setItems(FXCollections.observableArrayList(rows));
                        lblTotalBadge.setText("Total Work: " + formatWorkDuration(finalSumSec) + " (" + finalCount + (finalCount == 1 ? " Session)" : " Sessions)"));
                        if (rows.isEmpty()) {
                            Label empty = new Label("No login/logoff sessions recorded for " + username + " in this period.");
                            empty.getStyleClass().addAll("metric-label", "status-neutral");
                            tableDaily.setPlaceholder(empty);
                        }
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        Label err = new Label("Unable to load session breakdown: " + ex.getMessage());
                        err.getStyleClass().addAll("metric-label", "status-warning");
                        tableDaily.setPlaceholder(err);
                    });
                }
            });
        };

        btnSelectedDay.setOnAction(e -> {
            if (clickedWorkDate != null) loadSessions.accept(clickedWorkDate, clickedWorkDate);
        });
        btnFullPeriod.setOnAction(e -> loadSessions.accept(fullFrom, fullTo));

        loadSessions.accept(initialFrom, initialTo);

        root.getChildren().addAll(summaryBar, tableDaily);
        breakdownDialog.getDialogPane().setContent(root);
        PopupTableWorkspace.applyWideWorkspace90(breakdownDialog, tableClients);
        breakdownDialog.showAndWait();
    }

    /** Creates a wrapping FlowPane strip bound to its container width so popup buttons never clip on narrower screens. */
    private static FlowPane createWrappingTelemetryStrip(Region ownerContainer) {
        FlowPane strip = new FlowPane(8, 8);
        strip.setAlignment(Pos.CENTER_LEFT);
        strip.setRowValignment(javafx.geometry.VPos.CENTER);
        strip.getStyleClass().addAll("approved-card", "clients-search-strip");
        strip.setPadding(new Insets(8, 12, 8, 12));
        strip.setMinWidth(0);
        strip.setMaxWidth(Double.MAX_VALUE);
        strip.prefWrapLengthProperty().bind(javafx.beans.binding.Bindings.max(320.0, ownerContainer.widthProperty().subtract(28.0)));
        return strip;
    }

    /** Applies consistent high-contrast Light/Dark primary or secondary toggle role styling to popup buttons. */
    private static void applyToggleRoleStyle(Button button, boolean activePrimary) {
        if (button == null) return;
        button.getStyleClass().removeAll(
                "approved-primary-button", "approved-secondary-button",
                "erp-button-primary", "erp-button-secondary",
                "erp-button-role-primary", "erp-button-role-secondary",
                "erp-button-purple", "approved-purple-button"
        );
        if (!button.getStyleClass().contains("approved-button")) {
            button.getStyleClass().add("approved-button");
        }
        if (activePrimary) {
            button.getStyleClass().addAll("approved-primary-button", "erp-button-primary", "erp-button-role-primary");
        } else {
            button.getStyleClass().addAll("approved-secondary-button", "erp-button-secondary", "erp-button-role-secondary");
        }
    }

    private String extractClockPortion(String formattedTimestamp) {
        if (formattedTimestamp == null || formattedTimestamp.isBlank() || "-".equals(formattedTimestamp)) {
            return "-";
        }
        String trimmed = formattedTimestamp.trim();
        int amPmIdx = Math.max(trimmed.toUpperCase(Locale.ROOT).lastIndexOf(" AM"), trimmed.toUpperCase(Locale.ROOT).lastIndexOf(" PM"));
        if (amPmIdx > 0) {
            int spaceBeforeTime = trimmed.lastIndexOf(' ', amPmIdx - 1);
            if (spaceBeforeTime >= 0) {
                return trimmed.substring(spaceBeforeTime + 1).trim();
            }
        }
        int lastSpace = trimmed.lastIndexOf(' ');
        if (lastSpace > 0 && lastSpace + 1 < trimmed.length()) {
            return trimmed.substring(lastSpace + 1).trim();
        }
        return trimmed;
    }

    private void loadUserTelemetry(TableView<Map<String, Object>> table,
                                   TableColumn<Map<String, Object>, String> colWorkDate,
                                   TableColumn<Map<String, Object>, String> colFirstLogin,
                                   TableColumn<Map<String, Object>, ?> colLastLogout,
                                   TableColumn<Map<String, Object>, String> colHours,
                                   Label lblSeats,
                                   int maxSeats,
                                   String machineId,
                                   LocalDate fromDate,
                                   LocalDate toDate,
                                   String viewMode) {
        boolean summaryMode = "SUMMARY".equalsIgnoreCase(viewMode);
        colWorkDate.setVisible(!summaryMode);

        if (summaryMode) {
            colFirstLogin.setText("Earliest Login");
            colLastLogout.setText("Latest Logout / Active");
            colHours.setText("Total Work (Range)");
        } else {
            colFirstLogin.setText("First Login (Day)");
            colLastLogout.setText("Last Logout / Active");
            colHours.setText("Total Work (Day)");
        }

        boolean isRange = fromDate != null && toDate != null && fromDate.isBefore(toDate);
        boolean includesToday = fromDate == null || toDate == null || !toDate.isBefore(LocalDate.now());

        Thread.ofVirtual().start(() -> {
            try {
                String fromStr = fromDate != null ? fromDate.toString() : null;
                String toStr = toDate != null ? toDate.toString() : fromStr;
                List<Map<String, Object>> users = api.getClientUsers(machineId, fromStr, toStr, viewMode);
                List<Map<String, Object>> rows = users != null ? users : List.of();
                long liveActiveCount = rows.stream()
                        .filter(r -> Boolean.TRUE.equals(r.get("is_active_now")))
                        .map(r -> String.valueOf(r.getOrDefault("username", "")).toLowerCase(Locale.ROOT))
                        .distinct()
                        .count();
                Platform.runLater(() -> {
                    table.setItems(FXCollections.observableArrayList(rows));
                    if (lblSeats != null && includesToday) {
                        lblSeats.setText(liveActiveCount + " / " + maxSeats + " Workstation Seats Active");
                        lblSeats.getStyleClass().removeAll("status-positive", "status-neutral", "status-warning");
                        lblSeats.getStyleClass().add(liveActiveCount > 0 ? "status-positive" : "status-neutral");
                    }
                    if (rows.isEmpty()) {
                        String rangeText = isRange
                                ? (BusinessClock.formatDate(fromDate) + " to " + BusinessClock.formatDate(toDate))
                                : (fromDate != null ? BusinessClock.formatDate(fromDate) : "selected date");
                        Label emptyLbl = new Label("No user sessions recorded for this workstation for " + rangeText);
                        emptyLbl.getStyleClass().addAll("metric-label", "status-neutral");
                        table.setPlaceholder(emptyLbl);
                    }
                });
            } catch (Exception ex) {
                log.warn("Could not load user telemetry for {}: {}", machineId, ex.getMessage());
                Platform.runLater(() -> {
                    Label errLbl = new Label("Unable to load telemetry: " + ex.getMessage());
                    errLbl.getStyleClass().addAll("metric-label", "status-warning");
                    table.setPlaceholder(errLbl);
                });
            }
        });
    }

    private void handleReleaseWorkstation(Map<String, Object> client) {
        if (client == null) return;
        String rawMachine = String.valueOf(client.getOrDefault("machine_id", ""));
        String company = String.valueOf(client.getOrDefault("company_name", "Client"));

        boolean confirm = AppDialogService.confirm(
                tableClients,
                "Release Workstation Seat",
                "Release Workstation for " + company + "?",
                "Workstation Hardware ID: " + rawMachine + "\n\nThis will unbind this physical PC from your active license registry, freeing up 1 workstation seat on your subscription for another computer."
        );
        if (!confirm) return;

        UiTaskExecutor.submitActionWithOverlay(
                tableClients,
                "Releasing Workstation...",
                "release-machine-" + rawMachine,
                () -> api.releaseWorkstation(rawMachine),
                res -> {
                    AppDialogService.success(tableClients, "Workstation Released", "Workstation seat has been released successfully. A new computer can now be registered.");
                    loadDataAsync();
                },
                err -> AppDialogService.error(tableClients, "Release Error", "Could not release workstation", err.getMessage())
        );
    }

    private void openClientInspectionDialog(Map<String, Object> client) {
        if (client == null) return;
        String rawMachine = String.valueOf(client.getOrDefault("machine_id", ""));
        String company = String.valueOf(client.getOrDefault("company_name", "Client"));
        String tier = String.valueOf(client.getOrDefault("tier", "GOLD"));
        String status = String.valueOf(client.getOrDefault("status", "ACTIVE"));
        boolean isPurchased = !"false".equalsIgnoreCase(String.valueOf(client.getOrDefault("is_purchased", "true")));
        String remoteUrl = String.valueOf(client.getOrDefault("remote_url", "-"));
        String contactPerson = String.valueOf(client.getOrDefault("contact_person", "-"));
        String phone = String.valueOf(client.getOrDefault("phone", "-"));
        String email = String.valueOf(client.getOrDefault("email", "-"));
        Object maxUsers = client.getOrDefault("max_users", 5);
        Object activeUsers = client.getOrDefault("active_users_count", 0);
        Object fee = client.get("annual_fee");
        String feeStr = (fee instanceof Number n) ? "₹" + CURRENCY_FMT.format(n.doubleValue()) : "₹3,500.00";
        Object vu = client.get("valid_until");
        String validStr = vu != null ? BusinessClock.formatDate(vu.toString()) : "-";

        Dialog<Void> dialog = new OwnedDialog<>(tableClients);
        dialog.setTitle("Client Record & Action Hub — " + company);
        dialog.setHeaderText("Workstation Terminal: " + rawMachine + " (" + company + ")");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        VBox root = new VBox(14);
        root.setPadding(new Insets(16, 20, 16, 20));
        root.setMinWidth(860);
        root.setPrefWidth(900);

        HBox hero = new HBox(12);
        hero.setAlignment(Pos.CENTER_LEFT);
        hero.getStyleClass().addAll("approved-card", "clients-search-strip");
        hero.setPadding(new Insets(10, 14, 10, 14));

        Label lblComp = new Label(company);
        lblComp.getStyleClass().addAll("header-title", "metric-label");
        Label lblMach = new Label("ID: " + rawMachine);
        lblMach.getStyleClass().addAll("metric-label", "code-label");
        Label lblStatus = new Label(status);
        lblStatus.getStyleClass().addAll("status-badge", "ACTIVE".equalsIgnoreCase(status) ? "status-positive" : "status-negative");
        Label lblPlan = new Label(tier + (isPurchased ? " • Purchased" : " • Trial"));
        lblPlan.getStyleClass().addAll("status-badge", isPurchased ? "status-positive" : "status-warning");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        hero.getChildren().addAll(lblComp, new Separator(javafx.geometry.Orientation.VERTICAL), lblMach, spacer, lblPlan, lblStatus);

        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(10);
        grid.getStyleClass().add("approved-card");
        grid.setPadding(new Insets(14, 18, 14, 18));

        ColumnConstraints col0 = new ColumnConstraints();
        col0.setMinWidth(140);
        col0.setPrefWidth(150);
        col0.setHgrow(Priority.NEVER);

        ColumnConstraints col1 = new ColumnConstraints();
        col1.setHgrow(Priority.ALWAYS);

        ColumnConstraints col2 = new ColumnConstraints();
        col2.setMinWidth(140);
        col2.setPrefWidth(150);
        col2.setHgrow(Priority.NEVER);

        ColumnConstraints col3 = new ColumnConstraints();
        col3.setHgrow(Priority.ALWAYS);

        grid.getColumnConstraints().addAll(col0, col1, col2, col3);

        int r = 0;
        grid.add(createFieldLabel("Contact Person:"), 0, r);
        grid.add(createFieldValue(contactPerson + (phone.isBlank() ? "" : " (" + phone + ")"), "metric-label"), 1, r);
        grid.add(createFieldLabel("Email Address:"), 2, r);
        grid.add(createFieldValue(email, "code-label"), 3, r++);

        grid.add(createFieldLabel("Connected Seats:"), 0, r);
        grid.add(createFieldValue(activeUsers + " / " + maxUsers + " Users", "status-badge"), 1, r);
        grid.add(createFieldLabel("Annual Pricing:"), 2, r);
        grid.add(createFieldValue(feeStr, "summary-paid"), 3, r++);

        grid.add(createFieldLabel("Valid Until:"), 0, r);
        grid.add(createFieldValue(validStr, "metric-label"), 1, r);
        grid.add(createFieldLabel("License Tier:"), 2, r);
        grid.add(createFieldValue(tier + (isPurchased ? " • Purchased License" : " • Evaluation Trial"), isPurchased ? "status-positive" : "status-warning"), 3, r++);

        grid.add(createFieldLabel("Remote IP / Tunnel:"), 0, r);
        HBox urlBox = new HBox(8);
        urlBox.setAlignment(Pos.CENTER_LEFT);
        Label lblUrl = createFieldValue(remoteUrl, "code-label");
        lblUrl.setWrapText(true);
        HBox.setHgrow(lblUrl, Priority.ALWAYS);

        Button btnCopyUrl = new Button("Copy URL");
        btnCopyUrl.setGraphic(IconFactory.compactIcon("copy", 11));
        btnCopyUrl.getStyleClass().addAll("approved-button", "approved-slate-button");
        btnCopyUrl.setDisable(remoteUrl == null || remoteUrl.isBlank() || "-".equals(remoteUrl));
        btnCopyUrl.setOnAction(e -> copyRemoteUrl(remoteUrl));

        Button btnOpenUrl = new Button("Open");
        btnOpenUrl.setGraphic(IconFactory.compactIcon("link", 11));
        btnOpenUrl.getStyleClass().addAll("approved-button", "approved-sky-button");
        btnOpenUrl.setDisable(remoteUrl == null || !remoteUrl.toLowerCase(Locale.ROOT).startsWith("http"));
        btnOpenUrl.setOnAction(e -> {
            try {
                if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                    java.awt.Desktop.getDesktop().browse(java.net.URI.create(remoteUrl));
                }
            } catch (Exception ex) {
                AppDialogService.error(tableClients, "Open Link Failed", "Could not open URL: " + ex.getMessage());
            }
        });

        urlBox.getChildren().addAll(lblUrl, btnCopyUrl, btnOpenUrl);
        GridPane.setColumnSpan(urlBox, 3);
        grid.add(urlBox, 1, r++);

        Label lblActionsHeader = new Label("Available Workstation & Licensing Actions");
        lblActionsHeader.getStyleClass().addAll("metric-label", "header-subtitle");

        GridPane actionsGrid = new GridPane();
        actionsGrid.setHgap(12);
        actionsGrid.setVgap(10);
        ColumnConstraints colL = new ColumnConstraints();
        colL.setPercentWidth(50);
        colL.setHgrow(Priority.ALWAYS);
        ColumnConstraints colR = new ColumnConstraints();
        colR.setPercentWidth(50);
        colR.setHgrow(Priority.ALWAYS);
        actionsGrid.getColumnConstraints().addAll(colL, colR);

        Button btnTelemetry = createActionButton("Live Telemetry & Work Hours", "users", "approved-teal-button", () -> { dialog.close(); showUserTelemetryDialog(client); });
        Button btnRelease = createActionButton("Release Workstation Seat", "refresh", "approved-amber-button", () -> { dialog.close(); handleReleaseWorkstation(client); });
        Button btnRenew = createActionButton("Renew License (+1 Year)", "refresh", "approved-indigo-button", () -> { dialog.close(); handleRenewClient(client, 365); });
        Button btnCustomRenew = createActionButton("Custom Renewal Days...", "calendar", "approved-purple-button", () -> { dialog.close(); promptCustomRenewal(client); });
        Button btnEditPlan = createActionButton("Edit Plan & Modules", "edit", "approved-orange-button", () -> { dialog.close(); showClientLicenseDialog(client); });
        Button btnLinkTemplates = createActionButton("Link Document Templates", "document", "approved-teal-button", () -> { dialog.close(); showCompanyTemplateLinkDialog(client); });

        Button btnKick = createActionButton("Kick Active Sessions", "delete", "approved-coral-button", () -> { dialog.close(); handleKickAllClientSessions(client); });
        Button btnCopy = createActionButton("Copy Machine Hardware ID", "copy", "approved-slate-button", () -> copyMachineId(rawMachine));
        Button btnWhatsApp = createActionButton("Send via WhatsApp", "share", "approved-emerald-button", () -> sendWhatsApp(client));
        Button btnEmail = createActionButton("Send via Email", "email", "approved-sky-button", () -> sendEmail(client));
        Button btnRevoke = createActionButton("Revoke / Suspend License", "delete", "approved-danger-button", () -> { dialog.close(); handleRevokeClient(client); });

        for (Button b : List.of(btnTelemetry, btnRelease, btnRenew, btnCustomRenew, btnEditPlan, btnLinkTemplates, btnKick, btnCopy, btnWhatsApp, btnEmail, btnRevoke)) {
            b.setMaxWidth(Double.MAX_VALUE);
            b.setPrefHeight(34);
        }

        actionsGrid.add(btnTelemetry, 0, 0);
        actionsGrid.add(btnKick, 1, 0);

        actionsGrid.add(btnRelease, 0, 1);
        actionsGrid.add(btnCopy, 1, 1);

        actionsGrid.add(btnRenew, 0, 2);
        actionsGrid.add(btnWhatsApp, 1, 2);

        actionsGrid.add(btnCustomRenew, 0, 3);
        actionsGrid.add(btnEmail, 1, 3);

        actionsGrid.add(btnEditPlan, 0, 4);
        actionsGrid.add(btnLinkTemplates, 1, 4);

        actionsGrid.add(btnRevoke, 0, 5);

        root.getChildren().addAll(hero, grid, lblActionsHeader, actionsGrid);
        dialog.getDialogPane().setContent(root);
        PopupTableWorkspace.prepareDialog(dialog, 900);
        dialog.showAndWait();
    }

    private void showCompanyTemplateLinkDialog(Map<String, Object> client) {
        if (client == null) return;
        try {
            Long id = 1L;
            Object rawId = client.get("id");
            if (rawId instanceof Number n) id = n.longValue();
            else if (rawId != null) {
                try { id = Long.parseLong(rawId.toString()); } catch (Exception ignored) {}
            }
            String name = String.valueOf(client.getOrDefault("company_name", client.getOrDefault("client_name", "Company #" + id)));

            javafx.fxml.FXMLLoader loader = new javafx.fxml.FXMLLoader(org.example.util.ResourceLocator.require("/fxml/pages/CompanyTemplateLinkDialog.fxml"));
            javafx.scene.Parent root = loader.load();
            org.example.util.ProfessionalUiEnhancer.enhance(root);
            CompanyTemplateLinkDialogController controller = loader.getController();
            controller.init(id, name, this::handleRefresh);

            Dialog<Void> dialog = new OwnedDialog<>(tableClients);
            dialog.setTitle("Link Document Templates - " + name);
            dialog.getDialogPane().setContent(root);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            javafx.scene.Node closeBtn = dialog.getDialogPane().lookupButton(ButtonType.CLOSE);
            if (closeBtn != null) {
                closeBtn.setVisible(false);
                closeBtn.setManaged(false);
            }

            // 90% responsive screen geometry per Rule 12 Content-Adaptive Bounds
            javafx.stage.Window ownerWindow = tableClients.getScene() != null ? tableClients.getScene().getWindow() : null;
            double targetW = 1060;
            double targetH = 740;
            if (ownerWindow != null) {
                targetW = Math.max(980, ownerWindow.getWidth() * 0.90);
                targetH = Math.max(660, ownerWindow.getHeight() * 0.90);
            }
            dialog.getDialogPane().setPrefSize(targetW, targetH);
            dialog.getDialogPane().setMinSize(920, 600);
            dialog.setResizable(true);

            dialog.showAndWait();
        } catch (Exception ex) {
            log.error("Failed to open CompanyTemplateLinkDialog", ex);
            AppDialogService.error(tableClients, "Dialog Error", "Unable to load Template Linking Studio: " + ex.getMessage());
        }
    }

    private void openLeadInspectionDialog(Map<String, Object> lead) {
        if (lead == null) return;
        String company = String.valueOf(lead.getOrDefault("company_name", "Client"));
        String contact = String.valueOf(lead.getOrDefault("contact_person", "-"));
        String phone = String.valueOf(lead.getOrDefault("phone", "-"));
        String email = String.valueOf(lead.getOrDefault("email", "-"));
        String machine = String.valueOf(lead.getOrDefault("machine_id", "-"));
        String tier = String.valueOf(lead.getOrDefault("requested_tier", "GOLD"));
        String status = String.valueOf(lead.getOrDefault("status", "PENDING"));
        String utrRef = lead.get("utr_reference") != null && !String.valueOf(lead.get("utr_reference")).isBlank()
                && !"null".equalsIgnoreCase(String.valueOf(lead.get("utr_reference")))
                ? String.valueOf(lead.get("utr_reference")) : "-";
        String payAmount = lead.get("payment_amount") instanceof Number n && n.doubleValue() > 0
                ? String.format(java.util.Locale.ENGLISH, "₹ %.2f", n.doubleValue()) : "-";
        String reqDays = lead.get("requested_days") instanceof Number n && n.intValue() > 0
                ? (n.intValue() + " Days") : "Standard (365 Days)";
        String notes = String.valueOf(lead.getOrDefault("notes", "-"));
        boolean pending = "PENDING".equalsIgnoreCase(status);

        Dialog<Void> dialog = new OwnedDialog<>(tableLeads);
        dialog.setTitle("Lead Request & Action Hub — " + company);
        dialog.setHeaderText("Inbound Activation Lead: " + company);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        VBox root = new VBox(14);
        root.setPadding(new Insets(16, 20, 16, 20));
        root.setMinWidth(740);
        root.setPrefWidth(780);

        HBox hero = new HBox(12);
        hero.setAlignment(Pos.CENTER_LEFT);
        hero.getStyleClass().addAll("approved-card", "clients-search-strip");
        hero.setPadding(new Insets(10, 14, 10, 14));

        Label lblComp = new Label(company);
        lblComp.getStyleClass().addAll("header-title", "metric-label");
        Label lblTier = new Label("Requested: " + tier);
        lblTier.getStyleClass().addAll("status-badge", "status-neutral");
        Label lblStatus = new Label(status);
        lblStatus.getStyleClass().addAll("status-badge", pending ? "status-warning" : "status-positive");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        hero.getChildren().addAll(lblComp, spacer, lblTier, lblStatus);

        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(8);
        grid.getStyleClass().add("approved-card");
        grid.setPadding(new Insets(12, 16, 12, 16));

        ColumnConstraints c0 = new ColumnConstraints();
        c0.setMinWidth(150);
        c0.setPrefWidth(165);
        c0.setHgrow(Priority.NEVER);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setMinWidth(150);
        c2.setPrefWidth(165);
        c2.setHgrow(Priority.NEVER);
        ColumnConstraints c3 = new ColumnConstraints();
        c3.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(c0, c1, c2, c3);

        int r = 0;
        grid.add(createFieldLabel("Contact Person:"), 0, r);
        grid.add(createFieldValue(contact, "metric-label"), 1, r);
        grid.add(createFieldLabel("Phone / WhatsApp:"), 2, r);
        grid.add(createFieldValue(phone, "code-label"), 3, r++);

        grid.add(createFieldLabel("Email Address:"), 0, r);
        grid.add(createFieldValue(email, "code-label"), 1, r);
        grid.add(createFieldLabel("Machine Hardware ID:"), 2, r);
        grid.add(createFieldValue(machine, "code-label"), 3, r++);

        grid.add(createFieldLabel("UTR / Payment Ref:"), 0, r);
        grid.add(createFieldValue(utrRef, "code-label"), 1, r);
        grid.add(createFieldLabel("Amount / Days:"), 2, r);
        grid.add(createFieldValue(payAmount + " (" + reqDays + ")", "metric-label"), 3, r++);

        grid.add(createFieldLabel("Notes / Requirement:"), 0, r);
        grid.add(createFieldValue(notes, "form-field-caption"), 1, r, 3, 1);

        Label lblActionsHeader = new Label("Lead Approval & Communication Actions");
        lblActionsHeader.getStyleClass().addAll("metric-label", "header-subtitle");

        GridPane actionsGrid = new GridPane();
        actionsGrid.setHgap(12);
        actionsGrid.setVgap(10);
        ColumnConstraints cL = new ColumnConstraints();
        cL.setPercentWidth(50);
        cL.setHgrow(Priority.ALWAYS);
        ColumnConstraints cR = new ColumnConstraints();
        cR.setPercentWidth(50);
        cR.setHgrow(Priority.ALWAYS);
        actionsGrid.getColumnConstraints().addAll(cL, cR);

        Button btnApprove = createActionButton("Approve & Issue License", "check", "approved-emerald-button", () -> { dialog.close(); handleApproveLead(lead); });
        btnApprove.setDisable(!pending);
        Button btnReject = createActionButton("Reject Request", "delete", "approved-danger-button", () -> { dialog.close(); handleRejectLead(lead); });
        btnReject.setDisable(!pending);

        Button btnCopy = createActionButton("Copy Machine ID", "copy", "approved-slate-button", () -> copyMachineId(machine));
        Button btnWhatsApp = createActionButton("Send WhatsApp", "share", "approved-emerald-button", () -> sendWhatsAppLead(lead));
        Button btnEmail = createActionButton("Send Email", "email", "approved-sky-button", () -> sendEmailLead(lead));
        Button btnDelete = createActionButton("Delete Lead", "delete", "approved-danger-button", () -> { dialog.close(); handleDeleteLead(lead); });

        for (Button b : List.of(btnApprove, btnReject, btnCopy, btnWhatsApp, btnEmail, btnDelete)) {
            b.setMaxWidth(Double.MAX_VALUE);
            b.setPrefHeight(34);
        }

        actionsGrid.add(btnApprove, 0, 0);
        actionsGrid.add(btnReject, 1, 0);

        actionsGrid.add(btnCopy, 0, 1);
        actionsGrid.add(btnWhatsApp, 1, 1);

        actionsGrid.add(btnEmail, 0, 2);
        actionsGrid.add(btnDelete, 1, 2);

        root.getChildren().addAll(hero, grid, lblActionsHeader, actionsGrid);
        dialog.getDialogPane().setContent(root);
        PopupTableWorkspace.prepareDialog(dialog, 780);
        dialog.showAndWait();
    }

    private void openPlanInspectionDialog(Map<String, Object> plan) {
        if (plan == null) return;
        String code = String.valueOf(plan.getOrDefault("tier_code", ""));
        String name = String.valueOf(plan.getOrDefault("plan_name", ""));
        Object fee = plan.get("annual_fee");
        String feeStr = (fee instanceof Number n) ? "₹" + CURRENCY_FMT.format(n.doubleValue()) : "₹0.00";
        Object users = plan.getOrDefault("max_users", 1);
        Object days = plan.getOrDefault("validity_days", 365);
        boolean active = !"false".equalsIgnoreCase(String.valueOf(plan.getOrDefault("is_active", "true")));

        Dialog<Void> dialog = new OwnedDialog<>(tablePlans);
        dialog.setTitle("Subscription Plan & Action Hub — " + name);
        dialog.setHeaderText("Commercial Tier: " + code + " (" + name + ")");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        VBox root = new VBox(14);
        root.setPadding(new Insets(16, 20, 16, 20));
        root.setMinWidth(700);
        root.setPrefWidth(740);

        HBox hero = new HBox(12);
        hero.setAlignment(Pos.CENTER_LEFT);
        hero.getStyleClass().addAll("approved-card", "clients-search-strip");
        hero.setPadding(new Insets(10, 14, 10, 14));

        Label lblName = new Label(name);
        lblName.getStyleClass().addAll("header-title", "metric-label");
        Label lblCode = new Label("Code: " + code);
        lblCode.getStyleClass().addAll("metric-label", "code-label");
        Label lblStatus = new Label(active ? "ACTIVE" : "INACTIVE");
        lblStatus.getStyleClass().addAll("status-badge", active ? "status-positive" : "status-neutral");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        hero.getChildren().addAll(lblName, new Separator(javafx.geometry.Orientation.VERTICAL), lblCode, spacer, lblStatus);

        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(8);
        grid.getStyleClass().add("approved-card");
        grid.setPadding(new Insets(12, 16, 12, 16));

        ColumnConstraints c0 = new ColumnConstraints();
        c0.setMinWidth(140);
        c0.setPrefWidth(155);
        c0.setHgrow(Priority.NEVER);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setMinWidth(140);
        c2.setPrefWidth(155);
        c2.setHgrow(Priority.NEVER);
        ColumnConstraints c3 = new ColumnConstraints();
        c3.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(c0, c1, c2, c3);

        int r = 0;
        grid.add(createFieldLabel("Annual Price:"), 0, r);
        grid.add(createFieldValue(feeStr, "summary-paid"), 1, r);
        grid.add(createFieldLabel("Workstation Seats:"), 2, r);
        grid.add(createFieldValue(users + " Users", "metric-value"), 3, r++);

        grid.add(createFieldLabel("Validity Period:"), 0, r);
        grid.add(createFieldValue(days + " Days", "metric-value"), 1, r);
        grid.add(createFieldLabel("Catalog Status:"), 2, r);
        grid.add(createFieldValue(active ? "Available for Purchase" : "Deactivated / Hidden", active ? "status-positive" : "status-neutral"), 3, r++);

        Label lblActionsHeader = new Label("Plan Management Actions");
        lblActionsHeader.getStyleClass().addAll("metric-label", "header-subtitle");

        GridPane actionsGrid = new GridPane();
        actionsGrid.setHgap(12);
        actionsGrid.setVgap(10);
        for (int i = 0; i < 3; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / 3.0);
            cc.setHgrow(Priority.ALWAYS);
            actionsGrid.getColumnConstraints().add(cc);
        }

        Button btnEdit = createActionButton("Edit Plan & Modules", "edit", "approved-orange-button", () -> { dialog.close(); handleEditPlan(plan); });
        Button btnView = createActionButton("View Full Details", "view", "approved-sky-button", () -> { dialog.close(); showPlanEditDialog(plan, true); });
        Button btnDuplicate = createActionButton("Clone Plan", "copy", "approved-indigo-button", () -> { dialog.close(); handleDuplicatePlan(plan); });
        Button btnToggle = createActionButton(active ? "Deactivate Plan" : "Activate Plan", "refresh", "approved-teal-button", () -> { dialog.close(); handleTogglePlanActive(plan); });
        Button btnDelete = createActionButton("Delete Plan", "delete", "approved-danger-button", () -> { dialog.close(); handleDeletePlan(plan); });

        for (Button b : List.of(btnEdit, btnView, btnDuplicate, btnToggle, btnDelete)) {
            b.setMaxWidth(Double.MAX_VALUE);
            b.setPrefHeight(34);
        }

        actionsGrid.add(btnEdit, 0, 0);
        actionsGrid.add(btnView, 1, 0);
        actionsGrid.add(btnDuplicate, 2, 0);

        actionsGrid.add(btnToggle, 0, 1, 2, 1);
        actionsGrid.add(btnDelete, 2, 1);

        root.getChildren().addAll(hero, grid, lblActionsHeader, actionsGrid);
        dialog.getDialogPane().setContent(root);
        PopupTableWorkspace.prepareDialog(dialog, 740);
        dialog.showAndWait();
    }

    private Label createFieldLabel(String text) {
        Label l = new Label(text);
        l.getStyleClass().addAll("form-field-caption", "inspection-card-caption");
        l.getProperties().put("erp.label.icon.skip", true);
        return l;
    }

    private Label createFieldValue(String text, String semanticClass) {
        String display = text != null && !text.isBlank() ? text : "-";
        Label l = new Label(display);
        l.getStyleClass().addAll("field-value", "inspection-card-value");
        if (semanticClass != null && !semanticClass.isBlank()) {
            l.getStyleClass().add(semanticClass);
        }
        l.getProperties().put("erp.value.icon.skip", true);
        if (!"-".equals(display)) {
            Tooltip tip = new Tooltip(display);
            tip.setShowDelay(javafx.util.Duration.millis(150));
            Tooltip.install(l, tip);
        }
        return l;
    }

    private Button createActionButton(String text, String iconName, Runnable action) {
        return createActionButton(text, iconName, null, action);
    }

    private Button createActionButton(String text, String iconName, String semanticStyle, Runnable action) {
        Button b = new Button(text);
        b.setGraphic(IconFactory.compactIcon(iconName, 13));
        b.getStyleClass().addAll("approved-button", semanticStyle != null && !semanticStyle.isBlank() ? semanticStyle : "approved-secondary-button");
        b.setOnAction(e -> {
            if (action != null) action.run();
        });
        return b;
    }

    private boolean isWorkstationCloudConnected() {
        if (!org.example.config.ConfigManager.isSharedClient()) {
            return false;
        }
        try {
            String url = org.example.config.ConfigManager.getDataApiBaseUrl();
            if (url == null || url.isBlank()) return false;
            URI uri = URI.create(url);
            String host = uri.getHost();
            if (host == null) return false;
            return !(host.equalsIgnoreCase("localhost")
                    || host.equals("127.0.0.1")
                    || host.equals("::1")
                    || host.startsWith("192.168.")
                    || host.startsWith("10.")
                    || (host.startsWith("172.") && isPrivateClassB(host)));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isPrivateClassB(String host) {
        try {
            String[] parts = host.split("\\.");
            if (parts.length >= 2) {
                int second = Integer.parseInt(parts[1]);
                return second >= 16 && second <= 31;
            }
        } catch (Exception ignored) {}
        return false;
    }

    @Override
    public void onScreenShown(boolean reusedFromCache) {
        loadDataAsync();
    }
}