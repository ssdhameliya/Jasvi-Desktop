package org.example.util;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import org.example.api.authority.BusinessEmailClient;
import org.example.api.authority.BusinessEmailClient.OutboxItemDto;

import java.util.List;

/**
 * Interactive Email Outbox & Auto-Retry Inspector for Administrators.
 * Uses a full 90% workspace modal with untruncated timestamps, references, errors,
 * row inspection, and manual retry controls for failed/pending deliveries.
 */
public final class EmailOutboxDialog {

    private EmailOutboxDialog() {}

    public static void show(Node owner) {
        BusinessEmailClient client = new BusinessEmailClient();
        OwnedDialog<Void> dialog = new OwnedDialog<>(owner);
        dialog.setTitle("Email Outbox & Auto-Retry Queue");
        dialog.setResizable(true);
        AppDialogRenderer.configureWorkspace(
                dialog,
                "email",
                "Email Outbox & Auto-Retry Queue",
                "Persistent SMTP delivery log, automatic backoff retry status, and manual inspection / resend",
                "Failed transient emails automatically retry in the background (2m -> 10m -> 30m). Double-click any row or click View for complete delivery metadata.",
                ""
        );

        Label lblTotal = new Label("0");
        Label lblSent = new Label("0");
        Label lblRetrying = new Label("0");
        Label lblFailed = new Label("0");
        HBox metrics = PopupTableWorkspace.metricStrip(
                metricCard("Total Queued", lblTotal, "email", "kpi-blue"),
                metricCard("Delivered", lblSent, "complete", "kpi-green"),
                metricCard("Auto-Retrying", lblRetrying, "reminder", "kpi-purple"),
                metricCard("Failed / Action Needed", lblFailed, "warning", "kpi-orange")
        );

        ComboBox<String> cmbStatus = new ComboBox<>(FXCollections.observableArrayList("ALL", "FAILED", "RETRYING", "PENDING", "SENT"));
        cmbStatus.setValue("ALL");
        cmbStatus.getStyleClass().add("approved-combo");

        TextField txtSearch = new TextField();
        txtSearch.setPromptText("Search recipient, CC, subject, reference, or error...");
        txtSearch.getStyleClass().addAll("approved-input", "search-field");
        HBox.setHgrow(txtSearch, Priority.ALWAYS);

        Button btnRefresh = new Button("Refresh");
        UiActionIcons.apply(btnRefresh, "refresh", "Refresh outbox");

        HBox filterBar = new HBox(10, cmbStatus, txtSearch, btnRefresh);
        filterBar.setAlignment(Pos.CENTER_LEFT);

        TableView<OutboxItemDto> table = new TableView<>();
        table.getStyleClass().add("approved-table");
        table.setPlaceholder(new Label("No email outbox entries recorded yet."));
        table.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        VBox.setVgrow(table, Priority.ALWAYS);

        TableColumn<OutboxItemDto, String> colStatus = new TableColumn<>("Status");
        colStatus.setMinWidth(104);
        colStatus.setCellValueFactory(c -> new SimpleStringProperty(safe(c.getValue().status())));
        colStatus.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label badge = new Label(item);
                badge.getStyleClass().add("status-badge");
                if ("SENT".equalsIgnoreCase(item)) badge.getStyleClass().add("status-positive");
                else if ("FAILED".equalsIgnoreCase(item)) badge.getStyleClass().add("status-negative");
                else badge.getStyleClass().add("status-warning");
                setGraphic(badge);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setAlignment(Pos.CENTER);
            }
        });

        TableColumn<OutboxItemDto, String> colCreated = new TableColumn<>("Created Date & Time");
        colCreated.setMinWidth(182);
        colCreated.setCellValueFactory(c -> new SimpleStringProperty(formatTs(c.getValue().createdAt())));
        installReadableTextCellFactory(colCreated, Pos.CENTER_LEFT);

        TableColumn<OutboxItemDto, String> colRecipient = new TableColumn<>("Recipient / Copies");
        colRecipient.setMinWidth(220);
        colRecipient.setCellValueFactory(c -> {
            var it = c.getValue();
            String copy = (it.recipientCc() != null && !it.recipientCc().isBlank() ? " | CC: " + it.recipientCc() : "")
                    + (it.recipientBcc() != null && !it.recipientBcc().isBlank() ? " | BCC: " + it.recipientBcc() : "");
            return new SimpleStringProperty(safe(it.recipientTo()) + copy);
        });
        installReadableTextCellFactory(colRecipient, Pos.CENTER_LEFT);

        TableColumn<OutboxItemDto, String> colSubject = new TableColumn<>("Subject");
        colSubject.setMinWidth(210);
        colSubject.setCellValueFactory(c -> new SimpleStringProperty(safe(c.getValue().subject())));
        installReadableTextCellFactory(colSubject, Pos.CENTER_LEFT);

        TableColumn<OutboxItemDto, String> colRef = new TableColumn<>("Reference");
        colRef.setMinWidth(180);
        colRef.setCellValueFactory(c -> {
            String ref = safe(c.getValue().referenceNo());
            return new SimpleStringProperty(ref.isBlank() ? safe(c.getValue().entityType()) : ref);
        });
        installReadableTextCellFactory(colRef, Pos.CENTER_LEFT);

        TableColumn<OutboxItemDto, String> colAttempts = new TableColumn<>("Attempts");
        colAttempts.setMinWidth(98);
        colAttempts.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().attemptCount() + " / " + Math.max(1, c.getValue().maxAttempts())));
        installReadableTextCellFactory(colAttempts, Pos.CENTER);

        TableColumn<OutboxItemDto, String> colError = new TableColumn<>("Error / Next Retry");
        colError.setMinWidth(210);
        colError.setCellValueFactory(c -> {
            var it = c.getValue();
            if ("SENT".equalsIgnoreCase(it.status())) {
                return new SimpleStringProperty("Delivered " + formatTs(it.sentAt()));
            }
            String err = safe(it.lastError());
            String next = it.nextRetryAt() != null && !it.nextRetryAt().isBlank() ? " • Next: " + formatTs(it.nextRetryAt()) : "";
            return new SimpleStringProperty((err.isBlank() ? "Pending" : err) + next);
        });
        installReadableTextCellFactory(colError, Pos.CENTER_LEFT);

        TableColumn<OutboxItemDto, Void> colAction = new TableColumn<>("Actions");
        colAction.setMinWidth(175);
        final Runnable[] reloadRef = new Runnable[1];
        colAction.setCellFactory(c -> new TableCell<>() {
            private final Button btnView = new Button("View");
            private final Button btnRetry = new Button("Retry");
            private final HBox box = new HBox(6);
            {
                UiActionIcons.applyLabeledTableAction(btnView, "View", "view", "Inspect full email delivery record");
                UiActionIcons.applyLabeledTableAction(btnRetry, "Retry", "refresh", "Retry sending email now");
                box.setAlignment(Pos.CENTER);

                btnView.setOnAction(e -> {
                    OutboxItemDto row = getTableRow() == null ? null : getTableRow().getItem();
                    if (row != null) showOutboxDetails(table, row);
                });
                btnRetry.setOnAction(e -> {
                    OutboxItemDto row = getTableRow() == null ? null : getTableRow().getItem();
                    if (row == null) return;
                    btnRetry.setDisable(true);
                    UiTaskExecutor.submitActionWithOverlay(
                            table,
                            "Retrying Email Delivery...",
                            "retry-email-outbox-" + row.id(),
                            () -> client.retryOutbox(row.id()),
                            res -> {
                                if (res.success()) {
                                    AppDialogService.success(table, "Email Delivered", res.message());
                                } else {
                                    AppDialogService.warning(table, "Retry Failed", "Delivery attempt failed", res.message());
                                }
                                if (reloadRef[0] != null) reloadRef[0].run();
                            },
                            err -> {
                                AppDialogService.error(table, "Retry Error", err.getMessage());
                                if (reloadRef[0] != null) reloadRef[0].run();
                            }
                    );
                });
            }

            @Override
            protected void updateItem(Void v, boolean empty) {
                super.updateItem(v, empty);
                OutboxItemDto row = empty || getTableRow() == null ? null : getTableRow().getItem();
                if (row == null) {
                    setGraphic(null);
                    return;
                }
                if ("SENT".equalsIgnoreCase(row.status())) {
                    box.getChildren().setAll(btnView);
                } else {
                    btnRetry.setDisable(false);
                    box.getChildren().setAll(btnView, btnRetry);
                }
                setGraphic(box);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setAlignment(Pos.CENTER);
            }
        });

        table.setRowFactory(tv -> {
            TableRow<OutboxItemDto> row = new TableRow<>();
            row.setOnMouseClicked(evt -> {
                if (evt.getClickCount() == 2 && !row.isEmpty() && row.getItem() != null) {
                    showOutboxDetails(table, row.getItem());
                }
            });
            return row;
        });

        table.getColumns().setAll(List.of(colStatus, colCreated, colRecipient, colSubject, colRef, colAttempts, colError, colAction));
        DynamicTableLayoutManager.install(table);

        reloadRef[0] = () -> UiTaskExecutor.submitLatest(
                "load-email-outbox",
                () -> client.outbox(cmbStatus.getValue(), txtSearch.getText(), 0, 100),
                page -> {
                    if (page != null && page.summary() != null) {
                        lblTotal.setText(Long.toString(page.summary().total()));
                        lblSent.setText(Long.toString(page.summary().sent()));
                        lblRetrying.setText(Long.toString(page.summary().retrying() + page.summary().pending()));
                        lblFailed.setText(Long.toString(page.summary().failed()));
                    }
                    table.setItems(FXCollections.observableArrayList(page != null && page.rows() != null ? page.rows() : List.of()));
                    DynamicTableLayoutManager.requestLayout(table);
                },
                err -> AppDialogService.error(table, "Outbox Unavailable", err.getMessage())
        );

        cmbStatus.setOnAction(e -> reloadRef[0].run());
        btnRefresh.setOnAction(e -> reloadRef[0].run());
        RealtimeSearchSupport.installRemote(txtSearch, () -> reloadRef[0].run());

        VBox content = PopupTableWorkspace.content(metrics, new VBox(10, filterBar, table), null);
        VBox.setVgrow(content.getChildren().getLast(), Priority.ALWAYS);
        content.setPadding(new Insets(12));
        content.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);

        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.CLOSE);
        PopupTableWorkspace.applyWideWorkspace90(dialog, owner);
        reloadRef[0].run();
        dialog.showAndWait();
    }

    private static void installReadableTextCellFactory(TableColumn<OutboxItemDto, String> column, Pos alignment) {
        column.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.isBlank()) {
                    setText(empty ? null : "—");
                    setTooltip(null);
                    setGraphic(null);
                    return;
                }
                setText(item);
                setTooltip(IconFactory.createTooltip(item));
                setAlignment(alignment);
            }
        });
    }

    private static void showOutboxDetails(Node owner, OutboxItemDto item) {
        if (item == null) return;
        OwnedDialog<Void> detail = new OwnedDialog<>(owner);
        detail.setTitle("Email Delivery Details #" + item.id());
        detail.setResizable(true);
        AppDialogRenderer.configureWorkspace(
                detail,
                "email",
                "Email Delivery Record #" + item.id(),
                safe(item.subject()).isBlank() ? "SMTP Outbox Record" : safe(item.subject()),
                "Complete transmission metadata, recipients, and retry diagnostics.",
                ""
        );

        GridPane grid = new GridPane();
        grid.setHgap(18);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setMinWidth(155);
        c1.setPrefWidth(175);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(c1, c2);

        addDetailRow(grid, 0, "Outbox ID", "#" + item.id());
        addDetailRow(grid, 1, "Status", safe(item.status()));
        addDetailRow(grid, 2, "Created Date & Time", formatTs(item.createdAt()));
        addDetailRow(grid, 3, "Sent Date & Time", formatTs(item.sentAt()));
        addDetailRow(grid, 4, "Next Retry At", formatTs(item.nextRetryAt()));
        addDetailRow(grid, 5, "Attempts", item.attemptCount() + " / " + Math.max(1, item.maxAttempts()));
        addDetailRow(grid, 6, "Recipient (To)", safeOrDash(item.recipientTo()));
        addDetailRow(grid, 7, "Copies (CC)", safeOrDash(item.recipientCc()));
        addDetailRow(grid, 8, "Archive (BCC)", safeOrDash(item.recipientBcc()));
        addDetailRow(grid, 9, "Subject", safeOrDash(item.subject()));
        addDetailRow(grid, 10, "Reference No", safeOrDash(item.referenceNo()));
        addDetailRow(grid, 11, "Entity / Template",
                safeOrDash(item.entityType())
                        + (item.entityId() != null ? " #" + item.entityId() : "")
                        + (!safe(item.templateKey()).isBlank() ? " • " + safe(item.templateKey()) : ""));
        addDetailRow(grid, 12, "Triggered By", safeOrDash(item.createdBy()));
        addDetailRow(grid, 13, "Delivery / Error Log",
                "SENT".equalsIgnoreCase(item.status()) && safe(item.lastError()).isBlank()
                        ? "Delivered " + formatTs(item.sentAt())
                        : safeOrDash(item.lastError()));

        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("clean-scroll");
        scroll.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);

        detail.getDialogPane().setContent(scroll);
        detail.getDialogPane().getButtonTypes().setAll(ButtonType.CLOSE);
        PopupTableWorkspace.prepareDialog(detail, 780);
        detail.showAndWait();
    }

    private static void addDetailRow(GridPane grid, int rowIdx, String labelText, String valueText) {
        Label lbl = new Label(labelText + ":");
        lbl.getStyleClass().add("field-label");
        lbl.setMinWidth(Region.USE_PREF_SIZE);

        Label val = new Label(valueText);
        val.getStyleClass().add("field-value");
        val.setWrapText(true);
        val.setMinHeight(Region.USE_PREF_SIZE);
        val.setMaxWidth(Double.MAX_VALUE);

        grid.add(lbl, 0, rowIdx);
        grid.add(val, 1, rowIdx);
    }

    private static VBox metricCard(String caption, Label valueLabel, String semantic, String kpiToneClass) {
        StackPane iconWrap = new StackPane(IconFactory.compactIcon(semantic, 16));
        iconWrap.getStyleClass().add("standard-kpi-icon");

        Label lblCaption = new Label(caption);
        lblCaption.getStyleClass().add("metric-label");

        valueLabel.getStyleClass().addAll("approved-kpi-value", "metric-value");

        VBox textCol = new VBox(3, lblCaption, valueLabel);
        textCol.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        HBox row = new HBox(10, iconWrap, textCol);
        row.setAlignment(Pos.CENTER_LEFT);

        VBox box = new VBox(row);
        box.getStyleClass().addAll("approved-kpi", "standard-kpi-card", kpiToneClass);
        box.setPadding(new Insets(10, 14, 10, 14));
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }

    private static String safeOrDash(String v) {
        String s = safe(v);
        return s.isBlank() ? "—" : s;
    }

    private static String formatTs(String raw) {
        if (raw == null || raw.isBlank()) return "—";
        try {
            return BusinessClock.formatTimestamp(raw.trim());
        } catch (Exception ignored) {
            return raw.trim();
        }
    }

    private static String safe(String v) {
        return v == null ? "" : v.trim();
    }
}
