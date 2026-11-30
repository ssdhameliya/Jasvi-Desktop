package org.example.util;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.example.config.SettingsFieldImpactRegistry;
import org.example.config.SettingsFieldImpactRegistry.FieldImpactSpec;
import org.example.config.SettingsFieldImpactRegistry.MappedFunctionality;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Automatically decorates every matching Settings field label with a compact theme-styled
 * information button showing exact code-level mapped functionalities and downstream impact.
 */
public final class SettingsFieldImpactDecorator {

    private static final String PANEL_MARK = "erp.settings.impact.decorated";
    private static final String LABEL_MARK = "erp.settings.impact.attached";

    private SettingsFieldImpactDecorator() {}

    /**
     * Walks the loaded Settings section panel and attaches an inline (i) functional-mapping button
     * next to every field label registered in {@link SettingsFieldImpactRegistry}.
     */
    public static void attach(Parent panelRoot) {
        if (panelRoot == null) return;
        if (Boolean.TRUE.equals(panelRoot.getProperties().get(PANEL_MARK))) return;
        panelRoot.getProperties().put(PANEL_MARK, Boolean.TRUE);

        List<Label> candidates = new ArrayList<>();
        collectLabels(panelRoot, candidates);

        for (Label label : candidates) {
            if (Boolean.TRUE.equals(label.getProperties().get(LABEL_MARK))) continue;
            if (!isEligibleSettingsLabel(label)) continue;

            Optional<FieldImpactSpec> match = SettingsFieldImpactRegistry.findForLabel(label.getText());
            if (match.isEmpty()) continue;

            attachInfoButton(label, match.get());
        }
    }

    private static void collectLabels(Node node, List<Label> out) {
        if (node instanceof Label label) {
            out.add(label);
            return;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collectLabels(child, out);
            }
        }
    }

    private static boolean isEligibleSettingsLabel(Label label) {
        if (label == null || label.getText() == null || label.getText().isBlank()) return false;
        List<String> styles = label.getStyleClass();
        return styles.contains("settings-form-label")
                || styles.contains("settings-field-label")
                || styles.contains("section-title")
                || styles.contains("approved-page-title");
    }

    private static void attachInfoButton(Label label, FieldImpactSpec spec) {
        Parent parent = label.getParent();
        if (!(parent instanceof Pane pane)) return;

        int index = pane.getChildren().indexOf(label);
        if (index < 0) return;

        // Snapshot all parent layout constraints BEFORE detaching label from pane
        Integer col = pane instanceof GridPane ? GridPane.getColumnIndex(label) : null;
        Integer row = pane instanceof GridPane ? GridPane.getRowIndex(label) : null;
        Integer colSpan = pane instanceof GridPane ? GridPane.getColumnSpan(label) : null;
        Integer rowSpan = pane instanceof GridPane ? GridPane.getRowSpan(label) : null;
        Priority gridHgrow = pane instanceof GridPane ? GridPane.getHgrow(label) : null;
        Priority gridVgrow = pane instanceof GridPane ? GridPane.getVgrow(label) : null;
        Insets gridMargin = pane instanceof GridPane ? GridPane.getMargin(label) : null;
        Priority hboxHgrow = pane instanceof HBox ? HBox.getHgrow(label) : null;
        Insets hboxMargin = pane instanceof HBox ? HBox.getMargin(label) : null;
        Priority vboxVgrow = pane instanceof VBox ? VBox.getVgrow(label) : null;
        Insets vboxMargin = pane instanceof VBox ? VBox.getMargin(label) : null;

        label.getProperties().put(LABEL_MARK, Boolean.TRUE);
        label.setMinWidth(Region.USE_PREF_SIZE);

        // Detach label FIRST so adding it into HBox never shifts sibling indices before replacement!
        pane.getChildren().remove(index);

        Button btnInfo = createInfoButton(spec);
        btnInfo.setOnAction(e -> showImpactDialog(btnInfo, spec));

        HBox wrapper = new HBox(5, label, btnInfo);
        wrapper.setAlignment(Pos.CENTER_LEFT);
        wrapper.setMinWidth(Region.USE_PREF_SIZE);

        if (pane instanceof GridPane) {
            GridPane.clearConstraints(label);
            if (col != null) GridPane.setColumnIndex(wrapper, col);
            if (row != null) GridPane.setRowIndex(wrapper, row);
            if (colSpan != null) GridPane.setColumnSpan(wrapper, colSpan);
            if (rowSpan != null) GridPane.setRowSpan(wrapper, rowSpan);
            if (gridHgrow != null) GridPane.setHgrow(wrapper, gridHgrow);
            if (gridVgrow != null) GridPane.setVgrow(wrapper, gridVgrow);
            if (gridMargin != null) GridPane.setMargin(wrapper, gridMargin);
        } else if (pane instanceof HBox) {
            if (hboxHgrow != null) HBox.setHgrow(wrapper, hboxHgrow);
            if (hboxMargin != null) HBox.setMargin(wrapper, hboxMargin);
        } else if (pane instanceof VBox) {
            if (vboxVgrow != null) VBox.setVgrow(wrapper, vboxVgrow);
            if (vboxMargin != null) VBox.setMargin(wrapper, vboxMargin);
        }

        pane.getChildren().add(index, wrapper);
    }

    private static Button createInfoButton(FieldImpactSpec spec) {
        Button btn = new Button();
        btn.setGraphic(IconFactory.compactIcon("info", 11));
        btn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        btn.setFocusTraversable(false); // Never interrupt keyboard Tab navigation between form inputs
        btn.getStyleClass().add("settings-field-info-btn");
        btn.getProperties().put("erp.icon.skip", Boolean.TRUE);
        btn.setAccessibleText("Mapped functionalities and impact for " + spec.fieldTitle());

        String featureList = spec.mappings().stream()
                .map(MappedFunctionality::featureName)
                .collect(Collectors.joining(" • "));
        String tipText = spec.fieldTitle() + "\nDirectly mapped to: " + featureList + "\n(Click icon to inspect exact impact details)";
        Tooltip.install(btn, IconFactory.createTooltip(tipText));
        return btn;
    }

    public static void showImpactDialog(Object ownerTarget, FieldImpactSpec spec) {
        if (spec == null) return;

        OwnedDialog<ButtonType> dialog = new OwnedDialog<>(ownerTarget);
        dialog.setTitle(spec.fieldTitle() + " — Functional Mapping & Impact");
        dialog.setHeaderText(null);
        dialog.setResizable(true);

        VBox contentBox = new VBox(12);
        contentBox.setPadding(new Insets(16, 20, 16, 20));
        contentBox.getStyleClass().addAll("erp-guidance-dialog-content", "approved-card");

        // Header Banner
        HBox headerBox = new HBox(12);
        headerBox.setAlignment(Pos.CENTER_LEFT);
        headerBox.getStyleClass().add("settings-impact-header-box");

        StackPane iconBox = new StackPane(IconFactory.icon("info", 22));
        iconBox.setPrefSize(40, 40);
        iconBox.getStyleClass().add("erp-page-header-icon");

        VBox titleCol = new VBox(4);
        HBox.setHgrow(titleCol, Priority.ALWAYS);

        HBox titleRow = new HBox(10);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        Label lblTitle = new Label(spec.fieldTitle());
        lblTitle.getStyleClass().addAll("screen-title", "erp-guidance-title");

        Label pillConfig = new Label("Key: " + spec.configKey());
        pillConfig.getStyleClass().add("settings-impact-config-pill");
        pillConfig.setMinWidth(Region.USE_PREF_SIZE);

        titleRow.getChildren().addAll(lblTitle, pillConfig);

        Label lblSubtitle = new Label("Exact ERP functionalities, PDF/Excel templates, and engines linked to this setting ("
                + spec.mappings().size() + " mapped impact" + (spec.mappings().size() == 1 ? "" : "s") + "):");
        lblSubtitle.setWrapText(true);
        lblSubtitle.getStyleClass().add("erp-guidance-subtitle");

        titleCol.getChildren().addAll(titleRow, lblSubtitle);
        headerBox.getChildren().addAll(iconBox, titleCol);
        contentBox.getChildren().add(headerBox);

        // Individual Mapped Functionality Cards
        int count = 1;
        for (MappedFunctionality mf : spec.mappings()) {
            VBox card = new VBox(7);
            card.getStyleClass().add("settings-impact-card");

            HBox topRow = new HBox(8);
            topRow.setAlignment(Pos.CENTER_LEFT);

            Label lblFeature = new Label(count++ + ". " + mf.featureName());
            lblFeature.getStyleClass().add("settings-impact-feature-title");
            lblFeature.setWrapText(true);
            HBox.setHgrow(lblFeature, Priority.ALWAYS);

            Label anchorBadge = new Label(mf.codeOrTemplateAnchor());
            anchorBadge.getStyleClass().add("settings-impact-anchor-badge");
            anchorBadge.setMinWidth(Region.USE_PREF_SIZE);

            topRow.getChildren().addAll(lblFeature, anchorBadge);

            HBox whereRow = buildDetailRow("Mapped Location:", mf.whereItAppears(), "settings-impact-row-label");
            HBox impactRow = buildDetailRow("Impact if Changed:", mf.impactIfChanged(), "settings-impact-row-change-label");

            card.getChildren().addAll(topRow, whereRow, impactRow);
            contentBox.getChildren().add(card);
        }

        // What Is Not Affected Guarantee Box
        if (spec.notAffectedNote() != null && !spec.notAffectedNote().isBlank()) {
            HBox safeBox = new HBox(10);
            safeBox.setAlignment(Pos.CENTER_LEFT);
            safeBox.getStyleClass().add("settings-impact-safe-box");

            Node shieldIcon = IconFactory.compactIcon("validate", 15);
            Label lblSafe = new Label("What Stays Untouched: " + spec.notAffectedNote());
            lblSafe.setWrapText(true);
            lblSafe.getStyleClass().add("settings-impact-safe-text");
            HBox.setHgrow(lblSafe, Priority.ALWAYS);

            safeBox.getChildren().addAll(shieldIcon, lblSafe);
            contentBox.getChildren().add(safeBox);
        }

        ScrollPane scroll = new ScrollPane(contentBox);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setPrefWidth(720);
        scroll.setMaxWidth(820);
        scroll.setPrefHeight(Math.min(580, 190 + spec.mappings().size() * 110));
        scroll.getStyleClass().add("clean-scroll");

        DialogPane pane = dialog.getDialogPane();
        pane.getStyleClass().addAll("dse-dialog-pane", "erp-guidance-dialog");
        pane.setContent(scroll);

        ButtonType btnClose = new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE);
        pane.getButtonTypes().setAll(btnClose);

        AppDialogRenderer.install(dialog);
        dialog.showAndWait();
    }

    private static HBox buildDetailRow(String caption, String value, String captionStyle) {
        HBox row = new HBox(8);
        row.setAlignment(Pos.TOP_LEFT);

        Label lblCaption = new Label(caption);
        lblCaption.getStyleClass().add(captionStyle);
        lblCaption.setMinWidth(122);
        lblCaption.setPrefWidth(122);

        Label lblValue = new Label(value);
        lblValue.setWrapText(true);
        lblValue.getStyleClass().add("settings-impact-row-text");
        HBox.setHgrow(lblValue, Priority.ALWAYS);

        row.getChildren().addAll(lblCaption, lblValue);
        return row;
    }
}
