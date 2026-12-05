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
import javafx.stage.FileChooser;
import javafx.stage.Window;
import org.example.api.support.SupportApiClient;
import org.example.controller.EmailTransmissionDialog;
import org.example.controller.LinkedRecordContext;
import org.example.controller.PurchaseScreenContext;
import org.example.documentstudio.service.ExcelOutputService;
import org.example.model.Party;
import org.example.model.Purchase;
import org.example.model.PurchaseCharge;
import org.example.model.PurchaseLine;
import org.example.navigation.NavigationManager;
import org.example.service.*;
import org.example.theme.ThemeManager;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.*;

/**
 * Centered, spacious Document Inspection Window Pop-up for Purchase Orders / Invoices.
 * Replaces the cramped inline side drawer with a rich, multi-tab inspection interface.
 */
public final class PurchaseDocumentInspectionDialog {

    private PurchaseDocumentInspectionDialog() {}

    public static void show(Node ownerNode, Purchase purchaseSummary, SupportApiClient supportClient, Runnable onUpdated) {
        if (purchaseSummary == null) return;

        final Purchase currentPurchase = purchaseSummary;
        final SupportApiClient support = (supportClient != null) ? supportClient : new SupportApiClient();
        final PurchaseService purchaseService = new PurchaseService();

        var shell = DocumentInspectionScaffold.createShell(ownerNode,
                "Purchase Invoice — " + currentPurchase.getInvoiceNo(),
                "purchase-inspection-dialog");

        java.util.concurrent.atomic.AtomicReference<Purchase> resolvedPurchaseRef = new java.util.concurrent.atomic.AtomicReference<>(currentPurchase);

        // Instant Shell Mount (0ms): render Header Hero, Metric Cards, Tabs, and Action Dock synchronously
        renderContent(shell.dialog(), shell.host(), currentPurchase, resolvedPurchaseRef, purchaseService, support, onUpdated);

        shell.dialog().showAndWait();
    }

    private static void renderContent(Dialog<?> dialog, StackPane host, Purchase currentPurchase, java.util.concurrent.atomic.AtomicReference<Purchase> resolvedPurchaseRef, PurchaseService purchaseService, SupportApiClient support, Runnable onUpdated) {
        // Header Hero
        HBox headerHero = buildHeaderHero(currentPurchase, dialog);

        // Overview Cards
        HBox metricStrip = buildOverviewCards(currentPurchase);

        // TabPane
        TabPane tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabPane.getStyleClass().addAll("erp-inspection-tabs", "approved-tab-pane");
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        // Tab 1: Inward Items
        // Tab 1: Purchased Items (Pre-mounted, lines stream in background)
        Tab itemsTab = new Tab("Purchased Items" + (currentPurchase.getLines() != null && !currentPurchase.getLines().isEmpty() ? " (" + currentPurchase.getLines().size() + ")" : ""));
        itemsTab.setGraphic(IconFactory.compactIcon("item", 14));
        itemsTab.setContent(buildItemsTabContent(currentPurchase, resolvedPurchaseRef, purchaseService, itemsTab));

        // Tab 2: Payments & Allocations (Pre-mounted, data streams in background; 0ms tab switch)
        Tab paymentsTab = new Tab("Payments & Allocations");
        paymentsTab.setGraphic(IconFactory.compactIcon("payment", 14));
        paymentsTab.setContent(buildPaymentsTabContent(currentPurchase, support, dialog, onUpdated));

        // Tab 3: Document Attachments (Pre-mounted, metadata streams in background; 0ms tab switch)
        Tab attachmentsTab = new Tab("Attachments");
        attachmentsTab.setGraphic(IconFactory.compactIcon("document", 14));
        attachmentsTab.setContent(buildAttachmentsTabContent(currentPurchase, support, dialog));

        // Tab 4: Logistics & Notes (Instant mount, all fields already in-memory; 0ms tab switch)
        Tab logisticsTab = new Tab("Logistics & Terms");
        logisticsTab.setGraphic(IconFactory.compactIcon("delivery", 14));
        logisticsTab.setContent(buildLogisticsTabContent(currentPurchase));

        Tab linkagesTab = new Tab("Linked Records");
        linkagesTab.setGraphic(IconFactory.compactIcon("link", 14));
        linkagesTab.setContent(InvoicePaymentDetailsDialog.buildDocumentLinkagesNode(dialog, "PURCHASE", currentPurchase.getId(), currentPurchase.getInvoiceNo()));

        tabPane.getTabs().addAll(itemsTab, paymentsTab, linkagesTab, attachmentsTab, logisticsTab);

        // Action Dock
        HBox actionDock = buildActionDock(currentPurchase, resolvedPurchaseRef, dialog, purchaseService, support, onUpdated);

        VBox contentBox = DocumentInspectionScaffold.assembleContent(headerHero, metricStrip, tabPane, actionDock);
        host.getChildren().setAll(contentBox);
    }

    private static HBox buildHeaderHero(Purchase purchase, Dialog<?> dialog) {
        String dateStr = purchase.getInvoiceDate() != null ? BusinessClock.formatDate(purchase.getInvoiceDate()) : "—";
        String timeStr = purchase.getCreatedAt() != null && !purchase.getCreatedAt().isBlank()
                ? BusinessClock.formatTimestamp(purchase.getCreatedAt())
                : "";
        String meta = "Purchase Date: " + dateStr + (timeStr.isBlank() ? "" : "  •  Created: " + timeStr);

        String docStatus = safe(purchase.getDocumentStatus()).toUpperCase(Locale.ROOT);
        if (docStatus.isBlank()) docStatus = "PENDING APPROVAL";
        Label docStatusPill = DocumentInspectionScaffold.createPill(docStatus,
                docStatus.equals("APPROVED") ? "pill-success" : docStatus.contains("REJECT") || docStatus.contains("CANCEL") ? "pill-danger" : "pill-warning",
                docStatus.equals("APPROVED") ? "complete" : docStatus.contains("REJECT") ? "error" : "reminder");

        String payStatus = safe(purchase.getPaymentStatus()).toUpperCase(Locale.ROOT);
        if (payStatus.isBlank()) payStatus = "PENDING";
        Label payStatusPill = DocumentInspectionScaffold.createPill(payStatus,
                payStatus.equals("PAID") ? "pill-success" : payStatus.equals("PARTIAL") ? "pill-warning" : "pill-danger",
                payStatus.equals("PAID") ? "payment" : payStatus.equals("PARTIAL") ? "balance" : "reminder");

        List<Node> pills = new ArrayList<>();
        pills.add(docStatusPill);
        pills.add(payStatusPill);

        String retStatus = safe(purchase.getReturnStatus()).toUpperCase(Locale.ROOT);
        if (!retStatus.isBlank() && !"N/A".equals(retStatus)) {
            pills.add(DocumentInspectionScaffold.createPill(retStatus, "pill-warning", "return"));
        }

        return DocumentInspectionScaffold.buildHeaderHero(dialog, "purchase", "PURCHASE INVOICE", purchase.getInvoiceNo(), meta, pills);
    }

    private static HBox buildOverviewCards(Purchase purchase) {
        Party supp = purchase.getSupplier();
        String supplierName = supp != null ? safe(supp.getName()) : "Unknown Supplier";
        String mobile = supp != null && !safe(supp.getPhone()).isBlank() ? supp.getPhone() : "—";
        String gstin = supp != null && !safe(supp.getGstin()).isBlank() ? supp.getGstin() : (!safe(purchase.getBillingGstin()).isBlank() ? purchase.getBillingGstin() : "Unregistered");
        VBox card1 = DocumentInspectionScaffold.createSummaryCard("Supplier Details", "supplier",
                List.of(
                        new DocumentInspectionScaffold.FieldPair("Party Name", supplierName, "supplier", true),
                        new DocumentInspectionScaffold.FieldPair("Contact Mobile", mobile, "phone", false),
                        new DocumentInspectionScaffold.FieldPair("Supplier GSTIN", gstin, "tax", false)
                ));

        String retStatus = safe(purchase.getReturnStatus()).toUpperCase(Locale.ROOT);
        boolean hasReturn = !retStatus.isBlank() && !"N/A".equals(retStatus);
        double returnAmt = purchase.getApprovedReturnAmount() > 0 ? purchase.getApprovedReturnAmount() : (retStatus.contains("FULLY") ? purchase.getTotalAmount() : 0.0);
        double netPurchase = Math.max(0.0, purchase.getTotalAmount() - returnAmt);

        List<DocumentInspectionScaffold.FieldPair> card2Fields = new ArrayList<>();
        card2Fields.add(new DocumentInspectionScaffold.FieldPair("Taxable Subtotal", money(purchase.getSubtotal()), "currency", false));
        card2Fields.add(new DocumentInspectionScaffold.FieldPair("GST Amount", money(purchase.getGstAmount()), "tax", false));
        if (hasReturn && returnAmt > 0) {
            card2Fields.add(new DocumentInspectionScaffold.FieldPair("Original Bill", money(purchase.getTotalAmount()), "currency", false));
            card2Fields.add(new DocumentInspectionScaffold.FieldPair("Return / Debit", "- " + money(returnAmt), "return", true));
            card2Fields.add(new DocumentInspectionScaffold.FieldPair("Net Bill Value", money(netPurchase), "currency", true));
        } else {
            card2Fields.add(new DocumentInspectionScaffold.FieldPair("Total Purchase", money(purchase.getTotalAmount()), "currency", true));
        }
        VBox card2 = DocumentInspectionScaffold.createSummaryCard("Purchase Breakdown", "currency", card2Fields);

        String dueStr = purchase.getDueDate() != null ? BusinessClock.formatDate(purchase.getDueDate()) : "Not set";
        List<DocumentInspectionScaffold.FieldPair> card3Fields = new ArrayList<>();
        card3Fields.add(new DocumentInspectionScaffold.FieldPair("Total Paid", money(purchase.getPaidAmount()), "complete", false));
        if (hasReturn && purchase.getSettledReturnAmount() > 0) {
            card3Fields.add(new DocumentInspectionScaffold.FieldPair("Refund Received", "- " + money(purchase.getSettledReturnAmount()), "payment", false));
        } else if (hasReturn && retStatus.contains("FULLY")) {
            card3Fields.add(new DocumentInspectionScaffold.FieldPair("Return Settlement", "Fully Debited / Refunded", "return", false));
        }
        card3Fields.add(new DocumentInspectionScaffold.FieldPair("Pending Payable", money(purchase.getBalanceAmount()), purchase.getBalanceAmount() > .009 ? "balance" : "complete", true));
        card3Fields.add(new DocumentInspectionScaffold.FieldPair("Payment Due", dueStr, "calendar", false));
        VBox card3 = DocumentInspectionScaffold.createSummaryCard("Disbursement Status", "payment", card3Fields);

        String gstType = !safe(purchase.getGstType()).isBlank() ? purchase.getGstType() : "Standard";
        String refNo = !safe(purchase.getReferenceNo()).isBlank() ? purchase.getReferenceNo() : "—";
        String transporter = !safe(purchase.getTransporter()).isBlank() ? purchase.getTransporter() : "Direct";
        VBox card4 = DocumentInspectionScaffold.createSummaryCard("Tax & Logistics", "delivery",
                List.of(
                        new DocumentInspectionScaffold.FieldPair("Supplier Ref", refNo, "document", false),
                        new DocumentInspectionScaffold.FieldPair("GST Treatment", gstType, "tax", false),
                        new DocumentInspectionScaffold.FieldPair("Transporter", transporter, "delivery", false)
                ));

        return DocumentInspectionScaffold.createSummaryStrip(card1, card2, card3, card4);
    }

    private static Node buildItemsTabContent(Purchase purchase, java.util.concurrent.atomic.AtomicReference<Purchase> resolvedPurchaseRef, PurchaseService purchaseService, Tab itemsTab) {
        TableView<PurchaseLine> table = new TableView<>();
        table.getStyleClass().addAll("approved-table", "erp-table-standard", "inspection-items-table");
        table.setPlaceholder(new Label("No line items associated with this purchase invoice."));

        table.setFixedCellSize(36.0);

        TableColumn<PurchaseLine, Number> colIndex = new TableColumn<>("#");
        colIndex.setPrefWidth(46);
        colIndex.setMinWidth(40);
        colIndex.setSortable(false);
        colIndex.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(table.getItems().indexOf(v.getValue()) + 1));
        colIndex.setCellFactory(col -> new TableCell<>() {
            { setAlignment(Pos.CENTER); }
            @Override protected void updateItem(Number item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : String.valueOf(item));
            }
        });
        IconFactory.applyTableHeaderIcon(colIndex, "index");

        TableColumn<PurchaseLine, String> colCode = new TableColumn<>("Item Code");
        colCode.setPrefWidth(125);
        colCode.setMinWidth(95);
        colCode.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().getItemCode())));
        colCode.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().addAll("erp-table-link-cell", "erp-table-value-colour-blue");
                setCursor(javafx.scene.Cursor.HAND);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    setTooltip(null);
                    setOnMouseClicked(null);
                    return;
                }
                setText(item);
                setTooltip(new Tooltip("Item: " + item + " (Click to copy code)"));
                setOnMouseClicked(e -> {
                    if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                        Clipboard clipboard = Clipboard.getSystemClipboard();
                        ClipboardContent content = new ClipboardContent();
                        content.putString(item);
                        clipboard.setContent(content);
                        AppDialogService.info(getTableView(), "Copied", item + " copied to clipboard.");
                    }
                });
            }
        });
        IconFactory.applyTableHeaderIcon(colCode, "item");

        TableColumn<PurchaseLine, String> colDesc = new TableColumn<>("Item Description");
        colDesc.setPrefWidth(220);
        colDesc.setMinWidth(150);
        colDesc.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().getItemDescription())));
        colDesc.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().add("erp-table-value-colour-purple");
                setAlignment(Pos.CENTER_LEFT);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item);
            }
        });
        IconFactory.applyTableHeaderIcon(colDesc, "document");

        TableColumn<PurchaseLine, String> colHsn = new TableColumn<>("HSN / SAC");
        colHsn.setPrefWidth(95);
        colHsn.setMinWidth(75);
        colHsn.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().getItemHsn())));
        colHsn.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().add("erp-table-value-colour-indigo");
                setAlignment(Pos.CENTER_LEFT);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item);
            }
        });
        IconFactory.applyTableHeaderIcon(colHsn, "tax");

        TableColumn<PurchaseLine, String> colUnit = new TableColumn<>("Unit");
        colUnit.setPrefWidth(70);
        colUnit.setMinWidth(55);
        colUnit.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().getItemUnit())));
        colUnit.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().add("erp-table-value-colour-teal");
                setAlignment(Pos.CENTER_LEFT);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item);
            }
        });
        IconFactory.applyTableHeaderIcon(colUnit, "unit");

        TableColumn<PurchaseLine, String> colQty = new TableColumn<>("Quantity");
        colQty.setPrefWidth(85);
        colQty.setMinWidth(70);
        colQty.setCellValueFactory(v -> new ReadOnlyStringWrapper(String.format(Locale.ROOT, "%,.2f", v.getValue().getQuantity())));
        colQty.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().add("erp-table-value-colour-orange");
                setAlignment(Pos.CENTER_RIGHT);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item);
            }
        });
        IconFactory.applyTableHeaderIcon(colQty, "quantity");

        TableColumn<PurchaseLine, String> colRate = new TableColumn<>("Rate");
        colRate.setPrefWidth(95);
        colRate.setMinWidth(75);
        colRate.setCellValueFactory(v -> new ReadOnlyStringWrapper(money(v.getValue().getRate())));
        colRate.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().add("erp-table-value-colour-green");
                setAlignment(Pos.CENTER_RIGHT);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item);
            }
        });
        IconFactory.applyTableHeaderIcon(colRate, "rate");

        TableColumn<PurchaseLine, String> colDiscount = new TableColumn<>("Discount");
        colDiscount.setPrefWidth(95);
        colDiscount.setMinWidth(75);
        colDiscount.setCellValueFactory(v -> {
            double dAmt = v.getValue().getDiscountAmount();
            double dPct = v.getValue().getDiscountPercent();
            if (dAmt > 0.009) return new ReadOnlyStringWrapper(money(dAmt) + " (" + String.format(Locale.ROOT, "%.1f%%", dPct) + ")");
            return new ReadOnlyStringWrapper("—");
        });
        colDiscount.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().add("erp-table-value-colour-orange");
                setAlignment(Pos.CENTER_RIGHT);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item);
            }
        });
        IconFactory.applyTableHeaderIcon(colDiscount, "discount");

        TableColumn<PurchaseLine, String> colGst = new TableColumn<>("GST %");
        colGst.setPrefWidth(80);
        colGst.setMinWidth(65);
        colGst.setCellValueFactory(v -> new ReadOnlyStringWrapper(String.format(Locale.ROOT, "%.1f%%", v.getValue().getGstPercent())));
        colGst.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().add("erp-table-value-colour-orange");
                setAlignment(Pos.CENTER_RIGHT);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item);
            }
        });
        IconFactory.applyTableHeaderIcon(colGst, "tax");

        TableColumn<PurchaseLine, String> colTax = new TableColumn<>("GST Amount");
        colTax.setPrefWidth(100);
        colTax.setMinWidth(80);
        colTax.setCellValueFactory(v -> new ReadOnlyStringWrapper(money(v.getValue().getGstAmount())));
        colTax.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().add("erp-table-value-colour-teal");
                setAlignment(Pos.CENTER_RIGHT);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item);
            }
        });
        IconFactory.applyTableHeaderIcon(colTax, "tax-amount");

        TableColumn<PurchaseLine, String> colTotal = new TableColumn<>("Line Total");
        colTotal.setPrefWidth(120);
        colTotal.setMinWidth(100);
        colTotal.setCellValueFactory(v -> new ReadOnlyStringWrapper(money(v.getValue().getTotalAmount())));
        colTotal.setCellFactory(col -> new TableCell<>() {
            {
                getStyleClass().add("erp-table-value-colour-green");
                setStyle("-fx-font-weight: bold;");
                setAlignment(Pos.CENTER_RIGHT);
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item);
            }
        });
        IconFactory.applyTableHeaderIcon(colTotal, "total");

        table.getColumns().addAll(colIndex, colCode, colDesc, colHsn, colUnit, colQty, colRate, colDiscount, colGst, colTax, colTotal);
        DynamicTableLayoutManager.install(table);

        List<PurchaseLine> lines = purchase.getLines() != null ? purchase.getLines() : List.of();
        table.setItems(FXCollections.observableArrayList(lines));
        VBox.setVgrow(table, Priority.ALWAYS);

        double sumQty = lines.stream().mapToDouble(PurchaseLine::getQuantity).sum();
        double sumTax = lines.stream().mapToDouble(PurchaseLine::getGstAmount).sum();
        double sumTotal = lines.stream().mapToDouble(PurchaseLine::getTotalAmount).sum();

        Label lblCount = new Label(lines.size() + (lines.size() == 1 ? " line item" : " line items"));
        lblCount.getStyleClass().add("muted-label");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label lblTotals = new Label(String.format(Locale.ROOT, "Total Qty: %,.2f   •   Total Tax: %s   •   Grand Total: %s",
                sumQty, money(sumTax), money(sumTotal)));
        lblTotals.getStyleClass().addAll("inspection-footer-totals", "summary-amount");

        HBox footer = new HBox(12, lblCount, spacer, lblTotals);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(8, 6, 4, 6));

        VBox container = new VBox(8, table, footer);
        Runnable renderCharges = () -> {
            if (purchase.getCharges() != null && !purchase.getCharges().isEmpty()) {
                HBox chargesBox = new HBox(10);
                chargesBox.setAlignment(Pos.CENTER_LEFT);
                chargesBox.setPadding(new Insets(6, 10, 6, 10));
                chargesBox.getStyleClass().add("inspection-charges-box");

                Label chargeTitle = new Label("Additional Charges:");
                chargeTitle.setGraphic(IconFactory.compactIcon("tax", 13));
                chargeTitle.getStyleClass().add("inspection-card-title");
                chargesBox.getChildren().add(chargeTitle);

                for (PurchaseCharge pc : purchase.getCharges()) {
                    Label cPill = new Label(pc.getChargeType() + ": " + money(pc.getAmount()) +
                            (pc.isTaxable() ? " (GST " + String.format(Locale.ROOT, "%.1f%%", pc.getGstPercent()) + ")" : ""));
                    cPill.getStyleClass().addAll("status-pill", "pill-neutral");
                    chargesBox.getChildren().add(cPill);
                }
                container.getChildren().add(1, chargesBox);
            }
        };

        if (purchase.getCharges() != null && !purchase.getCharges().isEmpty()) {
            renderCharges.run();
        }

        // Asynchronously load inward lines if empty, ensuring instant pop-up opening without UI lag
        if (lines.isEmpty() && purchaseService != null && purchase.getInvoiceNo() != null && !purchase.getInvoiceNo().isBlank()) {
            table.setPlaceholder(Classy3DLoadingView.createTableSkeleton("Loading Purchased Items…", "Streaming line items, tax breakdowns, and SKU details for " + purchase.getInvoiceNo()));
            UiTaskExecutor.submitLatest("purchase-inspection-lines-" + purchase.getInvoiceNo(),
                    () -> purchaseService.getByInvoice(purchase.getInvoiceNo()),
                    loaded -> {
                        if (loaded != null && loaded.getLines() != null && !loaded.getLines().isEmpty()) {
                            purchase.setLines(loaded.getLines());
                            if (loaded.getCharges() != null) purchase.setCharges(loaded.getCharges());
                            if (resolvedPurchaseRef != null) resolvedPurchaseRef.set(loaded);
                            table.getItems().setAll(loaded.getLines());
                            double q = loaded.getLines().stream().mapToDouble(PurchaseLine::getQuantity).sum();
                            double t = loaded.getLines().stream().mapToDouble(PurchaseLine::getGstAmount).sum();
                            double m = loaded.getLines().stream().mapToDouble(PurchaseLine::getTotalAmount).sum();
                            lblCount.setText(loaded.getLines().size() + (loaded.getLines().size() == 1 ? " line item" : " line items"));
                            lblTotals.setText(String.format(Locale.ROOT, "Total Qty: %,.2f   •   Total Tax: %s   •   Grand Total: %s",
                                    q, money(t), money(m)));
                            if (itemsTab != null) {
                                itemsTab.setText("Purchased Items (" + loaded.getLines().size() + ")");
                            }
                            if (container.getChildren().size() <= 2) {
                                renderCharges.run();
                            }
                            Classy3DLoadingView.finishTableLoading(table, "No line items associated with this purchase invoice.");
                        } else {
                            Classy3DLoadingView.finishTableLoading(table, "No line items associated with this purchase invoice.");
                            lblCount.setText("0 line items");
                        }
                    },
                    err -> {
                        Classy3DLoadingView.finishTableLoading(table, "Unable to load purchased items: " + err.getMessage());
                        lblCount.setText("0 line items");
                    });
        }

        container.setPadding(new Insets(8, 0, 0, 0));
        return container;
    }

    private static Node buildPaymentsTabContent(Purchase purchase, SupportApiClient support, Dialog<?> dialog, Runnable onUpdated) {
        TableView<SupportApiClient.PaymentRow> table = new TableView<>();
        table.getStyleClass().addAll("approved-table", "erp-table-standard", "invoice-payment-table");
        table.setPlaceholder(Classy3DLoadingView.createTableSkeleton("Loading Payment History…", "Retrieving payment proofs, receipts, and allocations for " + purchase.getInvoiceNo()));

        TableColumn<SupportApiClient.PaymentRow, String> colPaymentRef = new TableColumn<>("Payment Ref");
        colPaymentRef.setPrefWidth(155);
        colPaymentRef.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().paymentReference())));
        IconFactory.applyTableHeaderIcon(colPaymentRef, "link");
        colPaymentRef.setCellFactory(c -> new TableCell<>() {
            private final Hyperlink link = new Hyperlink();
            {
                link.getStyleClass().add("table-link");
                link.setOnAction(e -> {
                    int idx = getIndex();
                    if (idx >= 0 && idx < getTableView().getItems().size()) {
                        SupportApiClient.PaymentRow row = getTableView().getItems().get(idx);
                        if (row.statementTransactionId() != null && row.statementTransactionId() > 0) {
                            dialog.close();
                            org.example.controller.LinkedRecordContext.open(
                                    "BANK_STATEMENT",
                                    row.statementTransactionId().intValue(),
                                    row.statementReference() == null || row.statementReference().isBlank() ? row.reference() : row.statementReference(),
                                    "VIEW",
                                    purchase.getInvoiceNo()
                            );
                            NavigationManager.navigateOrReport("/fxml/pages/BankStatement.fxml");
                        } else {
                            String user = row.createdBy() == null || row.createdBy().isBlank() ? "ADMIN" : row.createdBy();
                            String pmtRef = row.paymentReference() == null || row.paymentReference().isBlank() ? ("#" + row.id()) : row.paymentReference();
                            new OwnedAlert(Alert.AlertType.WARNING,
                                    "No Bank Statement entry exists for Payment Ref " + pmtRef + " as it was settled manually by USER: " + user).showAndWait();
                        }
                    }
                });
            }
            @Override protected void updateItem(String val, boolean empty) {
                super.updateItem(val, empty);
                if (empty || val == null || val.isBlank() || "—".equals(val)) {
                    setGraphic(null);
                    setText(empty ? null : "—");
                } else {
                    link.setText(val);
                    setText(null);
                    setGraphic(link);
                }
            }
        });

        TableColumn<SupportApiClient.PaymentRow, String> colDate = new TableColumn<>("Payment Date");
        colDate.setPrefWidth(110);
        colDate.setCellValueFactory(v -> new ReadOnlyStringWrapper(BusinessClock.formatDate(v.getValue().date())));
        IconFactory.applyTableHeaderIcon(colDate, "calendar");

        TableColumn<SupportApiClient.PaymentRow, String> colRef = new TableColumn<>("Reference No.");
        colRef.setPrefWidth(140);
        colRef.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().reference())));
        IconFactory.applyTableHeaderIcon(colRef, "document");

        TableColumn<SupportApiClient.PaymentRow, String> colParty = new TableColumn<>("Paid To");
        colParty.setPrefWidth(200);
        colParty.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().receivedFrom())));
        IconFactory.applyTableHeaderIcon(colParty, "supplier");

        TableColumn<SupportApiClient.PaymentRow, String> colMode = new TableColumn<>("Payment Mode");
        colMode.setPrefWidth(135);
        colMode.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().mode())));
        colMode.setCellFactory(ignored -> new TableCell<>() {
            @Override protected void updateItem(String val, boolean empty) {
                super.updateItem(val, empty);
                if (empty || val == null || val.isBlank()) {
                    setGraphic(null); setText(null);
                } else if (val.equalsIgnoreCase("Debit Note") || val.equalsIgnoreCase("Credit Note")) {
                    Label pill = new Label(val + " Offset");
                    pill.getStyleClass().addAll("badge-pill", "status-warning");
                    pill.setGraphic(IconFactory.compactIcon("return", 12));
                    setGraphic(pill);
                    setText(null);
                } else {
                    setGraphic(null); setText(val);
                }
            }
        });
        IconFactory.applyTableHeaderIcon(colMode, "payment");

        table.setFixedCellSize(36.0);

        TableColumn<SupportApiClient.PaymentRow, String> colAmount = new TableColumn<>("Amount");
        colAmount.setPrefWidth(130);
        colAmount.setCellValueFactory(v -> new ReadOnlyStringWrapper(money(v.getValue().amount())));
        colAmount.setCellFactory(c -> SemanticTableCells.moneyString("green"));
        IconFactory.applyTableHeaderIcon(colAmount, "currency");

        TableColumn<SupportApiClient.PaymentRow, String> colNotes = new TableColumn<>("Notes / Remarks");
        colNotes.setPrefWidth(220);
        colNotes.setCellValueFactory(v -> new ReadOnlyStringWrapper(safe(v.getValue().notes())));
        IconFactory.applyTableHeaderIcon(colNotes, "notes");

        table.getColumns().addAll(colPaymentRef, colDate, colRef, colParty, colMode, colAmount, colNotes);
        DynamicTableLayoutManager.install(table);
        VBox.setVgrow(table, Priority.ALWAYS);

        Label lblHistorySummary = new Label("Loading disbursement history…");
        lblHistorySummary.getStyleClass().add("muted-label");

        boolean isPaid = purchase.getBalanceAmount() <= 0.009;
        Button btnRecordPayment = new Button("Record Payment");
        btnRecordPayment.setGraphic(IconFactory.compactIcon("payment", 14));
        btnRecordPayment.getStyleClass().addAll("approved-button", "approved-primary-button");
        btnRecordPayment.setDisable(isPaid);
        if (isPaid) {
            btnRecordPayment.setTooltip(new Tooltip("Bill is already fully paid."));
        } else {
            btnRecordPayment.setTooltip(new Tooltip("Record payment for " + purchase.getInvoiceNo() + " (Pending: " + money(purchase.getBalanceAmount()) + ")"));
        }
        btnRecordPayment.setOnAction(e -> {
            dialog.close();
            PurchaseScreenContext.select(purchase.getInvoiceNo());
            NavigationManager.navigateOrReport("/fxml/pages/PurchasePayment.fxml");
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button btnViewLinkages = new Button("View Linkages");
        btnViewLinkages.setGraphic(IconFactory.compactIcon("link", 14));
        btnViewLinkages.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnViewLinkages.setOnAction(e -> InvoicePaymentDetailsDialog.showDocumentLinkagesDialog(
                dialog.getDialogPane(), "PURCHASE", purchase.getId(), purchase.getInvoiceNo(), "Supplier",
                purchase.getSupplier() != null ? purchase.getSupplier().getName() : ""));
        HBox footer = new HBox(12, lblHistorySummary, spacer, btnViewLinkages, btnRecordPayment);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(8, 6, 4, 6));

        VBox container = new VBox(8, table, footer);
        container.setPadding(new Insets(8, 0, 0, 0));

        UiTaskExecutor.submitLatest("purchase-inspection-payments-" + purchase.getId(),
                () -> support.payments("PURCHASE", purchase.getId()),
                records -> {
                    table.getItems().setAll(records);
                    Classy3DLoadingView.finishTableLoading(table, "No payments recorded yet for this purchase invoice.");
                    double recordedSum = records.stream().mapToDouble(SupportApiClient.PaymentRow::amount).sum();
                    lblHistorySummary.setText(String.format(Locale.ROOT,
                            "%d payment(s) recorded • Total Disbursed: %s • Remaining Pending: %s",
                            records.size(), money(recordedSum), money(purchase.getBalanceAmount())));
                },
                err -> {
                    Classy3DLoadingView.finishTableLoading(table, "Unable to load payment history.");
                    lblHistorySummary.setText("Unable to load payment history: " + err.getMessage());
                });

        return container;
    }

    public record InspectionAttachment(
            String category,
            String badgeStyle,
            String fileName,
            String details,
            String iconSemantic,
            AttachmentFetcher fetcher
    ) {
        @FunctionalInterface
        public interface AttachmentFetcher {
            SupportApiClient.DownloadedAttachment fetch() throws Exception;
        }
    }

    private static Node buildAttachmentsTabContent(Purchase purchase, SupportApiClient support, Dialog<?> dialog) {
        ListView<InspectionAttachment> listView = new ListView<>();
        listView.getStyleClass().addAll("approved-table", "erp-table-standard", "inspection-attachments-list");
        listView.setPlaceholder(Classy3DLoadingView.createTableSkeleton("Loading Document Attachments…", "Fetching invoice PDFs, payment receipts, and delivery documents for " + purchase.getInvoiceNo()));
        VBox.setVgrow(listView, Priority.ALWAYS);

        listView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(InspectionAttachment item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label icon = new Label();
                icon.setGraphic(IconFactory.compactIcon(item.iconSemantic(), 18));

                Label pill = new Label(item.category());
                pill.getStyleClass().addAll("status-pill", item.badgeStyle());

                Label name = new Label(item.fileName());
                name.getStyleClass().add("inspection-value-bold");

                HBox titleLine = new HBox(8, name, pill);
                titleLine.setAlignment(Pos.CENTER_LEFT);

                Label meta = new Label(item.details());
                meta.getStyleClass().add("muted-label");

                VBox details = new VBox(2, titleLine, meta);

                Region sp = new Region();
                HBox.setHgrow(sp, Priority.ALWAYS);

                Button btnOpen = new Button("Open File");
                btnOpen.setGraphic(IconFactory.compactIcon("view", 13));
                btnOpen.getStyleClass().addAll("approved-button", "approved-secondary-button");
                btnOpen.setTooltip(new Tooltip("Open and preview file in default application"));
                btnOpen.setOnAction(e -> {
                    UiTaskExecutor.submitAction("view-purchase-att-" + item.fileName().hashCode(), () -> {
                        var downloaded = item.fetcher().fetch();
                        return AttachmentPreviewSupport.materializeRequired(downloaded, item.fileName());
                    }, file -> {
                        try {
                            if (file != null && java.awt.Desktop.isDesktopSupported()) {
                                java.awt.Desktop.getDesktop().open(file.toFile());
                            }
                        } catch (Exception ex) {
                            AppDialogService.error(dialog.getDialogPane(), "Failed to open file", ex.getMessage());
                        }
                    }, ex -> AppDialogService.error(dialog.getDialogPane(), "Failed to open attachment", ex.getMessage()));
                });

                Button btnDownload = new Button("Download");
                btnDownload.setGraphic(IconFactory.compactIcon("download", 13));
                btnDownload.getStyleClass().addAll("approved-button", "approved-secondary-button");
                btnDownload.setTooltip(new Tooltip("Save attachment to disk"));
                btnDownload.setOnAction(e -> {
                    UiTaskExecutor.submitAction("download-purchase-att-" + item.fileName().hashCode(), () -> {
                        return item.fetcher().fetch();
                    }, downloaded -> {
                        if (downloaded == null || downloaded.data() == null) {
                            AppDialogService.error(dialog.getDialogPane(), "Download error", "Attachment file content is empty.");
                            return;
                        }
                        String defaultName = (downloaded.fileName() != null && !downloaded.fileName().isBlank()) ? downloaded.fileName() : item.fileName();
                        String ext = defaultName.contains(".") ? defaultName.substring(defaultName.lastIndexOf('.') + 1) : "bin";
                        String base = defaultName.contains(".") ? defaultName.substring(0, defaultName.lastIndexOf('.')) : defaultName;
                        File target = ExportFeedbackManager.resolveWorkspaceExportFile("Attachments", base, ext);
                        if (target != null) {
                            if (!ExportFeedbackManager.checkFileWriteable(dialog.getDialogPane(), target)) return;
                            try {
                                Files.write(target.toPath(), downloaded.data());
                                ExportFeedbackManager.notifyExportSuccess(dialog.getDialogPane(), target, "Attachment (" + defaultName + ")");
                            } catch (Exception writeEx) {
                                AppDialogService.error(dialog.getDialogPane(), "Save Error", "Attachment Save Failed", writeEx.getMessage());
                            }
                        }
                    }, ex -> AppDialogService.error(dialog.getDialogPane(), "Failed to download", ex.getMessage()));
                });

                HBox actions = new HBox(8, btnOpen, btnDownload);
                actions.setAlignment(Pos.CENTER_RIGHT);

                HBox row = new HBox(12, icon, details, sp, actions);
                row.setAlignment(Pos.CENTER_LEFT);
                setGraphic(row);
            }
        });

        Label statusLabel = new Label("Loading attachments and payment proofs…");
        statusLabel.getStyleClass().add("muted-label");

        Button btnUpload = new Button("Upload Document");
        btnUpload.getStyleClass().addAll("approved-button", "approved-secondary-button", "compact-action-button");
        btnUpload.setGraphic(IconFactory.compactIcon("attachment", 14));

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);
        HBox topBar = new HBox(10, statusLabel, topSpacer, btnUpload);
        topBar.setAlignment(Pos.CENTER_LEFT);

        VBox container = new VBox(8, topBar, listView);
        container.setPadding(new Insets(8, 0, 0, 0));

        UiTaskExecutor.submitLatest("purchase-inspection-attachments-" + purchase.getId(),
                () -> {
                    List<InspectionAttachment> items = new ArrayList<>();
                    Set<String> seenNames = new HashSet<>();

                    // 1. Document attachments from server table
                    try {
                        List<SupportApiClient.AttachmentMeta> docMetas = support.documentAttachments("PURCHASE", purchase.getId());
                        for (var m : docMetas) {
                            seenNames.add(m.fileName().toLowerCase(Locale.ROOT));
                            items.add(new InspectionAttachment(
                                    "Order Attachment",
                                    "pill-info",
                                    m.fileName(),
                                    (m.createdBy() != null && !m.createdBy().isBlank() ? "Uploaded by " + m.createdBy() + "  •  " : "") +
                                            (m.createdAt() != null ? BusinessClock.formatTimestamp(m.createdAt()) : ""),
                                    "document",
                                    () -> support.documentAttachment("PURCHASE", purchase.getId(), m.id())
                            ));
                        }
                    } catch (Exception ignored) {}

                    // 2. Primary document attachment if available
                    String primaryPath = safe(purchase.getAttachmentPath());
                    if (!primaryPath.isBlank()) {
                        String fn = Path.of(primaryPath.replace("\\", "/")).getFileName().toString();
                        if (!seenNames.contains(fn.toLowerCase(Locale.ROOT))) {
                            seenNames.add(fn.toLowerCase(Locale.ROOT));
                            items.add(new InspectionAttachment(
                                    "Order Attachment",
                                    "pill-info",
                                    fn,
                                    "Primary purchase document attachment",
                                    "document",
                                    () -> {
                                        try {
                                            return support.documentAttachment("PURCHASE", purchase.getId());
                                        } catch (Exception ex) {
                                            Path p = Path.of(primaryPath);
                                            if (Files.isRegularFile(p)) {
                                                return new SupportApiClient.DownloadedAttachment(p.getFileName().toString(), Files.readAllBytes(p));
                                            }
                                            throw ex;
                                        }
                                    }
                            ));
                        }
                    }

                    // 3. Payment attachments (Payment proofs)
                    try {
                        List<SupportApiClient.PaymentRow> payments = support.payments("PURCHASE", purchase.getId());
                        for (var p : payments) {
                            String proofRef = safe(p.attachment());
                            if (!proofRef.isBlank()) {
                                String fn = "Payment-Proof-" + (!safe(p.reference()).isBlank() ? p.reference() : String.valueOf(p.id()));
                                try {
                                    String rawFn = Path.of(proofRef.replace("\\", "/")).getFileName().toString();
                                    if (!rawFn.isBlank()) fn = rawFn;
                                } catch (Exception ignored) {}

                                String detailsText = "Payment Ref: " + (!safe(p.reference()).isBlank() ? p.reference() : ("#" + p.id())) +
                                        "  •  " + money(p.amount()) + " (" + safe(p.mode()) + ")" +
                                        (!safe(p.date()).isBlank() ? "  •  " + BusinessClock.formatDate(p.date()) : "");

                                final int paymentId = p.id();
                                items.add(new InspectionAttachment(
                                        "Payment Proof",
                                        "pill-success",
                                        fn,
                                        detailsText,
                                        "payment",
                                        () -> support.paymentAttachment(paymentId)
                                ));
                            }
                        }
                    } catch (Exception ignored) {}

                    return items;
                },
                items -> {
                    listView.getItems().setAll(items);
                    Classy3DLoadingView.finishListLoading(listView, "No order attachments or payment proofs have been uploaded for this purchase invoice.");
                    if (items.isEmpty()) {
                        statusLabel.setText("No files attached.");
                    } else {
                        long orderCount = items.stream().filter(i -> "Order Attachment".equals(i.category())).count();
                        long paymentCount = items.stream().filter(i -> "Payment Proof".equals(i.category())).count();
                        statusLabel.setText(String.format(Locale.ROOT, "%d attachment(s) available (%d order attachment%s, %d payment proof%s)",
                                items.size(), orderCount, orderCount == 1 ? "" : "s", paymentCount, paymentCount == 1 ? "" : "s"));
                    }
                },
                err -> {
                    Classy3DLoadingView.finishListLoading(listView, "Failed to load attachments.");
                    statusLabel.setText("Failed to load attachments: " + err.getMessage());
                });

        btnUpload.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Upload Attachment to Purchase #" + purchase.getInvoiceNo());
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Documents", "*.pdf", "*.png", "*.jpg", "*.jpeg", "*.doc", "*.docx", "*.xls", "*.xlsx", "*.csv", "*.txt", "*.*"));
            File file = chooser.showOpenDialog(dialog.getDialogPane().getScene().getWindow());
            if (file == null) return;
            UiTaskExecutor.submitActionWithOverlay(dialog.getDialogPane(), "Uploading attachment…", "upload-purchase-inspection-attachment-" + purchase.getId(), () -> {
                support.addDocumentAttachment("PURCHASE", purchase.getId(), file.toPath(), purchase.getRowVersion());
                return true;
            }, ok -> {
                AppDialogService.success(dialog.getDialogPane(), "Uploaded", "Document '" + file.getName() + "' attached successfully to Purchase #" + purchase.getInvoiceNo() + ".");
            }, err -> AppDialogService.error(dialog.getDialogPane(), "Upload Failed", err.getMessage()));
        });

        return container;
    }

    private static Node buildLogisticsTabContent(Purchase purchase) {
        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(10);
        grid.setPadding(new Insets(14, 16, 14, 16));
        grid.getStyleClass().addAll("inspection-detail-grid", "erp-detail-drawer-card");

        int r = 0;
        addDetailRow(grid, r++, "Supplier Billing Address", !safe(purchase.getBillingAddress()).isBlank() ? purchase.getBillingAddress() : "Not set", "location");
        addDetailRow(grid, r++, "Delivery / Receiving Address", !safe(purchase.getDeliveryAddress()).isBlank() ? purchase.getDeliveryAddress() : "Same as Billing", "location");
        addDetailRow(grid, r++, "Transporter Name", !safe(purchase.getTransporter()).isBlank() ? purchase.getTransporter() : "Not Applicable", "delivery");
        addDetailRow(grid, r++, "Vehicle Number", !safe(purchase.getVehicleNumber()).isBlank() ? purchase.getVehicleNumber() : "Not Applicable", "delivery");
        addDetailRow(grid, r++, "Supplier Reference No.", !safe(purchase.getReferenceNo()).isBlank() ? purchase.getReferenceNo() : "—", "document");
        addDetailRow(grid, r++, "Payment Terms", !safe(purchase.getPaymentTerms()).isBlank() ? purchase.getPaymentTerms() : "—", "payment");
        addDetailRow(grid, r++, "Contact Person", !safe(purchase.getContactPerson()).isBlank() ? purchase.getContactPerson() : "—", "user");
        addDetailRow(grid, r++, "Contact Mobile", !safe(purchase.getSupplier() != null ? purchase.getSupplier().getPhone() : "").isBlank() ? purchase.getSupplier().getPhone() : "—", "phone");
        addDetailRow(grid, r++, "Remarks / Notes", !safe(purchase.getNotes()).isBlank() ? purchase.getNotes() : "No notes recorded.", "notes");

        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().addAll("erp-inner-scroll", "inspection-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return scroll;
    }

    private static void addDetailRow(GridPane grid, int row, String caption, String value, String semantic) {
        DocumentInspectionScaffold.addDetailRow(grid, row, caption, value, semantic);
    }

    private static HBox buildActionDock(Purchase purchase, java.util.concurrent.atomic.AtomicReference<Purchase> resolvedPurchaseRef, Dialog<?> dialog, PurchaseService service, SupportApiClient support, Runnable onUpdated) {
        HBox dock = new HBox(8);
        dock.setAlignment(Pos.CENTER_LEFT);
        dock.getStyleClass().add("inspection-action-dock");
        String status = safe(purchase.getDocumentStatus()).trim().toUpperCase(Locale.ROOT);
        boolean inactive = "CANCELLED".equals(status) || "DELETED".equals(status);
        boolean financiallyLocked = isFinanciallyLocked(purchase);
        boolean approvalLocked = isApprovalLocked(purchase);

        // 1. Edit Purchase
        Button btnEdit = new Button("Edit Purchase");
        btnEdit.setGraphic(IconFactory.compactIcon("edit", 14));
        btnEdit.getStyleClass().addAll("approved-button", "approved-amber-button");
        boolean canEdit = !inactive && !financiallyLocked;
        btnEdit.setDisable(!canEdit);
        if (!canEdit) {
            btnEdit.setTooltip(new Tooltip(financiallyLocked ? "Financially locked (Payments already recorded). Use Purchase Return instead." : "Cancelled or deleted purchase bills cannot be edited."));
        } else {
            btnEdit.setTooltip(new Tooltip("Edit purchase bill #" + purchase.getInvoiceNo()));
        }
        btnEdit.setOnAction(e -> {
            dialog.close();
            PurchaseScreenContext.select(purchase.getInvoiceNo());
            NavigationManager.navigateOrReport("/fxml/pages/Purchase.fxml");
        });

        // 2. Duplicate Purchase
        Button btnDuplicate = new Button("Duplicate Purchase");
        btnDuplicate.setGraphic(IconFactory.compactIcon("copy", 14));
        btnDuplicate.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnDuplicate.setDisable(inactive);
        btnDuplicate.setOnAction(e -> {
            dialog.close();
            Purchase current = resolvedPurchaseRef != null && resolvedPurchaseRef.get() != null ? resolvedPurchaseRef.get() : purchase;
            if (current.getLines() != null && !current.getLines().isEmpty()) {
                openDuplicatePurchase(current);
            } else {
                UiTaskExecutor.submitAction("purchase-duplicate-load-" + purchase.getId(), () -> {
                    Purchase full = (service != null) ? service.getByInvoice(purchase.getInvoiceNo()) : null;
                    return full != null ? full : purchase;
                }, loaded -> {
                    if (resolvedPurchaseRef != null) resolvedPurchaseRef.set(loaded);
                    openDuplicatePurchase(loaded);
                }, err -> openDuplicatePurchase(purchase));
            }
        });

        // 3. Purchase Order PDF
        Button btnPrint = new Button("Purchase Order PDF");
        btnPrint.setGraphic(IconFactory.compactIcon("print", 14));
        btnPrint.getStyleClass().addAll("approved-button", "approved-primary-button");
        btnPrint.setOnAction(e -> {
            btnPrint.setDisable(true);
            UiTaskExecutor.submitAction("purchase-pdf-" + purchase.getId(), () -> {
                Purchase current = resolvedPurchaseRef != null && resolvedPurchaseRef.get() != null ? resolvedPurchaseRef.get() : purchase;
                if (current.getLines() == null || current.getLines().isEmpty()) {
                    Purchase full = (service != null) ? service.getByInvoice(purchase.getInvoiceNo()) : null;
                    if (full != null) {
                        if (resolvedPurchaseRef != null) resolvedPurchaseRef.set(full);
                        current = full;
                    }
                }
                return ManagedInvoicePdfService.purchase(current);
            }, path -> {
                btnPrint.setDisable(false);
                try {
                    if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(path.toFile());
                } catch (Exception ex) {
                    AppDialogService.error(dialog.getDialogPane(), "Failed to open PDF", ex.getMessage());
                }
            }, err -> {
                btnPrint.setDisable(false);
                AppDialogService.error(dialog.getDialogPane(), "PDF generation failed", err.getMessage());
            });
        });

        // 4. Inward Barcode
        Button btnBarcode = new Button("Barcode");
        btnBarcode.setGraphic(IconFactory.compactIcon("barcode", 14));
        btnBarcode.getStyleClass().addAll("approved-button", "approved-cyan-button");
        btnBarcode.setOnAction(e -> OrderDispatchBarcodeDialog.showForPurchase(dialog.getDialogPane(), purchase));

        // 5. Excel (Offloaded to background worker with responsive progress feedback)
        Button btnExcel = new Button("Excel");
        btnExcel.setGraphic(IconFactory.compactIcon("excel", 14));
        btnExcel.getStyleClass().addAll("approved-button", "approved-emerald-button");
        btnExcel.setOnAction(e -> {
            btnExcel.setDisable(true);
            btnExcel.setText("Exporting…");
            UiTaskExecutor.submitAction("purchase-excel-" + purchase.getId(), () -> {
                Purchase current = resolvedPurchaseRef != null && resolvedPurchaseRef.get() != null ? resolvedPurchaseRef.get() : purchase;
                if (current.getLines() == null || current.getLines().isEmpty()) {
                    Purchase full = (service != null) ? service.getByInvoice(purchase.getInvoiceNo()) : null;
                    if (full != null) {
                        if (resolvedPurchaseRef != null) resolvedPurchaseRef.set(full);
                        current = full;
                    }
                }
                return ExcelOutputService.purchase(current);
            }, path -> {
                btnExcel.setDisable(false);
                btnExcel.setText("Excel");
                try {
                    if (path != null && java.awt.Desktop.isDesktopSupported()) {
                        java.awt.Desktop.getDesktop().open(path.toFile());
                    }
                } catch (Exception ex) {
                    AppDialogService.error(dialog.getDialogPane(), "Failed to open Excel", ex.getMessage());
                }
            }, err -> {
                btnExcel.setDisable(false);
                btnExcel.setText("Excel");
                AppDialogService.error(dialog.getDialogPane(), "Excel export failed", err.getMessage());
            });
        });

        // 6. Email
        Button btnEmail = new Button("Email");
        btnEmail.setGraphic(IconFactory.compactIcon("email", 14));
        btnEmail.getStyleClass().addAll("approved-button", "approved-sky-button");
        btnEmail.setOnAction(e -> {
            UiTaskExecutor.submitAction("purchase-prepare-email-" + purchase.getId(), () -> {
                Purchase full = (service != null) ? service.getByInvoice(purchase.getInvoiceNo()) : null;
                if (full == null) throw new IllegalStateException("Purchase order " + purchase.getInvoiceNo() + " was not found. Refresh the register and try again.");
                Path pdf = ManagedInvoicePdfService.purchase(full);
                MessageTemplateService.FormattedMessage msg = MessageTemplateService.formatPurchaseEmail(full);
                String sigImg = MessageTemplateService.getSignatureImagePath();
                Path sigPath = (sigImg != null && !sigImg.isBlank()) ? Path.of(sigImg) : null;
                String fallbackEmail = full.getSupplier() == null ? "" : safe(full.getSupplier().getEmail()).trim();
                String fallbackPhone = full.getSupplier() == null ? "" : safe(full.getSupplier().getPhone()).trim();
                var resolvedRecipients = PartyRecipientResolver.resolveSupplier(full.getSupplier() != null ? full.getSupplier().getId() : 0, fallbackEmail, fallbackPhone);
                String target = resolvedRecipients.emailString().isBlank() ? fallbackEmail : resolvedRecipients.emailString();
                return new EmailTransmissionDialog.EmailDraft(
                        "Transmit Purchase Order via Email",
                        "Direct SMTP delivery to supplier billing contact",
                        "Purchase Order",
                        full.getInvoiceNo(),
                        target,
                        msg.subject(),
                        msg.body(),
                        pdf,
                        sigPath,
                        "purchase",
                        null,
                        full.getTotalAmount(),
                        full.getPaidAmount(),
                        full.getBalanceAmount(),
                        full.getPaymentStatus(),
                        "PURCHASE",
                        full.getId(),
                        MessageTemplateService.RichEmailContext.forPurchase(full)
                );
            }, draft -> {
                Optional<EmailTransmissionDialog.TransmissionResult> opt = EmailTransmissionDialog.show(dialog.getDialogPane(), draft);
                if (opt.isEmpty()) return;
                EmailTransmissionDialog.TransmissionResult result = opt.get();
                LiveOperationDialog.run(dialog.getDialogPane(), "Sending Purchase Order Email", "email", "Connecting to SMTP server...", reporter -> {
                    reporter.stage(1, 3, "Connecting to SMTP and transmitting email to " + result.recipientEmail() + "...");
                    EmailService.send(draft, result);
                    reporter.stage(2, 3, "Recording communication status in audit register...");
                    service.markEmailSent(purchase.getId());
                    try {
                        String actor = SessionService.current() != null ? SessionService.current().getUsername() : "Admin";
                        support.communication(new SupportApiClient.CommunicationRequest(
                                "PURCHASE", purchase.getId(), "EMAIL", result.recipientEmail(), result.subject(), "SENT", null, actor
                        ));
                    } catch (Exception ignored) {}
                    reporter.stage(3, 3, "Email delivery complete.");
                    reporter.log("Delivered purchase order #" + purchase.getInvoiceNo() + " to " + result.recipientEmail());
                }, () -> {
                    AppDialogService.success(dialog.getDialogPane(), "Email sent", "Purchase order #" + purchase.getInvoiceNo() + " emailed successfully to " + result.recipientEmail() + ".");
                    if (onUpdated != null) onUpdated.run();
                }, failure -> {
                    try {
                        String actor = SessionService.current() != null ? SessionService.current().getUsername() : "Admin";
                        support.communication(new SupportApiClient.CommunicationRequest(
                                "PURCHASE", purchase.getId(), "EMAIL", result.recipientEmail(), result.subject(), "FAILED", failure.getMessage(), actor
                        ));
                    } catch (Exception ignored) {}
                    AppDialogService.error(dialog.getDialogPane(), "Email delivery failed", failure.getMessage());
                });
            }, failure -> AppDialogService.error(dialog.getDialogPane(), "Failed to prepare email draft", failure.getMessage()));
        });

        // 7. Record Payment (Enabled if pending, disabled if paid or approval locked)
        boolean isPaid = purchase.getBalanceAmount() <= 0.009;
        boolean canPay = !isPaid && !inactive && !approvalLocked;
        Button btnRecordPayment = new Button("Record Payment");
        btnRecordPayment.setGraphic(IconFactory.compactIcon("payment", 14));
        btnRecordPayment.getStyleClass().addAll("approved-button", canPay ? "approved-emerald-button" : "approved-slate-button");
        btnRecordPayment.setDisable(!canPay);
        if (isPaid) {
            btnRecordPayment.setTooltip(new Tooltip("Bill is already fully paid (No pending balance)."));
        } else if (approvalLocked) {
            btnRecordPayment.setTooltip(new Tooltip("Payments cannot be recorded on unapproved or rejected purchase bills."));
        } else {
            btnRecordPayment.setTooltip(new Tooltip("Record payment for " + purchase.getInvoiceNo() + " (Pending: " + money(purchase.getBalanceAmount()) + ")"));
        }
        btnRecordPayment.setOnAction(e -> {
            dialog.close();
            PurchaseScreenContext.select(purchase.getInvoiceNo());
            NavigationManager.navigateOrReport("/fxml/pages/PurchasePayment.fxml");
        });

        // 8. Create Purchase Return or View Existing Return
        String retStatus = safe(purchase.getReturnStatus()).toUpperCase(Locale.ROOT);
        boolean hasReturn = !"N/A".equals(retStatus) && !retStatus.isBlank();
        boolean fullyReturned = "FULLY RETURNED".equals(retStatus) || "RETURNED".equals(retStatus);
        boolean isPartialReturn = "PARTIALLY RETURNED".equals(retStatus);

        Button btnViewReturn = null;
        if (hasReturn) {
            btnViewReturn = new Button("View Return");
            btnViewReturn.setGraphic(IconFactory.compactIcon("view", 14));
            btnViewReturn.getStyleClass().addAll("approved-button", "approved-secondary-button");
            btnViewReturn.setTooltip(new Tooltip("View Purchase Return for " + purchase.getInvoiceNo() + " (" + retStatus + ")"));
            btnViewReturn.setOnAction(e -> {
                dialog.close();
                LinkedRecordContext.open("PURCHASE_RETURN", null, purchase.getInvoiceNo(), "VIEW", "Purchase Bill " + purchase.getInvoiceNo());
                NavigationManager.navigateOrReport("/fxml/pages/PurchaseReturns.fxml");
            });
        }

        Button btnReturn = null;
        if (!fullyReturned) {
            boolean returnEligible = isReturnEligible(purchase);
            btnReturn = new Button(isPartialReturn ? "Return Balance" : "Create Purchase Return");
            btnReturn.setGraphic(IconFactory.compactIcon("return", 14));
            btnReturn.getStyleClass().addAll("approved-button", "approved-secondary-button");
            btnReturn.setDisable(!returnEligible);
            if (!returnEligible) {
                btnReturn.setTooltip(new Tooltip("Purchase Returns require an approved, settled bill with returnable balance."));
            } else {
                btnReturn.setTooltip(new Tooltip((isPartialReturn ? "Return remaining balance on " : "Create Purchase Return for ") + purchase.getInvoiceNo()));
            }
            btnReturn.setOnAction(e -> {
                Window parentWindow = DialogOwnerResolver.resolve(dialog.getDialogPane());
                dialog.close();
                Purchase current = resolvedPurchaseRef != null && resolvedPurchaseRef.get() != null ? resolvedPurchaseRef.get() : purchase;
                javafx.application.Platform.runLater(() -> {
                    if (current.getLines() != null && !current.getLines().isEmpty()) {
                        openPurchaseReturnModal(parentWindow, current, onUpdated);
                    } else {
                        UiTaskExecutor.submitAction("purchase-return-load-" + purchase.getId(), () -> {
                            Purchase full = (service != null) ? service.getByInvoice(purchase.getInvoiceNo()) : null;
                            return full != null ? full : purchase;
                        }, loaded -> {
                            if (resolvedPurchaseRef != null) resolvedPurchaseRef.set(loaded);
                            openPurchaseReturnModal(parentWindow, loaded, onUpdated);
                        }, err -> openPurchaseReturnModal(parentWindow, purchase, onUpdated));
                    }
                });
            });
        }

        // 9. Audit Trail
        Button btnAudit = new Button("Audit Trail");
        btnAudit.setGraphic(IconFactory.compactIcon("history", 14));
        btnAudit.getStyleClass().addAll("approved-button", "approved-slate-button");
        btnAudit.setOnAction(e -> ActivityTimelineDialog.show(dialog.getDialogPane(), "PURCHASE", purchase.getId(), purchase.getInvoiceNo()));

        // 10. View Posting Flow (GL / Stock / GST)
        Button btnPostingFlow = new Button("View Posting Flow");
        btnPostingFlow.setGraphic(IconFactory.compactIcon("status", 14));
        btnPostingFlow.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnPostingFlow.setTooltip(new Tooltip("Inspect General Ledger Journal Voucher, Stock Movement & Statutory GST Impact"));
        btnPostingFlow.setOnAction(e -> PostingFlowDialog.show(dialog.getDialogPane(), "PURCHASE", purchase.getInvoiceNo()));

        // 11. E-Way Bill Center
        Button btnEWayBill = new Button("E-Way Bill Center");
        btnEWayBill.setGraphic(IconFactory.compactIcon("delivery", 14));
        btnEWayBill.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnEWayBill.setTooltip(new Tooltip("Open E-Way Bill Center & Live Transit Tracking"));
        btnEWayBill.setOnAction(e -> {
            dialog.close();
            NavigationManager.navigateOrReport("/fxml/pages/EWayBillCenter.fxml");
        });

        boolean isPendingApproval = "PENDING APPROVAL".equalsIgnoreCase(safe(purchase.getDocumentStatus()).trim());
        boolean isAdmin = SessionService.isAdmin();

        Button btnApprove = null;
        Button btnReject = null;
        if (isPendingApproval && isAdmin) {
            btnApprove = new Button("Approve Purchase");
            btnApprove.setGraphic(IconFactory.compactIcon("complete", 14));
            btnApprove.getStyleClass().addAll("approved-button", "approved-success-button");
            Button finalBtnApprove = btnApprove;
            btnApprove.setOnAction(e -> {
                finalBtnApprove.setDisable(true);
                UiTaskExecutor.submitAction("purchase-approve-" + purchase.getId(), () -> {
                    service.approve(purchase.getInvoiceNo());
                    return true;
                }, ok -> {
                    NotificationService.add("Purchase " + purchase.getInvoiceNo() + " approved.");
                    AppDialogService.success(dialog.getDialogPane(), "Approved", "Purchase order approved successfully.");
                    if (onUpdated != null) onUpdated.run();
                    dialog.close();
                }, ex -> {
                    finalBtnApprove.setDisable(false);
                    AppDialogService.error(dialog.getDialogPane(), "Approval failed", ex.getMessage());
                });
            });

            btnReject = new Button("Reject Purchase");
            btnReject.setGraphic(IconFactory.compactIcon("cancel", 14));
            btnReject.getStyleClass().addAll("approved-button", "approved-danger-button");
            Button finalBtnReject = btnReject;
            btnReject.setOnAction(e -> {
                OwnedTextInputDialog td = new OwnedTextInputDialog();
                td.setTitle("Reject Purchase");
                td.setHeaderText("Reject " + purchase.getInvoiceNo());
                td.setContentText("Reason:");
                td.showAndWait().map(String::trim).filter(r -> !r.isBlank()).ifPresent(reason -> {
                    finalBtnReject.setDisable(true);
                    UiTaskExecutor.submitAction("purchase-reject-" + purchase.getId(), () -> {
                        service.reject(purchase.getInvoiceNo(), reason);
                        return true;
                    }, ok -> {
                        NotificationService.add("Purchase " + purchase.getInvoiceNo() + " rejected.");
                        if (onUpdated != null) onUpdated.run();
                        dialog.close();
                    }, ex -> {
                        finalBtnReject.setDisable(false);
                        AppDialogService.error(dialog.getDialogPane(), "Rejection failed", ex.getMessage());
                    });
                });
            });
        }

        HBox actionsContainer = new HBox(8);
        actionsContainer.setAlignment(Pos.CENTER_LEFT);
        actionsContainer.getChildren().addAll(btnEdit, btnDuplicate, btnPrint, btnBarcode, btnExcel, btnEmail, btnRecordPayment);
        if (btnViewReturn != null) actionsContainer.getChildren().add(btnViewReturn);
        if (btnReturn != null) actionsContainer.getChildren().add(btnReturn);
        actionsContainer.getChildren().addAll(btnAudit, btnPostingFlow, btnEWayBill);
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

    private static void openDuplicatePurchase(Purchase purchaseToDuplicate) {
        try {
            javafx.fxml.FXMLLoader loader = new javafx.fxml.FXMLLoader(ResourceLocator.require("/fxml/pages/Purchase.fxml"));
            javafx.scene.Parent root = loader.load();
            ProfessionalUiEnhancer.enhance(root);
            org.example.controller.PurchaseController controller = loader.getController();
            controller.loadPurchase(purchaseToDuplicate);
            controller.prepareDuplicate();
            NavigationManager.getInstance().showPreparedPage("/fxml/pages/Purchase.fxml", root, controller);
        } catch (Exception ex) {
            NotificationService.createNotification("Duplicate Purchase", "Failed to duplicate purchase bill: " + ex.getMessage(), "ERROR");
        }
    }

    private static void openPurchaseReturnModal(Window ownerWindow, Purchase full, Runnable onUpdated) {
        try {
            List<ReturnEditorService.InvoiceItem> items = (full.getLines() != null ? full.getLines() : List.<PurchaseLine>of()).stream()
                    .map(line -> new ReturnEditorService.InvoiceItem(
                            line.getItemCode(),
                            line.getItemDescription(),
                            line.getQuantity(),
                            line.getRate(),
                            line.getDiscountPercent(),
                            line.getGstPercent()))
                    .toList();
            ReturnEditorService.show(ownerWindow, ReturnEditorService.Type.PURCHASE,
                    full.getInvoiceNo(),
                    full.getSupplier() != null ? full.getSupplier().getName() : "Supplier",
                    full.getSupplier() != null ? full.getSupplier().getId() : 0,
                    items).ifPresent(no -> {
                        if (onUpdated != null) onUpdated.run();
                        NotificationService.add("Purchase return " + no + " created successfully.");
                    });
        } catch (Exception ex) {
            AppDialogService.error(null, "Return Creation Failed", "Unable to create Purchase Return", ex.getMessage());
        }
    }

    private static String money(double value) {
        return DocumentInspectionScaffold.money(value);
    }

    private static String safe(String s) {
        return DocumentInspectionScaffold.safe(s);
    }

    private static String formatFileSize(long bytes) {
        return DocumentInspectionScaffold.formatFileSize(bytes);
    }

    private static boolean isFinanciallyLocked(Purchase p) {
        if (p == null) return false;
        String payment = safe(p.getBasePaymentStatus()).toUpperCase(Locale.ROOT);
        return p.getPaidAmount() > 0.009 || payment.contains("PAID") || payment.contains("SETTLED") || payment.contains("PARTIAL");
    }

    private static boolean isFullyPaid(Purchase p) {
        if (p == null) return false;
        String payment = safe(p.getBasePaymentStatus()).trim().toUpperCase(Locale.ROOT);
        return payment.equals("PAID") || payment.equals("SETTLED") || p.getPaidAmount() + 0.009 >= p.getTotalAmount();
    }

    private static boolean isApprovalLocked(Purchase p) {
        if (p == null) return false;
        String status = safe(p.getDocumentStatus()).trim().toUpperCase(Locale.ROOT);
        return status.equals("PENDING APPROVAL") || status.equals("REJECTED");
    }

    private static boolean isReturnEligible(Purchase p) {
        if (p == null || !isFullyPaid(p)) return false;
        String document = safe(p.getDocumentStatus()).trim().toUpperCase(Locale.ROOT);
        String currentReturnStatus = safe(p.getReturnStatus()).trim().toUpperCase(Locale.ROOT);
        if ("FULLY RETURNED".equals(currentReturnStatus) || "RETURNED".equals(currentReturnStatus) || "RETURN APPROVAL PENDING".equals(currentReturnStatus)) {
            return false;
        }
        return "APPROVED".equals(document);
    }
}
