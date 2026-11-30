package org.example.controller;

import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import org.example.api.enquiry.EnquiryApiClient;
import org.example.api.support.SupportApiClient;
import org.example.api.whatsapp.BusinessWhatsappApiClient;
import org.example.config.ConfigManager;
import org.example.navigation.NavigationManager;
import org.example.navigation.ScreenLifecycle;
import org.example.service.EmailService;
import org.example.service.MessageTemplateService;
import org.example.service.PermissionService;
import org.example.service.SessionService;
import org.example.util.*;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Website Enquiries & Client Feedback 2-tab register with modal inspect popup and standardized actions menu. */
public final class EnquiriesController implements ScreenLifecycle {
    @FXML private StackPane pageIcon, searchIconBox, kpiTotalIcon, kpiNewIcon, kpiReviewIcon, kpiQuotedIcon, kpiWonIcon;
    @FXML private TextField txtSearch;
    @FXML private TabPane tabPaneEnquiries;
    @FXML private Tab tabEnquiries, tabFeedback;

    // Tab 1: Enquiries & RFQs
    @FXML private ComboBox<String> cmbType, cmbStatus;
    @FXML private Button btnRefresh, btnReset, btnPrevPage, btnNextPage;
    @FXML private Label lblKpiTotal, lblKpiBreakdown, lblKpiNew, lblKpiReview, lblKpiQuoted, lblKpiWon, lblKpiRating, lblFilteredSummary;
    @FXML private TableView<EnquiryTableRow> table;
    @FXML private TableColumn<EnquiryTableRow, String> colNo, colDate, colType, colClient, colPhone, colDetails, colSource, colStatus, colQuotationNo;
    @FXML private TableColumn<EnquiryTableRow, Void> colActions;

    // Tab 2: Client Feedback & Ratings
    @FXML private ComboBox<String> cmbFeedbackStatus;
    @FXML private Button btnFeedbackReset, btnFeedbackPrevPage, btnFeedbackNextPage;
    @FXML private Label lblFeedbackSummary;
    @FXML private TableView<EnquiryTableRow> feedbackTable;
    @FXML private TableColumn<EnquiryTableRow, String> colFbNo, colFbDate, colFbEndUser, colFbCompany, colFbPhone, colFbEmail, colFbRating, colFbRemarks, colFbSource, colFbStatus;
    @FXML private TableColumn<EnquiryTableRow, Void> colFbActions;

    private final EnquiryApiClient api = new EnquiryApiClient();
    private final SupportApiClient supportApi = new SupportApiClient();
    private final FxDebouncer searchDebouncer = new FxDebouncer(java.time.Duration.ofMillis(280));
    private final RegisterPageState enquiryPageState = new RegisterPageState();
    private final RegisterPageState feedbackPageState = new RegisterPageState();
    private static final int PAGE_SIZE = 25;

    @FXML
    public void initialize() {
        applyIcons();
        RegisterUiSupport.configureHeaderSearch(txtSearch, searchIconBox, "Search ref no, client, company, phone or product...");
        cmbType.getItems().setAll("All RFQs", "CONTACT_RFQ", "PRODUCT_RFQ", "CATALOG_REQUEST");
        cmbType.setValue("All RFQs");
        cmbStatus.getItems().setAll("All", "NEW", "IN_REVIEW", "QUOTED", "WON", "LOST", "SPAM");
        cmbStatus.setValue("All");

        cmbFeedbackStatus.getItems().setAll("All", "NEW", "IN_REVIEW", "WON", "SPAM");
        cmbFeedbackStatus.setValue("All");

        cmbType.valueProperty().addListener((o, a, b) -> { enquiryPageState.reset(); loadEnquiryPage(); });
        cmbStatus.valueProperty().addListener((o, a, b) -> { enquiryPageState.reset(); loadEnquiryPage(); });
        cmbFeedbackStatus.valueProperty().addListener((o, a, b) -> { feedbackPageState.reset(); loadFeedbackPage(); });
        txtSearch.textProperty().addListener((o, a, b) -> {
            enquiryPageState.reset();
            feedbackPageState.reset();
            searchDebouncer.submit(this::loadAllTabs);
        });

        configureEnquiryTable();
        configureFeedbackTable();
        loadAllTabs();
        consumeDeepLinkIfPresent();
    }

    @Override
    public void onScreenShown(boolean reused) {
        if (reused && ScreenRefreshPolicy.shouldRefresh("enquiries", ScreenRefreshPolicy.Mode.WHEN_STALE, java.time.Duration.ofSeconds(30))) {
            loadAllTabs();
        }
        consumeDeepLinkIfPresent();
    }

    private void consumeDeepLinkIfPresent() {
        LinkedRecordContext.Target target = LinkedRecordContext.consume("ENQUIRY");
        if (target == null) return;
        Long id = target.recordId() == null ? null : target.recordId().longValue();
        String ref = target.documentNo() == null ? "" : target.documentNo().trim();
        UiTaskExecutor.submitLatest("enquiry-deeplink-open", () -> {
            if (id != null && id > 0) return api.detail(id);
            if (!ref.isBlank()) return api.byNumber(ref);
            return null;
        }, detail -> {
            if (detail != null && detail.enquiry() != null) {
                EnquiryApiClient.EnquiryRow row = detail.enquiry();
                if (tabPaneEnquiries != null) {
                    tabPaneEnquiries.getSelectionModel().select("FEEDBACK".equalsIgnoreCase(row.enquiryType()) ? tabFeedback : tabEnquiries);
                }
                showEnquiryDetailsDialog(row);
            }
        }, err -> System.err.println("Enquiry deep link failed: " + err.getMessage()));
    }

    private void applyIcons() {
        if (pageIcon != null) pageIcon.getChildren().setAll(IconFactory.icon("communication", 22));
        if (kpiTotalIcon != null) kpiTotalIcon.getChildren().setAll(IconFactory.icon("document", 20));
        if (kpiNewIcon != null) kpiNewIcon.getChildren().setAll(IconFactory.icon("notification", 20));
        if (kpiReviewIcon != null) kpiReviewIcon.getChildren().setAll(IconFactory.icon("view", 20));
        if (kpiQuotedIcon != null) kpiQuotedIcon.getChildren().setAll(IconFactory.icon("quotation", 20));
        if (kpiWonIcon != null) kpiWonIcon.getChildren().setAll(IconFactory.icon("complete", 20));
        if (btnRefresh != null) UiActionIcons.apply(btnRefresh, "refresh", "Refresh enquiries and feedback");
        if (btnReset != null) UiActionIcons.apply(btnReset, "reset", "Reset enquiry filters");
        if (btnFeedbackReset != null) UiActionIcons.apply(btnFeedbackReset, "reset", "Reset feedback filters");
        if (tabEnquiries != null) tabEnquiries.setGraphic(IconFactory.compactIcon("quotation", 14));
        if (tabFeedback != null) tabFeedback.setGraphic(IconFactory.compactIcon("favorite", 14));
    }

    private void configureEnquiryTable() {
        colNo.setCellValueFactory(v -> v.getValue().enquiryNo);
        colDate.setCellValueFactory(v -> v.getValue().dateDisplay);
        colType.setCellValueFactory(v -> v.getValue().type);
        colClient.setCellValueFactory(v -> v.getValue().client);
        colPhone.setCellValueFactory(v -> v.getValue().phone);
        colDetails.setCellValueFactory(v -> v.getValue().details);
        colSource.setCellValueFactory(v -> v.getValue().source);
        colStatus.setCellValueFactory(v -> v.getValue().status);
        colQuotationNo.setCellValueFactory(v -> v.getValue().quotationNo);

        colNo.setCellFactory(c -> styledCell("erp-table-value-colour-blue"));
        colClient.setCellFactory(c -> styledCell("erp-table-value-colour-indigo"));
        colSource.setCellFactory(c -> sourceCell());
        colStatus.setCellFactory(c -> statusCell());
        colType.setCellFactory(c -> typeCell());
        colQuotationNo.setCellFactory(c -> linkedQuotationCell());

        colActions.setCellFactory(col -> buildActionCell(true));

        table.setRowFactory(tv -> {
            TableRow<EnquiryTableRow> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && !row.isEmpty()
                        && !RegisterUiSupport.isInteractiveTableTarget(e.getPickResult().getIntersectedNode(), row)) {
                    table.getSelectionModel().select(row.getItem());
                    showEnquiryDetailsDialog(row.getItem().dto);
                }
            });
            return row;
        });

        IconFactory.applyTableHeaderIcon(colNo, "reference");
        IconFactory.applyTableHeaderIcon(colDate, "calendar");
        IconFactory.applyTableHeaderIcon(colType, "category");
        IconFactory.applyTableHeaderIcon(colClient, "customer");
        IconFactory.applyTableHeaderIcon(colPhone, "phone");
        IconFactory.applyTableHeaderIcon(colDetails, "notes");
        IconFactory.applyTableHeaderIcon(colSource, "source");
        IconFactory.applyTableHeaderIcon(colStatus, "document");
        IconFactory.applyTableHeaderIcon(colQuotationNo, "quotation");
        IconFactory.applyTableHeaderIcon(colActions, "actions");

        DynamicTableLayoutManager.install(table);
        ProfessionalUiEnhancer.refreshTableDecorations(table);
    }

    private void configureFeedbackTable() {
        colFbNo.setCellValueFactory(v -> v.getValue().enquiryNo);
        colFbDate.setCellValueFactory(v -> v.getValue().dateDisplay);
        colFbEndUser.setCellValueFactory(v -> v.getValue().endUser);
        colFbCompany.setCellValueFactory(v -> v.getValue().company);
        colFbPhone.setCellValueFactory(v -> v.getValue().phone);
        colFbEmail.setCellValueFactory(v -> v.getValue().email);
        colFbRating.setCellValueFactory(v -> v.getValue().ratingDisplay);
        colFbRemarks.setCellValueFactory(v -> v.getValue().feedbackNotes);
        colFbSource.setCellValueFactory(v -> v.getValue().source);
        colFbStatus.setCellValueFactory(v -> v.getValue().status);

        colFbNo.setCellFactory(c -> styledCell("erp-table-value-colour-blue"));
        colFbEndUser.setCellFactory(c -> styledCell("erp-table-value-colour-indigo"));
        colFbCompany.setCellFactory(c -> styledCell("erp-table-value-colour-purple"));
        colFbRating.setCellFactory(c -> ratingCell());
        colFbStatus.setCellFactory(c -> statusCell());

        colFbActions.setCellFactory(col -> buildActionCell(false));

        feedbackTable.setRowFactory(tv -> {
            TableRow<EnquiryTableRow> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && !row.isEmpty()
                        && !RegisterUiSupport.isInteractiveTableTarget(e.getPickResult().getIntersectedNode(), row)) {
                    feedbackTable.getSelectionModel().select(row.getItem());
                    showEnquiryDetailsDialog(row.getItem().dto);
                }
            });
            return row;
        });

        IconFactory.applyTableHeaderIcon(colFbNo, "reference");
        IconFactory.applyTableHeaderIcon(colFbDate, "calendar");
        IconFactory.applyTableHeaderIcon(colFbEndUser, "user");
        IconFactory.applyTableHeaderIcon(colFbCompany, "customer");
        IconFactory.applyTableHeaderIcon(colFbPhone, "phone");
        IconFactory.applyTableHeaderIcon(colFbEmail, "email");
        IconFactory.applyTableHeaderIcon(colFbRating, "favorite");
        IconFactory.applyTableHeaderIcon(colFbRemarks, "notes");
        IconFactory.applyTableHeaderIcon(colFbSource, "source");
        IconFactory.applyTableHeaderIcon(colFbStatus, "status");
        IconFactory.applyTableHeaderIcon(colFbActions, "actions");

        DynamicTableLayoutManager.install(feedbackTable);
        ProfessionalUiEnhancer.refreshTableDecorations(feedbackTable);
    }

    private TableCell<EnquiryTableRow, Void> buildActionCell(boolean includeQuotation) {
        return new TableCell<>() {
            private final MenuButton menu = createActionMenu();
            {
                Node ownerRef = includeQuotation ? table : feedbackTable;
                menu.getItems().add(menuItem("View Details", "view", () -> {
                    EnquiryTableRow row = getTableRow() == null ? null : getTableRow().getItem();
                    if (row != null) showEnquiryDetailsDialog(row.dto);
                }));
                if (includeQuotation) {
                    menu.getItems().add(menuItem("Convert to Quotation", "quotation", () -> {
                        EnquiryTableRow row = getTableRow() == null ? null : getTableRow().getItem();
                        if (row != null) convertToQuotation(row.dto);
                    }));
                }
                menu.getItems().addAll(
                        menuItem("Update Status", "edit", () -> {
                            EnquiryTableRow row = getTableRow() == null ? null : getTableRow().getItem();
                            if (row != null) openQuickStatusDialog(row.dto);
                        }),
                        new SeparatorMenuItem(),
                        menuItem("Send WhatsApp", "whatsapp", () -> {
                            EnquiryTableRow row = getTableRow() == null ? null : getTableRow().getItem();
                            if (row != null) openWhatsApp(ownerRef, row.dto, null);
                        }),
                        menuItem("Send Email", "email", () -> {
                            EnquiryTableRow row = getTableRow() == null ? null : getTableRow().getItem();
                            if (row != null) openEmail(ownerRef, row.dto, null);
                        }),
                        menuItem("Copy Reference", "copy", () -> {
                            EnquiryTableRow row = getTableRow() == null ? null : getTableRow().getItem();
                            if (row != null) copyReference(row.dto);
                        })
                );
            }
            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : menu);
            }
        };
    }

    private TableCell<EnquiryTableRow, String> linkedQuotationCell() {
        return new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("erp-table-link-cell", "erp-table-value-colour-blue");
                setCursor(javafx.scene.Cursor.DEFAULT);
                setTooltip(null);
                setOnMouseClicked(null);
                if (empty || item == null || item.isBlank() || "-".equals(item)) {
                    setText(empty ? null : "-");
                    return;
                }
                setText(item);
                getStyleClass().addAll("erp-table-link-cell", "erp-table-value-colour-blue");
                setCursor(javafx.scene.Cursor.HAND);
                setTooltip(new Tooltip("Click to open Quotation " + item));
                setOnMouseClicked(e -> {
                    EnquiryTableRow row = getTableRow() == null ? null : getTableRow().getItem();
                    if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && row != null && row.dto != null) {
                        e.consume();
                        openLinkedQuotation(row.dto);
                    }
                });
            }
        };
    }

    private MenuButton createActionMenu() {
        MenuButton m = new MenuButton("Actions");
        m.setGraphic(IconFactory.compactIcon("actions", 14));
        m.setContentDisplay(ContentDisplay.LEFT);
        m.setGraphicTextGap(6);
        m.getStyleClass().setAll("table-action-menu", "approved-row-action");
        IconFactory.decorateActionMenu(m);
        return m;
    }

    private MenuItem menuItem(String text, String icon, Runnable action) {
        MenuItem item = new MenuItem(text, IconFactory.compactIcon(icon, 14));
        item.setOnAction(e -> action.run());
        return item;
    }

    private TableCell<EnquiryTableRow, String> styledCell(String styleClass) {
        return new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    getStyleClass().remove(styleClass);
                } else {
                    setText(item);
                    if (!getStyleClass().contains(styleClass)) getStyleClass().add(styleClass);
                }
            }
        };
    }

    private TableCell<EnquiryTableRow, String> statusCell() {
        return new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("pill-success", "pill-warning", "pill-danger", "pill-neutral");
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    return;
                }
                setText(item);
                String up = item.toUpperCase(Locale.ROOT);
                if ("QUOTED".equals(up) || "WON".equals(up)) getStyleClass().add("pill-success");
                else if ("NEW".equals(up) || "IN_REVIEW".equals(up)) getStyleClass().add("pill-warning");
                else if ("SPAM".equals(up) || "LOST".equals(up)) getStyleClass().add("pill-danger");
                else getStyleClass().add("pill-neutral");
            }
        };
    }

    private TableCell<EnquiryTableRow, String> typeCell() {
        return new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("pill-success", "pill-warning", "pill-danger", "pill-neutral");
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    return;
                }
                setText(item.replace('_', ' '));
                getStyleClass().add("FEEDBACK".equalsIgnoreCase(item) ? "pill-neutral" : "pill-warning");
            }
        };
    }

    private TableCell<EnquiryTableRow, String> sourceCell() {
        return new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("pill-success", "pill-warning", "pill-danger", "pill-neutral");
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    return;
                }
                setText(item);
                if (item.contains("WhatsApp")) getStyleClass().add("pill-success");
            }
        };
    }

    private TableCell<EnquiryTableRow, String> ratingCell() {
        return new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("pill-success", "pill-warning", "pill-danger", "pill-neutral");
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    return;
                }
                setText(item);
                if (item.startsWith("5") || item.startsWith("4")) getStyleClass().add("pill-success");
                else if (item.startsWith("3")) getStyleClass().add("pill-warning");
                else getStyleClass().add("pill-danger");
            }
        };
    }

    @FXML
    public void refresh() {
        loadAllTabs();
    }

    @FXML
    private void resetFilters() {
        txtSearch.clear();
        cmbType.setValue("All RFQs");
        cmbStatus.setValue("All");
        enquiryPageState.reset();
        loadEnquiryPage();
    }

    @FXML
    private void resetFeedbackFilters() {
        txtSearch.clear();
        cmbFeedbackStatus.setValue("All");
        feedbackPageState.reset();
        loadFeedbackPage();
    }

    @FXML
    private void previousPage() {
        if (enquiryPageState.previous()) loadEnquiryPage();
    }

    @FXML
    private void nextPage() {
        if (enquiryPageState.next()) loadEnquiryPage();
    }

    @FXML
    private void previousFeedbackPage() {
        if (feedbackPageState.previous()) loadFeedbackPage();
    }

    @FXML
    private void nextFeedbackPage() {
        if (feedbackPageState.next()) loadFeedbackPage();
    }

    private void loadAllTabs() {
        loadEnquiryPage();
        loadFeedbackPage();
    }

    private void loadEnquiryPage() {
        String q = safe(txtSearch.getText()).trim();
        String rawType = safe(cmbType.getValue());
        String type = (rawType.isBlank() || "All RFQs".equalsIgnoreCase(rawType)) ? "RFQ_ALL" : rawType;
        String status = safe(cmbStatus.getValue());
        int pageIdx = enquiryPageState.currentPage();

        UiTaskExecutor.submitLatest("enquiries-page-load", () -> api.page(pageIdx, PAGE_SIZE, q, type, status), res -> {
            ScreenRefreshPolicy.markRefreshed("enquiries");
            List<EnquiryTableRow> rows = res.rows() == null ? List.of() : res.rows().stream().map(EnquiryTableRow::new).toList();
            table.getItems().setAll(rows);
            enquiryPageState.apply(res.page(), res.totalPages(), res.totalRows());
            updateMetrics(res.metrics());
            RegisterUiSupport.updatePageNavigation(enquiryPageState, btnPrevPage, btnNextPage);
            if (lblFilteredSummary != null) {
                lblFilteredSummary.setText(enquiryPageState.rangeWithPageText(PAGE_SIZE, rows.size(), "enquiries"));
            }
        }, err -> AppDialogService.error(table, "Load Failed", "Could not load website enquiries", safe(err.getMessage())));
    }

    private void loadFeedbackPage() {
        String q = safe(txtSearch.getText()).trim();
        String status = safe(cmbFeedbackStatus.getValue());
        int pageIdx = feedbackPageState.currentPage();

        UiTaskExecutor.submitLatest("enquiries-feedback-load", () -> api.page(pageIdx, PAGE_SIZE, q, "FEEDBACK", status), res -> {
            List<EnquiryTableRow> rows = res.rows() == null ? List.of() : res.rows().stream().map(EnquiryTableRow::new).toList();
            feedbackTable.getItems().setAll(rows);
            feedbackPageState.apply(res.page(), res.totalPages(), res.totalRows());
            RegisterUiSupport.updatePageNavigation(feedbackPageState, btnFeedbackPrevPage, btnFeedbackNextPage);
            if (lblFeedbackSummary != null) {
                lblFeedbackSummary.setText(feedbackPageState.rangeWithPageText(PAGE_SIZE, rows.size(), "feedback entries"));
            }
        }, err -> AppDialogService.error(feedbackTable, "Load Failed", "Could not load client feedback", safe(err.getMessage())));
    }

    private void updateMetrics(EnquiryApiClient.Metrics m) {
        if (m == null) return;
        lblKpiTotal.setText(String.valueOf(m.totalCount()));
        lblKpiBreakdown.setText(m.rfqCount() + " RFQ / " + m.feedbackCount() + " Feedback");
        lblKpiNew.setText(String.valueOf(m.newCount()));
        lblKpiReview.setText(String.valueOf(m.inReviewCount()));
        lblKpiQuoted.setText(String.valueOf(m.quotedCount()));
        lblKpiWon.setText(String.valueOf(m.wonCount()));
        lblKpiRating.setText(m.averageRating() > 0 ? String.format(Locale.ENGLISH, "Avg Rating: %.1f / 5", m.averageRating()) : "Avg Rating: -");
    }

    /** Rule 12 ~90% Screen Sales-Style Modal Dialog for Inspecting & Managing Enquiry or Feedback. */
    public void showEnquiryDetailsDialog(EnquiryApiClient.EnquiryRow e) {
        if (e == null) return;
        boolean isFeedback = "FEEDBACK".equalsIgnoreCase(e.enquiryType());
        Node owner = isFeedback && feedbackTable != null ? feedbackTable : table;
        EnquiryDocumentInspectionDialog.show(owner, e, api, new EnquiryDocumentInspectionDialog.Actions(
                (status, priority, notes) -> saveStatusUpdate(e, status, priority, notes),
                (status, priority, notes) -> saveAndConvert(e, status, priority, notes),
                () -> openLinkedQuotation(e),
                (dialogOwner, afterSend) -> openWhatsApp(dialogOwner, e, afterSend),
                (dialogOwner, afterSend) -> openEmail(dialogOwner, e, afterSend)
        ));
    }

    private void openQuickStatusDialog(EnquiryApiClient.EnquiryRow e) {
        if (e == null) return;
        ComboBox<String> cmb = new ComboBox<>();
        cmb.getItems().setAll("NEW", "IN_REVIEW", "QUOTED", "WON", "LOST", "SPAM");
        cmb.setValue(safe(e.status()).isBlank() ? "NEW" : e.status());
        cmb.getStyleClass().add("approved-input");

        VBox box = new VBox(10, new Label("Select New Status for " + e.enquiryNo() + ":"), cmb);
        box.setPadding(new Insets(10));
        ButtonType btnOk = new ButtonType("Update Status", ButtonBar.ButtonData.OK_DONE);
        ButtonType btnCancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);

        var choice = AppDialogService.workspace(table, "confirmation", "Update Status", e.enquiryNo(), "", box, 400, 200, btnOk, btnCancel);
        if (choice.isPresent() && choice.get() == btnOk && cmb.getValue() != null) {
            saveStatusUpdate(e, cmb.getValue(), e.priority(), e.internalNotes());
        }
    }

    private void saveStatusUpdate(EnquiryApiClient.EnquiryRow current, String status, String priority, String notes) {
        var req = new EnquiryApiClient.StatusUpdateRequest(
                status, priority, notes, "Updated from Desktop Enquiries", current.assignedUserId(), current.rowVersion());
        UiTaskExecutor.submitAction("enquiry-status-save", () -> api.updateStatus(current.id(), req), updated -> {
            loadAllTabs();
            AppDialogService.success(table, "Status Updated", updated.enquiryNo() + " status is now " + updated.status());
        }, err -> AppDialogService.error(table, "Update Failed", "Could not update record status", safe(err.getMessage())));
    }

    private void saveAndConvert(EnquiryApiClient.EnquiryRow current, String status, String priority, String notes) {
        var req = new EnquiryApiClient.StatusUpdateRequest(
                status, priority, notes, "Saved before Quotation conversion", current.assignedUserId(), current.rowVersion());
        UiTaskExecutor.submitAction("enquiry-status-save-pre-convert", () -> api.updateStatus(current.id(), req),
                this::convertToQuotation, err -> convertToQuotation(current));
    }

    private void convertToQuotation(EnquiryApiClient.EnquiryRow current) {
        if (current == null) return;
        if (!PermissionService.allowed("QUOTATION.CREATE")) {
            AppDialogService.error(table, "Permission Denied", "Action Not Allowed", "You do not have permission to create Quotations.");
            return;
        }
        if (!safe(current.convertedQuotationNo()).isBlank()) {
            ButtonType choice = new OwnedAlert(
                    Alert.AlertType.CONFIRMATION,
                    "This enquiry is already linked to Quotation " + current.convertedQuotationNo() + ". Open existing Quotation?",
                    ButtonType.YES, ButtonType.NO).showAndWait().orElse(ButtonType.NO);
            if (choice == ButtonType.YES) {
                openLinkedQuotation(current);
            }
            return;
        }
        UiTaskExecutor.submitAction("enquiry-customer-match", () -> api.customerMatch(current.id()), match -> {
            if (match.exactMatch() != null) {
                if (match.exactMatch().enquiryOnly()) {
                    completeEnquiryCustomerBeforeQuotation(current, match.exactMatch().id(), match.exactMatch().name());
                    return;
                }
                prepareAndOpenQuotation(current.id(), new EnquiryApiClient.PrepareQuotationRequest(
                        match.exactMatch().id(), false, null, null, null, null, null));
                return;
            }
            EnquiryApiClient.PrepareQuotationRequest confirmed = showCustomerResolutionDialog(current, match);
            if (confirmed != null) {
                if (confirmed.partyId() != null && !Boolean.TRUE.equals(confirmed.createNew())) {
                    boolean needsCompletion = match.candidates() != null && match.candidates().stream()
                            .anyMatch(c -> c.id() == confirmed.partyId() && c.enquiryOnly());
                    if (needsCompletion) {
                        completeEnquiryCustomerBeforeQuotation(current, confirmed.partyId(), current.convertedPartyName());
                        return;
                    }
                }
                prepareAndOpenQuotation(current.id(), confirmed);
            }
        }, err -> AppDialogService.error(table, "Conversion Failed", "Could not check Customer Master", safe(err.getMessage())));
    }

    private void completeEnquiryCustomerBeforeQuotation(EnquiryApiClient.EnquiryRow enquiry, int customerId, String displayName) {
        UiTaskExecutor.submitAction(
                "enquiry-load-provisional-customer",
                () -> {
                    org.example.service.ReferenceDataCache.invalidate("PARTY:CUSTOMER");
                    return new org.example.service.PartyService().getByType("CUSTOMER").stream()
                            .filter(p -> p.getId() == customerId)
                            .findFirst()
                            .orElse(null);
                },
                existingParty -> {
                    if (existingParty == null) {
                        AppDialogService.error(table, "Customer Not Found", "Missing Customer",
                                "Could not load Customer '" + safe(displayName) + "' from Customer Master.");
                        return;
                    }
                    AppDialogService.warning(table,
                            "Complete Full Customer Profile Required",
                            "Enquiry Profile (GSTIN Missing)",
                            "'" + existingParty.getName() + "' was auto-created from this Enquiry with Enquiry Flag ON.\n\n"
                                    + "Enter a valid GSTIN and complete full Customer details to create a Quotation.");
                    Optional<org.example.model.Party> updated = PartyDialog.show(table, "CUSTOMER", existingParty);
                    if (updated.isPresent() && !updated.get().isEnquiryOnly() && !safe(updated.get().getGstin()).isBlank()) {
                        prepareAndOpenQuotation(enquiry.id(), new EnquiryApiClient.PrepareQuotationRequest(
                                updated.get().getId(), false, null, null, null, null, null, updated.get().getGstin()));
                    } else if (updated.isPresent()) {
                        AppDialogService.warning(table,
                                "Quotation Blocked",
                                "Customer Profile Incomplete",
                                "Quotation creation remains locked until valid GSTIN is saved and Enquiry Flag is turned off.");
                    }
                },
                err -> AppDialogService.error(table, "Load Failed", "Could not open Customer profile", safe(err.getMessage())));
    }

    private void prepareAndOpenQuotation(long enquiryId, EnquiryApiClient.PrepareQuotationRequest req) {
        UiTaskExecutor.submitAction("enquiry-prepare-quotation", () -> api.prepareQuotation(enquiryId, req), prep -> {
            QuotationEditorContext.openFromEnquiry(
                    prep.enquiryId(), prep.enquiryNo(), prep.customerId(), prep.customerName(), prep.suggestedSource(), prep.suggestedRemarks());
            NavigationManager.getInstance().loadPage("/fxml/pages/QuotationEditor.fxml");
        }, err -> AppDialogService.error(table, "Conversion Failed", "Could not prepare Quotation", safe(err.getMessage())));
    }

    private EnquiryApiClient.PrepareQuotationRequest showCustomerResolutionDialog(
            EnquiryApiClient.EnquiryRow enquiry,
            EnquiryApiClient.CustomerMatchResponse match) {
        List<EnquiryApiClient.CustomerCandidate> candidates = match.candidates() == null ? List.of() : match.candidates();
        if (candidates.isEmpty()) {
            try {
                candidates = new org.example.service.PartyService().getByType("CUSTOMER").stream()
                        .filter(org.example.model.Party::isActive)
                        .map(p -> new EnquiryApiClient.CustomerCandidate(
                                p.getId(), safe(p.getPartyCode()), safe(p.getName()), safe(p.getContactPerson()),
                                safe(p.getPhone()), safe(p.getEmail()), p.isActive(), "", safe(p.getGstin()), p.isEnquiryOnly()))
                        .toList();
            } catch (Exception ignored) {}
        }
        List<EnquiryApiClient.CustomerCandidate> flagged = candidates.stream()
                .filter(c -> c.matchReason() != null && !c.matchReason().isBlank())
                .toList();

        String infoText = flagged.isEmpty()
                ? "No existing Customer in Customer Master matched this enquiry's Email, Phone, or Company Name."
                : "Close or inactive match(es) found (" + flagged.stream()
                        .map(c -> c.name() + " [" + c.matchReason() + "]")
                        .limit(2).reduce((a, b) -> a + ", " + b).orElse("")
                        + "). Review before creating a new Customer.";
        Label lblBanner = new Label(infoText);
        lblBanner.setWrapText(true);
        lblBanner.getStyleClass().add("erp-text-warning");

        ToggleGroup group = new ToggleGroup();
        RadioButton rbExisting = new RadioButton("Link Existing Customer from Customer Master");
        rbExisting.setToggleGroup(group);
        rbExisting.setDisable(candidates.isEmpty());

        ComboBox<EnquiryApiClient.CustomerCandidate> cmbExisting = new ComboBox<>();
        cmbExisting.getItems().setAll(candidates);
        cmbExisting.getStyleClass().add("approved-input");
        cmbExisting.setMaxWidth(Double.MAX_VALUE);
        javafx.util.StringConverter<EnquiryApiClient.CustomerCandidate> customerCandidateConverter = new javafx.util.StringConverter<>() {
            @Override
            public String toString(EnquiryApiClient.CustomerCandidate c) {
                if (c == null) return "";
                StringBuilder sb = new StringBuilder();
                if (c.code() != null && !c.code().isBlank()) sb.append(c.code()).append(" — ");
                sb.append(c.name());
                if (c.phone() != null && !c.phone().isBlank()) sb.append(" • ").append(c.phone());
                if (c.enquiryOnly()) sb.append(" [ENQUIRY • NO GSTIN]");
                if (c.matchReason() != null && !c.matchReason().isBlank()) sb.append(" [").append(c.matchReason()).append("]");
                if (!c.active()) sb.append(" (INACTIVE)");
                return sb.toString();
            }
            @Override
            public EnquiryApiClient.CustomerCandidate fromString(String s) {
                if (s == null || s.isBlank()) return null;
                String trimmed = s.trim();
                String lower = trimmed.toLowerCase(Locale.ROOT);
                for (EnquiryApiClient.CustomerCandidate c : cmbExisting.getItems()) {
                    if (c == null) continue;
                    String display = toString(c);
                    if (display.equalsIgnoreCase(trimmed)) return c;
                    if (c.code() != null && c.code().equalsIgnoreCase(trimmed)) return c;
                    if (c.name() != null && c.name().equalsIgnoreCase(trimmed)) return c;
                }
                for (EnquiryApiClient.CustomerCandidate c : cmbExisting.getItems()) {
                    if (c == null) continue;
                    if (toString(c).toLowerCase(Locale.ROOT).contains(lower)) return c;
                    if (c.phone() != null && c.phone().contains(trimmed)) return c;
                }
                return cmbExisting.getValue();
            }
        };
        cmbExisting.setConverter(customerCandidateConverter);
        SearchableComboBoxHelper.makeSearchable(cmbExisting, customerCandidateConverter::toString);
        cmbExisting.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(EnquiryApiClient.CustomerCandidate item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : customerCandidateConverter.toString(item));
            }
        });
        cmbExisting.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(EnquiryApiClient.CustomerCandidate item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : customerCandidateConverter.toString(item));
            }
        });
        if (!flagged.isEmpty()) {
            cmbExisting.setValue(flagged.getFirst());
            rbExisting.setSelected(true);
        } else if (!candidates.isEmpty()) {
            cmbExisting.setValue(candidates.getFirst());
        }

        RadioButton rbCreate = new RadioButton("Create New Customer in Customer Master & Convert");
        rbCreate.setToggleGroup(group);
        if (flagged.isEmpty()) rbCreate.setSelected(true);

        TextField txtName = new TextField(safe(match.suggestedName()));
        txtName.setPromptText("Company or Customer Name *");
        txtName.getStyleClass().add("approved-input");

        TextField txtContact = new TextField(safe(match.suggestedContactPerson()));
        txtContact.setPromptText("Contact Person / End User");
        txtContact.getStyleClass().add("approved-input");

        TextField txtPhone = new TextField(safe(match.suggestedPhone()));
        txtPhone.setPromptText("Mobile / Phone");
        txtPhone.getStyleClass().add("approved-input");

        TextField txtEmail = new TextField(safe(match.suggestedEmail()));
        txtEmail.setPromptText("Email Address");
        txtEmail.getStyleClass().add("approved-input");

        TextField txtGstin = new TextField();
        txtGstin.setPromptText("15-character GSTIN * (required for Quotation)");
        txtGstin.getStyleClass().add("approved-input");

        TextField txtAddress = new TextField(safe(match.suggestedAddress()));
        txtAddress.setPromptText("City / State / Address");
        txtAddress.getStyleClass().add("approved-input");

        GridPane newCustGrid = new GridPane();
        newCustGrid.setHgap(10);
        newCustGrid.setVgap(8);
        newCustGrid.addRow(0, new Label("Customer Name *:"), txtName);
        newCustGrid.addRow(1, new Label("GSTIN *:"), txtGstin);
        newCustGrid.addRow(2, new Label("Contact Person:"), txtContact);
        newCustGrid.addRow(3, new Label("Mobile / Phone:"), txtPhone);
        newCustGrid.addRow(4, new Label("Email:"), txtEmail);
        newCustGrid.addRow(5, new Label("City / Address:"), txtAddress);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setMinWidth(Region.USE_PREF_SIZE);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setHgrow(Priority.ALWAYS);
        newCustGrid.getColumnConstraints().addAll(c1, c2);

        cmbExisting.disableProperty().bind(rbExisting.selectedProperty().not());
        newCustGrid.disableProperty().bind(rbCreate.selectedProperty().not());

        VBox content = new VBox(12, lblBanner, rbExisting, cmbExisting, new Separator(), rbCreate, newCustGrid);
        content.setPadding(new Insets(8));

        ButtonType btnContinue = new ButtonType("Confirm & Open Quotation", ButtonBar.ButtonData.OK_DONE);
        ButtonType btnCancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);

        var res = AppDialogService.workspace(
                table,
                "customer",
                "Customer Not Matched — Confirm Action",
                "Enquiry " + safe(enquiry.enquiryNo()) + " (" + firstNonBlank(enquiry.companyName(), enquiry.fullName()) + ")",
                "",
                content,
                600,
                470,
                btnContinue,
                btnCancel);
        if (res.isEmpty() || res.get() != btnContinue) return null;

        if (rbExisting.isSelected()) {
            EnquiryApiClient.CustomerCandidate picked = cmbExisting.getValue();
            if (picked == null) {
                AppDialogService.warning(table, "Customer Required", "Select Customer", "Please choose an existing Customer or switch to Create New Customer.");
                return null;
            }
            if (!picked.active()) {
                AppDialogService.warning(table, "Inactive Customer", "Customer Is Inactive", picked.name() + " is currently INACTIVE. Reactivate it in Customer Master or create a new Customer.");
                return null;
            }
            return new EnquiryApiClient.PrepareQuotationRequest(picked.id(), false, null, null, null, null, null);
        }

        String nameVal = safe(txtName.getText()).trim();
        if (nameVal.isBlank()) {
            AppDialogService.warning(table, "Customer Name Required", "Validation", "Please enter a Customer / Company Name.");
            return null;
        }
        String gstinVal = safe(txtGstin.getText()).trim().toUpperCase(Locale.ROOT);
        if (gstinVal.isBlank()) {
            AppDialogService.warning(table, "GSTIN Required", "Full Customer Required", "Please enter a valid 15-character GSTIN to create a full Customer before Quotation.");
            return null;
        }
        var gstCheck = org.example.shared.statutory.GstinValidator.validate(gstinVal);
        if (!gstCheck.valid()) {
            AppDialogService.warning(table, "Invalid GSTIN", "Validation", gstCheck.message());
            return null;
        }
        return new EnquiryApiClient.PrepareQuotationRequest(
                null, true, nameVal, safe(txtContact.getText()).trim(),
                safe(txtPhone.getText()).trim(), safe(txtEmail.getText()).trim(), safe(txtAddress.getText()).trim(), gstinVal);
    }

    private void openLinkedQuotation(EnquiryApiClient.EnquiryRow e) {
        if (e == null || (e.convertedQuotationId() == null && safe(e.convertedQuotationNo()).isBlank())) {
            AppDialogService.info(table, "No Quotation Linked", "Not Converted", "This enquiry has not been converted to a Quotation yet.");
            return;
        }
        LinkedRecordContext.open("QUOTATION", e.convertedQuotationId(), safe(e.convertedQuotationNo()), "VIEW", "Enquiry " + safe(e.enquiryNo()));
        NavigationManager.getInstance().loadPage("/fxml/pages/Quotations.fxml");
    }

    private void openWhatsApp(Node ownerNode, EnquiryApiClient.EnquiryRow e, Runnable onAfterSend) {
        if (e == null) return;
        boolean isFeedback = "FEEDBACK".equalsIgnoreCase(e.enquiryType());
        Node owner = ownerNode != null ? ownerNode : (isFeedback && feedbackTable != null ? feedbackTable : table);
        String companyName = firstNonBlank(ConfigManager.get("company.name", ""), "our team");
        String docLabel = isFeedback ? "Client Feedback" : "Website Enquiry";
        String clientName = firstNonBlank(e.fullName(), "Client");
        String message = isFeedback
                ? "Dear " + clientName + ", thank you for sharing your "
                        + (e.rating() != null && e.rating() > 0 ? e.rating() + "/5 " : "")
                        + "feedback with " + companyName + " (Ref: " + safe(e.enquiryNo()) + "). We appreciate your valuable input."
                : "Hello " + clientName + ", thank you for contacting " + companyName
                        + " regarding " + firstNonBlank(e.productSeries(), "industrial valves")
                        + " (Ref: " + safe(e.enquiryNo()) + "). Our engineering desk is reviewing your requirement.";

        var draft = new WhatsappTransmissionDialog.WhatsappDraft(
                "Transmit " + docLabel + " via WhatsApp",
                "Direct delivery via WhatsApp Business Engine to client mobile number",
                docLabel,
                safe(e.enquiryNo()),
                safe(e.phone()).trim(),
                message,
                null,
                "Sending via: " + ConfigManager.get("whatsapp.channel.default_name", "Primary Company WhatsApp")
        );

        Optional<WhatsappTransmissionDialog.WhatsappTransmissionResult> opt = WhatsappTransmissionDialog.show(owner, draft);
        if (opt.isEmpty()) return;
        WhatsappTransmissionDialog.WhatsappTransmissionResult result = opt.get();

        LiveOperationDialog.run(owner, "Sending WhatsApp Message", "whatsapp", "Connecting to WhatsApp Business Engine...", reporter -> {
            var wahaApi = new BusinessWhatsappApiClient();
            List<String> phones = Arrays.stream(result.recipientPhone().split("[;,]"))
                    .map(String::trim).filter(s -> !s.isBlank()).distinct().toList();
            String targetPhones = String.join(", ", phones);
            reporter.stage(1, 3, "Validating " + phones.size() + " recipient(s)...");
            reporter.stage(2, 3, "Transmitting " + docLabel.toLowerCase(Locale.ROOT) + " message via WhatsApp...");
            var sendResp = wahaApi.sendText(new BusinessWhatsappApiClient.TextSendRequest(
                    targetPhones, result.message(), null));
            logEnquiryCommunication(e, "WHATSAPP", targetPhones, docLabel + " " + safe(e.enquiryNo()),
                    sendResp.success() ? "SENT" : "FAILED", sendResp.success() ? null : sendResp.message());
            if (!sendResp.success()) throw new IllegalStateException(sendResp.message());
            reporter.stage(3, 3, "Dispatched via WhatsApp to " + phones.size() + " recipient(s)");
        }, () -> {
            loadAllTabs();
            if (onAfterSend != null) onAfterSend.run();
            AppDialogService.success(owner, "WhatsApp Sent", docLabel + " " + safe(e.enquiryNo()) + " sent successfully via WhatsApp.");
        }, failure -> {
            loadAllTabs();
            if (onAfterSend != null) onAfterSend.run();
            AppDialogService.error(owner, "WhatsApp Delivery Failed", "Could not send WhatsApp message", safe(failure.getMessage()));
        });
    }

    private void openEmail(Node ownerNode, EnquiryApiClient.EnquiryRow e, Runnable onAfterSend) {
        if (e == null) return;
        boolean isFeedback = "FEEDBACK".equalsIgnoreCase(e.enquiryType());
        Node owner = ownerNode != null ? ownerNode : (isFeedback && feedbackTable != null ? feedbackTable : table);
        String companyName = firstNonBlank(ConfigManager.get("company.name", ""), "Your Organization");
        String docLabel = isFeedback ? "Client Feedback" : "Website Enquiry";
        String clientName = firstNonBlank(e.fullName(), "Client");
        String subject = isFeedback
                ? "Thank you for your feedback • " + companyName + " (" + safe(e.enquiryNo()) + ")"
                : companyName + " Quotation & Technical Reference: " + safe(e.enquiryNo());
        String body = isFeedback
                ? "Dear " + clientName + ",\n\nThank you for sharing your valuable feedback with " + companyName
                        + " (Ref: " + safe(e.enquiryNo()) + ").\nWe truly appreciate your association with us.\n\nWarm regards,\n" + companyName
                : "Dear " + clientName + ",\n\nThank you for reaching out to " + companyName
                        + " regarding " + firstNonBlank(e.productSeries(), "industrial valves & flow control solutions")
                        + " (Ref: " + safe(e.enquiryNo()) + ").\nOur technical and commercial team is reviewing your requirement.\n\nWarm regards,\n" + companyName;

        String sigImg = MessageTemplateService.isAttachSignatureToEmail() ? MessageTemplateService.getSignatureImagePath() : null;
        Path sigPath = (sigImg != null && !sigImg.isBlank()) ? Path.of(sigImg) : null;

        var draft = new EmailTransmissionDialog.EmailDraft(
                "Transmit " + docLabel + " via Email",
                "Direct SMTP delivery to client email address",
                docLabel,
                safe(e.enquiryNo()),
                safe(e.email()).trim(),
                subject,
                body,
                null,
                sigPath,
                "enquiry",
                null,
                null,
                null,
                null,
                safe(e.status()).isBlank() ? "NEW" : e.status(),
                "ENQUIRY",
                (int) Math.min(Integer.MAX_VALUE, e.id()),
                MessageTemplateService.RichEmailContext.empty()
        );

        Optional<EmailTransmissionDialog.TransmissionResult> opt = EmailTransmissionDialog.show(owner, draft);
        if (opt.isEmpty()) return;
        EmailTransmissionDialog.TransmissionResult result = opt.get();

        LiveOperationDialog.run(owner, "Sending " + docLabel + " Email", "email", "Connecting to SMTP server...", reporter -> {
            reporter.stage(1, 3, "Connecting to SMTP and transmitting email to " + result.recipientEmail() + "...");
            EmailService.send(draft, result);
            reporter.stage(2, 3, "Recording communication history in audit register...");
            logEnquiryCommunication(e, "EMAIL", result.recipientEmail(), docLabel + " " + safe(e.enquiryNo()), "SENT", null);
            reporter.stage(3, 3, "Email delivery complete.");
            reporter.log("Delivered " + docLabel + " " + safe(e.enquiryNo()) + " to " + result.recipientEmail());
        }, () -> {
            loadAllTabs();
            if (onAfterSend != null) onAfterSend.run();
            AppDialogService.success(owner, docLabel + " Emailed", docLabel + " " + safe(e.enquiryNo()) + " sent successfully to " + result.recipientEmail() + ".");
        }, failure -> {
            logEnquiryCommunication(e, "EMAIL", result.recipientEmail(), docLabel + " " + safe(e.enquiryNo()), "FAILED", safe(failure.getMessage()));
            loadAllTabs();
            if (onAfterSend != null) onAfterSend.run();
            AppDialogService.error(owner, "Email Delivery Failed", "Could not send email", safe(failure.getMessage()));
        });
    }

    private void logEnquiryCommunication(EnquiryApiClient.EnquiryRow e, String channel, String recipient, String subject, String status, String errorMessage) {
        try {
            String actor = SessionService.current() == null ? "System" : SessionService.current().getFullName();
            supportApi.communication(new SupportApiClient.CommunicationRequest(
                    "ENQUIRY",
                    (int) Math.min(Integer.MAX_VALUE, e.id()),
                    channel,
                    recipient,
                    subject,
                    status,
                    errorMessage,
                    actor
            ));
        } catch (Exception ignored) {
            java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored);
        }
    }

    private void copyReference(EnquiryApiClient.EnquiryRow e) {
        if (e == null || safe(e.enquiryNo()).isBlank()) return;
        ClipboardContent cc = new ClipboardContent();
        cc.putString(e.enquiryNo());
        Clipboard.getSystemClipboard().setContent(cc);
        AppDialogService.success(table, "Copied to Clipboard", "Reference " + e.enquiryNo() + " copied.");
    }

    private static String formatTimestamp(String raw) {
        if (raw == null || raw.isBlank()) return "";
        try {
            Instant instant = Instant.parse(raw.trim());
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern(BusinessClock.datePattern() + " hh:mm a").withZone(BusinessClock.zone());
            return fmt.format(instant);
        } catch (Exception ex) {
            try {
                LocalDate d = LocalDate.parse(raw.substring(0, Math.min(10, raw.length())));
                return BusinessClock.formatDate(d);
            } catch (Exception ignored) {
                return raw;
            }
        }
    }

    private static String safe(String v) { return v == null ? "" : v; }
    private static String firstNonBlank(String... vals) {
        for (String v : vals) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }

    public static final class EnquiryTableRow {
        public final EnquiryApiClient.EnquiryRow dto;
        public final SimpleStringProperty enquiryNo = new SimpleStringProperty();
        public final SimpleStringProperty dateDisplay = new SimpleStringProperty();
        public final SimpleStringProperty type = new SimpleStringProperty();
        public final SimpleStringProperty client = new SimpleStringProperty();
        public final SimpleStringProperty endUser = new SimpleStringProperty();
        public final SimpleStringProperty company = new SimpleStringProperty();
        public final SimpleStringProperty phone = new SimpleStringProperty();
        public final SimpleStringProperty email = new SimpleStringProperty();
        public final SimpleStringProperty details = new SimpleStringProperty();
        public final SimpleStringProperty ratingDisplay = new SimpleStringProperty();
        public final SimpleStringProperty feedbackNotes = new SimpleStringProperty();
        public final SimpleStringProperty source = new SimpleStringProperty();
        public final SimpleStringProperty status = new SimpleStringProperty();
        public final SimpleStringProperty quotationNo = new SimpleStringProperty();

        public EnquiryTableRow(EnquiryApiClient.EnquiryRow dto) {
            this.dto = dto;
            this.enquiryNo.set(safe(dto.enquiryNo()));
            this.dateDisplay.set(formatTimestamp(dto.createdAt()));
            this.type.set(safe(dto.enquiryType()));
            String c = safe(dto.companyName()).isBlank() ? safe(dto.fullName()) : dto.companyName() + " (" + safe(dto.fullName()) + ")";
            this.client.set(c);
            this.endUser.set(safe(dto.fullName()));
            this.company.set(safe(dto.companyName()).isBlank() ? "-" : dto.companyName());
            this.phone.set(safe(dto.phone()).isBlank() ? "-" : dto.phone());
            this.email.set(safe(dto.email()).isBlank() ? "-" : dto.email());
            String d = safe(dto.productSeries());
            String specs = String.join(" ", List.of(safe(dto.npsSize()), safe(dto.pressureClass()), safe(dto.bodyMaterial())).stream().filter(s -> !s.isBlank()).toList());
            if (!specs.isBlank()) d = d.isBlank() ? specs : d + " (" + specs + ")";
            this.details.set(d.isBlank() ? safe(dto.message()) : d);
            int stars = dto.rating() == null ? 0 : Math.max(0, Math.min(5, dto.rating()));
            this.ratingDisplay.set(stars > 0 ? stars + "/5 " + "★".repeat(stars) : "-");
            this.feedbackNotes.set(safe(dto.message()));
            String src = safe(dto.sourcePage());
            this.source.set(dto.whatsappInitiated() ? (src.isBlank() ? "WhatsApp" : src + " • WhatsApp") : src);
            this.status.set(safe(dto.status()));
            this.quotationNo.set(safe(dto.convertedQuotationNo()).isBlank() ? "-" : dto.convertedQuotationNo());
        }
    }
}
