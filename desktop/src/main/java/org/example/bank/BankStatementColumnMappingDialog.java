package org.example.bank;

import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import org.example.bank.UniversalBankStatementParser.ColumnMapping;
import org.example.bank.UniversalBankStatementParser.ColumnRole;
import org.example.bank.UniversalBankStatementParser.PreviewCandidateRow;
import org.example.bank.UniversalBankStatementParser.SheetPreview;
import org.example.config.ConfigManager;
import org.example.util.AppDialogRenderer;
import org.example.util.AppDialogService;
import org.example.util.IconFactory;
import org.example.util.OwnedDialog;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Interactive universal column-mapping dialog for arbitrary bank statement layouts (.pdf, .xlsx, .xls, .csv).
 * Allows picking the header row, previewing sample cell values, assigning semantic bank roles,
 * and persisting reusable per-bank / per-signature profiles into Settings.
 */
final class BankStatementColumnMappingDialog {

    private BankStatementColumnMappingDialog() {}

    static Optional<ColumnMapping> show(
            Node owner,
            String fileName,
            UniversalBankStatementImportDialog.BankAccountChoice bankChoice,
            SheetPreview preview) {
        if (preview == null || preview.candidateRows().isEmpty()) {
            return Optional.empty();
        }

        OwnedDialog<ColumnMapping> dialog = new OwnedDialog<>(owner);
        String bankTitle = bankChoice != null && bankChoice.bankName() != null
                ? bankChoice.bankName()
                : preview.detectedBank();
        String message = "Map columns from '" + (fileName == null ? "statement" : fileName)
                + "' once to import any bank format cleanly (Date + Description/Ref + Debit/Credit or Amount required).";
        AppDialogRenderer.configureWorkspace(dialog, "settings",
                "Universal Bank Statement Column Mapper",
                "Map Bank Statement Columns",
                message,
                null);

        DialogPane pane = dialog.getDialogPane();
        ButtonType btnApply = new ButtonType("Apply & Validate", ButtonBar.ButtonData.OK_DONE);
        ButtonType btnCancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        pane.getButtonTypes().setAll(btnCancel, btnApply);

        ComboBox<PreviewCandidateRow> cmbHeaderRow = new ComboBox<>(
                FXCollections.observableArrayList(preview.candidateRows()));
        cmbHeaderRow.getStyleClass().addAll("approved-combobox");
        cmbHeaderRow.setMaxWidth(Double.MAX_VALUE);
        cmbHeaderRow.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(PreviewCandidateRow item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : formatCandidateLabel(item));
            }
        });
        cmbHeaderRow.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(PreviewCandidateRow item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : formatCandidateLabel(item));
            }
        });

        PreviewCandidateRow initialRow = preview.candidateRows().stream()
                .filter(c -> c.rowIndex() == preview.headerRowIndex())
                .findFirst()
                .orElse(preview.candidateRows().getFirst());
        cmbHeaderRow.setValue(initialRow);

        Label lblHeaderSelect = new Label("Header Row:");
        lblHeaderSelect.setGraphic(IconFactory.compactIcon("filter", 14));
        lblHeaderSelect.getStyleClass().addAll("approved-strong-label", "erp-page-subtitle");
        HBox topRow = new HBox(10, lblHeaderSelect, cmbHeaderRow);
        topRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(cmbHeaderRow, Priority.ALWAYS);

        GridPane mappingGrid = new GridPane();
        mappingGrid.setHgap(14);
        mappingGrid.setVgap(10);
        mappingGrid.setPadding(new Insets(12));
        mappingGrid.getStyleClass().add("erp-detail-drawer-card");

        ScrollPane scroll = new ScrollPane(mappingGrid);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(340);
        scroll.getStyleClass().addAll("erp-inner-scroll", "inspection-scroll");

        CheckBox chkRemember = new CheckBox("Remember this column layout for future '" + bankTitle + "' imports");
        chkRemember.setSelected(true);
        chkRemember.getStyleClass().add("approved-strong-label");

        Map<Integer, ComboBox<ColumnRole>> roleSelectors = new LinkedHashMap<>();
        Runnable rebuildGrid = () -> populateMappingGrid(
                mappingGrid,
                roleSelectors,
                cmbHeaderRow.getValue(),
                preview.candidateRows(),
                preview.detectedRoles());
        rebuildGrid.run();
        cmbHeaderRow.valueProperty().addListener((o, a, b) -> rebuildGrid.run());

        VBox content = new VBox(12, topRow, scroll, chkRemember);
        content.setPadding(new Insets(4, 0, 4, 0));
        content.setMinWidth(760);
        pane.setContent(content);

        Button applyButton = (Button) pane.lookupButton(btnApply);
        if (applyButton != null) {
            applyButton.addEventFilter(javafx.event.ActionEvent.ACTION, ev -> {
                Map<Integer, ColumnRole> chosen = collectSelectedRoles(roleSelectors);
                if (!UniversalBankStatementParser.hasMinimumRequiredRoles(chosen)) {
                    ev.consume();
                    AppDialogService.warning(mappingGrid, "Incomplete Column Mapping",
                            "Required Columns Missing",
                            "Please assign at least:\n• Transaction Date *\n• Description / Narration or Reference\n• Debit, Credit, or Amount");
                }
            });
        }

        dialog.setResultConverter(bt -> {
            if (bt != btnApply || cmbHeaderRow.getValue() == null) return null;
            PreviewCandidateRow selectedHeader = cmbHeaderRow.getValue();
            ColumnMapping mapping = new ColumnMapping(selectedHeader.rowIndex(), collectSelectedRoles(roleSelectors));
            if (chkRemember.isSelected()) {
                persistProfile(mapping, selectedHeader.cells(), bankChoice);
            }
            return mapping;
        });

        return dialog.showAndWait();
    }

    private static void populateMappingGrid(
            GridPane grid,
            Map<Integer, ComboBox<ColumnRole>> roleSelectors,
            PreviewCandidateRow headerRow,
            List<PreviewCandidateRow> allCandidates,
            Map<Integer, ColumnRole> autoRoles) {
        grid.getChildren().clear();
        roleSelectors.clear();
        if (headerRow == null) return;

        addGridHeader(grid, 0, "Col #");
        addGridHeader(grid, 1, "Source Header");
        addGridHeader(grid, 2, "Sample Row Data");
        addGridHeader(grid, 3, "Target Statement Field");

        PreviewCandidateRow sampleRow = allCandidates.stream()
                .filter(c -> c.rowIndex() > headerRow.rowIndex())
                .findFirst()
                .orElse(null);

        List<String> headers = headerRow.cells();
        for (int colIdx = 0; colIdx < headers.size(); colIdx++) {
            String rawHeader = headers.get(colIdx) == null ? "" : headers.get(colIdx).trim();
            String sampleVal = (sampleRow != null && colIdx < sampleRow.cells().size())
                    ? sampleRow.cells().get(colIdx).trim()
                    : "-";
            if (sampleVal.isBlank()) sampleVal = "-";

            Label lblCol = new Label("Col " + (colIdx + 1));
            lblCol.getStyleClass().addAll("erp-table-value-colour-blue", "approved-strong-label");

            Label lblHdr = new Label(rawHeader.isBlank() ? "(Blank Header)" : rawHeader);
            lblHdr.setWrapText(true);
            lblHdr.setMaxWidth(190);
            lblHdr.getStyleClass().add("erp-table-value-colour-indigo");

            Label lblSample = new Label(sampleVal.length() > 65 ? sampleVal.substring(0, 62) + "…" : sampleVal);
            lblSample.setWrapText(true);
            lblSample.setMaxWidth(240);
            lblSample.getStyleClass().add("muted-label");

            ComboBox<ColumnRole> cmbRole = new ComboBox<>(FXCollections.observableArrayList(ColumnRole.values()));
            cmbRole.getStyleClass().add("approved-combobox");
            cmbRole.setMinWidth(210);
            ColumnRole defaultRole = UniversalBankStatementParser.classifyColumnRole(rawHeader);
            if (defaultRole == ColumnRole.IGNORE && autoRoles != null && autoRoles.containsKey(colIdx)) {
                defaultRole = autoRoles.get(colIdx);
            }
            cmbRole.setValue(defaultRole);

            int row = colIdx + 1;
            grid.add(lblCol, 0, row);
            grid.add(lblHdr, 1, row);
            grid.add(lblSample, 2, row);
            grid.add(cmbRole, 3, row);
            roleSelectors.put(colIdx, cmbRole);
        }
    }

    private static void addGridHeader(GridPane grid, int col, String title) {
        Label lbl = new Label(title);
        lbl.getStyleClass().addAll("form-section-title", "approved-strong-label");
        grid.add(lbl, col, 0);
    }

    private static Map<Integer, ColumnRole> collectSelectedRoles(Map<Integer, ComboBox<ColumnRole>> selectors) {
        Map<Integer, ColumnRole> result = new LinkedHashMap<>();
        selectors.forEach((idx, cmb) -> {
            ColumnRole role = cmb.getValue();
            if (role != null && role != ColumnRole.IGNORE) {
                result.put(idx, role);
            }
        });
        return Map.copyOf(result);
    }

    private static void persistProfile(
            ColumnMapping mapping,
            List<String> headers,
            UniversalBankStatementImportDialog.BankAccountChoice bankChoice) {
        try {
            String serialized = mapping.serialize();
            String sig = mapping.headerSignature(headers);
            if (sig != null && !sig.isBlank()) {
                ConfigManager.set("accounting.bankStatementMap.sig." + sig, serialized);
            }
            if (bankChoice != null && bankChoice.accountNumber() != null && !bankChoice.accountNumber().isBlank()) {
                String norm = UniversalBankStatementParser.normalizeAccount(bankChoice.accountNumber());
                if (!norm.isBlank()) {
                    ConfigManager.set("accounting.bankStatementMap.acc." + norm, serialized);
                }
            }
        } catch (Exception ignored) {}
    }

    private static String formatCandidateLabel(PreviewCandidateRow row) {
        String preview = row.cells().stream()
                .filter(s -> s != null && !s.isBlank())
                .limit(6)
                .reduce((a, b) -> a + " | " + b)
                .orElse("(Empty)");
        if (preview.length() > 95) preview = preview.substring(0, 92) + "…";
        return "Row " + (row.rowIndex() + 1) + ": " + preview.toLowerCase(Locale.ROOT).trim();
    }
}
