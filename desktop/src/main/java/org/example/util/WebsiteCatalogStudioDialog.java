package org.example.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import org.example.api.ApiRuntime;
import org.example.api.admin.AdminApiClient;
import org.example.config.ConfigManager;
import org.example.model.Item;
import org.example.service.ItemService;

import java.awt.Desktop;
import java.io.File;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;

/**
 * Native JavaFX 25 4-Tab Website Showcase & Catalog Studio for managing Jasvi-UserView
 * live via PostgreSQL/Spring Boot endpoints without code edits or Git pushes.
 *
 * <p>Tabs:
 * 1. Products & Categories (CRUD, Item Master import, photos/CAD uploads, specs/BOM/dimensions)
 * 2. Hero 3D Slider (Split Navy slide CRUD, chips, CTAs, stats, cutout uploads)
 * 3. Company & Contacts (phones, emails, Ahmedabad office/factory addresses & Maps URLs)
 * 4. Logo, Identity & Social Links (custom brand logo, favicon, titles, LinkedIn & social icons)</p>
 */
public final class WebsiteCatalogStudioDialog {

    private static final ObjectMapper JSON = ApiRuntime.JSON;

    private final Node ownerNode;
    private final AdminApiClient adminApi;
    private final ItemService itemService;

    private Dialog<ButtonType> dialog;
    private VBox rootContent;
    private ObjectNode rootNode;
    private boolean dirty = false;
    private boolean syncingUi = false;
    private boolean remoteLoadFailed = false;
    private boolean embeddedMode = false;
    private String lastAutoSlugSource = "";

    public record EmbeddedStudio(
            VBox panel,
            Runnable publishAction,
            Runnable reloadAction,
            java.util.function.BooleanSupplier dirtySupplier
    ) {}

    // Header / KPI controls
    private Label lblTargetEnv;
    private Label lblKpiProducts;
    private Label lblKpiSlides;
    private Label lblKpiMedia;
    private Label lblKpiSync;
    private Label lblProdLiveCount;
    private Label lblProdHiddenCount;
    private Label lblProdCategoryCount;
    private Label lblSlideLiveCount;
    private Label lblSlideHiddenCount;

    // Tab 1: Products & Categories
    private final ObservableList<ObjectNode> productItems = FXCollections.observableArrayList();
    private FilteredList<ObjectNode> filteredProducts;
    private ListView<ObjectNode> lstProducts;
    private ObjectNode selectedProduct;
    private TextField txtProdSearch;
    private CheckBox chkProdActive;
    private CheckBox chkProdFlagship;
    private TextField txtProdName;
    private TextField txtProdSlug;
    private ComboBox<String> cmbProdCategory;
    private TextField txtProdSubtitle;
    private TextField txtProdSizeRange;
    private TextField txtProdStandardsBadge;
    private TextField txtProdClasses;
    private TextField txtProdMaterials;
    private TextField txtProdEnds;
    private TextArea txtProdSummary;
    private TextField txtProdApplications;
    private TextArea txtProdFeatures;
    private TextField txtProdImage;
    private Label lblProdGallerySummary;
    private Label lblProdEditorStatus;

    // Tab 2: Hero Slider
    private final ObservableList<ObjectNode> slideItems = FXCollections.observableArrayList();
    private ListView<ObjectNode> lstSlides;
    private ObjectNode selectedSlide;
    private CheckBox chkSlideActive;
    private TextField txtSlideTabLabel;
    private ComboBox<String> cmbSlideTheme;
    private TextField txtSlideChipTop;
    private TextField txtSlideChipBottom;
    private TextField txtSlideBadge;
    private TextField txtSlideTitle;
    private TextArea txtSlideSubtitle;
    private TextField txtSlideCta1Text;
    private TextField txtSlideCta1Link;
    private TextField txtSlideCta2Text;
    private TextField txtSlideCta2Link;
    private TextField txtSlideImage;
    private final TextField[] txtStatLabel = new TextField[3];
    private final TextField[] txtStatValue = new TextField[3];

    // Tab 3: Company & Contacts
    private TextField txtPhoneDisplay;
    private TextField txtPhoneRaw;
    private TextField txtPhone2Display;
    private TextField txtPhone2Raw;
    private TextField txtEmail;
    private TextField txtEmail2;
    private TextField txtOfficeAddress;
    private TextField txtOfficeMapUrl;
    private TextField txtFactoryAddress;
    private TextField txtFactoryMapUrl;
    private TextField txtMapEmbedUrl;

    // Tab 4: Logo, Identity & Social Links
    private TextField txtBrandLogoUrl;
    private ImageView imgLogoPreview;
    private Label lblLogoStatus;
    private TextField txtFaviconUrl;
    private TextField txtCompanyName;
    private TextField txtIsoBadge;
    private TextField txtHeroSlogan;
    private TextField txtTagline;
    private TextField txtWebsiteUrl;
    private TextField txtCopyrightYear;
    private TextArea txtFooterSummary;
    private CheckBox chkLinkedinEnabled;
    private TextField txtLinkedinUrl;
    private CheckBox chkDirectInquiryEnabled;
    private TextField txtDirectInquiryLabel;
    private TextField txtYoutubeUrl;
    private TextField txtInstagramUrl;
    private TextField txtFacebookUrl;
    private TextField txtIndiamartUrl;

    private WebsiteCatalogStudioDialog(Node ownerNode, AdminApiClient adminApi, ItemService itemService) {
        this.ownerNode = ownerNode;
        this.adminApi = adminApi != null ? adminApi : new AdminApiClient();
        this.itemService = itemService != null ? itemService : new ItemService();
        this.rootNode = ensureValidSchema(null);
    }

    public static void show(Node ownerNode) {
        new WebsiteCatalogStudioDialog(ownerNode, new AdminApiClient(), new ItemService()).open();
    }

    public static EmbeddedStudio createEmbeddedPanel(Node ownerNode) {
        WebsiteCatalogStudioDialog studio = new WebsiteCatalogStudioDialog(ownerNode, new AdminApiClient(), new ItemService());
        VBox panel = studio.buildStudioContent(true);
        studio.loadRemoteShowcaseAsync();
        return new EmbeddedStudio(panel, studio::publishShowcaseAsync, studio::loadRemoteShowcaseAsync, () -> studio.dirty);
    }

    public static String resolvePublicPreviewUrl() {
        String apiBase = safe(ConfigManager.getDataApiBaseUrl()).toLowerCase(Locale.ROOT);
        if (apiBase.contains("-uat") || apiBase.contains("uat.")) {
            return "https://web-uat.jasviindustries.in/index.html";
        }
        if (apiBase.contains("api.jasviindustries.in") || apiBase.contains("erp.jasviindustries.in")) {
            return "https://jasviindustries.in/index.html";
        }
        return "https://web-uat.jasviindustries.in/index.html";
    }

    public static String describeTargetEnvironment() {
        String apiBase = safe(ConfigManager.getDataApiBaseUrl());
        String lower = apiBase.toLowerCase(Locale.ROOT);
        if (lower.contains("-uat") || lower.contains("uat.")) {
            return "Target: UAT Cloud (api-uat -> web-uat.jasviindustries.in)";
        }
        if (lower.contains("jasviindustries.in")) {
            return "Target: PROD Cloud (api -> jasviindustries.in)";
        }
        return "Target: Local Dev (" + (apiBase.isBlank() ? "http://127.0.0.1:58080" : apiBase) + ")";
    }

    private void open() {
        var shell = DocumentInspectionScaffold.createShell(
                ownerNode,
                "Website Catalog & UserView Publisher",
                "website-catalog-studio-dialog"
        );
        this.dialog = shell.dialog();

        VBox content = buildStudioContent(false);
        shell.host().getChildren().setAll(content);

        loadRemoteShowcaseAsync();
        dialog.showAndWait();
    }

    private VBox buildStudioContent(boolean embedded) {
        this.embeddedMode = embedded;
        TabPane tabs = buildStudioTabPane();
        tabs.setMinHeight(embedded ? Region.USE_PREF_SIZE : 480);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        VBox content = new VBox(10);
        content.setPadding(embedded ? new Insets(4, 2, 8, 2) : new Insets(12, 16, 14, 16));
        content.getStyleClass().add("settings-section-container");
        content.getChildren().addAll(
                buildTopActionStrip(),
                buildKpiStrip(),
                tabs
        );
        installAllStudioFocusChains();
        this.rootContent = content;
        return content;
    }

    private Node dialogHostNode() {
        if (dialog != null && dialog.getDialogPane() != null) {
            return dialog.getDialogPane();
        }
        return rootContent != null ? rootContent : ownerNode;
    }

    private HBox buildTopActionStrip() {
        lblTargetEnv = new Label(describeTargetEnvironment());
        lblTargetEnv.getStyleClass().addAll("record-count-pill", "erp-semantic-indigo");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button btnImportItem = actionButton("Import from Item Master", "import", "approved-secondary-button", this::openItemMasterPicker);
        Button btnReload = actionButton("Reload", "refresh", "approved-secondary-button", this::reloadShowcaseFromToolbar);
        Button btnPreview = actionButton("Preview Website", "view", "approved-indigo-button", this::openPreviewWebsite);
        Button btnPublish = actionButton("Publish Live Now", "publish", "approved-primary-button", this::publishShowcaseAsync);
        for (Button b : List.of(btnImportItem, btnReload, btnPreview, btnPublish)) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }

        HBox bar = new HBox(10, lblTargetEnv, spacer, btnImportItem, btnReload, btnPreview, btnPublish);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().addAll("filter-surface", "approved-toolbar");
        return bar;
    }

    private HBox buildKpiStrip() {
        lblKpiProducts = new Label("0 Active");
        lblKpiSlides = new Label("0 Slides");
        lblKpiMedia = new Label("0 Assets");
        lblKpiSync = new Label("Loading...");

        HBox row = new HBox(12,
                kpiCard("Published Products", lblKpiProducts, "Active UserView lines", "kpi-blue", "item"),
                kpiCard("Hero 3D Slides", lblKpiSlides, "Split Navy showcase", "kpi-purple", "showcase"),
                kpiCard("Linked Media", lblKpiMedia, "Photos, CAD & logo", "kpi-orange", "attachment"),
                kpiCard("Website Sync", lblKpiSync, "/api/public/showcase", "kpi-green", "cloud")
        );
        row.getStyleClass().addAll("standard-kpi-row", "erp-kpi-section");
        return row;
    }

    private HBox kpiCard(String title, Label valueLabel, String note, String kpiClass, String iconSemantic) {
        StackPane iconBox = new StackPane(IconFactory.compactIcon(iconSemantic, 22));
        iconBox.getStyleClass().add("standard-kpi-icon");

        Label lblTitle = new Label(title);
        lblTitle.getStyleClass().add("metric-label");
        lblTitle.setWrapText(true);

        valueLabel.getStyleClass().add("metric-value");

        Label lblNote = new Label(note);
        lblNote.getStyleClass().add("metric-note");
        lblNote.setWrapText(true);

        VBox textCol = new VBox(3, lblTitle, valueLabel, lblNote);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        HBox card = new HBox(12, iconBox, textCol);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setMinWidth(0);
        card.getStyleClass().addAll("standard-kpi-card", kpiClass);
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    private TabPane buildStudioTabPane() {
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getStyleClass().addAll("erp-inspection-tabs", "approved-tab-pane");
        VBox.setVgrow(tabs, Priority.ALWAYS);

        Tab tProducts = new Tab("1. Products & Categories", buildProductsTab());
        Tab tHero = new Tab("2. Hero 3D Slider", buildHeroTab());
        Tab tCompany = new Tab("3. Company & Contacts", buildCompanyTab());
        Tab tBrand = new Tab("4. Logo, Identity & Social Links", buildBrandSocialTab());

        tabs.getTabs().addAll(tProducts, tHero, tCompany, tBrand);
        return tabs;
    }

    /* =========================================================================
       TAB 1: PRODUCTS & CATEGORIES
       ========================================================================= */
    private Node buildProductsTab() {
        txtProdSearch = new TextField();
        txtProdSearch.setPromptText("Search products or divisions...");
        txtProdSearch.getStyleClass().addAll("entity-search", "approved-input");
        HBox.setHgrow(txtProdSearch, Priority.ALWAYS);

        Button btnNewProd = actionButton("New", "add", "approved-primary-button", this::addBlankProduct);
        HBox searchRow = new HBox(8, txtProdSearch, btnNewProd);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        filteredProducts = new FilteredList<>(productItems, p -> true);
        txtProdSearch.textProperty().addListener((obs, o, n) -> {
            String q = safe(n).toLowerCase(Locale.ROOT);
            filteredProducts.setPredicate(p -> q.isBlank()
                    || textOf(p, "name").toLowerCase(Locale.ROOT).contains(q)
                    || textOf(p, "category").toLowerCase(Locale.ROOT).contains(q)
                    || textOf(p, "standardsBadge").toLowerCase(Locale.ROOT).contains(q));
        });

        lstProducts = new ListView<>(filteredProducts);
        lstProducts.getStyleClass().addAll("approved-list-view", "catalog-studio-list");
        VBox.setVgrow(lstProducts, Priority.ALWAYS);
        lstProducts.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(ObjectNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    boolean active = !item.has("active") || item.path("active").asBoolean(true);
                    int idx = productItems.indexOf(item) + 1;
                    Label name = new Label(String.format(Locale.ROOT, "#%02d  %s", Math.max(1, idx), textOf(item, "name")));
                    name.getStyleClass().add("bold-label");
                    HBox.setHgrow(name, Priority.ALWAYS);
                    Label statusPill = new Label(active ? "LIVE" : "HIDDEN");
                    statusPill.getStyleClass().addAll("status-pill", active ? "status-positive" : "status-warning");
                    HBox topRow = new HBox(8, name, statusPill);
                    topRow.setAlignment(Pos.CENTER_LEFT);
                    Label sub = new Label(textOf(item, "category", "valves"));
                    sub.getStyleClass().add("muted-text");
                    setGraphic(new VBox(3, topRow, sub));
                    setText(null);
                }
            }
        });
        lstProducts.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> selectProduct(n));

        lblProdLiveCount = new Label("0 Live");
        lblProdLiveCount.getStyleClass().addAll("status-pill", "status-positive");
        lblProdHiddenCount = new Label("0 Hidden");
        lblProdHiddenCount.getStyleClass().addAll("status-pill", "status-warning");
        lblProdCategoryCount = new Label("0 Divisions");
        lblProdCategoryCount.getStyleClass().addAll("status-pill", "status-info");
        FlowPane prodCountBar = new FlowPane(6, 6, lblProdLiveCount, lblProdHiddenCount, lblProdCategoryCount);

        Button btnUp = actionButton("Up", "previous", "approved-secondary-button", () -> moveSelectedItem(productItems, lstProducts, -1, this::syncProductsArrayFromList));
        Button btnDown = actionButton("Down", "next", "approved-secondary-button", () -> moveSelectedItem(productItems, lstProducts, 1, this::syncProductsArrayFromList));
        Button btnDel = actionButton("Delete", "delete", "danger-button", this::deleteSelectedProduct);
        Button btnCats = actionButton("Categories", "category", "approved-secondary-button", this::openCategoriesDialog);

        FlowPane listActions = new FlowPane(6, 6, btnUp, btnDown, btnDel, btnCats);

        VBox leftPane = new VBox(10, searchRow, prodCountBar, lstProducts, listActions);
        leftPane.setPadding(new Insets(12));
        leftPane.getStyleClass().add("approved-card");
        leftPane.setMinWidth(260);

        // Right Editor
        chkProdActive = new CheckBox("Visible on Website");
        chkProdActive.setTooltip(new Tooltip("Show this product as LIVE on the public website catalog (uncheck to hide without deleting)."));
        chkProdFlagship = new CheckBox("Feature in Home Spotlight");
        chkProdFlagship.setTooltip(new Tooltip("Mark as a flagship/featured product in the showcase catalog metadata."));
        HBox toggleRow = new HBox(18, chkProdActive, chkProdFlagship);
        toggleRow.setAlignment(Pos.CENTER_LEFT);

        txtProdName = new TextField();
        txtProdSlug = new TextField();
        cmbProdCategory = new ComboBox<>();
        cmbProdCategory.setMaxWidth(Double.MAX_VALUE);
        cmbProdCategory.getStyleClass().add("approved-input");
        txtProdSubtitle = new TextField();
        txtProdSizeRange = new TextField();
        txtProdStandardsBadge = new TextField();
        txtProdClasses = new TextField();
        txtProdMaterials = new TextField();
        txtProdEnds = new TextField();
        txtProdApplications = new TextField();
        txtProdSummary = new TextArea();
        txtProdSummary.setWrapText(true);
        txtProdSummary.setPrefRowCount(3);
        txtProdFeatures = new TextArea();
        txtProdFeatures.setWrapText(true);
        txtProdFeatures.setPrefRowCount(4);
        txtProdImage = new TextField();
        lblProdGallerySummary = new Label("Gallery: 0 photos • 0 CAD • 0 BOM rows");
        lblProdGallerySummary.getStyleClass().add("settings-field-hint");

        Button btnUploadMain = actionButton("Upload Photo", "attachment", "approved-indigo-button",
                () -> chooseAndUploadMedia(url -> {
                    txtProdImage.setText(url);
                    commitProductFields();
                    setProdStatus("Uploaded photo linked to product. Click 'Save Product & Publish Live' to publish.", "status-positive");
                }));
        btnUploadMain.setMinWidth(Region.USE_PREF_SIZE);
        HBox.setHgrow(txtProdImage, Priority.ALWAYS);
        HBox imageRow = new HBox(8, txtProdImage, btnUploadMain);
        imageRow.setAlignment(Pos.CENTER_LEFT);

        Button btnManageMedia = actionButton("Manage Photo & CAD Gallery", "view", "approved-secondary-button", this::openProductGalleryDialog);
        Button btnManageTech = actionButton("Edit Standards, BOM & Dimensions", "settings", "approved-secondary-button", this::openProductTechTablesDialog);
        Button btnSaveProdDraft = actionButton("Save Draft", "save", "approved-secondary-button", this::saveCurrentProductDraftAction);
        Button btnSaveProdPublish = actionButton("Save Product & Publish Live", "publish", "approved-primary-button", this::publishShowcaseAsync);
        for (Button b : List.of(btnManageMedia, btnManageTech, btnSaveProdDraft, btnSaveProdPublish)) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }

        lblProdEditorStatus = new Label("Edit fields cleanly using Tab; click Save Product & Publish Live to push updates to website.");
        lblProdEditorStatus.setWrapText(true);
        lblProdEditorStatus.getStyleClass().add("settings-field-hint");

        FlowPane deepEditors = new FlowPane(8, 8, btnManageMedia, btnManageTech, btnSaveProdDraft, btnSaveProdPublish);
        deepEditors.setAlignment(Pos.CENTER_LEFT);

        GridPane grid = createTwoColFormGrid();
        addFormField(grid, 0, 0, "Product Name", "item", txtProdName);
        addFormField(grid, 1, 0, "URL Slug", "link", txtProdSlug);
        addFormField(grid, 0, 1, "Division / Category", "category", cmbProdCategory);
        addFormField(grid, 1, 1, "Standards Badge", "approve", txtProdStandardsBadge);
        addFormField(grid, 0, 2, "Size Coverage Range", "quantity", txtProdSizeRange);
        addFormField(grid, 1, 2, "Pressure Classes (comma)", "telemetry", txtProdClasses);
        addFormField(grid, 0, 3, "Materials / Alloys (comma)", "module", txtProdMaterials);
        addFormField(grid, 1, 3, "End Connections (comma)", "settings", txtProdEnds);
        addFullRowField(grid, 4, "Subtitle / Series Headline", "document", txtProdSubtitle);
        addFullRowField(grid, 5, "Primary Studio Image URL (/api/public/showcase/media/... or assets/...)", "showcase", imageRow);
        addFullRowField(grid, 6, "Primary Applications", "business", txtProdApplications);
        addFullRowField(grid, 7, "Technical Summary", "notes", txtProdSummary);
        addFullRowField(grid, 8, "Key Highlights (one per line)", "complete", txtProdFeatures);

        wireProductChangeListeners();

        VBox rightFormBody = new VBox(12, toggleRow, grid);
        rightFormBody.setPadding(new Insets(12, 14, 10, 14));
        Region rightBodyHost = wrapFormScrollIfNeeded(rightFormBody);
        VBox.setVgrow(rightBodyHost, Priority.ALWAYS);

        VBox dockedFooter = new VBox(6, new Separator(), lblProdGallerySummary, lblProdEditorStatus, deepEditors);
        dockedFooter.setPadding(new Insets(8, 14, 10, 14));
        dockedFooter.getStyleClass().add("approved-card");

        VBox rightPane = new VBox(0, rightBodyHost, dockedFooter);
        VBox.setVgrow(rightPane, Priority.ALWAYS);

        SplitPane split = new SplitPane(leftPane, rightPane);
        split.setDividerPositions(0.30);
        split.setPadding(new Insets(8, 0, 0, 0));
        return split;
    }

    private void wireProductChangeListeners() {
        chkProdActive.selectedProperty().addListener((o, a, b) -> commitProductFields());
        chkProdFlagship.selectedProperty().addListener((o, a, b) -> commitProductFields());
        cmbProdCategory.valueProperty().addListener((o, a, b) -> commitProductFields());
        for (TextInputControl c : List.of(txtProdName, txtProdSlug, txtProdSubtitle, txtProdSizeRange,
                txtProdStandardsBadge, txtProdClasses, txtProdMaterials, txtProdEnds,
                txtProdApplications, txtProdSummary, txtProdFeatures, txtProdImage)) {
            c.textProperty().addListener((o, a, b) -> commitProductFields());
        }
        txtProdName.textProperty().addListener((o, oldName, newName) -> {
            if (syncingUi || selectedProduct == null) return;
            String curSlug = safe(txtProdSlug.getText());
            String autoPrev = lastAutoSlugSource.isBlank() ? "" : slugify(lastAutoSlugSource);
            if (curSlug.isBlank() || curSlug.matches("new-product-\\d+") || curSlug.equals(autoPrev)) {
                String generated = uniqueSlugFor(slugify(newName), selectedProduct);
                lastAutoSlugSource = safe(newName);
                txtProdSlug.setText(generated);
            }
        });
        txtProdSlug.focusedProperty().addListener((o, had, focused) -> {
            if (!focused && selectedProduct != null) {
                String cleaned = safe(txtProdSlug.getText()).isBlank()
                        ? slugify(txtProdName.getText()) : slugify(txtProdSlug.getText());
                txtProdSlug.setText(uniqueSlugFor(cleaned, selectedProduct));
                commitProductFields();
            }
        });
    }

    /* =========================================================================
       TAB 2: HERO 3D SLIDER
       ========================================================================= */
    private Node buildHeroTab() {
        Button btnAddSlide = actionButton("Add Slide", "add", "approved-primary-button", this::addBlankSlide);
        Button btnSlideUp = actionButton("Up", "previous", "approved-secondary-button", () -> moveSelectedItem(slideItems, lstSlides, -1, this::syncSlidesArrayFromList));
        Button btnSlideDown = actionButton("Down", "next", "approved-secondary-button", () -> moveSelectedItem(slideItems, lstSlides, 1, this::syncSlidesArrayFromList));
        Button btnSlideDel = actionButton("Delete", "delete", "danger-button", this::deleteSelectedSlide);

        lblSlideLiveCount = new Label("0 Live");
        lblSlideLiveCount.getStyleClass().addAll("status-pill", "status-positive");
        lblSlideHiddenCount = new Label("0 Hidden");
        lblSlideHiddenCount.getStyleClass().addAll("status-pill", "status-warning");
        FlowPane slideCountBar = new FlowPane(6, 6, lblSlideLiveCount, lblSlideHiddenCount);

        lstSlides = new ListView<>(slideItems);
        lstSlides.getStyleClass().addAll("approved-list-view", "catalog-studio-list");
        VBox.setVgrow(lstSlides, Priority.ALWAYS);
        lstSlides.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(ObjectNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    boolean active = !item.has("active") || item.path("active").asBoolean(true);
                    int idx = slideItems.indexOf(item) + 1;
                    Label title = new Label(String.format(Locale.ROOT, "#%02d  %s", Math.max(1, idx), textOf(item, "tabLabel")));
                    title.getStyleClass().add("bold-label");
                    HBox.setHgrow(title, Priority.ALWAYS);
                    Label statusPill = new Label(active ? "LIVE" : "HIDDEN");
                    statusPill.getStyleClass().addAll("status-pill", active ? "status-positive" : "status-warning");
                    HBox topRow = new HBox(8, title, statusPill);
                    topRow.setAlignment(Pos.CENTER_LEFT);
                    Label sub = new Label(textOf(item, "title"));
                    sub.getStyleClass().add("muted-text");
                    setGraphic(new VBox(3, topRow, sub));
                    setText(null);
                }
            }
        });
        lstSlides.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> selectSlide(b));

        VBox left = new VBox(10, slideCountBar, lstSlides, new FlowPane(6, 6, btnAddSlide, btnSlideUp, btnSlideDown, btnSlideDel));
        left.setPadding(new Insets(12));
        left.getStyleClass().add("approved-card");
        left.setMinWidth(250);

        chkSlideActive = new CheckBox("Slide Enabled on Home Showcase");
        txtSlideTabLabel = new TextField();
        cmbSlideTheme = new ComboBox<>(FXCollections.observableArrayList(productCategoryIds()));
        cmbSlideTheme.setMaxWidth(Double.MAX_VALUE);
        cmbSlideTheme.getStyleClass().add("approved-input");
        txtSlideChipTop = new TextField();
        txtSlideChipBottom = new TextField();
        txtSlideBadge = new TextField();
        txtSlideTitle = new TextField();
        txtSlideSubtitle = new TextArea();
        txtSlideSubtitle.setWrapText(true);
        txtSlideSubtitle.setPrefRowCount(3);
        txtSlideCta1Text = new TextField();
        txtSlideCta1Link = new TextField();
        txtSlideCta2Text = new TextField();
        txtSlideCta2Link = new TextField();
        txtSlideImage = new TextField();
        HBox.setHgrow(txtSlideImage, Priority.ALWAYS);
        Button btnUploadSlideImg = actionButton("Upload Cutout", "attachment", "approved-indigo-button",
                () -> chooseAndUploadMedia(url -> {
                    txtSlideImage.setText(url);
                    commitSlideFields();
                }));
        HBox slideImgRow = new HBox(8, txtSlideImage, btnUploadSlideImg);

        GridPane grid = createTwoColFormGrid();
        addFormField(grid, 0, 0, "Bottom Dock Tab Label (e.g. 01 Valves)", "showcase", txtSlideTabLabel);
        addFormField(grid, 1, 0, "Division Theme", "category", cmbSlideTheme);
        addFormField(grid, 0, 1, "Top Floating Chip", "approve", txtSlideChipTop);
        addFormField(grid, 1, 1, "Bottom Floating Chip", "approve", txtSlideChipBottom);
        addFullRowField(grid, 2, "Top Navy Pill Badge", "status", txtSlideBadge);
        addFullRowField(grid, 3, "Hero Slide Headline", "document", txtSlideTitle);
        addFullRowField(grid, 4, "Hero Description Paragraph", "notes", txtSlideSubtitle);
        addFormField(grid, 0, 5, "Primary Button Label", "complete", txtSlideCta1Text);
        addFormField(grid, 1, 5, "Primary Button URL", "link", txtSlideCta1Link);
        addFormField(grid, 0, 6, "Secondary Button Label", "view", txtSlideCta2Text);
        addFormField(grid, 1, 6, "Secondary Button URL", "link", txtSlideCta2Link);
        addFullRowField(grid, 7, "Hero Cutout Product Photo URL", "showcase", slideImgRow);

        for (int i = 0; i < 3; i++) {
            txtStatLabel[i] = new TextField();
            txtStatValue[i] = new TextField();
            addFormField(grid, 0, 8 + i, "KPI " + (i + 1) + " Label", "telemetry", txtStatLabel[i]);
            addFormField(grid, 1, 8 + i, "KPI " + (i + 1) + " Value", "amount", txtStatValue[i]);
        }

        wireSlideChangeListeners();

        VBox rightContent = new VBox(12, chkSlideActive, grid);
        rightContent.setPadding(new Insets(14));
        SplitPane split = new SplitPane(left, wrapFormScrollIfNeeded(rightContent));
        split.setDividerPositions(0.30);
        split.setPadding(new Insets(10, 0, 0, 0));
        return split;
    }

    private void wireSlideChangeListeners() {
        chkSlideActive.selectedProperty().addListener((o, a, b) -> commitSlideFields());
        cmbSlideTheme.valueProperty().addListener((o, a, b) -> commitSlideFields());
        List<TextInputControl> controls = new ArrayList<>(List.of(
                txtSlideTabLabel, txtSlideChipTop, txtSlideChipBottom, txtSlideBadge,
                txtSlideTitle, txtSlideSubtitle, txtSlideCta1Text, txtSlideCta1Link,
                txtSlideCta2Text, txtSlideCta2Link, txtSlideImage));
        controls.addAll(Arrays.asList(txtStatLabel));
        controls.addAll(Arrays.asList(txtStatValue));
        for (TextInputControl c : controls) {
            c.textProperty().addListener((o, a, b) -> commitSlideFields());
        }
    }

    /* =========================================================================
       TAB 3: COMPANY & CONTACTS
       ========================================================================= */
    private Node buildCompanyTab() {
        Button btnCopyErp = actionButton("Copy from ERP Company Settings", "copy", "approved-indigo-button", this::copyFromErpCompanySettings);
        Label hint = new Label("Changes sync across Contact Us, Ahmedabad Map cards, and all 6 page footers.");
        hint.getStyleClass().add("settings-field-hint");
        HBox topRow = new HBox(12, btnCopyErp, hint);
        topRow.setAlignment(Pos.CENTER_LEFT);

        txtPhoneDisplay = new TextField();
        txtPhoneRaw = new TextField();
        txtPhone2Display = new TextField();
        txtPhone2Raw = new TextField();
        txtEmail = new TextField();
        txtEmail2 = new TextField();
        txtOfficeAddress = new TextField();
        txtOfficeMapUrl = new TextField();
        txtFactoryAddress = new TextField();
        txtFactoryMapUrl = new TextField();
        txtMapEmbedUrl = new TextField();

        GridPane grid = createTwoColFormGrid();
        addFormField(grid, 0, 0, "Primary Phone (Display)", "phone", txtPhoneDisplay);
        addFormField(grid, 1, 0, "Primary Phone (Dial Raw)", "phone", txtPhoneRaw);
        addFormField(grid, 0, 1, "Secondary Phone (Display)", "phone", txtPhone2Display);
        addFormField(grid, 1, 1, "Secondary Phone (Dial Raw)", "phone", txtPhone2Raw);
        addFormField(grid, 0, 2, "Primary Support Email", "email", txtEmail);
        addFormField(grid, 1, 2, "Sales / Marketing Email", "email", txtEmail2);
        addFullRowField(grid, 3, "Registered Office Address", "location", txtOfficeAddress);
        addFullRowField(grid, 4, "Office Google Maps URL", "link", txtOfficeMapUrl);
        addFullRowField(grid, 5, "Manufacturing Factory Address", "location", txtFactoryAddress);
        addFullRowField(grid, 6, "Factory Google Maps URL", "link", txtFactoryMapUrl);
        addFullRowField(grid, 7, "Embedded Google Maps URL (Contact Page Iframe)", "link", txtMapEmbedUrl);

        for (TextInputControl c : List.of(txtPhoneDisplay, txtPhoneRaw, txtPhone2Display, txtPhone2Raw,
                txtEmail, txtEmail2, txtOfficeAddress, txtOfficeMapUrl, txtFactoryAddress, txtFactoryMapUrl, txtMapEmbedUrl)) {
            c.textProperty().addListener((o, a, b) -> commitSiteConfigFields());
        }

        VBox box = new VBox(14, topRow, grid);
        box.setPadding(new Insets(16));
        return wrapFormScrollIfNeeded(box);
    }

    /* =========================================================================
       TAB 4: LOGO, IDENTITY & SOCIAL LINKS
       ========================================================================= */
    private Node buildBrandSocialTab() {
        imgLogoPreview = new ImageView();
        imgLogoPreview.setFitWidth(56);
        imgLogoPreview.setFitHeight(56);
        imgLogoPreview.setPreserveRatio(true);

        StackPane previewBox = new StackPane(imgLogoPreview);
        previewBox.setMinSize(64, 64);
        previewBox.setPrefSize(64, 64);
        previewBox.getStyleClass().add("settings-brand-preview-box");

        lblLogoStatus = new Label("Using built-in Jasvi orbital 'J' monogram SVG");
        lblLogoStatus.getStyleClass().add("settings-field-hint");

        txtBrandLogoUrl = new TextField();
        txtBrandLogoUrl.setPromptText("Leave blank for default SVG logo, or upload custom PNG/JPG/WEBP");
        HBox.setHgrow(txtBrandLogoUrl, Priority.ALWAYS);

        Button btnUploadLogo = actionButton("Upload Custom Logo", "attachment", "approved-primary-button",
                () -> chooseAndUploadMedia(url -> {
                    txtBrandLogoUrl.setText(url);
                    commitSiteConfigFields();
                    refreshLogoPreview();
                }));
        Button btnCopyErpLogo = actionButton("Use ERP Invoice Logo", "copy", "approved-indigo-button", this::uploadErpInvoiceLogo);
        Button btnResetLogo = actionButton("Reset Default Logo", "reset", "approved-secondary-button", () -> {
            txtBrandLogoUrl.setText("");
            commitSiteConfigFields();
            refreshLogoPreview();
        });

        HBox logoBtns = new HBox(8, btnUploadLogo, btnCopyErpLogo, btnResetLogo);
        logoBtns.setAlignment(Pos.CENTER_LEFT);
        VBox logoDetails = new VBox(8, lblLogoStatus, txtBrandLogoUrl, logoBtns);
        HBox.setHgrow(logoDetails, Priority.ALWAYS);

        HBox logoCard = new HBox(14, previewBox, logoDetails);
        logoCard.setAlignment(Pos.CENTER_LEFT);
        logoCard.setPadding(new Insets(12));
        logoCard.getStyleClass().add("approved-card");

        txtFaviconUrl = new TextField();
        HBox.setHgrow(txtFaviconUrl, Priority.ALWAYS);
        Button btnUploadFavicon = actionButton("Upload Favicon", "attachment", "approved-secondary-button",
                () -> chooseAndUploadMedia(url -> {
                    txtFaviconUrl.setText(url);
                    commitSiteConfigFields();
                }));
        HBox faviconRow = new HBox(8, txtFaviconUrl, btnUploadFavicon);

        txtCompanyName = new TextField();
        txtIsoBadge = new TextField();
        txtHeroSlogan = new TextField();
        txtTagline = new TextField();
        txtWebsiteUrl = new TextField();
        txtCopyrightYear = new TextField();
        txtFooterSummary = new TextArea();
        txtFooterSummary.setWrapText(true);
        txtFooterSummary.setPrefRowCount(3);

        chkLinkedinEnabled = new CheckBox("Show LinkedIn Icon in Header & Footer");
        txtLinkedinUrl = new TextField();
        chkDirectInquiryEnabled = new CheckBox("Show Quick WhatsApp / Direct Connect Icon");
        txtDirectInquiryLabel = new TextField();
        txtYoutubeUrl = new TextField();
        txtInstagramUrl = new TextField();
        txtFacebookUrl = new TextField();
        txtIndiamartUrl = new TextField();

        GridPane grid = createTwoColFormGrid();
        addFullRowField(grid, 0, "Browser Tab Favicon URL (optional; defaults to Custom Brand Logo)", "showcase", faviconRow);
        addFormField(grid, 0, 1, "Brand Title (Header & Footer)", "business", txtCompanyName);
        addFormField(grid, 1, 1, "Certification / ISO Subtitle", "approve", txtIsoBadge);
        addFormField(grid, 0, 2, "Brand Slogan (Footer Bar)", "notes", txtHeroSlogan);
        addFormField(grid, 1, 2, "Corporate Tagline", "notes", txtTagline);
        addFormField(grid, 0, 3, "Website Domain Display", "link", txtWebsiteUrl);
        addFormField(grid, 1, 3, "Copyright Year", "calendar", txtCopyrightYear);
        addFullRowField(grid, 4, "Footer Column 1 Company Bio", "document", txtFooterSummary);
        addFullRowField(grid, 5, "LinkedIn Company URL", "link", txtLinkedinUrl);
        addFullRowField(grid, 6, "Direct Inquiry / WhatsApp Tooltip Label", "whatsapp", txtDirectInquiryLabel);
        addFormField(grid, 0, 7, "YouTube Channel URL (optional)", "link", txtYoutubeUrl);
        addFormField(grid, 1, 7, "Instagram Profile URL (optional)", "link", txtInstagramUrl);
        addFormField(grid, 0, 8, "Facebook Page URL (optional)", "link", txtFacebookUrl);
        addFormField(grid, 1, 8, "IndiaMART / Trade Portal URL (optional)", "link", txtIndiamartUrl);

        HBox socialChecks = new HBox(18, chkLinkedinEnabled, chkDirectInquiryEnabled);
        socialChecks.setAlignment(Pos.CENTER_LEFT);

        for (CheckBox chk : List.of(chkLinkedinEnabled, chkDirectInquiryEnabled)) {
            chk.selectedProperty().addListener((o, a, b) -> commitSiteConfigFields());
        }
        for (TextInputControl c : List.of(txtBrandLogoUrl, txtFaviconUrl, txtCompanyName, txtIsoBadge,
                txtHeroSlogan, txtTagline, txtWebsiteUrl, txtCopyrightYear, txtFooterSummary,
                txtLinkedinUrl, txtDirectInquiryLabel, txtYoutubeUrl, txtInstagramUrl, txtFacebookUrl, txtIndiamartUrl)) {
            c.textProperty().addListener((o, a, b) -> {
                commitSiteConfigFields();
                if (c == txtBrandLogoUrl) refreshLogoPreview();
            });
        }

        VBox box = new VBox(14, logoCard, socialChecks, grid);
        box.setPadding(new Insets(16));
        return wrapFormScrollIfNeeded(box);
    }

    /* =========================================================================
       DATA LOADING, PUBLISHING & ITEM MASTER IMPORT
       ========================================================================= */
    private void reloadShowcaseFromToolbar() {
        if (dirty && !AppDialogService.destructive(dialogHostNode(),
                "Discard Unsaved Changes",
                "Discard local Website Catalog edits?",
                "Reloading will replace your unpublished draft edits with the live catalog from the server.",
                "Reload & Discard")) {
            return;
        }
        loadRemoteShowcaseAsync();
    }

    private void loadRemoteShowcaseAsync() {
        lblKpiSync.setText("Loading...");
        UiTaskExecutor.submitLatest(
                "website-catalog-studio-load",
                adminApi::getShowcase,
                raw -> {
                    remoteLoadFailed = false;
                    rootNode = ensureValidSchema(raw);
                    populateAllUiFromRoot();
                    markDirty(false);
                },
                err -> {
                    remoteLoadFailed = true;
                    rootNode = ensureValidSchema(null);
                    populateAllUiFromRoot();
                    lblKpiSync.setText("Load Error");
                    showError("Could not load showcase JSON from server: " + messageOf(err)
                            + "\n\nReload when server connectivity is restored before publishing.");
                }
        );
    }

    private void saveCurrentProductDraftAction() {
        String err = validateSelectedProductDraft();
        if (err != null) {
            setProdStatus(err, "status-warning");
            showWarning(err);
            return;
        }
        ensureCategoryExistsFor(safe(cmbProdCategory.getValue(), "valves"));
        commitProductFields();
        syncProductsArrayFromList();
        setProdStatus("Draft saved in studio memory. Click 'Save Product & Publish Live' to update live website.", "status-positive");
        AppDialogService.info(dialogHostNode(), "Product Draft Saved",
                "Product '" + textOf(selectedProduct, "name") + "' is updated in the current studio draft.\n\nClick 'Save Product & Publish Live' (or 'Publish Live Now') to push it live to PostgreSQL & UserView.");
    }

    private void publishShowcaseAsync() {
        commitProductFields();
        commitSlideFields();
        commitSiteConfigFields();

        if (remoteLoadFailed && productItems.isEmpty()) {
            showError("Cannot publish because initial showcase load from the server failed and no products are loaded.\nClick Reload first to restore the live catalog.");
            return;
        }
        String validationErr = validateCatalogForPublish();
        if (validationErr != null) {
            showError(validationErr);
            return;
        }

        syncProductsArrayFromList();
        syncSlidesArrayFromList();
        rootNode.put("catalogSchemaVersion", 2);
        rootNode.put("version", Math.max(2, rootNode.path("version").asInt(2)));
        rootNode.put("lastModified", Instant.now().toString());

        final String payload;
        try {
            payload = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(rootNode);
        } catch (Exception ex) {
            showError("Failed to serialize website catalog JSON: " + messageOf(ex));
            return;
        }

        lblKpiSync.setText("Publishing...");
        UiTaskExecutor.submitAction(
                "website-catalog-studio-publish",
                () -> adminApi.saveShowcase(payload),
                ok -> {
                    remoteLoadFailed = false;
                    markDirty(false);
                    lblKpiSync.setText("Synced Live");
                    setProdStatus("Published live to PostgreSQL & UserView.", "status-positive");
                    AppDialogService.success(
                            dialogHostNode(),
                            "Website Catalog Published",
                            "Live showcase updated on " + describeTargetEnvironment().replace("Target: ", "") + ".\nPublic pages refresh within ~60 seconds."
                    );
                },
                err -> {
                    lblKpiSync.setText("Publish Failed");
                    setProdStatus("Publish failed: " + messageOf(err), "status-warning");
                    showError("Failed to publish website catalog: " + messageOf(err));
                }
        );
    }

    private void chooseAndUploadMultipleMedia(Consumer<List<String>> onUploadedUrls) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select One or More Images (PNG, JPG, WEBP)");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Images (PNG, JPG, WEBP)", "*.png", "*.jpg", "*.jpeg", "*.webp"));
        Node host = dialogHostNode();
        Window w = host != null && host.getScene() != null ? host.getScene().getWindow() : null;
        List<File> chosen = chooser.showOpenMultipleDialog(w);
        if (chosen == null || chosen.isEmpty()) return;

        lblKpiSync.setText("Uploading...");
        UiTaskExecutor.submitAction(
                "website-catalog-media-upload-batch",
                () -> {
                    List<String> urls = new ArrayList<>();
                    for (File file : chosen) {
                        var res = adminApi.uploadShowcaseMedia(file.toPath());
                        if (res != null && !safe(res.url()).isBlank()) {
                            urls.add(res.url());
                        }
                    }
                    return urls;
                },
                urls -> {
                    if (urls != null && !urls.isEmpty()) {
                        onUploadedUrls.accept(urls);
                        markDirty(true);
                        refreshKpis();
                        AppDialogService.success(dialogHostNode(), "Images Uploaded",
                                "Uploaded " + urls.size() + " image(s) to PostgreSQL showcase media storage.");
                    } else {
                        refreshKpis();
                    }
                },
                err -> {
                    refreshKpis();
                    showError("Media upload failed: " + messageOf(err));
                }
        );
    }

    private void chooseAndUploadMedia(Consumer<String> onUploadedUrl) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select Product Photo, CAD Image or Brand Logo");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Images (PNG, JPG, WEBP)", "*.png", "*.jpg", "*.jpeg", "*.webp"));
        Node host = dialogHostNode();
        Window w = host != null && host.getScene() != null ? host.getScene().getWindow() : null;
        File chosen = chooser.showOpenDialog(w);
        if (chosen == null) return;

        lblKpiSync.setText("Uploading...");
        UiTaskExecutor.submitAction(
                "website-catalog-media-upload",
                () -> adminApi.uploadShowcaseMedia(chosen.toPath()),
                res -> {
                    if (res != null && !safe(res.url()).isBlank()) {
                        onUploadedUrl.accept(res.url());
                        markDirty(true);
                        refreshKpis();
                        AppDialogService.success(dialogHostNode(), "Image Uploaded",
                                "Uploaded " + res.fileName() + " to PostgreSQL showcase media storage.\nClick 'Publish Live Now' to make it live on UserView.");
                    }
                },
                err -> {
                    refreshKpis();
                    showError("Media upload failed: " + messageOf(err));
                }
        );
    }

    private void uploadErpInvoiceLogo() {
        String configured = safe(ConfigManager.get("company.logoPath", ""));
        if (configured.isBlank()) {
            showWarning("No ERP Invoice Logo is configured under Settings → Invoice & Delivery.");
            return;
        }
        Path path = Path.of(configured);
        if (!Files.isRegularFile(path)) {
            showWarning("Configured ERP logo file was not found on this workstation:\n" + configured);
            return;
        }
        lblKpiSync.setText("Uploading...");
        UiTaskExecutor.submitAction(
                "website-catalog-erp-logo-upload",
                () -> adminApi.uploadShowcaseMedia(path),
                res -> {
                    if (res != null && !safe(res.url()).isBlank()) {
                        txtBrandLogoUrl.setText(res.url());
                        commitSiteConfigFields();
                        refreshLogoPreview();
                    }
                },
                err -> {
                    refreshKpis();
                    showError("Could not upload ERP Invoice Logo: " + messageOf(err));
                }
        );
    }

    private void copyFromErpCompanySettings() {
        String name = safe(ConfigManager.get("company.name", ""));
        String phone = safe(ConfigManager.get("company.phone", ""));
        String email = safe(ConfigManager.get("company.email", ""));
        String altEmail = safe(ConfigManager.get("company.alternateEmail", ""));
        String address = safe(ConfigManager.get("company.address", ""));

        if (!name.isBlank() && txtCompanyName != null) txtCompanyName.setText(name);
        if (!phone.isBlank()) {
            txtPhoneDisplay.setText(phone);
            txtPhoneRaw.setText(phone.replaceAll("[^+0-9]", ""));
        }
        if (!email.isBlank()) txtEmail.setText(email);
        if (!altEmail.isBlank()) txtEmail2.setText(altEmail);
        if (!address.isBlank()) txtOfficeAddress.setText(address);

        commitSiteConfigFields();
        AppDialogService.success(dialogHostNode(), "ERP Settings Copied",
                "Loaded available Company Name, Phone, Email, and Address from Jasvi-Desktop Company Settings.");
    }

    private void openItemMasterPicker() {
        OwnedDialog<ButtonType> picker = new OwnedDialog<>(dialogHostNode());
        picker.setTitle("Import Product Specs from ERP Item Master");
        picker.setHeaderText("Select an Item from PostgreSQL item_master to create or pre-fill a Web Catalog Product");
        picker.setResizable(true);
        DialogPane dp = picker.getDialogPane();
        dp.setPrefSize(920, 560);
        dp.getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        TextField txtSearch = new TextField();
        txtSearch.setPromptText("Search Item Code, Name, Category, Material, or Size...");
        txtSearch.getStyleClass().addAll("entity-search", "approved-input");

        ObservableList<Item> masterItems = FXCollections.observableArrayList();
        FilteredList<Item> filtered = new FilteredList<>(masterItems, it -> true);
        txtSearch.textProperty().addListener((o, a, n) -> {
            String q = safe(n).toLowerCase(Locale.ROOT);
            filtered.setPredicate(it -> q.isBlank()
                    || safe(it.getItemCode()).toLowerCase(Locale.ROOT).contains(q)
                    || safe(it.getDescription()).toLowerCase(Locale.ROOT).contains(q)
                    || safe(it.getCategory()).toLowerCase(Locale.ROOT).contains(q)
                    || safe(it.getMaterial()).toLowerCase(Locale.ROOT).contains(q)
                    || safe(it.getSize()).toLowerCase(Locale.ROOT).contains(q));
        });

        TableView<Item> tbl = new TableView<>(filtered);
        tbl.getStyleClass().addAll("professional-table", "entity-table");
        VBox.setVgrow(tbl, Priority.ALWAYS);

        TableColumn<Item, String> cCode = new TableColumn<>("Item Code");
        cCode.setCellValueFactory(c -> new ReadOnlyStringWrapper(safe(c.getValue().getItemCode())));
        TableColumn<Item, String> cName = new TableColumn<>("Item Name");
        cName.setCellValueFactory(c -> new ReadOnlyStringWrapper(safe(c.getValue().getDescription())));
        TableColumn<Item, String> cCat = new TableColumn<>("Category");
        cCat.setCellValueFactory(c -> new ReadOnlyStringWrapper(safe(c.getValue().getCategory())));
        TableColumn<Item, String> cMat = new TableColumn<>("Material");
        cMat.setCellValueFactory(c -> new ReadOnlyStringWrapper(safe(c.getValue().getMaterial())));
        TableColumn<Item, String> cSize = new TableColumn<>("Size");
        cSize.setCellValueFactory(c -> new ReadOnlyStringWrapper(safe(c.getValue().getSize())));
        tbl.getColumns().setAll(List.of(cCode, cName, cCat, cMat, cSize));
        tbl.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        Label lblState = new Label("Loading ERP Item Master...");
        VBox content = new VBox(10, txtSearch, lblState, tbl);
        content.setPadding(new Insets(12));
        dp.setContent(content);

        UiTaskExecutor.submitLatest("showcase-item-master-picker", itemService::getAll, list -> {
            masterItems.setAll(list == null ? List.of() : list);
            lblState.setText(masterItems.size() + " ERP Item(s) available");
        }, err -> lblState.setText("Failed to load Item Master: " + messageOf(err)));

        Optional<ButtonType> result = picker.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            Item chosen = tbl.getSelectionModel().getSelectedItem();
            if (chosen != null) {
                importErpItemAsCatalogProduct(chosen);
            }
        }
    }

    private void importErpItemAsCatalogProduct(Item item) {
        ObjectNode prod = JSON.createObjectNode();
        int nextId = productItems.stream().mapToInt(p -> p.path("id").asInt(0)).max().orElse(0) + 1;
        String name = safe(item.getDescription()).isBlank() ? safe(item.getItemCode()) : safe(item.getDescription());
        prod.put("id", nextId);
        prod.put("slug", slugify(name));
        prod.put("name", name);
        prod.put("subtitle", joinNonBlank(" • ", safe(item.getCategory()), safe(item.getBrand()), safe(item.getSize())));
        prod.put("category", mapErpCategoryToDivision(item.getCategory()));
        prod.put("schematic", "ball");
        prod.put("image", "assets/images/products/ball-valve-gear.png");
        prod.set("images", JSON.createArrayNode());
        prod.set("cadImages", JSON.createArrayNode());
        prod.put("sizeRange", safe(item.getSize()));
        ArrayNode classes = JSON.createArrayNode();
        classes.add("150#");
        prod.set("pressureClasses", classes);
        ArrayNode mats = JSON.createArrayNode();
        for (String m : splitCsv(item.getMaterial())) mats.add(m);
        if (mats.isEmpty()) mats.add("WCB");
        prod.set("materials", mats);
        prod.set("endConnections", JSON.createArrayNode());
        prod.put("standardsBadge", safe(item.getBrand()).isBlank() ? "API / ASME Tested" : safe(item.getBrand()));
        prod.put("summary", safe(item.getRemarks()).isBlank() ? (name + " engineered to industrial hydrotest standards.") : safe(item.getRemarks()));
        prod.put("applications", "Industrial piping, refineries, and hydrotest service");
        prod.set("features", JSON.createArrayNode());
        prod.set("standards", JSON.createArrayNode());
        prod.set("bom", JSON.createArrayNode());
        prod.set("dimensions", JSON.createObjectNode());
        prod.put("active", true);
        prod.put("flagship", false);
        prod.put("sortOrder", productItems.size() + 1);

        productItems.add(prod);
        syncProductsArrayFromList();
        lstProducts.getSelectionModel().select(prod);
        markDirty(true);
    }

    private String mapErpCategoryToDivision(String erpCategory) {
        String lower = safe(erpCategory).toLowerCase(Locale.ROOT);
        if (lower.contains("flange")) return "flanges";
        if (lower.contains("fasten") || lower.contains("bolt") || lower.contains("stud")) return "fasteners";
        if (lower.contains("gasket")) return "gaskets";
        if (lower.contains("hose")) return "hoses";
        return productCategoryIds().isEmpty() ? "valves" : productCategoryIds().getFirst();
    }

    private void openPreviewWebsite() {
        String url = resolvePublicPreviewUrl();
        try {
            Desktop.getDesktop().browse(URI.create(url));
        } catch (Exception ex) {
            AppDialogService.info(dialogHostNode(), "Website Preview URL", url);
        }
    }

    /* =========================================================================
       POPULATE & COMMIT HELPERS
       ========================================================================= */
    private void populateAllUiFromRoot() {
        syncingUi = true;
        try {
            refreshCategoryComboChoices();
            productItems.setAll(asObjectList(rootNode.withArray("products")));
            slideItems.setAll(asObjectList(rootNode.withArray("heroSlides")));

            ObjectNode sc = rootNode.with("siteConfig");
            ObjectNode socials = sc.with("socials");

            txtPhoneDisplay.setText(textOf(sc, "phoneDisplay"));
            txtPhoneRaw.setText(textOf(sc, "phoneRaw"));
            txtPhone2Display.setText(textOf(sc, "phoneSecondaryDisplay"));
            txtPhone2Raw.setText(textOf(sc, "phoneSecondaryRaw"));
            txtEmail.setText(textOf(sc, "email"));
            txtEmail2.setText(textOf(sc, "emailSecondary"));
            txtOfficeAddress.setText(textOf(sc, "officeAddress"));
            txtOfficeMapUrl.setText(textOf(sc, "googleMapsUrl"));
            txtFactoryAddress.setText(textOf(sc, "factoryAddress"));
            txtFactoryMapUrl.setText(textOf(sc, "factoryMapsUrl"));
            txtMapEmbedUrl.setText(textOf(sc, "googleMapsEmbedUrl"));

            txtBrandLogoUrl.setText(textOf(sc, "brandLogoUrl"));
            txtFaviconUrl.setText(textOf(sc, "faviconUrl"));
            txtCompanyName.setText(textOf(sc, "companyName"));
            txtIsoBadge.setText(textOf(sc, "isoBadge"));
            txtHeroSlogan.setText(textOf(sc, "heroSlogan"));
            txtTagline.setText(textOf(sc, "tagline"));
            txtWebsiteUrl.setText(textOf(sc, "website"));
            txtCopyrightYear.setText(textOf(sc, "copyrightYear", "2026"));
            txtFooterSummary.setText(textOf(sc, "footerSummary"));

            chkLinkedinEnabled.setSelected(!socials.has("linkedinEnabled") || socials.path("linkedinEnabled").asBoolean(true));
            txtLinkedinUrl.setText(textOf(socials, "linkedin"));
            chkDirectInquiryEnabled.setSelected(!socials.has("directInquiryEnabled") || socials.path("directInquiryEnabled").asBoolean(true));
            txtDirectInquiryLabel.setText(textOf(socials, "directInquiryLabel", "WhatsApp Connect"));
            txtYoutubeUrl.setText(textOf(socials, "youtube"));
            txtInstagramUrl.setText(textOf(socials, "instagram"));
            txtFacebookUrl.setText(textOf(socials, "facebook"));
            txtIndiamartUrl.setText(textOf(socials, "indiamart"));

            if (!productItems.isEmpty()) lstProducts.getSelectionModel().selectFirst();
            if (!slideItems.isEmpty()) lstSlides.getSelectionModel().selectFirst();
            refreshLogoPreview();
            refreshKpis();
        } finally {
            syncingUi = false;
        }
    }

    private void selectProduct(ObjectNode prod) {
        selectedProduct = prod;
        syncingUi = true;
        try {
            if (prod == null) return;
            chkProdActive.setSelected(!prod.has("active") || prod.path("active").asBoolean(true));
            chkProdFlagship.setSelected(prod.path("flagship").asBoolean(false));
            String name = textOf(prod, "name");
            lastAutoSlugSource = name;
            txtProdName.setText(name);
            txtProdSlug.setText(textOf(prod, "slug"));
            String cat = textOf(prod, "category", "valves");
            if (!cmbProdCategory.getItems().contains(cat)) cmbProdCategory.getItems().add(cat);
            cmbProdCategory.setValue(cat);
            txtProdSubtitle.setText(textOf(prod, "subtitle"));
            txtProdSizeRange.setText(textOf(prod, "sizeRange"));
            txtProdStandardsBadge.setText(textOf(prod, "standardsBadge"));
            txtProdClasses.setText(joinArray(prod.path("pressureClasses"), ", "));
            txtProdMaterials.setText(joinArray(prod.path("materials"), ", "));
            txtProdEnds.setText(joinArray(prod.path("endConnections"), ", "));
            txtProdSummary.setText(textOf(prod, "summary"));
            txtProdApplications.setText(textOf(prod, "applications"));
            txtProdFeatures.setText(joinArray(prod.path("features"), "\n"));
            txtProdImage.setText(textOf(prod, "image"));
            updateProductGalleryLabel(prod);
        } finally {
            syncingUi = false;
        }
    }

    private void commitProductFields() {
        if (syncingUi || selectedProduct == null) return;
        selectedProduct.put("active", chkProdActive.isSelected());
        selectedProduct.put("flagship", chkProdFlagship.isSelected());
        selectedProduct.put("name", safe(txtProdName.getText()));
        selectedProduct.put("slug", safe(txtProdSlug.getText()).isBlank() ? slugify(txtProdName.getText()) : safe(txtProdSlug.getText()));
        selectedProduct.put("category", safe(cmbProdCategory.getValue(), "valves"));
        selectedProduct.put("subtitle", safe(txtProdSubtitle.getText()));
        selectedProduct.put("sizeRange", safe(txtProdSizeRange.getText()));
        selectedProduct.put("standardsBadge", safe(txtProdStandardsBadge.getText()));
        setArrayFromList(selectedProduct, "pressureClasses", splitCsv(txtProdClasses.getText()));
        setArrayFromList(selectedProduct, "materials", splitCsv(txtProdMaterials.getText()));
        setArrayFromList(selectedProduct, "endConnections", splitCsv(txtProdEnds.getText()));
        selectedProduct.put("summary", safe(txtProdSummary.getText()));
        selectedProduct.put("applications", safe(txtProdApplications.getText()));
        setArrayFromList(selectedProduct, "features", splitLines(txtProdFeatures.getText()));
        selectedProduct.put("image", safe(txtProdImage.getText()));

        if (lstProducts != null) lstProducts.refresh();
        markDirty(true);
        refreshKpis();
    }

    private void selectSlide(ObjectNode slide) {
        selectedSlide = slide;
        syncingUi = true;
        try {
            if (slide == null) return;
            chkSlideActive.setSelected(!slide.has("active") || slide.path("active").asBoolean(true));
            txtSlideTabLabel.setText(textOf(slide, "tabLabel"));
            String theme = textOf(slide, "divisionTheme", "valves");
            if (!cmbSlideTheme.getItems().contains(theme)) cmbSlideTheme.getItems().add(theme);
            cmbSlideTheme.setValue(theme);
            txtSlideChipTop.setText(textOf(slide, "chipTop"));
            txtSlideChipBottom.setText(textOf(slide, "chipBottom"));
            txtSlideBadge.setText(textOf(slide, "badge"));
            txtSlideTitle.setText(textOf(slide, "title"));
            txtSlideSubtitle.setText(textOf(slide, "subtitle"));
            txtSlideCta1Text.setText(textOf(slide, "ctaPrimaryText"));
            txtSlideCta1Link.setText(textOf(slide, "ctaPrimaryLink"));
            txtSlideCta2Text.setText(textOf(slide, "ctaSecondaryText"));
            txtSlideCta2Link.setText(textOf(slide, "ctaSecondaryLink"));
            txtSlideImage.setText(textOf(slide, "heroImage"));
            ArrayNode stats = slide.withArray("stats");
            for (int i = 0; i < 3; i++) {
                JsonNode st = i < stats.size() ? stats.get(i) : JSON.createObjectNode();
                txtStatLabel[i].setText(st.path("label").asText(""));
                txtStatValue[i].setText(st.path("value").asText(""));
            }
        } finally {
            syncingUi = false;
        }
    }

    private void commitSlideFields() {
        if (syncingUi || selectedSlide == null) return;
        selectedSlide.put("active", chkSlideActive.isSelected());
        selectedSlide.put("tabLabel", safe(txtSlideTabLabel.getText()));
        selectedSlide.put("divisionTheme", safe(cmbSlideTheme.getValue(), "valves"));
        selectedSlide.put("chipTop", safe(txtSlideChipTop.getText()));
        selectedSlide.put("chipBottom", safe(txtSlideChipBottom.getText()));
        selectedSlide.put("badge", safe(txtSlideBadge.getText()));
        selectedSlide.put("title", safe(txtSlideTitle.getText()));
        selectedSlide.put("subtitle", safe(txtSlideSubtitle.getText()));
        selectedSlide.put("ctaPrimaryText", safe(txtSlideCta1Text.getText()));
        selectedSlide.put("ctaPrimaryLink", safe(txtSlideCta1Link.getText()));
        selectedSlide.put("ctaSecondaryText", safe(txtSlideCta2Text.getText()));
        selectedSlide.put("ctaSecondaryLink", safe(txtSlideCta2Link.getText()));
        selectedSlide.put("heroImage", safe(txtSlideImage.getText()));
        ArrayNode stats = JSON.createArrayNode();
        for (int i = 0; i < 3; i++) {
            ObjectNode st = JSON.createObjectNode();
            st.put("label", safe(txtStatLabel[i].getText()));
            st.put("value", safe(txtStatValue[i].getText()));
            stats.add(st);
        }
        selectedSlide.set("stats", stats);
        if (lstSlides != null) lstSlides.refresh();
        markDirty(true);
        refreshKpis();
    }

    private void commitSiteConfigFields() {
        if (syncingUi) return;
        ObjectNode sc = rootNode.with("siteConfig");
        sc.put("phoneDisplay", safe(txtPhoneDisplay.getText()));
        sc.put("phoneRaw", safe(txtPhoneRaw.getText()));
        sc.put("phoneSecondaryDisplay", safe(txtPhone2Display.getText()));
        sc.put("phoneSecondaryRaw", safe(txtPhone2Raw.getText()));
        sc.put("email", safe(txtEmail.getText()));
        sc.put("emailSecondary", safe(txtEmail2.getText()));
        sc.put("address", safe(txtOfficeAddress.getText()));
        sc.put("officeAddress", safe(txtOfficeAddress.getText()));
        sc.put("googleMapsUrl", safe(txtOfficeMapUrl.getText()));
        sc.put("factoryAddress", safe(txtFactoryAddress.getText()));
        sc.put("factoryMapsUrl", safe(txtFactoryMapUrl.getText()));
        sc.put("googleMapsEmbedUrl", safe(txtMapEmbedUrl.getText()));

        sc.put("brandLogoUrl", safe(txtBrandLogoUrl.getText()));
        sc.put("faviconUrl", safe(txtFaviconUrl.getText()));
        sc.put("companyName", safe(txtCompanyName.getText()));
        sc.put("isoBadge", safe(txtIsoBadge.getText()));
        sc.put("heroSlogan", safe(txtHeroSlogan.getText()));
        sc.put("tagline", safe(txtTagline.getText()));
        sc.put("website", safe(txtWebsiteUrl.getText()));
        sc.put("copyrightYear", safe(txtCopyrightYear.getText(), "2026"));
        sc.put("footerSummary", safe(txtFooterSummary.getText()));

        ObjectNode socials = sc.with("socials");
        socials.put("linkedinEnabled", chkLinkedinEnabled.isSelected());
        socials.put("linkedin", safe(txtLinkedinUrl.getText()));
        socials.put("directInquiryEnabled", chkDirectInquiryEnabled.isSelected());
        socials.put("directInquiryLabel", safe(txtDirectInquiryLabel.getText(), "WhatsApp Connect"));
        socials.put("youtube", safe(txtYoutubeUrl.getText()));
        socials.put("instagram", safe(txtInstagramUrl.getText()));
        socials.put("facebook", safe(txtFacebookUrl.getText()));
        socials.put("indiamart", safe(txtIndiamartUrl.getText()));

        markDirty(true);
        refreshKpis();
    }

    /* =========================================================================
       NESTED EDITORS: CATEGORIES, GALLERY, BOM / DIMENSIONS
       ========================================================================= */
    private void openCategoriesDialog() {
        OwnedDialog<ButtonType> dlg = new OwnedDialog<>(dialogHostNode());
        dlg.setTitle("Manage Catalog Divisions / Categories");
        dlg.setHeaderText("Add, rename, or remove product divisions shown in dropdowns and public products.html tabs");
        DialogPane dp = dlg.getDialogPane();
        dp.setPrefSize(660, 460);
        ButtonType saveApplyBtn = new ButtonType("Save & Apply Categories", ButtonBar.ButtonData.OK_DONE);
        ButtonType savePublishBtn = new ButtonType("Save & Publish Live Now", ButtonBar.ButtonData.APPLY);
        dp.getButtonTypes().addAll(saveApplyBtn, savePublishBtn, ButtonType.CANCEL);

        ObservableList<ObjectNode> cats = FXCollections.observableArrayList();
        for (ObjectNode src : asObjectList(rootNode.withArray("categories"))) {
            cats.add(src.deepCopy());
        }
        ListView<ObjectNode> list = new ListView<>(cats);
        list.getStyleClass().add("approved-list-view");
        list.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(ObjectNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    Label title = new Label(textOf(item, "name"));
                    title.getStyleClass().add("bold-label");
                    Label idPill = new Label(textOf(item, "id"));
                    idPill.getStyleClass().addAll("status-pill", "status-info");
                    HBox rowBox = new HBox(8, idPill, title);
                    rowBox.setAlignment(Pos.CENTER_LEFT);
                    setGraphic(rowBox);
                    setText(null);
                }
            }
        });
        TextField txtId = new TextField();
        txtId.setPromptText("Division ID (e.g. fittings)");
        txtId.getStyleClass().add("approved-input");
        TextField txtName = new TextField();
        txtName.setPromptText("Display Label (e.g. Forged Fittings)");
        txtName.getStyleClass().add("approved-input");
        HBox.setHgrow(txtName, Priority.ALWAYS);

        Runnable upsertDraftRow = () -> {
            String name = safe(txtName.getText());
            String rawId = safe(txtId.getText());
            if (name.isBlank() && rawId.isBlank()) return;
            String id = rawId.isBlank() ? slugify(name) : slugify(rawId);
            String finalName = name.isBlank() ? rawId : name;
            ObjectNode match = cats.stream().filter(c -> id.equals(textOf(c, "id"))).findFirst().orElse(null);
            if (match == null) {
                match = JSON.createObjectNode();
                match.put("id", id);
                cats.add(match);
            }
            match.put("name", finalName);
            txtId.clear();
            txtName.clear();
            list.refresh();
        };

        Button btnAdd = actionButton("Add / Update Row", "add", "approved-primary-button", upsertDraftRow);
        Button btnRemove = actionButton("Remove", "delete", "danger-button", () -> {
            ObjectNode sel = list.getSelectionModel().getSelectedItem();
            if (sel != null) {
                cats.remove(sel);
            }
        });
        list.getSelectionModel().selectedItemProperty().addListener((o, a, n) -> {
            if (n != null) {
                txtId.setText(textOf(n, "id"));
                txtName.setText(textOf(n, "name"));
            }
        });

        Label lblHint = new Label("New divisions automatically appear in both Product Division / Category and Hero Slider Division Theme dropdowns.");
        lblHint.setWrapText(true);
        lblHint.getStyleClass().add("settings-field-hint");

        HBox row = new HBox(8, txtId, txtName, btnAdd, btnRemove);
        row.setAlignment(Pos.CENTER_LEFT);
        VBox body = new VBox(10, lblHint, list, row);
        body.setPadding(new Insets(12));
        VBox.setVgrow(list, Priority.ALWAYS);
        dp.setContent(body);

        Optional<ButtonType> result = dlg.showAndWait();
        if (result.isPresent() && (result.get() == saveApplyBtn || result.get() == savePublishBtn)) {
            upsertDraftRow.run();
            writeArray(rootNode, "categories", cats);
            refreshCategoryComboChoices();
            markDirty(true);
            if (result.get() == savePublishBtn) {
                publishShowcaseAsync();
            } else {
                AppDialogService.success(dialogHostNode(), "Categories Saved",
                        cats.size() + " catalog division(s) updated in all Division dropdowns.\nClick 'Publish Live Now' when ready to push live to UserView.");
            }
        }
    }

    private void openProductGalleryDialog() {
        if (selectedProduct == null) {
            showWarning("Select or create a product first before managing its Photo & CAD Gallery.");
            return;
        }
        OwnedDialog<ButtonType> dlg = new OwnedDialog<>(dialogHostNode());
        dlg.setTitle("Photo & CAD Gallery — " + textOf(selectedProduct, "name"));
        dlg.setHeaderText("Upload, update, reorder, and set Primary Studio Photo or CAD Blueprints.");
        DialogPane dp = dlg.getDialogPane();
        dp.setPrefSize(840, 560);
        ButtonType saveApplyBtn = new ButtonType("Save & Apply Gallery", ButtonBar.ButtonData.OK_DONE);
        dp.getButtonTypes().addAll(saveApplyBtn, ButtonType.CANCEL);

        ObservableList<ObjectNode> photos = FXCollections.observableArrayList();
        for (ObjectNode src : asObjectList(selectedProduct.withArray("images"))) photos.add(src.deepCopy());
        ObservableList<ObjectNode> cads = FXCollections.observableArrayList();
        for (ObjectNode src : asObjectList(selectedProduct.withArray("cadImages"))) cads.add(src.deepCopy());

        Label lblGalleryStatus = new Label("Select an existing row to update its URL/caption, or upload a new image and click Add Entry.");
        lblGalleryStatus.setWrapText(true);
        lblGalleryStatus.getStyleClass().add("settings-field-hint");

        MediaEditorState photoEditor = buildMediaArrayEditor(photos, false, lblGalleryStatus);
        MediaEditorState cadEditor = buildMediaArrayEditor(cads, true, lblGalleryStatus);

        TabPane inner = new TabPane();
        inner.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        inner.getStyleClass().addAll("erp-inspection-tabs", "approved-tab-pane");
        inner.getTabs().addAll(
                new Tab("Product Photos (" + photos.size() + ")", photoEditor.root()),
                new Tab("CAD Drawings (" + cads.size() + ")", cadEditor.root())
        );
        photos.addListener((javafx.collections.ListChangeListener<ObjectNode>) c -> inner.getTabs().get(0).setText("Product Photos (" + photos.size() + ")"));
        cads.addListener((javafx.collections.ListChangeListener<ObjectNode>) c -> inner.getTabs().get(1).setText("CAD Drawings (" + cads.size() + ")"));
        VBox.setVgrow(inner, Priority.ALWAYS);

        VBox content = new VBox(10, lblGalleryStatus, inner);
        content.setPadding(new Insets(12));
        dp.setContent(content);

        Node saveBtnNode = dp.lookupButton(saveApplyBtn);
        if (saveBtnNode instanceof Button saveBtn) {
            saveBtn.addEventFilter(javafx.event.ActionEvent.ACTION, ev -> {
                String uncommittedPhoto = safe(photoEditor.txtSrc().getText());
                String uncommittedCad = safe(cadEditor.txtSrc().getText());
                if (!uncommittedPhoto.isBlank() && !photoEditor.matchesSelected(uncommittedPhoto, safe(photoEditor.txtLabel().getText()))) {
                    inner.getSelectionModel().select(0);
                    lblGalleryStatus.setText("You have an unsaved Photo URL in the input box — click 'Add Entry' or 'Update Selected' (or Clear) before saving.");
                    lblGalleryStatus.getStyleClass().setAll("status-pill", "status-warning");
                    ev.consume();
                    return;
                }
                if (!uncommittedCad.isBlank() && !cadEditor.matchesSelected(uncommittedCad, safe(cadEditor.txtLabel().getText()))) {
                    inner.getSelectionModel().select(1);
                    lblGalleryStatus.setText("You have an unsaved CAD URL in the input box — click 'Add Entry' or 'Update Selected' (or Clear) before saving.");
                    lblGalleryStatus.getStyleClass().setAll("status-pill", "status-warning");
                    ev.consume();
                }
            });
        }

        Optional<ButtonType> result = dlg.showAndWait();
        if (result.isPresent() && result.get() == saveApplyBtn) {
            writeArray(selectedProduct, "images", photos);
            writeArray(selectedProduct, "cadImages", cads);
            updateProductGalleryLabel(selectedProduct);
            markDirty(true);
            refreshKpis();
            setProdStatus("Gallery updated (" + photos.size() + " photo(s), " + cads.size() + " CAD drawing(s)). Click 'Save Product & Publish Live' to publish.", "status-positive");
        }
    }

    private record MediaEditorState(VBox root, TextField txtSrc, TextField txtLabel, ListView<ObjectNode> list) {
        boolean matchesSelected(String src, String label) {
            ObjectNode sel = list.getSelectionModel().getSelectedItem();
            if (sel == null) return false;
            return src.equals(textOf(sel, "src")) && label.equals(textOf(sel, "label"));
        }
    }

    private MediaEditorState buildMediaArrayEditor(ObservableList<ObjectNode> items, boolean isCad, Label statusLabel) {
        ImageView preview = new ImageView();
        preview.setFitWidth(72);
        preview.setFitHeight(72);
        preview.setPreserveRatio(true);
        StackPane previewFrame = new StackPane(preview);
        previewFrame.setMinSize(80, 80);
        previewFrame.setPrefSize(80, 80);
        previewFrame.getStyleClass().add("settings-brand-preview-box");

        ListView<ObjectNode> list = new ListView<>(items);
        list.getStyleClass().add("approved-list-view");
        list.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(ObjectNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    int idx = items.indexOf(item) + 1;
                    Label lblTitle = new Label(String.format(Locale.ROOT, "#%02d  %s", Math.max(1, idx), textOf(item, "label", "Untitled")));
                    lblTitle.getStyleClass().add("bold-label");
                    Label lblUrl = new Label(textOf(item, "src"));
                    lblUrl.getStyleClass().add("muted-text");
                    setGraphic(new VBox(2, lblTitle, lblUrl));
                    setText(null);
                }
            }
        });
        HBox.setHgrow(list, Priority.ALWAYS);

        TextField txtSrc = new TextField();
        txtSrc.setPromptText(isCad ? "CAD URL (/api/public/showcase/media/...)" : "Photo URL (/api/public/showcase/media/... or assets/...)");
        txtSrc.getStyleClass().add("approved-input");
        HBox.setHgrow(txtSrc, Priority.ALWAYS);

        TextField txtLabel = new TextField();
        txtLabel.setPromptText(isCad ? "CAD Drawing Label" : "Photo Caption Label");
        txtLabel.getStyleClass().add("approved-input");
        HBox.setHgrow(txtLabel, Priority.ALWAYS);

        Runnable updatePreview = () -> loadMediaThumbnail(preview, txtSrc.getText());
        txtSrc.textProperty().addListener((o, a, b) -> updatePreview.run());

        list.getSelectionModel().selectedItemProperty().addListener((obs, oldSel, sel) -> {
            if (sel != null) {
                txtSrc.setText(textOf(sel, "src"));
                txtLabel.setText(textOf(sel, "label"));
            }
        });

        Button btnUpload = actionButton("Upload Image(s)", "attachment", "approved-indigo-button",
                () -> chooseAndUploadMultipleMedia(urls -> {
                    if (urls.size() == 1) {
                        txtSrc.setText(urls.getFirst());
                        if (safe(txtLabel.getText()).isBlank()) {
                            txtLabel.setText(textOf(selectedProduct, "name") + (isCad ? " CAD Drawing" : ""));
                        }
                        statusLabel.setText("Image uploaded. Click 'Add Entry' or 'Update Selected' to include it in this gallery.");
                        statusLabel.getStyleClass().setAll("status-pill", "status-positive");
                    } else {
                        String baseName = textOf(selectedProduct, "name", "Product");
                        int addedCount = 0;
                        for (String url : urls) {
                            boolean duplicate = items.stream().anyMatch(it -> url.equalsIgnoreCase(textOf(it, "src")));
                            if (!duplicate) {
                                ObjectNode entry = JSON.createObjectNode();
                                entry.put("src", url);
                                entry.put("label", baseName + (isCad ? " CAD Drawing " : " View ") + (items.size() + 1));
                                items.add(entry);
                                addedCount++;
                            }
                        }
                        statusLabel.setText("Uploaded and added " + addedCount + " image(s). Click 'Save & Apply Gallery' when finished.");
                        statusLabel.getStyleClass().setAll("status-pill", "status-positive");
                    }
                }));

        Button btnAdd = actionButton("Add Entry", "add", "approved-primary-button", () -> {
            String src = safe(txtSrc.getText());
            if (src.isBlank()) {
                statusLabel.setText("Warning: Image URL is empty. Upload an image or paste a URL first.");
                statusLabel.getStyleClass().setAll("status-pill", "status-warning");
                txtSrc.requestFocus();
                return;
            }
            boolean duplicate = items.stream().anyMatch(it -> src.equalsIgnoreCase(textOf(it, "src")));
            if (duplicate) {
                statusLabel.setText("Warning: This URL already exists in the list. Select it above and click 'Update Selected' to change its caption.");
                statusLabel.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            ObjectNode entry = JSON.createObjectNode();
            entry.put("src", src);
            entry.put("label", safe(txtLabel.getText(), textOf(selectedProduct, "name")));
            items.add(entry);
            list.getSelectionModel().select(entry);
            txtSrc.clear();
            txtLabel.clear();
            list.getSelectionModel().clearSelection();
            statusLabel.setText("Added entry '" + textOf(entry, "label") + "'. Click 'Save & Apply Gallery' when finished.");
            statusLabel.getStyleClass().setAll("status-pill", "status-positive");
        });

        Button btnUpdate = actionButton("Update Selected", "save", "approved-secondary-button", () -> {
            int idx = list.getSelectionModel().getSelectedIndex();
            if (idx < 0) {
                statusLabel.setText("Warning: Select an existing row from the list first before clicking 'Update Selected'.");
                statusLabel.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            String src = safe(txtSrc.getText());
            if (src.isBlank()) {
                statusLabel.setText("Warning: Image URL cannot be blank when updating a gallery entry.");
                statusLabel.getStyleClass().setAll("status-pill", "status-warning");
                txtSrc.requestFocus();
                return;
            }
            ObjectNode target = items.get(idx);
            target.put("src", src);
            target.put("label", safe(txtLabel.getText(), textOf(selectedProduct, "name")));
            list.refresh();
            statusLabel.setText("Updated entry #" + (idx + 1) + " ('" + textOf(target, "label") + "').");
            statusLabel.getStyleClass().setAll("status-pill", "status-positive");
        });

        Button btnDel = actionButton("Remove", "delete", "danger-button", () -> {
            ObjectNode sel = list.getSelectionModel().getSelectedItem();
            if (sel == null) {
                statusLabel.setText("Warning: Select an entry in the list first to remove it.");
                statusLabel.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            String removedLabel = textOf(sel, "label", textOf(sel, "src"));
            items.remove(sel);
            txtSrc.clear();
            txtLabel.clear();
            statusLabel.setText("Removed '" + removedLabel + "' from list. Click 'Save & Apply Gallery' to apply.");
            statusLabel.getStyleClass().setAll("status-pill", "status-positive");
        });

        Button btnUp = actionButton("Up", "previous", "approved-secondary-button", () -> moveGalleryItem(items, list, -1, statusLabel));
        Button btnDown = actionButton("Down", "next", "approved-secondary-button", () -> moveGalleryItem(items, list, 1, statusLabel));
        Button btnSetPrimary = actionButton("Set as Primary", "approve", "approved-secondary-button", () -> {
            ObjectNode sel = list.getSelectionModel().getSelectedItem();
            String src = sel != null ? textOf(sel, "src") : safe(txtSrc.getText());
            if (src.isBlank()) {
                statusLabel.setText("Warning: Select an image row first to set as the product's Primary Studio Photo.");
                statusLabel.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            txtProdImage.setText(src);
            commitProductFields();
            statusLabel.setText("Primary Studio Image URL updated to: " + src);
            statusLabel.getStyleClass().setAll("status-pill", "status-positive");
        });
        Button btnClear = actionButton("Clear", "reset", "approved-secondary-button", () -> {
            list.getSelectionModel().clearSelection();
            txtSrc.clear();
            txtLabel.clear();
            statusLabel.setText("Selection cleared. Paste or upload a new image URL and click 'Add Entry'.");
            statusLabel.getStyleClass().setAll("settings-field-hint");
        });

        HBox topListPreview = new HBox(10, list, previewFrame);
        topListPreview.setAlignment(Pos.CENTER_LEFT);
        VBox.setVgrow(topListPreview, Priority.ALWAYS);

        HBox urlRow = new HBox(8, txtSrc, btnUpload);
        urlRow.setAlignment(Pos.CENTER_LEFT);
        HBox labelRow = new HBox(8, txtLabel, btnAdd, btnUpdate, btnDel);
        labelRow.setAlignment(Pos.CENTER_LEFT);
        FlowPane utilityRow = new FlowPane(8, 6, btnUp, btnDown, btnSetPrimary, btnClear);
        utilityRow.setAlignment(Pos.CENTER_LEFT);
        for (Button b : List.of(btnUpload, btnAdd, btnUpdate, btnDel, btnUp, btnDown, btnSetPrimary, btnClear)) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }

        WorkflowFocusManager.install(List.of(txtSrc, txtLabel, btnAdd, btnUpdate));

        VBox box = new VBox(10, topListPreview, urlRow, labelRow, utilityRow);
        box.setPadding(new Insets(12));
        return new MediaEditorState(box, txtSrc, txtLabel, list);
    }

    private void moveGalleryItem(ObservableList<ObjectNode> list, ListView<ObjectNode> view, int delta, Label statusLabel) {
        int idx = view.getSelectionModel().getSelectedIndex();
        if (idx < 0) {
            statusLabel.setText("Warning: Select an item in the list first to reorder it.");
            statusLabel.getStyleClass().setAll("status-pill", "status-warning");
            return;
        }
        int target = idx + delta;
        if (target < 0 || target >= list.size()) return;
        ObjectNode item = list.remove(idx);
        list.add(target, item);
        view.getSelectionModel().select(target);
        statusLabel.setText("Moved '" + textOf(item, "label", "item") + "' to position #" + (target + 1) + ".");
        statusLabel.getStyleClass().setAll("status-pill", "status-positive");
    }

    private void loadMediaThumbnail(ImageView preview, String url) {
        if (preview == null) return;
        String raw = safe(url);
        if (raw.isBlank()) {
            preview.setImage(null);
            return;
        }
        String resolved = raw.startsWith("/") ? safe(ConfigManager.getDataApiBaseUrl()) + raw : raw;
        if (resolved.startsWith("http://") || resolved.startsWith("https://")) {
            try {
                preview.setImage(new Image(resolved, 72, 72, true, true, true));
                return;
            } catch (Exception ignored) {}
        }
        preview.setImage(null);
    }

    private void openProductTechTablesDialog() {
        if (selectedProduct == null) {
            showWarning("Select or create a product first before editing Standards, BOM & Dimensions.");
            return;
        }
        OwnedDialog<ButtonType> dlg = new OwnedDialog<>(dialogHostNode());
        dlg.setTitle("Technical Specs, Standards & BOM — " + textOf(selectedProduct, "name"));
        dlg.setHeaderText("Edit structured Standards Rows, Bill of Materials (BOM), and Dimensional Matrix JSON.");
        DialogPane dp = dlg.getDialogPane();
        dp.setPrefSize(920, 620);
        ButtonType saveBtnType = new ButtonType("Save Tech Specs", ButtonBar.ButtonData.OK_DONE);
        dp.getButtonTypes().addAll(saveBtnType, ButtonType.CANCEL);

        Label lblTechStatus = new Label("Edit Standards or BOM rows directly, or fine-tune Dimensional Matrix JSON below.");
        lblTechStatus.setWrapText(true);
        lblTechStatus.getStyleClass().add("settings-field-hint");

        // Tab 1: Standards Structured Editor
        ObservableList<ObjectNode> standardsList = FXCollections.observableArrayList();
        for (ObjectNode n : asObjectList(selectedProduct.withArray("standards"))) standardsList.add(n.deepCopy());
        TableView<ObjectNode> tblStd = new TableView<>(standardsList);
        tblStd.getStyleClass().addAll("approved-table", "entity-table");
        tblStd.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<ObjectNode, String> colStdItem = new TableColumn<>("Specification Item");
        colStdItem.setCellValueFactory(c -> new ReadOnlyStringWrapper(textOf(c.getValue(), "item")));
        TableColumn<ObjectNode, String> colStdVal = new TableColumn<>("Standard / Coverage");
        colStdVal.setCellValueFactory(c -> new ReadOnlyStringWrapper(textOf(c.getValue(), "std")));
        tblStd.getColumns().setAll(List.of(colStdItem, colStdVal));
        VBox.setVgrow(tblStd, Priority.ALWAYS);

        TextField txtStdItem = new TextField();
        txtStdItem.setPromptText("Specification Item (e.g. Testing Std)");
        txtStdItem.getStyleClass().add("approved-input");
        TextField txtStdVal = new TextField();
        txtStdVal.setPromptText("Standard / Value (e.g. API 598 / BS 6755)");
        txtStdVal.getStyleClass().add("approved-input");
        HBox.setHgrow(txtStdItem, Priority.ALWAYS);
        HBox.setHgrow(txtStdVal, Priority.ALWAYS);

        tblStd.getSelectionModel().selectedItemProperty().addListener((o, a, sel) -> {
            if (sel != null) {
                txtStdItem.setText(textOf(sel, "item"));
                txtStdVal.setText(textOf(sel, "std"));
            }
        });
        Button btnStdAdd = actionButton("Add Row", "add", "approved-primary-button", () -> {
            String k = safe(txtStdItem.getText());
            String v = safe(txtStdVal.getText());
            if (k.isBlank() || v.isBlank()) {
                lblTechStatus.setText("Warning: Both Specification Item and Standard value are required.");
                lblTechStatus.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            ObjectNode row = JSON.createObjectNode().put("item", k).put("std", v);
            standardsList.add(row);
            txtStdItem.clear();
            txtStdVal.clear();
            lblTechStatus.setText("Added Standards row '" + k + "'.");
            lblTechStatus.getStyleClass().setAll("status-pill", "status-positive");
        });
        Button btnStdUpdate = actionButton("Update Row", "save", "approved-secondary-button", () -> {
            ObjectNode sel = tblStd.getSelectionModel().getSelectedItem();
            if (sel == null) {
                lblTechStatus.setText("Warning: Select a Standards row from the table first to update.");
                lblTechStatus.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            String k = safe(txtStdItem.getText());
            String v = safe(txtStdVal.getText());
            if (k.isBlank() || v.isBlank()) {
                lblTechStatus.setText("Warning: Specification Item and Standard value cannot be blank.");
                lblTechStatus.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            sel.put("item", k);
            sel.put("std", v);
            tblStd.refresh();
            lblTechStatus.setText("Updated Standards row '" + k + "'.");
            lblTechStatus.getStyleClass().setAll("status-pill", "status-positive");
        });
        Button btnStdDel = actionButton("Remove Row", "delete", "danger-button", () -> {
            ObjectNode sel = tblStd.getSelectionModel().getSelectedItem();
            if (sel == null) {
                lblTechStatus.setText("Warning: Select a Standards row first to remove it.");
                lblTechStatus.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            standardsList.remove(sel);
            txtStdItem.clear();
            txtStdVal.clear();
            lblTechStatus.setText("Removed Standards row.");
            lblTechStatus.getStyleClass().setAll("status-pill", "status-positive");
        });
        VBox stdTabBox = new VBox(10, tblStd, new HBox(8, txtStdItem, txtStdVal, btnStdAdd, btnUpdate(btnStdUpdate), btnStdDel));
        stdTabBox.setPadding(new Insets(10));

        // Tab 2: BOM Structured Editor
        ObservableList<ObjectNode> bomList = FXCollections.observableArrayList();
        for (ObjectNode n : asObjectList(selectedProduct.withArray("bom"))) bomList.add(n.deepCopy());
        TableView<ObjectNode> tblBom = new TableView<>(bomList);
        tblBom.getStyleClass().addAll("approved-table", "entity-table");
        tblBom.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<ObjectNode, String> colPart = new TableColumn<>("Component Part");
        colPart.setCellValueFactory(c -> new ReadOnlyStringWrapper(textOf(c.getValue(), "part")));
        TableColumn<ObjectNode, String> colWcb = new TableColumn<>("Carbon Steel (WCB)");
        colWcb.setCellValueFactory(c -> new ReadOnlyStringWrapper(textOf(c.getValue(), "wcb")));
        TableColumn<ObjectNode, String> colCf8 = new TableColumn<>("SS 304 (CF8)");
        colCf8.setCellValueFactory(c -> new ReadOnlyStringWrapper(textOf(c.getValue(), "cf8")));
        TableColumn<ObjectNode, String> colCf8m = new TableColumn<>("SS 316 (CF8M)");
        colCf8m.setCellValueFactory(c -> new ReadOnlyStringWrapper(textOf(c.getValue(), "cf8m")));
        tblBom.getColumns().setAll(List.of(colPart, colWcb, colCf8, colCf8m));
        VBox.setVgrow(tblBom, Priority.ALWAYS);

        TextField txtPart = new TextField(); txtPart.setPromptText("Part Name");
        TextField txtWcb = new TextField(); txtWcb.setPromptText("WCB Grade");
        TextField txtCf8 = new TextField(); txtCf8.setPromptText("CF8 Grade");
        TextField txtCf8m = new TextField(); txtCf8m.setPromptText("CF8M Grade");
        for (TextField tf : List.of(txtPart, txtWcb, txtCf8, txtCf8m)) {
            tf.getStyleClass().add("approved-input");
            HBox.setHgrow(tf, Priority.ALWAYS);
        }
        tblBom.getSelectionModel().selectedItemProperty().addListener((o, a, sel) -> {
            if (sel != null) {
                txtPart.setText(textOf(sel, "part"));
                txtWcb.setText(textOf(sel, "wcb"));
                txtCf8.setText(textOf(sel, "cf8"));
                txtCf8m.setText(textOf(sel, "cf8m"));
            }
        });
        Button btnBomAdd = actionButton("Add Row", "add", "approved-primary-button", () -> {
            String p = safe(txtPart.getText());
            if (p.isBlank()) {
                lblTechStatus.setText("Warning: Component Part name is required to add a BOM row.");
                lblTechStatus.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            ObjectNode row = JSON.createObjectNode()
                    .put("part", p).put("wcb", safe(txtWcb.getText()))
                    .put("cf8", safe(txtCf8.getText())).put("cf8m", safe(txtCf8m.getText()));
            bomList.add(row);
            txtPart.clear(); txtWcb.clear(); txtCf8.clear(); txtCf8m.clear();
            lblTechStatus.setText("Added BOM row '" + p + "'.");
            lblTechStatus.getStyleClass().setAll("status-pill", "status-positive");
        });
        Button btnBomUpdate = actionButton("Update Row", "save", "approved-secondary-button", () -> {
            ObjectNode sel = tblBom.getSelectionModel().getSelectedItem();
            if (sel == null) {
                lblTechStatus.setText("Warning: Select a BOM row from the table first to update.");
                lblTechStatus.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            String p = safe(txtPart.getText());
            if (p.isBlank()) {
                lblTechStatus.setText("Warning: Component Part name cannot be blank.");
                lblTechStatus.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            sel.put("part", p).put("wcb", safe(txtWcb.getText())).put("cf8", safe(txtCf8.getText())).put("cf8m", safe(txtCf8m.getText()));
            tblBom.refresh();
            lblTechStatus.setText("Updated BOM row '" + p + "'.");
            lblTechStatus.getStyleClass().setAll("status-pill", "status-positive");
        });
        Button btnBomDel = actionButton("Remove Row", "delete", "danger-button", () -> {
            ObjectNode sel = tblBom.getSelectionModel().getSelectedItem();
            if (sel == null) {
                lblTechStatus.setText("Warning: Select a BOM row first to remove it.");
                lblTechStatus.getStyleClass().setAll("status-pill", "status-warning");
                return;
            }
            bomList.remove(sel);
            txtPart.clear(); txtWcb.clear(); txtCf8.clear(); txtCf8m.clear();
            lblTechStatus.setText("Removed BOM row.");
            lblTechStatus.getStyleClass().setAll("status-pill", "status-positive");
        });
        HBox bomInputs = new HBox(8, txtPart, txtWcb, txtCf8, txtCf8m);
        HBox bomActions = new HBox(8, btnBomAdd, btnBomUpdate, btnBomDel);
        VBox bomTabBox = new VBox(10, tblBom, bomInputs, bomActions);
        bomTabBox.setPadding(new Insets(10));

        // Tab 3: Dimensional Matrix JSON + live Validate button
        TextArea txtDimensionsJson = new TextArea();
        try {
            txtDimensionsJson.setText(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(selectedProduct.with("dimensions")));
        } catch (Exception ignored) {}
        Button btnValidateJson = actionButton("Validate JSON Syntax", "validate", "approved-secondary-button", () -> {
            try {
                JsonNode parsed = JSON.readTree(safe(txtDimensionsJson.getText(), "{}"));
                if (!parsed.isObject()) {
                    lblTechStatus.setText("Error: Dimensional Matrix must be a JSON object { ... }.");
                    lblTechStatus.getStyleClass().setAll("status-pill", "status-danger");
                    return;
                }
                txtDimensionsJson.setText(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(parsed));
                lblTechStatus.setText("Dimensional Matrix JSON syntax is valid.");
                lblTechStatus.getStyleClass().setAll("status-pill", "status-positive");
            } catch (Exception ex) {
                lblTechStatus.setText("JSON Syntax Error: " + messageOf(ex));
                lblTechStatus.getStyleClass().setAll("status-pill", "status-danger");
            }
        });
        VBox dimBox = wrapTextAreaTab("Class-indexed dimension tables JSON object (e.g. { \"150#\": [ ... ] }):", txtDimensionsJson);
        dimBox.getChildren().add(btnValidateJson);

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getStyleClass().addAll("erp-inspection-tabs", "approved-tab-pane");
        tabs.getTabs().addAll(
                new Tab("Standards Rows", stdTabBox),
                new Tab("Bill of Materials (BOM)", bomTabBox),
                new Tab("Dimensional Matrix", dimBox)
        );
        VBox.setVgrow(tabs, Priority.ALWAYS);

        VBox content = new VBox(10, lblTechStatus, tabs);
        content.setPadding(new Insets(12));
        dp.setContent(content);

        // Pre-close validation guard so invalid JSON never discards user edits
        final JsonNode[] validatedDims = new JsonNode[1];
        Node saveNode = dp.lookupButton(saveBtnType);
        if (saveNode instanceof Button saveBtn) {
            saveBtn.addEventFilter(javafx.event.ActionEvent.ACTION, ev -> {
                try {
                    String rawDim = safe(txtDimensionsJson.getText(), "{}");
                    JsonNode parsed = JSON.readTree(rawDim);
                    if (!parsed.isObject()) {
                        tabs.getSelectionModel().select(2);
                        lblTechStatus.setText("Error: Dimensional Matrix must be a valid JSON object { ... }.");
                        lblTechStatus.getStyleClass().setAll("status-pill", "status-danger");
                        ev.consume();
                        return;
                    }
                    validatedDims[0] = parsed;
                } catch (Exception ex) {
                    tabs.getSelectionModel().select(2);
                    lblTechStatus.setText("Cannot save — Invalid JSON syntax in Dimensional Matrix: " + messageOf(ex));
                    lblTechStatus.getStyleClass().setAll("status-pill", "status-danger");
                    ev.consume();
                }
            });
        }

        Optional<ButtonType> res = dlg.showAndWait();
        if (res.isPresent() && res.get() == saveBtnType && validatedDims[0] != null) {
            writeArray(selectedProduct, "standards", standardsList);
            writeArray(selectedProduct, "bom", bomList);
            selectedProduct.set("dimensions", validatedDims[0]);
            updateProductGalleryLabel(selectedProduct);
            markDirty(true);
            setProdStatus("Updated " + standardsList.size() + " standard(s) & " + bomList.size() + " BOM rows. Click 'Save Product & Publish Live' to publish.", "status-positive");
        }
    }

    private static Button btnUpdate(Button b) {
        b.setMinWidth(Region.USE_PREF_SIZE);
        return b;
    }

    private VBox wrapTextAreaTab(String hint, TextArea area) {
        VBox.setVgrow(area, Priority.ALWAYS);
        VBox box = new VBox(8, new Label(hint), area);
        box.setPadding(new Insets(10));
        return box;
    }

    /* =========================================================================
       SMALL UI & JSON UTILITIES
       ========================================================================= */
    private void addBlankProduct() {
        int nextId = productItems.stream().mapToInt(p -> p.path("id").asInt(0)).max().orElse(0) + 1;
        ObjectNode prod = JSON.createObjectNode();
        prod.put("id", nextId);
        prod.put("slug", "new-product-" + nextId);
        prod.put("name", "New Hydrotest Product");
        prod.put("subtitle", "Industrial Grade Specification");
        prod.put("category", productCategoryIds().isEmpty() ? "valves" : productCategoryIds().getFirst());
        prod.put("schematic", "ball");
        prod.put("image", "assets/images/products/ball-valve-gear.png");
        prod.set("images", JSON.createArrayNode());
        prod.set("cadImages", JSON.createArrayNode());
        prod.put("sizeRange", "NPS 1/2\" – 12\"");
        prod.set("pressureClasses", JSON.createArrayNode().add("150#").add("300#"));
        prod.set("materials", JSON.createArrayNode().add("WCB").add("CF8M"));
        prod.set("endConnections", JSON.createArrayNode().add("RF Flanged"));
        prod.put("standardsBadge", "API 598 • ISO 9001:2015");
        prod.put("summary", "Engineered industrial piping component.");
        prod.put("applications", "Oil & Gas, Chemical & Process Pipelines");
        prod.set("features", JSON.createArrayNode());
        prod.set("standards", JSON.createArrayNode());
        prod.set("bom", JSON.createArrayNode());
        prod.set("dimensions", JSON.createObjectNode());
        prod.put("active", true);
        prod.put("flagship", false);
        prod.put("sortOrder", productItems.size() + 1);
        productItems.add(prod);
        syncProductsArrayFromList();
        lstProducts.getSelectionModel().select(prod);
        markDirty(true);
    }

    private void deleteSelectedProduct() {
        if (selectedProduct == null) return;
        if (AppDialogService.destructive(dialogHostNode(), "Remove Product", "Delete Website Catalog Product?",
                "Remove '" + textOf(selectedProduct, "name") + "' from Website Catalog? Click Publish Live Now afterward to update website.", "Remove Product")) {
            productItems.remove(selectedProduct);
            syncProductsArrayFromList();
            if (!productItems.isEmpty()) lstProducts.getSelectionModel().selectFirst();
            markDirty(true);
        }
    }

    private void addBlankSlide() {
        ObjectNode slide = JSON.createObjectNode();
        int idx = slideItems.size() + 1;
        slide.put("id", "slide-" + idx);
        slide.put("tabLabel", String.format(Locale.ROOT, "%02d Series", idx));
        slide.put("divisionTheme", "valves");
        slide.put("chipTop", "ISO 9001 : 2015");
        slide.put("chipBottom", "API 598 Tested");
        slide.put("badge", "JASVI INDUSTRIES • HYDROTEST SOLUTIONS");
        slide.put("title", "New Featured Product Line");
        slide.put("subtitle", "Precision engineered for demanding industrial process service.");
        slide.put("ctaPrimaryText", "Explore Catalog");
        slide.put("ctaPrimaryLink", "products.html");
        slide.put("ctaSecondaryText", "Contact Us");
        slide.put("ctaSecondaryLink", "contact.html");
        slide.put("heroImage", "assets/images/products/ball-valve-gear.png");
        slide.put("active", true);
        slide.put("sortOrder", idx);
        slide.set("stats", JSON.createArrayNode());
        slideItems.add(slide);
        syncSlidesArrayFromList();
        lstSlides.getSelectionModel().select(slide);
        markDirty(true);
    }

    private void deleteSelectedSlide() {
        if (selectedSlide == null || slideItems.size() <= 1) {
            showWarning("At least one Hero slide must remain active.");
            return;
        }
        if (AppDialogService.destructive(dialogHostNode(), "Remove Hero Slide", "Delete Hero 3D Slide?",
                "Remove '" + textOf(selectedSlide, "tabLabel") + "' from Hero 3D Slider?", "Remove Slide")) {
            slideItems.remove(selectedSlide);
            syncSlidesArrayFromList();
            lstSlides.getSelectionModel().selectFirst();
            markDirty(true);
        }
    }

    private void installAllStudioFocusChains() {
        // Install explicit per-tab focus traversal chains so keyboard Tab never leaks across hidden tabs or TextAreas
        if (txtProdName != null) {
            WorkflowFocusManager.install(List.of(
                    chkProdActive, chkProdFlagship, txtProdName, txtProdSlug, cmbProdCategory,
                    txtProdStandardsBadge, txtProdSizeRange, txtProdClasses, txtProdMaterials,
                    txtProdEnds, txtProdSubtitle, txtProdImage, txtProdApplications,
                    txtProdSummary, txtProdFeatures
            ));
        }
        if (txtSlideTabLabel != null) {
            WorkflowFocusManager.install(List.of(
                    chkSlideActive, txtSlideTabLabel, cmbSlideTheme, txtSlideChipTop, txtSlideChipBottom,
                    txtSlideBadge, txtSlideTitle, txtSlideSubtitle, txtSlideCta1Text, txtSlideCta1Link,
                    txtSlideCta2Text, txtSlideCta2Link, txtSlideImage,
                    txtStatLabel[0], txtStatValue[0], txtStatLabel[1], txtStatValue[1], txtStatLabel[2], txtStatValue[2]
            ));
        }
        if (txtPhoneDisplay != null) {
            WorkflowFocusManager.install(List.of(
                    txtPhoneDisplay, txtPhoneRaw, txtPhone2Display, txtPhone2Raw, txtEmail, txtEmail2,
                    txtOfficeAddress, txtOfficeMapUrl, txtFactoryAddress, txtFactoryMapUrl, txtMapEmbedUrl
            ));
        }
        if (txtBrandLogoUrl != null) {
            WorkflowFocusManager.install(List.of(
                    txtBrandLogoUrl, chkLinkedinEnabled, chkDirectInquiryEnabled, txtFaviconUrl,
                    txtCompanyName, txtIsoBadge, txtHeroSlogan, txtTagline, txtWebsiteUrl, txtCopyrightYear,
                    txtFooterSummary, txtLinkedinUrl, txtDirectInquiryLabel,
                    txtYoutubeUrl, txtInstagramUrl, txtFacebookUrl, txtIndiamartUrl
            ));
        }
    }

    private String validateSelectedProductDraft() {
        if (selectedProduct == null) return "Select or create a product first.";
        if (safe(txtProdName.getText()).isBlank()) return "Product Name is required before saving.";
        String slug = safe(txtProdSlug.getText());
        if (slug.isBlank()) {
            slug = uniqueSlugFor(slugify(txtProdName.getText()), selectedProduct);
            txtProdSlug.setText(slug);
        } else {
            slug = slugify(slug);
            txtProdSlug.setText(slug);
        }
        for (ObjectNode other : productItems) {
            if (other != selectedProduct && slug.equalsIgnoreCase(textOf(other, "slug"))) {
                return "URL Slug '" + slug + "' is already used by product '" + textOf(other, "name") + "'. Choose a unique slug.";
            }
        }
        return null;
    }

    private String validateCatalogForPublish() {
        Set<String> seenSlugs = new HashSet<>();
        for (int i = 0; i < productItems.size(); i++) {
            ObjectNode p = productItems.get(i);
            String name = textOf(p, "name");
            if (name.isBlank()) {
                lstProducts.getSelectionModel().select(p);
                return "Product #" + (i + 1) + " is missing a Product Name. Enter a name or delete it before publishing.";
            }
            String slug = slugify(textOf(p, "slug", name));
            p.put("slug", slug);
            if (!seenSlugs.add(slug.toLowerCase(Locale.ROOT))) {
                lstProducts.getSelectionModel().select(p);
                return "Duplicate URL Slug '" + slug + "' on product '" + name + "'. Each product must have a unique slug.";
            }
            String cat = slugify(textOf(p, "category", "valves"));
            p.put("category", cat);
            ensureCategoryExistsFor(cat);
        }
        refreshCategoryComboChoices();
        return null;
    }

    private void ensureCategoryExistsFor(String rawCat) {
        String id = slugify(safe(rawCat, "valves"));
        ArrayNode cats = rootNode.withArray("categories");
        for (JsonNode n : cats) {
            if (id.equalsIgnoreCase(n.path("id").asText(""))) return;
        }
        String label = Arrays.stream(id.split("-"))
                .filter(s -> !s.isBlank())
                .map(s -> Character.toUpperCase(s.charAt(0)) + s.substring(1))
                .reduce((a, b) -> a + " " + b).orElse("Valves");
        cats.add(JSON.createObjectNode().put("id", id).put("name", label));
    }

    private String uniqueSlugFor(String baseSlug, ObjectNode current) {
        String base = baseSlug == null || baseSlug.isBlank() ? "product" : baseSlug;
        Set<String> used = new HashSet<>();
        for (ObjectNode p : productItems) {
            if (p != current) used.add(textOf(p, "slug").toLowerCase(Locale.ROOT));
        }
        if (!used.contains(base.toLowerCase(Locale.ROOT))) return base;
        int n = 2;
        while (used.contains((base + "-" + n).toLowerCase(Locale.ROOT))) n++;
        return base + "-" + n;
    }

    private void setProdStatus(String text, String pillClass) {
        if (lblProdEditorStatus == null) return;
        lblProdEditorStatus.setText(text);
        if (pillClass == null || pillClass.isBlank()) {
            lblProdEditorStatus.getStyleClass().setAll("settings-field-hint");
        } else {
            lblProdEditorStatus.getStyleClass().setAll("status-pill", pillClass);
        }
    }

    private void moveSelectedItem(ObservableList<ObjectNode> list, ListView<ObjectNode> view, int delta, Runnable syncFn) {
        int idx = view.getSelectionModel().getSelectedIndex();
        int target = idx + delta;
        if (idx < 0 || target < 0 || target >= list.size()) return;
        ObjectNode item = list.remove(idx);
        list.add(target, item);
        syncFn.run();
        view.getSelectionModel().select(target);
        markDirty(true);
    }

    private void syncProductsArrayFromList() {
        for (int i = 0; i < productItems.size(); i++) productItems.get(i).put("sortOrder", i + 1);
        writeArray(rootNode, "products", productItems);
        refreshKpis();
    }

    private void syncSlidesArrayFromList() {
        for (int i = 0; i < slideItems.size(); i++) slideItems.get(i).put("sortOrder", i + 1);
        writeArray(rootNode, "heroSlides", slideItems);
        refreshKpis();
    }

    private void refreshCategoryComboChoices() {
        List<String> ids = productCategoryIds();
        if (ids.isEmpty()) ids = List.of("valves", "flanges", "fasteners", "gaskets", "hoses");
        if (cmbProdCategory != null) {
            String current = cmbProdCategory.getValue();
            List<String> prodOptions = new ArrayList<>(ids);
            if (current != null && !current.isBlank() && !prodOptions.contains(current)) {
                prodOptions.add(current);
            }
            cmbProdCategory.getItems().setAll(prodOptions);
            if (current != null && !current.isBlank()) cmbProdCategory.setValue(current);
        }
        if (cmbSlideTheme != null) {
            String currentTheme = cmbSlideTheme.getValue();
            List<String> slideOptions = new ArrayList<>(ids);
            if (currentTheme != null && !currentTheme.isBlank() && !slideOptions.contains(currentTheme)) {
                slideOptions.add(currentTheme);
            }
            cmbSlideTheme.getItems().setAll(slideOptions);
            if (currentTheme != null && !currentTheme.isBlank()) cmbSlideTheme.setValue(currentTheme);
        }
        refreshKpis();
    }

    private List<String> productCategoryIds() {
        List<String> ids = new ArrayList<>();
        for (JsonNode n : rootNode.withArray("categories")) {
            String id = n.path("id").asText("").trim();
            if (!id.isBlank() && !"all".equals(id)) ids.add(id);
        }
        return ids;
    }

    private void refreshLogoPreview() {
        if (txtBrandLogoUrl == null || lblLogoStatus == null) return;
        String url = safe(txtBrandLogoUrl.getText());
        if (url.isBlank()) {
            lblLogoStatus.setText("Using built-in Jasvi orbital 'J' monogram SVG");
            if (imgLogoPreview != null) imgLogoPreview.setImage(null);
            return;
        }
        lblLogoStatus.setText("Custom Website Logo: " + url);
        String resolved = url.startsWith("/") ? safe(ConfigManager.getDataApiBaseUrl()) + url : url;
        if (imgLogoPreview != null && (resolved.startsWith("http://") || resolved.startsWith("https://"))) {
            try {
                imgLogoPreview.setImage(new Image(resolved, 56, 56, true, true, true));
            } catch (Exception ignored) {}
        }
    }

    private void refreshKpis() {
        long activeProducts = productItems.stream().filter(p -> !p.has("active") || p.path("active").asBoolean(true)).count();
        long hiddenProducts = Math.max(0, productItems.size() - activeProducts);
        long activeSlides = slideItems.stream().filter(s -> !s.has("active") || s.path("active").asBoolean(true)).count();
        long hiddenSlides = Math.max(0, slideItems.size() - activeSlides);
        int divisionCount = productCategoryIds().size();
        long mediaCount = productItems.stream().mapToLong(p -> 1 + p.withArray("images").size() + p.withArray("cadImages").size()).sum();
        if (!safe(txtBrandLogoUrl != null ? txtBrandLogoUrl.getText() : "").isBlank()) mediaCount++;
        if (lblKpiProducts != null) lblKpiProducts.setText(activeProducts + " / " + productItems.size());
        if (lblKpiSlides != null) lblKpiSlides.setText(activeSlides + " / " + slideItems.size());
        if (lblKpiMedia != null) lblKpiMedia.setText(mediaCount + " Assets");
        if (lblKpiSync != null) lblKpiSync.setText(dirty ? "Unsaved Draft" : "Synced Live");
        if (lblProdLiveCount != null) lblProdLiveCount.setText(activeProducts + " Live");
        if (lblProdHiddenCount != null) lblProdHiddenCount.setText(hiddenProducts + " Hidden");
        if (lblProdCategoryCount != null) lblProdCategoryCount.setText(divisionCount + (divisionCount == 1 ? " Division" : " Divisions"));
        if (lblSlideLiveCount != null) lblSlideLiveCount.setText(activeSlides + " Live");
        if (lblSlideHiddenCount != null) lblSlideHiddenCount.setText(hiddenSlides + " Hidden");
    }

    private void updateProductGalleryLabel(ObjectNode prod) {
        if (lblProdGallerySummary == null || prod == null) return;
        lblProdGallerySummary.setText(String.format(Locale.ROOT,
                "Gallery: %d photos • %d CAD drawings • %d BOM rows",
                prod.withArray("images").size(),
                prod.withArray("cadImages").size(),
                prod.withArray("bom").size()));
    }

    private void markDirty(boolean value) {
        this.dirty = value;
        refreshKpis();
    }

    private ObjectNode ensureValidSchema(String raw) {
        try {
            if (raw != null && !raw.isBlank()) {
                JsonNode parsed = JSON.readTree(raw);
                if (parsed instanceof ObjectNode obj && obj.has("products") && obj.path("products").isArray()) {
                    return obj;
                }
            }
        } catch (Exception ignored) {}

        ObjectNode empty = JSON.createObjectNode();
        empty.put("catalogSchemaVersion", 2);
        empty.put("version", 2);
        empty.put("siteConfig", JSON.createObjectNode());
        empty.set("heroSlides", JSON.createArrayNode());
        ArrayNode cats = JSON.createArrayNode();
        cats.add(JSON.createObjectNode().put("id", "valves").put("name", "Industrial Valves"));
        cats.add(JSON.createObjectNode().put("id", "flanges").put("name", "Flanges"));
        cats.add(JSON.createObjectNode().put("id", "fasteners").put("name", "Fasteners"));
        cats.add(JSON.createObjectNode().put("id", "gaskets").put("name", "Gaskets"));
        cats.add(JSON.createObjectNode().put("id", "hoses").put("name", "Hose Pipes"));
        empty.set("categories", cats);
        empty.set("products", JSON.createArrayNode());
        return empty;
    }

    private Button actionButton(String text, String iconSemantic, String extraClass, Runnable handler) {
        Button b = new Button(text);
        b.getStyleClass().addAll("approved-button", extraClass);
        UiActionIcons.apply(b, iconSemantic, text);
        b.setOnAction(e -> handler.run());
        return b;
    }

    private GridPane createTwoColFormGrid() {
        GridPane g = new GridPane();
        g.setHgap(14);
        g.setVgap(10);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setPercentWidth(50);
        c1.setHgrow(Priority.ALWAYS);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setPercentWidth(50);
        c2.setHgrow(Priority.ALWAYS);
        g.getColumnConstraints().addAll(c1, c2);
        return g;
    }

    private void addFormField(GridPane g, int col, int row, String labelText, String iconSemantic, Node input) {
        Label lbl = new Label(labelText, IconFactory.compactIcon(iconSemantic, 13));
        lbl.getStyleClass().addAll("settings-form-label", "bold-label");
        lbl.setGraphicTextGap(6);
        if (input instanceof TextInputControl || input instanceof ComboBox<?>) {
            input.getStyleClass().add("approved-input");
        }
        VBox cell = new VBox(4, lbl, input);
        GridPane.setHgrow(cell, Priority.ALWAYS);
        g.add(cell, col, row);
    }

    private void addFullRowField(GridPane g, int row, String labelText, String iconSemantic, Node input) {
        Label lbl = new Label(labelText, IconFactory.compactIcon(iconSemantic, 13));
        lbl.getStyleClass().addAll("settings-form-label", "bold-label");
        lbl.setGraphicTextGap(6);
        if (input instanceof TextInputControl || input instanceof ComboBox<?>) {
            input.getStyleClass().add("approved-input");
        }
        VBox cell = new VBox(4, lbl, input);
        GridPane.setHgrow(cell, Priority.ALWAYS);
        g.add(cell, 0, row, 2, 1);
    }

    private Region wrapFormScrollIfNeeded(Region content) {
        return embeddedMode ? content : wrapFormScroll(content);
    }

    private ScrollPane wrapFormScroll(Region content) {
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.getStyleClass().add("clean-scroll");
        return sp;
    }

    private static List<ObjectNode> asObjectList(ArrayNode arr) {
        List<ObjectNode> out = new ArrayList<>();
        if (arr != null) {
            for (JsonNode n : arr) {
                if (n instanceof ObjectNode o) out.add(o);
            }
        }
        return out;
    }

    private static void writeArray(ObjectNode target, String key, List<ObjectNode> list) {
        ArrayNode arr = JSON.createArrayNode();
        for (ObjectNode o : list) arr.add(o);
        target.set(key, arr);
    }

    private static void setArrayFromList(ObjectNode target, String key, List<String> vals) {
        ArrayNode arr = JSON.createArrayNode();
        for (String v : vals) arr.add(v);
        target.set(key, arr);
    }

    private static String textOf(ObjectNode n, String key) {
        return textOf(n, key, "");
    }

    private static String textOf(ObjectNode n, String key, String fallback) {
        if (n == null || !n.has(key) || n.get(key).isNull()) return fallback;
        String val = n.get(key).asText("");
        return val.isBlank() ? fallback : val;
    }

    private static String joinArray(JsonNode arr, String sep) {
        if (arr == null || !arr.isArray()) return "";
        List<String> parts = new ArrayList<>();
        for (JsonNode n : arr) {
            String v = n.asText("").trim();
            if (!v.isBlank()) parts.add(v);
        }
        return String.join(sep, parts);
    }

    private static List<String> splitCsv(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isBlank()).toList();
    }

    private static List<String> splitLines(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split("\\R")).map(String::trim).filter(s -> !s.isBlank()).toList();
    }

    private static String slugify(String raw) {
        String s = safe(raw).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.isBlank() ? "product" : s;
    }

    private static String joinNonBlank(String sep, String... vals) {
        return Arrays.stream(vals).map(WebsiteCatalogStudioDialog::safe).filter(s -> !s.isBlank())
                .reduce((a, b) -> a + sep + b).orElse("");
    }

    private static String safe(String v) {
        return v == null ? "" : v.trim();
    }

    private static String safe(String v, String def) {
        String s = safe(v);
        return s.isBlank() ? def : s;
    }

    private static String messageOf(Throwable t) {
        Throwable c = t;
        while (c != null && safe(c.getMessage()).isBlank() && c.getCause() != c) c = c.getCause();
        return c == null || safe(c.getMessage()).isBlank() ? "Unexpected error." : c.getMessage();
    }

    private void showWarning(String message) {
        Alert alert = new OwnedAlert(Alert.AlertType.WARNING, message, ButtonType.OK);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    private void showError(String message) {
        Alert alert = new OwnedAlert(Alert.AlertType.ERROR, message, ButtonType.OK);
        alert.setHeaderText(null);
        alert.showAndWait();
    }
}
