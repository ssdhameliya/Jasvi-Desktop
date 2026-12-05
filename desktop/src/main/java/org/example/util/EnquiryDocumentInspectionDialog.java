package org.example.util;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import org.example.api.enquiry.EnquiryApiClient;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Full-screen (~90% viewport) Sales-style Document Inspection Window for Website Enquiries & Client Feedback.
 * Uses {@link DocumentInspectionScaffold} for Light/Dark parity, draggable chrome, 4-card overview strip,
 * multi-tab detail & activity inspection, and unified action dock.
 */
public final class EnquiryDocumentInspectionDialog {

    @FunctionalInterface
    public interface StatusNotesHandler {
        void accept(String status, String priority, String notes);
    }

    public record Actions(
            StatusNotesHandler onSaveStatus,
            StatusNotesHandler onSaveAndConvert,
            Runnable onOpenLinkedQuotation,
            java.util.function.BiConsumer<Node, Runnable> onSendWhatsApp,
            java.util.function.BiConsumer<Node, Runnable> onSendEmail
    ) {}

    private EnquiryDocumentInspectionDialog() {}

    public static void show(
            Node ownerNode,
            EnquiryApiClient.EnquiryRow row,
            EnquiryApiClient api,
            Actions actions) {
        if (row == null) return;
        EnquiryApiClient client = api != null ? api : new EnquiryApiClient();
        boolean isFeedback = "FEEDBACK".equalsIgnoreCase(row.enquiryType());
        String title = (isFeedback ? "Feedback Inspection — " : "Enquiry Inspection — ") + safe(row.enquiryNo());

        var shell = DocumentInspectionScaffold.createShell(ownerNode, title, "enquiry-inspection-dialog");
        renderContent(shell.dialog(), shell.host(), row, client, actions);
        shell.dialog().showAndWait();
    }

    private static void renderContent(
            Dialog<?> dialog,
            StackPane host,
            EnquiryApiClient.EnquiryRow row,
            EnquiryApiClient api,
            Actions actions) {
        boolean isFeedback = "FEEDBACK".equalsIgnoreCase(row.enquiryType());

        HBox headerHero = buildHeaderHero(row, isFeedback, dialog);
        HBox metricStrip = buildOverviewCards(row, isFeedback);

        ComboBox<String> cmbStatus = new ComboBox<>();
        cmbStatus.getItems().setAll(isFeedback
                ? List.of("NEW", "IN_REVIEW", "WON", "SPAM")
                : List.of("NEW", "IN_REVIEW", "QUOTED", "WON", "LOST", "SPAM"));
        cmbStatus.setValue(safe(row.status()).isBlank() ? "NEW" : row.status().toUpperCase(Locale.ROOT));
        cmbStatus.getStyleClass().add("approved-input");

        ComboBox<String> cmbPriority = new ComboBox<>();
        cmbPriority.getItems().setAll("LOW", "NORMAL", "HIGH", "URGENT");
        cmbPriority.setValue(safe(row.priority()).isBlank() ? "NORMAL" : row.priority().toUpperCase(Locale.ROOT));
        cmbPriority.getStyleClass().add("approved-input");

        TextArea txtNotes = new TextArea(safe(row.internalNotes()));
        txtNotes.setWrapText(true);
        txtNotes.setPrefRowCount(8);
        txtNotes.setPromptText("Add engineering sizing notes, internal follow-up remarks, or resolution summary...");
        txtNotes.getStyleClass().add("approved-input");
        VBox.setVgrow(txtNotes, Priority.ALWAYS);

        TabPane tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabPane.getStyleClass().addAll("erp-inspection-tabs", "approved-tab-pane");
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        Tab specsTab = new Tab(isFeedback ? "Feedback & Rating Details" : "Requirements & Specifications");
        specsTab.setGraphic(IconFactory.compactIcon(isFeedback ? "favorite" : "document", 14));
        specsTab.setContent(buildSpecsTabContent(row, isFeedback));

        Tab workflowTab = new Tab("Follow-Up & Workflow");
        workflowTab.setGraphic(IconFactory.compactIcon("edit", 14));
        workflowTab.setContent(buildWorkflowTabContent(row, isFeedback, cmbStatus, cmbPriority, txtNotes));

        Tab activityTab = new Tab("Activity Log");
        activityTab.setGraphic(IconFactory.compactIcon("history", 14));
        activityTab.setContent(Classy3DLoadingView.createTableSkeleton("Loading Activity Trail…", "Retrieving workflow & notification events for " + safe(row.enquiryNo())));
        AtomicBoolean activityLoaded = new AtomicBoolean(false);
        activityTab.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
            if (isSelected && activityLoaded.compareAndSet(false, true)) {
                Classy3DLoadingView.replaceTabContent(activityTab, buildActivityTabContent(row, api));
            }
        });

        tabPane.getTabs().addAll(specsTab, workflowTab, activityTab);

        HBox actionDock = buildActionDock(row, isFeedback, dialog, actions, cmbStatus, cmbPriority, txtNotes);
        VBox contentBox = DocumentInspectionScaffold.assembleContent(headerHero, metricStrip, tabPane, actionDock);
        host.getChildren().setAll(contentBox);
    }

    private static HBox buildHeaderHero(EnquiryApiClient.EnquiryRow row, boolean isFeedback, Dialog<?> dialog) {
        String created = formatTimestamp(row.createdAt());
        String updated = formatTimestamp(row.updatedAt());
        String meta = "Submitted: " + (created.isBlank() ? "-" : created)
                + (updated.isBlank() || updated.equals(created) ? "" : "  •  Last Updated: " + updated)
                + (safe(row.sourcePage()).isBlank() ? "" : "  •  Source Page: " + safe(row.sourcePage()));

        String status = safe(row.status()).isBlank() ? "NEW" : safe(row.status()).toUpperCase(Locale.ROOT);
        String statusClass = switch (status) {
            case "QUOTED", "WON" -> "pill-success";
            case "LOST", "SPAM" -> "pill-danger";
            default -> "pill-warning";
        };
        String statusIcon = switch (status) {
            case "QUOTED", "WON" -> "complete";
            case "LOST", "SPAM" -> "error";
            default -> "reminder";
        };

        String priority = safe(row.priority()).isBlank() ? "NORMAL" : safe(row.priority()).toUpperCase(Locale.ROOT);
        String priorityClass = ("URGENT".equals(priority) || "HIGH".equals(priority)) ? "pill-danger" : "pill-info";

        List<Node> pills = new ArrayList<>();
        pills.add(DocumentInspectionScaffold.createPill(status, statusClass, statusIcon));
        pills.add(DocumentInspectionScaffold.createPill("Priority: " + priority, priorityClass, "filter"));

        if (!isFeedback && !safe(row.convertedQuotationNo()).isBlank()) {
            pills.add(DocumentInspectionScaffold.createPill("Quote: " + row.convertedQuotationNo(), "pill-success", "quotation"));
        } else if (isFeedback && row.rating() != null && row.rating() > 0) {
            pills.add(DocumentInspectionScaffold.createPill(row.rating() + " / 5 Stars", "pill-success", "favorite"));
        }
        if (row.whatsappInitiated()) {
            pills.add(DocumentInspectionScaffold.createPill("WhatsApp Connect", "pill-success", "whatsapp"));
        }

        String kicker = isFeedback ? "CLIENT FEEDBACK SUBMISSION" : "WEBSITE ENQUIRY & RFQ";
        return DocumentInspectionScaffold.buildHeaderHero(dialog, "communication", kicker, row.enquiryNo(), meta, pills);
    }

    private static HBox buildOverviewCards(EnquiryApiClient.EnquiryRow row, boolean isFeedback) {
        VBox card1 = DocumentInspectionScaffold.createSummaryCard("Client & Contact", "customer",
                List.of(
                        new DocumentInspectionScaffold.FieldPair("Client Name", firstNonBlank(row.fullName(), "-"), "customer", true),
                        new DocumentInspectionScaffold.FieldPair("Company", firstNonBlank(row.companyName(), "-"), "supplier", false),
                        new DocumentInspectionScaffold.FieldPair("Phone / Email", joinNonBlank(" | ", row.phone(), row.email(), "-"), "phone", false)
                ));

        VBox card2 = isFeedback
                ? DocumentInspectionScaffold.createSummaryCard("Satisfaction & Rating", "favorite",
                        List.of(
                                new DocumentInspectionScaffold.FieldPair("Star Rating", formatStars(row.rating()), "complete", true),
                                new DocumentInspectionScaffold.FieldPair("Submission Type", "Client Feedback", "category", false),
                                new DocumentInspectionScaffold.FieldPair("Source Page", firstNonBlank(row.sourcePage(), "contact-feedback"), "source", false)
                        ))
                : DocumentInspectionScaffold.createSummaryCard("Technical Sizing", "settings",
                        List.of(
                                new DocumentInspectionScaffold.FieldPair("Product Series", firstNonBlank(row.productSeries(), "General Inquiry"), "document", true),
                                new DocumentInspectionScaffold.FieldPair("Size / Class", joinNonBlank(" / ", row.npsSize(), row.pressureClass(), "-"), "filter", false),
                                new DocumentInspectionScaffold.FieldPair("Material / Qty", joinNonBlank(" • ", row.bodyMaterial(), row.quantityText(), "-"), "master", false)
                        ));

        VBox card3 = DocumentInspectionScaffold.createSummaryCard("Origin & Assignment", "source",
                List.of(
                        new DocumentInspectionScaffold.FieldPair("Project Location", firstNonBlank(row.cityState(), "-"), "location", false),
                        new DocumentInspectionScaffold.FieldPair("Source / Channel",
                                row.whatsappInitiated()
                                        ? firstNonBlank(row.sourcePage(), "website") + " • WhatsApp"
                                        : firstNonBlank(row.sourcePage(), "contact"),
                                row.whatsappInitiated() ? "whatsapp" : "source",
                                row.whatsappInitiated()),
                        new DocumentInspectionScaffold.FieldPair("Assigned To", firstNonBlank(row.assignedUsername(), "Unassigned Admin"), "user", false)
                ));

        String convQuote = firstNonBlank(row.convertedQuotationNo(), "Not converted");
        String convParty = firstNonBlank(row.convertedPartyName(), "-");
        VBox card4 = DocumentInspectionScaffold.createSummaryCard("Workflow & Conversion", "quotation",
                List.of(
                        new DocumentInspectionScaffold.FieldPair("Current Status", firstNonBlank(row.status(), "NEW"), "status", true),
                        new DocumentInspectionScaffold.FieldPair("Linked Quotation", convQuote, safe(row.convertedQuotationNo()).isBlank() ? "balance" : "complete", true),
                        new DocumentInspectionScaffold.FieldPair("Linked Customer", convParty, "customer", false)
                ));

        return DocumentInspectionScaffold.createSummaryStrip(card1, card2, card3, card4);
    }

    private static Node buildSpecsTabContent(EnquiryApiClient.EnquiryRow row, boolean isFeedback) {
        GridPane grid = new GridPane();
        grid.setHgap(24);
        grid.setVgap(10);
        grid.setPadding(new Insets(14, 16, 14, 16));
        grid.getStyleClass().addAll("inspection-detail-grid", "erp-detail-drawer-card");

        int r = 0;
        DocumentInspectionScaffold.addDetailRow(grid, r++, "Reference Number", firstNonBlank(row.enquiryNo(), "-"), "document");
        DocumentInspectionScaffold.addDetailRow(grid, r++, "Submission Type", safe(row.enquiryType()).replace('_', ' '), "category");
        DocumentInspectionScaffold.addDetailRow(grid, r++, "Client Name", firstNonBlank(row.fullName(), "-"), "customer");
        DocumentInspectionScaffold.addDetailRow(grid, r++, "Company / Organization", firstNonBlank(row.companyName(), "-"), "supplier");
        DocumentInspectionScaffold.addDetailRow(grid, r++, "Phone Number", firstNonBlank(row.phone(), "-"), "phone");
        DocumentInspectionScaffold.addDetailRow(grid, r++, "Email Address", firstNonBlank(row.email(), "-"), "email");
        DocumentInspectionScaffold.addDetailRow(grid, r++, "Project Location", firstNonBlank(row.cityState(), "-"), "location");
        DocumentInspectionScaffold.addDetailRow(grid, r++, "Inquiry Channel", row.whatsappInitiated() ? "WhatsApp Connect" : "Web Form", row.whatsappInitiated() ? "whatsapp" : "source");
        if (isFeedback) {
            DocumentInspectionScaffold.addDetailRow(grid, r++, "Client Rating", formatStars(row.rating()), "favorite");
            DocumentInspectionScaffold.addDetailRow(grid, r++, "Source Page", firstNonBlank(row.sourcePage(), "contact-feedback"), "source");
        } else {
            DocumentInspectionScaffold.addDetailRow(grid, r++, "Subject", firstNonBlank(row.subject(), "-"), "notes");
            DocumentInspectionScaffold.addDetailRow(grid, r++, "Product / Series", firstNonBlank(row.productSeries(), "General Inquiry"), "item");
            DocumentInspectionScaffold.addDetailRow(grid, r++, "Size / NPS", firstNonBlank(row.npsSize(), "-"), "filter");
            DocumentInspectionScaffold.addDetailRow(grid, r++, "Pressure Class", firstNonBlank(row.pressureClass(), "-"), "settings");
            DocumentInspectionScaffold.addDetailRow(grid, r++, "Body Material", firstNonBlank(row.bodyMaterial(), "-"), "master");
            DocumentInspectionScaffold.addDetailRow(grid, r++, "Requested Quantity", firstNonBlank(row.quantityText(), "-"), "number");
            DocumentInspectionScaffold.addDetailRow(grid, r++, "Linked Quotation", firstNonBlank(row.convertedQuotationNo(), "Not converted yet"), "quotation");
        }

        Label msgTitle = new Label(isFeedback ? "Client Feedback Comment" : "Client Requirement / Technical Message");
        msgTitle.setGraphic(IconFactory.compactIcon("notes", 14));
        msgTitle.setGraphicTextGap(6);
        msgTitle.getStyleClass().add("inspection-card-title");

        TextArea txtMessage = new TextArea(safe(row.message()).isBlank() ? "(No detailed message provided)" : row.message());
        txtMessage.setEditable(false);
        txtMessage.setWrapText(true);
        txtMessage.setPrefRowCount(6);
        txtMessage.getStyleClass().addAll("approved-input", "read-only-textarea");
        VBox.setVgrow(txtMessage, Priority.ALWAYS);

        VBox msgBox = new VBox(8, msgTitle, txtMessage);
        msgBox.setPadding(new Insets(14, 16, 14, 16));
        msgBox.getStyleClass().addAll("inspection-detail-grid", "erp-detail-drawer-card");
        VBox.setVgrow(msgBox, Priority.ALWAYS);

        VBox container = new VBox(12, grid, msgBox);
        container.setPadding(new Insets(10, 0, 0, 0));

        ScrollPane scroll = new ScrollPane(container);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().addAll("erp-inner-scroll", "inspection-scroll");
        return scroll;
    }

    private static Node buildWorkflowTabContent(
            EnquiryApiClient.EnquiryRow row,
            boolean isFeedback,
            ComboBox<String> cmbStatus,
            ComboBox<String> cmbPriority,
            TextArea txtNotes) {
        Label lblStatus = new Label("Workflow Status:");
        lblStatus.setGraphic(IconFactory.compactIcon("status", 14));
        lblStatus.setGraphicTextGap(6);
        lblStatus.getStyleClass().add("inspection-card-caption");

        Label lblPriority = new Label("Priority:");
        lblPriority.setGraphic(IconFactory.compactIcon("filter", 14));
        lblPriority.setGraphicTextGap(6);
        lblPriority.getStyleClass().add("inspection-card-caption");

        HBox controlsRow = new HBox(16, lblStatus, cmbStatus, lblPriority, cmbPriority);
        controlsRow.setAlignment(Pos.CENTER_LEFT);

        GridPane linkGrid = new GridPane();
        linkGrid.setHgap(20);
        linkGrid.setVgap(8);
        int r = 0;
        if (!isFeedback) {
            DocumentInspectionScaffold.addDetailRow(linkGrid, r++, "Converted Quotation", firstNonBlank(row.convertedQuotationNo(), "Not converted yet"), "quotation");
            DocumentInspectionScaffold.addDetailRow(linkGrid, r++, "Converted Customer", firstNonBlank(row.convertedPartyName(), "Will auto-resolve/create on conversion"), "customer");
        }
        DocumentInspectionScaffold.addDetailRow(linkGrid, r++, "Assigned Admin", firstNonBlank(row.assignedUsername(), "All Admins / Super Admins"), "user");

        Label lblNotes = new Label("Internal Engineering & Follow-Up Notes:");
        lblNotes.setGraphic(IconFactory.compactIcon("notes", 14));
        lblNotes.setGraphicTextGap(6);
        lblNotes.getStyleClass().add("inspection-card-title");

        VBox box = new VBox(12, controlsRow, linkGrid, lblNotes, txtNotes);
        box.setPadding(new Insets(14, 16, 14, 16));
        box.getStyleClass().addAll("inspection-detail-grid", "erp-detail-drawer-card");
        VBox.setVgrow(box, Priority.ALWAYS);
        return box;
    }

    private static Node buildActivityTabContent(EnquiryApiClient.EnquiryRow row, EnquiryApiClient api) {
        TableView<EnquiryApiClient.ActivityItem> table = new TableView<>();
        table.getStyleClass().addAll("approved-table", "erp-table-standard", "inspection-items-table");
        table.setPlaceholder(Classy3DLoadingView.createTableSkeleton("Loading Activity Log…", "Streaming enquiry timeline from ERP server..."));
        table.setFixedCellSize(36.0);

        TableColumn<EnquiryApiClient.ActivityItem, Number> colIdx = new TableColumn<>("#");
        colIdx.setMinWidth(42);
        colIdx.setSortable(false);
        colIdx.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(table.getItems().indexOf(v.getValue()) + 1));
        IconFactory.applyTableHeaderIcon(colIdx, "index");

        TableColumn<EnquiryApiClient.ActivityItem, String> colTime = new TableColumn<>("Timestamp");
        colTime.setMinWidth(140);
        colTime.setCellValueFactory(v -> new ReadOnlyStringWrapper(formatTimestamp(v.getValue().createdAt())));
        IconFactory.applyTableHeaderIcon(colTime, "calendar");

        TableColumn<EnquiryApiClient.ActivityItem, String> colAction = new TableColumn<>("Action Type");
        colAction.setMinWidth(130);
        colAction.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().actionType())));
        IconFactory.applyTableHeaderIcon(colAction, "status");

        TableColumn<EnquiryApiClient.ActivityItem, String> colActor = new TableColumn<>("Actor");
        colActor.setMinWidth(110);
        colActor.setCellValueFactory(v -> new ReadOnlyStringWrapper(firstNonBlank(v.getValue().actorUsername(), "SYSTEM")));
        IconFactory.applyTableHeaderIcon(colActor, "user");

        TableColumn<EnquiryApiClient.ActivityItem, String> colDetail = new TableColumn<>("Detail");
        colDetail.setMinWidth(260);
        colDetail.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().detail())));
        IconFactory.applyTableHeaderIcon(colDetail, "notes");

        table.getColumns().addAll(colIdx, colTime, colAction, colActor, colDetail);
        DynamicTableLayoutManager.install(table);
        VBox.setVgrow(table, Priority.ALWAYS);

        Label lblSummary = new Label("Loading activity log…");
        lblSummary.getStyleClass().add("muted-label");

        VBox container = new VBox(8, table, lblSummary);
        container.setPadding(new Insets(10, 0, 0, 0));

        UiTaskExecutor.submitLatest("enquiry-inspection-activity-" + row.id(),
                () -> api.detail(row.id()),
                detail -> {
                    List<EnquiryApiClient.ActivityItem> items = detail == null || detail.activity() == null
                            ? List.of()
                            : detail.activity();
                    table.getItems().setAll(items);
                    Classy3DLoadingView.finishTableLoading(table, "No activity events recorded yet for " + safe(row.enquiryNo()));
                    lblSummary.setText(items.size() + " recorded workflow event(s)");
                },
                err -> {
                    Classy3DLoadingView.finishTableLoading(table, "Could not load activity log.");
                    lblSummary.setText("Could not load activity log: " + err.getMessage());
                });

        return container;
    }

    private static HBox buildActionDock(
            EnquiryApiClient.EnquiryRow row,
            boolean isFeedback,
            Dialog<?> dialog,
            Actions actions,
            ComboBox<String> cmbStatus,
            ComboBox<String> cmbPriority,
            TextArea txtNotes) {
        HBox dock = DocumentInspectionScaffold.createActionDock();
        dock.setPadding(new Insets(10, 0, 0, 0));

        HBox actionsContainer = new HBox(8);
        actionsContainer.setAlignment(Pos.CENTER_LEFT);

        if (!isFeedback) {
            boolean hasQuote = row.convertedQuotationId() != null && row.convertedQuotationId() > 0;
            Button btnQuote = new Button(hasQuote ? "Open Quotation (" + safe(row.convertedQuotationNo()) + ")" : "Convert to Quotation");
            btnQuote.setGraphic(IconFactory.compactIcon("quotation", 14));
            btnQuote.getStyleClass().addAll("approved-button", hasQuote ? "approved-secondary-button" : "approved-primary-button");
            btnQuote.setOnAction(e -> {
                dialog.close();
                if (hasQuote && actions != null && actions.onOpenLinkedQuotation() != null) {
                    actions.onOpenLinkedQuotation().run();
                } else if (actions != null && actions.onSaveAndConvert() != null) {
                    actions.onSaveAndConvert().accept(cmbStatus.getValue(), cmbPriority.getValue(), txtNotes.getText());
                }
            });
            actionsContainer.getChildren().add(btnQuote);
        }

        Button btnSave = new Button("Save Status & Notes");
        btnSave.setGraphic(IconFactory.compactIcon("save", 14));
        btnSave.getStyleClass().addAll("approved-button", isFeedback ? "approved-primary-button" : "approved-teal-button");
        btnSave.setOnAction(e -> {
            dialog.close();
            if (actions != null && actions.onSaveStatus() != null) {
                actions.onSaveStatus().accept(cmbStatus.getValue(), cmbPriority.getValue(), txtNotes.getText());
            }
        });
        actionsContainer.getChildren().add(btnSave);

        if (actions != null && actions.onSendWhatsApp() != null) {
            Button btnWa = new Button("Send WhatsApp");
            btnWa.setGraphic(IconFactory.compactIcon("whatsapp", 14));
            btnWa.getStyleClass().addAll("approved-button", "approved-emerald-button");
            btnWa.setOnAction(e -> actions.onSendWhatsApp().accept(dialog.getDialogPane(), null));
            actionsContainer.getChildren().add(btnWa);
        }

        if (actions != null && actions.onSendEmail() != null) {
            Button btnEmail = new Button("Send Email");
            btnEmail.setGraphic(IconFactory.compactIcon("email", 14));
            btnEmail.getStyleClass().addAll("approved-button", "approved-sky-button");
            btnEmail.setOnAction(e -> actions.onSendEmail().accept(dialog.getDialogPane(), null));
            actionsContainer.getChildren().add(btnEmail);
        }

        Button btnCopy = new Button("Copy Ref");
        btnCopy.setGraphic(IconFactory.compactIcon("copy", 14));
        btnCopy.getStyleClass().addAll("approved-button", "approved-slate-button");
        btnCopy.setOnAction(e -> DocumentInspectionScaffold.copyToClipboard(btnCopy, row.enquiryNo()));
        actionsContainer.getChildren().add(btnCopy);

        for (Node n : actionsContainer.getChildren()) {
            if (n instanceof Region r) r.setMinWidth(Region.USE_PREF_SIZE);
        }

        ScrollPane scroll = new ScrollPane(actionsContainer);
        scroll.setFitToHeight(true);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.getStyleClass().addAll("erp-dock-scroll", "erp-clean-scroll");
        HBox.setHgrow(scroll, Priority.ALWAYS);

        Button btnClose = new Button("Close");
        btnClose.setMinWidth(Region.USE_PREF_SIZE);
        btnClose.setGraphic(IconFactory.compactIcon("cancel", 14));
        btnClose.getStyleClass().addAll("approved-button", "approved-danger-ghost-button");
        btnClose.setOnAction(e -> dialog.close());

        dock.getChildren().addAll(scroll, btnClose);
        return dock;
    }

    private static String formatStars(Integer rating) {
        if (rating == null || rating <= 0) return "-";
        int clipped = Math.max(0, Math.min(5, rating));
        return clipped + " / 5 (" + "★".repeat(clipped) + ")";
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

    private static String joinNonBlank(String sep, String a, String b, String fallback) {
        List<String> parts = new ArrayList<>();
        if (!safe(a).isBlank()) parts.add(safe(a));
        if (!safe(b).isBlank()) parts.add(safe(b));
        return parts.isEmpty() ? fallback : String.join(sep, parts);
    }

    private static String firstNonBlank(String a, String fallback) {
        return safe(a).isBlank() ? fallback : safe(a);
    }

    private static String safe(String s) {
        return DocumentInspectionScaffold.safe(s);
    }
}
