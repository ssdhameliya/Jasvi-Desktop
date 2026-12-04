package org.example.util;

import javafx.animation.*;
import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Bounds;
import javafx.geometry.Point3D;
import javafx.scene.AmbientLight;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.PerspectiveCamera;
import javafx.scene.PointLight;
import javafx.scene.Scene;
import javafx.scene.SceneAntialiasing;
import javafx.scene.SubScene;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Box;
import javafx.scene.shape.Cylinder;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.Sphere;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.shape.VertexFormat;
import javafx.scene.transform.Rotate;
import javafx.util.Duration;
import org.example.service.BrandingService;

import java.util.ArrayList;
import java.util.List;

/**
 * Executive 3D scene-graph, aurora glassmorphism refraction backdrop,
 * and smooth choreography engine for startup and authentication screens.
 *
 * <p>All 2D surface colors, glass translucency, and borders live strictly in
 * {@code light-theme.css} and {@code dark-theme.css}. All 3D materials sync
 * live with the active {@code dse-theme-light} / {@code dse-theme-dark} root class
 * and automatically pause when the scene detaches or hides.</p>
 */
public final class Auth3dMotionSupport {
    private static final String BACKDROP_LAYER_KEY = "erp.auth.backdrop.layer";
    private static final String HERO_LAYER_KEY = "erp.auth.hero.layer";
    private static final String PANEL_BG_LAYER_KEY = "erp.panel.bg.layer";
    private static final String MOTION_INSTALLED_KEY = "erp.auth.motion.installed";

    private Auth3dMotionSupport() {}

    /** Renders a server-supplied PNG CAPTCHA image inside a stylized Label host without leaking plaintext codes. */
    public static void applyCaptchaGraphic(javafx.scene.control.Label label, String imageBase64, String fallbackText) {
        if (label == null) return;
        if (imageBase64 != null && !imageBase64.isBlank()) {
            try {
                byte[] bytes = java.util.Base64.getDecoder().decode(imageBase64.trim());
                javafx.scene.image.Image image = new javafx.scene.image.Image(new java.io.ByteArrayInputStream(bytes));
                if (!image.isError()) {
                    javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(image);
                    view.setFitHeight(36);
                    view.setPreserveRatio(true);
                    view.setSmooth(true);
                    label.setText("");
                    label.setGraphic(view);
                    return;
                }
            } catch (Exception ignored) {}
        }
        label.setGraphic(null);
        label.setText(fallbackText == null ? "------" : fallbackText);
    }

    public static void enhanceAuthRoot(Parent root) {
        if (root == null) return;
        boolean isSetup = root.getStyleClass().contains("setup-page");
        boolean isAuth = root.getStyleClass().contains("auth-page");
        if (!isAuth && !isSetup) return;

        if (isAuth && !root.getStyleClass().contains("auth-experience-v2")) {
            root.getStyleClass().add("auth-experience-v2");
        }
        if (isSetup && !root.getStyleClass().contains("setup-experience-v2")) {
            root.getStyleClass().add("setup-experience-v2");
        }

        if (Boolean.TRUE.equals(root.getProperties().get(MOTION_INSTALLED_KEY))) return;
        root.getProperties().put(MOTION_INSTALLED_KEY, true);

        List<Runnable> disposers = new ArrayList<>();
        List<Animation> animations = new ArrayList<>();
        List<Runnable> themeSyncHooks = new ArrayList<>();
        boolean swPipeline = isSoftwarePipeline();

        installHeroBrand3dLayer(root, disposers, animations, themeSyncHooks, swPipeline);
        installCenterGlassBackdrop(root, disposers, animations, themeSyncHooks, swPipeline);
        if (!swPipeline) {
            installStaggeredEntrance(root, animations);
        }

        // Live sync 3D materials whenever theme toggles between Light & Dark
        root.getStyleClass().addListener((ListChangeListener<String>) change -> {
            while (change.next()) {
                if (change.wasAdded() || change.wasRemoved()) {
                    themeSyncHooks.forEach(Runnable::run);
                }
            }
        });

        // Clean lifecycle management: pause/stop timers when leaving auth/splash screen
        root.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null) {
                stopAll(animations, disposers);
            } else {
                themeSyncHooks.forEach(Runnable::run);
                if (!swPipeline) attachParallax(root, newScene);
                newScene.windowProperty().addListener((wObs, oldWin, newWin) -> {
                    if (newWin != null) {
                        newWin.showingProperty().addListener((sObs, wasShowing, isShowing) -> {
                            if (!isShowing) {
                                stopAll(animations, disposers);
                            }
                        });
                    }
                });
            }
        });

        if (root.getScene() != null) {
            themeSyncHooks.forEach(Runnable::run);
            if (!swPipeline) attachParallax(root, root.getScene());
        }
    }

    public static boolean isSoftwarePipeline() {
        return "sw".equalsIgnoreCase(System.getProperty("prism.order", "").trim());
    }

    /**
     * Smoothly transitions between two sibling form panels (e.g. Login <-> Forgot Password,
     * Setup steps) with web-like fade + gentle vertical lift while keeping layout bounds exact.
     */
    public static void transitionPanels(Node outgoing, Node incoming) {
        if (outgoing != null && outgoing != incoming) {
            outgoing.setOpacity(1.0);
            outgoing.setTranslateY(0);
            outgoing.setManaged(false);
            outgoing.setVisible(false);
        }
        if (incoming != null) {
            incoming.setManaged(true);
            incoming.setVisible(true);
            incoming.setOpacity(0.0);
            incoming.setTranslateY(14.0);

            FadeTransition fade = new FadeTransition(Duration.millis(260), incoming);
            fade.setFromValue(0.0);
            fade.setToValue(1.0);
            fade.setInterpolator(Interpolator.SPLINE(0.22, 1.0, 0.36, 1.0));

            TranslateTransition slide = new TranslateTransition(Duration.millis(280), incoming);
            slide.setFromY(14.0);
            slide.setToY(0.0);
            slide.setInterpolator(Interpolator.SPLINE(0.22, 1.0, 0.36, 1.0));

            new ParallelTransition(fade, slide).play();
        }
    }

    /** Animates splash stage row highlight & progress smoothing safely on the FX thread. */
    public static void animateSplashProgress(javafx.scene.control.ProgressBar bar, double targetProgress) {
        if (bar == null) return;
        double clamped = Math.max(0.0, Math.min(1.0, targetProgress));
        Timeline prev = bar.getProperties().get("erp.splash.progress.anim") instanceof Timeline t ? t : null;
        if (prev != null) prev.stop();
        Timeline anim = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(bar.progressProperty(), Math.max(0.0, bar.getProgress()))),
                new KeyFrame(Duration.millis(420), new KeyValue(bar.progressProperty(), clamped, Interpolator.SPLINE(0.22, 1.0, 0.36, 1.0)))
        );
        bar.getProperties().put("erp.splash.progress.anim", anim);
        anim.play();
    }

    public static void updateSplashActiveRow(Parent root, int activeStage) {
        if (root == null) return;
        var rows = new ArrayList<>(root.lookupAll(".splash-stage-row"));
        for (int i = 0; i < rows.size(); i++) {
            Node row = rows.get(i);
            int stageNum = i + 1;
            row.getStyleClass().removeAll("splash-stage-row-active", "splash-stage-row-done");
            if (stageNum < activeStage) {
                row.getStyleClass().add("splash-stage-row-done");
            } else if (stageNum == activeStage) {
                row.getStyleClass().add("splash-stage-row-active");
                Node iconBox = row.lookup(".splash-stage-icon");
                if (iconBox != null) {
                    ScaleTransition pulse = new ScaleTransition(Duration.millis(260), iconBox);
                    pulse.setFromX(0.92);
                    pulse.setFromY(0.92);
                    pulse.setToX(1.06);
                    pulse.setToY(1.06);
                    pulse.setAutoReverse(true);
                    pulse.setCycleCount(2);
                    pulse.play();
                }
            }
        }
    }

    private static void installHeroBrand3dLayer(Parent root,
                                                List<Runnable> disposers,
                                                List<Animation> animations,
                                                List<Runnable> themeSyncHooks,
                                                boolean swPipeline) {
        Node panel = root.lookup(".auth-unified-brand-panel");
        if (panel == null) panel = root.lookup(".auth-brand-panel");
        if (panel == null) panel = root.lookup(".setup-brand-panel");
        if (!(panel instanceof VBox brandBox) || brandBox.getProperties().containsKey(HERO_LAYER_KEY)) return;

        Pane layer = new Pane();
        layer.getStyleClass().add("auth-hero-3d-layer");
        layer.setManaged(false);
        layer.setMouseTransparent(true);

        // Two subtle glass sheen bokeh orbs on the left gradient hero
        Region orbA = new Region();
        orbA.getStyleClass().addAll("auth-hero-orb", "auth-hero-orb-a");
        orbA.setPrefSize(290, 290);
        orbA.setTranslateX(-55);
        orbA.setTranslateY(-45);

        Region orbB = new Region();
        orbB.getStyleClass().addAll("auth-hero-orb", "auth-hero-orb-b");
        orbB.setPrefSize(240, 240);
        orbB.setTranslateX(190);
        orbB.setTranslateY(360);

        if (!swPipeline) {
            orbA.setEffect(new GaussianBlur(64));
            orbB.setEffect(new GaussianBlur(58));
        }

        layer.getChildren().addAll(orbA, orbB);

        // Native JavaFX 3D Precision Gyroscope SubScene (GPU pipelines only; sw CPU mode keeps static cached ambient backdrop)
        Gyro3dRig heroGyro = swPipeline ? null : createGyro3dRig(true);
        if (heroGyro != null) {
            layer.getChildren().add(heroGyro.subScene());
            disposers.add(heroGyro.timer()::stop);
            themeSyncHooks.add(() -> heroGyro.applyTheme(isDarkRoot(root)));
            brandBox.getProperties().put("erp.auth.gyro.hero", heroGyro);
        }

        if (swPipeline) {
            layer.setCache(true);
            layer.setCacheHint(javafx.scene.CacheHint.SPEED);
        } else {
            Timeline orbAnim = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new KeyValue(orbA.translateXProperty(), -55),
                            new KeyValue(orbA.translateYProperty(), -45),
                            new KeyValue(orbB.translateXProperty(), 190),
                            new KeyValue(orbB.translateYProperty(), 360)),
                    new KeyFrame(Duration.seconds(9),
                            new KeyValue(orbA.translateXProperty(), 35, Interpolator.EASE_BOTH),
                            new KeyValue(orbA.translateYProperty(), 40, Interpolator.EASE_BOTH),
                            new KeyValue(orbB.translateXProperty(), 95, Interpolator.EASE_BOTH),
                            new KeyValue(orbB.translateYProperty(), 270, Interpolator.EASE_BOTH))
            );
            orbAnim.setAutoReverse(true);
            orbAnim.setCycleCount(Timeline.INDEFINITE);
            orbAnim.play();
            animations.add(orbAnim);
        }

        Runnable resizeHero = () -> {
            double w = brandBox.getWidth();
            double h = brandBox.getHeight();
            if (w <= 0 || h <= 0) return;
            layer.resizeRelocate(0, 0, w, h);
            layer.setClip(new javafx.scene.shape.Rectangle(w, h));
            if (heroGyro != null) {
                heroGyro.subScene().setWidth(w);
                heroGyro.subScene().setHeight(h);
            }
        };
        brandBox.widthProperty().addListener((o, a, b) -> resizeHero.run());
        brandBox.heightProperty().addListener((o, a, b) -> resizeHero.run());

        brandBox.getChildren().addFirst(layer);
        brandBox.getProperties().put(HERO_LAYER_KEY, layer);
        Platform.runLater(resizeHero);
    }

    private static void installCenterGlassBackdrop(Parent root,
                                                   List<Runnable> disposers,
                                                   List<Animation> animations,
                                                   List<Runnable> themeSyncHooks,
                                                   boolean swPipeline) {
        StackPane host = findCenterHost(root);
        if (host == null || host.getProperties().containsKey(BACKDROP_LAYER_KEY)) return;

        StackPane layer = new StackPane();
        layer.getStyleClass().add("auth-backdrop-3d-layer");
        layer.setManaged(false);
        layer.setMouseTransparent(true);

        Pane orbCanvas = new Pane();
        orbCanvas.setMouseTransparent(true);

        Region aurora1 = new Region();
        aurora1.getStyleClass().addAll("auth-aurora-orb", "auth-aurora-orb-primary");
        aurora1.setPrefSize(380, 380);
        aurora1.setTranslateX(40);
        aurora1.setTranslateY(30);

        Region aurora2 = new Region();
        aurora2.getStyleClass().addAll("auth-aurora-orb", "auth-aurora-orb-secondary");
        aurora2.setPrefSize(340, 340);
        aurora2.setTranslateX(460);
        aurora2.setTranslateY(340);

        Region aurora3 = new Region();
        aurora3.getStyleClass().addAll("auth-aurora-orb", "auth-aurora-orb-accent");
        aurora3.setPrefSize(280, 280);
        aurora3.setTranslateX(260);
        aurora3.setTranslateY(140);

        if (!swPipeline) {
            aurora1.setEffect(new GaussianBlur(72));
            aurora2.setEffect(new GaussianBlur(70));
            aurora3.setEffect(new GaussianBlur(66));
        }

        orbCanvas.getChildren().addAll(aurora1, aurora2, aurora3);
        layer.getChildren().add(orbCanvas);

        Gyro3dRig centerRig = swPipeline ? null : createGyro3dRig(false);
        if (centerRig != null) {
            layer.getChildren().add(centerRig.subScene());
            disposers.add(centerRig.timer()::stop);
            themeSyncHooks.add(() -> centerRig.applyTheme(isDarkRoot(root)));
            host.getProperties().put("erp.auth.gyro.center", centerRig);
        }

        if (swPipeline) {
            layer.setCache(true);
            layer.setCacheHint(javafx.scene.CacheHint.SPEED);
        } else {
            // Smooth ambient aurora drift behind the frosted glass card (GPU pipelines only)
            Timeline auroraDrift = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new KeyValue(aurora1.translateXProperty(), 40),
                            new KeyValue(aurora1.translateYProperty(), 30),
                            new KeyValue(aurora2.translateXProperty(), 460),
                            new KeyValue(aurora2.translateYProperty(), 340),
                            new KeyValue(aurora3.translateXProperty(), 260),
                            new KeyValue(aurora3.translateYProperty(), 140)),
                    new KeyFrame(Duration.seconds(11),
                            new KeyValue(aurora1.translateXProperty(), 150, Interpolator.EASE_BOTH),
                            new KeyValue(aurora1.translateYProperty(), 110, Interpolator.EASE_BOTH),
                            new KeyValue(aurora2.translateXProperty(), 340, Interpolator.EASE_BOTH),
                            new KeyValue(aurora2.translateYProperty(), 240, Interpolator.EASE_BOTH),
                            new KeyValue(aurora3.translateXProperty(), 390, Interpolator.EASE_BOTH),
                            new KeyValue(aurora3.translateYProperty(), 70, Interpolator.EASE_BOTH))
            );
            auroraDrift.setAutoReverse(true);
            auroraDrift.setCycleCount(Timeline.INDEFINITE);
            auroraDrift.play();
            animations.add(auroraDrift);
        }

        Runnable resizeCenter = () -> {
            double w = host.getWidth();
            double h = host.getHeight();
            if (w <= 0 || h <= 0) return;
            layer.resizeRelocate(0, 0, w, h);
            orbCanvas.setPrefSize(w, h);
            layer.setClip(new javafx.scene.shape.Rectangle(w, h));
            aurora2.setLayoutX(Math.max(0, w - 580));
            aurora2.setLayoutY(Math.max(0, h - 490));
            aurora3.setLayoutX(Math.max(0, (w - 280) * 0.45));
            aurora3.setLayoutY(Math.max(0, (h - 280) * 0.35));
            if (centerRig != null) {
                centerRig.subScene().setWidth(w);
                centerRig.subScene().setHeight(h);
            }
            // Tone down ambient orbs smoothly if Settings wallpaper is active
            boolean customWallpaper = BrandingService.isPanelBackgroundEnabled()
                    && BrandingService.panelBackgroundImage() != null;
            layer.setOpacity(customWallpaper ? 0.42 : 1.0);
        };
        host.widthProperty().addListener((o, a, b) -> resizeCenter.run());
        host.heightProperty().addListener((o, a, b) -> resizeCenter.run());

        // Keep Settings-managed BrandImagePresenter panel background at index 0
        int insertIndex = host.getProperties().containsKey(PANEL_BG_LAYER_KEY) && !host.getChildren().isEmpty() ? 1 : 0;
        host.getChildren().add(insertIndex, layer);
        host.getProperties().put(BACKDROP_LAYER_KEY, layer);
        Platform.runLater(resizeCenter);
    }

    private static StackPane findCenterHost(Parent root) {
        for (String selector : List.of("#rootPane", "#splashCenterHost", "#registrationCenterHost", "#emailCenterHost", "#setupCenterHost")) {
            Node found = root.lookup(selector);
            if (found instanceof StackPane sp) return sp;
        }
        Node content = root.lookup(".auth-unified-content");
        return content instanceof StackPane sp ? sp : null;
    }

    private static void installStaggeredEntrance(Parent root, List<Animation> animations) {
        Node card = root.lookup(".auth-card");
        if (card == null) card = root.lookup(".setup-card");
        if (card != null) {
            card.setOpacity(0.0);
            card.setTranslateY(18.0);
            card.setScaleX(0.985);
            card.setScaleY(0.985);

            FadeTransition fade = new FadeTransition(Duration.millis(420), card);
            fade.setFromValue(0.0);
            fade.setToValue(1.0);
            fade.setInterpolator(Interpolator.SPLINE(0.22, 1.0, 0.36, 1.0));

            TranslateTransition lift = new TranslateTransition(Duration.millis(460), card);
            lift.setFromY(18.0);
            lift.setToY(0.0);
            lift.setInterpolator(Interpolator.SPLINE(0.22, 1.0, 0.36, 1.0));

            ScaleTransition settle = new ScaleTransition(Duration.millis(460), card);
            settle.setFromX(0.985);
            settle.setFromY(0.985);
            settle.setToX(1.0);
            settle.setToY(1.0);
            settle.setInterpolator(Interpolator.SPLINE(0.22, 1.0, 0.36, 1.0));

            ParallelTransition cardReveal = new ParallelTransition(fade, lift, settle);
            cardReveal.play();
            animations.add(cardReveal);
        }

        // Stagger splash rows gently if present
        var rows = new ArrayList<>(root.lookupAll(".splash-stage-row"));
        for (int i = 0; i < rows.size(); i++) {
            Node row = rows.get(i);
            row.setOpacity(0.0);
            row.setTranslateY(10.0);
            FadeTransition rf = new FadeTransition(Duration.millis(280), row);
            rf.setDelay(Duration.millis(90 + i * 55L));
            rf.setFromValue(0.0);
            rf.setToValue(1.0);
            TranslateTransition rt = new TranslateTransition(Duration.millis(300), row);
            rt.setDelay(Duration.millis(90 + i * 55L));
            rt.setFromY(10.0);
            rt.setToY(0.0);
            rt.setInterpolator(Interpolator.SPLINE(0.22, 1.0, 0.36, 1.0));
            ParallelTransition pt = new ParallelTransition(rf, rt);
            pt.play();
            animations.add(pt);
        }
    }

    private static void attachParallax(Parent root, Scene scene) {
        if (Boolean.TRUE.equals(scene.getProperties().get("erp.auth.parallax.bound"))) return;
        scene.getProperties().put("erp.auth.parallax.bound", true);

        Node brandNode = root.lookup(".auth-unified-brand-panel");
        Gyro3dRig heroRig = brandNode != null && brandNode.getProperties().get("erp.auth.gyro.hero") instanceof Gyro3dRig h ? h : null;
        StackPane centerHost = findCenterHost(root);
        Gyro3dRig centerRig = centerHost != null && centerHost.getProperties().get("erp.auth.gyro.center") instanceof Gyro3dRig c ? c : null;
        if (heroRig == null && centerRig == null) return;

        scene.addEventFilter(MouseEvent.MOUSE_MOVED, event -> {
            double w = Math.max(1.0, scene.getWidth());
            double h = Math.max(1.0, scene.getHeight());
            double nx = (event.getSceneX() / w) * 2.0 - 1.0; // -1..1
            double ny = (event.getSceneY() / h) * 2.0 - 1.0;

            if (heroRig != null) heroRig.setParallax(nx, ny);
            if (centerRig != null) centerRig.setParallax(nx, ny);
        });
    }

    private static Gyro3dRig createGyro3dRig(boolean heroVariant) {
        try {
            if (!Platform.isSupported(ConditionalFeature.SCENE3D)) {
                return null;
            }
        } catch (Throwable ignored) {
            return null;
        }

        Group world = new Group();
        Group rigGroup = new Group();

        Rotate rotX = new Rotate(heroVariant ? 18 : -14, Rotate.X_AXIS);
        Rotate rotY = new Rotate(heroVariant ? -16 : 22, Rotate.Y_AXIS);
        Rotate rotZ = new Rotate(0, Rotate.Z_AXIS);
        rigGroup.getTransforms().addAll(rotX, rotY, rotZ);

        PhongMaterial primaryRingMat = new PhongMaterial();
        PhongMaterial secondaryRingMat = new PhongMaterial();
        PhongMaterial coreCrystalMat = new PhongMaterial();
        PhongMaterial satelliteMat = new PhongMaterial();

        // Precision 3D wireframe-style torus rings + crystal diamond core + orbiting satellites
        MeshView outerRing = buildTorusRing(heroVariant ? 165 : 220, heroVariant ? 2.4 : 1.9, 72, 14);
        outerRing.setMaterial(primaryRingMat);
        outerRing.getTransforms().add(new Rotate(68, Rotate.X_AXIS));

        MeshView midRing = buildTorusRing(heroVariant ? 124 : 162, heroVariant ? 2.0 : 1.5, 64, 12);
        midRing.setMaterial(secondaryRingMat);
        midRing.getTransforms().addAll(new Rotate(-52, Rotate.X_AXIS), new Rotate(38, Rotate.Y_AXIS));

        MeshView innerRing = buildTorusRing(heroVariant ? 86 : 114, heroVariant ? 1.6 : 1.2, 56, 12);
        innerRing.setMaterial(primaryRingMat);
        innerRing.getTransforms().addAll(new Rotate(35, Rotate.X_AXIS), new Rotate(-60, Rotate.Z_AXIS));

        // Central faceted crystal box + floating accent spheres
        Box coreGem = new Box(heroVariant ? 40 : 48, heroVariant ? 40 : 48, heroVariant ? 40 : 48);
        coreGem.setMaterial(coreCrystalMat);
        coreGem.getTransforms().addAll(new Rotate(45, Rotate.X_AXIS), new Rotate(45, Rotate.Z_AXIS));

        Sphere sat1 = new Sphere(heroVariant ? 7.5 : 8.5);
        sat1.setMaterial(satelliteMat);
        sat1.setTranslateX(heroVariant ? 165 : 220);

        Sphere sat2 = new Sphere(heroVariant ? 5.5 : 6.5);
        sat2.setMaterial(satelliteMat);
        sat2.setTranslateY(heroVariant ? -124 : -162);

        Cylinder axisRod = new Cylinder(1.1, heroVariant ? 250 : 320);
        axisRod.setMaterial(secondaryRingMat);
        axisRod.getTransforms().add(new Rotate(28, Rotate.Z_AXIS));

        Group outerOrbit = new Group(outerRing, sat1);
        Group midOrbit = new Group(midRing, sat2, axisRod);
        rigGroup.getChildren().addAll(outerOrbit, midOrbit, innerRing, coreGem);
        if (!heroVariant) {
            rigGroup.setTranslateX(140);
            rigGroup.setTranslateY(-20);
            rigGroup.setTranslateZ(120);
        } else {
            rigGroup.setTranslateZ(40);
        }

        AmbientLight ambient = new AmbientLight(Color.rgb(210, 228, 255, 0.72));
        PointLight keyLight = new PointLight(Color.rgb(180, 220, 255));
        keyLight.setTranslateX(-220);
        keyLight.setTranslateY(-240);
        keyLight.setTranslateZ(-320);

        PointLight rimLight = new PointLight(Color.rgb(140, 175, 255));
        rimLight.setTranslateX(260);
        rimLight.setTranslateY(210);
        rimLight.setTranslateZ(-200);

        world.getChildren().addAll(rigGroup, ambient, keyLight, rimLight);

        PerspectiveCamera camera = new PerspectiveCamera(true);
        camera.setNearClip(0.1);
        camera.setFarClip(2500.0);
        camera.setFieldOfView(36);
        camera.setTranslateZ(heroVariant ? -640 : -780);

        SubScene subScene = new SubScene(world, 420, 620, true, SceneAntialiasing.BALANCED);
        subScene.setFill(Color.TRANSPARENT);
        subScene.setCamera(camera);
        subScene.setMouseTransparent(true);

        final double[] targetParallax = {0.0, 0.0};
        final double[] smoothParallax = {0.0, 0.0};

        Rotate gemSpin = new Rotate(0, Rotate.Y_AXIS);
        coreGem.getTransforms().add(gemSpin);
        Rotate outerSpin = new Rotate(0, Rotate.Z_AXIS);
        outerOrbit.getTransforms().add(outerSpin);
        Rotate midSpin = new Rotate(0, Rotate.Y_AXIS);
        midOrbit.getTransforms().add(midSpin);

        final long startNanos = System.nanoTime();
        AnimationTimer timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                double t = (now - startNanos) / 1_000_000_000.0;
                smoothParallax[0] += (targetParallax[0] - smoothParallax[0]) * 0.06;
                smoothParallax[1] += (targetParallax[1] - smoothParallax[1]) * 0.06;

                double baseX = heroVariant ? 16.0 : -12.0;
                double baseY = heroVariant ? -14.0 : 18.0;
                rotX.setAngle(baseX + Math.sin(t * 0.45) * 4.5 - smoothParallax[1] * 10.0);
                rotY.setAngle(baseY + Math.cos(t * 0.38) * 6.5 + smoothParallax[0] * 12.0);
                rotZ.setAngle(Math.sin(t * 0.25) * 3.0);

                outerSpin.setAngle((t * 14.0) % 360.0);
                midSpin.setAngle((-t * 19.0) % 360.0);
                gemSpin.setAngle((t * 26.0) % 360.0);
                rigGroup.setTranslateY((heroVariant ? 0.0 : -15.0) + Math.sin(t * 1.1) * 7.5);
            }
        };
        timer.start();

        return new Gyro3dRig(
                subScene,
                timer,
                primaryRingMat,
                secondaryRingMat,
                coreCrystalMat,
                satelliteMat,
                heroVariant,
                (nx, ny) -> {
                    targetParallax[0] = Math.max(-1.0, Math.min(1.0, nx));
                    targetParallax[1] = Math.max(-1.0, Math.min(1.0, ny));
                }
        );
    }

    /** Generates a smooth 3D Torus MeshView natively in JavaFX without external assets. */
    private static MeshView buildTorusRing(double majorRadius, double minorRadius, int majorSegments, int minorSegments) {
        TriangleMesh mesh = new TriangleMesh(VertexFormat.POINT_TEXCOORD);
        mesh.getTexCoords().addAll(0f, 0f);

        for (int i = 0; i < majorSegments; i++) {
            double u = 2.0 * Math.PI * i / majorSegments;
            double cosU = Math.cos(u);
            double sinU = Math.sin(u);
            for (int j = 0; j < minorSegments; j++) {
                double v = 2.0 * Math.PI * j / minorSegments;
                double cosV = Math.cos(v);
                double sinV = Math.sin(v);
                float x = (float) ((majorRadius + minorRadius * cosV) * cosU);
                float y = (float) ((majorRadius + minorRadius * cosV) * sinU);
                float z = (float) (minorRadius * sinV);
                mesh.getPoints().addAll(x, y, z);
            }
        }

        for (int i = 0; i < majorSegments; i++) {
            int nextI = (i + 1) % majorSegments;
            for (int j = 0; j < minorSegments; j++) {
                int nextJ = (j + 1) % minorSegments;
                int p00 = i * minorSegments + j;
                int p10 = nextI * minorSegments + j;
                int p11 = nextI * minorSegments + nextJ;
                int p01 = i * minorSegments + nextJ;

                mesh.getFaces().addAll(p00, 0, p10, 0, p11, 0);
                mesh.getFaces().addAll(p00, 0, p11, 0, p01, 0);
            }
        }

        MeshView view = new MeshView(mesh);
        view.setMouseTransparent(true);
        return view;
    }

    private static boolean isDarkRoot(Parent root) {
        return root != null && root.getStyleClass().contains("dse-theme-dark");
    }

    private static void stopAll(List<Animation> animations, List<Runnable> disposers) {
        for (Animation anim : animations) {
            try { anim.stop(); } catch (Exception ignored) {}
        }
        for (Runnable d : disposers) {
            try { d.run(); } catch (Exception ignored) {}
        }
    }

    @FunctionalInterface
    private interface ParallaxSink {
        void accept(double nx, double ny);
    }

    private record Gyro3dRig(
            SubScene subScene,
            AnimationTimer timer,
            PhongMaterial primaryRingMat,
            PhongMaterial secondaryRingMat,
            PhongMaterial coreCrystalMat,
            PhongMaterial satelliteMat,
            boolean heroVariant,
            ParallaxSink parallaxSink
    ) {
        void setParallax(double nx, double ny) {
            parallaxSink.accept(nx, ny);
        }

        void applyTheme(boolean dark) {
            if (heroVariant) {
                primaryRingMat.setDiffuseColor(Color.rgb(165, 224, 255, dark ? 0.34 : 0.30));
                primaryRingMat.setSpecularColor(Color.rgb(255, 255, 255, 0.72));
                secondaryRingMat.setDiffuseColor(Color.rgb(129, 140, 248, dark ? 0.30 : 0.26));
                secondaryRingMat.setSpecularColor(Color.rgb(219, 234, 254, 0.65));
                coreCrystalMat.setDiffuseColor(Color.rgb(96, 165, 250, dark ? 0.28 : 0.22));
                coreCrystalMat.setSpecularColor(Color.rgb(255, 255, 255, 0.85));
                satelliteMat.setDiffuseColor(Color.rgb(103, 232, 249, 0.72));
                satelliteMat.setSpecularColor(Color.WHITE);
            } else {
                primaryRingMat.setDiffuseColor(dark
                        ? Color.rgb(56, 189, 248, 0.34)
                        : Color.rgb(37, 99, 235, 0.22));
                primaryRingMat.setSpecularColor(dark
                        ? Color.rgb(186, 230, 253, 0.85)
                        : Color.rgb(255, 255, 255, 0.90));
                secondaryRingMat.setDiffuseColor(dark
                        ? Color.rgb(167, 139, 250, 0.30)
                        : Color.rgb(99, 102, 241, 0.18));
                secondaryRingMat.setSpecularColor(Color.rgb(224, 231, 255, 0.80));
                coreCrystalMat.setDiffuseColor(dark
                        ? Color.rgb(30, 64, 175, 0.36)
                        : Color.rgb(59, 130, 246, 0.16));
                coreCrystalMat.setSpecularColor(Color.WHITE);
                satelliteMat.setDiffuseColor(dark
                        ? Color.rgb(52, 211, 153, 0.75)
                        : Color.rgb(14, 165, 233, 0.52));
                satelliteMat.setSpecularColor(Color.WHITE);
            }
        }
    }
}
