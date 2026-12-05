package org.example.controller;

import org.example.navigation.ScreenLifecycle;
import org.example.util.OwnedAlert;
import org.example.util.AppDialogService;


import org.example.util.IconFactory;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.StackPane;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.example.model.Party;
import org.example.service.ItemSpreadsheetService;
import org.example.service.NotificationService;
import org.example.service.PartyService;
import org.example.service.PermissionService;
import org.example.theme.ThemeManager;
import org.example.util.PlatformUiSupport;
import org.example.util.RegisterDetailDrawer;
import org.example.util.RegisterUiSupport;
import org.example.util.SemanticTableCells;
import org.example.util.OperationalUiSupport;
import org.example.util.UiTaskExecutor;
import org.example.navigation.NavigationManager;
import org.example.util.DynamicTableLayoutManager;
import org.example.util.ExportFeedbackManager;
import org.example.util.ProfessionalUiEnhancer;

import java.io.File;
import java.nio.file.Path;
import java.util.Locale;
import java.util.List;
import java.util.Optional;

public abstract class PartyMasterController implements ScreenLifecycle {
    @FXML
    protected TextField txtSearch;
    @FXML
    protected TableView<Party> tableParties;
    @FXML
    protected TableColumn<Party, String> colCode, colName, colContact, colPhone, colEmail, colGstin, colAddress;
    @FXML
    protected TableColumn<Party, Double> colOpeningBalance;
    @FXML
    protected TableColumn<Party, Boolean> colActive;
    @FXML
    protected TableColumn<Party, Void> colActions;
    @FXML
    protected Label lblRecordCount;
    @FXML protected ComboBox<Integer> cmbPageSize;
    @FXML protected Button btnPrevPage, btnNextPage;
    @FXML protected Label lblPage;
    @FXML protected Button btnRefresh;
    @FXML protected Label lblKpiTotal,lblKpiActive,lblKpiGst,lblKpiBalance,lblKpiGstNote;
    @FXML protected CheckBox chkEnquiryOnlyFilter;
    @FXML protected javafx.scene.layout.HBox boxEnquiryFilterPill;
    @FXML protected StackPane kpiTotalIcon,kpiActiveIcon,kpiGstIcon,kpiBalanceIcon;
    @FXML protected StackPane partyPageIcon;
    private final PartyService service = new PartyService();

    private final List<Party> cachedParties = new java.util.ArrayList<>();
    private final List<Party> filteredParties = new java.util.ArrayList<>();
    private int currentPage = 0;
    private RegisterDetailDrawer detailDrawer;
    private Party detailParty;
    private Runnable partyRefreshFinish;

    protected abstract String partyType();

    protected abstract String displayName();

    @FXML
    public void initialize() {
        String partySemantic="CUSTOMER".equals(partyType())?"customer":"supplier";
        if (partyPageIcon != null) partyPageIcon.getChildren().setAll(IconFactory.icon(partySemantic, 24));
        if(kpiTotalIcon!=null)kpiTotalIcon.getChildren().setAll(IconFactory.icon(partySemantic,20));
        if(kpiActiveIcon!=null)kpiActiveIcon.getChildren().setAll(IconFactory.icon("complete",20));
        if(kpiGstIcon!=null)kpiGstIcon.getChildren().setAll(IconFactory.icon("tax",20));
        if(kpiBalanceIcon!=null)kpiBalanceIcon.getChildren().setAll(IconFactory.icon("balance",20));
        colCode.setCellValueFactory(new PropertyValueFactory<>("partyCode"));
        colName.setCellValueFactory(new PropertyValueFactory<>("name"));
        colContact.setCellValueFactory(new PropertyValueFactory<>("contactPerson"));
        colPhone.setCellValueFactory(new PropertyValueFactory<>("phone"));
        colEmail.setCellValueFactory(new PropertyValueFactory<>("email"));
        colGstin.setCellValueFactory(new PropertyValueFactory<>("gstin"));
        colAddress.setCellValueFactory(new PropertyValueFactory<>("address"));
        colOpeningBalance.setCellValueFactory(new PropertyValueFactory<>("openingBalance"));
        colActive.setCellValueFactory(new PropertyValueFactory<>("active"));

        colCode.setCellFactory(c -> styledTextCell("erp-table-value-colour-blue"));
        colName.setCellFactory(c -> styledTextCell("erp-table-value-colour-indigo"));
        colPhone.setCellFactory(c -> styledTextCell("erp-table-value-colour-teal"));
        colEmail.setCellFactory(c -> styledTextCell("erp-table-value-colour-blue"));
        colGstin.setCellFactory(c -> gstinIndicatorCell());
        colOpeningBalance.setCellFactory(c -> SemanticTableCells.amount("balance"));
        colActive.setCellFactory(column -> SemanticTableCells.activeBoolean());

        IconFactory.applyTableHeaderIcon(colCode, "reference");
        IconFactory.applyTableHeaderIcon(colName, partySemantic);
        IconFactory.applyTableHeaderIcon(colContact, "user");
        IconFactory.applyTableHeaderIcon(colPhone, "phone");
        IconFactory.applyTableHeaderIcon(colEmail, "email");
        IconFactory.applyTableHeaderIcon(colGstin, "tax");
        IconFactory.applyTableHeaderIcon(colAddress, "location");
        IconFactory.applyTableHeaderIcon(colOpeningBalance, "balance");
        IconFactory.applyTableHeaderIcon(colActive, "complete");
        if (colActions != null) IconFactory.applyTableHeaderIcon(colActions, "actions");

        if (cmbPageSize != null) {
            cmbPageSize.getItems().setAll(25, 50, 100, 200);
            cmbPageSize.setValue(50);
            cmbPageSize.valueProperty().addListener((o, oldV, newV) -> {
                currentPage = 0;
                renderPagedParties();
            });
        }
        if (btnPrevPage != null) btnPrevPage.setGraphic(IconFactory.compactIcon("previous", 14));
        if (btnNextPage != null) btnNextPage.setGraphic(IconFactory.compactIcon("next", 14));

        DynamicTableLayoutManager.install(tableParties);
        ProfessionalUiEnhancer.refreshTableDecorations(tableParties);
        configureActionColumn();
        configureTableInteractions();
        installDetailDrawer();
        txtSearch.textProperty().addListener((o, oldValue, newValue) -> applyLocalFilter());
        if (chkEnquiryOnlyFilter != null) {
            chkEnquiryOnlyFilter.selectedProperty().addListener((o, oldV, newV) -> {
                if (boxEnquiryFilterPill != null) {
                    if (Boolean.TRUE.equals(newV)) {
                        if (!boxEnquiryFilterPill.getStyleClass().contains("enquiry-switch-pill-active")) {
                            boxEnquiryFilterPill.getStyleClass().add("enquiry-switch-pill-active");
                        }
                    } else {
                        boxEnquiryFilterPill.getStyleClass().remove("enquiry-switch-pill-active");
                    }
                }
                applyLocalFilter();
            });
        }
        org.example.util.OperationalUiSupport.focusWorkArea(tableParties);
        load();
    }

    private TableCell<Party, String> gstinIndicatorCell() {
        return new TableCell<>() {
            private final Label badge = new Label();
            {
                badge.getStyleClass().addAll("status-badge", "status-warning");
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                Party rowParty = getTableRow() == null ? null : getTableRow().getItem();
                if (empty || rowParty == null) {
                    setText(null);
                    setGraphic(null);
                    getStyleClass().remove("erp-table-value-colour-purple");
                    return;
                }
                if (item != null && !item.isBlank()) {
                    setText(item);
                    setGraphic(null);
                    if (!getStyleClass().contains("erp-table-value-colour-purple")) {
                        getStyleClass().add("erp-table-value-colour-purple");
                    }
                } else {
                    setText(null);
                    getStyleClass().remove("erp-table-value-colour-purple");
                    badge.setText(rowParty.isEnquiryOnly() ? "ENQUIRY • NO GSTIN" : "Missing GSTIN");
                    badge.setGraphic(IconFactory.compactIcon("warning", 12));
                    badge.setGraphicTextGap(5);
                    setGraphic(badge);
                }
            }
        };
    }

    private TableCell<Party, String> styledTextCell(String styleClass) {
        return new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    setGraphic(null);
                    getStyleClass().remove(styleClass);
                    return;
                }
                setText(item);
                if (!getStyleClass().contains(styleClass)) {
                    getStyleClass().add(styleClass);
                }
            }
        };
    }


    /** Standard row-level Actions menu used consistently across customer and supplier masters. */
    private void configureActionColumn() {
        if (colActions == null) return;
        colActions.setCellFactory(column -> new TableCell<>() {
            private final MenuButton actions = new MenuButton("Actions");
            private final MenuItem view = new MenuItem("View " + displayName(), IconFactory.compactIcon("view", 16));
            private final MenuItem createTxn = new MenuItem("CUSTOMER".equalsIgnoreCase(partyType()) ? "New Sale" : "New Purchase",
                    IconFactory.compactIcon("CUSTOMER".equalsIgnoreCase(partyType()) ? "sale" : "purchase", 16));
            private final MenuItem edit = new MenuItem("Edit " + displayName(), IconFactory.compactIcon("edit", 16));
            private final MenuItem toggleActiveItem = new MenuItem("Mark Inactive", IconFactory.compactIcon("cancel", 16));
            private final MenuItem audit = new MenuItem("Audit Trail", IconFactory.compactIcon("history", 16));
            private final MenuItem delete = new MenuItem("Delete " + displayName(), IconFactory.compactIcon("delete", 16));
            private Party currentRow;
            {
                actions.getStyleClass().addAll("row-actions", "table-action-menu");
                actions.setGraphic(IconFactory.compactIcon("actions", 16));
                actions.setContentDisplay(ContentDisplay.LEFT);
                actions.setGraphicTextGap(6);

                actions.setTooltip(new Tooltip("Actions"));
                view.setOnAction(event -> viewForRow(this));
                createTxn.setOnAction(event -> {
                    Party p = currentRow;
                    if (p != null) {
                        tableParties.getSelectionModel().select(p);
                        openNewTransactionForParty(p);
                    }
                });
                edit.setOnAction(event -> runForRow(this, false));
                toggleActiveItem.setOnAction(event -> {
                    Party p = currentRow;
                    if (p != null) {
                        tableParties.getSelectionModel().select(p);
                        togglePartyActive(p);
                    }
                });
                audit.setOnAction(event -> { Party party = currentRow; if (party != null) { org.example.util.ActivityTimelineDialog.show(tableParties, partyType(), party.getId(), party.getPartyCode()); }});
                delete.getStyleClass().add("danger-menu-item");
                delete.setOnAction(event -> runForRow(this, true));
                actions.getItems().addAll(view, createTxn, edit, toggleActiveItem, audit, new SeparatorMenuItem(), delete);
                actions.setOnShowing(event -> refreshPartyMenuState(currentRow, createTxn, edit, toggleActiveItem, delete, () -> IconFactory.decorateActionMenu(actions)));
                IconFactory.decorateActionMenu(actions);
                setAlignment(javafx.geometry.Pos.CENTER);
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getIndex() < 0 || getIndex() >= tableParties.getItems().size()) {
                    currentRow = null;
                    if (getGraphic() != null) setGraphic(null);
                } else {
                    currentRow = tableParties.getItems().get(getIndex());
                    refreshPartyMenuState(currentRow, createTxn, edit, toggleActiveItem, delete, null);
                    if (getGraphic() != actions) setGraphic(actions);
                }
            }
        });
    }

    protected void openNewTransactionForSelected() {
        Party selected = tableParties == null ? null : tableParties.getSelectionModel().getSelectedItem();
        if (selected == null) {
            boolean isCustomer = "CUSTOMER".equalsIgnoreCase(partyType());
            AppDialogService.warning(tableParties,
                    isCustomer ? "New Sale" : "New Purchase",
                    "Select a " + displayName(),
                    "Select a " + displayName().toLowerCase(Locale.ROOT) + " before creating a " + (isCustomer ? "sale." : "purchase."));
            return;
        }
        openNewTransactionForParty(selected);
    }

    protected void openNewTransactionForParty(Party party) {
        if (party == null) return;
        boolean isCustomer = "CUSTOMER".equalsIgnoreCase(partyType());
        String perm = isCustomer ? "SALES.CREATE" : "PURCHASE.CREATE";
        if (!PermissionService.allowed(perm)) {
            AppDialogService.warning(tableParties, "Permission Denied", "Action Not Allowed",
                    "You do not have permission to create a " + (isCustomer ? "sale." : "purchase."));
            return;
        }
        if (!party.isActive()) {
            AppDialogService.warning(tableParties,
                    isCustomer ? "Inactive Customer" : "Inactive Supplier",
                    displayName() + " Is Inactive",
                    party.getName() + " is currently INACTIVE. Mark it Active from the Actions menu before creating a "
                            + (isCustomer ? "sale." : "purchase."));
            return;
        }
        if (isCustomer) {
            CustomerSaleContext.select(party);
            if (!NavigationManager.navigateOrReport("/fxml/pages/Sale.fxml")) {
                CustomerSaleContext.clear();
            }
        } else {
            SupplierPurchaseContext.select(party);
            if (!NavigationManager.navigateOrReport("/fxml/pages/Purchase.fxml")) {
                SupplierPurchaseContext.clear();
            }
        }
    }

    protected void togglePartyActive(Party party) {
        if (party == null) return;
        String module = "CUSTOMER".equalsIgnoreCase(partyType()) ? "CUSTOMERS" : "SUPPLIERS";
        if (!PermissionService.allowed(module + ".EDIT")) {
            AppDialogService.warning(tableParties, "Permission Denied", "Action Not Allowed",
                    "You do not have permission to update " + displayName().toLowerCase(Locale.ROOT) + " status.");
            return;
        }
        boolean nextActive = !party.isActive();
        String verb = nextActive ? "Activate" : "Deactivate";
        String detail = nextActive
                ? "Mark " + displayName().toLowerCase(Locale.ROOT) + " '" + party.getName() + "' as ACTIVE for new transactions?"
                : "Mark " + displayName().toLowerCase(Locale.ROOT) + " '" + party.getName() + "' as INACTIVE? Existing history stays intact, and new transactions will be blocked until reactivated.";
        if (!AppDialogService.confirm(tableParties, verb + " " + displayName(), verb + " '" + party.getName() + "'?", detail)) {
            return;
        }
        if (tableParties != null) tableParties.setDisable(true);
        party.setActive(nextActive);
        UiTaskExecutor.submitAction(
                "party-toggle-active-" + party.getId(),
                () -> { service.update(party); return party.getPartyCode(); },
                savedCode -> {
                    if (tableParties != null) tableParties.setDisable(false);
                    NotificationService.createNotification(
                            displayName() + (nextActive ? " activated" : " deactivated"),
                            party.getPartyCode() + " - " + party.getName(),
                            nextActive ? "INFO" : "WARN",
                            "CUSTOMER".equalsIgnoreCase(partyType()) ? "/fxml/pages/Customer.fxml" : "/fxml/pages/Suppliers.fxml",
                            party.getPartyCode());
                    AppDialogService.success(tableParties,
                            displayName() + (nextActive ? " Activated" : " Deactivated"),
                            party.getPartyCode() + " - " + party.getName() + " is now " + (nextActive ? "Active." : "Inactive."));
                    load(savedCode);
                },
                failure -> {
                    party.setActive(!nextActive);
                    if (tableParties != null) tableParties.setDisable(false);
                    error("Could not update " + displayName().toLowerCase(Locale.ROOT) + " status: " + message(failure));
                }
        );
    }

    private void refreshPartyMenuState(
            Party party,
            MenuItem createTxn,
            MenuItem edit,
            MenuItem toggleActiveItem,
            MenuItem delete,
            Runnable redecorate) {
        boolean isCustomer = "CUSTOMER".equalsIgnoreCase(partyType());
        String module = isCustomer ? "CUSTOMERS" : "SUPPLIERS";
        String txnPerm = isCustomer ? "SALES.CREATE" : "PURCHASE.CREATE";
        boolean canTxn = PermissionService.allowed(txnPerm);
        boolean canEdit = PermissionService.allowed(module + ".EDIT");
        boolean canDelete = PermissionService.allowed(module + ".DELETE");

        createTxn.setVisible(canTxn);
        createTxn.setDisable(!canTxn || party == null || !party.isActive());
        edit.setVisible(canEdit);
        edit.setDisable(!canEdit || party == null);
        delete.setVisible(canDelete);
        delete.setDisable(!canDelete || party == null);

        boolean active = party == null || party.isActive();
        String toggleLabel = active ? "Mark Inactive" : "Mark Active";
        String toggleSemantic = active ? "cancel" : "complete";
        toggleActiveItem.setText(toggleLabel);
        toggleActiveItem.getProperties().put("erp.icon.semantic", toggleSemantic);
        toggleActiveItem.setGraphic(IconFactory.compactIcon(toggleSemantic, 16));
        toggleActiveItem.setVisible(canEdit);
        toggleActiveItem.setDisable(!canEdit || party == null);

        if (redecorate != null) redecorate.run();
    }

    private void viewForRow(TableCell<Party, Void> cell) {
        int index = cell.getIndex();
        if (index < 0 || index >= tableParties.getItems().size()) return;
        Party party = tableParties.getItems().get(index);
        tableParties.getSelectionModel().select(party);
        tableParties.scrollTo(party);
        showDetails(party);
    }

    private void runForRow(TableCell<Party, Void> cell, boolean delete) {
        int index = cell.getIndex();
        if (index < 0 || index >= tableParties.getItems().size()) return;
        Party party = tableParties.getItems().get(index);
        tableParties.getSelectionModel().select(party);
        tableParties.scrollTo(party);
        if (delete) deleteParty(); else editParty();
    }

    /** Standard register contract: row click views details; editing is always explicit. */
    private void configureTableInteractions() {
        tableParties.setRowFactory(table -> {
            TableRow<Party> row = new TableRow<>();
            MenuItem view = new MenuItem("View " + displayName(), IconFactory.compactIcon("view",15));
            MenuItem createTxn = new MenuItem("CUSTOMER".equalsIgnoreCase(partyType()) ? "New Sale" : "New Purchase",
                    IconFactory.compactIcon("CUSTOMER".equalsIgnoreCase(partyType()) ? "sale" : "purchase", 15));
            MenuItem edit = new MenuItem("Edit " + displayName(), IconFactory.compactIcon("edit",15));
            MenuItem toggleActiveItem = new MenuItem("Mark Inactive", IconFactory.compactIcon("cancel", 15));
            MenuItem delete = new MenuItem("Delete " + displayName(), IconFactory.compactIcon("delete",15));
            delete.getStyleClass().add("danger-menu-item");
            ContextMenu menu = new ContextMenu(view, createTxn, edit, toggleActiveItem, new SeparatorMenuItem(), delete);
            IconFactory.decorateActionMenu(menu);
            view.setOnAction(event -> { selectRow(row); showDetails(row.getItem()); });
            createTxn.setOnAction(event -> { selectRow(row); openNewTransactionForParty(row.getItem()); });
            edit.setOnAction(event -> { selectRow(row); editParty(); });
            toggleActiveItem.setOnAction(event -> { selectRow(row); togglePartyActive(row.getItem()); });
            delete.setOnAction(event -> { selectRow(row); deleteParty(); });

            row.setOnContextMenuRequested(event -> {
                if (row.isEmpty()) { menu.hide(); return; }
                Party rowParty = row.getItem();
                refreshPartyMenuState(rowParty, createTxn, edit, toggleActiveItem, delete, () -> IconFactory.decorateActionMenu(menu));
                selectRow(row);
                ThemeManager.applyToPopup(menu, row);
                menu.show(row, event.getScreenX(), event.getScreenY());
                event.consume();
            });
            row.setOnMouseClicked(event -> {
                if (row.isEmpty() || event.getButton() != MouseButton.PRIMARY || event.getClickCount() != 1
                        || RegisterUiSupport.isInteractiveTableTarget(event.getPickResult().getIntersectedNode(), row)) return;
                selectRow(row);
                event.consume();
            });
            return row;
        });
    }

    private void installDetailDrawer() {
        detailDrawer = new RegisterDetailDrawer();
        detailDrawer.setCloseAction(this::closeDetails);
        detailDrawer.attachBesideTable(tableParties);
        OperationalUiSupport.installEscapeClose(tableParties, detailDrawer::isOpen, this::closeDetails);
    }

    private void showDetails(Party party) {
        if (party == null) return;
        tableParties.getSelectionModel().select(party);
        Optional<Party> result = PartyDialog.showView(tableParties, partyType(), party);
        if (result.isPresent()) {
            load(result.get().getPartyCode());
        }
    }

    private void closeDetails() {
        detailParty = null;
        if (detailDrawer != null) detailDrawer.hideDrawer();
        tableParties.getSelectionModel().clearSelection();
    }

    private void selectRow(TableRow<Party> row) {
        tableParties.getSelectionModel().select(row.getItem());
        tableParties.requestFocus();
    }

    @FXML
    protected void newParty() {
        String module = "CUSTOMER".equalsIgnoreCase(partyType()) ? "CUSTOMERS" : "SUPPLIERS";
        if (!PermissionService.allowed(module + ".CREATE")) {
            AppDialogService.warning(tableParties, "Permission Denied", "Action Not Allowed", "You do not have permission to create " + displayName().toLowerCase() + "s.");
            return;
        }
        open(null);
    }

    @FXML
    protected void editParty() {
        String module = "CUSTOMER".equalsIgnoreCase(partyType()) ? "CUSTOMERS" : "SUPPLIERS";
        if (!PermissionService.allowed(module + ".EDIT")) {
            AppDialogService.warning(tableParties, "Permission Denied", "Action Not Allowed", "You do not have permission to edit " + displayName().toLowerCase() + "s.");
            return;
        }
        Party party = tableParties.getSelectionModel().getSelectedItem();
        if (party == null) {
            warning("Select a " + displayName().toLowerCase() + " to edit.");
            return;
        }
        open(party);
    }


    @FXML
    protected void deleteParty() {
        String module = "CUSTOMER".equalsIgnoreCase(partyType()) ? "CUSTOMERS" : "SUPPLIERS";
        if (!PermissionService.allowed(module + ".DELETE")) {
            AppDialogService.warning(tableParties, "Permission Denied", "Action Not Allowed", "You do not have permission to delete " + displayName().toLowerCase() + "s.");
            return;
        }
        Party party = tableParties.getSelectionModel().getSelectedItem();
        if (party == null) {
            warning("Select a " + displayName().toLowerCase() + " to delete.");
            return;
        }
        boolean confirmed = AppDialogService.destructive(
                tableParties,
                "Delete " + displayName(),
                "Delete '" + party.getName() + "'?",
                "This action cannot be undone. All linked transactions and party history will be archived.",
                "Delete " + displayName()
        );
        if (!confirmed) return;
        if (tableParties != null) tableParties.setDisable(true);
        UiTaskExecutor.submitAction(
                "party-delete-" + party.getId(),
                () -> { service.delete(party); return null; },
                ignored -> {
                    if (tableParties != null) tableParties.setDisable(false);
                    NotificationService.createNotification(
                        displayName() + " deleted",
                        party.getPartyCode() + " - " + party.getName(),
                        "WARN",
                        partyType().equals("CUSTOMER") ? "/fxml/pages/Customer.fxml" : "/fxml/pages/Suppliers.fxml",
                        party.getPartyCode());
                    org.example.util.AppDialogService.success(tableParties, displayName() + " deleted",
                        party.getPartyCode() + " - " + party.getName() + " was deleted successfully.");
                    load();
                },
                failure -> {
                    if (tableParties != null) tableParties.setDisable(false);
                    warning(message(failure));
                }
        );
    }

    @FXML
    protected void refresh() {
        if (btnRefresh != null) {
            partyRefreshFinish = org.example.util.OperationalUiSupport.beginRefresh(btnRefresh, "Refreshing " + displayName().toLowerCase(Locale.ROOT) + "s…");
        } else {
            javafx.scene.layout.StackPane host = org.example.util.LoadingOverlayHelper.findHost(tableParties);
            if (host != null) org.example.util.LoadingOverlayHelper.show(host, "Refreshing " + displayName().toLowerCase(Locale.ROOT) + "s…");
        }
        load();
    }

    /** Opens the shared import workspace with Customer or Supplier preselected. */
    @FXML
    protected void importParties() {
        String importPerm = "CUSTOMER".equalsIgnoreCase(partyType()) ? "IMPORT.CUSTOMERS" : "IMPORT.SUPPLIERS";
        if (!PermissionService.allowed(importPerm)) {
            AppDialogService.warning(tableParties, "Permission Denied", "Action Not Allowed", "You do not have permission to import " + displayName().toLowerCase() + "s.");
            return;
        }
        ImportScreenContext.select(partyType().equals("CUSTOMER") ? "Customer" : "Supplier");
        NavigationManager.getInstance().loadPage("/fxml/pages/Import.fxml");
    }

    private void open(Party party) {
        try {
            boolean isNew = party == null;
            Optional<Party> result = PartyDialog.show(tableParties, partyType(), party);
            if (result.isEmpty()) {
                load();
            } else {
                Party saved = result.get();
                load(saved.getPartyCode());
                javafx.application.Platform.runLater(() -> {
                    org.example.util.AppDialogService.success(
                        tableParties,
                        displayName() + (isNew ? " Created" : " Updated") + " Successfully",
                        saved.getPartyCode() + " — " + saved.getName()
                    );
                });
            }
        } catch (Exception exception) {
            error("Could not open the dialog: " + exception.getMessage());
        }
    }

    private void load() {
        load(null);
    }

    private void load(String selectPartyCode) {
        org.example.util.OperationalUiSupport.showLoading(tableParties, "Loading " + displayName().toLowerCase(Locale.ROOT) + "s…");
        UiTaskExecutor.submitLatest(
            "party-master-load-" + partyType().toLowerCase(Locale.ROOT),
            () -> service.getByType(partyType()),
            loaded -> {
                if (partyRefreshFinish != null) { partyRefreshFinish.run(); partyRefreshFinish = null; }
                else {
                    javafx.scene.layout.StackPane host = org.example.util.LoadingOverlayHelper.findHost(tableParties);
                    if (host != null) org.example.util.LoadingOverlayHelper.hide(host);
                }
                List<Party> all = loaded == null ? List.of() : List.copyOf(loaded);
                cachedParties.clear();
                cachedParties.addAll(all);
                applyLocalFilter();
                if(lblKpiTotal!=null)lblKpiTotal.setText(String.valueOf(all.size()));
                if(lblKpiActive!=null)lblKpiActive.setText(String.valueOf(all.stream().filter(Party::isActive).count()));
                long withGst = all.stream().filter(p -> p.getGstin() != null && !p.getGstin().isBlank()).count();
                long enquiryCount = all.stream().filter(Party::isEnquiryOnly).count();
                long missingGst = all.size() - withGst;
                if(lblKpiGst!=null)lblKpiGst.setText(String.valueOf(withGst));
                if(lblKpiGstNote!=null) {
                    lblKpiGstNote.setText(missingGst == 0 ? "All GSTIN verified"
                            : missingGst + " missing GSTIN" + (enquiryCount > 0 ? " (" + enquiryCount + " enquiry)" : ""));
                }
                if(lblKpiBalance!=null)lblKpiBalance.setText(String.format(Locale.ENGLISH,"₹ %,.2f",all.stream().mapToDouble(Party::getOpeningBalance).sum()));
                if (selectPartyCode != null && !selectPartyCode.isBlank()) selectSavedParty(selectPartyCode);
            },
            failure -> {
                if (partyRefreshFinish != null) { partyRefreshFinish.run(); partyRefreshFinish = null; }
                else {
                    javafx.scene.layout.StackPane host = org.example.util.LoadingOverlayHelper.findHost(tableParties);
                    if (host != null) org.example.util.LoadingOverlayHelper.hide(host);
                }
                if (!org.example.api.ApiSession.isEstablished()) return;
                org.example.util.OperationalUiSupport.showError(tableParties, displayName() + " master could not load", failure);
                error("Could not load " + displayName().toLowerCase(Locale.ROOT) + "s: " + message(failure));
            }
        );
    }

    private int getPageSize() {
        return cmbPageSize != null && cmbPageSize.getValue() != null ? cmbPageSize.getValue() : 50;
    }

    private void renderPagedParties() {
        int total = filteredParties.size();
        int pageSize = getPageSize();
        int totalPages = (int) Math.ceil((double) total / pageSize);
        if (totalPages <= 0) totalPages = 1;
        if (currentPage >= totalPages) currentPage = Math.max(0, totalPages - 1);
        if (currentPage < 0) currentPage = 0;

        int fromIndex = total == 0 ? 0 : currentPage * pageSize;
        int toIndex = Math.min(fromIndex + pageSize, total);
        tableParties.getItems().setAll(total == 0 ? List.of() : filteredParties.subList(fromIndex, toIndex));

        if (total == 0) {
            org.example.util.OperationalUiSupport.showEmpty(tableParties,
                "No " + displayName().toLowerCase(Locale.ROOT) + "s found",
                "Add a " + displayName().toLowerCase(Locale.ROOT) + " or update the current search.");
        }

        if (lblRecordCount != null) {
            lblRecordCount.setText(total == 0 ? "Showing 0 " + displayName().toLowerCase(Locale.ROOT) + "s"
                : "Showing " + (fromIndex + 1) + " to " + toIndex + " of " + total + " " + displayName().toLowerCase(Locale.ROOT) + "s");
        }
        if (lblPage != null) {
            lblPage.setText("Page " + (total == 0 ? 0 : (currentPage + 1)) + " of " + (total == 0 ? 0 : totalPages));
        }
        if (btnPrevPage != null) {
            btnPrevPage.setDisable(currentPage <= 0);
        }
        if (btnNextPage != null) {
            btnNextPage.setDisable(currentPage >= totalPages - 1 || total == 0);
        }
    }

    @FXML protected void previousPage() {
        if (currentPage > 0) {
            currentPage--;
            renderPagedParties();
        }
    }

    @FXML protected void nextPage() {
        int totalPages = (int) Math.ceil((double) filteredParties.size() / getPageSize());
        if (currentPage < totalPages - 1) {
            currentPage++;
            renderPagedParties();
        }
    }

    private void selectSavedParty(String partyCode) {
        if (partyCode == null || partyCode.isBlank()) return;
        int index = -1;
        for (int i = 0; i < filteredParties.size(); i++) {
            if (partyCode.equalsIgnoreCase(filteredParties.get(i).getPartyCode())) {
                index = i;
                break;
            }
        }
        if (index < 0) {
            txtSearch.clear();
            applyLocalFilter();
            for (int i = 0; i < filteredParties.size(); i++) {
                if (partyCode.equalsIgnoreCase(filteredParties.get(i).getPartyCode())) {
                    index = i;
                    break;
                }
            }
        }
        if (index >= 0) {
            currentPage = index / getPageSize();
            renderPagedParties();
            Party match = filteredParties.get(index);
            tableParties.getSelectionModel().select(match);
            tableParties.scrollTo(match);
        }
    }

    /** Filters the cached customer/supplier master without a network request per key press. */
    private void applyLocalFilter() {
        String query = txtSearch.getText() == null ? "" : txtSearch.getText().trim().toLowerCase(Locale.ROOT);
        boolean onlyMissingOrEnquiry = chkEnquiryOnlyFilter != null && chkEnquiryOnlyFilter.isSelected();
        filteredParties.clear();
        filteredParties.addAll(cachedParties.stream().filter(p -> (!onlyMissingOrEnquiry
                || p.isEnquiryOnly()
                || p.getGstin() == null
                || p.getGstin().isBlank()) && (query.isEmpty()
            || (p.getPartyCode()!=null && p.getPartyCode().toLowerCase(Locale.ROOT).contains(query))
            || (p.getName()!=null && p.getName().toLowerCase(Locale.ROOT).contains(query))
            || (p.getPhone() != null && p.getPhone().toLowerCase(Locale.ROOT).contains(query))
            || (p.getEmail()!=null && p.getEmail().toLowerCase(Locale.ROOT).contains(query))
            || (p.getGstin()!=null && p.getGstin().toLowerCase(Locale.ROOT).contains(query)))).toList());
        currentPage = 0;
        renderPagedParties();
    }

    private String message(Throwable failure) { return failure == null ? "Unknown error" : (failure.getMessage() == null || failure.getMessage().isBlank() ? failure.toString() : failure.getMessage()); }

    private void warning(String message) {
        Alert alert = new OwnedAlert(Alert.AlertType.WARNING, message);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    private void error(String message) {
        Alert alert = new OwnedAlert(Alert.AlertType.ERROR, message);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    @FXML
    protected void exportparties() {
        org.example.service.PermissionService.require("CUSTOMER".equalsIgnoreCase(partyType()) ? "CUSTOMERS.EXPORT" : "SUPPLIERS.EXPORT", "Export " + displayName() + "s");
        File file = ExportFeedbackManager.resolveWorkspaceExportFile(displayName() + "s", displayName() + "_Master", "xlsx");
        if (!ExportFeedbackManager.checkFileWriteable(tableParties, file)) return;
        Path path = file.toPath();

        try {
            // Reuse ItemSpreadsheetService for writing Excel
            ItemSpreadsheetService spreadsheetService = new ItemSpreadsheetService();
            List<Party> parties = service.getByType(partyType());
            spreadsheetService.exportparties(parties, path);

            ExportFeedbackManager.notifyExportSuccess(tableParties, file,
                displayName() + " Master Export", parties != null ? parties.size() : -1);
        } catch (Exception ex) {
            error("Could not export the workbook: " + ex.getMessage());
        }
    }

    @Override
    public void onScreenShown(boolean reusedFromCache) {
        LinkedRecordContext.Target target = LinkedRecordContext.consume(partyType());
        if (target == null && "CUSTOMER".equalsIgnoreCase(partyType())) {
            target = LinkedRecordContext.consume("CUSTOMER");
        }
        if (target == null && "SUPPLIER".equalsIgnoreCase(partyType())) {
            target = LinkedRecordContext.consume("SUPPLIER");
        }
        if (target != null && target.documentNo() != null && !target.documentNo().isBlank()) {
            txtSearch.setText(target.documentNo().trim());
            applyLocalFilter();
        }
    }

    @Override
    public void onScreenHidden() {
        if (tableParties != null) {
            tableParties.getSelectionModel().clearSelection();
        }
    }
}
