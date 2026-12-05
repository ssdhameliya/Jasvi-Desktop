package org.example.util;

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.DatePicker;
import javafx.scene.control.DialogPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Accordion;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tooltip;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.Control;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.Spinner;
import javafx.scene.control.skin.ComboBoxListViewSkin;
import javafx.scene.control.SelectionMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.BorderPane;
import javafx.geometry.Pos;
import javafx.application.Platform;
import javafx.scene.input.MouseEvent;
import javafx.scene.Cursor;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.text.Text;
import javafx.collections.ListChangeListener;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.PauseTransition;
import javafx.animation.RotateTransition;
import javafx.event.ActionEvent;
import javafx.util.Duration;

import java.util.Locale;
import java.util.IdentityHashMap;

/**
 * Applies the ERP-wide table and date conventions after an FXML page is loaded.
 * Screen controllers remain responsible for business actions; this class keeps
 * resizing, placeholder selection columns and blank dates consistent.
 */
public final class ProfessionalUiEnhancer {
    private ProfessionalUiEnhancer() {}

    /** Enhances every supported control below the supplied page root. */
    public static void enhance(Node root) {
        if (root == null) return;
        if (Boolean.TRUE.equals(root.getProperties().get("erp-ui-enhanced"))) {
            // Cached pages may have had button text/graphics changed by their controller
            // after the original walk. Reconcile only interactive action controls here;
            // coordinate viewport layout so that table and KPI widths adapt to the active viewport geometry.
            refreshInteractivePresentation(root);
            UiViewportLayoutCoordinator.request(root);
            return;
        }
        root.getProperties().put("erp-ui-enhanced", true);
        UiDesignSystem.markRoot(root);
        walk(root);
        // Dynamic enhancement is deliberately owned only by the page/dialog root.
        // Installing listeners on every Parent would observe JavaFX skin/VirtualFlow
        // children and re-decorate rows/cells while scrolling.
        if (root instanceof Parent parent) installDynamicChildEnhancement(parent);
        SharedUiFramework.install(root);
        WorkflowFocusManager.autoEnhanceScreen(root);
        UiViewportLayoutCoordinator.request(root);
    }

    /** Reconciles button/icon presentation on a cached page without touching tables/KPIs. */
    public static void refreshInteractivePresentation(Node node) {
        refreshInteractivePresentation(node, new IdentityHashMap<>());
    }

    private static void refreshInteractivePresentation(Node node, IdentityHashMap<Node, Boolean> visited) {
        if (node == null || visited.put(node, Boolean.TRUE) != null) return;
        if (node.getStyleClass().contains("excel-grid") || node.getStyleClass().contains("excel-cell-grid")) return;
        if (node instanceof ButtonBase button) {
            UiDesignSystem.decorate(button);
            IconFactory.decorate(button);
            if (button instanceof Button btn) {
                installUniversalTactileInteractions(btn);
            }
        }
        if (node instanceof TableView<?> table) {
            refreshTableDecorations(table);
        }
        if (node instanceof ScrollPane scroll) {
            refreshInteractivePresentation(scroll.getContent(), visited);
        } else if (node instanceof TabPane tabs) {
            for (Tab tab : tabs.getTabs()) refreshInteractivePresentation(tab.getContent(), visited);
        } else if (node instanceof TitledPane titled) {
            refreshInteractivePresentation(titled.getContent(), visited);
        } else if (node instanceof Accordion accordion) {
            for (TitledPane pane : accordion.getPanes()) refreshInteractivePresentation(pane, visited);
        } else if (node instanceof SplitPane split) {
            for (Node item : split.getItems()) refreshInteractivePresentation(item, visited);
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) refreshInteractivePresentation(child, visited);
        }
    }

    /**
     * Re-applies the canonical semantic table contract after a controller has
     * installed/replaced columns or cell factories. This does not re-walk the
     * whole scene graph and is safe for cached/reused screens.
     */
    public static void refreshTableDecorations(TableView<?> table) {
        if (table == null) return;
        applyTableProfile(table);
        decorateColumns(table.getColumns());
        DynamicTableLayoutManager.requestLayout(table);
        TableClipboardSupport.install(table);
    }

    /**
     * Installs universal tactile interaction filters on Refresh and Reset buttons ERP-wide.
     * Guarantees 3D glassmorphic overlay + 360° spinning icon on Refresh,
     * and reverse -360° spin + filter bar pulse on Reset across all 74 screens.
     */
    private static void installUniversalTactileInteractions(Button button) {
        if (button == null) return;
        if (Boolean.TRUE.equals(button.getProperties().get("erp.tactile.installed"))) return;
        button.getProperties().put("erp.tactile.installed", Boolean.TRUE);

        boolean isRefresh = isRefreshButton(button);
        boolean isReset = isResetButton(button);
        if (!isRefresh && !isReset) return;

        if (isRefresh) {
            button.addEventFilter(ActionEvent.ACTION, event -> {
                if (Boolean.TRUE.equals(button.getProperties().get("erp.refresh.managed"))
                        || Boolean.TRUE.equals(button.getProperties().get("erp.refresh.running"))) {
                    return;
                }
                button.getProperties().put("erp.refresh.running", Boolean.TRUE);

                String origText = button.getText();
                if (button.getGraphic() == null) {
                    IconFactory.decorate(button);
                }
                Node graphic = button.getGraphic();
                button.setDisable(true);
                if (origText != null && !origText.isBlank()) {
                    button.setText("Refreshing…");
                }

                StackPane host = LoadingOverlayHelper.findHost(button);
                if (host != null) {
                    LoadingOverlayHelper.show(host, "Refreshing records…");
                }

                RotateTransition rt = null;
                if (graphic != null) {
                    rt = new RotateTransition(Duration.millis(750), graphic);
                    rt.setByAngle(360);
                    rt.setCycleCount(Animation.INDEFINITE);
                    rt.setInterpolator(Interpolator.LINEAR);
                    rt.play();
                }

                final RotateTransition finalRt = rt;
                PauseTransition watchdog = new PauseTransition(Duration.millis(950));
                watchdog.setOnFinished(e -> {
                    if (!Boolean.TRUE.equals(button.getProperties().get("erp.refresh.managed"))) {
                        if (finalRt != null) {
                            finalRt.stop();
                        }
                        if (graphic != null) {
                            graphic.setRotate(0);
                        }
                        button.setText(origText);
                        button.setDisable(false);
                        button.getProperties().remove("erp.refresh.running");
                        if (host != null) {
                            LoadingOverlayHelper.hide(host);
                        }
                    }
                });
                watchdog.play();
            });
        } else {
            button.addEventFilter(ActionEvent.ACTION, event -> {
                if (button.getGraphic() == null) {
                    IconFactory.decorate(button);
                }
                Node graphic = button.getGraphic();
                if (graphic != null) {
                    RotateTransition rt = new RotateTransition(Duration.millis(400), graphic);
                    rt.setByAngle(-360);
                    rt.setCycleCount(1);
                    rt.setInterpolator(Interpolator.EASE_OUT);
                    rt.setOnFinished(e -> graphic.setRotate(0));
                    rt.play();
                }
                Parent parent = button.getParent();
                if (parent != null) {
                    FadeTransition ft = new FadeTransition(Duration.millis(250), parent);
                    ft.setFromValue(0.65);
                    ft.setToValue(1.0);
                    ft.play();
                }
            });
        }
    }

    private static boolean isRefreshButton(Button button) {
        String text = button.getText();
        if (text != null && !text.isBlank()) {
            String lower = text.trim().toLowerCase(Locale.ROOT);
            if (lower.contains("refresh") || lower.contains("reload") || lower.contains("recalculate")) {
                return true;
            }
        }
        String id = button.getId();
        if (id != null && !id.isBlank()) {
            String lower = id.toLowerCase(Locale.ROOT);
            if (lower.contains("refresh") || lower.contains("reload")) {
                return true;
            }
        }
        for (String sc : button.getStyleClass()) {
            if (sc != null) {
                String lower = sc.toLowerCase(Locale.ROOT);
                if (lower.contains("refresh") || lower.equals("erp-action-refresh")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isResetButton(Button button) {
        String text = button.getText();
        if (text != null && !text.isBlank()) {
            String lower = text.trim().toLowerCase(Locale.ROOT);
            if (lower.contains("reset")) {
                return true;
            }
        }
        String id = button.getId();
        if (id != null && !id.isBlank()) {
            String lower = id.toLowerCase(Locale.ROOT);
            if (lower.contains("reset")) {
                return true;
            }
        }
        for (String sc : button.getStyleClass()) {
            if (sc != null) {
                String lower = sc.toLowerCase(Locale.ROOT);
                if (lower.contains("reset") || lower.equals("erp-action-reset")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void walk(Node node) {
        walk(node, new IdentityHashMap<>());
    }

    /**
     * Walks both physical Parent children and logical content owned by JavaFX
     * controls. TabPane/ScrollPane/TitledPane/Accordion content is not reliably
     * present in a control's pre-skin child list, which previously left hidden
     * report tabs and scroll-hosted KPI/table content outside the global contract.
     */
    private static void walk(Node node, IdentityHashMap<Node, Boolean> visited) {
        if (node == null || visited.put(node, Boolean.TRUE) != null) return;
        if (node.getStyleClass().contains("excel-grid") || node.getStyleClass().contains("excel-cell-grid")) return;
        UiDesignSystem.decorate(node);
        ResponsiveKpiLayoutManager.install(node);
        if (node instanceof TableView<?> table) enhanceTable(table);
        if (node instanceof Button btn) installUniversalTactileInteractions(btn);
        if (node instanceof TabPane tabPane && !Boolean.TRUE.equals(tabPane.getProperties().get("erp-tab-enhanced"))) {
            tabPane.getProperties().put("erp-tab-enhanced", true);
            // Tab activation reflows are pulse-coalesced via UiViewportLayoutCoordinator in installTabContentEnhancement
        }
        if (node instanceof DialogPane pane) enhanceDialog(pane);
        if (node instanceof PasswordField passwordField) schedulePasswordReveal(passwordField);
        else if (node instanceof TextField textField) scheduleSearchFieldEnhancement(textField);
        if (node instanceof DatePicker datePicker) DatePickerFormatter.attach(datePicker);
        if (node instanceof ComboBox<?> combo) enhanceComboBox(combo);
        if (node instanceof MenuButton menuBtn) enhanceMenuButton(menuBtn);

        installLogicalContentEnhancement(node);

        if (node instanceof ScrollPane scroll) {
            walk(scroll.getContent(), visited);
        } else if (node instanceof TabPane tabs) {
            for (Tab tab : tabs.getTabs()) walk(tab.getContent(), visited);
        } else if (node instanceof TitledPane titled) {
            walk(titled.getContent(), visited);
        } else if (node instanceof Accordion accordion) {
            for (TitledPane pane : accordion.getPanes()) walk(pane, visited);
        } else if (node instanceof SplitPane split) {
            for (Node item : split.getItems()) walk(item, visited);
        }

        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) walk(child, visited);
        }
    }

    private static void installLogicalContentEnhancement(Node node) {
        if (node instanceof ScrollPane scroll) installScrollContentEnhancement(scroll);
        if (node instanceof TabPane tabs) installTabContentEnhancement(tabs);
        if (node instanceof TitledPane titled) installTitledPaneEnhancement(titled);
        if (node instanceof Accordion accordion) installAccordionEnhancement(accordion);
    }

    private static void installScrollContentEnhancement(ScrollPane scroll) {
        if (Boolean.TRUE.equals(scroll.getProperties().get("erp-logical-scroll-listener"))) return;
        scroll.getProperties().put("erp-logical-scroll-listener", true);
        scroll.contentProperty().addListener((obs, oldContent, newContent) -> enhanceLogicalContent(newContent));
        scroll.viewportBoundsProperty().addListener((obs, oldBounds, newBounds) ->
                UiViewportLayoutCoordinator.request(scroll.getContent()));
    }

    private static void installTabContentEnhancement(TabPane tabs) {
        if (Boolean.TRUE.equals(tabs.getProperties().get("erp-logical-tab-listener"))) return;
        tabs.getProperties().put("erp-logical-tab-listener", true);
        for (Tab tab : tabs.getTabs()) installTabEnhancement(tab);
        tabs.getTabs().addListener((ListChangeListener<Tab>) change -> {
            while (change.next()) {
                if (!change.wasAdded()) continue;
                for (Tab tab : change.getAddedSubList()) {
                    installTabEnhancement(tab);
                    enhanceLogicalContent(tab.getContent());
                }
            }
        });
        tabs.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab != null && newTab.getContent() != null) {
                if (!Boolean.TRUE.equals(newTab.getContent().getProperties().get("erp-logical-content-enhanced"))) {
                    Platform.runLater(() -> enhanceLogicalContent(newTab.getContent()));
                }
            }
        });
    }

    private static void installTabEnhancement(Tab tab) {
        if (tab == null || Boolean.TRUE.equals(tab.getProperties().get("erp-logical-tab-content-listener"))) return;
        tab.getProperties().put("erp-logical-tab-content-listener", true);
        tab.contentProperty().addListener((obs, oldContent, newContent) -> enhanceLogicalContent(newContent));
    }

    private static void installTitledPaneEnhancement(TitledPane titled) {
        if (Boolean.TRUE.equals(titled.getProperties().get("erp-logical-titled-listener"))) return;
        titled.getProperties().put("erp-logical-titled-listener", true);
        titled.contentProperty().addListener((obs, oldContent, newContent) -> enhanceLogicalContent(newContent));
        titled.expandedProperty().addListener((obs, wasExpanded, expanded) -> {
            if (expanded) Platform.runLater(() -> enhanceLogicalContent(titled.getContent()));
        });
    }

    private static void installAccordionEnhancement(Accordion accordion) {
        if (Boolean.TRUE.equals(accordion.getProperties().get("erp-logical-accordion-listener"))) return;
        accordion.getProperties().put("erp-logical-accordion-listener", true);
        accordion.getPanes().addListener((ListChangeListener<TitledPane>) change -> {
            while (change.next()) {
                if (!change.wasAdded()) continue;
                for (TitledPane pane : change.getAddedSubList()) enhanceLogicalContent(pane);
            }
        });
        accordion.expandedPaneProperty().addListener((obs, oldPane, newPane) -> {
            if (newPane != null) Platform.runLater(() -> enhanceLogicalContent(newPane));
        });
    }

    private static void enhanceLogicalContent(Node content) {
        if (content == null) return;
        if (!Boolean.TRUE.equals(content.getProperties().get("erp-logical-content-enhanced"))) {
            content.getProperties().put("erp-logical-content-enhanced", true);
            walk(content);
            if (content instanceof Parent parent) installDynamicChildEnhancement(parent);
            SharedUiFramework.install(content);
        }
        UiViewportLayoutCoordinator.request(content);
    }


    /**
     * Adds one consistent reveal button to every PasswordField without changing
     * the controller's original PasswordField reference or stored value.
     */
    private static void schedulePasswordReveal(PasswordField field) {
        if (field == null
                || field.getStyleClass().contains("password-reveal-explicit")
                || Boolean.TRUE.equals(field.getProperties().get("erp.password.reveal.explicit"))
                || Boolean.TRUE.equals(field.getProperties().get("erp.password.reveal.installed"))
                || Boolean.TRUE.equals(field.getProperties().get("erp.password.reveal.pending"))) return;
        field.getProperties().put("erp.password.reveal.pending", true);
        Platform.runLater(() -> installPasswordReveal(field));
    }

    private static void installPasswordReveal(PasswordField field) {
        if (field == null) return;
        if (Boolean.TRUE.equals(field.getProperties().get("erp.password.reveal.installed"))) {
            field.getProperties().remove("erp.password.reveal.pending");
            return;
        }
        Parent parent = field.getParent();
        if (!(parent instanceof Pane pane)) {
            field.getProperties().remove("erp.password.reveal.pending");
            return;
        }
        int index = pane.getChildren().indexOf(field);
        if (index < 0) {
            field.getProperties().remove("erp.password.reveal.pending");
            return;
        }

        TextField plain = new TextField();
        plain.getStyleClass().setAll(field.getStyleClass());
        if (!plain.getStyleClass().contains("password-reveal-input")) plain.getStyleClass().add("password-reveal-input");
        if (!field.getStyleClass().contains("password-reveal-input")) field.getStyleClass().add("password-reveal-input");
        plain.textProperty().bindBidirectional(field.textProperty());
        plain.promptTextProperty().bind(field.promptTextProperty());
        plain.setMaxWidth(Double.MAX_VALUE);
        field.setMaxWidth(Double.MAX_VALUE);
        plain.setVisible(false);
        plain.setManaged(false);

        Button reveal = new Button();
        reveal.getStyleClass().addAll("password-reveal-button", "approved-button", "approved-icon-button");
        reveal.setGraphic(IconFactory.compactIcon("view", 14));
        reveal.getProperties().put("erp.icon.skip", true);
        reveal.getProperties().put("erp-icon-preserve", true);
        reveal.getProperties().put("erp.icon.semantic", "view");
        reveal.setFocusTraversable(false);
        reveal.setAccessibleText("Show password");
        reveal.setTooltip(new Tooltip("Show password"));

        // A Node can only have one JavaFX parent. Creating StackPane(plain, field, reveal)
        // while field still belongs to pane implicitly reparents/removes the field first,
        // making the previously captured index stale. That was the cause of the intermittent
        // VetoableListDecorator.remove(index) IndexOutOfBoundsException on JavaFX 25.
        copyLayoutConstraints(field, plain);
        if (!pane.getChildren().remove(field)) {
            field.getProperties().remove("erp.password.reveal.pending");
            return;
        }

        StackPane wrapper = new StackPane();
        wrapper.getStyleClass().add("password-reveal-wrapper");
        wrapper.setMaxWidth(Double.MAX_VALUE);
        copyLayoutConstraints(field, wrapper);
        // Mark before attaching the wrapper so the dynamic enhancer cannot schedule the
        // same PasswordField again during the child-list mutation callback.
        field.getProperties().put("erp.password.reveal.installed", true);
        wrapper.getProperties().put("erp.password.reveal.wrapper", true);
        field.getProperties().remove("erp.password.reveal.pending");
        wrapper.getChildren().addAll(plain, field, reveal);
        StackPane.setAlignment(reveal, Pos.CENTER_RIGHT);
        StackPane.setMargin(reveal, new javafx.geometry.Insets(0, 7, 0, 0));
        pane.getChildren().add(Math.min(index, pane.getChildren().size()), wrapper);

        reveal.setOnAction(event -> {
            boolean show = !plain.isVisible();
            int caret = show ? field.getCaretPosition() : plain.getCaretPosition();
            plain.setVisible(show); plain.setManaged(show);
            field.setVisible(!show); field.setManaged(!show);
            reveal.setGraphic(IconFactory.compactIcon(show ? "hide" : "view", 14));
            reveal.getProperties().put("erp.icon.semantic", show ? "hide" : "view");
            reveal.setAccessibleText(show ? "Hide password" : "Show password");
            reveal.setTooltip(new Tooltip(show ? "Hide password" : "Show password"));
            TextField target = show ? plain : field;
            target.requestFocus();
            target.positionCaret(Math.max(0, Math.min(caret, target.getLength())));
        });

    }

    /**
     * Universally decorates every search TextField (across all FXML pages and Java popups)
     * with a right-aligned Ikonli search icon and responsive 28% toolbar width cap (260px–420px)
     * without altering controller TextField references or duplicating explicit search shells.
     */
    private static void scheduleSearchFieldEnhancement(TextField field) {
        if (field == null
                || field instanceof PasswordField
                || Boolean.TRUE.equals(field.getProperties().get("erp.search.enhanced"))
                || Boolean.TRUE.equals(field.getProperties().get("erp.search.pending"))
                || field.getStyleClass().contains("password-reveal-input")) {
            return;
        }
        if (!isSearchField(field)) return;
        field.getProperties().put("erp.search.pending", Boolean.TRUE);
        Platform.runLater(() -> installSearchFieldEnhancement(field));
    }

    private static boolean isSearchField(TextField field) {
        if (field == null) return false;
        Parent p = field.getParent();
        if (p instanceof ComboBoxBase<?> || p instanceof Spinner<?>) return false;
        String id = field.getId() == null ? "" : field.getId().toLowerCase(Locale.ROOT);
        String prompt = field.getPromptText() == null ? "" : field.getPromptText().trim().toLowerCase(Locale.ROOT);
        if (id.contains("search")) return true;
        if (prompt.startsWith("search")) return true;
        for (String cls : field.getStyleClass()) {
            if (cls != null && cls.toLowerCase(Locale.ROOT).contains("search")) return true;
        }
        return false;
    }

    private static boolean hasExplicitSearchShell(TextField field) {
        Parent parent = field.getParent();
        if (parent == null) return false;
        for (String cls : parent.getStyleClass()) {
            if (cls != null && (cls.contains("search-shell") || cls.contains("search-box") || cls.equals("erp-auto-search-shell"))) {
                return true;
            }
        }
        if (parent instanceof StackPane stack && stack.getChildren().size() > 1) {
            for (Node sibling : stack.getChildren()) {
                if (sibling == field) continue;
                String sid = sibling.getId() == null ? "" : sibling.getId().toLowerCase(Locale.ROOT);
                if (sid.contains("search") || sibling.getStyleClass().stream().anyMatch(c -> c != null && c.toLowerCase(Locale.ROOT).contains("search"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean shouldKeepGenerousSearchWidth(TextField field) {
        String id = field.getId() == null ? "" : field.getId().toLowerCase(Locale.ROOT);
        if (id.contains("globalsearch") || id.contains("itemsearch")) return true;
        for (String cls : field.getStyleClass()) {
            if (cls != null && (cls.contains("global-search") || cls.contains("erp-item-search"))) return true;
        }
        return false;
    }

    private static void installSearchFieldEnhancement(TextField field) {
        if (field == null) return;
        field.getProperties().remove("erp.search.pending");
        if (Boolean.TRUE.equals(field.getProperties().get("erp.search.enhanced"))) return;

        Parent parent = field.getParent();
        if (parent instanceof ComboBoxBase<?> || parent instanceof Spinner<?>) return;

        if (hasExplicitSearchShell(field)) {
            field.getProperties().put("erp.search.enhanced", Boolean.TRUE);
            if (!shouldKeepGenerousSearchWidth(field) && parent.getParent() instanceof HBox outerHbox && HBox.getHgrow(parent) == Priority.ALWAYS && parent instanceof Region shellRegion) {
                applyResponsiveToolbarSearchCap(outerHbox, shellRegion);
            }
            return;
        }

        if (!(parent instanceof Pane pane)) return;
        int index = pane.getChildren().indexOf(field);
        if (index < 0) return;

        boolean wasHgrowAlways = (pane instanceof HBox) && HBox.getHgrow(field) == Priority.ALWAYS;
        boolean capToolbarWidth = (pane instanceof HBox) && !shouldKeepGenerousSearchWidth(field)
                && (wasHgrowAlways || field.getPrefWidth() > 420.0);

        if (!field.getStyleClass().contains("erp-search-input-with-icon")) {
            field.getStyleClass().add("erp-search-input-with-icon");
        }

        // Preserve preferred width if explicitly set on compact inputs
        double origPrefW = field.getPrefWidth();
        double origMinW = field.getMinWidth();
        double origMaxW = field.getMaxWidth();

        // JavaFX 25 safe reparenting: remove before attaching to wrapper
        if (!pane.getChildren().remove(field)) return;

        StackPane wrapper = new StackPane();
        wrapper.getStyleClass().add("erp-auto-search-shell");
        copyLayoutConstraints(field, wrapper);

        if (!capToolbarWidth) {
            if (origPrefW > 0) wrapper.setPrefWidth(origPrefW);
            if (origMinW > 0) wrapper.setMinWidth(origMinW);
            if (origMaxW > 0 && origMaxW < Double.MAX_VALUE) wrapper.setMaxWidth(origMaxW);
            else wrapper.setMaxWidth(Double.MAX_VALUE);
        }

        field.setMinWidth(0);
        field.setPrefWidth(Region.USE_COMPUTED_SIZE);
        field.setMaxWidth(Double.MAX_VALUE);

        StackPane iconBox = new StackPane(IconFactory.compactIcon("search", 15));
        iconBox.setMouseTransparent(true);
        iconBox.setMinSize(24, 24);
        iconBox.setPrefSize(24, 24);
        iconBox.setMaxSize(24, 24);
        iconBox.getStyleClass().add("erp-auto-search-icon-box");

        field.getProperties().put("erp.search.enhanced", Boolean.TRUE);
        wrapper.getProperties().put("erp.search.wrapper", Boolean.TRUE);
        wrapper.visibleProperty().bind(field.visibleProperty());
        wrapper.managedProperty().bind(field.managedProperty());

        wrapper.getChildren().addAll(field, iconBox);
        StackPane.setAlignment(iconBox, Pos.CENTER_RIGHT);
        StackPane.setMargin(iconBox, new javafx.geometry.Insets(0, 8, 0, 0));

        int insertAt = Math.min(index, pane.getChildren().size());
        pane.getChildren().add(insertAt, wrapper);

        if (capToolbarWidth && pane instanceof HBox hbox) {
            applyResponsiveToolbarSearchCap(hbox, wrapper);
        }
    }

    private static void applyResponsiveToolbarSearchCap(HBox hbox, Region searchWrapper) {
        if (hbox == null || searchWrapper == null) return;
        HBox.setHgrow(searchWrapper, Priority.SOMETIMES);
        searchWrapper.setMinWidth(260.0);

        javafx.beans.value.ChangeListener<Number> widthAdjuster = (obs, oldW, newW) -> {
            double total = newW == null ? 0.0 : newW.doubleValue();
            if (total > 120.0) {
                double target = Math.max(260.0, Math.min(420.0, total * 0.28));
                searchWrapper.setPrefWidth(target);
                searchWrapper.setMaxWidth(target);
            }
        };
        hbox.widthProperty().addListener(widthAdjuster);
        double initial = hbox.getWidth() > 120.0 ? hbox.getWidth() : 1200.0;
        double initialTarget = Math.max(260.0, Math.min(420.0, initial * 0.28));
        searchWrapper.setPrefWidth(initialTarget);
        searchWrapper.setMaxWidth(initialTarget);

        // Insert a flexible spacer if the toolbar has no other growing spacer so
        // left filters and right action buttons stay balanced without dead gaps.
        boolean hasExistingSpacer = hbox.getChildren().stream().anyMatch(child ->
                child != searchWrapper && child instanceof Region && !(child instanceof Control)
                        && HBox.getHgrow(child) == Priority.ALWAYS);
        if (!hasExistingSpacer) {
            Region spacer = new Region();
            spacer.setMinWidth(8.0);
            HBox.setHgrow(spacer, Priority.ALWAYS);
            spacer.getProperties().put("erp.auto.search.spacer", Boolean.TRUE);
            int wrapperIdx = hbox.getChildren().indexOf(searchWrapper);
            int firstTrailingBtn = -1;
            for (int i = Math.max(0, wrapperIdx + 1); i < hbox.getChildren().size(); i++) {
                if (hbox.getChildren().get(i) instanceof ButtonBase) {
                    firstTrailingBtn = i;
                    break;
                }
            }
            int spacerIdx = firstTrailingBtn >= 0 ? firstTrailingBtn : hbox.getChildren().size();
            hbox.getChildren().add(spacerIdx, spacer);
        }
    }

    private static void copyLayoutConstraints(Node source, Node target) {
        GridPane.setRowIndex(target, GridPane.getRowIndex(source));
        GridPane.setColumnIndex(target, GridPane.getColumnIndex(source));
        GridPane.setRowSpan(target, GridPane.getRowSpan(source));
        GridPane.setColumnSpan(target, GridPane.getColumnSpan(source));
        GridPane.setHalignment(target, GridPane.getHalignment(source));
        GridPane.setValignment(target, GridPane.getValignment(source));
        GridPane.setHgrow(target, GridPane.getHgrow(source));
        GridPane.setVgrow(target, GridPane.getVgrow(source));
        GridPane.setMargin(target, GridPane.getMargin(source));
        HBox.setHgrow(target, HBox.getHgrow(source));
        HBox.setMargin(target, HBox.getMargin(source));
        VBox.setVgrow(target, VBox.getVgrow(source));
        VBox.setMargin(target, VBox.getMargin(source));
        StackPane.setAlignment(target, StackPane.getAlignment(source));
        StackPane.setMargin(target, StackPane.getMargin(source));
        AnchorPane.setTopAnchor(target, AnchorPane.getTopAnchor(source));
        AnchorPane.setRightAnchor(target, AnchorPane.getRightAnchor(source));
        AnchorPane.setBottomAnchor(target, AnchorPane.getBottomAnchor(source));
        AnchorPane.setLeftAnchor(target, AnchorPane.getLeftAnchor(source));
        BorderPane.setAlignment(target, BorderPane.getAlignment(source));
        BorderPane.setMargin(target, BorderPane.getMargin(source));
    }


    /** Enhances direct dynamic content added to a page/dialog root. JavaFX skin and VirtualFlow
     * internals are intentionally never observed; styling them repeatedly is both expensive and unstable. */
    private static void installDynamicChildEnhancement(Parent parent) {
        if (Boolean.TRUE.equals(parent.getProperties().get("erp-dynamic-child-listener"))) return;
        parent.getProperties().put("erp-dynamic-child-listener", true);
        parent.getChildrenUnmodifiable().addListener((ListChangeListener<Node>) change -> {
            while (change.next()) {
                if (!change.wasAdded()) continue;
                for (Node added : change.getAddedSubList()) {
                    // Decorate the newly attached subtree once, but never install another
                    // child listener below it. This keeps JavaFX skin/VirtualFlow internals
                    // outside our observation graph and prevents styling feedback loops.
                    walk(added);
                    SharedUiFramework.install(added);
                }
            }
        });
    }

    /**
     * Applies the shared visual language to legacy JavaFX Alert/Dialog instances.
     * New workflows use AppDialogService; this bridge keeps older controllers
     * consistent without changing their business handlers.
     */
    private static void enhanceDialog(DialogPane pane) {
        // Dialog presentation is exclusively owned by AppDialogRenderer.
        // Generic UI enhancement must never add dialog shell classes, icons or button styles.
        if (pane != null && Boolean.TRUE.equals(pane.getProperties().get(AppDialogRenderer.OWNED))) return;
    }

    /**
     * Enhances ComboBox dropdown behavior to guarantee zero clipping:
     * 1. Dynamically expands the popup ListView and window to fit the widest option text.
     * 2. Automatically updates the tooltip with the full selected text when values are chosen.
     */
    private static void enhanceComboBox(ComboBox<?> combo) {
        if (combo == null || Boolean.TRUE.equals(combo.getProperties().get("erp.combo.enhanced"))) return;
        combo.getProperties().put("erp.combo.enhanced", true);

        combo.valueProperty().addListener((obs, oldVal, newVal) -> updateComboBoxTooltip(combo, newVal));
        if (combo.getValue() != null) {
            updateComboBoxTooltip(combo, combo.getValue());
        }

        combo.showingProperty().addListener((obs, wasShowing, isShowing) -> {
            if (isShowing) {
                Platform.runLater(() -> adjustComboBoxPopupWidth(combo));
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static void updateComboBoxTooltip(ComboBox<?> combo, Object value) {
        if (value == null) {
            combo.setTooltip(null);
            return;
        }
        var converter = combo.getConverter();
        String text;
        try {
            text = (converter != null) ? ((javafx.util.StringConverter<Object>) converter).toString(value) : String.valueOf(value);
        } catch (Exception ignored) {
            text = String.valueOf(value);
        }
        if (text != null && !text.isBlank()) {
            Tooltip current = combo.getTooltip();
            if (current == null) {
                combo.setTooltip(new Tooltip(text));
            } else if (!text.equals(current.getText())) {
                current.setText(text);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void adjustComboBoxPopupWidth(ComboBox<?> combo) {
        if (combo == null || !combo.isShowing()) return;
        if (!(combo.getSkin() instanceof ComboBoxListViewSkin<?> skin)) return;
        Node popupContent = skin.getPopupContent();
        if (!(popupContent instanceof ListView<?> listView)) return;

        double maxItemWidth = 0.0;
        Text textMeasure = new Text();
        var items = combo.getItems();
        if (items != null && !items.isEmpty()) {
            var converter = combo.getConverter();
            for (Object item : items) {
                if (item == null) continue;
                String text;
                try {
                    text = (converter != null) ? ((javafx.util.StringConverter<Object>) converter).toString(item) : String.valueOf(item);
                } catch (Exception ignored) {
                    text = String.valueOf(item);
                }
                if (text == null || text.isBlank()) continue;
                textMeasure.setText(text);
                double w = textMeasure.getLayoutBounds().getWidth();
                if (w > maxItemWidth) {
                    maxItemWidth = w;
                }
            }
        }

        double comboWidth = combo.getWidth();
        // 48px covers list-cell padding (14px * 2) + vertical scrollbar (16px) + margin
        double neededWidth = Math.max(comboWidth, maxItemWidth + 48.0);
        listView.setMinWidth(neededWidth);
        listView.setPrefWidth(neededWidth);

        if (listView.getScene() != null && listView.getScene().getWindow() != null) {
            javafx.stage.Window window = listView.getScene().getWindow();
            if (window.getWidth() < neededWidth) {
                window.setWidth(neededWidth);
            }
        }
    }

    /**
     * Enhances MenuButton to ensure prompt tooltips on action buttons and template downloads.
     */
    private static void enhanceMenuButton(MenuButton menuButton) {
        if (menuButton == null || Boolean.TRUE.equals(menuButton.getProperties().get("erp.menubtn.enhanced"))) return;
        menuButton.getProperties().put("erp.menubtn.enhanced", true);

        String text = menuButton.getText();
        if (text != null && !text.isBlank() && menuButton.getTooltip() == null) {
            menuButton.setTooltip(new Tooltip(text));
        }
    }


    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void enhanceTable(TableView table) {
        applyTableProfile(table);
        if (!table.getStyleClass().contains("erp-full-width-table")) {
            table.getStyleClass().add("erp-full-width-table");
        }
        table.setMaxWidth(Double.MAX_VALUE);
        table.setMaxHeight(Double.MAX_VALUE);
        if (table.getParent() instanceof VBox) VBox.setVgrow(table, Priority.ALWAYS);
        if (table.getParent() instanceof HBox) HBox.setHgrow(table, Priority.ALWAYS);

        decorateColumns(table.getColumns());
        installCellValueTooltips(table);
        TablePerformanceOptimizer.optimize(table);
        DynamicTableLayoutManager.install(table);
        installLoadingPlaceholder(table);

        // A cached page or a TabPane can recreate/show its header skin after the
        // original decoration pass. Re-assert the semantic header graphic when
        // the table becomes visible or receives a fresh skin; the operation is
        // table-local and does not walk the whole page.
        if (!Boolean.TRUE.equals(table.getProperties().get("erp-semantic-header-guard"))) {
            table.getProperties().put("erp-semantic-header-guard", true);
            table.visibleProperty().addListener((obs, oldValue, newValue) -> {
                if (newValue) Platform.runLater(() -> refreshTableDecorations(table));
            });
            table.skinProperty().addListener((obs, oldSkin, newSkin) -> {
                if (newSkin != null) Platform.runLater(() -> refreshTableDecorations(table));
            });
        }

        // Controllers add a number of business columns after FXML loading.
        // Keep header decoration live so those columns receive the exact same
        // icon-and-label treatment without requiring screen-specific code.
        if (!Boolean.TRUE.equals(table.getProperties().get("erp-column-listener"))) {
            table.getProperties().put("erp-column-listener", true);
            table.getColumns().addListener((ListChangeListener<TableColumn>) change -> {
                decorateColumns(table.getColumns());
                DynamicTableLayoutManager.requestLayout(table);
            });
        }

        if (!table.getColumns().isEmpty()) {
            TableColumn first = (TableColumn) table.getColumns().getFirst();
            // decorateColumns() renders semantic headers as graphics and clears
            // TableColumn.text. Always inspect the preserved original label here;
            // otherwise every decorated first business column looks blank and can
            // be mistaken for a legacy selection/index column (for example the
            // Create Sale "Description" column).
            Object storedFirstLabel = first.getProperties().get("erp-header-label");
            String heading = storedFirstLabel instanceof String value
                ? value.trim()
                : first.getText() == null ? "" : first.getText().trim();
            String columnId = first.getId() == null ? "" : first.getId().toLowerCase(Locale.ROOT);
            // Register/list tables use a persistent leading checkbox rather than a passive sequence number.
            // Workflow-owned checkbox columns opt out via erp-keep-selection and keep their controller behavior.
            boolean keepSelection = Boolean.TRUE.equals(table.getProperties().get("erp-keep-selection"));
            boolean selectionColumn = !keepSelection && (heading.equals("#")
                    || heading.equals("No.")
                    || heading.equals("✓")
                    || heading.equalsIgnoreCase("select")
                    || columnId.contains("select")
                    || Boolean.TRUE.equals(first.getProperties().get("erp-row-number"))
                    || heading.isBlank());
            if (selectionColumn && !Boolean.TRUE.equals(first.getProperties().get("erp-global-checkbox"))) {
                first.getProperties().remove("erp-row-number");
                first.getProperties().put("erp-global-checkbox", true);
                first.setVisible(true);
                first.setText("");
                first.setSortable(false);
                first.setReorderable(false);
                first.setResizable(false);
                table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
                CheckBox all = new CheckBox();
                all.setTooltip(new Tooltip("Select all visible rows"));
                all.setOnAction(e -> {
                    if (all.isSelected()) table.getSelectionModel().selectAll();
                    else table.getSelectionModel().clearSelection();
                });
                first.setGraphic(all);
                first.setCellFactory(ignored -> new TableCell<Object, Object>() {
                    private final CheckBox box = new CheckBox();
                    {
                        box.setFocusTraversable(false);
                        box.setOnAction(e -> {
                            int index = getIndex();
                            if (index < 0 || index >= getTableView().getItems().size()) return;
                            if (box.isSelected()) getTableView().getSelectionModel().select(index);
                            else getTableView().getSelectionModel().clearSelection(index);
                            e.consume();
                        });
                        // Update only the visible checkbox cell when selection changes.
                        // A full TableView.refresh() here rebuilt every visible row for
                        // every ordinary click and was the main cause of the 1–1.6 s
                        // apparent record-disappearance/repaint lag.
                        table.getSelectionModel().getSelectedIndices().addListener(
                            (ListChangeListener<Integer>) change -> updateSelectionVisual());
                    }
                    private void updateSelectionVisual() {
                        int index = getIndex();
                        box.setSelected(index >= 0 && index < table.getItems().size()
                                && table.getSelectionModel().isSelected(index));
                    }
                    @Override
                    protected void updateItem(Object item, boolean empty) {
                        super.updateItem(item, empty);
                        setText(null);
                        if (empty || getIndex() < 0 || getIndex() >= getTableView().getItems().size()) {
                            setGraphic(null);
                            return;
                        }
                        updateSelectionVisual();
                        setGraphic(box);
                        setAlignment(Pos.CENTER);
                    }
                });
                table.getSelectionModel().getSelectedIndices().addListener((ListChangeListener<Integer>) c ->
                    all.setSelected(!table.getItems().isEmpty()
                            && table.getSelectionModel().getSelectedIndices().size() == table.getItems().size()));
            }
        }

        // Row context menus are owned by each controller. A global menu caused
        // duplicate/overlapping actions, especially on macOS.

    }


    /**
     * Shows the complete value when a normal text cell is visually clipped.
     * This keeps columns stable on hover and does not replace controller-owned
     * cell factories, graphics, editors, context menus, or business handlers.
     */
    @SuppressWarnings("rawtypes")
    private static void installCellValueTooltips(TableView table) {
        if (Boolean.TRUE.equals(table.getProperties().get("erp-cell-tooltips"))) return;
        table.getProperties().put("erp-cell-tooltips", true);

        table.addEventFilter(MouseEvent.MOUSE_MOVED, event -> {
            Node intersected = event.getPickResult() != null ? event.getPickResult().getIntersectedNode() : null;
            Object lastNode = table.getProperties().get("erp-last-intersected-node");
            if (lastNode == intersected) return;
            table.getProperties().put("erp-last-intersected-node", intersected);

            TableCell cell = findTableCell(intersected);
            Object previous = table.getProperties().get("erp-hovered-table-cell");
            if (previous == cell) return; // mouse movement inside one cell performs zero repeated measurement work
            table.getProperties().put("erp-hovered-table-cell", cell);
            if (previous instanceof TableCell previousCell) clearManagedTooltip(previousCell);
            if (cell == null || cell.isEmpty()) return;

            String value = cell.getText();
            if (value == null || value.isBlank()) {
                clearManagedTooltip(cell);
                return;
            }

            Text measurement = (Text) table.getProperties().computeIfAbsent(
                    "erp-cell-tooltip-measurement", ignored -> new Text());
            measurement.setText(value);
            measurement.setFont(cell.getFont());
            double availableWidth = Math.max(0, cell.getWidth() - 18);
            boolean clipped = measurement.getLayoutBounds().getWidth() > availableWidth;

            if (clipped) {
                Tooltip tooltip = managedTooltip(cell);
                tooltip.setText(value);
                tooltip.setWrapText(true);
                tooltip.setMaxWidth(460);
                cell.setTooltip(tooltip);
            } else {
                clearManagedTooltip(cell);
            }
        });

        table.addEventFilter(MouseEvent.MOUSE_EXITED, event -> {
            table.getProperties().remove("erp-last-intersected-node");
            Object previous = table.getProperties().remove("erp-hovered-table-cell");
            if (previous instanceof TableCell previousCell) {
                clearManagedTooltip(previousCell);
            }
        });
    }

    @SuppressWarnings("rawtypes")
    private static TableCell findTableCell(Node node) {
        Node current = node;
        while (current != null && !(current instanceof TableCell)) {
            current = current.getParent();
        }
        return current instanceof TableCell cell ? cell : null;
    }

    private static Tooltip managedTooltip(TableCell<?, ?> cell) {
        Object existing = cell.getProperties().get("erp-managed-cell-tooltip");
        if (existing instanceof Tooltip tooltip) return tooltip;
        Tooltip tooltip = new Tooltip();
        cell.getProperties().put("erp-managed-cell-tooltip", tooltip);
        return tooltip;
    }

    private static void clearManagedTooltip(TableCell<?, ?> cell) {
        Object managed = cell.getProperties().get("erp-managed-cell-tooltip");
        if (managed != null && cell.getTooltip() == managed) {
            cell.setTooltip(null);
        }
    }


    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void installLoadingPlaceholder(TableView table) {
        if (Boolean.TRUE.equals(table.getProperties().get("erp-skeleton-placeholder-installed"))) return;
        table.getProperties().put("erp-skeleton-placeholder-installed", true);

        if (table.getPlaceholder() == null) {
            Classy3DLoadingView skeleton = Classy3DLoadingView.createTableSkeleton("Loading records…", "Syncing with Jasvi Cloud");
            Label emptyPlaceholder = new Label("No records found");
            emptyPlaceholder.getStyleClass().add("erp-table-empty-label");

            table.setPlaceholder(UiTaskExecutor.isBusy() ? skeleton : emptyPlaceholder);

            UiTaskExecutor.busyProperty().addListener((obs, wasBusy, isBusy) -> {
                Platform.runLater(() -> {
                    boolean hasItems = table.getItems() != null && !table.getItems().isEmpty();
                    if (hasItems) {
                        skeleton.stop();
                        if (table.getPlaceholder() == skeleton) {
                            table.setPlaceholder(null);
                        }
                    } else {
                        if (!Boolean.TRUE.equals(isBusy)) {
                            skeleton.stop();
                        }
                        table.setPlaceholder(Boolean.TRUE.equals(isBusy) ? skeleton : emptyPlaceholder);
                    }
                });
            });
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void applyTableProfile(TableView table) {
        String profile = detectTableProfile(table);
        table.getProperties().put("erp-table-profile", profile);
        String profileClass = "erp-table-profile-" + profile;
        if (!table.getStyleClass().contains(profileClass)) table.getStyleClass().add(profileClass);
        // Phase 5: resize policy and all leaf-column widths are owned only by
        // DynamicTableLayoutManager. Profiles remain presentation/behaviour tags.
    }

    private static String detectTableProfile(TableView<?> table) {
        // Phase 10 contract: an explicit FXML/programmatic profile is authoritative.
        // Heuristics are retained only as a compatibility fallback for legacy dynamic tables.
        for (String styleClass : table.getStyleClass()) {
            String normalized = styleClass == null ? "" : styleClass.toLowerCase(Locale.ROOT).trim();
            if (!normalized.startsWith("erp-table-profile-")) continue;
            String explicit = normalized.substring("erp-table-profile-".length());
            switch (explicit) {
                case "register", "master", "history", "administration", "line-item",
                     "detail", "dialog", "summary", "permission", "import", "responsive" -> {
                    return explicit;
                }
                default -> { }
            }
        }

        String styles = String.join(" ", table.getStyleClass()).toLowerCase(Locale.ROOT);
        String id = table.getId() == null ? "" : table.getId().toLowerCase(Locale.ROOT);
        String key = styles + " " + id;
        if (key.contains("import-preview")) return "import";
        if (key.contains("permission")) return "permission";
        if (key.contains("role-table") || key.contains("user-access") || key.contains("user-table")) return "administration";
        if (key.contains("report-table") || key.contains("dashboard") || key.contains("summary-table")) return "summary";
        if (key.contains("line-item") || key.contains("tablelines") || key.contains("entry-table")) return "line-item";
        if (key.contains("detail") || id.equals("items")) return "detail";
        if (key.contains("dialog-table") || key.contains("compact-table")) return "dialog";
        if (key.contains("history") || key.contains("communication") || key.contains("backup")
            || key.contains("reminder") || key.contains("update")) return "history";
        if (key.contains("entity") || key.contains("master") || key.contains("inventory")
            || key.contains("customer") || key.contains("supplier") || key.contains("item")) return "master";
        if (key.contains("register") || key.contains("sales") || key.contains("purchase")
            || key.contains("quotation") || key.contains("return") || key.contains("payment")
            || key.contains("operation")) return "register";
        return table.getColumns().size() >= 9 ? "register" : "responsive";
    }

    /** Recursively applies one shared renderer to leaf and grouped headers. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void decorateColumns(java.util.List<? extends TableColumn> columns) {
        for (TableColumn column : columns) {
            if (!column.getColumns().isEmpty()) decorateColumns(column.getColumns());

            Object storedLabel = column.getProperties().get("erp-header-label");
            String heading = storedLabel instanceof String value ? value
                : column.getText() == null ? "" : column.getText().trim();
            String columnId = column.getId() == null ? "" : column.getId().trim();

            // A few workflow tables intentionally use an interactive header (for
            // example a Select-all CheckBox). Preserve those custom graphics, but
            // route every semantic header through the canonical IconFactory renderer.
            if (Boolean.TRUE.equals(column.getProperties().get("erp-header-preserve"))
                && !Boolean.TRUE.equals(column.getProperties().get("erp-header-explicit"))) {
                continue;
            }

            Object explicit = column.getProperties().get("erp-header-semantic");
            String semantic = UiSemanticRegistry.headerSemantic(heading);
            if (semantic == null && Boolean.TRUE.equals(column.getProperties().get("erp-header-explicit"))
                && explicit instanceof String value && !value.isBlank()) semantic = value;
            if (semantic == null) semantic = headerSemantic(heading, columnId); // dynamic/programmatic compatibility fallback
            if (semantic == null && !heading.isBlank()) semantic = fallbackHeaderSemantic(heading, columnId);

            if (semantic != null) {
                String signature = heading + "|" + semantic;
                if (!signature.equals(column.getProperties().get("erp-header-signature")) || column.getGraphic() == null) {
                    column.getProperties().put("erp-header-signature", signature);
                    column.getProperties().put("erp-header-label", heading);
                    column.getProperties().put("erp-header-semantic", semantic);
                    column.setText("");
                    column.setGraphic(IconFactory.tableHeader(heading, semantic));
                    if (!column.getStyleClass().contains("erp-icon-table-column")) {
                        column.getStyleClass().add("erp-icon-table-column");
                    }
                }
            }

            if (!Boolean.TRUE.equals(column.getProperties().get("erp.header.text-listener-installed"))) {
                column.getProperties().put("erp.header.text-listener-installed", true);
                column.textProperty().addListener((obs, oldVal, newVal) -> {
                    if (newVal != null && !newVal.isEmpty()) {
                        String newText = newVal.trim();
                        column.getProperties().put("erp-header-label", newText);
                        javafx.application.Platform.runLater(() -> {
                            String sem = UiSemanticRegistry.headerSemantic(newText);
                            if (sem == null) sem = headerSemantic(newText, column.getId());
                            if (sem == null && !newText.isBlank()) sem = fallbackHeaderSemantic(newText, column.getId());
                            if (sem != null) {
                                if (!column.getText().isEmpty()) {
                                    column.setText("");
                                }
                                String sig = newText + "|" + sem;
                                column.getProperties().put("erp-header-signature", sig);
                                column.getProperties().put("erp-header-semantic", sem);
                                column.setGraphic(IconFactory.tableHeader(newText, sem));
                            }
                        });
                    }
                });
            }

            // Do not replace factories installed by business controllers.
            // Default status cells get icon + state colour; other ordinary
            // default cells inherit the semantic colour of their column.
            if (isStatusHeading(heading)
                && column.getCellFactory() == TableColumn.DEFAULT_CELL_FACTORY) {
                final String statusSemantic = semantic;
                column.setCellFactory(ignored -> new SemanticStatusCell(statusSemantic));
            } else if (semantic != null
                && column.getCellFactory() == TableColumn.DEFAULT_CELL_FACTORY) {
                final String valueSemantic = semantic;
                column.setCellFactory(ignored -> new SemanticValueCell(valueSemantic));
            }
        }
    }



    private static boolean isStatusHeading(String heading) {
        String value = heading.toLowerCase(Locale.ROOT);
        return value.contains("status") || value.contains("payment due")
            || value.equals("email") || value.contains("whatsapp");
    }

    /** Maps every common ERP table heading to a meaningful business icon. */
    private static String headerSemantic(String heading, String columnId) {
        String value = heading == null ? "" : heading.toLowerCase(Locale.ROOT)
            .replace("&amp;", "and").replace("&", "and").replaceAll("\\s+", " ").trim();
        String id = columnId == null ? "" : columnId.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", " ").trim();
        String key = (value + " " + id).trim();

        // Deterministic meanings for headings that are ambiguous under substring
        // matching. This keeps the same business vocabulary on every screen.
        String exactSemantic = switch (value) {
            case "access", "allowed", "capability", "what this allows" -> "permission";
            case "account" -> "bank";
            case "action", "actions" -> "actions";
            case "address", "branch", "department", "location" -> "location";
            case "balance", "opening balance" -> "balance";
            case "brand", "category", "type", "classification", "supply type" -> "category";
            case "financial metric / ratio", "metric / ratio", "ratio", "metric" -> "rate";
            case "industry benchmark", "benchmark" -> "report";
            case "health assessment", "assessment" -> "status";
            case "pos", "place of supply", "place of supply (pos)" -> "location";
            case "serial from", "serial to" -> "number";
            case "cancelled" -> "status";
            case "net issued" -> "quantity";
            case "code", "customer code", "supplier code", "item code" -> "identity";
            case "contact person" -> "user";
            case "converted to", "document", "invoice", "invoice no.", "original invoice",
                 "purchase no.", "quotation no.", "return no.", "voucher no." -> "document";
            case "customer / supplier", "party", "received from" -> "customer";
            case "description", "description / narration", "details", "notes", "reason",
                 "remarks", "subject" -> "notes";
            case "email / username", "recipient" -> "email";
            case "follow up", "payment due", "reminder", "valid upto" -> "reminder";
            case "mfa" -> "security";
            case "mode" -> "category";
            case "payment mode" -> "payment";
            case "priority" -> "warning";
            case "reference", "reference / cheque no.", "reference no.", "target" -> "reference";
            case "refund status", "result", "result / error", "return status" -> "status";
            case "resend" -> "refresh";
            case "role", "role name" -> "role";
            case "source" -> "source";
            case "users" -> "user";
            case "value" -> "master";
            default -> null;
        };
        if (exactSemantic != null) return exactSemantic;

        if (value.equals("no.") || value.equals("no") || value.equals("sr.")
            || value.equals("sr. no.") || value.equals("row") || value.equals("#")
            || id.contains("serial") || id.contains("row number")) return "quantity";
        if ((value.isBlank() || value.equals("✓") || value.equals("select"))
            && !id.contains("select")) return null;

        if (key.contains("whatsapp") || key.contains("whats app")) return "whatsapp";
        if (key.contains("email") || key.contains("mail status")) return "email";
        if (key.contains("action") || key.contains("menu") || key.contains("option")) return "actions";
        if (key.contains("attachment") || key.contains("file attached")) return "attachment";
        if (key.contains("phone") || key.contains("mobile") || key.contains("contact number")) return "phone";

        if (key.contains("payment due") || key.contains("due date") || key.contains("follow up")
            || key.contains("reminder") || key.contains("valid upto") || key.contains("valid until")) return "reminder";
        if (key.contains("priority") || key.contains("severity")) return "warning";
        if (key.contains("status") || key.contains("state") || key.contains("result error")) return "status";
        if (key.contains("mfa")) return "security";
        if (key.contains("permission") || key.contains("access")) return "permission";
        if (key.contains("role")) return "role";

        if (key.contains("date") || key.contains("created on") || key.contains("created at")
            || key.contains("updated") || key.contains("last login") || key.contains("login")
            || key.contains("logout") || key.contains("disconnect") || key.contains("timestamp")
            || key.contains("time") || key.contains("duration") || key.contains("work")) return "calendar";
        if (key.contains("session")) return "telemetry";
        if (key.contains("supplier") || key.contains("vendor")) return "supplier";
        if (key.contains("customer supplier") || key.equals("party") || key.contains("party name")
            || key.contains("received from")) return "customer";
        if (key.equals("user") || key.contains("username") || key.contains("created by")
            || key.contains("updated by") || key.contains("employee") || key.contains("assignee")) return "user";
        if (key.contains("customer") || key.contains("sales person") || key.contains("salesperson")
            || key.contains("full name")) return "customer";
        if (key.contains("address") || key.contains("location") || key.contains("branch")
            || key.contains("department") || key.contains("city") || key.contains("state")) return "location";

        if (value.equals("paid") || key.contains(" paid ") || key.startsWith("paid ")) return "complete";
        if (key.contains("balance")) return "balance";
        if (key.contains("discount")) return "discount";
        if (key.equals("unit") || key.contains(" uom") || key.startsWith("uom ")) return "unit";
        if (key.contains("gst") || key.contains("tax") || key.contains("vat") || key.contains("taxable")) return "tax";
        if (key.contains("credit")) return "credit";
        if (key.contains("debit")) return "debit";
        if (key.contains("pan") || key.contains("hsn") || key.contains("sku") || key.contains("barcode")
            || key.endsWith(" code") || key.equals("code") || key.contains(" id")) return "identity";

        if (key.contains("invoice") || key.contains("quotation") || key.contains("voucher")
            || key.contains("reference") || key.contains("document") || key.contains("converted to")
            || key.contains("order no") || key.contains("bill no") || key.endsWith(" no")
            || key.endsWith(" no.")) return "document";
        if (key.contains("return") || key.contains("refund")) return "return";
        if (key.contains("backup")) return "backup";
        if (key.contains("source")) return "source";
        if (key.contains("channel")) return "communication";
        if (key.contains("payment mode")) return "payment";
        if (key.contains("mode")) return "category";

        if (key.contains("item") || key.contains("product") || key.contains("material")) return "item";
        if (key.contains("qty") || key.contains("quantity") || key.contains("stock")
            || key.contains("unit") || key.contains("available") || key.contains("reserved")
            || key.contains("size") || key.contains("in stock")) return "quantity";
        if (key.equals("type") || key.contains("movement type") || key.contains("transaction type")) return "category";
        if (key.contains("category") || key.contains("brand")) return "category";

        if (key.contains("amount") || key.contains("rate") || key.contains("price")
            || key.contains("total") || key.contains("opening balance") || key.contains("allocate")
            || key.contains("receivable") || key.contains("payable")) return "currency";
        if (key.contains("reason") || key.contains("note") || key.contains("remark")
            || key.contains("description") || key.contains("subject")) return "notes";
        if (key.equals("value")) return "master";
        if (key.equals("user") || key.contains("created by") || key.contains("updated by")) return "user";

        // Unknown headings should not all receive the same document icon.
        return null;
    }


    /** Ensures every visible table heading receives a stable, colourful semantic icon. */
    private static String fallbackHeaderSemantic(String heading, String columnId) {
        String key = ((heading == null ? "" : heading) + " " + (columnId == null ? "" : columnId))
            .toLowerCase(Locale.ROOT);
        if (key.contains("template")) return "template";
        if (key.contains("order")) return "number";
        if (key.contains("header")) return "document";
        if (key.contains("mapped") || key.contains("mapping")) return "mapping";
        if (key.contains("data type")) return "category";
        if (key.contains("required")) return "status";
        if (key.contains("version")) return "update";
        if (key.contains("path") || key.contains("folder")) return "folder";
        if (key.contains("host") || key.contains("port") || key.contains("provider")) return "settings";
        if (key.contains("module") || key.contains("feature")) return "master";
        if (key.contains("read") || key.contains("create") || key.contains("update") || key.contains("delete")) return "permission";
        if (key.contains("frequency") || key.contains("schedule")) return "calendar";
        if (key.contains("method") || key.contains("mode")) return "category";
        if (key.contains("code") || key.contains("identifier")) return "identity";
        if (key.contains("description") || key.contains("reason") || key.contains("remark")) return "notes";
        if (key.contains("value")) return "master";
        if (key.contains("available") || key.contains("invoiced") || key.contains("quantity")) return "quantity";
        if (key.contains("returned") || key.contains("return qty")) return "return";
        if (key.contains("refund")) return "payment";
        if (key.contains("selected") || key.contains("select")) return "select";
        if (key.contains("account")) return "bank";
        if (key.contains("allowed") || key.contains("capability") || key.contains("what this allows")) return "permission";
        if (key.contains("compatibility")) return "compatibility";
        if (key.contains("database")) return "database";
        if (key.contains("installer")) return "installer";
        if (key.contains("match") || key.contains("link")) return "link";
        if (key.contains("receipt")) return "document";
        if (key.contains("recipient")) return "email";
        if (key.contains("resend")) return "refresh";
        if (key.equals("result") || key.contains("result ")) return "status";
        if (key.contains("role")) return "role";
        if (key.contains("classification") || key.contains("supply type")) return "category";
        if (key.contains("ratio") || key.contains("metric")) return "rate";
        if (key.contains("benchmark")) return "report";
        if (key.contains("health") || key.contains("assessment") || key.contains("cancelled")) return "status";
        if (key.contains("pos") || key.contains("place of supply")) return "location";
        if (key.contains("serial")) return "number";
        if (key.contains("issued")) return "quantity";
        if (key.contains("name") || key.contains("title")) return "master";
        return null;
    }

    /** Colours ordinary default table values using the same semantic family as the header and formats links/numbers. */
    private static final class SemanticValueCell extends TableCell<Object, Object> {
        private final String semantic;
        private final String heading;

        private SemanticValueCell(String semantic) {
            this(semantic, null);
        }

        private SemanticValueCell(String semantic, String heading) {
            this.semantic = semantic == null ? "" : semantic.toLowerCase(Locale.ROOT);
            this.heading = heading == null ? "" : heading.toLowerCase(Locale.ROOT);
        }

        private boolean isLinkColumn() {
            String s = this.semantic;
            String h = getHeading();
            return s.contains("code") || s.contains("item") || s.contains("invoice") || s.contains("reference")
                    || s.contains("document") || s.contains("quotation") || s.contains("bill") || s.contains("order")
                    || s.contains("return") || s.contains("voucher") || s.contains("note") || s.contains("entry")
                    || h.contains("code") || h.contains("invoice") || h.contains("quotation") || h.contains("bill")
                    || h.contains("po") || h.contains("voucher") || h.contains("return no") || h.contains("note no")
                    || h.contains("ref") || h.contains("challan") || h.contains("order no");
        }

        private boolean isNumericColumn() {
            String s = this.semantic;
            String h = getHeading();
            return s.contains("rate") || s.contains("amount") || s.contains("price")
                    || s.contains("total") || s.contains("quantity") || s.contains("discount")
                    || s.contains("balance") || s.contains("paid") || s.contains("tax")
                    || h.contains("amount") || h.contains("total") || h.contains("rate")
                    || h.contains("quantity") || h.contains("price") || h.contains("gst");
        }

        private boolean isCenteredColumn() {
            String s = this.semantic;
            String h = getHeading();
            return s.contains("index") || h.equals("#") || h.equals("no.");
        }

        private String getHeading() {
            if (heading != null && !heading.isEmpty()) return heading;
            TableColumn<?, ?> col = getTableColumn();
            if (col != null && col.getText() != null) {
                return col.getText().toLowerCase(Locale.ROOT);
            }
            return "";
        }

        @Override protected void updateItem(Object item, boolean empty) {
            super.updateItem(item, empty);
            getStyleClass().removeIf(style -> style != null && (style.startsWith("erp-table-value-colour-") || style.equals("erp-table-link-cell")));
            setGraphic(null);
            if (empty || item == null) {
                setText(null);
                setCursor(Cursor.DEFAULT);
                setTooltip(null);
                setOnMouseClicked(null);
                return;
            }
            String str = String.valueOf(item);
            setText(str);
            String color = IconFactory.semanticColour(semantic);
            if (isNumericColumn()) {
                double num = parseNumeric(item);
                if (semantic.contains("debit") || semantic.contains("expense") || semantic.contains("withdrawal") || semantic.contains("outflow")) {
                    color = num > 0.009 ? "pink" : "green";
                } else if (semantic.contains("credit") || semantic.contains("deposit") || semantic.contains("inflow") || semantic.contains("paid")) {
                    color = num < -0.009 ? "pink" : "green";
                } else if (semantic.contains("balance") || semantic.contains("outstanding") || semantic.contains("due")) {
                    color = num > 0.009 ? "orange" : "green";
                } else if (num < -0.009) {
                    color = "pink";
                }
            }
            getStyleClass().add("erp-table-value-colour-" + color);

            if (isCenteredColumn()) {
                setAlignment(Pos.CENTER);
            } else if (isNumericColumn()) {
                setAlignment(Pos.CENTER_RIGHT);
            } else {
                setAlignment(Pos.CENTER_LEFT);
            }

            if (isLinkColumn() && !str.isBlank() && !"-".equals(str) && !"—".equals(str)) {
                getStyleClass().add("erp-table-link-cell");
                setCursor(Cursor.HAND);
                setTooltip(IconFactory.createTooltip(str + " (Click to copy)"));
                setOnMouseClicked(e -> {
                    if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                        Clipboard clipboard = Clipboard.getSystemClipboard();
                        ClipboardContent content = new ClipboardContent();
                        content.putString(str);
                        clipboard.setContent(content);
                        AppDialogService.info(getTableView(), "Copied", str + " copied to clipboard.");
                    }
                });
            } else {
                setCursor(Cursor.DEFAULT);
                setTooltip(null);
                setOnMouseClicked(null);
            }
        }

        private static double parseNumeric(Object item) {
            if (item instanceof Number n) return n.doubleValue();
            if (item == null) return 0.0;
            try {
                String clean = String.valueOf(item).replace("₹", "").replace(",", "").replace(" ", "").trim();
                if (clean.isBlank() || "-".equals(clean) || "—".equals(clean)) return 0.0;
                return Double.parseDouble(clean);
            } catch (Exception ignored) {
                return 0.0;
            }
        }
    }

    /** Default icon-plus-label renderer for status columns without custom logic. */
    private static final class SemanticStatusCell extends TableCell<Object, Object> {
        private final String columnSemantic;

        private SemanticStatusCell(String columnSemantic) {
            this.columnSemantic = columnSemantic;
        }

        @Override protected void updateItem(Object item, boolean empty) {
            super.updateItem(item, empty);
            getStyleClass().removeAll("status-positive", "status-warning", "status-negative", "status-neutral");
            if (empty || item == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            String value = String.valueOf(item).trim();
            String state = state(value);
            String semantic;
            if ("email".equals(columnSemantic) || "email-status".equals(columnSemantic)) semantic = "email";
            else if ("whatsapp".equals(columnSemantic) || "whatsapp-status".equals(columnSemantic)) semantic = "whatsapp";
            else if ("reminder".equals(columnSemantic)) semantic = "reminder";
            else if ("payment-status".equals(columnSemantic)) semantic = "payment";
            else if ("document".equals(columnSemantic) || "document-status".equals(columnSemantic) || "status".equals(columnSemantic)) {
                semantic = state.equals("positive") ? "complete"
                    : state.equals("negative") ? "error"
                    : state.equals("warning") ? "status" : "document";
            } else {
                semantic = state.equals("positive") ? "complete"
                    : state.equals("negative") ? "error"
                    : columnSemantic == null ? "warning" : columnSemantic;
            }
            Label label = new Label(value);
            String iconState = state.equals("positive") ? "success"
                : state.equals("negative") ? "danger"
                : state.equals("warning") ? "warning" : "info";
            HBox content = new HBox(6, IconFactory.statusIcon(semantic, iconState), label);
            content.setAlignment(Pos.CENTER_LEFT);
            content.getStyleClass().add("erp-status-content");
            setText(null);
            setGraphic(content);
            getStyleClass().add("status-" + state);
        }

        private static String state(String text) {
            String value = text.toLowerCase(Locale.ROOT);
            if (value.contains("not sent") || value.contains("failed") || value.contains("error")
                || value.contains("overdue") || value.contains("rejected") || value.contains("cancel")
                || value.contains("out of stock")) return "negative";
            if (value.contains("paid") || value.contains("complete") || value.contains("approved")
                || value.contains("refunded") || value.equals("sent") || value.contains("received")
                || value.contains("delivered") || value.contains("active") || value.contains("success")) return "positive";
            if (value.contains("pending") || value.contains("partial") || value.contains("due")
                || value.contains("open") || value.contains("draft") || value.contains("not set")) return "warning";
            return "neutral";
        }
    }

    /**
     * Reuses the screen's own business handler instead of duplicating CRUD logic.
     * The closest visible button whose label matches the requested action is fired.
     */

    private static ButtonBase findAction(Node node, String... names) {
        if (node instanceof ButtonBase button && button.isVisible()) {
            String label = button.getText() == null ? "" : button.getText().toLowerCase();
            for (String name : names) if (label.contains(name)) return button;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                ButtonBase found = findAction(child, names);
                if (found != null) return found;
            }
        }
        return null;
    }

}
