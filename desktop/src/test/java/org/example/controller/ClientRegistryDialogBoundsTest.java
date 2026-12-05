package org.example.controller;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.example.util.OwnedDialog;
import org.example.util.PopupTableWorkspace;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ClientRegistryDialogBoundsTest {

    @Test
    void clientAndPlanDialogsUseWide90AndScrollableModulesSoSaveBarNeverClips() throws Exception {
        String source = Files.readString(Path.of("src/main/java/org/example/controller/ClientRegistryController.java"));
        assertTrue(source.contains("PopupTableWorkspace.applyWideWorkspace90(dialog, tableClients)"),
                "Edit/Register Client dialog must use 90% workspace sizing");
        assertTrue(source.contains("PopupTableWorkspace.applyWideWorkspace90(dialog, tablePlans)"),
                "Plan Editor dialog must use 90% workspace sizing");
        assertFalse(source.contains("dse-dialog-auto-height"),
                "ClientRegistryController must not attach dse-dialog-auto-height over wide90 workspace sizing");
        assertTrue(source.contains("applyBalancedSixColumnFormGrid(grid)"),
                "Both dialogs must balance all 6 form columns");

        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("linux") && (System.getenv("DISPLAY") == null || System.getenv("DISPLAY").isBlank())) {
            return;
        }
        try {
            CountDownLatch latch = new CountDownLatch(1);
            Platform.startup(latch::countDown);
            latch.await(15, TimeUnit.SECONDS);
        } catch (IllegalStateException ignoredAlreadyStarted) {
        }

        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> err = new AtomicReference<>();
        Platform.runLater(() -> {
            try {
                ClientRegistryController ctrl = new ClientRegistryController();
                Map<String, CheckBox> toggles = new LinkedHashMap<>();
                VBox moduleSection = ctrl.buildIosModuleTogglePanel(toggles, List.of("SALES", "PURCHASE"));

                assertTrue(toggles.size() >= 30, "Expected full subscription module catalog");
                assertTrue(moduleSection.getChildren().stream().anyMatch(n -> n instanceof ScrollPane),
                        "Module section must place toggle pills inside a ScrollPane");

                ScrollPane sp = moduleSection.getChildren().stream()
                        .filter(ScrollPane.class::isInstance)
                        .map(ScrollPane.class::cast)
                        .findFirst()
                        .orElseThrow();
                assertTrue(sp.isFitToWidth());
                assertEquals(ScrollPane.ScrollBarPolicy.NEVER, sp.getHbarPolicy());
                assertTrue(sp.getStyleClass().contains("dse-dialog-scroll"));

                GridPane formGrid = new GridPane();
                ClientRegistryController.applyBalancedSixColumnFormGrid(formGrid);
                assertEquals(6, formGrid.getColumnConstraints().size());
                assertEquals(Priority.ALWAYS, formGrid.getColumnConstraints().get(5).getHgrow());

                VBox rootBox = new VBox(10, formGrid, new Separator(), moduleSection);
                VBox.setVgrow(moduleSection, Priority.ALWAYS);

                Dialog<ButtonType> dialog = new OwnedDialog<>((javafx.scene.Node) null);
                ButtonType saveBtn = new ButtonType("Update & Re-Sign License", ButtonBar.ButtonData.OK_DONE);
                dialog.getDialogPane().getButtonTypes().addAll(saveBtn, ButtonType.CANCEL);
                dialog.getDialogPane().setContent(rootBox);
                PopupTableWorkspace.applyWideWorkspace90(dialog, null);

                assertEquals(Boolean.TRUE, dialog.getDialogPane().getProperties().get("dse.dialog.wide90"));
                double minRequiredHeight = dialog.getDialogPane().minHeight(-1);
                assertTrue(minRequiredHeight <= 620,
                        "Dialog minimum height must remain compact enough for Save/Cancel buttons on 720p/768p screens, got: " + minRequiredHeight);
            } catch (Throwable t) {
                err.set(t);
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(15, TimeUnit.SECONDS));
        if (err.get() != null) {
            throw new AssertionError("ClientRegistry dialog bounds verification failed", err.get());
        }
    }
}
