package org.example.util;

import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.List;
import java.util.Objects;

/**
 * Reusable live status tracker panel displayed while an Administrator or Super Administrator
 * reviews a submitted user registration, UPI payment proof (UTR), or license activation request.
 *
 * <p>All colors, badges, and glass surfaces are strictly owned by {@code light-theme.css} and
 * {@code dark-theme.css}; zero inline colors are used inside Java code.</p>
 */
public final class AdminReviewTrackerPane extends VBox {

    public enum ReviewState { PENDING, APPROVED, REJECTED }

    public record TrackerStage(String title, String detail, ReviewState state) {}

    public record DetailRow(String label, String value) {}

    public record TrackerViewState(
            ReviewState overallState,
            String badgeText,
            String title,
            String subtitle,
            String statusNote,
            List<TrackerStage> stages,
            List<DetailRow> details,
            String primaryActionLabel,
            boolean showPrimaryAction,
            String checkNowLabel,
            String secondaryBackLabel
    ) {}

    private final Region pulseRing = new Region();
    private final StackPane heroIconSlot = new StackPane();
    private final StackPane heroContainer = new StackPane(pulseRing, heroIconSlot);
    private final Label lblStatusBadge = new Label();
    private final Label lblTitle = new Label();
    private final Label lblSubtitle = new Label();
    private final VBox stagesContainer = new VBox(8);
    private final GridPane detailsGrid = new GridPane();
    private final Label lblSyncNote = new Label();
    private final Button btnPrimary = new Button();
    private final Button btnCheckNow = new Button();
    private final Button btnSecondaryBack = new Button();

    private ParallelTransition pulseAnimation;
    private Runnable onPrimaryAction = () -> {};
    private Runnable onCheckNowAction = () -> {};
    private Runnable onSecondaryBackAction = () -> {};

    public AdminReviewTrackerPane() {
        getStyleClass().addAll("admin-review-tracker-card", "registration-step-card");
        setSpacing(14);
        setFillWidth(true);
        setMaxWidth(780);

        configureHeader();
        configureDetailsGrid();
        configureActions();
        bindLifecycleCleanup();
    }

    public void setOnPrimaryAction(Runnable handler) {
        this.onPrimaryAction = handler != null ? handler : () -> {};
    }

    public void setOnCheckNowAction(Runnable handler) {
        this.onCheckNowAction = handler != null ? handler : () -> {};
    }

    public void setOnSecondaryBackAction(Runnable handler) {
        this.onSecondaryBackAction = handler != null ? handler : () -> {};
    }

    public void setCheckBusy(boolean busy, String busyText) {
        btnCheckNow.setDisable(busy);
        if (busy && busyText != null && !busyText.isBlank()) {
            lblSyncNote.setText(busyText);
        }
    }

    public void render(TrackerViewState state) {
        if (state == null) return;
        ReviewState overall = state.overallState() != null ? state.overallState() : ReviewState.PENDING;

        heroContainer.getStyleClass().removeAll("admin-review-hero-pending", "admin-review-hero-approved", "admin-review-hero-rejected");
        heroContainer.getStyleClass().add(stateHeroClass(overall));

        lblStatusBadge.setText(safe(state.badgeText(), "PENDING REVIEW"));
        lblStatusBadge.getStyleClass().removeAll("admin-review-pill-pending", "admin-review-pill-approved", "admin-review-pill-rejected");
        lblStatusBadge.getStyleClass().add(statePillClass(overall));

        String iconSemantic = switch (overall) {
            case PENDING -> "security";
            case APPROVED -> "complete";
            case REJECTED -> "error";
        };
        heroIconSlot.getChildren().setAll(IconFactory.icon(iconSemantic, 30));

        lblTitle.setText(safe(state.title(), ""));
        lblSubtitle.setText(safe(state.subtitle(), ""));
        lblSyncNote.setText(safe(state.statusNote(), ""));

        renderStages(state.stages());
        renderDetails(state.details());

        btnPrimary.setText(safe(state.primaryActionLabel(), "Continue"));
        UiActionIcons.apply(btnPrimary, "complete", btnPrimary.getText());
        boolean showPrimary = state.showPrimaryAction();
        btnPrimary.setVisible(showPrimary);
        btnPrimary.setManaged(showPrimary);

        String checkLabel = safe(state.checkNowLabel(), "Check Status Now");
        btnCheckNow.setText(checkLabel);
        UiActionIcons.apply(btnCheckNow, "refresh", checkLabel);
        boolean showCheck = overall == ReviewState.PENDING;
        btnCheckNow.setVisible(showCheck);
        btnCheckNow.setManaged(showCheck);

        String backLabel = safe(state.secondaryBackLabel(), "Back");
        btnSecondaryBack.setText(backLabel);
        UiActionIcons.apply(btnSecondaryBack, "return", backLabel);

        if (overall == ReviewState.PENDING) {
            startPulseAnimation();
        } else {
            stopAnimations();
        }
    }

    public void stopAnimations() {
        if (pulseAnimation != null) {
            pulseAnimation.stop();
            pulseAnimation = null;
        }
        pulseRing.setScaleX(1.0);
        pulseRing.setScaleY(1.0);
        pulseRing.setOpacity(0.55);
    }

    private void configureHeader() {
        heroContainer.getStyleClass().add("admin-review-hero-shell");
        heroContainer.setMinSize(62, 62);
        heroContainer.setPrefSize(62, 62);
        heroContainer.setMaxSize(62, 62);

        pulseRing.getStyleClass().add("admin-review-pulse-ring");
        pulseRing.setMinSize(58, 58);
        pulseRing.setPrefSize(58, 58);
        pulseRing.setMaxSize(58, 58);

        lblStatusBadge.getStyleClass().addAll("status-badge", "admin-review-pill");
        lblStatusBadge.setMinWidth(Region.USE_PREF_SIZE);

        lblTitle.getStyleClass().add("admin-review-title");
        lblTitle.setWrapText(true);

        lblSubtitle.getStyleClass().add("admin-review-subtitle");
        lblSubtitle.setWrapText(true);

        VBox textCol = new VBox(5, lblStatusBadge, lblTitle, lblSubtitle);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        HBox headerRow = new HBox(14, heroContainer, textCol);
        headerRow.setAlignment(Pos.CENTER_LEFT);
        headerRow.getStyleClass().add("admin-review-header");

        stagesContainer.getStyleClass().add("admin-review-stages-box");

        lblSyncNote.getStyleClass().add("admin-review-sync-note");
        lblSyncNote.setWrapText(true);

        getChildren().addAll(headerRow, stagesContainer, detailsGrid, lblSyncNote);
    }

    private void configureDetailsGrid() {
        detailsGrid.getStyleClass().add("admin-review-details-box");
        detailsGrid.setHgap(16);
        detailsGrid.setVgap(8);
        ColumnConstraints labelCol = new ColumnConstraints();
        labelCol.setMinWidth(145);
        labelCol.setPrefWidth(165);
        ColumnConstraints valueCol = new ColumnConstraints();
        valueCol.setHgrow(Priority.ALWAYS);
        valueCol.setMinWidth(180);
        detailsGrid.getColumnConstraints().addAll(labelCol, valueCol);
    }

    private void configureActions() {
        btnPrimary.getStyleClass().addAll("approved-button", "approved-primary-button");
        btnPrimary.setMinWidth(Region.USE_PREF_SIZE);
        btnPrimary.setOnAction(e -> onPrimaryAction.run());

        btnCheckNow.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnCheckNow.getProperties().put("erp.refresh.managed", Boolean.TRUE);
        btnCheckNow.setMinWidth(Region.USE_PREF_SIZE);
        btnCheckNow.setOnAction(e -> onCheckNowAction.run());

        btnSecondaryBack.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnSecondaryBack.setMinWidth(Region.USE_PREF_SIZE);
        btnSecondaryBack.setOnAction(e -> onSecondaryBackAction.run());

        FlowPane actionBar = new FlowPane(10, 10, btnPrimary, btnCheckNow, btnSecondaryBack);
        actionBar.setAlignment(Pos.CENTER_LEFT);
        actionBar.setPadding(new Insets(4, 0, 0, 0));
        getChildren().add(actionBar);
    }

    private void renderStages(List<TrackerStage> stages) {
        stagesContainer.getChildren().clear();
        if (stages == null || stages.isEmpty()) return;
        for (TrackerStage stage : stages) {
            ReviewState s = stage.state() != null ? stage.state() : ReviewState.PENDING;
            String iconKey = switch (s) {
                case APPROVED -> "complete";
                case PENDING -> "security";
                case REJECTED -> "error";
            };
            Node icon = IconFactory.compactIcon(iconKey, 16);

            Label title = new Label(safe(stage.title(), ""));
            title.getStyleClass().add("admin-review-stage-title");
            title.setWrapText(true);

            Label detail = new Label(safe(stage.detail(), ""));
            detail.getStyleClass().add("admin-review-stage-detail");
            detail.setWrapText(true);

            VBox textCol = new VBox(2, title, detail);
            HBox.setHgrow(textCol, Priority.ALWAYS);

            String chipText = switch (s) {
                case APPROVED -> "Completed";
                case PENDING -> "In Progress";
                case REJECTED -> "Declined";
            };
            Label chip = new Label(chipText);
            chip.setMinWidth(Region.USE_PREF_SIZE);
            chip.getStyleClass().addAll("admin-review-stage-chip", stateChipClass(s));

            HBox row = new HBox(10, icon, textCol, chip);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().addAll("admin-review-stage-row", stateRowClass(s));
            stagesContainer.getChildren().add(row);
        }
    }

    private void renderDetails(List<DetailRow> details) {
        detailsGrid.getChildren().clear();
        if (details == null || details.isEmpty()) {
            detailsGrid.setVisible(false);
            detailsGrid.setManaged(false);
            return;
        }
        detailsGrid.setVisible(true);
        detailsGrid.setManaged(true);
        int rowIdx = 0;
        for (DetailRow item : details) {
            if (item == null || safe(item.value(), "").isBlank()) continue;
            Label key = new Label(safe(item.label(), ""));
            key.getStyleClass().add("admin-review-meta-label");
            key.setWrapText(true);

            Label val = new Label(safe(item.value(), ""));
            val.getStyleClass().add("admin-review-meta-value");
            val.setWrapText(true);

            detailsGrid.add(key, 0, rowIdx);
            detailsGrid.add(val, 1, rowIdx);
            rowIdx++;
        }
    }

    private void startPulseAnimation() {
        if (pulseAnimation != null) {
            if (pulseAnimation.getStatus() != Animation.Status.RUNNING) {
                pulseAnimation.play();
            }
            return;
        }
        ScaleTransition scale = new ScaleTransition(Duration.millis(1150), pulseRing);
        scale.setFromX(0.92);
        scale.setFromY(0.92);
        scale.setToX(1.24);
        scale.setToY(1.24);
        scale.setAutoReverse(true);
        scale.setCycleCount(Animation.INDEFINITE);

        FadeTransition fade = new FadeTransition(Duration.millis(1150), pulseRing);
        fade.setFromValue(0.85);
        fade.setToValue(0.22);
        fade.setAutoReverse(true);
        fade.setCycleCount(Animation.INDEFINITE);

        pulseAnimation = new ParallelTransition(scale, fade);
        pulseAnimation.play();
    }

    private void bindLifecycleCleanup() {
        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null) {
                stopAnimations();
            }
        });
        visibleProperty().addListener((obs, wasVisible, isVisible) -> {
            if (!Boolean.TRUE.equals(isVisible)) {
                stopAnimations();
            }
        });
    }

    private static String stateHeroClass(ReviewState s) {
        return switch (s) {
            case APPROVED -> "admin-review-hero-approved";
            case REJECTED -> "admin-review-hero-rejected";
            case PENDING -> "admin-review-hero-pending";
        };
    }

    private static String statePillClass(ReviewState s) {
        return switch (s) {
            case APPROVED -> "admin-review-pill-approved";
            case REJECTED -> "admin-review-pill-rejected";
            case PENDING -> "admin-review-pill-pending";
        };
    }

    private static String stateRowClass(ReviewState s) {
        return switch (s) {
            case APPROVED -> "admin-review-stage-row-approved";
            case REJECTED -> "admin-review-stage-row-rejected";
            case PENDING -> "admin-review-stage-row-pending";
        };
    }

    private static String stateChipClass(ReviewState s) {
        return switch (s) {
            case APPROVED -> "admin-review-chip-approved";
            case REJECTED -> "admin-review-chip-rejected";
            case PENDING -> "admin-review-chip-pending";
        };
    }

    private static String safe(String value, String fallback) {
        return value == null ? fallback : Objects.toString(value.trim(), fallback);
    }
}
