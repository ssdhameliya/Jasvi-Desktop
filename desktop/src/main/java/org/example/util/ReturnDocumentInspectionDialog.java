package org.example.util;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import javafx.stage.Window;
import org.example.api.returns.ReturnApiClient;
import org.example.api.support.SupportApiClient;
import org.example.controller.LinkedRecordContext;
import org.example.controller.EmailTransmissionDialog;
import org.example.controller.ReturnRefundContext;
import org.example.documentstudio.model.DocumentType;
import org.example.documentstudio.service.ExcelOutputService;
import org.example.navigation.NavigationManager;
import org.example.service.*;
import org.example.theme.ThemeManager;

import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.*;

/**
 * Centered, spacious Document Inspection Window Pop-up for Sales Returns and Purchase Returns.
 * Replaces the cramped inline side drawer with a rich, multi-tab inspection interface.
 */
public final class ReturnDocumentInspectionDialog {

    private ReturnDocumentInspectionDialog() {}

    public static void show(Node ownerNode, String returnNo, boolean isSalesReturn, ReturnApiClient returnApiClient, SupportApiClient supportApiClient, Runnable onUpdated) {
        if (returnNo == null || returnNo.isBlank()) return;

        final ReturnApiClient api = (returnApiClient != null) ? returnApiClient : new ReturnApiClient();
        final SupportApiClient support = (supportApiClient != null) ? supportApiClient : new SupportApiClient();

        var shell = DocumentInspectionScaffold.createShell(ownerNode,
                (isSalesReturn ? "Sales Return Inspection — " : "Purchase Return Inspection — ") + returnNo,
                "return-inspection-dialog");

        loadDetails(shell, returnNo, isSalesReturn, api, support, onUpdated);
        shell.dialog().showAndWait();
    }

    private static void loadDetails(DocumentInspectionScaffold.InspectionShell shell, String returnNo, boolean isSalesReturn, ReturnApiClient api, SupportApiClient support, Runnable onUpdated) {
        Classy3DLoadingView loadingSkeleton = Classy3DLoadingView.createTableSkeleton(
                (isSalesReturn ? "Loading Sales Return Details — " : "Loading Purchase Return Details — ") + returnNo,
                "Synchronizing return lines, inventory restoration status, and refund settlements…");
        shell.host().getChildren().setAll(loadingSkeleton);

        UiTaskExecutor.submitLatest("return-inspection-" + returnNo,
                () -> api.details(returnNo),
                details -> {
                    if (details != null) {
                        shell.dialog().setTitle((isSalesReturn ? "Sales Return Inspection — " : "Purchase Return Inspection — ") + details.no());
                        renderContent(shell.dialog(), shell.host(), details, isSalesReturn, api, support, onUpdated);
                    } else {
                        renderErrorState(shell, returnNo, isSalesReturn, "Return record could not be loaded for " + returnNo, api, support, onUpdated);
                    }
                },
                ex -> {
                    String msg = ex.getMessage() != null ? ex.getMessage() : "Unknown error occurred";
                    renderErrorState(shell, returnNo, isSalesReturn, msg, api, support, onUpdated);
                });
    }

    private static void renderErrorState(DocumentInspectionScaffold.InspectionShell shell, String returnNo, boolean isSalesReturn, String errorMessage, ReturnApiClient api, SupportApiClient support, Runnable onUpdated) {
        VBox errorBox = new VBox(14);
        errorBox.setAlignment(Pos.CENTER);
        errorBox.setPadding(new Insets(40));
        errorBox.getStyleClass().addAll("inspection-error-card", "approved-card");

        Node icon = IconFactory.statusIcon("error", "danger");
        Label lblTitle = new Label("Could Not Load Return Details");
        lblTitle.getStyleClass().addAll("dialog-title", "status-danger", "section-title");

        Label lblDoc = new Label(returnNo);
        lblDoc.getStyleClass().addAll("metric-value", "entity-code");

        Label lblMsg = new Label(errorMessage);
        lblMsg.setWrapText(true);
        lblMsg.setMaxWidth(500);
        lblMsg.getStyleClass().addAll("status-message", "muted-label");

        HBox actions = new HBox(12);
        actions.setAlignment(Pos.CENTER);

        Button btnRetry = new Button("Retry");
        btnRetry.getStyleClass().addAll("approved-button", "approved-primary-button");
        UiActionIcons.apply(btnRetry, "refresh");
        btnRetry.setOnAction(e -> loadDetails(shell, returnNo, isSalesReturn, api, support, onUpdated));

        Button btnClose = new Button("Close");
        btnClose.getStyleClass().addAll("approved-button", "approved-secondary-button");
        UiActionIcons.apply(btnClose, "close");
        btnClose.setOnAction(e -> shell.dialog().setResult(ButtonType.CLOSE));

        actions.getChildren().addAll(btnRetry, btnClose);
        errorBox.getChildren().addAll(icon, lblTitle, lblDoc, lblMsg, actions);

        Classy3DLoadingView.replaceHostContent(shell.host(), errorBox);
    }

    private static void renderContent(Dialog<?> dialog, StackPane host, ReturnApiClient.Details currentDetails, boolean isSalesReturn, ReturnApiClient api, SupportApiClient support, Runnable onUpdated) {
        // Header Hero
        HBox headerHero = buildHeaderHero(currentDetails, isSalesReturn, dialog);

        // Overview Cards
        HBox metricStrip = buildOverviewCards(currentDetails, isSalesReturn);

        // TabPane
        TabPane tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabPane.getStyleClass().addAll("erp-inspection-tabs", "approved-tab-pane");
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        // Tab 1: Returned Items
        Tab itemsTab = new Tab("Returned Lines (" + (currentDetails.lines() == null ? 0 : currentDetails.lines().size()) + ")");
        itemsTab.setGraphic(IconFactory.compactIcon("item", 14));
        itemsTab.setContent(buildItemsTabContent(currentDetails));

        // Tab 2: Refunds & Settlements
        Tab refundsTab = new Tab("Refunds & Settlements");
        refundsTab.setGraphic(IconFactory.compactIcon("payment", 14));
        refundsTab.setContent(buildRefundsTabContent(currentDetails, api, dialog, isSalesReturn));

        // Tab 3: Notes & Origin
        Tab notesTab = new Tab("Notes & Original Document");
        notesTab.setGraphic(IconFactory.compactIcon("notes", 14));
        notesTab.setContent(buildNotesTabContent(currentDetails, isSalesReturn, dialog));

        tabPane.getTabs().addAll(itemsTab, refundsTab, notesTab);

        // Action Dock
        HBox actionDock = buildActionDock(currentDetails, isSalesReturn, dialog, host, api, support, onUpdated);

        VBox contentBox = DocumentInspectionScaffold.assembleContent(headerHero, metricStrip, tabPane, actionDock);
        Classy3DLoadingView.replaceHostContent(host, contentBox);
    }

    private static HBox buildHeaderHero(ReturnApiClient.Details details, boolean isSales, Dialog<?> dialog) {
        String dateStr = BusinessClock.formatDate(details.date());
        String timeStr = details.createdAt() != null && !details.createdAt().isBlank()
                ? BusinessClock.formatTimestamp(details.createdAt())
                : "";
        String meta = "Return Date: " + dateStr + (timeStr.isBlank() ? "" : "  •  Created: " + timeStr);

        String status = safe(details.status()).toUpperCase(Locale.ROOT);
        if (status.isBlank()) status = "PENDING APPROVAL";
        Label statusPill = DocumentInspectionScaffold.createPill(status,
                status.equals("APPROVED") ? "pill-success" : status.contains("REJECT") || status.contains("CANCEL") ? "pill-danger" : "pill-warning",
                status.equals("APPROVED") ? "complete" : status.contains("REJECT") ? "error" : "reminder");

        String refundStatus = safe(details.refundStatus()).toUpperCase(Locale.ROOT);
        if (refundStatus.isBlank()) refundStatus = "PENDING";
        Label refundPill = DocumentInspectionScaffold.createPill(refundStatus,
                refundStatus.equals("REFUNDED") || refundStatus.equals("SETTLED") ? "pill-success" : refundStatus.equals("PARTIAL") ? "pill-warning" : "pill-danger",
                refundStatus.equals("REFUNDED") || refundStatus.equals("SETTLED") ? "payment" : "balance");

        Label originalDocPill = DocumentInspectionScaffold.createPill(
                (isSales ? "Sale: " : "Purchase: ") + safe(details.invoice()),
                "pill-info",
                isSales ? "sale" : "purchase"
        );
        originalDocPill.getStyleClass().add("table-link");
        originalDocPill.setCursor(javafx.scene.Cursor.HAND);
        originalDocPill.setTooltip(new Tooltip("Open original " + (isSales ? "Sales Invoice" : "Purchase Bill") + " (" + safe(details.invoice()) + ")"));
        originalDocPill.setOnMouseClicked(e -> {
            dialog.close();
            if (isSales) {
                LinkedRecordContext.open("SALE", null, details.invoice(), "VIEW", "Sales Return " + details.no());
                NavigationManager.getInstance().loadPage("/fxml/pages/SalesList.fxml");
            } else {
                LinkedRecordContext.open("PURCHASE", null, details.invoice(), "VIEW", "Purchase Return " + details.no());
                NavigationManager.getInstance().loadPage("/fxml/pages/PurchaseList.fxml");
            }
        });

        List<Node> pills = List.of(statusPill, refundPill, originalDocPill);

        String kicker = isSales ? "SALES RETURN DOCUMENT" : "PURCHASE RETURN DOCUMENT";
        return DocumentInspectionScaffold.buildHeaderHero(dialog, "return", kicker, details.no(), meta, pills);
    }

    private static HBox buildOverviewCards(ReturnApiClient.Details details, boolean isSales) {
        String partyTitle = isSales ? "Customer Details" : "Supplier Details";
        String partySemantic = isSales ? "customer" : "supplier";
        VBox card1 = DocumentInspectionScaffold.createSummaryCard(partyTitle, partySemantic,
                List.of(
                        new DocumentInspectionScaffold.FieldPair("Party Name", safe(details.party()), partySemantic, true),
                        new DocumentInspectionScaffold.FieldPair("Original Invoice", safe(details.invoice()), "document", false),
                        new DocumentInspectionScaffold.FieldPair("Return Type", safe(details.type()), "return", false)
                ));

        VBox card2 = DocumentInspectionScaffold.createSummaryCard("Return Value", "currency",
                List.of(
                        new DocumentInspectionScaffold.FieldPair("Return Total", money(details.total()), "currency", true),
                        new DocumentInspectionScaffold.FieldPair("Refunded Amount", money(details.refund()), "complete", false),
                        new DocumentInspectionScaffold.FieldPair("Pending Settlement", money(Math.max(0, details.total() - details.refund())),
                                (details.total() - details.refund()) > .009 ? "balance" : "complete", true)
                ));

        VBox card3 = DocumentInspectionScaffold.createSummaryCard("Approval & Status", "status",
                List.of(
                        new DocumentInspectionScaffold.FieldPair("Approval Status", safe(details.status()), "status", true),
                        new DocumentInspectionScaffold.FieldPair("Settlement State", safe(details.refundStatus()), "payment", false),
                        new DocumentInspectionScaffold.FieldPair("Return Currency", safe(details.currency()).isBlank() ? "INR" : details.currency(), "currency", false)
                ));

        VBox card4 = DocumentInspectionScaffold.createSummaryCard("Timeline & Audit", "calendar",
                List.of(
                        new DocumentInspectionScaffold.FieldPair("Return Date", BusinessClock.formatDate(details.date()), "calendar", false),
                        new DocumentInspectionScaffold.FieldPair("Created", BusinessClock.formatTimestamp(details.createdAt()), "calendar", false),
                        new DocumentInspectionScaffold.FieldPair("Last Updated", BusinessClock.formatTimestamp(details.updatedAt()), "calendar", false)
                ));

        return DocumentInspectionScaffold.createSummaryStrip(card1, card2, card3, card4);
    }

    private static Node buildItemsTabContent(ReturnApiClient.Details details) {
        TableView<ReturnApiClient.Line> table = new TableView<>();
        table.getStyleClass().addAll("approved-table", "erp-table-standard", "inspection-items-table");
        table.setPlaceholder(new Label("No line items associated with this return."));
        table.setFixedCellSize(36.0);
        table.getProperties().put("erp-keep-selection", true);

        TableColumn<ReturnApiClient.Line, Number> colIndex = new TableColumn<>("#");
        colIndex.setPrefWidth(42);
        colIndex.setSortable(false);
        colIndex.getProperties().put("erp-row-number", true);
        colIndex.getProperties().put("erp-header-explicit", true);
        colIndex.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(table.getItems().indexOf(v.getValue()) + 1));
        colIndex.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Number item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || getIndex() < 0 || getIndex() >= getTableView().getItems().size()) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                setText(String.valueOf(item));
                setGraphic(null);
                setAlignment(Pos.CENTER);
            }
        });
        colIndex.setStyle("-fx-alignment: CENTER;");

        TableColumn<ReturnApiClient.Line, String> colCode = new TableColumn<>("Item Code");
        colCode.setPrefWidth(120);
        colCode.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().code())));
        IconFactory.applyTableHeaderIcon(colCode, "item");

        TableColumn<ReturnApiClient.Line, String> colDesc = new TableColumn<>("Item Name");
        colDesc.setPrefWidth(220);
        colDesc.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().name())));
        IconFactory.applyTableHeaderIcon(colDesc, "document");

        TableColumn<ReturnApiClient.Line, String> colUnit = new TableColumn<>("Unit");
        colUnit.setPrefWidth(65);
        colUnit.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().unit())));

        TableColumn<ReturnApiClient.Line, String> colQty = new TableColumn<>("Returned Qty");
        colQty.setPrefWidth(95);
        colQty.setCellValueFactory(v -> new ReadOnlyStringWrapper(String.format(Locale.ROOT, "%,.2f", v.getValue().quantity())));
        colQty.setStyle("-fx-alignment: CENTER_RIGHT;");

        TableColumn<ReturnApiClient.Line, String> colRate = new TableColumn<>("Rate");
        colRate.setPrefWidth(95);
        colRate.setCellValueFactory(v -> new ReadOnlyStringWrapper(money(v.getValue().rate())));
        colRate.setStyle("-fx-alignment: CENTER_RIGHT;");

        TableColumn<ReturnApiClient.Line, String> colTax = new TableColumn<>("Tax");
        colTax.setPrefWidth(95);
        colTax.setCellValueFactory(v -> new ReadOnlyStringWrapper(money(v.getValue().tax())));
        colTax.setStyle("-fx-alignment: CENTER_RIGHT;");

        TableColumn<ReturnApiClient.Line, String> colTotal = new TableColumn<>("Line Amount");
        colTotal.setPrefWidth(115);
        colTotal.setCellValueFactory(v -> new ReadOnlyStringWrapper(money(v.getValue().amount())));
        colTotal.setStyle("-fx-alignment: CENTER_RIGHT; -fx-font-weight: bold;");

        TableColumn<ReturnApiClient.Line, String> colReason = new TableColumn<>("Return Reason");
        colReason.setPrefWidth(180);
        colReason.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().reason())));
        IconFactory.applyTableHeaderIcon(colReason, "notes");

        table.getColumns().addAll(colIndex, colCode, colDesc, colUnit, colQty, colRate, colTax, colTotal, colReason);
        DynamicTableLayoutManager.install(table);

        List<ReturnApiClient.Line> lines = details.lines() != null ? details.lines() : List.of();
        table.setItems(FXCollections.observableArrayList(lines));
        VBox.setVgrow(table, Priority.ALWAYS);

        double sumQty = lines.stream().mapToDouble(ReturnApiClient.Line::quantity).sum();
        double sumTax = lines.stream().mapToDouble(ReturnApiClient.Line::tax).sum();
        double sumTotal = lines.stream().mapToDouble(ReturnApiClient.Line::amount).sum();

        Label lblCount = new Label(lines.size() + (lines.size() == 1 ? " returned line item" : " returned line items"));
        lblCount.getStyleClass().addAll("status-pill", "pill-info");
        lblCount.setGraphic(IconFactory.compactIcon("item", 13));

        Label lblInventoryPill = new Label("Inventory Restoration Tracked");
        lblInventoryPill.getStyleClass().addAll("status-pill", "pill-success");
        lblInventoryPill.setGraphic(IconFactory.compactIcon("complete", 13));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label lblTotals = new Label(String.format(Locale.ROOT, "Total Qty: %,.2f   •   Tax: %s   •   Return Total: %s",
                sumQty, money(sumTax), money(sumTotal)));
        lblTotals.getStyleClass().addAll("inspection-footer-totals", "summary-amount");

        HBox footer = new HBox(12, lblCount, lblInventoryPill, spacer, lblTotals);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(8, 12, 8, 12));
        footer.getStyleClass().addAll("inspection-card", "erp-detail-drawer-card");

        VBox container = new VBox(8, table, footer);
        container.setPadding(new Insets(8, 0, 0, 0));
        VBox.setVgrow(container, Priority.ALWAYS);
        return container;
    }

    private static Node buildRefundsTabContent(ReturnApiClient.Details details, ReturnApiClient api, Dialog<?> dialog, boolean isSales) {
        TableView<ReturnApiClient.RefundRow> table = new TableView<>();
        table.getStyleClass().addAll("approved-table", "erp-table-standard", "invoice-payment-table");
        table.setPlaceholder(new Label("No refund entries recorded yet."));

        TableColumn<ReturnApiClient.RefundRow, String> colDate = new TableColumn<>("Date");
        colDate.setPrefWidth(110);
        colDate.setCellValueFactory(v -> new ReadOnlyStringWrapper(BusinessClock.formatDate(v.getValue().date())));
        IconFactory.applyTableHeaderIcon(colDate, "calendar");

        TableColumn<ReturnApiClient.RefundRow, String> colRef = new TableColumn<>("Reference");
        colRef.setPrefWidth(140);
        colRef.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().reference())));
        IconFactory.applyTableHeaderIcon(colRef, "document");

        TableColumn<ReturnApiClient.RefundRow, String> colMode = new TableColumn<>("Mode");
        colMode.setPrefWidth(110);
        colMode.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().mode())));

        TableColumn<ReturnApiClient.RefundRow, String> colAccount = new TableColumn<>("Bank / Cash Account");
        colAccount.setPrefWidth(160);
        colAccount.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().bankAccount())));

        TableColumn<ReturnApiClient.RefundRow, String> colAmount = new TableColumn<>("Amount");
        colAmount.setPrefWidth(120);
        colAmount.setCellValueFactory(v -> new ReadOnlyStringWrapper(money(v.getValue().amount())));
        colAmount.setStyle("-fx-alignment: CENTER_RIGHT; -fx-font-weight: bold;");
        IconFactory.applyTableHeaderIcon(colAmount, "currency");

        TableColumn<ReturnApiClient.RefundRow, String> colNotes = new TableColumn<>("Notes");
        colNotes.setPrefWidth(200);
        colNotes.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().notes())));

        table.getColumns().addAll(colDate, colRef, colMode, colAccount, colAmount, colNotes);
        DynamicTableLayoutManager.install(table);
        VBox.setVgrow(table, Priority.ALWAYS);

        Label lblSummary = new Label("Loading refund history…");
        lblSummary.getStyleClass().add("muted-label");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button btnRecord = new Button("Record Refund");
        btnRecord.setGraphic(IconFactory.compactIcon("payment", 14));
        btnRecord.getStyleClass().addAll("approved-button", "approved-primary-button");
        btnRecord.setOnAction(e -> {
            dialog.close();
            ReturnRefundContext.select(details.no());
            NavigationManager.getInstance().loadPage("/fxml/pages/ReturnRefund.fxml");
        });

        HBox footer = new HBox(12, lblSummary, spacer, btnRecord);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(8, 6, 4, 6));

        VBox container = new VBox(8, table, footer);
        container.setPadding(new Insets(8, 0, 0, 0));

        UiTaskExecutor.submitLatest("return-inspection-refunds-" + details.no(),
                () -> api.refunds(details.no()),
                records -> {
                    table.getItems().setAll(records);
                    double totalRefunded = records.stream().mapToDouble(ReturnApiClient.RefundRow::amount).sum();
                    lblSummary.setText(String.format(Locale.ROOT,
                            "%d refund record(s) • Total Settled: %s • Pending: %s",
                            records.size(), money(totalRefunded), money(Math.max(0, details.total() - totalRefunded))));
                },
                err -> lblSummary.setText("Failed to load refunds: " + err.getMessage()));

        return container;
    }

    private static Node buildNotesTabContent(ReturnApiClient.Details details, boolean isSales, Dialog<?> dialog) {
        // Card 1: Linked Origin Document & Counterparty
        Label lblDocTitle = new Label("Linked Origin Document");
        lblDocTitle.setGraphic(IconFactory.compactIcon("document", 14));
        lblDocTitle.setGraphicTextGap(6);
        lblDocTitle.getStyleClass().add("inspection-card-title");

        GridPane docGrid = new GridPane();
        docGrid.setHgap(14);
        docGrid.setVgap(8);
        int r1 = 0;
        addDetailRow(docGrid, r1++, "Original Reference", safe(details.invoice()), "document");
        addDetailRow(docGrid, r1++, isSales ? "Customer Name" : "Supplier Name", safe(details.party()), isSales ? "customer" : "supplier");
        addDetailRow(docGrid, r1++, "Commercial Terms", safe(details.paymentTerms()).isBlank() ? "Standard Terms" : details.paymentTerms(), "payment");
        addDetailRow(docGrid, r1++, "Document Classification", isSales ? "Sales Return (Credit Note)" : "Purchase Return (Debit Note)", "return");

        Button btnViewOriginal = new Button("Open Original " + (isSales ? "Invoice" : "Bill") + " (" + details.invoice() + ")");
        btnViewOriginal.setGraphic(IconFactory.compactIcon(isSales ? "sales" : "purchase", 14));
        btnViewOriginal.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnViewOriginal.setOnAction(e -> {
            dialog.close();
            if (isSales) {
                LinkedRecordContext.open("SALE", null, details.invoice(), "VIEW", "Sales Return " + details.no());
                NavigationManager.getInstance().loadPage("/fxml/pages/SalesList.fxml");
            } else {
                LinkedRecordContext.open("PURCHASE", null, details.invoice(), "VIEW", "Purchase Return " + details.no());
                NavigationManager.getInstance().loadPage("/fxml/pages/PurchaseList.fxml");
            }
        });

        Button btnViewNote = new Button("Open Linked " + (isSales ? "Credit Note" : "Debit Note"));
        btnViewNote.setGraphic(IconFactory.compactIcon(isSales ? "credit_note" : "debit_note", 14));
        btnViewNote.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnViewNote.setOnAction(e -> {
            dialog.close();
            if (isSales) {
                LinkedRecordContext.open("CREDIT_NOTE", null, details.no(), "VIEW", details.invoice());
                NavigationManager.getInstance().loadPage("/fxml/pages/CreditNoteRegister.fxml");
            } else {
                LinkedRecordContext.open("DEBIT_NOTE", null, details.no(), "VIEW", details.invoice());
                NavigationManager.getInstance().loadPage("/fxml/pages/DebitNoteRegister.fxml");
            }
        });

        HBox btnRow = new HBox(8, btnViewOriginal, btnViewNote);
        VBox docCard = new VBox(10, lblDocTitle, docGrid, btnRow);
        docCard.getStyleClass().addAll("inspection-card", "erp-detail-drawer-card");
        docCard.setPadding(new Insets(14));
        HBox.setHgrow(docCard, Priority.ALWAYS);

        // Card 2: Financial Settlement Ledger
        Label lblFinTitle = new Label("Financial & Settlement Ledger");
        lblFinTitle.setGraphic(IconFactory.compactIcon("payment", 14));
        lblFinTitle.setGraphicTextGap(6);
        lblFinTitle.getStyleClass().add("inspection-card-title");

        GridPane finGrid = new GridPane();
        finGrid.setHgap(14);
        finGrid.setVgap(8);
        int r2 = 0;
        addDetailRow(finGrid, r2++, "Gross Return Total", money(details.total()), "currency");
        addDetailRow(finGrid, r2++, "Refunded / Settled", money(details.refund()), "complete");
        addDetailRow(finGrid, r2++, "Outstanding Balance", money(Math.max(0, details.total() - details.refund())), "balance");
        addDetailRow(finGrid, r2++, "Settlement State", safe(details.refundStatus()).isBlank() ? "PENDING" : safe(details.refundStatus()), "status");
        addDetailRow(finGrid, r2++, "Operating Currency", safe(details.currency()).isBlank() ? "INR - Indian Rupee" : details.currency(), "currency");

        VBox finCard = new VBox(10, lblFinTitle, finGrid);
        finCard.getStyleClass().addAll("inspection-card", "erp-detail-drawer-card");
        finCard.setPadding(new Insets(14));
        HBox.setHgrow(finCard, Priority.ALWAYS);

        HBox topCards = new HBox(12, docCard, finCard);

        // Card 3: Notes, Return Remarks & Audit Timeline
        Label lblNotesTitle = new Label("Return Remarks & Audit Timeline");
        lblNotesTitle.setGraphic(IconFactory.compactIcon("notes", 14));
        lblNotesTitle.setGraphicTextGap(6);
        lblNotesTitle.getStyleClass().add("inspection-card-title");

        GridPane auditGrid = new GridPane();
        auditGrid.setHgap(14);
        auditGrid.setVgap(8);
        int r3 = 0;
        addDetailRow(auditGrid, r3++, "Created Timestamp", BusinessClock.formatTimestamp(details.createdAt()), "calendar");
        addDetailRow(auditGrid, r3++, "Last Modified", BusinessClock.formatTimestamp(details.updatedAt()), "calendar");
        addDetailRow(auditGrid, r3++, "Ledger Revision", "Revision " + details.rowVersion(), "notes");

        Label lblRemarksCaption = new Label("Return Remarks & Explanation:");
        lblRemarksCaption.getStyleClass().add("inspection-card-caption");

        Label lblRemarksValue = new Label(safe(details.notes()).isBlank() ? "No additional return remarks recorded." : details.notes());
        lblRemarksValue.getStyleClass().addAll("inspection-card-value", "inspection-value-bold", "inspection-remarks-box");
        lblRemarksValue.setWrapText(true);

        VBox notesCard = new VBox(10, lblNotesTitle, auditGrid, lblRemarksCaption, lblRemarksValue);
        notesCard.getStyleClass().addAll("inspection-card", "erp-detail-drawer-card");
        notesCard.setPadding(new Insets(14));

        VBox container = new VBox(12, topCards, notesCard);
        container.setPadding(new Insets(8, 0, 0, 0));

        ScrollPane scroll = new ScrollPane(container);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().addAll("erp-inner-scroll", "inspection-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return scroll;
    }

    private static void addDetailRow(GridPane grid, int row, String caption, String value, String semantic) {
        DocumentInspectionScaffold.addDetailRow(grid, row, caption, value, semantic);
    }

    private static HBox buildActionDock(ReturnApiClient.Details details, boolean isSales, Dialog<?> dialog, StackPane host, ReturnApiClient api, SupportApiClient support, Runnable onUpdated) {
        HBox dock = new HBox(8);
        dock.setAlignment(Pos.CENTER_LEFT);
        dock.getStyleClass().add("inspection-action-dock");
        dock.setPadding(new Insets(10, 0, 0, 0));

        boolean isCancelled = "CANCELLED".equalsIgnoreCase(safe(details.status()).trim()) || "DELETED".equalsIgnoreCase(safe(details.status()).trim());
        boolean isApproved = "APPROVED".equalsIgnoreCase(safe(details.status()).trim());
        boolean isPending = "PENDING APPROVAL".equalsIgnoreCase(safe(details.status()).trim());
        boolean canApprove = PermissionService.allowed(isSales ? "SALES.APPROVE" : "PURCHASE.APPROVE");

        // 1. Edit Reason
        Button btnEditReason = new Button("Edit Reason");
        btnEditReason.setGraphic(IconFactory.compactIcon("edit", 14));
        btnEditReason.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnEditReason.setDisable(isCancelled);
        if (isCancelled) {
            btnEditReason.setTooltip(new Tooltip("Cancelled or deleted returns cannot be edited."));
        } else {
            btnEditReason.setTooltip(new Tooltip("Edit reason for " + details.no()));
        }
        btnEditReason.setOnAction(e -> {
            OwnedTextInputDialog td = new OwnedTextInputDialog(safe(details.notes()));
            td.setTitle("Edit Return Reason");
            td.setHeaderText("Update reason for " + details.no());
            td.setContentText("Reason:");
            td.showAndWait().map(String::trim).filter(r -> !r.isBlank()).ifPresent(newReason -> {
                UiTaskExecutor.submitSerial("return-update-reason-" + details.no(), () -> {
                    api.update(details.no(), "reason", newReason, details.rowVersion());
                    return api.details(details.no());
                }, updatedDetails -> {
                    ScreenRefreshPolicy.invalidate(isSales ? "sales-returns" : "purchase-returns");
                    AppDialogService.success(dialog.getDialogPane(), "Reason Updated", "Return reason was updated successfully.");
                    if (onUpdated != null) onUpdated.run();
                    if (updatedDetails != null) {
                        renderContent(dialog, host, updatedDetails, isSales, api, support, onUpdated);
                    }
                }, failure -> AppDialogService.error(dialog.getDialogPane(), "Update Failed", failure.getMessage()));
            });
        });

        // 2. Open Original Invoice / Purchase Bill
        Button btnOriginal = new Button(isSales ? "Original Invoice (" + details.invoice() + ")" : "Original Purchase (" + details.invoice() + ")");
        btnOriginal.setGraphic(IconFactory.compactIcon(isSales ? "sales" : "purchase", 14));
        btnOriginal.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnOriginal.setTooltip(new Tooltip("View original " + (isSales ? "sales invoice " : "purchase bill ") + details.invoice()));
        btnOriginal.setOnAction(e -> {
            dialog.close();
            if (isSales) {
                LinkedRecordContext.open("SALE", null, details.invoice(), "VIEW", "Sales Return " + details.no());
                NavigationManager.getInstance().loadPage("/fxml/pages/SalesList.fxml");
            } else {
                LinkedRecordContext.open("PURCHASE", null, details.invoice(), "VIEW", "Purchase Return " + details.no());
                NavigationManager.getInstance().loadPage("/fxml/pages/PurchaseList.fxml");
            }
        });

        // 3. Record Refund
        boolean canRefund = isApproved && !isCancelled;
        Button btnRefund = new Button("Record Refund");
        btnRefund.setGraphic(IconFactory.compactIcon("payment", 14));
        btnRefund.getStyleClass().addAll("approved-button", canRefund ? "approved-primary-button" : "approved-secondary-button");
        btnRefund.setDisable(!canRefund);
        if (!isApproved) {
            btnRefund.setTooltip(new Tooltip("Return approval required before recording refund / settlement."));
        } else if (isCancelled) {
            btnRefund.setTooltip(new Tooltip("Cancelled return cannot be refunded."));
        } else {
            btnRefund.setTooltip(new Tooltip("Record refund / settlement for " + details.no()));
        }
        btnRefund.setOnAction(e -> {
            dialog.close();
            ReturnRefundContext.select(details.no());
            NavigationManager.getInstance().loadPage("/fxml/pages/ReturnRefund.fxml");
        });

        // 4. Print / PDF
        Button btnPdf = new Button("Print / PDF");
        btnPdf.setGraphic(IconFactory.compactIcon("print", 14));
        btnPdf.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnPdf.setOnAction(e -> {
            UiTaskExecutor.submitAction("return-pdf-" + details.no(), () -> {
                return ManagedInvoicePdfService.refund(details.no(), isSales);
            }, path -> {
                try {
                    if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(path.toFile());
                } catch (Exception ex) {
                    AppDialogService.error(dialog.getDialogPane(), "Failed to open PDF", ex.getMessage());
                }
            }, err -> AppDialogService.error(dialog.getDialogPane(), "PDF generation failed", err.getMessage()));
        });

        // 5. Excel
        Button btnExcel = new Button("Excel");
        btnExcel.setGraphic(IconFactory.compactIcon("excel", 14));
        btnExcel.getStyleClass().addAll("approved-button", "approved-emerald-button");
        btnExcel.setOnAction(e -> {
            UiTaskExecutor.submitAction("return-excel-" + details.no(), () -> {
                return ExcelOutputService.generate(
                        isSales ? DocumentType.SALES_RETURN : DocumentType.PURCHASE_RETURN,
                        details.no()
                );
            }, path -> {
                try {
                    if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(path.toFile());
                } catch (Exception ex) {
                    AppDialogService.error(dialog.getDialogPane(), "Failed to open Excel", ex.getMessage());
                }
            }, err -> AppDialogService.error(dialog.getDialogPane(), "Excel export failed", err.getMessage()));
        });

        // 6. Email
        Button btnEmail = new Button("Email");
        btnEmail.setGraphic(IconFactory.compactIcon("email", 14));
        btnEmail.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnEmail.setOnAction(e -> {
            UiTaskExecutor.submitAction("return-prepare-email-" + details.no(), () -> {
                String recipient = "";
                try {
                    recipient = safe(support.returnPartyEmail(details.no()));
                } catch (Exception ex) {
                    recipient = "";
                }
                Path pdf = ManagedInvoicePdfService.refund(details.no(), isSales);
                MessageTemplateService.FormattedMessage msg = isSales ?
                        MessageTemplateService.formatSalesReturnEmail(details.no(), details.party(), details.date(), details.total()) :
                        MessageTemplateService.formatPurchaseReturnEmail(details.no(), details.party(), details.date(), details.total());
                String sigImg = MessageTemplateService.getSignatureImagePath();
                Path sigPath = (sigImg != null && !sigImg.isBlank()) ? Path.of(sigImg) : null;
                List<MessageTemplateService.LineItemPreview> returnItems = new ArrayList<>();
                if (details.lines() != null) {
                    for (var l : details.lines()) {
                        if (l == null) continue;
                        String qStr = (Math.abs(l.quantity() - Math.rint(l.quantity())) < 0.0001
                                ? String.valueOf(Math.round(l.quantity()))
                                : String.format(Locale.ROOT, "%.2f", l.quantity()))
                                + (l.unit() == null || l.unit().isBlank() ? "" : " " + l.unit().trim());
                        returnItems.add(new MessageTemplateService.LineItemPreview(
                                safe(l.name()).isBlank() ? safe(l.code()) : l.name(),
                                "-",
                                qStr,
                                money(l.rate()),
                                money(l.tax()),
                                money(l.amount())
                        ));
                    }
                }
                double balance = Math.max(0.0, details.total() - details.refund());
                String badge = !safe(details.status()).isBlank() ? details.status() : (isSales ? "SALES RETURN" : "PURCHASE RETURN");
                var richCtx = MessageTemplateService.RichEmailContext.forSettlement(
                        details.party(),
                        details.date(),
                        null,
                        null,
                        null,
                        details.invoice(),
                        null,
                        null,
                        null,
                        returnItems
                );
                return new EmailTransmissionDialog.EmailDraft(
                        isSales ? "Transmit Sales Return via Email" : "Transmit Purchase Return via Email",
                        isSales ? "Direct SMTP delivery to customer billing contact" : "Direct SMTP delivery to supplier billing contact",
                        isSales ? "Sales Return" : "Purchase Return",
                        details.no(),
                        recipient,
                        msg.subject(),
                        msg.body(),
                        pdf,
                        sigPath,
                        isSales ? "sales_return" : "purchase_return",
                        MessageTemplateService.buildPublicPaymentStatusUrl(details.no(), details.total()),
                        details.total(),
                        details.refund(),
                        balance,
                        badge,
                        isSales ? "SALES_RETURN" : "PURCHASE_RETURN",
                        null,
                        richCtx
                );
            }, draft -> {
                Optional<EmailTransmissionDialog.TransmissionResult> opt = EmailTransmissionDialog.show(dialog.getDialogPane(), draft);
                if (opt.isEmpty()) return;
                EmailTransmissionDialog.TransmissionResult result = opt.get();
                LiveOperationDialog.run(dialog.getDialogPane(), "Sending " + (isSales ? "Sales" : "Purchase") + " Return Email", "email", "Connecting to SMTP server...", reporter -> {
                    reporter.stage(1, 2, "Connecting to SMTP and transmitting email to " + result.recipientEmail() + "...");
                    EmailService.send(draft, result);
                    reporter.stage(2, 2, "Email delivery complete.");
                    reporter.log("Delivered return note #" + details.no() + " to " + result.recipientEmail());
                }, () -> {
                    AppDialogService.success(dialog.getDialogPane(), "Email sent", "Return #" + details.no() + " emailed successfully to " + result.recipientEmail() + ".");
                    if (onUpdated != null) onUpdated.run();
                }, failure -> AppDialogService.error(dialog.getDialogPane(), "Email delivery failed", failure.getMessage()));
            }, failure -> AppDialogService.error(dialog.getDialogPane(), "Failed to prepare email draft", failure.getMessage()));
        });

        // 7. Audit Trail
        Button btnAudit = new Button("Audit Trail");
        btnAudit.setGraphic(IconFactory.compactIcon("history", 14));
        btnAudit.getStyleClass().addAll("approved-button", "approved-slate-button");
        btnAudit.setOnAction(e -> {
            String module = isSales ? "SALES_RETURN" : "PURCHASE_RETURN";
            UiTaskExecutor.submitLatest("return-audit-" + details.no(),
                    () -> support.resolveRecord(module, details.no()),
                    res -> {
                        if (res.found() && res.recordId() != null) {
                            ActivityTimelineDialog.show(dialog.getDialogPane(), module, res.recordId().intValue(), details.no());
                        }
                    },
                    err -> AppDialogService.error(dialog.getDialogPane(), "Audit record not found", err.getMessage()));
        });

        // 8. View Posting Flow
        Button btnPostingFlow = new Button("View Posting Flow");
        btnPostingFlow.setGraphic(IconFactory.compactIcon("status", 14));
        btnPostingFlow.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnPostingFlow.setTooltip(new Tooltip("Inspect Reason-Driven Return Posting, Stock Movement & Statutory GST Impact"));
        btnPostingFlow.setOnAction(e -> PostingFlowDialog.show(dialog.getDialogPane(), isSales ? "SALES_RETURN" : "PURCHASE_RETURN", details.no()));

        // 9. E-Way Bill Center
        Button btnEWayBill = new Button("E-Way Bill Center");
        btnEWayBill.setGraphic(IconFactory.compactIcon("delivery", 14));
        btnEWayBill.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnEWayBill.setTooltip(new Tooltip("Open E-Way Bill Center for Return Consignment Transit"));
        btnEWayBill.setOnAction(e -> {
            dialog.close();
            NavigationManager.navigateOrReport("/fxml/pages/EWayBillCenter.fxml");
        });

        Button btnApprove = null;
        Button btnReject = null;
        // Approval Buttons if pending
        if (isPending && canApprove) {
            btnApprove = new Button("Approve Return");
            btnApprove.setGraphic(IconFactory.compactIcon("complete", 14));
            btnApprove.getStyleClass().addAll("approved-button", "approved-success-button");
            Button finalBtnApprove = btnApprove;
            btnApprove.setOnAction(e -> {
                finalBtnApprove.setDisable(true);
                UiTaskExecutor.submitAction("return-approve-" + details.no(), () -> {
                    ReturnWorkflowService.approve(details.no());
                    return api.details(details.no());
                }, updatedDetails -> {
                    ScreenRefreshPolicy.invalidate(isSales ? "sales-returns" : "purchase-returns");
                    NotificationService.add(details.no() + " approved.");
                    AppDialogService.success(dialog.getDialogPane(), "Approved", "Return " + details.no() + " approved successfully.");
                    if (onUpdated != null) onUpdated.run();
                    if (updatedDetails != null) {
                        renderContent(dialog, host, updatedDetails, isSales, api, support, onUpdated);
                    }
                }, ex -> {
                    finalBtnApprove.setDisable(false);
                    AppDialogService.error(dialog.getDialogPane(), "Approval failed", ex.getMessage());
                });
            });

            btnReject = new Button("Reject Return");
            btnReject.setGraphic(IconFactory.compactIcon("cancel", 14));
            btnReject.getStyleClass().addAll("approved-button", "approved-danger-button");
            Button finalBtnReject = btnReject;
            btnReject.setOnAction(e -> {
                OwnedTextInputDialog td = new OwnedTextInputDialog();
                td.setTitle("Reject Return");
                td.setHeaderText("Reject " + details.no());
                td.setContentText("Reason:");
                td.showAndWait().map(String::trim).filter(r -> !r.isBlank()).ifPresent(reason -> {
                    finalBtnReject.setDisable(true);
                    UiTaskExecutor.submitAction("return-reject-" + details.no(), () -> {
                        ReturnWorkflowService.reject(details.no(), reason);
                        return api.details(details.no());
                    }, updatedDetails -> {
                        ScreenRefreshPolicy.invalidate(isSales ? "sales-returns" : "purchase-returns");
                        NotificationService.add(details.no() + " rejected.");
                        AppDialogService.success(dialog.getDialogPane(), "Rejected", "Return " + details.no() + " was rejected.");
                        if (onUpdated != null) onUpdated.run();
                        if (updatedDetails != null) {
                            renderContent(dialog, host, updatedDetails, isSales, api, support, onUpdated);
                        }
                    }, ex -> {
                        finalBtnReject.setDisable(false);
                        AppDialogService.error(dialog.getDialogPane(), "Rejection failed", ex.getMessage());
                    });
                });
            });
        }

        HBox actionsContainer = new HBox(8);
        actionsContainer.setAlignment(Pos.CENTER_LEFT);
        actionsContainer.getChildren().addAll(btnEditReason, btnOriginal, btnRefund, btnPdf, btnExcel, btnEmail, btnAudit, btnPostingFlow, btnEWayBill);
        if (btnApprove != null) actionsContainer.getChildren().add(btnApprove);
        if (btnReject != null) actionsContainer.getChildren().add(btnReject);

        for (Node node : actionsContainer.getChildren()) {
            if (node instanceof Region r) r.setMinWidth(Region.USE_PREF_SIZE);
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

    private static String money(double value) {
        return DocumentInspectionScaffold.money(value);
    }

    private static String safe(String s) {
        return DocumentInspectionScaffold.safe(s);
    }
}
