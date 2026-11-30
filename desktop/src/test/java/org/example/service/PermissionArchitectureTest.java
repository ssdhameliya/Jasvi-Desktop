package org.example.service;

import org.example.model.AppUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PermissionArchitectureTest {
    @AfterEach
    void cleanup() {
        SessionService.clear();
    }

    @Test
    void administratorAliasesResolveToOneCanonicalAdminRole() {
        assertEquals("ADMIN", SessionService.canonicalRole("admin"));
        assertEquals("ADMIN", SessionService.canonicalRole(" Administrator "));
        assertTrue(SessionService.isAdminRole("Admin"));
        assertTrue(SessionService.isAdminRole("ADMINISTRATOR"));
        assertFalse(SessionService.isAdminRole("MANAGER"));
    }

    @Test
    void adminPermissionBypassDoesNotDependOnPermissionMatrixApi() {
        AppUser admin = new AppUser();
        admin.setRole("Administrator");
        SessionService.signIn(admin);

        assertTrue(PermissionService.allowed("USERS.VIEW"));
        assertTrue(PermissionService.allowed("BACKUP.VIEW"));
        assertTrue(PermissionService.allowed("SAFE_ROLLBACK.VIEW"));
        assertTrue(PermissionService.allowed("SAFE_ROLLBACK.EXECUTE"));
    }

    @Test
    void controllersDoNotInterpretCurrentSessionRoleDirectly() throws Exception {
        Path controllers = Path.of("src/main/java/org/example/controller");
        List<String> violations = new ArrayList<>();
        try (var files = Files.walk(controllers)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(path);
                if (source.contains("SessionService.current().getRole")) {
                    violations.add(path.toString());
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "Controllers must use SessionService.isAdmin()/canonicalRole() instead of decoding the live session role directly: "
                        + String.join(", ", violations));
    }

    @Test
    void permissionRefreshNotifiesLiveShellListenersForAdminWithoutApiCall() {
        AppUser admin = new AppUser();
        admin.setRole("ADMIN");
        SessionService.signIn(admin);
        AtomicInteger notifications = new AtomicInteger();
        Runnable listener = notifications::incrementAndGet;
        PermissionService.addChangeListener(listener);
        try {
            PermissionService.refreshStrict();
            assertEquals(1, notifications.get());
        } finally {
            PermissionService.removeChangeListener(listener);
        }
    }

    @Test
    void everyDashboardProtectedModuleIsRegisteredInCatalogAndGrantedToSuperAdminByDefault() throws Exception {
        AppUser superAdmin = new AppUser();
        superAdmin.setUsername("superadmin");
        superAdmin.setRole("SUPER_ADMIN");
        SessionService.signIn(superAdmin);

        String dashboardSource = Files.readString(Path.of("src/main/java/org/example/controller/DashboardController.java"));
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?:protect\\([^,]+,\\s*|PermissionService\\.allowed\\(|return\\s+)\"([A-Z0-9_]+)\\.([A-Z0-9_]+)\"")
                .matcher(dashboardSource);

        List<String> unregisteredModules = new ArrayList<>();
        List<String> deniedForSuperAdmin = new ArrayList<>();

        while (m.find()) {
            String module = m.group(1);
            String permKey = module + "." + m.group(2);
            var meta = org.example.shared.PermissionCatalog.module(module);
            if ("Other".equals(meta.category())) {
                unregisteredModules.add(module);
            }
            if (!PermissionService.allowed(permKey) || !PermissionService.isModuleSubscribed(module)) {
                deniedForSuperAdmin.add(permKey);
            }
        }

        assertTrue(unregisteredModules.isEmpty(),
                "Rule 22 violation: Every Dashboard module must be registered in PermissionCatalog so it appears in Permission Matrix & Subscription Plans: "
                        + String.join(", ", unregisteredModules));
        assertTrue(deniedForSuperAdmin.isEmpty(),
                "Rule 22 violation: SUPER_ADMIN must have default unconditional access to all modules: "
                        + String.join(", ", deniedForSuperAdmin));
    }

    @Test
    void unpermittedNavigationMenusAreHiddenAndUnmanagedNotMerelyDisabled() throws Exception {
        String dashboardSource = Files.readString(Path.of("src/main/java/org/example/controller/DashboardController.java"));
        assertTrue(dashboardSource.contains("node.setVisible(allowed);")
                        && dashboardSource.contains("node.setManaged(allowed);"),
                "setNavVisible must hide and unmanage unpermitted controls so no disabled ghost items or layout gaps remain");
        assertTrue(dashboardSource.contains("applyGroupVisibility(")
                        && dashboardSource.contains("applyTopBarWrapperVisibility(")
                        && dashboardSource.contains("applyUserMenuPermissions("),
                "DashboardController must hide empty accordion nav groups, top-bar action wrappers, and user-menu items when unpermitted");

        // Verify live JavaFX behavior when toolkit is available (Windows desktop & Xvfb CI)
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("linux") && (System.getenv("DISPLAY") == null || System.getenv("DISPLAY").isBlank())) {
            return;
        }
        try {
            var latch = new java.util.concurrent.CountDownLatch(1);
            javafx.application.Platform.startup(latch::countDown);
            latch.await(3, java.util.concurrent.TimeUnit.SECONDS);
        } catch (IllegalStateException ignoredAlreadyStarted) {
        }

        var done = new java.util.concurrent.CountDownLatch(1);
        var errorRef = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        javafx.application.Platform.runLater(() -> {
            try {
                var ctrl = new org.example.controller.DashboardController();

                var btnCustomer = new javafx.scene.control.Button("Customers");
                var btnSettings = new javafx.scene.control.Button("Settings");
                var btnSales = new javafx.scene.control.Button("Sales");
                var btnSalesRegister = new javafx.scene.control.Button("Sales Register");
                var btnCreateSale = new javafx.scene.control.Button("Create Sale");
                var salesRow = new javafx.scene.layout.StackPane(btnSales);
                var salesSubmenu = new javafx.scene.layout.VBox(btnSalesRegister, btnCreateSale);
                var salesGroup = new javafx.scene.layout.VBox(salesRow, salesSubmenu);
                salesGroup.getStyleClass().add("nav-group");

                var btnPurchase = new javafx.scene.control.Button("Purchase");
                var btnPurchaseRegister = new javafx.scene.control.Button("Purchase Register");
                var purchaseRow = new javafx.scene.layout.StackPane(btnPurchase);
                var purchaseSubmenu = new javafx.scene.layout.VBox(btnPurchaseRegister);
                var purchaseGroup = new javafx.scene.layout.VBox(purchaseRow, purchaseSubmenu);
                purchaseGroup.getStyleClass().add("nav-group");

                var shellNewSale = new javafx.scene.control.Button("New Sale");
                var btnReminderTop = new javafx.scene.control.Button();
                var reminderWrap = new javafx.scene.layout.StackPane(btnReminderTop);
                reminderWrap.getStyleClass().add("notification-button-wrap");
                var btnEmailCenter = new javafx.scene.control.Button();
                var emailWrap = new javafx.scene.layout.StackPane(btnEmailCenter);
                emailWrap.getStyleClass().add("notification-button-wrap");

                var miProfile = new javafx.scene.control.MenuItem("My Profile");
                var miSettings = new javafx.scene.control.MenuItem("Settings");
                var miReminders = new javafx.scene.control.MenuItem("Reminder Center");
                var menuUser = new javafx.scene.control.MenuButton("User", null, miProfile, miSettings, miReminders);

                setField(ctrl, "btnCustomer", btnCustomer);
                setField(ctrl, "btnSettings", btnSettings);
                setField(ctrl, "btnSales", btnSales);
                setField(ctrl, "btnSalesRegister", btnSalesRegister);
                setField(ctrl, "btnCreateSale", btnCreateSale);
                setField(ctrl, "salesSubmenu", salesSubmenu);
                setField(ctrl, "btnPurchase", btnPurchase);
                setField(ctrl, "btnPurchaseRegister", btnPurchaseRegister);
                setField(ctrl, "purchaseSubmenu", purchaseSubmenu);
                setField(ctrl, "shellNewSale", shellNewSale);
                setField(ctrl, "btnReminderTop", btnReminderTop);
                setField(ctrl, "btnEmailCenter", btnEmailCenter);
                setField(ctrl, "menuUser", menuUser);

                // Restricted SALES role: Customers/SalesView/Reminders allowed; Settings/SalesCreate/Purchase/Communication denied
                setStaticField(PermissionService.class, "cachedSubscribedFeatures",
                        org.example.shared.PermissionCatalog.expandFeatureTokens(PermissionService.defaultAllFeatures()));
                setStaticField(PermissionService.class, "featuresLoaded", true);
                setStaticField(PermissionService.class, "cachedRole", "SALES");
                setStaticField(PermissionService.class, "cachedAllowed",
                        java.util.Set.of("salesview", "quotationview", "customersview", "remindersview"));
                setStaticField(PermissionService.class, "cacheLoaded", true);

                AppUser salesUser = new AppUser();
                salesUser.setUsername("salesrep");
                salesUser.setRole("SALES");
                SessionService.signIn(salesUser);

                var applyMethod = org.example.controller.DashboardController.class.getDeclaredMethod("applyRolePermissions");
                applyMethod.setAccessible(true);
                applyMethod.invoke(ctrl);

                assertTrue(btnCustomer.isVisible() && btnCustomer.isManaged() && !btnCustomer.isDisable());
                assertFalse(btnSettings.isVisible() || btnSettings.isManaged() || !btnSettings.isDisable());
                assertTrue(salesGroup.isVisible() && salesGroup.isManaged());
                assertTrue(btnSalesRegister.isVisible() && btnSalesRegister.isManaged());
                assertFalse(btnCreateSale.isVisible() || btnCreateSale.isManaged());
                assertFalse(purchaseGroup.isVisible() || purchaseGroup.isManaged());
                assertFalse(shellNewSale.isVisible() || shellNewSale.isManaged());
                assertTrue(reminderWrap.isVisible() && reminderWrap.isManaged());
                assertFalse(emailWrap.isVisible() || emailWrap.isManaged());
                assertFalse(miSettings.isVisible());
                assertTrue(miReminders.isVisible());
                assertTrue(miProfile.isVisible());

                // SUPER_ADMIN sees everything cleanly restored
                AppUser superAdmin = new AppUser();
                superAdmin.setUsername("superadmin");
                superAdmin.setRole("SUPER_ADMIN");
                SessionService.signIn(superAdmin);
                applyMethod.invoke(ctrl);

                assertTrue(btnSettings.isVisible() && btnSettings.isManaged() && !btnSettings.isDisable());
                assertTrue(purchaseGroup.isVisible() && purchaseGroup.isManaged());
                assertTrue(btnCreateSale.isVisible() && btnCreateSale.isManaged());
                assertTrue(shellNewSale.isVisible() && shellNewSale.isManaged());
                assertTrue(emailWrap.isVisible() && emailWrap.isManaged());
                assertTrue(miSettings.isVisible());
            } catch (Throwable t) {
                errorRef.set(t);
            } finally {
                SessionService.clear();
                PermissionService.refresh();
                done.countDown();
            }
        });
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS));
        if (errorRef.get() != null) {
            throw new AssertionError("Navigation visibility verification failed", errorRef.get());
        }
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        var f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static void setStaticField(Class<?> type, String name, Object value) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        f.set(null, value);
    }
}
