package org.example.controller;

import org.example.navigation.ScreenLifecycle;
import javafx.scene.layout.StackPane;
import org.example.util.OwnedAlert;

import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.DragEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.example.service.ImportService;
import org.example.service.PermissionService;
import org.example.importing.ImportModuleRegistry;
import org.example.importing.ImportMappingSupport;
import org.example.importing.ImportTemplateService;
import org.example.importing.ImportResultReportService;
import org.example.importing.ImportResultPolicy;
import org.example.importing.ImportPreviewService;
import org.example.importing.ImportWorkbookBridge;
import org.example.importing.PurchaseReconImportCoordinator;
import org.example.importing.BankStatementImportCoordinator;
import org.example.shared.RuntimeContract;
import org.example.api.recon.PurchaseReconApiClient;
import org.example.util.IconFactory;
import org.example.util.SpreadsheetLayoutDetector;
import org.example.util.ExportFeedbackManager;
import org.example.util.AppDialogService;
import org.example.util.BusinessClock;
import org.example.util.AppDialogService;
import org.example.util.SemanticTableCells;
import org.example.navigation.UnsavedChangesManager;
import org.example.navigation.NavigationManager;
import org.example.config.WorkspaceManager;

import java.io.File;
import java.io.FileOutputStream;
import java.awt.Desktop;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Controller for the shared ERP Excel import screen.
 *
 * Features:
 * - Drag and drop Excel files
 * - Module-specific templates
 * - Automatic column mapping
 * - Responsive column mapping display
 * - Responsive data preview
 * - Dry-run validation
 * - Background import execution
 */
public class ImportController implements ScreenLifecycle {

    /* =========================================================
       FXML CONTROLS
       ========================================================= */

    @FXML private ComboBox<String> cmbImportModule;
    @FXML private ComboBox<String> cmbImportMode;
    @FXML private TextField txtImportNote;

    @FXML private GridPane gridMapping;
    @FXML private ScrollPane mappingScrollPane;

    @FXML private Label lblChosenFile;
    @FXML private Label lblDropIcon;
    @FXML private StackPane importPageIcon;
    @FXML private Label lblActiveLoaderBadge;
    @FXML private Label lblStep1SubTitle;
    @FXML private Label lblStepMapSubTitle;
    @FXML private Label lblStepReviewSubTitle;
    @FXML private Label lblKpiChecked;
    @FXML private Label lblKpiPassed;
    @FXML private Label lblKpiFailed;
    @FXML private Label lblKpiSkipped;
    @FXML private Label lblMappingCount;
    @FXML private Label lblPreviewCount;
    @FXML private Label lblPreviewStatus;
    @FXML private Label lblReadyStatus;
    @FXML private Label lblProgressStatus;
    @FXML private Label lblProgressPercent;

    @FXML private Button btnChooseFile;
    @FXML private Button btnRunImport;
    @FXML private Button btnRevalidate;
    @FXML private Button btnAutoMap;
    @FXML private Button btnResetMapping;
    @FXML private Button btnImportGuide;
    @FXML private TextField txtSearchRecords;
    @FXML private ComboBox<String> cmbStatusFilter;
    @FXML private ComboBox<String> cmbPageSize;
    @FXML private Button btnPageFirst;
    @FXML private Button btnPagePrev;
    @FXML private Button btnPageNext;
    @FXML private Button btnPageLast;
    @FXML private Label lblPaginationInfo;

    @FXML private VBox dropZone;
    @FXML private VBox progressContainer;

    @FXML private TableView<Map<String, String>> tblPreview;
    @FXML private TableView<Map<String, String>> tblValidation;
    @FXML private TabPane reviewTabs;
    @FXML private Tab dataPreviewTab, validationResultsTab;

    @FXML private ProgressBar progressBar;
    @FXML private CheckBox chkDryRun;
    @FXML private VBox stepSelect, stepUpload, stepMap, stepReview, importCompletedPanel;
    @FXML private StackPane importShieldOverlay;
    @FXML private StackPane shieldGyroHost;
    @FXML private Label lblShieldTitle;
    @FXML private Label lblShieldDetail;
    @FXML private Label lblShieldCounter;
    @FXML private Label lblShieldPercent;
    @FXML private ProgressBar shieldProgressBar;
    @FXML private Label step1Badge, step2Badge, step3Badge, step4Badge, lblImportCompletedSummary;
    @FXML private javafx.scene.layout.Region wizardLine1, wizardLine2, wizardLine3;
    @FXML private StackPane itemChoiceIcon, customerChoiceIcon, supplierChoiceIcon, salesChoiceIcon, purchaseChoiceIcon, purchaseReconChoiceIcon, masterChoiceIcon, bankStatementChoiceIcon, selectedFileExcelIcon;
    @FXML private MenuButton btnDownloadItemTemplate, btnDownloadCustomerTemplate, btnDownloadSupplierTemplate,
                         btnDownloadSalesTemplate, btnDownloadPurchaseTemplate, btnDownloadPurchaseReconTemplate, btnDownloadMasterTemplate, btnDownloadBankStatementTemplate;

    /* =========================================================
       SERVICES AND STATE
       ========================================================= */

    private final ImportService importService = new ImportService();
    private final ImportTemplateService importTemplateService = new ImportTemplateService();
    private final ImportPreviewService importPreviewService = new ImportPreviewService();
    private final PurchaseReconImportCoordinator purchaseReconImportCoordinator = new PurchaseReconImportCoordinator();
    private final BankStatementImportCoordinator bankStatementImportCoordinator = new BankStatementImportCoordinator();

    /*
     * LinkedHashMap is important because it keeps domain fields
     * and preview columns in a predictable order.
     */
    private final Map<String, ComboBox<String>> mappingControls =
        new LinkedHashMap<>();

    private final Map<String, Label> mappingStatusLabels =
        new LinkedHashMap<>();

    private final Map<String, Label> requiredStatusLabels =
        new LinkedHashMap<>();

    private File selectedFile;
    private volatile String selectedFilePassword;

    private SpreadsheetLayoutDetector.Layout selectedLayout;

    private List<String> currentHeaders = List.of();

    private boolean rebuildingMapping;
    private volatile boolean preflightPassed;
    private ImportService.ImportResult lastPreflightResult;
    private int currentWizardStep = 1;
    private boolean importRunning;
    private boolean importCompleted;
    private String completedModule;

    private final List<Map<String, String>> allValidationRows = new ArrayList<>();
    private final List<Map<String, String>> allPreviewRows = new ArrayList<>();
    private int currentValidationPage = 1;
    private int currentPreviewPage = 1;
    private int pageSize = 50;

    /* =========================================================
       INITIALIZATION
       ========================================================= */

    @FXML
    private void initialize() {
        if (importPageIcon != null) importPageIcon.getChildren().setAll(IconFactory.icon("import", 24));

        cmbImportModule.setItems(
            FXCollections.observableArrayList(
                "Item Master",
                "Customers/CRM",
                "Suppliers/HRM",
                "Sales",
                "Purchases",
                "Master Categories and Values",
                "Purchase Recon",
                "Bank Statement"
            )
        );

        cmbImportModule.getSelectionModel().selectFirst();
        configureImportModeForModule(cmbImportModule.getValue());

        String requestedModule = ImportScreenContext.consume();

        if (
            requestedModule != null
                && cmbImportModule.getItems().contains(requestedModule)
        ) {
            cmbImportModule.setValue(requestedModule);
        }
        configureImportModeForModule(cmbImportModule.getValue());

        configureIcons();
        configurePreviewTable();

        progressContainer.setVisible(false);
        progressContainer.setManaged(false);

        btnRunImport.setDisable(true);

        if (shieldGyroHost != null && shieldGyroHost.getChildren().isEmpty()) {
            shieldGyroHost.getChildren().add(org.example.util.LoadingOverlayHelper.createGyroscope(64.0));
        }
        if (importShieldOverlay != null) {
            importShieldOverlay.addEventFilter(javafx.scene.input.MouseEvent.ANY, javafx.event.Event::consume);
            importShieldOverlay.addEventFilter(javafx.scene.input.KeyEvent.ANY, javafx.event.Event::consume);
        }

        showWizardStep(1);
        Platform.runLater(() -> UnsavedChangesManager.installGuard(btnRunImport, this::allowNavigationAway));

        cmbImportModule.valueProperty().addListener(
            (observable, oldValue, newValue) -> {
                configureImportModeForModule(newValue);

                if (rebuildingMapping || selectedFile == null) {
                    return;
                }

                invalidatePreflight("Import type changed • Run validation again");
                reloadSelectedWorkbookForModule();
            }
        );
        cmbImportMode.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (Objects.equals(oldValue, newValue) || selectedFile == null) return;
            invalidatePreflight("Import mode changed • Run validation again");
            updateMappingSummary();
        });

        if (chkDryRun != null) {
            chkDryRun.selectedProperty().addListener((obs, oldV, newV) -> {
                boolean dry = Boolean.TRUE.equals(newV);
                btnRunImport.setText(dry ? "Test Validation (Dry Run)" : "Import Records");
                updateMappingSummary();
            });
        }
        if (cmbStatusFilter != null) {
            cmbStatusFilter.setItems(FXCollections.observableArrayList("All Records", "Failed Only", "Passed Only", "Skipped Only"));
            cmbStatusFilter.getSelectionModel().selectFirst();
            cmbStatusFilter.valueProperty().addListener((obs, o, n) -> {
                currentValidationPage = 1;
                applyFilterAndPagination();
            });
        }
        if (cmbPageSize != null) {
            cmbPageSize.setItems(FXCollections.observableArrayList("50 / page", "100 / page", "250 / page", "500 / page", "All"));
            cmbPageSize.getSelectionModel().selectFirst();
            cmbPageSize.valueProperty().addListener((obs, o, n) -> {
                pageSize = parsePageSize(n);
                currentValidationPage = 1;
                currentPreviewPage = 1;
                applyFilterAndPagination();
            });
        }
        if (txtSearchRecords != null) {
            txtSearchRecords.textProperty().addListener((obs, o, n) -> {
                currentValidationPage = 1;
                currentPreviewPage = 1;
                applyFilterAndPagination();
            });
        }
        if (reviewTabs != null) {
            reviewTabs.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
                applyFilterAndPagination();
            });
        }
    }


    private void configureImportModeForModule(String module){
        if(cmbImportMode==null)return;
        String current=cmbImportMode.getValue();
        if("Sales".equals(module)||"Purchases".equals(module)){
            cmbImportMode.setItems(FXCollections.observableArrayList("Create new • Skip existing posted documents"));
            cmbImportMode.setTooltip(new Tooltip("Existing posted Sales/Purchase documents are protected from generic bulk updates."));
            cmbImportMode.getSelectionModel().selectFirst();
        }else if("Purchase Recon".equals(module)){
            cmbImportMode.setItems(FXCollections.observableArrayList("Reconciliation duplicate policy (managed automatically)"));
            cmbImportMode.setTooltip(new Tooltip("Purchase Recon applies its own duplicate and reconciliation rules."));
            cmbImportMode.getSelectionModel().selectFirst();
        }else if("Bank Statement".equals(module)){
            cmbImportMode.setItems(FXCollections.observableArrayList("Statement duplicate policy (managed automatically)"));
            cmbImportMode.setTooltip(new Tooltip("Bank Statement applies its own statement/batch duplicate rules."));
            cmbImportMode.getSelectionModel().selectFirst();
        }else{
            cmbImportMode.setItems(FXCollections.observableArrayList(
                    "Update non-blank fields (recommended)","Create new only","Create or update","Skip existing"));
            cmbImportMode.setTooltip(new Tooltip("Choose how matching existing master records are handled. Changing this policy requires validation again."));
            if(current!=null&&cmbImportMode.getItems().contains(current))cmbImportMode.setValue(current);
            else cmbImportMode.getSelectionModel().selectFirst();
        }
        cmbImportMode.setDisable(importRunning||isFixedImportPolicy(module));
    }

    private boolean isFixedImportPolicy(String module){
        return "Sales".equals(module)||"Purchases".equals(module)||"Purchase Recon".equals(module)||"Bank Statement".equals(module);
    }

    private ImportService.ImportMode selectedImportMode(){
        String module=cmbImportModule==null?null:cmbImportModule.getValue();
        if("Sales".equals(module)||"Purchases".equals(module))return ImportService.ImportMode.CREATE_ONLY;
        if("Purchase Recon".equals(module)||"Bank Statement".equals(module))return ImportService.ImportMode.SKIP_EXISTING;
        int index=cmbImportMode==null?-1:cmbImportMode.getSelectionModel().getSelectedIndex();
        return switch(index){case 1->ImportService.ImportMode.CREATE_ONLY;case 2->ImportService.ImportMode.UPSERT;case 3->ImportService.ImportMode.SKIP_EXISTING;default->ImportService.ImportMode.UPDATE_NON_BLANK;};
    }

    @FXML private void selectItemMaster(){ 
        if (!PermissionService.allowedSubSection("IMPORT", "ITEMS")) { showWarning("Permission Denied", "You do not have permission to import Item Master data."); return; }
        selectModuleAndContinue("Item Master"); 
    }
    @FXML private void selectCustomers(){ 
        if (!PermissionService.allowedSubSection("IMPORT", "CUSTOMERS")) { showWarning("Permission Denied", "You do not have permission to import Customers."); return; }
        selectModuleAndContinue("Customers/CRM"); 
    }
    @FXML private void selectSuppliers(){ 
        if (!PermissionService.allowedSubSection("IMPORT", "SUPPLIERS")) { showWarning("Permission Denied", "You do not have permission to import Suppliers."); return; }
        selectModuleAndContinue("Suppliers/HRM"); 
    }
    @FXML private void selectSales(){ 
        if (!PermissionService.allowedSubSection("IMPORT", "SALES")) { showWarning("Permission Denied", "You do not have permission to import Sales invoices."); return; }
        selectModuleAndContinue("Sales"); 
    }
    @FXML private void selectPurchases(){ 
        if (!PermissionService.allowedSubSection("IMPORT", "PURCHASES")) { showWarning("Permission Denied", "You do not have permission to import Purchase bills."); return; }
        selectModuleAndContinue("Purchases"); 
    }
    @FXML private void selectMasterValues(){ 
        if (!PermissionService.allowedSubSection("IMPORT", "MASTERS")) { showWarning("Permission Denied", "You do not have permission to import Master categories and values."); return; }
        selectModuleAndContinue("Master Categories and Values"); 
    }
    @FXML private void selectPurchaseRecon(){ 
        if (!PermissionService.allowedSubSection("IMPORT", "PURCHASES")) { showWarning("Permission Denied", "You do not have permission to import Purchase Recon data."); return; }
        selectModuleAndContinue("Purchase Recon"); 
    }
    @FXML private void selectBankStatement(){ 
        if (!PermissionService.allowedSubSection("IMPORT", "BANK")) { showWarning("Permission Denied", "You do not have permission to import Bank Statements."); return; }
        selectModuleAndContinue("Bank Statement"); 
    }
    private void selectModuleAndContinue(String module){ cmbImportModule.setValue(module); showWizardStep(2); }
    @FXML private void wizardBackToSelect(){ showWizardStep(1); }
    @FXML private void wizardBackToUpload(){ showWizardStep(2); }
    @FXML private void wizardBackToMap(){ showWizardStep(3); }
    @FXML private void wizardContinueUpload(){ if(selectedFile==null){showWarning("Choose a file","Select an import file before continuing.");return;} showWizardStep(3); }
    @FXML private void wizardContinueMap(){ if(!requiredMappingsComplete()){showWarning("Required mappings are missing","Map all required fields before continuing.");return;} showWizardStep(4); runPreflightValidation(); }
    private void showWizardStep(int step){
        currentWizardStep = Math.max(1, Math.min(4, step));
        if (importCompletedPanel != null && step != 4) { importCompletedPanel.setVisible(false); importCompletedPanel.setManaged(false); }
        VBox[] panes={stepSelect,stepUpload,stepMap,stepReview};
        for(int i=0;i<panes.length;i++) {
            if(panes[i]!=null){
                panes[i].setVisible(i==step-1);
                panes[i].setManaged(i==step-1);
            }
        }

        Label[] badges={step1Badge,step2Badge,step3Badge,step4Badge};
        for(int i=0;i<badges.length;i++) {
            if(badges[i]==null) continue;
            badges[i].getStyleClass().removeAll("wizard-active","wizard-done","wizard-pending");
            if(i < step-1) {
                badges[i].setText("✓");
                badges[i].getStyleClass().add("wizard-done");
            } else {
                badges[i].setText(String.valueOf(i+1));
                badges[i].getStyleClass().add(i==step-1 ? "wizard-active" : "wizard-pending");
            }
        }

        javafx.scene.layout.Region[] lines={wizardLine1,wizardLine2,wizardLine3};
        for(int i=0;i<lines.length;i++) {
            if(lines[i]==null) continue;
            lines[i].getStyleClass().removeAll("wizard-line-done","wizard-line-active","wizard-line-pending");
            if(i < step-1) lines[i].getStyleClass().add("wizard-line-done");
            else if(i == step-1 && step < 4) lines[i].getStyleClass().add("wizard-line-active");
            else lines[i].getStyleClass().add("wizard-line-pending");
        }

        String mod = cmbImportModule == null ? null : cmbImportModule.getValue();
        if (lblActiveLoaderBadge != null) {
            if (step > 1 && mod != null && !mod.isBlank()) {
                lblActiveLoaderBadge.setText(mod + " Loader");
                lblActiveLoaderBadge.setVisible(true);
                lblActiveLoaderBadge.setManaged(true);
            } else {
                lblActiveLoaderBadge.setVisible(false);
                lblActiveLoaderBadge.setManaged(false);
            }
        }
        if (lblStep1SubTitle != null) {
            lblStep1SubTitle.setText(step > 1 && mod != null ? "Selected: " + mod : "Choose what to import");
        }
        if (lblStepMapSubTitle != null && mod != null) {
            lblStepMapSubTitle.setText("Map Excel columns to " + mod + " ERP fields.");
        }
        if (lblStepReviewSubTitle != null && mod != null) {
            lblStepReviewSubTitle.setText("Review & Validate " + mod + " mapped records before importing.");
        }
    }

    private void configureIcons() {

        btnChooseFile.setGraphic(IconFactory.compactIcon("folder", 16));
        btnRunImport.setGraphic(IconFactory.compactIcon("import", 16));
        if (btnRevalidate != null) btnRevalidate.setGraphic(IconFactory.compactIcon("validate", 16));
        lblDropIcon.setGraphic(IconFactory.icon("import", 30));

        if (btnImportGuide != null) {
            btnImportGuide.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            btnImportGuide.setText("");
            btnImportGuide.setGraphic(IconFactory.compactIcon("info", 16));
            btnImportGuide.setTooltip(new Tooltip("Data Import & Migration Operational Guide"));
        }
        if (btnAutoMap != null) btnAutoMap.setGraphic(IconFactory.compactIcon("settings", 16));
        if (btnResetMapping != null) btnResetMapping.setGraphic(IconFactory.compactIcon("reset", 16));

        configureTemplateMenuButton(btnDownloadItemTemplate, "Item Master");
        configureTemplateMenuButton(btnDownloadCustomerTemplate, "Customers/CRM");
        configureTemplateMenuButton(btnDownloadSupplierTemplate, "Suppliers/HRM");
        configureTemplateMenuButton(btnDownloadSalesTemplate, "Sales");
        configureTemplateMenuButton(btnDownloadPurchaseTemplate, "Purchases");
        configureTemplateMenuButton(btnDownloadPurchaseReconTemplate, "Purchase Recon");
        configureTemplateMenuButton(btnDownloadBankStatementTemplate, "Bank Statement");
        configureTemplateMenuButton(btnDownloadMasterTemplate, "Master Categories and Values");

        if (itemChoiceIcon != null) itemChoiceIcon.getChildren().setAll(IconFactory.icon("item", 46));
        if (customerChoiceIcon != null) customerChoiceIcon.getChildren().setAll(IconFactory.icon("customer", 46));
        if (supplierChoiceIcon != null) supplierChoiceIcon.getChildren().setAll(IconFactory.icon("supplier", 46));
        if (salesChoiceIcon != null) salesChoiceIcon.getChildren().setAll(IconFactory.icon("sale", 46));
        if (purchaseChoiceIcon != null) purchaseChoiceIcon.getChildren().setAll(IconFactory.icon("purchase", 46));
        if (purchaseReconChoiceIcon != null) purchaseReconChoiceIcon.getChildren().setAll(IconFactory.icon("reconcile", 46));
        if (bankStatementChoiceIcon != null) bankStatementChoiceIcon.getChildren().setAll(IconFactory.icon("bank", 46));
        if (masterChoiceIcon != null) masterChoiceIcon.getChildren().setAll(IconFactory.icon("master", 46));
        if (selectedFileExcelIcon != null) selectedFileExcelIcon.getChildren().setAll(IconFactory.icon("excel", 30));
    }

    private void configurePreviewTable() {

        tblPreview.setPlaceholder(
            new Label("Select an import file to preview its data.")
        );
    }

    /* =========================================================
       MODULE HELPERS
       ========================================================= */

    private List<String> getDomainFieldsForModule() {
        return ImportModuleRegistry.fields(cmbImportModule.getValue());
    }


    private Set<String> getRequiredFieldsForModule() {
        return ImportModuleRegistry.requiredFields(cmbImportModule.getValue());
    }


    private String getDataTypeForField(String field) {
        return ImportModuleRegistry.dataType(field);
    }


    private String humanize(String field) {
        return ImportModuleRegistry.humanize(field);
    }


    /* =========================================================
       FILE INSPECTION AND MAPPING
       ========================================================= */

    @FunctionalInterface
    private interface PasswordOperation<T> {
        T run(String password) throws Exception;
    }

    private <T> T executeWithPasswordRetry(File file, PasswordOperation<T> op) throws Exception {
        String candidate = selectedFilePassword;
        boolean retry = false;
        while (true) {
            try {
                T result = op.run(candidate);
                selectedFilePassword = candidate;
                return result;
            } catch (Exception ex) {
                if (!ImportWorkbookBridge.isEncryptedException(ex)) {
                    throw ex;
                }
                Optional<String> entered = AppDialogService.promptFilePassword(
                    btnChooseFile, file != null ? file.getName() : "selected file", retry);
                if (entered.isEmpty()) {
                    throw new IllegalArgumentException(
                        "Password required to open '" + (file != null ? file.getName() : "file") + "'.");
                }
                candidate = entered.get();
                retry = true;
            }
        }
    }

    private List<String> readHeaders(File file) throws Exception {
        ImportPreviewService.Inspection inspection = executeWithPasswordRetry(file, pw ->
            importPreviewService.inspect(file, cmbImportModule.getValue(), getDomainFieldsForModule(), pw));
        selectedLayout = inspection.layout();
        return inspection.headers();
    }

    private Map<String, String> generateAutoMapping(
        List<String> headers
    ) {
        return ImportMappingSupport.autoMap(getDomainFieldsForModule(), headers);
    }




    /* =========================================================
       RESPONSIVE MAPPING GRID
       ========================================================= */

    private void buildMappingGrid(
        List<String> headers,
        Map<String, String> autoMapping
    ) {

        rebuildingMapping = true;

        try {

            gridMapping.getChildren().clear();
            gridMapping.getColumnConstraints().clear();

            mappingControls.clear();
            mappingStatusLabels.clear();
            requiredStatusLabels.clear();

            configureMappingGridColumns();

            addMappingHeader();

            List<String> domainFields =
                getDomainFieldsForModule();

            Set<String> requiredFields =
                getRequiredFieldsForModule();

            int rowIndex = 1;

            for (String field : domainFields) {

                addMappingRow(
                    rowIndex,
                    field,
                    headers,
                    autoMapping.get(field),
                    requiredFields.contains(field)
                );

                rowIndex++;
            }

            updateMappingSummary();
            schedulePreviewRefresh();

        } finally {
            rebuildingMapping = false;
        }
    }

    private void configureMappingGridColumns() {

        ColumnConstraints handleColumn =
            new ColumnConstraints(36);

        ColumnConstraints systemFieldColumn =
            new ColumnConstraints();

        systemFieldColumn.setMinWidth(160);
        systemFieldColumn.setPrefWidth(210);
        systemFieldColumn.setHgrow(Priority.SOMETIMES);

        ColumnConstraints excelColumn =
            new ColumnConstraints();

        excelColumn.setMinWidth(300);
        excelColumn.setPrefWidth(450);
        excelColumn.setHgrow(Priority.ALWAYS);

        ColumnConstraints typeColumn =
            new ColumnConstraints(130);

        ColumnConstraints requiredColumn =
            new ColumnConstraints(95);

        ColumnConstraints statusColumn =
            new ColumnConstraints(115);

        gridMapping
            .getColumnConstraints()
            .addAll(
                handleColumn,
                systemFieldColumn,
                excelColumn,
                typeColumn,
                requiredColumn,
                statusColumn
            );
    }

    private void addMappingHeader() {

        addMappingHeaderLabel("", 0);
        addMappingHeaderLabel("System Field", 1);
        addMappingHeaderLabel("Excel Column", 2);
        addMappingHeaderLabel("Data Type / Format", 3);
        addMappingHeaderLabel("Required", 4);
        addMappingHeaderLabel("Status", 5);
    }

    private void addMappingHeaderLabel(
        String text,
        int column
    ) {

        Label label = new Label(text);
        label.getStyleClass().add("import-mapping-header");

        GridPane.setHgrow(label, Priority.ALWAYS);
        label.setMaxWidth(Double.MAX_VALUE);

        gridMapping.add(label, column, 0);
    }

    private void addMappingRow(
        int rowIndex,
        String field,
        List<String> headers,
        String mappedHeader,
        boolean required
    ) {

        Label dragHandle = new Label("⋮⋮");
        dragHandle.getStyleClass().add("import-mapping-handle");

        Label fieldLabel = new Label(humanize(field));
        fieldLabel.getStyleClass().add("import-mapping-field");

        ComboBox<String> mappingCombo =
            new ComboBox<>(
                FXCollections.observableArrayList(headers)
            );

        mappingCombo.setPromptText("Select Excel column");
        mappingCombo.setMaxWidth(Double.MAX_VALUE);
        mappingCombo.getStyleClass().add(
            "import-mapping-combo"
        );

        if (mappedHeader != null) {
            mappingCombo.setValue(mappedHeader);
        }

        Label dataTypeLabel =
            new Label(getDataTypeForField(field));

        dataTypeLabel
            .getStyleClass()
            .add("import-data-type");

        Label requiredLabel =
            new Label(required ? "Required" : "Optional");

        requiredLabel
            .getStyleClass()
            .add(
                required
                    ? "import-required"
                    : "import-optional"
            );

        Label statusLabel = new Label();

        mappingControls.put(field, mappingCombo);
        mappingStatusLabels.put(field, statusLabel);
        requiredStatusLabels.put(field, requiredLabel);

        updateRowMappingStatus(
            field,
            mappingCombo.getValue()
        );

        mappingCombo
            .valueProperty()
            .addListener(
                (
                    observable,
                    oldValue,
                    newValue
                ) -> {

                    if (rebuildingMapping) {
                        return;
                    }

                    updateRowMappingStatus(
                        field,
                        newValue
                    );

                    invalidatePreflight("Mappings changed • Run validation again");
                    updateMappingSummary();
                    schedulePreviewRefresh();
                }
            );

        addMappingCell(dragHandle, 0, rowIndex);
        addMappingCell(fieldLabel, 1, rowIndex);
        addMappingCell(mappingCombo, 2, rowIndex);
        addMappingCell(dataTypeLabel, 3, rowIndex);
        addMappingCell(requiredLabel, 4, rowIndex);
        addMappingCell(statusLabel, 5, rowIndex);
    }

    private void addMappingCell(
        Control control,
        int column,
        int row
    ) {

        control.getStyleClass().add(
            "import-mapping-cell"
        );

        control.setMaxWidth(Double.MAX_VALUE);
        GridPane.setHgrow(control, Priority.ALWAYS);

        gridMapping.add(control, column, row);
    }

    private void updateRowMappingStatus(
        String field,
        String mappedHeader
    ) {

        Label statusLabel =
            mappingStatusLabels.get(field);

        if (statusLabel == null) {
            return;
        }

        statusLabel
            .getStyleClass()
            .removeAll(
                "import-mapped-status",
                "import-unmapped-status"
            );

        if (
            mappedHeader != null
                && !mappedHeader.isBlank()
        ) {

            statusLabel.setText("Mapped");
            statusLabel
                .getStyleClass()
                .add("import-mapped-status");

        } else {

            statusLabel.setText("Not mapped");
            statusLabel
                .getStyleClass()
                .add("import-unmapped-status");
        }
    }

    private void updateMappingSummary() {

        int total = mappingControls.size();

        long mapped =
            mappingControls
                .values()
                .stream()
                .filter(
                    combo ->
                        combo.getValue() != null
                            && !combo
                            .getValue()
                            .isBlank()
                )
                .count();

        lblMappingCount.setText(
            mapped + " of " + total + " fields mapped"
        );

        boolean mappingsComplete = requiredMappingsComplete();
        boolean dry = chkDryRun != null && chkDryRun.isSelected();
        if (btnRunImport != null) {
            btnRunImport.setText(dry ? "Test Validation (Dry Run)" : "Import Records");
            btnRunImport.setDisable(!isImportReady());
        }

        if (selectedFile == null) {
            lblReadyStatus.setText(
                "Choose an import file (.xlsx, .xls, .csv) to begin"
            );
            lblReadyStatus.getStyleClass().setAll("badge", "badge-pill", "status-warning");
        } else if (!mappingsComplete) {
            lblReadyStatus.setText(
                "Map all required fields before importing"
            );
            lblReadyStatus.getStyleClass().setAll("badge", "badge-pill", "status-warning");
        } else if (dry) {
            lblReadyStatus.setText("Dry-run test mode • Ready to validate without saving");
            lblReadyStatus.getStyleClass().setAll("badge", "badge-pill", "status-info");
        } else if (!preflightPassed) {
            lblReadyStatus.setText("Run validation before importing");
            lblReadyStatus.getStyleClass().setAll("badge", "badge-pill", "status-info");
        } else {
            lblReadyStatus.setText("All validations passed • Ready to import " + selectedFile.getName());
            lblReadyStatus.getStyleClass().setAll("badge", "badge-pill", "status-positive");
        }
    }

    private boolean isImportReady() {
        if (importRunning || selectedFile == null) return false;
        if (chkDryRun != null && chkDryRun.isSelected()) {
            return requiredMappingsComplete();
        }
        return preflightPassed;
    }

    private void invalidatePreflight(String status) {
        preflightPassed = false;
        lastPreflightResult = null;
        if (btnRunImport != null) {
            boolean dry = chkDryRun != null && chkDryRun.isSelected();
            btnRunImport.setDisable(dry ? (importRunning || selectedFile == null || !requiredMappingsComplete()) : true);
        }
        if (status != null && !status.isBlank() && lblReadyStatus != null) lblReadyStatus.setText(status);
    }

    private boolean requiredMappingsComplete() {
        String module = cmbImportModule != null ? cmbImportModule.getValue() : null;
        boolean partyModule = "Customers/CRM".equals(module) || "Suppliers/HRM".equals(module);
        ComboBox<String> gstinCombo = mappingControls.get("gstin");
        boolean gstinMapped = partyModule && gstinCombo != null && gstinCombo.getValue() != null && !gstinCombo.getValue().isBlank();

        Set<String> requiredFields =
            getRequiredFieldsForModule();

        for (String field : requiredFields) {
            if (partyModule && "name".equals(field) && gstinMapped) {
                continue;
            }

            ComboBox<String> combo =
                mappingControls.get(field);

            if (
                combo == null
                    || combo.getValue() == null
                    || combo
                    .getValue()
                    .isBlank()
            ) {
                return false;
            }
        }

        return true;
    }

    @FXML
    private void autoMapColumns() {

        if (selectedFile == null) {
            showWarning(
                "No workbook selected",
                "Choose an Excel workbook first."
            );
            return;
        }

        Map<String, String> autoMapping =
            generateAutoMapping(currentHeaders);

        rebuildingMapping = true;

        try {

            mappingControls.forEach(
                (field, combo) ->
                    combo.setValue(
                        autoMapping.get(field)
                    )
            );

        } finally {
            rebuildingMapping = false;
        }

        invalidatePreflight("Mappings changed • Run validation again");
        refreshAllMappingStatuses();
        updateMappingSummary();
        schedulePreviewRefresh();
    }

    @FXML
    private void resetMapping() {

        rebuildingMapping = true;

        try {
            mappingControls
                .values()
                .forEach(
                    combo ->
                        combo
                            .getSelectionModel()
                            .clearSelection()
                );
        } finally {
            rebuildingMapping = false;
        }

        invalidatePreflight("Mappings changed • Run validation again");
        refreshAllMappingStatuses();
        updateMappingSummary();
        schedulePreviewRefresh();
    }

    private void refreshAllMappingStatuses() {

        mappingControls.forEach(
            (field, combo) ->
                updateRowMappingStatus(
                    field,
                    combo.getValue()
                )
        );
    }

    /* =========================================================
       RESPONSIVE PREVIEW TABLE
       ========================================================= */

    private void schedulePreviewRefresh() {

        if (selectedFile == null) {

            tblPreview
                .getColumns()
                .clear();

            tblPreview
                .getItems()
                .clear();

            lblPreviewCount.setText("0 rows");
            lblPreviewStatus.setText(
                "No preview loaded"
            );

            return;
        }

        buildPreviewColumns();
        loadPreviewRows();
    }

    private void buildPreviewColumns() {

        tblPreview.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        tblPreview.getColumns().clear();
        tblPreview.setRowFactory(null);

        List<String> mappedFields =
            getMappedFieldsInDomainOrder();

        if ("Purchase Recon".equals(cmbImportModule.getValue())) {
            TableColumn<Map<String, String>, String> sheetColumn = new TableColumn<>("Sheet");
            sheetColumn.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().getOrDefault("_source_sheet", "")));
            sheetColumn.setMinWidth(120);
            IconFactory.applyTableHeaderIcon(sheetColumn, "document");
            tblPreview.getColumns().add(sheetColumn);
            TableColumn<Map<String, String>, String> rowColumn = new TableColumn<>("Row");
            rowColumn.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().getOrDefault("_source_row", "")));
            rowColumn.setMinWidth(90);
            IconFactory.applyTableHeaderIcon(rowColumn, "reference");
            tblPreview.getColumns().add(rowColumn);
        }

        for (String field : mappedFields) {

            String label = humanize(field);
            TableColumn<Map<String, String>, String> column =
                new TableColumn<>(label);

            column.setCellValueFactory(
                cellData ->
                    new SimpleStringProperty(
                        cellData
                            .getValue()
                            .getOrDefault(field, "")
                    )
            );
            column.setMinWidth(Math.max(130, label.length() * 11));
            IconFactory.applyTableHeaderIcon(column, semanticIconForField(field));

            tblPreview
                .getColumns()
                .add(column);
        }
    }

    private List<String> getMappedFieldsInDomainOrder() {

        List<String> mappedFields =
            new ArrayList<>();

        for (String field : getDomainFieldsForModule()) {

            ComboBox<String> combo =
                mappingControls.get(field);

            if (
                combo != null
                    && combo.getValue() != null
                    && !combo
                    .getValue()
                    .isBlank()
            ) {
                mappedFields.add(field);
            }
        }

        return mappedFields;
    }

    private String semanticIconForField(String field) {
        return switch (field == null ? "" : field) {
            case "invoice_date", "transaction_date", "value_date" -> "calendar";
            case "party_code" -> "reference";
            case "contact_person", "name" -> "customer";
            case "item_code", "description", "remarks" -> "item";
            case "category", "category_code", "category_name", "value", "value_code" -> "category";
            case "unit" -> "unit";
            case "hsn", "gst", "gst_percent", "gstin", "discount_percent" -> "tax";
            case "quantity", "opening_stock", "minimum_stock" -> "quantity";
            case "purchase_price", "selling_price", "rate", "amount", "balance", "opening_balance", "paid_amount",
                 "charge_1_amount", "charge_2_amount" -> "currency";
            case "charge_1_type", "charge_2_type", "additional_charges" -> "expense";
            case "charge_1_taxable", "charge_2_taxable", "charge_1_gst_percent", "charge_2_gst_percent" -> "tax";
            case "attachment_file", "attachment_files" -> "attachment";
            case "email" -> "email";
            case "phone" -> "phone";
            case "address", "location" -> "location";
            case "reference" -> "link";
            case "direction" -> "status";
            case "is_active" -> "status";
            default -> "document";
        };
    }

    private void loadPreviewRows() {
        try {
            ImportPreviewService.Preview preview = executeWithPasswordRetry(selectedFile, pw ->
                importPreviewService.preview(
                    selectedFile, cmbImportModule.getValue(), collectCurrentMapping(), getMappedFieldsInDomainOrder(), pw));
            allPreviewRows.clear();
            allPreviewRows.addAll(preview.rows());
            currentPreviewPage = 1;
            applyFilterAndPagination();
            String suffix = "Purchase Recon".equals(cmbImportModule.getValue())
                ? " • " + preview.sheetCount() + " sheet" + (preview.sheetCount() == 1 ? "" : "s")
                : "";
            if (lblPreviewCount != null) lblPreviewCount.setText(preview.rows().size() + " rows shown" + suffix);
            lblPreviewStatus.setText(preview.message());
            lblPreviewStatus.getStyleClass().removeAll("import-success-text", "import-warning-text");
            lblPreviewStatus.getStyleClass().add(preview.success() ? "import-success-text" : "import-warning-text");
        } catch (Exception exception) {
            allPreviewRows.clear();
            tblPreview.getItems().clear();
            if (lblPreviewCount != null) lblPreviewCount.setText("0 rows");
            lblPreviewStatus.setText("Preview could not be loaded: " + safeMessage(exception));
            lblPreviewStatus.getStyleClass().removeAll("import-success-text", "import-warning-text");
            lblPreviewStatus.getStyleClass().add("import-warning-text");
            applyFilterAndPagination();
        }
    }

    /* =========================================================
       FILE SELECTION AND DRAG/DROP
       ========================================================= */

    @FXML
    private void onChooseImportFile() {

        FileChooser chooser = new FileChooser();

        boolean bankStatement = "Bank Statement".equals(cmbImportModule.getValue());
        chooser.setTitle(bankStatement ? "Select Bank Statement (.xlsx, .xls, .csv, .pdf)" : "Select Excel File");

        chooser
            .getExtensionFilters()
            .add(
                bankStatement
                    ? new FileChooser.ExtensionFilter("Bank Statement Files (*.xlsx, *.xls, *.csv, *.pdf)", "*.xlsx", "*.xls", "*.csv", "*.pdf")
                    : new FileChooser.ExtensionFilter("Supported Data Files (*.xlsx, *.xls, *.csv)", "*.xlsx", "*.xls", "*.csv")
            );

        File file =
            chooser.showOpenDialog(
                btnChooseFile
                    .getScene()
                    .getWindow()
            );

        if (file != null) {
            selectFile(file);
        }
    }

    @FXML
    private void onDragOver(DragEvent event) {

        if (
            event
                .getDragboard()
                .hasFiles()
                && isSupportedImportFile(
                event
                    .getDragboard()
                    .getFiles()
                    .getFirst()
            )
        ) {
            event.acceptTransferModes(
                TransferMode.COPY
            );
        }

        event.consume();
    }

    @FXML
    private void onDragEntered(DragEvent event) {

        if (
            event
                .getDragboard()
                .hasFiles()
        ) {

            if (
                !dropZone
                    .getStyleClass()
                    .contains("drag-active")
            ) {
                dropZone
                    .getStyleClass()
                    .add("drag-active");
            }
        }

        event.consume();
    }

    @FXML
    private void onDragExited(DragEvent event) {

        dropZone
            .getStyleClass()
            .remove("drag-active");

        event.consume();
    }

    @FXML
    private void onDragDropped(DragEvent event) {

        dropZone
            .getStyleClass()
            .remove("drag-active");

        boolean accepted = false;

        if (
            event
                .getDragboard()
                .hasFiles()
        ) {

            File file =
                event
                    .getDragboard()
                    .getFiles()
                    .getFirst();

            if (isSupportedImportFile(file)) {

                selectFile(file);
                accepted = true;

            } else {

                boolean bankStatement = cmbImportModule != null && "Bank Statement".equals(cmbImportModule.getValue());
                showWarning(
                    "Unsupported file",
                    bankStatement
                        ? "Please choose a supported Bank Statement file (.xlsx, .xls, .csv, or .pdf)."
                        : "Please choose a supported spreadsheet or CSV file (.xlsx, .xls, or .csv)."
                );
            }
        }

        event.setDropCompleted(accepted);
        event.consume();
    }

    private boolean isSupportedImportFile(File file) {

        String name =
            file == null
                ? ""
                : file
                .getName()
                .toLowerCase(Locale.ROOT);

        boolean bankStatement = cmbImportModule != null && "Bank Statement".equals(cmbImportModule.getValue());
        return name.endsWith(".xlsx") || name.endsWith(".xls") || name.endsWith(".csv") || (bankStatement && name.endsWith(".pdf"));
    }

    private void selectFile(File file) {

        if (!isSupportedImportFile(file)) {

            boolean bankStatement = cmbImportModule != null && "Bank Statement".equals(cmbImportModule.getValue());
            showWarning(
                "Unsupported file",
                bankStatement
                    ? "Please choose a supported Bank Statement file (.xlsx, .xls, .csv, or .pdf)."
                    : "Please choose a supported spreadsheet or CSV file (.xlsx, .xls, or .csv)."
            );

            return;
        }

        List<String> headers;
        selectedFilePassword = null;

        try {

            headers = readHeaders(file);

        } catch (Exception exception) {

            selectedFilePassword = null;
            showWarning(
                "Workbook cannot be read",
                safeMessage(exception)
            );

            return;
        }

        if (headers.isEmpty()) {

            showWarning(
                "Workbook cannot be read",
                "No usable column headings were found "
                    + "in any worksheet."
            );

            return;
        }

        selectedFile = file;
        currentHeaders = List.copyOf(headers);
        invalidatePreflight("File changed • Run validation again");

        long sizeInKb =
            Math.max(
                1,
                file.length() / 1024
            );

        lblChosenFile.setText(
            file.getName()
                + "  •  "
                + sizeInKb
                + " KB"
        );
        lblChosenFile.getStyleClass().setAll("selected-file", "badge", "badge-pill", "status-positive");

        buildMappingGrid(
            currentHeaders,
            generateAutoMapping(currentHeaders)
        );

        progressBar.setProgress(0);

        updateMappingSummary();
    }

    private void reloadSelectedWorkbookForModule() {

        if (selectedFile == null) {
            return;
        }

        try {

            currentHeaders =
                List.copyOf(
                    readHeaders(selectedFile)
                );

            buildMappingGrid(
                currentHeaders,
                generateAutoMapping(currentHeaders)
            );

        } catch (Exception exception) {

            showWarning(
                "Workbook cannot be read",
                safeMessage(exception)
            );
        }
    }

    @FXML
    private void runPreflightValidation() {
        if (selectedFile == null || !requiredMappingsComplete()) return;
        preflightPassed = false;
        lastPreflightResult = null;
        if (tblValidation != null) { tblValidation.getColumns().clear(); tblValidation.getItems().clear(); }
        if (reviewTabs != null && dataPreviewTab != null) reviewTabs.getSelectionModel().select(dataPreviewTab);
        btnRunImport.setDisable(true);
        lblReadyStatus.setText("Validating format, mandatory fields and master references...");
        lblPreviewStatus.setText("Validation in progress...");
        Map<String,String> mapping = collectCurrentMapping();
        ImportService.ImportMode mode = selectedImportMode();
        String module = cmbImportModule.getValue();
        Task<ImportService.ImportResult> task = new Task<>() {
            @Override protected ImportService.ImportResult call() throws Exception {
                return executeImport(module, mapping, true, mode);
            }
        };
        task.setOnSucceeded(e -> {
            lastPreflightResult = task.getValue();
            showValidationTable(lastPreflightResult);
            preflightPassed = lastPreflightResult != null && lastPreflightResult.failedCount() == 0
                && lastPreflightResult.details.stream().noneMatch(r -> "FAILED".equalsIgnoreCase(r.status));
            lblReadyStatus.getStyleClass().removeAll("import-success-text","import-warning-text");
            if (preflightPassed) {
                lblReadyStatus.setText("All validations passed • Ready to import");
                lblReadyStatus.getStyleClass().add("import-success-text");
            } else {
                lblReadyStatus.setText("Validation failed • Fix the red rows before import");
                lblReadyStatus.getStyleClass().add("import-warning-text");
            }
            if (reviewTabs != null && validationResultsTab != null && !preflightPassed) reviewTabs.getSelectionModel().select(validationResultsTab);
            updateMappingSummary();
        });
        task.setOnFailed(e -> {
            preflightPassed = false;
            if (tblValidation != null) tblValidation.getItems().clear();
            lblPreviewStatus.setText("Validation failed: " + safeMessage(task.getException()));
            lblReadyStatus.setText("Validation failed • Import blocked");
            updateMappingSummary();
        });
        Thread thread = new Thread(task, "dse-import-preflight");
        thread.setDaemon(true);
        thread.start();
    }

    private void showValidationTable(ImportService.ImportResult result) {
        tblValidation.getColumns().clear();
        addValidationColumn("Sheet / Rows", "rows");
        addValidationColumn("Record / Reference", "reference");
        addValidationColumn("Mandatory", "mandatory");
        addValidationColumn("Format", "format");
        addValidationColumn("Master Match", "master");
        addValidationColumn("Data / Duplicate", "data");
        addValidationColumn("Result / Error", "message");
        List<Map<String,String>> rows = new ArrayList<>();
        if (result != null) {
            for (ImportService.ImportRowResult row : result.details) {
                Map<String,String> values = new LinkedHashMap<>();
                values.put("rows", row.sourceRows);
                values.put("reference", row.reference);
                boolean failed = "FAILED".equalsIgnoreCase(row.status);
                boolean skipped = "SKIPPED".equalsIgnoreCase(row.status);
                values.put("mandatory", failed ? "Review" : (skipped ? "– Protected" : "✓ Passed"));
                values.put("format", failed ? "Review" : (skipped ? "– Protected" : "✓ Passed"));
                values.put("master", failed ? "Review" : (skipped ? "– Protected" : "✓ Passed"));
                values.put("data", failed ? "Review" : (skipped ? "– Skipped" : (row.action == null || row.action.isBlank() ? "✓ Passed" : row.action)));
                boolean noteworthy = row.action != null && !row.action.isBlank() && !row.action.equalsIgnoreCase("VALIDATED") && !row.action.equalsIgnoreCase("CREATED");
                values.put("message", failed ? (row.message == null ? "Validation failed" : row.message)
                    : skipped ? (row.message == null ? "Record is protected and will be skipped" : row.message)
                    : noteworthy && row.message != null && !row.message.isBlank() ? row.message : "✓ All validations passed");
                values.put("_status", row.status);
                rows.add(values);
            }
        }
        tblValidation.setRowFactory(tv -> new TableRow<>() {
            @Override protected void updateItem(Map<String,String> item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("import-validation-pass-row","import-validation-fail-row","import-validation-skip-row");
                if (!empty && item != null) {
                    String st = item.get("_status");
                    if ("FAILED".equalsIgnoreCase(st)) getStyleClass().add("import-validation-fail-row");
                    else if ("SKIPPED".equalsIgnoreCase(st)) getStyleClass().add("import-validation-skip-row");
                    else getStyleClass().add("import-validation-pass-row");
                }
            }
        });

        allValidationRows.clear();
        allValidationRows.addAll(rows);
        currentValidationPage = 1;
        applyFilterAndPagination();

        int failed = result == null ? 0 : result.failedCount();
        int skipped = result == null ? 0 : result.skipped;
        int total = result == null ? 0 : result.details.size();
        int passed = Math.max(0, total - failed - skipped);

        if (lblKpiChecked != null) lblKpiChecked.setText(String.format("%,d Checked", total));
        if (lblKpiPassed != null) lblKpiPassed.setText(String.format("%,d Passed", passed));
        if (lblKpiFailed != null) lblKpiFailed.setText(String.format("%,d Failed", failed));
        if (lblKpiSkipped != null) lblKpiSkipped.setText(String.format("%,d Skipped", skipped));
        if (lblPreviewCount != null) lblPreviewCount.setText((passed + failed + skipped) + " checked • " + passed + " passed • " + failed + " failed");
        lblPreviewStatus.getStyleClass().removeAll("import-success-text","import-warning-text");
        if (failed == 0) {
            lblPreviewStatus.setText(skipped > 0 ? "✓ Validations passed (" + skipped + " existing protected records will be skipped)" : "✓ All validations passed");
            lblPreviewStatus.getStyleClass().add("import-success-text");
        } else {
            lblPreviewStatus.setText("✕ Validation errors found (" + failed + " failed)");
            lblPreviewStatus.getStyleClass().add("import-warning-text");
        }
    }

    @FXML private void onPageFirst() {
        if (isValidationTabActive()) currentValidationPage = 1;
        else currentPreviewPage = 1;
        applyFilterAndPagination();
    }

    @FXML private void onPagePrev() {
        if (isValidationTabActive()) currentValidationPage = Math.max(1, currentValidationPage - 1);
        else currentPreviewPage = Math.max(1, currentPreviewPage - 1);
        applyFilterAndPagination();
    }

    @FXML private void onPageNext() {
        if (isValidationTabActive()) currentValidationPage++;
        else currentPreviewPage++;
        applyFilterAndPagination();
    }

    @FXML private void onPageLast() {
        if (isValidationTabActive()) currentValidationPage = Integer.MAX_VALUE;
        else currentPreviewPage = Integer.MAX_VALUE;
        applyFilterAndPagination();
    }

    @FXML private void onRevalidate() {
        runPreflightValidation();
    }

    private boolean isValidationTabActive() {
        return reviewTabs != null && reviewTabs.getSelectionModel().getSelectedItem() == validationResultsTab;
    }

    private int parsePageSize(String text) {
        if (text == null) return 50;
        if (text.startsWith("All")) return 100000;
        try {
            return Integer.parseInt(text.replaceAll("[^0-9]", ""));
        } catch (Exception ex) {
            return 50;
        }
    }

    private void applyFilterAndPagination() {
        boolean valTab = isValidationTabActive();
        List<Map<String, String>> source = valTab ? allValidationRows : allPreviewRows;
        String query = txtSearchRecords != null && txtSearchRecords.getText() != null
                ? txtSearchRecords.getText().trim().toLowerCase(Locale.ROOT) : "";
        String statusFilter = cmbStatusFilter != null && cmbStatusFilter.getValue() != null
                ? cmbStatusFilter.getValue() : "All Records";

        List<Map<String, String>> filtered = source.stream().filter(row -> {
            if (valTab && !"All Records".equals(statusFilter)) {
                String st = row.getOrDefault("_status", "");
                if ("Failed Only".equals(statusFilter) && !"FAILED".equalsIgnoreCase(st)) return false;
                if ("Passed Only".equals(statusFilter) && !"PASSED".equalsIgnoreCase(st)) return false;
                if ("Skipped Only".equals(statusFilter) && !"SKIPPED".equalsIgnoreCase(st)) return false;
            }
            if (!query.isBlank()) {
                boolean matches = row.values().stream().anyMatch(val -> val != null && val.toLowerCase(Locale.ROOT).contains(query));
                if (!matches) return false;
            }
            return true;
        }).toList();

        int total = filtered.size();
        int activePage = valTab ? currentValidationPage : currentPreviewPage;
        int totalPages = Math.max(1, (int) Math.ceil((double) total / pageSize));
        if (activePage > totalPages) activePage = totalPages;
        if (activePage < 1) activePage = 1;
        if (valTab) currentValidationPage = activePage;
        else currentPreviewPage = activePage;

        int from = (activePage - 1) * pageSize;
        int to = Math.min(from + pageSize, total);
        List<Map<String, String>> pageSlice = total == 0 ? List.of() : filtered.subList(from, to);

        if (valTab) {
            if (tblValidation != null) tblValidation.getItems().setAll(pageSlice);
        } else {
            if (tblPreview != null) tblPreview.getItems().setAll(pageSlice);
        }

        if (lblPaginationInfo != null) {
            lblPaginationInfo.setText(String.format("Page %d of %d (%,d of %,d records)", activePage, totalPages, total, source.size()));
        }
        if (btnPageFirst != null) btnPageFirst.setDisable(activePage <= 1);
        if (btnPagePrev != null) btnPagePrev.setDisable(activePage <= 1);
        if (btnPageNext != null) btnPageNext.setDisable(activePage >= totalPages);
        if (btnPageLast != null) btnPageLast.setDisable(activePage >= totalPages);
    }

    private void addValidationColumn(String title, String key) {
        TableColumn<Map<String,String>,String> c = new TableColumn<>(title);
        c.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().getOrDefault(key, "")));
        if (Set.of("mandatory", "format", "master", "data").contains(key)) {
            c.setCellFactory(column -> SemanticTableCells.status("validation"));
        }
        if ("rows".equals(key)) { c.setMinWidth(95); c.setPrefWidth(110); }
        else if ("reference".equals(key)) { c.setMinWidth(155); c.setPrefWidth(195); }
        else if (Set.of("mandatory", "format", "master", "data").contains(key)) {
            c.setMinWidth("data".equals(key) ? 145 : 105);
            c.setPrefWidth("data".equals(key) ? 175 : 120);
            c.setCellFactory(column -> SemanticTableCells.status("validation"));
        } else if ("message".equals(key)) {
            c.setMinWidth(380);
            c.setPrefWidth(540);
            c.setCellFactory(column -> new TableCell<>() {
                private final Label lbl = new Label();
                {
                    lbl.setWrapText(true);
                    lbl.setMaxWidth(Double.MAX_VALUE);
                    lbl.prefWidthProperty().bind(widthProperty().subtract(18));
                }
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null || item.isBlank()) {
                        setGraphic(null);
                        setText(null);
                        setTooltip(null);
                    } else {
                        lbl.setText(item);
                        setGraphic(lbl);
                        setText(null);
                        setTooltip(new Tooltip(item));
                    }
                }
            });
        }
        tblValidation.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        tblValidation.getColumns().add(c);
    }

    /* =========================================================
       BACKGROUND IMPORT
       ========================================================= */

    @FXML
    private void onRunImport() {
        runImport();
    }

    private void runImport() {
        if (!PermissionService.allowedSubSection("IMPORT", "EXECUTE")) {
            showWarning("Permission Denied", "You do not have permission to execute and apply data imports.");
            return;
        }

        if (selectedFile == null) {

            showWarning(
                "No file selected",
                "Choose an Excel workbook first."
            );

            return;
        }

        if (!requiredMappingsComplete()) {

            showWarning(
                "Required mappings are missing",
                "Map all required fields before "
                    + "running the import."
            );

            return;
        }

        if (!preflightPassed) {
            showWarning("Validation required", "Run Review & Validate first. Import stays blocked until every row passes.");
            return;
        }

        Map<String, String> mapping =
            collectCurrentMapping();

        boolean dryRun =
            chkDryRun.isSelected();
        ImportService.ImportMode importMode = selectedImportMode();

        String module =
            cmbImportModule.getValue();

        setImportRunning(true);

        Task<ImportService.ImportResult> task =
            new Task<>() {

                @Override
                protected ImportService.ImportResult call()
                    throws Exception {

                    return executeImport(
                        module,
                        mapping,
                        dryRun,
                        importMode
                    );
                }
            };

        task.setOnSucceeded(event -> {

            setImportRunning(false);

            ImportService.ImportResult result =
                task.getValue();

            showResult(result);

            if (!dryRun && result.failedCount() == 0) {
                importCompleted = true;
                completedModule = module;
                showCompletedState(result);
            }

            if (
                !dryRun
                    && result.imported
                    + result.updated
                    > 0
            ) {

                org.example.service.NotificationService
                    .createNotification(
                        "Data import completed",
                        module
                            + ": "
                            + result.imported
                            + " created, "
                            + result.updated
                            + " updated.",
                        "INFO",
                        targetFor(module),
                        selectedFile.getName()
                    );
            }
        });

        task.setOnFailed(event -> {

            setImportRunning(false);

            Throwable exception =
                task.getException();

            AppDialogService.error(btnRunImport, "Import Error", "Import failed", safeMessage(exception));
        });

        Thread thread =
            new Thread(
                task,
                "dse-data-import"
            );

        thread.setDaemon(true);
        thread.start();
    }

    private ImportService.ImportResult executeImport(
        String module,
        Map<String, String> mapping,
        boolean dryRun,
        ImportService.ImportMode importMode
    ) throws Exception {

        if (!dryRun) {
            if (importMode == ImportService.ImportMode.UPDATE_NON_BLANK) {
                org.example.service.PermissionService.require("IMPORT.EDIT", "update existing records through Data Import");
            } else if (importMode == ImportService.ImportMode.UPSERT) {
                org.example.service.PermissionService.require("IMPORT.CREATE", "create records through Data Import");
                org.example.service.PermissionService.require("IMPORT.EDIT", "update existing records through Data Import");
            } else {
                org.example.service.PermissionService.require("IMPORT.CREATE", "create records through Data Import");
            }
        }

        return executeWithPasswordRetry(selectedFile, password -> switch (module) {

            case "Customers/CRM" ->
                importService.importCustomers(
                    selectedFile.toPath(),
                    mapping,
                    dryRun,
                    importMode,
                    this::updateImportProgress,
                    password
                );

            case "Suppliers/HRM" ->
                importService.importSuppliers(
                    selectedFile.toPath(),
                    mapping,
                    dryRun,
                    importMode,
                    this::updateImportProgress,
                    password
                );

            case "Sales" ->
                importService.importSales(
                    selectedFile.toPath(),
                    mapping,
                    dryRun,
                    importMode,
                    this::updateImportProgress,
                    password
                );

            case "Purchases" ->
                importService.importPurchases(
                    selectedFile.toPath(),
                    mapping,
                    dryRun,
                    importMode,
                    this::updateImportProgress,
                    password
                );

            case "Master Categories and Values" ->
                importService.importMasterValues(
                    selectedFile.toPath(),
                    mapping,
                    dryRun,
                    importMode,
                    this::updateImportProgress,
                    password
                );

            case "Purchase Recon" -> importPurchaseRecon(dryRun, mapping, password);

            case "Bank Statement" -> importBankStatement(dryRun, password);

            default ->
                importService.importItems(
                    selectedFile.toPath(),
                    mapping,
                    dryRun,
                    importMode,
                    this::updateImportProgress,
                    password
                );
        });
    }

    private ImportService.ImportResult importPurchaseRecon(boolean dryRun, Map<String,String> mapping, String password) throws Exception {
        return purchaseReconImportCoordinator.execute(
            selectedFile.toPath(), mapping, txtImportNote == null ? "" : txtImportNote.getText(), dryRun, password);
    }

    private ImportService.ImportResult importBankStatement(boolean dryRun, String password) throws Exception {
        return bankStatementImportCoordinator.execute(selectedFile.toPath(), dryRun, this::updateImportProgress, password);
    }

    private Map<String, String> collectCurrentMapping() {

        Map<String, String> mapping =
            new LinkedHashMap<>();

        for (String field : getDomainFieldsForModule()) {

            ComboBox<String> combo =
                mappingControls.get(field);

            if (
                combo != null
                    && combo.getValue() != null
                    && !combo
                    .getValue()
                    .isBlank()
            ) {

                mapping.put(
                    field,
                    combo.getValue()
                );
            }
        }

        return mapping;
    }

    private void setImportRunning(boolean running) {

        importRunning = running;
        progressContainer.setManaged(running);
        progressContainer.setVisible(running);

        btnRunImport.setDisable(!isImportReady());

        btnChooseFile.setDisable(running);
        cmbImportModule.setDisable(running);
        cmbImportMode.setDisable(running || isFixedImportPolicy(cmbImportModule.getValue()));
        btnAutoMap.setDisable(running);
        btnResetMapping.setDisable(running);
        chkDryRun.setDisable(running);

        if (importShieldOverlay != null) {
            importShieldOverlay.setVisible(running);
            importShieldOverlay.setManaged(running);
            if (running) {
                importShieldOverlay.toFront();
                if (shieldProgressBar != null) shieldProgressBar.setProgress(0);
                if (lblShieldPercent != null) lblShieldPercent.setText("0%");
                if (lblShieldTitle != null) {
                    lblShieldTitle.setText(chkDryRun.isSelected() ? "Validating Workbook Data" : "Importing Data into Financial Ledger");
                }
                if (lblShieldDetail != null) lblShieldDetail.setText("Initializing batch transaction…");
                if (lblShieldCounter != null) lblShieldCounter.setText("Preparing records…");
            }
        }

        if (running) {

            progressBar.setProgress(0);
            lblProgressPercent.setText("0%");

            lblProgressStatus.setText(
                chkDryRun.isSelected()
                    ? "Validating workbook..."
                    : "Importing data..."
            );
        }
    }

    private void updateProgress(
        int processed,
        int total
    ) {
        updateImportProgress("Importing Data", "Processed " + processed + " of " + total + " rows", processed, total);
    }

    private void updateImportProgress(String phase, String detail, int current, int total) {
        double progress = total <= 0 ? 0 : Math.min(1.0, (double) current / total);
        int percentage = (int) Math.round(progress * 100);

        Platform.runLater(() -> {
            progressBar.setProgress(progress);
            lblProgressPercent.setText(percentage + "%");
            lblProgressStatus.setText(detail != null && !detail.isBlank() ? detail : ("Processed " + current + " of " + total));

            if (shieldProgressBar != null) {
                shieldProgressBar.setProgress(progress);
            }
            if (lblShieldPercent != null) {
                lblShieldPercent.setText(percentage + "%");
            }
            if (lblShieldTitle != null && phase != null && !phase.isBlank()) {
                lblShieldTitle.setText(phase);
            }
            if (lblShieldDetail != null && detail != null && !detail.isBlank()) {
                lblShieldDetail.setText(detail);
            }
            if (lblShieldCounter != null) {
                lblShieldCounter.setText(current + " of " + total + " records processed (" + percentage + "%)");
            }
        });
    }

    /* =========================================================
       RESULT AND NAVIGATION
       ========================================================= */

    private void showResult(ImportService.ImportResult result) {
        Path report = null;
        try {
            report = writeImportResultReport(result);
        } catch (Exception exception) {
            System.err.println("Could not write import result report: " + safeMessage(exception));
        }

        boolean dryRun = chkDryRun.isSelected();
        ImportResultPolicy.Presentation presentation = ImportResultPolicy.presentation(result, dryRun);
        int succeeded = presentation.succeeded();
        boolean warning = presentation.warning();
        Alert.AlertType type = switch (presentation.semantic()) {
            case INFORMATION -> Alert.AlertType.INFORMATION;
            case WARNING -> Alert.AlertType.WARNING;
            case ERROR -> Alert.AlertType.ERROR;
        };
        Alert alert = new OwnedAlert(type);
        alert.setTitle("Import Result");
        alert.setHeaderText(presentation.header());

        StringBuilder message = new StringBuilder()
            .append("Processed: ").append(result.processed).append("\n")
            .append("Passed: ").append(result.passedCount()).append("\n")
            .append("Imported (new): ").append(result.imported).append("\n")
            .append("Updated: ").append(result.updated).append("\n")
            .append("Skipped: ").append(result.skipped).append("\n")
            .append("Failed: ").append(result.failedCount());
        if (!dryRun && succeeded > 0 && (warning || result.failedCount() > 0)) {
            message.append("\n\nSuccessfully imported records remain saved. Review the result report for warnings or failed rows.");
        }

        if (report != null) {
            message.append("\n\nDetailed Excel result report generated.");
        }
        alert.setContentText(message.toString());

        ButtonType openReport = new ButtonType("Open Result Report", ButtonBar.ButtonData.LEFT);
        if (report != null) {
            alert.getButtonTypes().setAll(openReport, ButtonType.OK);
        } else {
            alert.getButtonTypes().setAll(ButtonType.OK);
        }

        Optional<ButtonType> selected = alert.showAndWait();
        if (report != null && selected.isPresent() && selected.get() == openReport) {
            openReport(report);
        }
    }


    private Path writeImportResultReport(ImportService.ImportResult result) throws Exception {
        return ImportResultReportService.write(result, new ImportResultReportService.Context(
            cmbImportModule.getValue(), selectedFile == null ? "" : selectedFile.getName(), chkDryRun.isSelected()));
    }


    private void openReport(Path report) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(report.toFile());
            } else {
                new OwnedAlert(Alert.AlertType.INFORMATION,
                    "Result report saved to:\n" + report, ButtonType.OK).showAndWait();
            }
        } catch (Exception exception) {
            new OwnedAlert(Alert.AlertType.INFORMATION,
                "Result report saved to:\n" + report + "\n\nCould not open it automatically.",
                ButtonType.OK).showAndWait();
        }
    }

    private boolean allowNavigationAway(String destination) {
        if (destination != null && destination.endsWith("/Import.fxml")) return true;
        if (importRunning) {
            AppDialogService.warning(btnRunImport, "Import in progress", "Please wait for the import to finish",
                "Navigation is temporarily locked so the import cannot be left in an uncertain state.");
            return false;
        }
        boolean hasProgress = currentWizardStep > 1 && selectedFile != null && !importCompleted;
        if (!hasProgress) { UnsavedChangesManager.clear(btnRunImport); return true; }
        boolean leave = AppDialogService.confirm(btnRunImport, "Leave Data Import?", "Discard the current import setup?",
            "You are in step " + currentWizardStep + " of 4. Leaving now will discard the selected file, mappings and validation progress.");
        if (leave) UnsavedChangesManager.clear(btnRunImport);
        return leave;
    }

    private void showCompletedState(ImportService.ImportResult result) {
        if (importCompletedPanel == null) return;
        importCompletedPanel.setManaged(true);
        importCompletedPanel.setVisible(true);
        if (lblImportCompletedSummary != null) {
            lblImportCompletedSummary.setText("Processed " + result.processed + " • " + result.imported + " created • "
                + result.updated + " updated • " + result.skipped + " skipped");
        }
        btnRunImport.setDisable(true);
        boolean warning = ImportResultPolicy.hasWarnings(result);
        lblReadyStatus.setText(warning ? "Import completed with warnings" : "Import completed successfully");
        lblReadyStatus.getStyleClass().removeAll("import-warning-text", "import-success-text");
        String stateClass = warning ? "import-warning-text" : "import-success-text";
        if (!lblReadyStatus.getStyleClass().contains(stateClass)) lblReadyStatus.getStyleClass().add(stateClass);
    }

    @FXML private void viewImportedRecords() {
        String module = completedModule == null ? cmbImportModule.getValue() : completedModule;
        ImportViewContext.request(module);
        String target = targetFor(module);
        UnsavedChangesManager.clear(btnRunImport);
        NavigationManager.navigateOrReport(target);
    }

    @FXML private void startAnotherImport() {
        importCompleted = false; completedModule = null; selectedFile = null; selectedFilePassword = null; selectedLayout = null; currentHeaders = List.of();
        preflightPassed = false; lastPreflightResult = null; mappingControls.clear(); mappingStatusLabels.clear(); requiredStatusLabels.clear();
        lblChosenFile.setText("No file selected");
        lblChosenFile.getStyleClass().setAll("selected-file", "badge", "badge-pill", "status-warning");
        tblPreview.getItems().clear(); tblPreview.getColumns().clear();
        if (importCompletedPanel != null) { importCompletedPanel.setVisible(false); importCompletedPanel.setManaged(false); }
        UnsavedChangesManager.installGuard(btnRunImport, this::allowNavigationAway);
        showWizardStep(1); updateMappingSummary();
    }

    @FXML private void closeImport() {
        UnsavedChangesManager.clear(btnRunImport);
        NavigationManager.navigateOrReport("/fxml/pages/DashboardHome.fxml");
    }

    private String targetFor(String module) {
        return ImportModuleRegistry.target(module);
    }


    /* =========================================================
       TEMPLATE DOWNLOADS
       ========================================================= */

    private void configureTemplateMenuButton(MenuButton button, String module) {
        if (button == null) return;
        button.setText("Template");
        button.setTooltip(new Tooltip("Download Excel / CSV template for " + module));
        button.setGraphic(IconFactory.compactIcon("excel", 15));

        MenuItem itemAllThree = new MenuItem("Download All 3 Formats (.xlsx + .xls + .csv)");
        itemAllThree.setGraphic(IconFactory.compactIcon("package", 15));
        itemAllThree.getStyleClass().add("erp-menu-semantic-orange");
        itemAllThree.setOnAction(e -> downloadTemplateFor(module, "ALL"));

        MenuItem itemXlsx = new MenuItem("Excel Workbook (.xlsx) — Multi-Color Headers");
        itemXlsx.setGraphic(IconFactory.compactIcon("excel", 15));
        itemXlsx.getStyleClass().add("erp-menu-semantic-green");
        itemXlsx.setOnAction(e -> downloadTemplateFor(module, "xlsx"));

        MenuItem itemXls = new MenuItem("Excel 97-2003 Workbook (.xls) — Multi-Color Headers");
        itemXls.setGraphic(IconFactory.compactIcon("inventory", 15));
        itemXls.getStyleClass().add("erp-menu-semantic-teal");
        itemXls.setOnAction(e -> downloadTemplateFor(module, "xls"));

        MenuItem itemCsv = new MenuItem("CSV (Comma Delimited) (.csv) — Mandatory (*) Headers");
        itemCsv.setGraphic(IconFactory.compactIcon("document", 15));
        itemCsv.getStyleClass().add("erp-menu-semantic-blue");
        itemCsv.setOnAction(e -> downloadTemplateFor(module, "csv"));

        button.getItems().setAll(itemAllThree, new SeparatorMenuItem(), itemXlsx, itemXls, itemCsv);
    }

    @FXML
    private void downloadTemplate() {
        downloadTemplateFor(cmbImportModule.getValue() == null ? "Item Master" : cmbImportModule.getValue(), "ALL");
    }

    private void downloadTemplateFor(String module, String formatMode) {
        org.example.service.PermissionService.require("IMPORT.EXPORT", "download an import template");

        cmbImportModule.setValue(module);
        String safeName = module.replaceAll("[^A-Za-z0-9]+", "_") + "_Template";
        String ext = "ALL".equalsIgnoreCase(formatMode) ? "xlsx" : formatMode.toLowerCase(java.util.Locale.ROOT);
        File target = ExportFeedbackManager.resolveWorkspaceExportFile("Templates", safeName, ext);
        if (target == null) return;
        javafx.scene.Node ownerNode = stepSelect != null && stepSelect.getScene() != null ? stepSelect : cmbImportModule;
        if (!ExportFeedbackManager.checkFileWriteable(ownerNode, target)) return;

        try {
            String ver = org.example.update.BuildInfo.version();
            if ("ALL".equalsIgnoreCase(formatMode)) {
                var written = importTemplateService.writeAllThreeFormats(target.toPath(), module, ver);
                ExportFeedbackManager.notifyExportSuccess(ownerNode, written.getFirst().toFile(), module + " Templates Generated (.xlsx, .xls, .csv)", 3);
            } else {
                importTemplateService.write(target.toPath(), module, ver);
                ExportFeedbackManager.notifyExportSuccess(ownerNode, target, module + " Template Downloaded (" + ext.toUpperCase(java.util.Locale.ROOT) + ")");
            }
        } catch (Exception exception) {
            AppDialogService.error(ownerNode, "Template Error", "Template creation failed", safeMessage(exception));
        }
    }

    private void downloadTemplateFor(
        String module
    ) {
        downloadTemplateFor(module, "ALL");
    }

    @FXML
    private void downloadItemTemplate() {
        downloadTemplateFor("Item Master", "ALL");
    }

    @FXML
    private void downloadCustomerTemplate() {
        downloadTemplateFor("Customers/CRM", "ALL");
    }

    @FXML
    private void downloadSupplierTemplate() {
        downloadTemplateFor("Suppliers/HRM", "ALL");
    }

    @FXML
    private void downloadSalesTemplate() {
        downloadTemplateFor("Sales", "ALL");
    }

    @FXML
    private void downloadPurchaseTemplate() {
        downloadTemplateFor("Purchases", "ALL");
    }

    @FXML
    private void downloadPurchaseReconTemplate() {
        downloadTemplateFor("Purchase Recon", "ALL");
    }

    @FXML
    private void downloadBankStatementTemplate() {
        downloadTemplateFor("Bank Statement", "ALL");
    }

    @FXML
    private void downloadMasterTemplate() {
        downloadTemplateFor(
            "Master Categories and Values",
            "ALL"
        );
    }




    /* =========================================================
       IMPORT GUIDE
       ========================================================= */

    @FXML
    private void showImportGuide() {
        org.example.util.ScreenGuidanceManager.showGuidance(btnImportGuide != null ? btnImportGuide : stepSelect, "DATA_IMPORT");
    }

    /* =========================================================
       GENERAL HELPERS
       ========================================================= */

    private void showWarning(
        String title,
        String message
    ) {

        Alert alert =
            new OwnedAlert(
                Alert.AlertType.WARNING,
                message,
                ButtonType.OK
            );

        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    private String safeMessage(Throwable throwable) {

        if (throwable == null) {
            return "An unknown error occurred.";
        }

        if (
            throwable.getMessage() == null
                || throwable
                .getMessage()
                .isBlank()
        ) {
            return throwable
                .getClass()
                .getSimpleName();
        }

        return throwable.getMessage();
    }

    @Override
    public void onScreenHidden() {
        ImportScreenContext.clear();
        ImportViewContext.clear();
    }
}
