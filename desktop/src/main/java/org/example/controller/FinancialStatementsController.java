package org.example.controller;

import org.example.util.AppDialogService;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.example.api.ApiRuntime;
import org.example.api.ApiSession;
import org.example.api.accounting.GeneralLedgerApiClient;
import org.example.config.ConfigManager;
import org.example.navigation.ScreenLifecycle;
import org.example.service.BrandedRegisterPdfService;
import org.example.service.PermissionService;
import org.example.util.*;

import java.io.File;
import java.io.FileOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class FinancialStatementsController implements ScreenLifecycle {

    @FXML private StackPane pageIcon;
    @FXML private StackPane kpiRevenueIcon, kpiCogsIcon, kpiGrossProfitIcon, kpiNetProfitIcon;
    @FXML private Label kpiRevenue, kpiCogs, kpiGrossProfit, kpiNetProfit, lblGrossMargin, lblNetMargin;

    @FXML private ComboBox<String> cmbEngineMode;
    @FXML private CheckBox chkComparePrior;
    @FXML private DatePicker dpFromDate, dpToDate;
    @FXML private Button btnApplyDate, btnExportPdf, btnExportExcel;

    @FXML private Label lblCurrentRatio, lblQuickRatio, lblDso, lblDpo, lblWorkingCapital, lblPriorSummary;
    @FXML private Button btnGlHealthStatus;

    @FXML private TabPane tabStatements;
    @FXML private Tab tabPnl, tabBalanceSheet, tabCashFlow, tabRatios;

    @FXML private TextField txtSearchPnl, txtSearchBs;
    @FXML private Button btnDrillDownPnl, btnDrillDownBs, btnExpandAllPnl, btnCollapseAllPnl;

    @FXML private TreeTableView<StatementItemRow> treeTblPnl;
    @FXML private TreeTableColumn<StatementItemRow, String> colPnlAccount, colPnlCode, colPnlType, colPnlAmount, colPnlPercentage;

    @FXML private Label lblTotalAssets, lblTotalLiabEquity, lblBsEquilibrium;
    @FXML private TreeTableView<StatementItemRow> treeTblBs;
    @FXML private TreeTableColumn<StatementItemRow, String> colBsClassification, colBsCode, colBsGroup, colBsAmount;

    @FXML private Label lblOperatingCash, lblInvestingCash, lblFinancingCash, lblNetCashFlow;
    @FXML private TableView<CashFlowRow> tblCashFlow;
    @FXML private TableColumn<CashFlowRow, String> colCfCategory, colCfDescription, colCfAmount;

    @FXML private TableView<RatioRow> tblRatios;
    @FXML private TableColumn<RatioRow, String> colRatioCategory, colRatioMetric, colRatioValue, colRatioBenchmark, colRatioStatus;

    private final ObservableList<RatioRow> ratioRows = FXCollections.observableArrayList();
    private final ObservableList<CashFlowRow> cashFlowRows = FXCollections.observableArrayList();
    private final NumberFormat currency = NumberFormat.getCurrencyInstance(Locale.of("en", "IN"));
    private TreeItem<StatementItemRow> masterPnlRoot;
    private TreeItem<StatementItemRow> masterBsRoot;

    public void initialize() {
        if (pageIcon != null) pageIcon.getChildren().setAll(IconFactory.icon("report", 22));
        if (kpiRevenueIcon != null) kpiRevenueIcon.getChildren().setAll(IconFactory.compactIcon("wallet", 16));
        if (kpiCogsIcon != null) kpiCogsIcon.getChildren().setAll(IconFactory.compactIcon("inventory", 16));
        if (kpiGrossProfitIcon != null) kpiGrossProfitIcon.getChildren().setAll(IconFactory.compactIcon("chart", 16));
        if (kpiNetProfitIcon != null) kpiNetProfitIcon.getChildren().setAll(IconFactory.compactIcon("dashboard", 16));

        if (cmbEngineMode != null) {
            cmbEngineMode.setItems(FXCollections.observableArrayList("Live Operational (Real-time)", "Canonical General Ledger"));
            cmbEngineMode.setValue("Live Operational (Real-time)");
            cmbEngineMode.valueProperty().addListener((obs, oldVal, newVal) -> refreshStatements());
        }

        LocalDate now = LocalDate.now();
        int fyStartYear = now.getMonthValue() >= 4 ? now.getYear() : now.getYear() - 1;
        dpFromDate.setValue(LocalDate.of(fyStartYear, 4, 1));
        dpToDate.setValue(now);
        DatePickerFormatter.attachAll(dpFromDate, dpToDate);

        configurePnlColumns();
        configureBsColumns();
        configureCashFlowColumns();
        configureRatioColumns();
        DynamicTableLayoutManager.install(treeTblPnl);
        DynamicTableLayoutManager.install(treeTblBs);

        RealtimeSearchSupport.installLocal(txtSearchPnl, () -> filterTree(treeTblPnl, txtSearchPnl.getText()));
        RealtimeSearchSupport.installLocal(txtSearchBs, () -> filterTree(treeTblBs, txtSearchBs.getText()));

        if (btnDrillDownPnl != null) btnDrillDownPnl.setGraphic(IconFactory.compactIcon("view", 14));
        if (btnDrillDownBs != null) btnDrillDownBs.setGraphic(IconFactory.compactIcon("view", 14));
        if (btnExpandAllPnl != null) btnExpandAllPnl.setGraphic(IconFactory.compactIcon("more", 14));
        if (btnCollapseAllPnl != null) btnCollapseAllPnl.setGraphic(IconFactory.compactIcon("hide", 14));
        if (btnGlHealthStatus != null) {
            btnGlHealthStatus.setMinWidth(Region.USE_PREF_SIZE);
            btnGlHealthStatus.setTooltip(new Tooltip("Click to open General Ledger & inspect Health Check"));
        }

        boolean canExport = PermissionService.allowed("FINANCIAL_STATEMENTS.EXPORT");
        if (btnExportPdf != null) { btnExportPdf.setDisable(!canExport); btnExportPdf.setVisible(canExport); btnExportPdf.setManaged(canExport); }
        if (btnExportExcel != null) { btnExportExcel.setDisable(!canExport); btnExportExcel.setVisible(canExport); btnExportExcel.setManaged(canExport); }

        ContextMenu pnlContextMenu = new ContextMenu();
        MenuItem miPnlDrill = new MenuItem("Inspect / Drill-Down Line Item", IconFactory.compactIcon("view", 14));
        miPnlDrill.setOnAction(e -> drillDownSelectedPnl());
        MenuItem miPnlLedger = new MenuItem("View General Ledger", IconFactory.compactIcon("history", 14));
        miPnlLedger.setOnAction(e -> {
            TreeItem<StatementItemRow> selected = treeTblPnl.getSelectionModel().getSelectedItem();
            if (selected != null && selected.getValue() != null && selected.getValue().accountCode != null) {
                drillDownToLedger(selected.getValue().accountCode);
            }
        });
        pnlContextMenu.getItems().addAll(miPnlDrill, miPnlLedger);
        IconFactory.decorateActionMenu(pnlContextMenu);
        treeTblPnl.setContextMenu(pnlContextMenu);

        ContextMenu bsContextMenu = new ContextMenu();
        MenuItem miBsDrill = new MenuItem("Inspect / Drill-Down Line Item", IconFactory.compactIcon("view", 14));
        miBsDrill.setOnAction(e -> drillDownSelectedBs());
        MenuItem miBsLedger = new MenuItem("View General Ledger", IconFactory.compactIcon("history", 14));
        miBsLedger.setOnAction(e -> {
            TreeItem<StatementItemRow> selected = treeTblBs.getSelectionModel().getSelectedItem();
            if (selected != null && selected.getValue() != null && selected.getValue().accountCode != null) {
                drillDownToLedger(selected.getValue().accountCode);
            }
        });
        bsContextMenu.getItems().addAll(miBsDrill, miBsLedger);
        IconFactory.decorateActionMenu(bsContextMenu);
        treeTblBs.setContextMenu(bsContextMenu);

        refreshStatements();
    }

    @Override
    public void onScreenShown(boolean reusedFromCache) {
        refreshStatements();
    }

    private static String apiUrl(String path) {
        String base = ConfigManager.getDataApiBaseUrl();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + path;
    }

    private static StatementItemRow safeRow(TreeTableColumn.CellDataFeatures<StatementItemRow, String> p) {
        if (p == null || p.getValue() == null) return null;
        return p.getValue().getValue();
    }

    private void configurePnlColumns() {
        colPnlAccount.setCellValueFactory(p -> {
            StatementItemRow r = safeRow(p);
            return new SimpleStringProperty(r != null && r.name != null ? r.name : "");
        });
        colPnlCode.setCellValueFactory(p -> {
            StatementItemRow r = safeRow(p);
            return new SimpleStringProperty(r != null && r.accountCode != null ? r.accountCode : "");
        });
        colPnlType.setCellValueFactory(p -> {
            StatementItemRow r = safeRow(p);
            return new SimpleStringProperty(r != null && r.groupType != null ? r.groupType : "");
        });
        colPnlAmount.setCellValueFactory(p -> {
            StatementItemRow r = safeRow(p);
            return new SimpleStringProperty(r != null && r.amount != null ? currency.format(r.amount) : "");
        });
        colPnlPercentage.setCellValueFactory(p -> {
            StatementItemRow r = safeRow(p);
            return new SimpleStringProperty(r != null && r.percentage != null && !r.percentage.isBlank() ? r.percentage + "%" : "");
        });
    }

    private void configureBsColumns() {
        colBsClassification.setCellValueFactory(p -> {
            StatementItemRow r = safeRow(p);
            return new SimpleStringProperty(r != null && r.name != null ? r.name : "");
        });
        colBsCode.setCellValueFactory(p -> {
            StatementItemRow r = safeRow(p);
            return new SimpleStringProperty(r != null && r.accountCode != null ? r.accountCode : "");
        });
        colBsGroup.setCellValueFactory(p -> {
            StatementItemRow r = safeRow(p);
            return new SimpleStringProperty(r != null && r.groupType != null ? r.groupType : "");
        });
        colBsAmount.setCellValueFactory(p -> {
            StatementItemRow r = safeRow(p);
            return new SimpleStringProperty(r != null && r.amount != null ? currency.format(r.amount) : "");
        });
    }

    private void configureRatioColumns() {
        if (tblRatios == null) return;
        colRatioCategory.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().category()));
        colRatioMetric.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().metric()));
        colRatioValue.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().value()));
        colRatioBenchmark.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().benchmark()));
        colRatioStatus.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().status()));

        colRatioStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
                getStyleClass().removeAll("status-pill-green", "status-pill-blue", "status-pill-orange", "status-pill-red");
                if (!empty && item != null) {
                    if (item.contains("Optimal") || item.contains("Strong") || item.contains("Adequate")) {
                        getStyleClass().add("status-pill-green");
                    } else if (item.contains("Watch") || item.contains("Review")) {
                        getStyleClass().add("status-pill-orange");
                    } else {
                        getStyleClass().add("status-pill-blue");
                    }
                }
            }
        });

        tblRatios.setItems(ratioRows);
        DynamicTableLayoutManager.install(tblRatios);
    }

    private void configureCashFlowColumns() {
        if (tblCashFlow == null) return;
        colCfCategory.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().category()));
        colCfDescription.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().description()));
        colCfAmount.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().amountText()));
        colCfAmount.setCellFactory(c -> SemanticTableCells.moneyString("blue"));
        tblCashFlow.setItems(cashFlowRows);
        DynamicTableLayoutManager.install(tblCashFlow);
    }

    @FXML
    public void refreshStatements() {
        LocalDate from = dpFromDate.getValue();
        LocalDate to = dpToDate.getValue();
        if (from == null) from = LocalDate.now().minusMonths(1);
        if (to == null) to = LocalDate.now();

        LocalDate finalFrom = from;
        LocalDate finalTo = to;
        String engineMode = (cmbEngineMode != null && cmbEngineMode.getValue() != null && cmbEngineMode.getValue().contains("Canonical"))
                ? "CANONICAL_GL" : "OPERATIONAL";

        UiTaskExecutor.submitLatest(
            "financial-statements-fetch",
            () -> {
                // Try three-tier endpoint first
                String threeTierUrl = apiUrl("/api/financial/three-tier?fromDate=" + finalFrom + "&toDate=" + finalTo + "&engine=" + engineMode);
                HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(threeTierUrl))
                    .timeout(Duration.ofSeconds(20))
                    .header("Accept", "application/json")
                    .GET();
                ApiSession.authorize(req);
                HttpResponse<String> resp = ApiRuntime.HTTP.send(req.build(), HttpResponse.BodyHandlers.ofString());

                if (resp.statusCode() == 200) {
                    ThreeTierResponse threeTier = ApiRuntime.JSON.readValue(resp.body(), ThreeTierResponse.class);
                    return new StatementsData(
                            threeTier.profitAndLoss, threeTier.balanceSheet, threeTier.tradingAccount,
                            threeTier.ratios, threeTier.cashFlow, threeTier.comparison);
                }

                // Fallback to individual endpoints
                String pnlUrl = apiUrl("/api/financial/profit-and-loss?fromDate=" + finalFrom + "&toDate=" + finalTo);
                HttpRequest.Builder pnlReq = HttpRequest.newBuilder(URI.create(pnlUrl))
                    .timeout(Duration.ofSeconds(20))
                    .header("Accept", "application/json")
                    .GET();
                ApiSession.authorize(pnlReq);
                HttpResponse<String> pnlResp = ApiRuntime.HTTP.send(pnlReq.build(), HttpResponse.BodyHandlers.ofString());
                ProfitAndLossResponse pnlData = pnlResp.statusCode() == 200
                        ? ApiRuntime.JSON.readValue(pnlResp.body(), ProfitAndLossResponse.class) : null;

                String bsUrl = apiUrl("/api/financial/balance-sheet?asOfDate=" + finalTo);
                HttpRequest.Builder bsReq = HttpRequest.newBuilder(URI.create(bsUrl))
                    .timeout(Duration.ofSeconds(20))
                    .header("Accept", "application/json")
                    .GET();
                ApiSession.authorize(bsReq);
                HttpResponse<String> bsResp = ApiRuntime.HTTP.send(bsReq.build(), HttpResponse.BodyHandlers.ofString());
                BalanceSheetResponse bsData = bsResp.statusCode() == 200
                        ? ApiRuntime.JSON.readValue(bsResp.body(), BalanceSheetResponse.class) : null;

                return new StatementsData(pnlData, bsData, null, null, null, null);
            },
            data -> {
                if (data.trading != null && data.pnl != null) {
                    populateThreeTierPnl(data.trading, data.pnl);
                } else if (data.pnl != null) {
                    populatePnl(data.pnl);
                }
                if (data.bs != null) populateBs(data.bs);
                if (data.ratios != null) populateRatios(data.ratios);
                populateCashFlow(data.cashFlow);
                populateComparison(data.comparison);
                refreshGlHealthBadge();
            },
            err -> {
                refreshGlHealthBadge();
                AppDialogService.error(tabStatements, "Financials", "Failed to Load Financials", err.getMessage());
            }
        );
    }

    private void refreshGlHealthBadge() {
        if (btnGlHealthStatus == null) return;
        UiTaskExecutor.submitLatest(
            "financial-statements-gl-health",
            () -> new GeneralLedgerApiClient().reconciliationHealth(),
            health -> {
                if (health == null || btnGlHealthStatus == null) return;
                btnGlHealthStatus.getStyleClass().removeAll("pill-success", "pill-warning", "pill-danger", "pill-neutral");
                if (health.mismatchCount() > 0 || health.unpostedCount() > 0) {
                    btnGlHealthStatus.setText("GL Health Warning: " + health.mismatchCount() + " mismatch, " + health.unpostedCount() + " unposted");
                    btnGlHealthStatus.getStyleClass().add("pill-danger");
                } else if (health.draftJournalCount() > 0 || health.uncostedSaleLinesCount() > 0) {
                    int pending = health.draftJournalCount() + health.uncostedSaleLinesCount();
                    btnGlHealthStatus.setText("GL Health Review: " + pending + " pending item(s)");
                    btnGlHealthStatus.getStyleClass().add("pill-warning");
                } else {
                    btnGlHealthStatus.setText("GL Health: Balanced & Posted");
                    btnGlHealthStatus.getStyleClass().add("pill-success");
                }
            },
            ignored -> {}
        );
    }

    @FXML
    public void openGlHealthCheck() {
        DashboardController.navigateFromChildPage("General Ledger", "/fxml/pages/GeneralLedger.fxml");
    }

    private void populateThreeTierPnl(TradingAccountData trading, ProfitAndLossResponse pnl) {
        BigDecimal rev = trading.netSales != null && trading.netSales.compareTo(BigDecimal.ZERO) > 0 ? trading.netSales : BigDecimal.ONE;
        kpiRevenue.setText(currency.format(trading.netSales != null ? trading.netSales : BigDecimal.ZERO));
        kpiCogs.setText(currency.format(trading.cogs != null ? trading.cogs : BigDecimal.ZERO));
        kpiGrossProfit.setText(currency.format(trading.grossProfit != null ? trading.grossProfit : BigDecimal.ZERO));
        kpiNetProfit.setText(currency.format(pnl.netProfit != null ? pnl.netProfit : BigDecimal.ZERO));

        lblGrossMargin.setText("Margin: " + (trading.grossMarginPct != null ? trading.grossMarginPct : "0.0") + "%");
        BigDecimal netPct = (pnl.netProfit != null && trading.netSales != null && trading.netSales.compareTo(BigDecimal.ZERO) > 0)
                ? pnl.netProfit.multiply(new BigDecimal(100)).divide(rev, 1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        lblNetMargin.setText("Net Margin: " + netPct + "%");

        TreeItem<StatementItemRow> root = new TreeItem<>(new StatementItemRow("Root", null, null, null, null));
        root.setExpanded(true);

        // Tier 1: Trading Account
        TreeItem<StatementItemRow> tradingNode = new TreeItem<>(new StatementItemRow("1. TRADING ACCOUNT (GROSS TRADING MARGIN)", null, "Tier 1", trading.grossProfit, "100.0"));
        tradingNode.setExpanded(true);
        tradingNode.getChildren().add(new TreeItem<>(new StatementItemRow("Opening Stock", "1030-OP", "Stock", trading.openingStock, null)));
        tradingNode.getChildren().add(new TreeItem<>(new StatementItemRow("Gross Sales (Invoices)", "4000", "Revenue", trading.netSales, "100.0")));
        tradingNode.getChildren().add(new TreeItem<>(new StatementItemRow("Gross Purchases (Bills)", "5000", "Direct Cost", trading.netPurchases, null)));
        if (trading.directExpenses != null && trading.directExpenses.compareTo(BigDecimal.ZERO) > 0) {
            tradingNode.getChildren().add(new TreeItem<>(new StatementItemRow("Direct Inward Freight & Labor", "5010", "Direct Cost", trading.directExpenses, null)));
        }
        tradingNode.getChildren().add(new TreeItem<>(new StatementItemRow("Closing Inventory Stock", "1030-CL", "Stock Valuation", trading.closingStock, null)));
        tradingNode.getChildren().add(new TreeItem<>(new StatementItemRow("Cost of Goods Sold (COGS)", "5099", "COGS", trading.cogs, null)));
        tradingNode.getChildren().add(new TreeItem<>(new StatementItemRow("GROSS PROFIT C/F", "4099", "Trading Margin", trading.grossProfit, String.valueOf(trading.grossMarginPct))));
        root.getChildren().add(tradingNode);

        // Tier 2: Operating Overheads & Indirect Expenses
        TreeItem<StatementItemRow> opexNode = new TreeItem<>(new StatementItemRow("2. OPERATING OVERHEADS & INDIRECT EXPENSES", null, "Tier 2", pnl.operatingExpenses, null));
        opexNode.setExpanded(true);
        if (pnl.expenseAccounts != null && !pnl.expenseAccounts.isEmpty()) {
            for (FinancialAccountRow a : pnl.expenseAccounts) {
                BigDecimal pct = rev.compareTo(BigDecimal.ONE) > 0 && a.amount != null
                        ? a.amount.multiply(new BigDecimal(100)).divide(rev, 1, RoundingMode.HALF_UP) : BigDecimal.ZERO;
                opexNode.getChildren().add(new TreeItem<>(new StatementItemRow(a.accountName, a.accountCode, a.accountGroup, a.amount, pct.toString())));
            }
        } else {
            opexNode.getChildren().add(new TreeItem<>(new StatementItemRow("Administrative & General Overhead", "6010", "Operating Expense", BigDecimal.ZERO, "0.0")));
        }
        root.getChildren().add(opexNode);

        // Tier 3: Bottom-line Net Profit
        TreeItem<StatementItemRow> bottomNode = new TreeItem<>(new StatementItemRow("3. NET OPERATING PROFIT / (LOSS)", null, "Tier 3", pnl.netProfit, String.valueOf(netPct)));
        bottomNode.setExpanded(true);
        root.getChildren().add(bottomNode);

        masterPnlRoot = root;
        treeTblPnl.setRoot(root);
        treeTblPnl.setShowRoot(false);
        if (txtSearchPnl != null && txtSearchPnl.getText() != null && !txtSearchPnl.getText().isBlank()) {
            filterTree(treeTblPnl, txtSearchPnl.getText());
        }
        DynamicTableLayoutManager.requestLayout(treeTblPnl);
    }

    private void populatePnl(ProfitAndLossResponse pnl) {
        kpiRevenue.setText(currency.format(pnl.totalRevenue != null ? pnl.totalRevenue : BigDecimal.ZERO));
        kpiCogs.setText(currency.format(pnl.costOfGoodsSold != null ? pnl.costOfGoodsSold : BigDecimal.ZERO));
        kpiGrossProfit.setText(currency.format(pnl.grossProfit != null ? pnl.grossProfit : BigDecimal.ZERO));
        kpiNetProfit.setText(currency.format(pnl.netProfit != null ? pnl.netProfit : BigDecimal.ZERO));

        BigDecimal rev = pnl.totalRevenue != null && pnl.totalRevenue.compareTo(BigDecimal.ZERO) > 0 ? pnl.totalRevenue : BigDecimal.ONE;
        if (pnl.grossProfit != null && pnl.totalRevenue != null && pnl.totalRevenue.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal gm = pnl.grossProfit.multiply(new BigDecimal(100)).divide(rev, 1, RoundingMode.HALF_UP);
            lblGrossMargin.setText("Margin: " + gm + "%");
        } else {
            lblGrossMargin.setText("Margin: 0.0%");
        }

        if (pnl.netProfit != null && pnl.totalRevenue != null && pnl.totalRevenue.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal nm = pnl.netProfit.multiply(new BigDecimal(100)).divide(rev, 1, RoundingMode.HALF_UP);
            lblNetMargin.setText("Net Margin: " + nm + "%");
        } else {
            lblNetMargin.setText("Net Margin: 0.0%");
        }

        TreeItem<StatementItemRow> root = new TreeItem<>(new StatementItemRow("Root", null, null, null, null));
        root.setExpanded(true);

        // Revenue Section
        TreeItem<StatementItemRow> revNode = new TreeItem<>(new StatementItemRow("REVENUE / INCOME", null, "Category", pnl.totalRevenue, "100.0"));
        revNode.setExpanded(true);
        if (pnl.revenueAccounts != null) {
            for (FinancialAccountRow a : pnl.revenueAccounts) {
                BigDecimal pct = rev.compareTo(BigDecimal.ONE) > 0 && a.amount != null ? a.amount.multiply(new BigDecimal(100)).divide(rev, 1, RoundingMode.HALF_UP) : BigDecimal.ZERO;
                revNode.getChildren().add(new TreeItem<>(new StatementItemRow(a.accountName, a.accountCode, a.accountGroup, a.amount, pct.toString())));
            }
        }
        root.getChildren().add(revNode);

        // COGS Section
        TreeItem<StatementItemRow> cogsNode = new TreeItem<>(new StatementItemRow("COST OF GOODS SOLD / DIRECT COSTS", null, "Category", pnl.costOfGoodsSold, null));
        cogsNode.setExpanded(true);
        if (pnl.cogsAccounts != null) {
            for (FinancialAccountRow a : pnl.cogsAccounts) {
                cogsNode.getChildren().add(new TreeItem<>(new StatementItemRow(a.accountName, a.accountCode, a.accountGroup, a.amount, null)));
            }
        }
        root.getChildren().add(cogsNode);

        // Gross Profit Summary
        root.getChildren().add(new TreeItem<>(new StatementItemRow("GROSS PROFIT", null, "Summary", pnl.grossProfit, null)));

        // Operating Expenses Section
        TreeItem<StatementItemRow> opexNode = new TreeItem<>(new StatementItemRow("OPERATING / INDIRECT EXPENSES", null, "Category", pnl.operatingExpenses, null));
        opexNode.setExpanded(true);
        if (pnl.expenseAccounts != null) {
            for (FinancialAccountRow a : pnl.expenseAccounts) {
                opexNode.getChildren().add(new TreeItem<>(new StatementItemRow(a.accountName, a.accountCode, a.accountGroup, a.amount, null)));
            }
        }
        root.getChildren().add(opexNode);

        // Net Profit Summary
        root.getChildren().add(new TreeItem<>(new StatementItemRow("NET PROFIT / (LOSS)", null, "Summary", pnl.netProfit, null)));

        masterPnlRoot = root;
        treeTblPnl.setRoot(root);
        treeTblPnl.setShowRoot(false);
        if (txtSearchPnl != null && txtSearchPnl.getText() != null && !txtSearchPnl.getText().isBlank()) {
            filterTree(treeTblPnl, txtSearchPnl.getText());
        }
        DynamicTableLayoutManager.requestLayout(treeTblPnl);
    }

    private void populateBs(BalanceSheetResponse bs) {
        lblTotalAssets.setText(currency.format(bs.totalAssets != null ? bs.totalAssets : BigDecimal.ZERO));
        BigDecimal liabEquity = (bs.totalLiabilities != null ? bs.totalLiabilities : BigDecimal.ZERO)
            .add(bs.totalEquity != null ? bs.totalEquity : BigDecimal.ZERO);
        lblTotalLiabEquity.setText(currency.format(liabEquity));

        BigDecimal diff = (bs.totalAssets != null ? bs.totalAssets : BigDecimal.ZERO).subtract(liabEquity).abs();
        if (diff.compareTo(new BigDecimal("0.05")) <= 0) {
            lblBsEquilibrium.setText("BALANCED");
            lblBsEquilibrium.getStyleClass().setAll("status-pill", "status-pill-green");
        } else {
            lblBsEquilibrium.setText("OUT OF BALANCE: " + currency.format(diff));
            lblBsEquilibrium.getStyleClass().setAll("status-pill", "status-pill-red");
        }

        TreeItem<StatementItemRow> root = new TreeItem<>(new StatementItemRow("Root", null, null, null, null));
        root.setExpanded(true);

        // Assets
        TreeItem<StatementItemRow> assetsNode = new TreeItem<>(new StatementItemRow("TOTAL ASSETS", null, "Category", bs.totalAssets, null));
        assetsNode.setExpanded(true);
        if (bs.currentAssets != null && !bs.currentAssets.isEmpty()) {
            TreeItem<StatementItemRow> caNode = new TreeItem<>(new StatementItemRow("Current Assets", null, "Subgroup", null, null));
            caNode.setExpanded(true);
            for (FinancialAccountRow r : bs.currentAssets) {
                caNode.getChildren().add(new TreeItem<>(new StatementItemRow(r.accountName, r.accountCode, r.accountGroup, r.amount, null)));
            }
            assetsNode.getChildren().add(caNode);
        }
        if (bs.nonCurrentAssets != null && !bs.nonCurrentAssets.isEmpty()) {
            TreeItem<StatementItemRow> ncaNode = new TreeItem<>(new StatementItemRow("Non-Current / Fixed Assets", null, "Subgroup", null, null));
            ncaNode.setExpanded(true);
            for (FinancialAccountRow r : bs.nonCurrentAssets) {
                ncaNode.getChildren().add(new TreeItem<>(new StatementItemRow(r.accountName, r.accountCode, r.accountGroup, r.amount, null)));
            }
            assetsNode.getChildren().add(ncaNode);
        }
        root.getChildren().add(assetsNode);

        // Liabilities
        TreeItem<StatementItemRow> liabNode = new TreeItem<>(new StatementItemRow("TOTAL LIABILITIES", null, "Category", bs.totalLiabilities, null));
        liabNode.setExpanded(true);
        if (bs.currentLiabilities != null && !bs.currentLiabilities.isEmpty()) {
            TreeItem<StatementItemRow> clNode = new TreeItem<>(new StatementItemRow("Current Liabilities", null, "Subgroup", null, null));
            clNode.setExpanded(true);
            for (FinancialAccountRow r : bs.currentLiabilities) {
                clNode.getChildren().add(new TreeItem<>(new StatementItemRow(r.accountName, r.accountCode, r.accountGroup, r.amount, null)));
            }
            liabNode.getChildren().add(clNode);
        }
        if (bs.nonCurrentLiabilities != null && !bs.nonCurrentLiabilities.isEmpty()) {
            TreeItem<StatementItemRow> nclNode = new TreeItem<>(new StatementItemRow("Long-Term Liabilities", null, "Subgroup", null, null));
            nclNode.setExpanded(true);
            for (FinancialAccountRow r : bs.nonCurrentLiabilities) {
                nclNode.getChildren().add(new TreeItem<>(new StatementItemRow(r.accountName, r.accountCode, r.accountGroup, r.amount, null)));
            }
            liabNode.getChildren().add(nclNode);
        }
        root.getChildren().add(liabNode);

        // Equity
        TreeItem<StatementItemRow> eqNode = new TreeItem<>(new StatementItemRow("EQUITY & CAPITAL", null, "Category", bs.totalEquity, null));
        eqNode.setExpanded(true);
        if (bs.equityAccounts != null) {
            for (FinancialAccountRow r : bs.equityAccounts) {
                eqNode.getChildren().add(new TreeItem<>(new StatementItemRow(r.accountName, r.accountCode, r.accountGroup, r.amount, null)));
            }
        }
        root.getChildren().add(eqNode);

        masterBsRoot = root;
        treeTblBs.setRoot(root);
        treeTblBs.setShowRoot(false);
        if (txtSearchBs != null && txtSearchBs.getText() != null && !txtSearchBs.getText().isBlank()) {
            filterTree(treeTblBs, txtSearchBs.getText());
        }
        DynamicTableLayoutManager.requestLayout(treeTblBs);
    }

    private void populateRatios(RatiosData r) {
        BigDecimal currentRatio = r != null && r.currentRatio != null ? r.currentRatio : BigDecimal.ONE;
        BigDecimal quickRatio = r != null && r.quickRatio != null ? r.quickRatio : BigDecimal.ONE;
        BigDecimal dso = r != null && r.daysSalesOutstanding != null ? r.daysSalesOutstanding : BigDecimal.ZERO;
        BigDecimal dpo = r != null && r.daysPayablesOutstanding != null ? r.daysPayablesOutstanding : BigDecimal.ZERO;
        BigDecimal workingCap = r != null && r.workingCapital != null ? r.workingCapital : BigDecimal.ZERO;
        BigDecimal grossMargin = r != null && r.grossProfitMarginPct != null ? r.grossProfitMarginPct : BigDecimal.ZERO;
        BigDecimal netMargin = r != null && r.netProfitMarginPct != null ? r.netProfitMarginPct : BigDecimal.ZERO;
        BigDecimal roe = r != null && r.returnOnEquityPct != null ? r.returnOnEquityPct : BigDecimal.ZERO;
        BigDecimal debtEquity = r != null && r.debtToEquityRatio != null ? r.debtToEquityRatio : BigDecimal.ZERO;

        if (lblCurrentRatio != null) lblCurrentRatio.setText(String.format(Locale.of("en", "IN"), "%.2f", currentRatio));
        if (lblQuickRatio != null) lblQuickRatio.setText(String.format(Locale.of("en", "IN"), "%.2f", quickRatio));
        if (lblDso != null) lblDso.setText(String.format(Locale.of("en", "IN"), "%.1f days", dso));
        if (lblDpo != null) lblDpo.setText(String.format(Locale.of("en", "IN"), "%.1f days", dpo));
        if (lblWorkingCapital != null) lblWorkingCapital.setText(currency.format(workingCap));

        ratioRows.clear();
        ratioRows.add(new RatioRow("Liquidity", "Current Ratio", String.format(Locale.of("en", "IN"), "%.2fx", currentRatio), "1.33x - 2.00x", currentRatio.compareTo(new BigDecimal("1.33")) >= 0 ? "Optimal Liquidity" : "Watch Cash Flow"));
        ratioRows.add(new RatioRow("Liquidity", "Quick Ratio (Acid-Test)", String.format(Locale.of("en", "IN"), "%.2fx", quickRatio), ">= 1.00x", quickRatio.compareTo(BigDecimal.ONE) >= 0 ? "Strong Quick Cover" : "Inventory Heavy"));
        ratioRows.add(new RatioRow("Liquidity", "Net Working Capital", currency.format(workingCap), "> ₹ 0", workingCap.compareTo(BigDecimal.ZERO) >= 0 ? "Adequate Cushion" : "Working Capital Deficit"));
        ratioRows.add(new RatioRow("Profitability", "Gross Profit Margin", grossMargin + "%", "15.0% - 25.0%", grossMargin.compareTo(new BigDecimal("15")) >= 0 ? "Optimal Margin" : "Low Margin"));
        ratioRows.add(new RatioRow("Profitability", "Net Profit Margin", netMargin + "%", "5.0% - 12.0%", netMargin.compareTo(new BigDecimal("5")) >= 0 ? "Strong Bottom-Line" : "Watch Overheads"));
        ratioRows.add(new RatioRow("Profitability", "Return on Equity (ROE)", roe + "%", "12.0% - 20.0%", roe.compareTo(new BigDecimal("10")) >= 0 ? "Good Shareholder Return" : "Low Return"));
        ratioRows.add(new RatioRow("Solvency", "Debt to Equity Ratio", String.format(Locale.of("en", "IN"), "%.2fx", debtEquity), "< 1.50x", debtEquity.compareTo(new BigDecimal("1.5")) <= 0 ? "Low Financial Risk" : "Leveraged"));
        ratioRows.add(new RatioRow("Activity", "Days Sales Outstanding (DSO)", String.format(Locale.of("en", "IN"), "%.1f days", dso), "30 - 45 days", dso.compareTo(new BigDecimal("45")) <= 0 ? "Fast Collections" : "Review Receivables"));
        ratioRows.add(new RatioRow("Activity", "Days Payables Outstanding (DPO)", String.format(Locale.of("en", "IN"), "%.1f days", dpo), "45 - 60 days", "Normal Credit Cycle"));
    }

    private void populateCashFlow(CashFlowData cf) {
        cashFlowRows.clear();
        if (cf == null) {
            if (lblOperatingCash != null) lblOperatingCash.setText("₹ 0.00");
            if (lblInvestingCash != null) lblInvestingCash.setText("₹ 0.00");
            if (lblFinancingCash != null) lblFinancingCash.setText("₹ 0.00");
            if (lblNetCashFlow != null) lblNetCashFlow.setText("Net Cash Flow: ₹ 0.00");
            return;
        }
        if (lblOperatingCash != null) lblOperatingCash.setText(currency.format(nz(cf.operatingCashFlow)));
        if (lblInvestingCash != null) lblInvestingCash.setText(currency.format(nz(cf.investingCashFlow)));
        if (lblFinancingCash != null) lblFinancingCash.setText(currency.format(nz(cf.financingCashFlow)));
        if (lblNetCashFlow != null) {
            BigDecimal net = nz(cf.netCashChange);
            lblNetCashFlow.setText("Net Cash Flow: " + currency.format(net) + " (Closing: " + currency.format(nz(cf.closingCash)) + ")");
            lblNetCashFlow.getStyleClass().setAll("status-pill", net.compareTo(BigDecimal.ZERO) >= 0 ? "status-pill-green" : "status-pill-red");
        }
        cashFlowRows.add(new CashFlowRow("Summary", "Opening Cash & Bank Balance", currency.format(nz(cf.openingCash))));
        if (cf.lines != null) {
            for (FinancialAccountRow line : cf.lines) {
                cashFlowRows.add(new CashFlowRow(
                        line.accountGroup != null ? line.accountGroup : "Cash Movement",
                        line.accountName != null ? line.accountName : "",
                        currency.format(nz(line.amount))
                ));
            }
        }
        cashFlowRows.add(new CashFlowRow("Summary", "Net Increase / (Decrease) in Cash", currency.format(nz(cf.netCashChange))));
        cashFlowRows.add(new CashFlowRow("Summary", "Closing Cash & Bank Balance", currency.format(nz(cf.closingCash))));
    }

    private void populateComparison(PriorComparisonData cmp) {
        if (lblPriorSummary == null) return;
        boolean compareOn = chkComparePrior != null && chkComparePrior.isSelected();
        if (!compareOn || cmp == null) {
            lblPriorSummary.setText("Prior Comparison: Off");
            lblPriorSummary.getStyleClass().setAll("field-caption");
            return;
        }
        String revVar = formatSignedPct(cmp.revenueVariancePct);
        String netVar = formatSignedPct(cmp.netProfitVariancePct);
        lblPriorSummary.setText("vs Prior (" + cmp.priorFromDate + " to " + cmp.priorToDate + "): Rev "
                + currency.format(nz(cmp.priorRevenue)) + " (" + revVar + ") | Net "
                + currency.format(nz(cmp.priorNetProfit)) + " (" + netVar + ")");
        lblPriorSummary.getStyleClass().setAll("metric-trend-pill",
                nz(cmp.netProfitVariancePct).compareTo(BigDecimal.ZERO) >= 0 ? "trend-positive" : "trend-negative");
    }

    private static String formatSignedPct(BigDecimal pct) {
        BigDecimal v = pct != null ? pct : BigDecimal.ZERO;
        return (v.compareTo(BigDecimal.ZERO) > 0 ? "+" : "") + v.setScale(1, RoundingMode.HALF_UP) + "%";
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    @FXML
    public void drillDownSelectedPnl() {
        TreeItem<StatementItemRow> sel = treeTblPnl.getSelectionModel().getSelectedItem();
        String cat = "SALES";
        if (sel != null && sel.getValue() != null && sel.getValue().name != null) {
            String n = sel.getValue().name.toUpperCase(Locale.ROOT);
            if (n.contains("OPENING") && (n.contains("STOCK") || n.contains("INVENTORY"))) cat = "OPENING_STOCK";
            else if (n.contains("CLOSING") && (n.contains("STOCK") || n.contains("INVENTORY"))) cat = "CLOSING_STOCK";
            else if (n.contains("PURCHASE") || n.contains("COGS") || n.contains("DIRECT COST") || n.contains("FREIGHT")) cat = "PURCHASES";
            else if (n.contains("EXPENSE") || n.contains("OVERHEAD") || n.contains("OFFICE") || n.contains("RENT") || n.contains("SALARY")) cat = "EXPENSES";
            else if (n.contains("STOCK") || n.contains("INVENTORY")) cat = "INVENTORY";
            else cat = "SALES";
        }
        openDrillDownDialog(cat);
    }

    @FXML
    public void drillDownSelectedBs() {
        TreeItem<StatementItemRow> sel = treeTblBs.getSelectionModel().getSelectedItem();
        String cat = "DEBTORS";
        if (sel != null && sel.getValue() != null && sel.getValue().name != null) {
            String n = sel.getValue().name.toUpperCase(Locale.ROOT);
            String grp = sel.getValue().groupType != null ? sel.getValue().groupType.toUpperCase(Locale.ROOT) : "";
            String code = sel.getValue().accountCode != null ? sel.getValue().accountCode : "";
            if (n.contains("CREDITOR") || n.contains("PAYABLE") || "2010".equals(code)) cat = "CREDITORS";
            else if (n.contains("STOCK") || n.contains("INVENTORY") || "1060".equals(code) || "1030".equals(code)) cat = "INVENTORY";
            else if (n.contains("CASH") || n.contains("BANK") || "1010".equals(code) || "1020".equals(code)) cat = "CASH_BANK";
            else if (n.contains("GST") || n.contains("TAX") || n.contains("CGST") || n.contains("SGST") || n.contains("IGST")) cat = "GST";
            else if (n.contains("FIXED") || n.contains("MACHINERY") || n.contains("PLANT") || grp.contains("NON_CURRENT_ASSET")) cat = "FIXED_ASSETS";
            else if (n.contains("LOAN") || n.contains("BORROW") || grp.contains("NON_CURRENT_LIABILITY")) cat = "BORROWINGS";
            else if (n.contains("EQUITY") || n.contains("CAPITAL") || n.contains("RETAINED") || n.contains("RESERVE") || grp.contains("EQUITY")) cat = "CAPITAL";
            else cat = "DEBTORS";
        }
        openDrillDownDialog(cat);
    }

    private void openDrillDownDialog(String category) {
        LocalDate from = dpFromDate.getValue() != null ? dpFromDate.getValue() : LocalDate.now().minusMonths(1);
        LocalDate to = dpToDate.getValue() != null ? dpToDate.getValue() : LocalDate.now();

        UiTaskExecutor.submitAction("financial-drilldown", () -> {
            String url = apiUrl("/api/financial/drill-down?category=" + category + "&fromDate=" + from + "&toDate=" + to);
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .GET();
            ApiSession.authorize(req);
            HttpResponse<String> resp = ApiRuntime.HTTP.send(req.build(), HttpResponse.BodyHandlers.ofString());

            if (resp.statusCode() == 200) {
                return ApiRuntime.JSON.readValue(resp.body(), DrillDownResponse.class);
            }
            throw new RuntimeException("HTTP " + resp.statusCode() + ": " + resp.body());
        }, data -> showDrillDownModal(data, category), err -> AppDialogService.error(treeTblPnl, "Drill-Down Error", "Could not load transaction details: " + err.getMessage()));
    }

    private void showDrillDownModal(DrillDownResponse res, String category) {
        Dialog<Void> dialog = new OwnedDialog<>(treeTblPnl);
        AppDialogRenderer.configureWorkspace(dialog, "inspect",
                "Financial Drill-Down Inspection — " + category,
                "Transaction-level ledger details backing " + category + " figures (" + (res.rows != null ? res.rows.size() : 0) + " transactions)",
                "", "");
        dialog.setTitle("Financial Drill-Down Inspection — " + category);
        dialog.setHeaderText("Transaction-level ledger details backing " + category + " figures (" + (res.rows != null ? res.rows.size() : 0) + " transactions)");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        TableView<DrillDownRow> table = new TableView<>();
        PopupTableWorkspace.prepareTable(table, "erp-table-profile-dialog");

        TableColumn<DrillDownRow, String> colDate = new TableColumn<>("Date");
        colDate.setCellValueFactory(r -> new SimpleStringProperty(BusinessClock.formatDate(r.getValue().date)));
        colDate.setCellFactory(c -> SemanticTableCells.dateString());
        IconFactory.applyTableHeaderIcon(colDate, "calendar");

        TableColumn<DrillDownRow, String> colVoucher = new TableColumn<>("Voucher / Ref");
        colVoucher.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().voucherNo));
        IconFactory.applyTableHeaderIcon(colVoucher, "document");

        TableColumn<DrillDownRow, String> colParty = new TableColumn<>("Party / Account");
        colParty.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().partyOrAccount));
        IconFactory.applyTableHeaderIcon(colParty, "customer");

        TableColumn<DrillDownRow, String> colDesc = new TableColumn<>("Description");
        colDesc.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().description));
        IconFactory.applyTableHeaderIcon(colDesc, "notes");

        TableColumn<DrillDownRow, String> colDebit = new TableColumn<>("Debit (₹)");
        colDebit.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().debit != null ? currency.format(r.getValue().debit) : ""));
        colDebit.setCellFactory(c -> SemanticTableCells.moneyString("orange"));
        IconFactory.applyTableHeaderIcon(colDebit, "payment");

        TableColumn<DrillDownRow, String> colCredit = new TableColumn<>("Credit (₹)");
        colCredit.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().credit != null ? currency.format(r.getValue().credit) : ""));
        colCredit.setCellFactory(c -> SemanticTableCells.moneyString("green"));
        IconFactory.applyTableHeaderIcon(colCredit, "complete");

        TableColumn<DrillDownRow, String> colBal = new TableColumn<>("Balance (₹)");
        colBal.setCellValueFactory(r -> new SimpleStringProperty(r.getValue().balance != null ? currency.format(r.getValue().balance) : ""));
        colBal.setCellFactory(c -> SemanticTableCells.moneyString("blue"));
        IconFactory.applyTableHeaderIcon(colBal, "balance");

        table.getColumns().addAll(List.of(colDate, colVoucher, colParty, colDesc, colDebit, colCredit, colBal));
        ObservableList<DrillDownRow> allRows = FXCollections.observableArrayList(res.rows != null ? res.rows : List.of());
        table.setItems(allRows);
        DynamicTableLayoutManager.install(table);

        HBox metrics = PopupTableWorkspace.metricStrip(
                PopupTableWorkspace.metricCard("Category", category, "category"),
                PopupTableWorkspace.metricCard("Transactions", String.valueOf(allRows.size()), "document"),
                PopupTableWorkspace.metricCard("Net Total", currency.format(res.totalAmount != null ? res.totalAmount : BigDecimal.ZERO), "currency")
        );

        TextField txtSearch = new TextField();
        txtSearch.setPromptText("Filter transactions by party, voucher or note...");
        HBox.setHgrow(txtSearch, Priority.ALWAYS);

        Button btnExportCsv = new Button("Export CSV");
        btnExportCsv.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnExportCsv.setGraphic(IconFactory.icon("export", 14));

        HBox filterBar = new HBox(10, txtSearch, btnExportCsv);
        filterBar.setAlignment(Pos.CENTER_LEFT);

        Label footer = PopupTableWorkspace.footerText("Showing " + allRows.size() + " ledger transaction(s) backing " + category);

        txtSearch.textProperty().addListener((obs, oldV, q) -> {
            if (q == null || q.isBlank()) {
                table.setItems(allRows);
                footer.setText("Showing " + allRows.size() + " ledger transaction(s) backing " + category);
            } else {
                String lq = q.toLowerCase(Locale.ROOT);
                ObservableList<DrillDownRow> filtered = allRows.filtered(r ->
                        (r.partyOrAccount != null && r.partyOrAccount.toLowerCase(Locale.ROOT).contains(lq)) ||
                        (r.voucherNo != null && r.voucherNo.toLowerCase(Locale.ROOT).contains(lq)) ||
                        (r.description != null && r.description.toLowerCase(Locale.ROOT).contains(lq))
                );
                table.setItems(filtered);
                footer.setText("Filtered to " + filtered.size() + " of " + allRows.size() + " ledger transaction(s)");
            }
        });

        btnExportCsv.setOnAction(e -> {
            PermissionService.require("FINANCIAL_STATEMENTS.EXPORT", "export drill-down CSV");
            File file = ExportFeedbackManager.resolveWorkspaceExportFile("FinancialStatements", "DrillDown_" + category, "csv");
            if (file != null) {
                try (java.io.PrintWriter pw = new java.io.PrintWriter(file)) {
                    pw.println("Date,Voucher No,Party / Account,Description,Debit,Credit,Balance");
                    for (DrillDownRow r : table.getItems()) {
                        pw.printf("\"%s\",\"%s\",\"%s\",\"%s\",%.2f,%.2f,%.2f%n",
                                r.date != null ? BusinessClock.formatDate(r.date) : "",
                                r.voucherNo != null ? r.voucherNo : "",
                                r.partyOrAccount != null ? r.partyOrAccount.replace("\"", "\"\"") : "",
                                r.description != null ? r.description.replace("\"", "\"\"") : "",
                                r.debit != null ? r.debit.doubleValue() : 0.0,
                                r.credit != null ? r.credit.doubleValue() : 0.0,
                                r.balance != null ? r.balance.doubleValue() : 0.0);
                    }
                    ExportFeedbackManager.notifyExportSuccess(treeTblPnl, file, "Drill-Down CSV", table.getItems().size());
                } catch (Exception ex) {
                    AppDialogService.error(treeTblPnl, "Export Failed", "Could not export drill-down CSV", ex.getMessage());
                }
            }
        });

        VBox tableArea = new VBox(8, filterBar, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox.setVgrow(tableArea, Priority.ALWAYS);

        VBox content = PopupTableWorkspace.content(metrics, tableArea, footer);
        dialog.getDialogPane().setContent(content);
        PopupTableWorkspace.prepareDialog(dialog, 980);
        dialog.showAndWait();
    }

    private void filterTree(TreeTableView<StatementItemRow> treeTable, String search) {
        TreeItem<StatementItemRow> master = (treeTable == treeTblPnl) ? masterPnlRoot
                : (treeTable == treeTblBs ? masterBsRoot : null);
        if (master == null) master = treeTable.getRoot();
        if (master == null) return;

        String query = search != null ? search.trim().toLowerCase(Locale.ROOT) : "";
        if (query.isBlank()) {
            treeTable.setRoot(master);
            return;
        }
        TreeItem<StatementItemRow> pruned = pruneTree(master, query);
        if (pruned == null) {
            pruned = new TreeItem<>(new StatementItemRow("Root", null, null, null, null));
        }
        pruned.setExpanded(true);
        treeTable.setRoot(pruned);
    }

    private TreeItem<StatementItemRow> pruneTree(TreeItem<StatementItemRow> source, String query) {
        if (source == null) return null;
        StatementItemRow v = source.getValue();
        boolean isRoot = v != null && "Root".equalsIgnoreCase(v.name);
        boolean selfMatches = !isRoot && v != null && (
                (v.name != null && v.name.toLowerCase(Locale.ROOT).contains(query))
                || (v.accountCode != null && v.accountCode.toLowerCase(Locale.ROOT).contains(query))
                || (v.groupType != null && v.groupType.toLowerCase(Locale.ROOT).contains(query)));

        TreeItem<StatementItemRow> copy = new TreeItem<>(v);
        if (selfMatches) {
            copyAllChildren(source, copy);
            copy.setExpanded(true);
            return copy;
        }
        for (TreeItem<StatementItemRow> child : source.getChildren()) {
            TreeItem<StatementItemRow> matchedChild = pruneTree(child, query);
            if (matchedChild != null) {
                copy.getChildren().add(matchedChild);
            }
        }
        if (isRoot || !copy.getChildren().isEmpty()) {
            copy.setExpanded(true);
            return copy;
        }
        return null;
    }

    private void copyAllChildren(TreeItem<StatementItemRow> from, TreeItem<StatementItemRow> to) {
        for (TreeItem<StatementItemRow> child : from.getChildren()) {
            TreeItem<StatementItemRow> copy = new TreeItem<>(child.getValue());
            copy.setExpanded(true);
            copyAllChildren(child, copy);
            to.getChildren().add(copy);
        }
    }

    @FXML
    public void expandAllPnl() {
        if (treeTblPnl.getRoot() != null) setExpandedRecursive(treeTblPnl.getRoot(), true);
    }

    @FXML
    public void collapseAllPnl() {
        if (treeTblPnl.getRoot() != null) setExpandedRecursive(treeTblPnl.getRoot(), false);
    }

    private void setExpandedRecursive(TreeItem<?> item, boolean expanded) {
        item.setExpanded(expanded);
        for (TreeItem<?> child : item.getChildren()) {
            setExpandedRecursive(child, expanded);
        }
    }

    private void drillDownToLedger(String accountCode) {
        if (accountCode == null || accountCode.isBlank()) return;
        String cleanCode = accountCode.trim();
        if (cleanCode.contains("-") || "5099".equals(cleanCode) || "4099".equals(cleanCode)) {
            AppDialogService.info(tabStatements, "Calculated Summary Line",
                    "Account code " + cleanCode + " is a computed Trading summary line. Select a ledger account (e.g. 4010, 5020, 1020) or use 'Inspect / Drill-Down'.");
            return;
        }
        String accountName = cleanCode;
        TreeItem<StatementItemRow> sel = (tabStatements != null && tabStatements.getSelectionModel().getSelectedItem() == tabBalanceSheet)
                ? treeTblBs.getSelectionModel().getSelectedItem()
                : treeTblPnl.getSelectionModel().getSelectedItem();
        if (sel != null && sel.getValue() != null && cleanCode.equals(sel.getValue().accountCode) && sel.getValue().name != null) {
            accountName = sel.getValue().name;
        }
        AccountLedgerDialog.show(tabStatements, new GeneralLedgerApiClient(), cleanCode, accountName,
                dpFromDate != null ? dpFromDate.getValue() : null,
                dpToDate != null ? dpToDate.getValue() : null);
    }

    @FXML
    public void exportPdf() {
        PermissionService.require("FINANCIAL_STATEMENTS.EXPORT", "export financial statements PDF");
        File file = ExportFeedbackManager.resolveWorkspaceExportFile("FinancialStatements", "Financial_Statements", "pdf");
        if (file == null) return;
        if (!ExportFeedbackManager.checkFileWriteable(treeTblPnl, file)) return;

        try {
            List<String[]> rows = new ArrayList<>();
            rows.add(new String[]{"=== PROFIT & LOSS STATEMENT ===", "", "", "", ""});
            if (treeTblPnl.getRoot() != null) {
                flattenTreeRowsForPdf(treeTblPnl.getRoot(), rows, 0);
            }
            rows.add(new String[]{"", "", "", "", ""});
            rows.add(new String[]{"=== BALANCE SHEET ===", "", "", "", ""});
            if (treeTblBs.getRoot() != null) {
                flattenTreeRowsForPdf(treeTblBs.getRoot(), rows, 0);
            }
            if (!cashFlowRows.isEmpty()) {
                rows.add(new String[]{"", "", "", "", ""});
                rows.add(new String[]{"=== CASH FLOW STATEMENT (INDIRECT) ===", "", "", "", ""});
                for (CashFlowRow cf : cashFlowRows) {
                    rows.add(new String[]{cf.description(), "", cf.category(), cf.amountText(), ""});
                }
            }
            if (!ratioRows.isEmpty()) {
                rows.add(new String[]{"", "", "", "", ""});
                rows.add(new String[]{"=== EXECUTIVE FINANCIAL RATIOS ===", "", "", "", ""});
                for (RatioRow rr : ratioRows) {
                    rows.add(new String[]{rr.metric(), rr.status(), rr.category(), rr.value(), rr.benchmark()});
                }
            }
            BrandedRegisterPdfService.export(
                file.toPath(),
                "Complete Financial Statements Pack",
                new String[]{"Account / Line Item", "Code", "Group / Category", "Amount (Rs.)", "Share / Notes"},
                rows,
                new float[]{3.5f, 1.2f, 1.8f, 1.9f, 1.3f}
            );

            ExportFeedbackManager.notifyExportSuccess(treeTblPnl, file, "Financial Statements Complete PDF", rows.size());
        } catch (Exception ex) {
            AppDialogService.error(treeTblPnl, "Export Failed", "Could not export PDF statement", ex.getMessage());
        }
    }

    private void flattenTreeRowsForPdf(TreeItem<StatementItemRow> item, List<String[]> list, int depth) {
        if (item == null) return;
        StatementItemRow row = item.getValue();
        if (row != null && !"Root".equalsIgnoreCase(row.name)) {
            String indent = "  ".repeat(Math.max(0, depth - 1));
            list.add(new String[]{
                indent + (row.name != null ? row.name : ""),
                row.accountCode != null ? row.accountCode : "",
                row.groupType != null ? row.groupType : "",
                row.amount != null ? currency.format(row.amount) : "",
                row.percentage != null && !row.percentage.isBlank() ? row.percentage + "%" : ""
            });
        }
        for (TreeItem<StatementItemRow> child : item.getChildren()) {
            flattenTreeRowsForPdf(child, list, depth + 1);
        }
    }

    @FXML
    public void exportExcel() {
        PermissionService.require("FINANCIAL_STATEMENTS.EXPORT", "export financial statements Excel");
        File file = ExportFeedbackManager.resolveWorkspaceExportFile("FinancialStatements", "Financial_Statements", "xlsx");
        if (file == null) return;
        if (!ExportFeedbackManager.checkFileWriteable(treeTblPnl, file)) return;

        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet pnlSheet = workbook.createSheet("Profit & Loss");
            Row pr0 = pnlSheet.createRow(0);
            String[] pnlHeaders = {"Account / Line Item", "Code", "Type", "Amount (₹)", "% of Revenue"};
            for (int i = 0; i < pnlHeaders.length; i++) pr0.createCell(i).setCellValue(pnlHeaders[i]);
            int rowIdx = 1;
            if (treeTblPnl.getRoot() != null) {
                rowIdx = writeTreeRowsToExcel(pnlSheet, treeTblPnl.getRoot(), rowIdx, 0);
            }

            Sheet bsSheet = workbook.createSheet("Balance Sheet");
            Row br0 = bsSheet.createRow(0);
            String[] bsHeaders = {"Classification / Account", "Code", "Group", "Amount (₹)"};
            for (int i = 0; i < bsHeaders.length; i++) br0.createCell(i).setCellValue(bsHeaders[i]);
            rowIdx = 1;
            if (treeTblBs.getRoot() != null) {
                writeTreeRowsToExcel(bsSheet, treeTblBs.getRoot(), rowIdx, 0);
            }

            Sheet cfSheet = workbook.createSheet("Cash Flow Statement");
            Row cfHdr = cfSheet.createRow(0);
            String[] cfHeaders = {"Classification", "Description", "Amount (₹)"};
            for (int i = 0; i < cfHeaders.length; i++) cfHdr.createCell(i).setCellValue(cfHeaders[i]);
            int cfRowIdx = 1;
            for (CashFlowRow cf : cashFlowRows) {
                Row cr = cfSheet.createRow(cfRowIdx++);
                cr.createCell(0).setCellValue(cf.category());
                cr.createCell(1).setCellValue(cf.description());
                cr.createCell(2).setCellValue(cf.amountText());
            }

            Sheet ratioSheet = workbook.createSheet("Financial Ratios");
            Row rrHdr = ratioSheet.createRow(0);
            String[] rrHeaders = {"Classification", "Metric / Ratio", "Value", "Benchmark", "Assessment"};
            for (int i = 0; i < rrHeaders.length; i++) rrHdr.createCell(i).setCellValue(rrHeaders[i]);
            int rrRowIdx = 1;
            for (RatioRow rr : ratioRows) {
                Row rrow = ratioSheet.createRow(rrRowIdx++);
                rrow.createCell(0).setCellValue(rr.category());
                rrow.createCell(1).setCellValue(rr.metric());
                rrow.createCell(2).setCellValue(rr.value());
                rrow.createCell(3).setCellValue(rr.benchmark());
                rrow.createCell(4).setCellValue(rr.status());
            }

            for (int i = 0; i < pnlHeaders.length; i++) pnlSheet.autoSizeColumn(i);
            for (int i = 0; i < bsHeaders.length; i++) bsSheet.autoSizeColumn(i);
            for (int i = 0; i < cfHeaders.length; i++) cfSheet.autoSizeColumn(i);
            for (int i = 0; i < rrHeaders.length; i++) ratioSheet.autoSizeColumn(i);

            try (FileOutputStream fos = new FileOutputStream(file)) {
                workbook.write(fos);
            }

            ExportFeedbackManager.notifyExportSuccess(treeTblPnl, file, "Financial Statements Workbook");
        } catch (Exception ex) {
            AppDialogService.error(treeTblPnl, "Export Failed", "Could not export financial statements", ex.getMessage());
        }
    }

    private int writeTreeRowsToExcel(Sheet sheet, TreeItem<StatementItemRow> item, int rowIdx, int depth) {
        if (item == null) return rowIdx;
        StatementItemRow row = item.getValue();
        if (row != null && !"Root".equalsIgnoreCase(row.name)) {
            Row r = sheet.createRow(rowIdx++);
            String indent = "  ".repeat(Math.max(0, depth - 1));
            r.createCell(0).setCellValue(indent + (row.name != null ? row.name : ""));
            r.createCell(1).setCellValue(row.accountCode != null ? row.accountCode : "");
            r.createCell(2).setCellValue(row.groupType != null ? row.groupType : "");
            if (row.amount != null) {
                r.createCell(3).setCellValue(row.amount.doubleValue());
            } else {
                r.createCell(3).setCellValue("");
            }
            if (sheet.getSheetName().contains("Loss") && row.percentage != null) {
                r.createCell(4).setCellValue(row.percentage + "%");
            }
        }
        for (TreeItem<StatementItemRow> child : item.getChildren()) {
            rowIdx = writeTreeRowsToExcel(sheet, child, rowIdx, depth + 1);
        }
        return rowIdx;
    }

    public static class StatementItemRow {
        public String name;
        public String accountCode;
        public String groupType;
        public BigDecimal amount;
        public String percentage;

        public StatementItemRow(String name, String accountCode, String groupType, BigDecimal amount, String percentage) {
            this.name = name;
            this.accountCode = accountCode;
            this.groupType = groupType;
            this.amount = amount;
            this.percentage = percentage;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ProfitAndLossResponse {
        public String fromDate;
        public String toDate;
        @JsonAlias({"grossRevenue", "totalRevenue"})
        public BigDecimal totalRevenue = BigDecimal.ZERO;
        @JsonAlias({"costOfGoodsSold", "cogs"})
        public BigDecimal costOfGoodsSold = BigDecimal.ZERO;
        public BigDecimal grossProfit = BigDecimal.ZERO;
        public BigDecimal operatingExpenses = BigDecimal.ZERO;
        public BigDecimal netProfit = BigDecimal.ZERO;
        @JsonAlias({"revenueLines", "revenueAccounts"})
        public List<FinancialAccountRow> revenueAccounts;
        @JsonAlias({"cogsLines", "cogsAccounts"})
        public List<FinancialAccountRow> cogsAccounts;
        @JsonAlias({"expenseLines", "expenseAccounts"})
        public List<FinancialAccountRow> expenseAccounts;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BalanceSheetResponse {
        public String asOfDate;
        public BigDecimal totalAssets = BigDecimal.ZERO;
        public BigDecimal totalLiabilities = BigDecimal.ZERO;
        public BigDecimal totalEquity = BigDecimal.ZERO;
        @JsonAlias({"currentAssetLines", "currentAssets"})
        public List<FinancialAccountRow> currentAssets;
        @JsonAlias({"nonCurrentAssetLines", "nonCurrentAssets"})
        public List<FinancialAccountRow> nonCurrentAssets;
        @JsonAlias({"currentLiabilityLines", "currentLiabilities"})
        public List<FinancialAccountRow> currentLiabilities;
        @JsonAlias({"nonCurrentLiabilityLines", "nonCurrentLiabilities"})
        public List<FinancialAccountRow> nonCurrentLiabilities;
        @JsonAlias({"equityLines", "equityAccounts"})
        public List<FinancialAccountRow> equityAccounts;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FinancialAccountRow {
        public String accountCode;
        public String accountName;
        @JsonAlias({"accountGroup", "category", "subcategory"})
        public String accountGroup;
        public BigDecimal amount = BigDecimal.ZERO;
    }

    public record RatioRow(String category, String metric, String value, String benchmark, String status) {}
    public record CashFlowRow(String category, String description, String amountText) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ThreeTierResponse {
        @JsonAlias({"engine", "engineMode"})
        public String engine;
        @JsonAlias({"trading", "tradingAccount"})
        public TradingAccountData tradingAccount;
        @JsonAlias({"pnl", "profitAndLoss"})
        public ProfitAndLossResponse profitAndLoss;
        @JsonAlias({"balanceSheet", "bs"})
        public BalanceSheetResponse balanceSheet;
        public RatiosData ratios;
        public CashFlowData cashFlow;
        public PriorComparisonData comparison;
        public String statementDate;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CashFlowData {
        public BigDecimal netProfit = BigDecimal.ZERO;
        public BigDecimal openingCash = BigDecimal.ZERO;
        public BigDecimal operatingCashFlow = BigDecimal.ZERO;
        public BigDecimal investingCashFlow = BigDecimal.ZERO;
        public BigDecimal financingCashFlow = BigDecimal.ZERO;
        public BigDecimal netCashChange = BigDecimal.ZERO;
        public BigDecimal closingCash = BigDecimal.ZERO;
        public List<FinancialAccountRow> lines;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PriorComparisonData {
        public String priorFromDate;
        public String priorToDate;
        public BigDecimal priorRevenue = BigDecimal.ZERO;
        public BigDecimal priorCogs = BigDecimal.ZERO;
        public BigDecimal priorGrossProfit = BigDecimal.ZERO;
        public BigDecimal priorNetProfit = BigDecimal.ZERO;
        public BigDecimal revenueVariancePct = BigDecimal.ZERO;
        public BigDecimal netProfitVariancePct = BigDecimal.ZERO;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TradingAccountData {
        public BigDecimal openingStock = BigDecimal.ZERO;
        public BigDecimal netSales = BigDecimal.ZERO;
        public BigDecimal netPurchases = BigDecimal.ZERO;
        public BigDecimal directExpenses = BigDecimal.ZERO;
        public BigDecimal closingStock = BigDecimal.ZERO;
        @JsonAlias({"costOfGoodsSold", "cogs"})
        public BigDecimal cogs = BigDecimal.ZERO;
        public BigDecimal grossProfit = BigDecimal.ZERO;
        public BigDecimal grossMarginPct = BigDecimal.ZERO;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RatiosData {
        public BigDecimal currentRatio = BigDecimal.ONE;
        public BigDecimal quickRatio = BigDecimal.ONE;
        @JsonAlias({"grossMarginPct", "grossProfitMarginPct"})
        public BigDecimal grossProfitMarginPct = BigDecimal.ZERO;
        @JsonAlias({"netMarginPct", "netProfitMarginPct"})
        public BigDecimal netProfitMarginPct = BigDecimal.ZERO;
        public BigDecimal returnOnEquityPct = BigDecimal.ZERO;
        public BigDecimal debtToEquityRatio = BigDecimal.ZERO;
        @JsonAlias({"dsoDays", "daysSalesOutstanding"})
        public BigDecimal daysSalesOutstanding = BigDecimal.ZERO;
        @JsonAlias({"dpoDays", "daysPayablesOutstanding"})
        public BigDecimal daysPayablesOutstanding = BigDecimal.ZERO;
        public BigDecimal workingCapital = BigDecimal.ZERO;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DrillDownResponse {
        public String category;
        public BigDecimal totalAmount = BigDecimal.ZERO;
        public List<DrillDownRow> rows;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DrillDownRow {
        public String date;
        @JsonAlias({"voucherNo", "referenceNo"})
        public String voucherNo;
        public String partyOrAccount;
        @JsonAlias({"description", "categoryOrDescription"})
        public String description;
        public BigDecimal debit = BigDecimal.ZERO;
        public BigDecimal credit = BigDecimal.ZERO;
        @JsonAlias({"balance", "totalAmount"})
        public BigDecimal balance = BigDecimal.ZERO;
    }

    private record StatementsData(
            ProfitAndLossResponse pnl,
            BalanceSheetResponse bs,
            TradingAccountData trading,
            RatiosData ratios,
            CashFlowData cashFlow,
            PriorComparisonData comparison) {}
}
