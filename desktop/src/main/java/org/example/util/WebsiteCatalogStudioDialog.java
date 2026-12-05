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
        TabPane tabs = buildStudioTabPane();
        if (embedded) {
            tabs.setMinHeight(600);
            tabs.setPrefHeight(660);
        }
        VBox content = new VBox(12);
        content.setPadding(embedded ? new Insets(4, 2, 12, 2) : new Insets(12, 16, 14, 16));
        content.getStyleClass().add("settings-section-container");
        content.getChildren().addAll(
                buildTopActionStrip(),
                buildKpiStrip(),
                tabs
        );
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
        Button btnReload = actionButton("Reload", "refresh", "approved-secondary-button", this::loadRemoteShowcaseAsync);
        Button btnPreview = actionButton("Preview Website", "view", "approved-indigo-button", this::openPreviewWebsite);
        Button btnPublish = actionButton("Publish Live Now", "publish", "approved-primary-button", this::publishShowcaseAsync);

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
        lstProducts.getStyleClass().add("approved-list-view");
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
        chkProdFlagship = new CheckBox("Feature in Home Spotlight");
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
                }));
        HBox.setHgrow(txtProdImage, Priority.ALWAYS);
        HBox imageRow = new HBox(8, txtProdImage, btnUploadMain);
        imageRow.setAlignment(Pos.CENTER_LEFT);

        Button btnManageMedia = actionButton("Manage Photo & CAD Gallery", "view", "approved-secondary-button", this::openProductGalleryDialog);
        Button btnManageTech = actionButton("Edit Standards, BOM & Dimensions", "settings", "approved-secondary-button", this::openProductTechTablesDialog);
        HBox deepEditors = new HBox(10, btnManageMedia, btnManageTech);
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

        VBox rightContent = new VBox(12, toggleRow, grid, lblProdGallerySummary, deepEditors);
        rightContent.setPadding(new Insets(14));
        ScrollPane rightScroll = wrapFormScroll(rightContent);

        SplitPane split = new SplitPane(leftPane, rightScroll);
        split.setDividerPositions(0.32);
        split.setPadding(new Insets(10, 0, 0, 0));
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
        txtProdName.focusedProperty().addListener((o, had, focused) -> {
            if (!focused && selectedProduct != null && safe(txtProdSlug.getText()).isBlank()) {
                txtProdSlug.setText(slugify(txtProdName.getText()));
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
        lstSlides.getStyleClass().add("approved-list-view");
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
        SplitPane split = new SplitPane(left, wrapFormScroll(rightContent));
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
        return wrapFormScroll(box);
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
        return wrapFormScroll(box);
    }

    /* =========================================================================
       DATA LOADING, PUBLISHING & ITEM MASTER IMPORT
       ========================================================================= */
    private void loadRemoteShowcaseAsync() {
        lblKpiSync.setText("Loading...");
        UiTaskExecutor.submitLatest(
                "website-catalog-studio-load",
                adminApi::getShowcase,
                raw -> {
                    rootNode = ensureValidSchema(raw);
                    populateAllUiFromRoot();
                    markDirty(false);
                },
                err -> {
                    rootNode = ensureValidSchema(null);
                    populateAllUiFromRoot();
                    lblKpiSync.setText("Load Warning");
                    showError("Could not load showcase JSON from server: " + messageOf(err));
                }
        );
    }

    private void publishShowcaseAsync() {
        commitProductFields();
        commitSlideFields();
        commitSiteConfigFields();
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
                    markDirty(false);
                    lblKpiSync.setText("Synced Live");
                    AppDialogService.success(
                            dialogHostNode(),
                            "Website Catalog Published",
                            "Live showcase updated on " + describeTargetEnvironment().replace("Target: ", "") + ".\nPublic pages refresh within ~60 seconds."
                    );
                },
                err -> {
                    lblKpiSync.setText("Publish Failed");
                    showError("Failed to publish website catalog: " + messageOf(err));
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
            txtProdName.setText(textOf(prod, "name"));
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
        if (selectedProduct == null) return;
        OwnedDialog<ButtonType> dlg = new OwnedDialog<>(dialogHostNode());
        dlg.setTitle("Photo & CAD Gallery — " + textOf(selectedProduct, "name"));
        DialogPane dp = dlg.getDialogPane();
        dp.setPrefSize(760, 480);
        dp.getButtonTypes().add(ButtonType.CLOSE);

        ObservableList<ObjectNode> photos = FXCollections.observableArrayList(asObjectList(selectedProduct.withArray("images")));
        ObservableList<ObjectNode> cads = FXCollections.observableArrayList(asObjectList(selectedProduct.withArray("cadImages")));

        TabPane inner = new TabPane();
        inner.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        inner.getTabs().addAll(
                new Tab("Product Photos", buildMediaArrayEditor(photos, () -> {
                    writeArray(selectedProduct, "images", photos);
                    updateProductGalleryLabel(selectedProduct);
                    markDirty(true);
                    refreshKpis();
                })),
                new Tab("CAD Drawings", buildMediaArrayEditor(cads, () -> {
                    writeArray(selectedProduct, "cadImages", cads);
                    updateProductGalleryLabel(selectedProduct);
                    markDirty(true);
                    refreshKpis();
                }))
        );
        dp.setContent(inner);
        dlg.showAndWait();
    }

    private Node buildMediaArrayEditor(ObservableList<ObjectNode> items, Runnable onPersist) {
        ListView<ObjectNode> list = new ListView<>(items);
        list.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(ObjectNode item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : textOf(item, "label") + "  (" + textOf(item, "src") + ")");
            }
        });
        TextField txtSrc = new TextField();
        txtSrc.setPromptText("Image URL (/api/public/showcase/media/...)");
        HBox.setHgrow(txtSrc, Priority.ALWAYS);
        TextField txtLabel = new TextField();
        txtLabel.setPromptText("Caption Label");
        Button btnUpload = actionButton("Upload Image", "attachment", "approved-indigo-button",
                () -> chooseAndUploadMedia(url -> {
                    txtSrc.setText(url);
                    if (safe(txtLabel.getText()).isBlank()) txtLabel.setText(textOf(selectedProduct, "name"));
                }));
        Button btnAdd = actionButton("Add / Save Entry", "add", "approved-primary-button", () -> {
            String src = safe(txtSrc.getText());
            if (src.isBlank()) return;
            ObjectNode entry = JSON.createObjectNode();
            entry.put("src", src);
            entry.put("label", safe(txtLabel.getText(), textOf(selectedProduct, "name")));
            items.add(entry);
            txtSrc.clear();
            txtLabel.clear();
            onPersist.run();
        });
        Button btnDel = actionButton("Remove", "delete", "danger-button", () -> {
            ObjectNode sel = list.getSelectionModel().getSelectedItem();
            if (sel != null) {
                items.remove(sel);
                onPersist.run();
            }
        });
        VBox box = new VBox(10, list, new HBox(8, txtSrc, btnUpload), new HBox(8, txtLabel, btnAdd, btnDel));
        box.setPadding(new Insets(12));
        VBox.setVgrow(list, Priority.ALWAYS);
        HBox.setHgrow(txtLabel, Priority.ALWAYS);
        return box;
    }

    private void openProductTechTablesDialog() {
        if (selectedProduct == null) return;
        OwnedDialog<ButtonType> dlg = new OwnedDialog<>(dialogHostNode());
        dlg.setTitle("Technical Specs, Standards & BOM — " + textOf(selectedProduct, "name"));
        DialogPane dp = dlg.getDialogPane();
        dp.setPrefSize(860, 560);
        dp.getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        TextArea txtStandardsJson = new TextArea();
        TextArea txtBomJson = new TextArea();
        TextArea txtDimensionsJson = new TextArea();
        try {
            var writer = JSON.writerWithDefaultPrettyPrinter();
            txtStandardsJson.setText(writer.writeValueAsString(selectedProduct.withArray("standards")));
            txtBomJson.setText(writer.writeValueAsString(selectedProduct.withArray("bom")));
            txtDimensionsJson.setText(writer.writeValueAsString(selectedProduct.with("dimensions")));
        } catch (Exception ignored) {}

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(
                new Tab("Standards Rows", wrapTextAreaTab("Array of { \"item\": \"...\", \"std\": \"...\" }:", txtStandardsJson)),
                new Tab("Bill of Materials (BOM)", wrapTextAreaTab("Array of { \"part\": \"...\", \"wcb\": \"...\", \"cf8\": \"...\", \"cf8m\": \"...\" }:", txtBomJson)),
                new Tab("Dimensional Matrix", wrapTextAreaTab("Class-indexed dimension tables object:", txtDimensionsJson))
        );
        dp.setContent(tabs);

        Optional<ButtonType> res = dlg.showAndWait();
        if (res.isPresent() && res.get() == ButtonType.OK) {
            try {
                selectedProduct.set("standards", JSON.readTree(txtStandardsJson.getText()));
                selectedProduct.set("bom", JSON.readTree(txtBomJson.getText()));
                selectedProduct.set("dimensions", JSON.readTree(txtDimensionsJson.getText()));
                updateProductGalleryLabel(selectedProduct);
                markDirty(true);
            } catch (Exception ex) {
                showError("Invalid JSON syntax in technical tables: " + messageOf(ex));
            }
        }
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
        slideItems.remove(selectedSlide);
        syncSlidesArrayFromList();
        lstSlides.getSelectionModel().selectFirst();
        markDirty(true);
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
