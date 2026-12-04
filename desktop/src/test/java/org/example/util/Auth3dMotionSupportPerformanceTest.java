package org.example.util;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class Auth3dMotionSupportPerformanceTest {

    private static boolean javaFxAvailable = false;

    @BeforeAll
    static void initJavaFx() {
        if (GraphicsEnvironment.isHeadless()) {
            javaFxAvailable = false;
            return;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("linux") && (System.getenv("DISPLAY") == null || System.getenv("DISPLAY").isBlank())) {
            javaFxAvailable = false;
            return;
        }
        try {
            CountDownLatch latch = new CountDownLatch(1);
            Platform.startup(latch::countDown);
            if (latch.await(3, TimeUnit.SECONDS)) {
                javaFxAvailable = true;
            }
        } catch (IllegalStateException alreadyStarted) {
            javaFxAvailable = true;
        } catch (Throwable ignored) {
            javaFxAvailable = false;
        }
    }

    @Test
    void detectsSoftwarePipelinePropertyAccurately() {
        String prev = System.getProperty("prism.order");
        try {
            System.setProperty("prism.order", "sw");
            assertTrue(Auth3dMotionSupport.isSoftwarePipeline());

            System.setProperty("prism.order", "SW");
            assertTrue(Auth3dMotionSupport.isSoftwarePipeline());

            System.setProperty("prism.order", "d3d");
            assertFalse(Auth3dMotionSupport.isSoftwarePipeline());

            System.clearProperty("prism.order");
            assertFalse(Auth3dMotionSupport.isSoftwarePipeline());
        } finally {
            if (prev == null) System.clearProperty("prism.order");
            else System.setProperty("prism.order", prev);
        }
    }

    @Test
    void softwarePipelineSkips3dSubScenesAndGaussianBlursAndCachesLayers() {
        assumeTrue(javaFxAvailable, "Active graphical display required for JavaFX node hierarchy verification");
        String prev = System.getProperty("prism.order");
        try {
            System.setProperty("prism.order", "sw");
            BorderPane root = new BorderPane();
            root.getStyleClass().add("auth-page");

            VBox brand = new VBox();
            brand.getStyleClass().add("auth-unified-brand-panel");
            root.setLeft(brand);

            StackPane center = new StackPane();
            center.setId("rootPane");
            root.setCenter(center);

            Auth3dMotionSupport.enhanceAuthRoot(root);

            assertNull(brand.getProperties().get("erp.auth.gyro.hero"),
                    "Software pipeline must not attach 60 FPS hero 3D SubScene/AnimationTimer");
            assertNull(center.getProperties().get("erp.auth.gyro.center"),
                    "Software pipeline must not attach 60 FPS center 3D SubScene/AnimationTimer");

            Node heroLayer = brand.getChildren().getFirst();
            assertTrue(heroLayer.isCache(), "Static hero aurora layer must be cached under software pipeline");
            Node centerLayer = center.getChildren().getFirst();
            assertTrue(centerLayer.isCache(), "Static center aurora layer must be cached under software pipeline");
        } finally {
            if (prev == null) System.clearProperty("prism.order");
            else System.setProperty("prism.order", prev);
        }
    }

    @Test
    void loginControllerGuardsPerKeystrokeFocusReinstallAndWallpaperLayerCaches() throws Exception {
        Path loginPath = Files.exists(Path.of("desktop/src/main/java/org/example/controller/LoginController.java"))
                ? Path.of("desktop/src/main/java/org/example/controller/LoginController.java")
                : Path.of("src/main/java/org/example/controller/LoginController.java");
        String loginSource = Files.readString(loginPath);
        assertTrue(loginSource.contains("syncLoginFocusOrderIfChanged()")
                        && loginSource.contains("lastInstalledOtpActive"),
                "updateLoginMode must not reinstall WorkflowFocusManager on every username/password keystroke");

        Path presenterPath = Files.exists(Path.of("desktop/src/main/java/org/example/service/BrandImagePresenter.java"))
                ? Path.of("desktop/src/main/java/org/example/service/BrandImagePresenter.java")
                : Path.of("src/main/java/org/example/service/BrandImagePresenter.java");
        String presenterSource = Files.readString(presenterPath);
        assertTrue(presenterSource.contains("CacheHint.SPEED"),
                "BrandImagePresenter panel background layers must enable CacheHint.SPEED to prevent keystroke resampling");
    }
}
