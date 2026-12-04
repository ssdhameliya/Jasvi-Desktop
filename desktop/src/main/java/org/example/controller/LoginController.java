package org.example.controller;

import org.example.navigation.ScreenLifecycle;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import org.example.model.AppUser;
import org.example.api.ApiSession;
import org.example.service.NotificationPreferenceService;
import org.example.service.SessionService;
import org.example.service.UserService;
import org.example.service.BrandingService;
import org.example.service.PermissionService;
import org.example.service.BrandImagePresenter;
import org.example.theme.ThemeManager;
import org.example.util.AppDialogRenderer;
import org.example.util.AppDialogService;
import org.example.util.Auth3dMotionSupport;
import org.example.util.ButtonAction;
import org.example.util.SceneManager;
import org.example.util.SearchableComboBoxHelper;
import org.example.util.UiActionIcons;
import org.example.util.IconFactory;
import org.example.util.OwnedDialog;
import org.example.util.QrCodeImageFactory;
import org.example.util.UiTaskExecutor;
import org.example.util.PerformanceMonitor;
import org.example.util.PerformanceBudgets;
import org.example.util.WorkflowFocusManager;
import org.example.update.BuildInfo;
import org.example.config.ConfigManager;
import org.example.shared.SecretValueCodec;
import org.example.api.ApiSession;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.prefs.Preferences;

/**
 * Role-aware authentication for DSE ERP.
 *
 * <p>Password authentication is server-owned. If the account has MFA enabled,
 * the server returns an MFA challenge without issuing a bearer token; the token
 * is issued only after the server verifies the email OTP. "Remember Me" stores
 * the identity, selected role, and an AES-GCM encrypted password value tied to
 * the current DSE ERP user/installation key. The password is never persisted in plaintext.</p>
 */
public class LoginController implements ScreenLifecycle {
    private static final Preferences PREFS = Preferences.userNodeForPackage(LoginController.class);
    private static final String PREF_REMEMBER = "login.remember";
    private static final String PREF_IDENTITY = "login.identity";
    private static final String PREF_ROLE = "login.role";
    private static final String PREF_PASSWORD = "login.password.encrypted";
    private record ApprovedPrefill(String username, String message) {}
    private static final java.util.concurrent.atomic.AtomicReference<ApprovedPrefill> PENDING_APPROVED_PREFILL =
            new java.util.concurrent.atomic.AtomicReference<>();

    @FXML private TextField txtUsername, txtOtp, txtResetIdentity, txtResetCaptcha, txtResetOtp, txtResetTotp;
    @FXML private PasswordField txtPassword, txtNewPassword, txtConfirmPassword;
    @FXML private ComboBox<String> cmbRole;
    @FXML private CheckBox chkRemember;
    @FXML private ToggleButton btnTheme;
    @FXML private Label lblClock, lblMessage, lblUsernameError, lblPasswordError, lblRoleError, lblOtpError, lblVersion;
    @FXML private Label lblResetIdentityError, lblResetCaptchaQuestion, lblResetCaptchaError, lblResetOtpError, lblResetTotpError, lblNewPasswordError, lblConfirmPasswordError;
    @FXML private Label lblBrandMark, lblBrandName, lblBrandTagline, lblBrandDescription, lblBrandQuote, lblLoginSectionFallback;
    @FXML private Label lblFooterCompany, lblFooterPhone, lblFooterEmail, lblFooterWebsite;
    @FXML private ImageView imgBrandLogo, imgBrandMark, imgLoginLogo, imgLoginSectionMark;
    @FXML private VBox brandPanel;
    @FXML private StackPane rootPane, brandLogoBox, brandMarkBox, loginLogoBox, loginSectionIconBox;
    @FXML private ScrollPane authScrollPane;
    @FXML private Button btnLogin, btnRegister, btnTrackRegistration, btnLicenseActivation, btnEmailSettings, btnForgotPassword, btnResendOtp;
    @FXML private Button btnRefreshResetCaptcha, btnSendResetOtp, btnResetPassword, btnBackToLogin;
    @FXML private VBox loginPanel, resetPanel, otpPanel;
    @FXML private VBox incidentBanner;
    @FXML private Label lblIncidentIcon, lblIncidentTitle, lblIncidentSubtitle, lblIncidentTicketBadge, lblPollerStatus;
    @FXML private Button btnCopyTicket, btnCheckUnlockStatus;
    private String activeIncidentTicketId;
    private String activeLockStatusToken;
    private volatile org.example.api.auth.AuthApiClient.RegistrationReceipt trackedRegistrationReceipt;

    private final UserService users = new UserService();
    private String resetCaptchaId;
    /** Display label -> normalized Role Master Value identity for the current server. */
    private final Map<String, String> loginRoleCodes = new LinkedHashMap<>();
    private AppUser pendingUser;
    private String pendingMfaChallengeId;
    /** Retained while enrollment is incomplete so Get Help can reopen the QR/manual-key dialog. */
    private org.example.api.auth.AuthApiClient.LoginMfaEnrollmentResponse pendingEnrollmentSetup;
    private String resetChallengeId;
    private boolean resetTotpRequired;
    private boolean passwordFirstKeyLogged;
    private boolean passwordFirstTextLogged;
    private long passwordFocusNanos;
    private volatile boolean loginLockedByLicense;
    private volatile boolean adminBootstrapDialogOpen;
    private volatile boolean initialAdminBootstrapPrompted;
    private volatile org.example.api.licensing.LicenseApiClient.LicenseStatusDto currentLicenseStatus;
    private volatile org.example.api.setup.SetupApiClient.SetupStatusDto currentSetupStatus;
    private Boolean lastInstalledOtpActive;
    private ListCell<String> roleButtonCell;
    private boolean ownerStealthMode;
    private int logoTapCount;
    private long lastLogoTapNanos;
    private static final long LOGO_TAP_WINDOW_NANOS = 2_000_000_000L;

    record LoginLicenseGateDecision(boolean lockStandardControls, boolean openAdminBootstrapModal, boolean errorTone, String bannerMessage) {}

    @FXML public void initialize() {
        if (lblVersion != null) lblVersion.setText("Version " + BuildInfo.version());
        BrandImagePresenter.applicationBanner(imgBrandLogo, brandLogoBox);
        BrandImagePresenter.contain(imgBrandMark, brandMarkBox);
        BrandImagePresenter.applicationBanner(imgLoginLogo, loginLogoBox);
        BrandImagePresenter.contain(imgLoginSectionMark, loginSectionIconBox);
        applyBranding();

        cmbRole.getItems().clear();
        cmbRole.setDisable(true);
        SearchableComboBoxHelper.makeSearchable(cmbRole);
        cmbRole.getProperties().put("erp.focus.advance.on.enter", false);
        txtPassword.getProperties().put("erp.focus.advance.on.enter", false);
        txtOtp.getProperties().put("erp.focus.advance.on.enter", false);

        // Render the selected role explicitly in the closed ComboBox.
        // Some JavaFX skins do not repaint the button cell reliably after a
        // popup selection.  Binding the button-cell text directly to the
        // ComboBox value avoids that skin issue completely.
        ListCell<String> roleCell = new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(null);
            }
        };
        this.roleButtonCell = roleCell;
        roleCell.getStyleClass().add("auth-role-selected-cell");
        roleCell.setMinWidth(0);
        roleCell.setMaxWidth(Double.MAX_VALUE);
        // Reserve the ComboBox arrow/padding instead of letting the custom button cell
        // keep its computed width. This keeps long role values inside the visible field.
        roleCell.prefWidthProperty().bind(cmbRole.widthProperty().subtract(48));
        roleCell.setTextOverrun(OverrunStyle.ELLIPSIS);
        roleCell.setText("Select your role");
        cmbRole.setButtonCell(roleCell);

        // Keep the visible button-cell text synchronized with the selected
        // value rather than relying on the skin to copy the popup item text.
        cmbRole.valueProperty().addListener((obs, oldRole, newRole) -> {
            if (ownerStealthMode) {
                roleCell.setText("Platform Owner Mode (Hidden)");
                roleCell.setTooltip(new Tooltip("Owner Stealth Sign-In active (press Ctrl+Shift+S to cancel)"));
            } else {
                String visibleRole = newRole == null || newRole.isBlank() ? "Select your role" : newRole;
                roleCell.setText(visibleRole);
                roleCell.setTooltip(newRole == null || newRole.isBlank() ? null : new Tooltip(newRole));
            }
            roleCell.requestLayout();
        });

        // Fast keyboard commit: Enter on role submits credentials immediately if popup is closed
        cmbRole.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !cmbRole.isShowing()) {
                event.consume();
                login();
            }
        });

        restoreRememberedLogin();
        applyPendingApprovedPrefill();
        loadLoginRoles();
        refreshLicenseAndSetupGate(false);
        probeSavedRegistrationStatusAsync();

        txtOtp.setDisable(true);
        UiActionIcons.apply(btnLogin, ButtonAction.LOGIN);
        UiActionIcons.apply(btnRegister, ButtonAction.ADD);
        if (btnTrackRegistration != null) UiActionIcons.apply(btnTrackRegistration, "clock", "Track pending registration approval");
        UiActionIcons.apply(btnEmailSettings, ButtonAction.EMAIL);
        if (ConfigManager.isSharedClient() && btnEmailSettings != null) {
            btnEmailSettings.setVisible(false);
            btnEmailSettings.setManaged(false);
        }
        UiActionIcons.apply(btnForgotPassword, "reset", "Reset forgotten password");
        if (btnResendOtp != null) UiActionIcons.apply(btnResendOtp, ButtonAction.EMAIL);
        // Keep the recovery affordance explicit: generic page decoration must not
        // leave Forgot Password as text-only after a theme/skin refresh.
        btnForgotPassword.setGraphic(IconFactory.compactIcon("reset", 16));
        btnForgotPassword.getProperties().put("erp.icon.semantic", "reset");
        btnForgotPassword.getProperties().put("erp-icon-preserve", true);
        UiActionIcons.apply(btnSendResetOtp, ButtonAction.EMAIL);
        if (btnRefreshResetCaptcha != null) UiActionIcons.apply(btnRefreshResetCaptcha, "refresh", "Refresh security code");
        UiActionIcons.apply(btnResetPassword, "save", "Save new password");
        UiActionIcons.apply(btnBackToLogin, ButtonAction.CANCEL);
        if (btnCopyTicket != null) {
            UiActionIcons.apply(btnCopyTicket, "copy", "Copy support ticket ID");
        }
        if (btnCheckUnlockStatus != null) {
            UiActionIcons.apply(btnCheckUnlockStatus, ButtonAction.REFRESH);
            btnCheckUnlockStatus.getProperties().put("erp.refresh.managed", Boolean.TRUE);
        }
        // Keyboard-first login: Enter from the password field submits credentials,
        // and Enter from the OTP field verifies an active MFA challenge.
        btnLogin.setDefaultButton(true);
        txtPassword.setOnAction(event -> login());
        txtOtp.setOnAction(event -> login());

        if (rootPane != null) {
            rootPane.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                if (event.isControlDown() && event.isShiftDown() && event.getCode() == KeyCode.S) {
                    event.consume();
                    toggleOwnerStealthMode(!ownerStealthMode);
                } else if (event.getCode() == KeyCode.ESCAPE && ownerStealthMode) {
                    event.consume();
                    toggleOwnerStealthMode(false);
                }
            });
        }
        if (loginSectionIconBox != null) {
            loginSectionIconBox.setOnMouseClicked(event -> handleOwnerEmblemTap());
        }

        refreshThemeButton();
        updateLoginMode();
        showLoginPanel();

        installLiveClear(txtUsername, lblUsernameError);
        installLiveClear(txtPassword, lblPasswordError);
        installLiveClear(txtOtp, lblOtpError);
        installLiveClear(txtResetIdentity, lblResetIdentityError);
        installLiveClear(txtResetCaptcha, lblResetCaptchaError);
        installLiveClear(txtResetOtp, lblResetOtpError);
        installLiveClear(txtResetTotp, lblResetTotpError);
        installLiveClear(txtNewPassword, lblNewPasswordError);
        installLiveClear(txtConfirmPassword, lblConfirmPasswordError);

        txtUsername.textProperty().addListener((obs, oldValue, newValue) -> resetPendingLogin());
        txtPassword.focusedProperty().addListener((obs, oldValue, focused) -> {
            if (focused) {
                passwordFocusNanos = System.nanoTime();
                passwordFirstKeyLogged = false;
                passwordFirstTextLogged = false;
                PerformanceMonitor.event("login-password-focus", "ready");
            }
        });
        txtPassword.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (!passwordFirstKeyLogged && !event.getCode().isModifierKey()) {
                passwordFirstKeyLogged = true;
                long ms = passwordFocusNanos == 0 ? -1 : (System.nanoTime() - passwordFocusNanos) / 1_000_000L;
                PerformanceMonitor.event("login-password-first-key", "focus-to-key=" + ms + " ms | key=" + event.getCode());
            }
        });
        txtPassword.textProperty().addListener((obs, oldValue, newValue) -> {
            if (!passwordFirstTextLogged && newValue != null && !newValue.isEmpty()) {
                passwordFirstTextLogged = true;
                long ms = passwordFocusNanos == 0 ? -1 : (System.nanoTime() - passwordFocusNanos) / 1_000_000L;
                PerformanceMonitor.event("login-password-first-text", "focus-to-text=" + ms + " ms");
            }
            resetPendingLogin();
        });
        txtResetIdentity.textProperty().addListener((obs, oldValue, newValue) -> {
            resetChallengeId = null;
            setResetFieldsEnabled(false, false);
        });
        cmbRole.valueProperty().addListener((obs, oldValue, newValue) -> {
            clearFieldError(cmbRole, lblRoleError);
            resetPendingLogin();
            updateLoginMode();
        });
        chkRemember.selectedProperty().addListener((obs, oldValue, selected) -> {
            if (!selected) clearRememberedLogin();
        });
        javafx.application.Platform.runLater(() -> {
            // Prime the PasswordField CSS/skin once after the login scene is attached.
            // This avoids paying the first-control initialization cost on the user's
            // first password keystroke, especially on macOS Retina.
            long started = System.nanoTime();
            txtPassword.applyCss();
            txtPassword.getSkin();
            long ms = (System.nanoTime() - started) / 1_000_000L;
            if (ms >= 5) PerformanceMonitor.event("login-password-warmup", ms + " ms");
        });
    }

    private void applyBranding() {
        if (lblBrandName != null) lblBrandName.setText(BrandingService.applicationName());
        if (lblBrandTagline != null) lblBrandTagline.setText(BrandingService.tagline());
        if (lblBrandDescription != null) lblBrandDescription.setText(BrandingService.loginDescription());
        if (lblBrandQuote != null) lblBrandQuote.setText(BrandingService.loginDescription());
        Image logo = BrandingService.applicationBrandImage();
        Image mark = BrandingService.effectiveMarkImage();
        if (lblFooterCompany != null) lblFooterCompany.setText(BrandingService.companyName());
        if (lblFooterPhone != null) lblFooterPhone.setText("Phone: " + configured("company.phone"));
        if (lblFooterEmail != null) lblFooterEmail.setText("Email: " + configured("company.email"));
        if (lblFooterWebsite != null) lblFooterWebsite.setText("Website: " + configured("company.website"));
        if (logo != null && !logo.isError()) {
            showLogo(imgBrandLogo, logo);
            showLogo(imgLoginLogo, logo);
        }
        showApplicationMark(mark);
        BrandImagePresenter.applyPanelBackground(rootPane, false);
    }

    private void showApplicationMark(Image mark) {
        boolean available = mark != null && !mark.isError();
        if (imgBrandMark != null) {
            imgBrandMark.setImage(available ? mark : null);
            imgBrandMark.setManaged(available);
            imgBrandMark.setVisible(available);
        }
        if (brandMarkBox != null) {
            brandMarkBox.setManaged(available);
            brandMarkBox.setVisible(available);
        }
        if (lblBrandMark != null) {
            lblBrandMark.setManaged(false);
            lblBrandMark.setVisible(false);
        }
        if (imgLoginSectionMark != null) {
            imgLoginSectionMark.setImage(available ? mark : null);
            imgLoginSectionMark.setManaged(available);
            imgLoginSectionMark.setVisible(available);
        }
        if (lblLoginSectionFallback != null) {
            if (lblLoginSectionFallback.getGraphic() == null) {
                lblLoginSectionFallback.setGraphic(org.example.util.IconFactory.compactIcon("security", 24));
                lblLoginSectionFallback.setText("");
            }
            lblLoginSectionFallback.setManaged(!available);
            lblLoginSectionFallback.setVisible(!available);
        }
    }



    private static void showLogo(ImageView view, Image logo) {
        if (view == null) return;
        view.setImage(logo);
        view.setManaged(true);
        view.setVisible(true);
    }

    private static String configured(String key) {
        String result = ConfigManager.get(key, "").trim();
        return result.isBlank() ? "—" : result;
    }

    @FXML private void toggleTheme() {
        ThemeManager.toggle(btnTheme.getScene());
        if (rootPane != null) {
            rootPane.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                if (event.isControlDown() && event.isShiftDown() && event.getCode() == KeyCode.S) {
                    event.consume();
                    toggleOwnerStealthMode(!ownerStealthMode);
                } else if (event.getCode() == KeyCode.ESCAPE && ownerStealthMode) {
                    event.consume();
                    toggleOwnerStealthMode(false);
                }
            });
        }
        if (loginSectionIconBox != null) {
            loginSectionIconBox.setOnMouseClicked(event -> handleOwnerEmblemTap());
        }

        refreshThemeButton();
    }

    private void refreshThemeButton() {
        boolean dark = ThemeManager.getCurrentTheme() == ThemeManager.Theme.DARK;
        btnTheme.setText(dark ? "Light Mode" : "Dark Mode");
        UiActionIcons.apply(btnTheme, dark ? "sun" : "moon",
                dark ? "Switch to light mode" : "Switch to dark mode");
    }

    @FXML private void login() {
        clearErrors();

        if (pendingEnrollmentSetup != null && (txtOtp.getText() == null || txtOtp.getText().trim().isEmpty())) {
            showAuthenticatorEnrollment(pendingEnrollmentSetup);
            return;
        }

        if (pendingMfaChallengeId != null) {
            verifyLoginOtp();
            return;
        }

        if (!validateCredentials()) return;

        String identity = txtUsername.getText().trim();
        String password = txtPassword.getText();
        String selectedRole = selectedDatabaseRole();

        setLoginBusy(true, "SIGNING IN...");
        PerformanceMonitor.start("login-click");
        UiTaskExecutor.submitAction("login-authentication", () -> users.authenticate(identity, password), attempt -> {
            setLoginBusy(false, null);
            if (attempt == null || attempt.user() == null) {
                PerformanceMonitor.finish("login-click");
                message("Invalid email, username, phone or password.", true);
                return;
            }

            AppUser user = attempt.user();
            String actualRole = normalizeRole(user.getRole());
            if (!actualRole.equals(selectedRole)) {
                resetPendingLogin();
                showFieldError(cmbRole, lblRoleError,
                        "Selected role does not match this user account.");
                message("Please select the role assigned to this account.", true);
                PerformanceMonitor.finish("login-click");
                return;
            }

            if (!attempt.mfaRequired()) {
                completeLogin(user);
                return;
            }

            pendingUser = user;
            pendingMfaChallengeId = attempt.challengeId();
            pendingEnrollmentSetup = attempt.enrollmentRequired() ? attempt.enrollment() : null;
            if (attempt.enrollmentRequired() && pendingEnrollmentSetup != null) {
                showAuthenticatorEnrollment(pendingEnrollmentSetup);
                PerformanceMonitor.finish("login-click");
                return;
            }
            txtOtp.clear();
            txtOtp.setDisable(false);
            if (otpPanel != null) {
                if (!otpPanel.isVisible()) {
                    Auth3dMotionSupport.transitionPanels(null, otpPanel);
                } else {
                    otpPanel.setManaged(true);
                    otpPanel.setVisible(true);
                }
            }
            txtOtp.requestFocus();
            btnLogin.setText("VERIFY MFA");
            String destination = attempt.maskedDestination() == null || attempt.maskedDestination().isBlank()
                    ? "your registered email" : attempt.maskedDestination();
            message("Enter the current 6-digit code from " + destination + ".", false);
            PerformanceMonitor.finish("login-click");
        }, exception -> {
            setLoginBusy(false, null);
            PerformanceMonitor.finish("login-click");
            resetPendingLogin();
            if (exception instanceof org.example.api.auth.AuthApiClient.PendingRegistrationException pre && pre.getReceipt() != null) {
                RegistrationController.savePendingRegistrationReceipt(pre.getReceipt());
                RegistrationController.setInitialReviewReceipt(pre.getReceipt());
                SceneManager.showRegistration();
                return;
            }
            String detail = exception.getMessage() == null || exception.getMessage().isBlank()
                    ? "Login failed." : exception.getMessage();
            String ticketId = null;
            String lockStatusToken = null;
            if (exception instanceof org.example.api.auth.AuthApiClient.AccountLockoutException ale) {
                ticketId = ale.getTicketId();
                lockStatusToken = ale.getLockStatusToken();
            }
            if (detail.toLowerCase(java.util.Locale.ROOT).contains("password")
                    || detail.toLowerCase(java.util.Locale.ROOT).contains("locked")
                    || detail.toLowerCase(java.util.Locale.ROOT).contains("attempt")) {
                showFieldError(txtPassword, lblPasswordError, detail);
            }
            boolean isLockedOut = (ticketId != null && !ticketId.isBlank())
                    || (lockStatusToken != null && !lockStatusToken.isBlank())
                    || ((detail.toLowerCase(java.util.Locale.ROOT).contains("account has been locked")
                    || detail.toLowerCase(java.util.Locale.ROOT).contains("account is locked after")
                    || detail.toLowerCase(java.util.Locale.ROOT).contains("failed attempt 3 of 3")
                    || detail.toLowerCase(java.util.Locale.ROOT).contains("too many sign-in attempts"))
                    && !detail.toLowerCase(java.util.Locale.ROOT).contains("remains before"));
            if (isLockedOut) {
                this.activeLockStatusToken = lockStatusToken;
                showIncidentBanner(ticketId, detail);
                startLiveUnlockTracker(txtUsername.getText() == null ? "" : txtUsername.getText().trim(), ticketId);
            }
            message(detail, true);
        });
    }

    private boolean validateCredentials() {
        boolean valid = true;

        if (txtUsername.getText() == null || txtUsername.getText().trim().isEmpty()) {
            showFieldError(txtUsername, lblUsernameError, "Email or username is required.");
            valid = false;
        }
        if (txtPassword.getText() == null || txtPassword.getText().isBlank()) {
            showFieldError(txtPassword, lblPasswordError, "Password is required.");
            valid = false;
        }
        if (!ownerStealthMode && (cmbRole.getValue() == null || cmbRole.getValue().isBlank())) {
            showFieldError(cmbRole, lblRoleError, "Role is required.");
            valid = false;
        }

        if (!valid) message("Please correct the highlighted fields.", true);
        return valid;
    }

    private void showAuthenticatorEnrollment(org.example.api.auth.AuthApiClient.LoginMfaEnrollmentResponse setup) {
        OwnedDialog<Boolean> dlg = new OwnedDialog<>(txtPassword);
        dlg.setTitle("Set Up Authenticator");
        AppDialogRenderer.configureCompact(dlg, "security");
        ButtonType cancel = ButtonType.CANCEL;
        ButtonType verify = new ButtonType("Verify & Continue", ButtonBar.ButtonData.OK_DONE);
        dlg.getDialogPane().getButtonTypes().addAll(cancel, verify);
        dlg.getDialogPane().getStyleClass().addAll("premium-entity-dialog", "approved-ui");

        VBox content = new VBox(10);
        content.getStyleClass().addAll("authenticator-setup-card", "form-section-card");
        Label title = new Label("Secure this account with an authenticator");
        title.getStyleClass().add("section-title");
        Label help = new Label(setup.message() == null || setup.message().isBlank()
                ? "Scan the QR code with Google or Microsoft Authenticator, then enter the current 6-digit code."
                : setup.message());
        help.setWrapText(true);
        help.getStyleClass().add("auth-description");
        ImageView qr = new ImageView();
        qr.setFitWidth(240);
        qr.setFitHeight(240);
        qr.setPreserveRatio(true);
        qr.getStyleClass().add("authenticator-qr-image");
        try {
            qr.setImage(QrCodeImageFactory.create(setup.provisioningUri(), 240));
        } catch (Exception failure) {
            help.setText(help.getText() + " QR rendering is unavailable; use the manual setup key below.");
        }

        TextField secret = new TextField(setup.manualSecret());
        secret.setEditable(false);
        secret.setFocusTraversable(false);
        secret.getStyleClass().addAll("auth-input", "authenticator-secret", "readonly-field");
        Button copy = new Button("Copy Setup Key");
        copy.getStyleClass().addAll("approved-button", "approved-secondary-button");
        UiActionIcons.apply(copy, "copy", "Copy setup key");
        copy.setOnAction(e -> {
            ClipboardContent cc = new ClipboardContent();
            cc.putString(setup.manualSecret());
            Clipboard.getSystemClipboard().setContent(cc);
        });
        HBox secretRow = new HBox(8, secret, copy);
        HBox.setHgrow(secret, Priority.ALWAYS);

        TextField code = new TextField();
        code.setPromptText("Current 6-digit authenticator code");
        code.getStyleClass().add("auth-input");
        code.setMaxWidth(Double.MAX_VALUE);
        Label error = new Label();
        error.setManaged(false);
        error.setVisible(false);
        error.getStyleClass().add("field-error");
        content.getChildren().addAll(title, help, qr, new Label("Manual setup key"), secretRow,
                new Label("Authenticator code"), code, error);
        dlg.getDialogPane().setContent(content);

        Button verifyButton = (Button) dlg.getDialogPane().lookupButton(verify);
        UiActionIcons.apply(verifyButton, "security", "Verify authenticator and continue sign-in");
        verifyButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            String otp = code.getText() == null ? "" : code.getText().trim();
            if (!otp.matches("\\d{6}")) {
                error.setText("Enter the current 6-digit authenticator code.");
                error.setManaged(true);
                error.setVisible(true);
                code.requestFocus();
                return;
            }
            String challengeId = pendingMfaChallengeId;
            verifyButton.setDisable(true);
            UiTaskExecutor.submitAction("login-mfa-enrollment-verification",
                    () -> users.completeLoginMfa(challengeId, otp), authenticated -> {
                        pendingMfaChallengeId = null;
                        pendingUser = null;
                        pendingEnrollmentSetup = null;
                        dlg.setResult(Boolean.TRUE);
                        dlg.close();
                        javafx.application.Platform.runLater(() -> completeLogin(authenticated));
                    }, failure -> {
                        verifyButton.setDisable(false);
                        error.setText(failure.getMessage() == null ? "Authenticator verification failed." : failure.getMessage());
                        error.setManaged(true);
                        error.setVisible(true);
                        code.requestFocus();
                    });
        });
        dlg.setOnHidden(event -> {
            if (!Boolean.TRUE.equals(dlg.getResult())) {
                // Keep the server challenge + setup details alive. A reset/enrollment user may close
                // the QR once accidentally; Get Help must be able to reopen it without another reset.
                updateLoginMode();
                message("Authenticator enrollment pending. Scan QR code and enter 6-digit code. Click Get Help to reopen the QR code and setup key.", true);
            }
        });
        javafx.application.Platform.runLater(code::requestFocus);
        dlg.showAndWait();
    }

    private void verifyLoginOtp() {
        if (pendingMfaChallengeId == null) {
            resetPendingLogin();
            return;
        }
        if (txtOtp.getText() == null || txtOtp.getText().trim().isEmpty()) {
            showFieldError(txtOtp, lblOtpError, "Verification code is required.");
            message("Please enter the verification code.", true);
            return;
        }

        String challengeId = pendingMfaChallengeId;
        String code = txtOtp.getText().trim();
        setLoginBusy(true, "VERIFYING...");
        PerformanceMonitor.start("login-mfa");
        UiTaskExecutor.submitAction("login-mfa-verification", () -> users.completeLoginMfa(challengeId, code), authenticated -> {
            setLoginBusy(false, null);
            pendingUser = null;
            pendingMfaChallengeId = null;
            pendingEnrollmentSetup = null;
            txtOtp.clear();
            txtOtp.setDisable(true);
            PerformanceMonitor.finish("login-mfa");
            completeLogin(authenticated);
        }, exception -> {
            setLoginBusy(false, null);
            PerformanceMonitor.finish("login-mfa");
            String detail = exception.getMessage() == null || exception.getMessage().isBlank()
                    ? "MFA verification failed." : exception.getMessage();
            String ticketId = exception instanceof org.example.api.auth.AuthApiClient.AccountLockoutException ale
                    ? ale.getTicketId() : null;
            showFieldError(txtOtp, lblOtpError, detail);
            message(detail, true);
            boolean lockedOut = (ticketId != null && !ticketId.isBlank())
                    || detail.toLowerCase(java.util.Locale.ROOT).contains("has been locked")
                    || detail.toLowerCase(java.util.Locale.ROOT).contains("locked");
            if (lockedOut) {
                resetPendingLogin();
                showIncidentBanner(ticketId, detail);
                startLiveUnlockTracker(txtUsername.getText() == null ? "" : txtUsername.getText().trim(), ticketId);
            }
        });
    }

    @FXML private void resendLoginOtp() {
        if (pendingEnrollmentSetup != null && pendingMfaChallengeId != null) {
            showAuthenticatorEnrollment(pendingEnrollmentSetup);
            return;
        }
        if (pendingMfaChallengeId == null) {
            AppDialogService.info(txtPassword, "Authenticator help", "Get Help",
                    "Sign in with your username/email and password first. If an administrator reset your authenticator, "
                            + "the next step will show a new QR code and manual setup key. If you also cannot use your password, choose Forgot Password.");
            return;
        }
        showAuthenticatorHelp();
    }

    private void showAuthenticatorHelp() {
        OwnedDialog<Boolean> dlg = new OwnedDialog<>(txtOtp);
        dlg.setTitle("Authenticator Help");
        AppDialogRenderer.configureCompact(dlg, "info");
        ButtonType useAuthenticator = new ButtonType("Use Authenticator Code", ButtonBar.ButtonData.CANCEL_CLOSE);
        ButtonType lostPhone = new ButtonType("Lost / Changed Phone", ButtonBar.ButtonData.OK_DONE);
        dlg.getDialogPane().getButtonTypes().addAll(useAuthenticator, lostPhone);
        dlg.getDialogPane().getStyleClass().addAll("premium-entity-dialog", "approved-ui");

        VBox content = new VBox(10);
        content.getStyleClass().addAll("authenticator-setup-card", "form-section-card");
        Label title = new Label("Having trouble with Authenticator?");
        title.getStyleClass().add("section-title");
        Label explanation = new Label(
                "If you still have the enrolled phone, use its current 6-digit code. "
                        + "If the phone was lost, replaced, or the authenticator entry was deleted, "
                        + "verify your registered email to invalidate the old authenticator and create a new QR code.");
        explanation.setWrapText(true);
        explanation.getStyleClass().add("auth-description");
        Label safety = new Label(
                "The old authenticator is not reset until the registered-email verification succeeds. "
                        + "If no recovery email is available, an administrator must reset the authenticator from User Access.");
        safety.setWrapText(true);
        safety.getStyleClass().add("field-help");
        content.getChildren().addAll(title, explanation, safety);
        dlg.getDialogPane().setContent(content);
        dlg.setResultConverter(button -> button == lostPhone ? Boolean.TRUE : Boolean.FALSE);
        dlg.showAndWait().filter(Boolean.TRUE::equals).ifPresent(ignored -> requestAuthenticatorRecovery());
    }

    private void requestAuthenticatorRecovery() {
        String loginChallengeId = pendingMfaChallengeId;
        if (loginChallengeId == null || loginChallengeId.isBlank()) {
            resetPendingLogin();
            message("Sign in with your username/email and password again before resetting Authenticator.", true);
            return;
        }
        if (btnResendOtp != null) btnResendOtp.setDisable(true);
        UiTaskExecutor.submitAction("login-mfa-recovery-request",
                () -> users.requestLoginMfaRecovery(loginChallengeId), challenge -> {
                    if (btnResendOtp != null) btnResendOtp.setDisable(false);
                    showAuthenticatorRecoveryEmail(loginChallengeId, challenge);
                }, failure -> {
                    if (btnResendOtp != null) btnResendOtp.setDisable(false);
                    message("Authenticator recovery could not be started: "
                            + (failure.getMessage() == null ? "Unknown error" : failure.getMessage()), true);
                });
    }

    private void showAuthenticatorRecoveryEmail(String loginChallengeId,
                                                org.example.api.auth.AuthApiClient.LoginMfaChallengeResponse challenge) {
        OwnedDialog<Boolean> dlg = new OwnedDialog<>(txtOtp);
        dlg.setTitle("Reset Authenticator");
        AppDialogRenderer.configureCompact(dlg, "security");
        ButtonType cancel = ButtonType.CANCEL;
        ButtonType verify = new ButtonType("Verify Email & Reset", ButtonBar.ButtonData.OK_DONE);
        dlg.getDialogPane().getButtonTypes().addAll(cancel, verify);
        dlg.getDialogPane().getStyleClass().addAll("premium-entity-dialog", "approved-ui");

        VBox content = new VBox(10);
        content.getStyleClass().addAll("authenticator-setup-card", "form-section-card");
        Label title = new Label("Verify your registered email");
        title.getStyleClass().add("section-title");
        String destination = challenge.maskedDestination() == null || challenge.maskedDestination().isBlank()
                ? "registered email" : challenge.maskedDestination();
        Label help = new Label((challenge.message() == null ? "A verification code was sent" : challenge.message())
                + " (" + destination + "). Enter that code below. You will then receive a new QR code and setup key.");
        help.setWrapText(true);
        help.getStyleClass().add("auth-description");
        TextField code = new TextField();
        code.setPromptText("6-digit email verification code");
        code.getStyleClass().add("auth-input");
        Label error = new Label();
        error.setManaged(false);
        error.setVisible(false);
        error.getStyleClass().add("field-error");
        content.getChildren().addAll(title, help, new Label("Email verification code"), code, error);
        dlg.getDialogPane().setContent(content);

        Button verifyButton = (Button) dlg.getDialogPane().lookupButton(verify);
        UiActionIcons.apply(verifyButton, "security", "Verify registered email and reset authenticator");
        verifyButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            String otp = code.getText() == null ? "" : code.getText().trim();
            if (!otp.matches("\\d{6}")) {
                error.setText("Enter the 6-digit verification code sent to your registered email.");
                error.setManaged(true);
                error.setVisible(true);
                code.requestFocus();
                return;
            }
            verifyButton.setDisable(true);
            UiTaskExecutor.submitAction("login-mfa-recovery-complete",
                    () -> users.completeLoginMfaRecovery(loginChallengeId, challenge.challengeId(), otp),
                    setup -> {
                        pendingMfaChallengeId = setup.challengeId();
                        pendingEnrollmentSetup = setup;
                        txtOtp.clear();
                        updateLoginMode();
                        dlg.setResult(Boolean.TRUE);
                        dlg.close();
                        message("Registered email verified. Old authenticator invalidated. Scan the new QR code below to complete sign-in.", false);
                        javafx.application.Platform.runLater(() -> showAuthenticatorEnrollment(setup));
                    }, failure -> {
                        verifyButton.setDisable(false);
                        error.setText(failure.getMessage() == null ? "Email verification failed." : failure.getMessage());
                        error.setManaged(true);
                        error.setVisible(true);
                        code.requestFocus();
                    });
        });
        javafx.application.Platform.runLater(code::requestFocus);
        dlg.showAndWait();
    }

    private void completeLogin(AppUser user) {
        RegistrationController.clearPendingRegistrationReceipt();
        stopLiveUnlockTracker();
        saveRememberedLogin();
        SessionService.signIn(user);
        if (user.isForcePasswordChange()) {
            setLoginBusy(false, null);
            promptForcedPasswordChange(user);
            if (!user.isForcePasswordChange()) {
                javafx.application.Platform.runLater(() -> {
                    message("Permanent password updated successfully. Signing into Jasvi ERP...", false);
                    login();
                });
            } else {
                SessionService.clear();
                ApiSession.clear();
                setLoginBusy(false, null);
            }
            return;
        }
        startPostLoginSyncAndOpenDashboard(user);
        toggleOwnerStealthMode(false);
    }

    private void startPostLoginSyncAndOpenDashboard(AppUser user) {
        setLoginBusy(true, "OPENING ERP...");
        UiTaskExecutor.submitAction("login-complete", () -> {
            try {
                PermissionService.refreshStrict();
            } catch (org.example.api.ApiSession.AuthenticationRequiredException authEx) {
                throw authEx;
            } catch (Exception ex) {
                System.err.println("[Login] Permission refresh warning: " + ex.getMessage());
            }
            Thread.ofVirtual().name("post-login-background-sync").start(() -> {
                try {
                    NotificationPreferenceService.refreshStrict();
                } catch (Exception ex) {
                    System.err.println("[Login] Notification preference refresh warning: " + ex.getMessage());
                }
                try {
                    org.example.api.support.SupportApiClient support = new org.example.api.support.SupportApiClient();
                    String zone = support.setting("company.timeZone", "");
                    String dateFormat = support.setting("company.dateFormat", "");
                    String timeFormat = support.setting("company.timeFormat", "");
                    ConfigManager.applyServerBusinessPolicy(zone, dateFormat, timeFormat);
                } catch (Exception ex) {
                    System.err.println("[Login] Business policy sync warning: " + ex.getMessage());
                }
                try {
                    org.example.config.SharedAssetBridge.syncAllAsync();
                } catch (Exception ex) {
                    System.err.println("[Login] Asset sync warning: " + ex.getMessage());
                }
                try {
                    org.example.service.LocalClientStorageCleaner.runDailyMaintenanceIfDue();
                } catch (Exception ex) {
                    System.err.println("[Login] Local client storage cleanup warning: " + ex.getMessage());
                }
            });
            return user;
        }, authenticated -> {
            openDashboardSafely();
        }, failure -> {
            if (failure instanceof org.example.api.ApiSession.AuthenticationRequiredException) {
                SessionService.clear();
                setLoginBusy(false, null);
                message("Login session could not be verified by the ERP server. Please try signing in again.", true);
            } else {
                setLoginBusy(false, null);
                PerformanceMonitor.finish("login-click");
                message("Login failed: " + failure.getMessage(), true);
            }
        });
    }

    private void setLoginBusy(boolean busy, String text) {
        btnLogin.setDisable(busy);
        if (btnResendOtp != null && busy) btnResendOtp.setDisable(true);
        if (busy && text != null) btnLogin.setText(text);
        else {
            if (btnResendOtp != null) btnResendOtp.setDisable(false);
            updateLoginMode();
        }
    }

    private void resetPendingLogin() {
        pendingUser = null;
        pendingMfaChallengeId = null;
        pendingEnrollmentSetup = null;
        txtOtp.clear();
        txtOtp.setDisable(true);
        updateLoginMode();
    }

    private void updateLoginMode() {
        String role = selectedDatabaseRole();
        boolean roleRequiresOtp = !role.isBlank() && !"ADMIN".equals(role) && !"SUPER_ADMIN".equals(role);
        boolean mfaPending = pendingMfaChallengeId != null;
        boolean enrollmentPending = pendingEnrollmentSetup != null;
        if (otpPanel != null) {
            boolean show = roleRequiresOtp || mfaPending || enrollmentPending;
            otpPanel.setManaged(show);
            otpPanel.setVisible(show);
        }
        txtOtp.setDisable(!mfaPending);
        if (enrollmentPending) {
            txtOtp.setPromptText("Scan QR code, then enter 6-digit code");
        } else if (!mfaPending && roleRequiresOtp) {
            txtOtp.setPromptText("Authenticator code is required after password verification");
        } else {
            txtOtp.setPromptText("Enter current 6-digit authenticator code");
        }
        if (btnResendOtp != null) {
            boolean helpAvailable = !loginLockedByLicense && (!role.isBlank() || mfaPending || enrollmentPending);
            btnResendOtp.setDisable(!helpAvailable);
            if (enrollmentPending) {
                btnResendOtp.setText("View QR Code");
            } else {
                btnResendOtp.setText("Get Help");
            }
        }
        if (loginLockedByLicense && btnLogin != null) {
            btnLogin.setDisable(true);
        }
        if (enrollmentPending) {
            btnLogin.setText("SCAN QR & VERIFY");
        } else if (mfaPending) {
            btnLogin.setText("VERIFY AUTHENTICATOR");
        } else {
            btnLogin.setText("LOGIN");
        }
        syncLoginFocusOrderIfChanged();
    }

    private void syncLoginFocusOrderIfChanged() {
        boolean otpActive = otpPanel != null && otpPanel.isVisible() && !txtOtp.isDisabled();
        if (lastInstalledOtpActive != null && lastInstalledOtpActive.booleanValue() == otpActive) {
            return;
        }
        installLoginFocusOrder();
    }

    @FXML private void forgotPassword() {
        resetPendingLogin();
        resetChallengeId = null;
        setResetFieldsEnabled(false, false);
        showResetPanel();
        refreshResetCaptcha();
        message("Enter your email or username to receive a reset code.", false);
    }

    private void setResetFieldsEnabled(boolean challengeReady, boolean totpRequired) {
        this.resetTotpRequired = challengeReady && totpRequired;
        if (!challengeReady) {
            if (txtResetOtp != null) txtResetOtp.clear();
            if (txtResetTotp != null) txtResetTotp.clear();
            if (txtNewPassword != null) txtNewPassword.clear();
            if (txtConfirmPassword != null) txtConfirmPassword.clear();
        } else if (!totpRequired && txtResetTotp != null) {
            txtResetTotp.clear();
        }
        if (txtResetOtp != null) txtResetOtp.setDisable(!challengeReady);
        if (txtResetTotp != null) {
            txtResetTotp.setDisable(!(challengeReady && totpRequired));
            txtResetTotp.setPromptText(!challengeReady
                    ? "Enabled automatically if MFA is active for your account"
                    : (totpRequired
                        ? "Enter 6-digit authenticator code *"
                        : "Not required — reset via Email OTP"));
        }
        if (txtNewPassword != null) txtNewPassword.setDisable(!challengeReady);
        if (txtConfirmPassword != null) txtConfirmPassword.setDisable(!challengeReady);
        if (btnResetPassword != null) btnResetPassword.setDisable(!challengeReady);
    }

    @FXML private void refreshResetCaptcha() {
        clearFieldError(txtResetCaptcha, lblResetCaptchaError);
        UiTaskExecutor.submitAction("login-password-reset-captcha",
                users::registrationCaptcha,
                captcha -> {
                    resetCaptchaId = captcha.challengeId();
                    Auth3dMotionSupport.applyCaptchaGraphic(lblResetCaptchaQuestion, captcha.imageBase64(), captcha.question());
                    if (txtResetCaptcha != null) txtResetCaptcha.clear();
                },
                failure -> message("Unable to load security verification code: " + (failure.getMessage() == null ? "Unknown error" : failure.getMessage()), true)
        );
    }

    @FXML private void sendResetOtp() {
        clearResetErrors();
        String identity = txtResetIdentity.getText() == null ? "" : txtResetIdentity.getText().trim();
        if (identity.isBlank()) {
            showFieldError(txtResetIdentity, lblResetIdentityError, "Email, username or mobile is required.");
            return;
        }

        String captchaAnswer = txtResetCaptcha == null || txtResetCaptcha.getText() == null ? "" : txtResetCaptcha.getText().trim();
        if (captchaAnswer.isBlank()) {
            showFieldError(txtResetCaptcha, lblResetCaptchaError, "Security verification code is required.");
            return;
        }

        if (btnSendResetOtp != null) btnSendResetOtp.setDisable(true);
        message("Sending reset code...", false);
        UiTaskExecutor.submitAction("login-password-reset-request",
                () -> users.requestPasswordReset(identity, resetCaptchaId, captchaAnswer),
                challenge -> {
                    if (btnSendResetOtp != null) btnSendResetOtp.setDisable(false);
                    resetChallengeId = challenge.challengeId();
                    boolean totpRequired = challenge.totpRequired();
                    setResetFieldsEnabled(true, totpRequired);
                    String msg = challenge.message() == null ? "Reset code sent." : challenge.message().trim();
                    if (!msg.endsWith(".")) msg += ".";
                    msg += totpRequired
                            ? " Authenticator MFA is active — enter both the email OTP and your 6-digit authenticator code."
                            : " Authenticator code is not required for this account/policy — complete reset using your email OTP.";
                    message(msg, false);
                    txtResetOtp.requestFocus();
                }, failure -> {
                    if (btnSendResetOtp != null) btnSendResetOtp.setDisable(false);
                    resetChallengeId = null;
                    setResetFieldsEnabled(false, false);
                    refreshResetCaptcha();
                    String errorMsg = failure.getMessage() == null ? "Unable to send reset code. Please try again." : failure.getMessage().trim();
                    message(errorMsg, true);
                });
    }

    @FXML private void resetPassword() {
        clearResetErrors();

        if (resetChallengeId == null) {
            message("Send a password reset code first.", true);
            txtResetIdentity.requestFocus();
            return;
        }

        boolean valid = true;
        String otp = txtResetOtp.getText() == null ? "" : txtResetOtp.getText().trim();
        String totp = resetTotpRequired && txtResetTotp.getText() != null ? txtResetTotp.getText().trim() : "";
        String password = txtNewPassword.getText() == null ? "" : txtNewPassword.getText();
        String confirm = txtConfirmPassword.getText() == null ? "" : txtConfirmPassword.getText();

        if (otp.isBlank()) {
            showFieldError(txtResetOtp, lblResetOtpError, "Reset code is required.");
            valid = false;
        }
        if (resetTotpRequired && totp.isBlank()) {
            showFieldError(txtResetTotp, lblResetTotpError, "Authenticator code is required.");
            valid = false;
        }
        if (password.length() < 8 || !password.matches(".*[A-Za-z].*") || !password.matches(".*[0-9].*")) {
            showFieldError(txtNewPassword, lblNewPasswordError,
                    "Use 8+ characters with a letter and number.");
            valid = false;
        }
        if (!password.equals(confirm)) {
            showFieldError(txtConfirmPassword, lblConfirmPasswordError,
                    "Passwords do not match.");
            valid = false;
        }
        if (!valid) return;

        if (btnResetPassword != null) btnResetPassword.setDisable(true);
        message("Updating password...", false);
        UiTaskExecutor.submitAction("login-password-reset-complete",
                () -> {
                    users.completePasswordReset(resetChallengeId, otp, totp, password);
                    return true;
                },
                success -> {
                    if (btnResetPassword != null) btnResetPassword.setDisable(false);
                    PREFS.remove(PREF_PASSWORD);
                    String identity = txtResetIdentity.getText().trim();
                    resetChallengeId = null;
                    setResetFieldsEnabled(false, false);
                    showLoginPanel();
                    txtUsername.setText(identity);
                    txtPassword.clear();
                    message("Password updated successfully. Sign in with your new password.", false);
                    txtPassword.requestFocus();
        }, failure -> {
                    if (btnResetPassword != null) btnResetPassword.setDisable(false);
                    String detail = failure.getMessage() == null || failure.getMessage().isBlank()
                            ? "Unknown error" : failure.getMessage();
                    if (failure instanceof org.example.api.auth.AuthApiClient.AccountLockoutException ale) {
                        String identity = txtResetIdentity.getText() == null ? "" : txtResetIdentity.getText().trim();
                        resetChallengeId = null;
                        setResetFieldsEnabled(false, false);
                        showLoginPanel();
                        if (!identity.isBlank()) txtUsername.setText(identity);
                        txtPassword.clear();
                        showIncidentBanner(ale.getTicketId(), detail);
                        startLiveUnlockTracker(identity, ale.getTicketId());
                        message(detail, true);
                        return;
                    }
                    message("Unable to update password: " + detail, true);
                });
    }

    @FXML private void backToLogin() {
        resetChallengeId = null;
        setResetFieldsEnabled(false, false);
        showLoginPanel();
        lblMessage.setText("");
    }

    private void showLoginPanel() {
        Auth3dMotionSupport.transitionPanels(resetPanel, loginPanel);
        installLoginFocusOrder();
    }

    private void showResetPanel() {
        toggleOwnerStealthMode(false);
        Auth3dMotionSupport.transitionPanels(loginPanel, resetPanel);
        WorkflowFocusManager.install(java.util.List.of(
                txtResetIdentity, txtResetCaptcha, btnRefreshResetCaptcha, btnSendResetOtp,
                txtResetOtp, txtResetTotp, txtNewPassword, txtConfirmPassword,
                btnResetPassword, btnBackToLogin
        ));
        txtResetIdentity.requestFocus();
    }

    private String selectedDatabaseRole() {
        if (ownerStealthMode) return "SUPER_ADMIN";
        String display = cmbRole == null ? null : cmbRole.getValue();
        if (display == null) return "";
        String code = loginRoleCodes.get(display);
        return normalizeRole(code == null ? display : code);
    }

    private void handleOwnerEmblemTap() {
        long now = System.nanoTime();
        if (now - lastLogoTapNanos > LOGO_TAP_WINDOW_NANOS) {
            logoTapCount = 0;
        }
        lastLogoTapNanos = now;
        logoTapCount++;
        if (logoTapCount >= 5) {
            logoTapCount = 0;
            toggleOwnerStealthMode(!ownerStealthMode);
        }
    }

    private void toggleOwnerStealthMode(boolean enabled) {
        if (enabled && loginLockedByLicense) {
            return;
        }
        this.ownerStealthMode = enabled;
        clearFieldError(cmbRole, lblRoleError);
        if (cmbRole != null) {
            cmbRole.getStyleClass().remove("auth-owner-stealth-role");
            if (enabled) {
                cmbRole.getStyleClass().add("auth-owner-stealth-role");
                cmbRole.setDisable(true);
            } else {
                cmbRole.setDisable(loginLockedByLicense || loginRoleCodes.isEmpty());
            }
        }
        if (roleButtonCell != null) {
            if (enabled) {
                roleButtonCell.setText("Platform Owner Mode (Hidden)");
                roleButtonCell.setTooltip(new Tooltip("Owner Stealth Sign-In active (press Ctrl+Shift+S to cancel)"));
            } else {
                String current = cmbRole != null ? cmbRole.getValue() : null;
                String visibleRole = current == null || current.isBlank() ? "Select your role" : current;
                roleButtonCell.setText(visibleRole);
                roleButtonCell.setTooltip(current == null || current.isBlank() ? null : new Tooltip(current));
            }
            roleButtonCell.requestLayout();
        }
        if (chkRemember != null) {
            if (enabled) {
                chkRemember.setSelected(false);
                chkRemember.setDisable(true);
            } else {
                chkRemember.setDisable(loginLockedByLicense);
            }
        }
        updateLoginMode();
        if (enabled) {
            message("Platform Owner Sign-In enabled. Enter SuperAdmin credentials (Ctrl+Shift+S to exit).", false);
        }
    }

    private String normalizeRole(String role) {
        if (role == null) return "";
        String normalized = role.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        // Role identity comes only from the Role Master Value; comparison is case-insensitive.
        return normalized;
    }

    private void loadLoginRoles() {
        cmbRole.setDisable(true);
        UiTaskExecutor.submitLatest("login-role-master", users::loginRoles, options -> {
            loginRoleCodes.clear();
            if (options != null) {
                for (var option : options) {
                    if (option == null) continue;
                    String code = normalizeRole(option.code());
                    String label = option.displayName() == null || option.displayName().isBlank() ? code : option.displayName().trim();
                    if (!code.isBlank() && !label.isBlank()) loginRoleCodes.put(label, code);
                }
            }
            cmbRole.getItems().setAll(loginRoleCodes.keySet());
            cmbRole.setDisable(loginLockedByLicense || ownerStealthMode);
            restoreRememberedRole();
            if (cmbRole.getItems().isEmpty()) {
                showFieldError(cmbRole, lblRoleError, "No active roles are available in Role Master.");
                message("No active login roles are available. Ask an administrator to check Role Master.", true);
            }
            updateLoginMode();
            applyLicenseGateUiState();
        }, failure -> {
            loginRoleCodes.clear();
            cmbRole.getItems().clear();
            cmbRole.setDisable(loginLockedByLicense);
            updateLoginMode();
            applyLicenseGateUiState();
            showFieldError(cmbRole, lblRoleError, "Unable to load Role Master.");
            message("Unable to load login roles from the server: " +
                    (failure.getMessage() == null ? "Role Master is unavailable." : failure.getMessage()), true);
        });
    }

    @FXML
    private void openTrackedRegistration() {
        if (trackedRegistrationReceipt == null) {
            trackedRegistrationReceipt = RegistrationController.loadPendingRegistrationReceipt();
        }
        if (trackedRegistrationReceipt == null) {
            SceneManager.showRegistration();
            return;
        }
        RegistrationController.setInitialReviewReceipt(trackedRegistrationReceipt);
        SceneManager.showRegistration();
    }

    private void probeSavedRegistrationStatusAsync() {
        var saved = RegistrationController.loadPendingRegistrationReceipt();
        if (saved == null || saved.registrationId() <= 0 || saved.statusToken() == null || saved.statusToken().isBlank()) {
            return;
        }
        this.trackedRegistrationReceipt = saved;
        UiTaskExecutor.submitLatest(
                "probe-pending-registration",
                () -> users.getRegistrationStatus(saved.registrationId(), saved.statusToken()),
                resp -> {
                    if (resp == null || !resp.found()) {
                        return;
                    }
                    String status = resp.status() == null ? "" : resp.status().trim().toUpperCase(Locale.ROOT);
                    if ("APPROVED".equals(status)) {
                        if (txtUsername != null && (txtUsername.getText() == null || txtUsername.getText().isBlank()) && resp.username() != null) {
                            txtUsername.setText(resp.username());
                        }
                        if (btnTrackRegistration != null) {
                            btnTrackRegistration.setVisible(false);
                            btnTrackRegistration.setManaged(false);
                        }
                        message("Account approved (" + resp.username() + ")! Sign in with your password and security verification.", false);
                        Platform.runLater(() -> { if (txtPassword != null) txtPassword.requestFocus(); });
                        return;
                    }
                    trackedRegistrationReceipt = new org.example.api.auth.AuthApiClient.RegistrationReceipt(
                            resp.registrationId(),
                            status,
                            saved.statusToken(),
                            resp.username() == null || resp.username().isBlank() ? saved.username() : resp.username(),
                            resp.fullName() == null || resp.fullName().isBlank() ? saved.fullName() : resp.fullName(),
                            saved.email(),
                            resp.requestedRole() == null || resp.requestedRole().isBlank() ? saved.requestedRole() : resp.requestedRole(),
                            resp.rejectionReason() == null ? "" : resp.rejectionReason(),
                            resp.submittedAt() == null || resp.submittedAt().isBlank() ? saved.submittedAt() : resp.submittedAt(),
                            resp.reviewedAt() == null ? "" : resp.reviewedAt(),
                            resp.adminAlertsDispatched()
                    );
                    RegistrationController.savePendingRegistrationReceipt(trackedRegistrationReceipt);
                    if (btnTrackRegistration != null) {
                        String label = ("REJECTED".equals(status) || "EXPIRED".equals(status))
                                ? "View Registration Decision (" + trackedRegistrationReceipt.username() + ")"
                                : "Track Pending Registration (" + trackedRegistrationReceipt.username() + ")";
                        btnTrackRegistration.setText(label);
                        btnTrackRegistration.setVisible(true);
                        btnTrackRegistration.setManaged(true);
                    }
                },
                err -> { }
        );
    }

    public static void setPendingApprovedRegistration(String username, String message) {
        if (username != null && !username.isBlank()) {
            PENDING_APPROVED_PREFILL.set(new ApprovedPrefill(username.trim(), message));
        }
    }

    private void applyPendingApprovedPrefill() {
        ApprovedPrefill prefill = PENDING_APPROVED_PREFILL.getAndSet(null);
        if (prefill == null || prefill.username().isBlank()) return;
        txtUsername.setText(prefill.username());
        txtPassword.clear();
        if (prefill.message() != null && !prefill.message().isBlank()) {
            message(prefill.message(), false);
        }
        Platform.runLater(() -> txtPassword.requestFocus());
    }

    private void restoreRememberedLogin() {
        boolean remember = PREFS.getBoolean(PREF_REMEMBER, false);
        chkRemember.setSelected(remember);
        if (!remember) return;
        txtUsername.setText(PREFS.get(PREF_IDENTITY, ""));
        String encrypted = PREFS.get(PREF_PASSWORD, "");
        if (!encrypted.isBlank()) {
            try {
                txtPassword.setText(SecretValueCodec.decrypt(encrypted));
            } catch (Exception failure) {
                PREFS.remove(PREF_PASSWORD);
                txtPassword.clear();
                System.err.println("Saved login password could not be decrypted and was cleared: " + failure.getMessage());
            }
        }
    }

    private void restoreRememberedRole() {
        if (cmbRole == null || cmbRole.getItems().isEmpty()) return;
        String saved = PREFS.get(PREF_ROLE, "ADMIN");
        String wantedCode = normalizeRole(saved);
        String selected = loginRoleCodes.entrySet().stream()
                .filter(entry -> normalizeRole(entry.getValue()).equals(wantedCode))
                .map(Map.Entry::getKey).findFirst().orElse(null);
        if (selected == null && ("ADMIN".equals(wantedCode) || saved.equalsIgnoreCase("Admin"))) {
            selected = loginRoleCodes.entrySet().stream().filter(entry -> "ADMIN".equals(normalizeRole(entry.getValue())))
                    .map(Map.Entry::getKey).findFirst().orElse(null);
        }
        if (selected == null) selected = cmbRole.getItems().getFirst();
        cmbRole.setValue(selected);
    }

    private void saveRememberedLogin() {
        if (!chkRemember.isSelected() || ownerStealthMode || "SUPER_ADMIN".equals(selectedDatabaseRole())) {
            clearRememberedLogin();
            return;
        }
        PREFS.putBoolean(PREF_REMEMBER, true);
        PREFS.put(PREF_IDENTITY, txtUsername.getText().trim());
        PREFS.put(PREF_ROLE, selectedDatabaseRole());
        String password = txtPassword.getText();
        if (password == null || password.isBlank()) PREFS.remove(PREF_PASSWORD);
        else PREFS.put(PREF_PASSWORD, SecretValueCodec.encrypt(password));
    }

    private void clearRememberedLogin() {
        PREFS.remove(PREF_REMEMBER);
        PREFS.remove(PREF_IDENTITY);
        PREFS.remove(PREF_ROLE);
        PREFS.remove(PREF_PASSWORD);
    }

    @FXML private void register() {
        toggleOwnerStealthMode(false);
        SceneManager.showRegistration();
    }
    @FXML private void openEmailSettings() {
        if (ConfigManager.isSharedClient()) {
            message("Company email settings are managed after Admin sign-in under Settings → Email.", false);
            return;
        }
        SceneManager.loadEmailSettings();
    }

    @FXML private void openLicenseActivation() {
        LicenseRenewalDialogController.show(txtPassword != null && txtPassword.getScene() != null ? txtPassword.getScene().getWindow() : null);
        refreshLicenseAndSetupGate(true);
    }

    static LoginLicenseGateDecision evaluateLoginLicenseGate(
            org.example.api.licensing.LicenseApiClient.LicenseStatusDto licenseStatus,
            org.example.api.setup.SetupApiClient.SetupStatusDto setupStatus) {
        boolean adminMissing = setupStatus != null && setupStatus.requiresAdminSetup();
        if (licenseStatus == null) {
            if (adminMissing) {
                return new LoginLicenseGateDecision(
                        true,
                        false,
                        true,
                        "License activation required before Administrator setup or login. Click 'Terminal License & Machine Activation' below.");
            }
            return new LoginLicenseGateDecision(false, false, false, null);
        }
        boolean activeLicense = licenseStatus.isWriteAllowed();
        boolean expiredWithExistingAdmin = "EXPIRED".equalsIgnoreCase(licenseStatus.status()) && !adminMissing;
        if (!activeLicense && !expiredWithExistingAdmin) {
            return new LoginLicenseGateDecision(
                    true,
                    false,
                    true,
                    "Terminal license required before creating an Administrator account or signing in. "
                            + "Click 'Terminal License & Machine Activation' below to raise a purchase request or apply your license.");
        }
        if (activeLicense && adminMissing) {
            return new LoginLicenseGateDecision(
                    true,
                    true,
                    false,
                    "Active license verified! Create your primary Administrator account to unlock sign-in.");
        }
        return new LoginLicenseGateDecision(false, false, false, null);
    }

    private void refreshLicenseAndSetupGate(boolean promptAdminIfReady) {
        record GateSnapshot(org.example.api.licensing.LicenseApiClient.LicenseStatusDto license,
                            org.example.api.setup.SetupApiClient.SetupStatusDto setup) {}
        UiTaskExecutor.submitLatest(
                "login-license-gate",
                () -> {
                    org.example.api.licensing.LicenseApiClient.LicenseStatusDto lic = null;
                    org.example.api.setup.SetupApiClient.SetupStatusDto setup = null;
                    try {
                        lic = new org.example.api.licensing.LicenseApiClient().getStatus();
                    } catch (Exception ignored) {}
                    try {
                        setup = new org.example.api.setup.SetupApiClient().fetchStatus();
                    } catch (Exception ignored) {}
                    return new GateSnapshot(lic, setup);
                },
                snapshot -> {
                    if (snapshot == null) return;
                    this.currentLicenseStatus = snapshot.license();
                    this.currentSetupStatus = snapshot.setup();
                    LoginLicenseGateDecision decision = applyLicenseGateUiState();
                    if (decision != null && decision.openAdminBootstrapModal()
                            && !adminBootstrapDialogOpen
                            && (promptAdminIfReady || !initialAdminBootstrapPrompted)) {
                        initialAdminBootstrapPrompted = true;
                        showCreatePrimaryAdminDialog();
                    }
                },
                err -> {}
        );
    }

    private LoginLicenseGateDecision applyLicenseGateUiState() {
        LoginLicenseGateDecision decision = evaluateLoginLicenseGate(currentLicenseStatus, currentSetupStatus);
        boolean wasLocked = this.loginLockedByLicense;
        boolean locked = decision.lockStandardControls();
        this.loginLockedByLicense = locked;

        if (txtUsername != null) txtUsername.setDisable(locked);
        if (txtPassword != null) txtPassword.setDisable(locked);
        if (cmbRole != null) cmbRole.setDisable(locked || loginRoleCodes.isEmpty() || ownerStealthMode);
        if (chkRemember != null) chkRemember.setDisable(locked || ownerStealthMode);
        if (btnLogin != null) btnLogin.setDisable(locked);
        if (btnRegister != null) btnRegister.setDisable(locked);
        if (btnForgotPassword != null) btnForgotPassword.setDisable(locked);
        if (btnResendOtp != null && locked) btnResendOtp.setDisable(true);
        if (btnEmailSettings != null && !ConfigManager.isSharedClient()) btnEmailSettings.setDisable(locked);
        if (btnLicenseActivation != null) btnLicenseActivation.setDisable(false);

        if (locked && decision.bannerMessage() != null && !decision.bannerMessage().isBlank()) {
            message(decision.bannerMessage(), decision.errorTone());
        } else if (!locked && wasLocked) {
            message("Terminal license active. Please sign in to continue.", false);
            updateLoginMode();
        }
        return decision;
    }

    private void showCreatePrimaryAdminDialog() {
        if (adminBootstrapDialogOpen) return;
        adminBootstrapDialogOpen = true;
        try {
            OwnedDialog<Boolean> dialog = new OwnedDialog<>(btnLicenseActivation != null ? btnLicenseActivation : rootPane);
            dialog.setTitle("Create Primary Administrator");
            dialog.setHeaderText("Terminal license active — set up your company's first Administrator account");
            AppDialogRenderer.configureCompact(dialog, "security");

            ButtonType cancelBtn = ButtonType.CANCEL;
            ButtonType createBtn = new ButtonType("Create Admin & Unlock", ButtonBar.ButtonData.OK_DONE);
            dialog.getDialogPane().getButtonTypes().addAll(cancelBtn, createBtn);

            TextField txtName = new TextField();
            txtName.setPromptText("Full name (e.g. Rajesh Shah)");
            txtName.getStyleClass().add("auth-input");

            TextField txtUser = new TextField("admin");
            txtUser.setPromptText("Administrator username");
            txtUser.getStyleClass().add("auth-input");

            TextField txtMail = new TextField(ConfigManager.get("company.email", "").trim());
            txtMail.setPromptText("Administrator email");
            txtMail.getStyleClass().add("auth-input");

            PasswordField txtPass = new PasswordField();
            txtPass.setPromptText("8+ characters with a letter and number");
            txtPass.getStyleClass().add("auth-input");

            PasswordField txtConf = new PasswordField();
            txtConf.setPromptText("Confirm administrator password");
            txtConf.getStyleClass().add("auth-input");

            Label lblErr = new Label();
            lblErr.getStyleClass().add("field-error");
            lblErr.setWrapText(true);
            lblErr.setVisible(false);
            lblErr.setManaged(false);

            javafx.scene.layout.GridPane grid = new javafx.scene.layout.GridPane();
            grid.setHgap(12);
            grid.setVgap(10);
            grid.setPadding(new javafx.geometry.Insets(16, 20, 12, 20));
            grid.add(new Label("Full Name *:"), 0, 0);
            grid.add(txtName, 1, 0);
            grid.add(new Label("Username *:"), 0, 1);
            grid.add(txtUser, 1, 1);
            grid.add(new Label("Email *:"), 0, 2);
            grid.add(txtMail, 1, 2);
            grid.add(new Label("Password *:"), 0, 3);
            grid.add(txtPass, 1, 3);
            grid.add(new Label("Confirm *:"), 0, 4);
            grid.add(txtConf, 1, 4);

            VBox body = new VBox(10, grid, lblErr);
            dialog.getDialogPane().setContent(body);

            Button btnOk = (Button) dialog.getDialogPane().lookupButton(createBtn);
            UiActionIcons.apply(btnOk, "security", "Create primary administrator account");
            btnOk.addEventFilter(javafx.event.ActionEvent.ACTION, ev -> {
                ev.consume();
                String fullName = txtName.getText() == null ? "" : txtName.getText().trim();
                String username = txtUser.getText() == null ? "" : txtUser.getText().trim();
                String email = txtMail.getText() == null ? "" : txtMail.getText().trim();
                String pass = txtPass.getText() == null ? "" : txtPass.getText();
                String conf = txtConf.getText() == null ? "" : txtConf.getText();
                String err = null;
                if (fullName.isBlank()) err = "Administrator full name is required.";
                else if (username.isBlank()) err = "Administrator username is required.";
                else if (email.isBlank() || !email.contains("@")) err = "A valid administrator email address is required.";
                else if (pass.length() < 8 || !pass.matches(".*[A-Za-z].*") || !pass.matches(".*[0-9].*"))
                    err = "Password must be at least 8 characters with at least one letter and one number.";
                else if (!pass.equals(conf)) err = "Passwords do not match.";
                if (err != null) {
                    lblErr.setText(err);
                    lblErr.setVisible(true);
                    lblErr.setManaged(true);
                    return;
                }
                lblErr.setVisible(false);
                lblErr.setManaged(false);
                btnOk.setDisable(true);
                String company = ConfigManager.get("company.name", "").trim();
                if (company.isBlank() && currentLicenseStatus != null && currentLicenseStatus.companyName() != null) {
                    company = currentLicenseStatus.companyName().trim();
                }
                if (company.isBlank()) company = "Registered Company";
                String finalCompany = company;
                UiTaskExecutor.submitAction(
                        "create-primary-admin",
                        () -> {
                            new org.example.api.setup.SetupApiClient().bootstrap(
                                    finalCompany,
                                    ConfigManager.get("company.phone", ""),
                                    ConfigManager.get("company.email", ""),
                                    ConfigManager.get("company.gstin", ""),
                                    ConfigManager.get("company.address", ""),
                                    fullName, username, email, pass
                            );
                            return true;
                        },
                        ok -> {
                            ConfigManager.setWithoutSaving("setup.completed", "true");
                            ConfigManager.save();
                            dialog.setResult(Boolean.TRUE);
                            dialog.close();
                            if (txtUsername != null) txtUsername.setText(username);
                            if (txtPassword != null) txtPassword.clear();
                            loadLoginRoles();
                            refreshLicenseAndSetupGate(false);
                            message("Primary Administrator '" + username + "' created! Please sign in.", false);
                        },
                        ex -> {
                            btnOk.setDisable(false);
                            lblErr.setText(ex.getMessage() == null ? "Could not create administrator account." : ex.getMessage());
                            lblErr.setVisible(true);
                            lblErr.setManaged(true);
                        }
                );
            });
            javafx.application.Platform.runLater(txtName::requestFocus);
            dialog.showAndWait();
        } finally {
            adminBootstrapDialogOpen = false;
        }
    }

    private void installLiveClear(TextInputControl field, Label error) {
        field.textProperty().addListener((obs, oldValue, newValue) -> {
            if (newValue != null && !newValue.isBlank()) clearFieldError(field, error);
        });
    }

    private void clearErrors() {
        clearFieldError(txtUsername, lblUsernameError);
        clearFieldError(txtPassword, lblPasswordError);
        clearFieldError(cmbRole, lblRoleError);
        clearFieldError(txtOtp, lblOtpError);
    }

    private void clearResetErrors() {
        clearFieldError(txtResetIdentity, lblResetIdentityError);
        clearFieldError(txtResetCaptcha, lblResetCaptchaError);
        clearFieldError(txtResetOtp, lblResetOtpError);
        clearFieldError(txtResetTotp, lblResetTotpError);
        clearFieldError(txtNewPassword, lblNewPasswordError);
        clearFieldError(txtConfirmPassword, lblConfirmPasswordError);
    }

    private void showFieldError(Control field, Label label, String text) {
        label.setText(text);
        label.setManaged(true);
        label.setVisible(true);
        if (!field.getStyleClass().contains("invalid-field")) field.getStyleClass().add("invalid-field");
        field.requestFocus();
    }

    private void clearFieldError(Control field, Label label) {
        if (label != null) {
            label.setManaged(false);
            label.setVisible(false);
        }
        if (field != null) field.getStyleClass().remove("invalid-field");
    }

    private void message(String text, boolean error) {
        lblMessage.setText(text);
        lblMessage.getStyleClass().removeAll("message-error", "message-success");
        lblMessage.getStyleClass().add(error ? "message-error" : "message-success");
    }

    private void installLoginFocusOrder() {
        boolean otpActive = otpPanel != null && otpPanel.isVisible() && !txtOtp.isDisabled();
        lastInstalledOtpActive = otpActive;
        if (otpActive) {
            WorkflowFocusManager.install(java.util.List.of(txtUsername, txtPassword, cmbRole, txtOtp, btnLogin));
        } else {
            WorkflowFocusManager.install(java.util.List.of(txtUsername, txtPassword, cmbRole, btnLogin));
        }
        WorkflowFocusManager.excludeFromTab(
                btnTheme, chkRemember, btnRegister, btnLicenseActivation,
                btnEmailSettings, btnForgotPassword, btnResendOtp, btnBackToLogin,
                btnRefreshResetCaptcha, btnSendResetOtp, btnResetPassword
        );
    }

    @Override
    public void onScreenShown(boolean reusedFromCache) {
        installLoginFocusOrder();
        if (txtUsername != null && (txtUsername.getText() == null || txtUsername.getText().isBlank())) {
            WorkflowFocusManager.initial(txtUsername);
        } else if (txtPassword != null) {
            WorkflowFocusManager.initial(txtPassword);
        }
    }

    @Override
    public void onScreenHidden() {
        stopLiveUnlockTracker();
    }

    private void openDashboardSafely() {
        try {
            SceneManager.showDashboard();
        } catch (Exception ex) {
            System.err.println("[Login] Failed to show dashboard: " + ex.getMessage());
            ex.printStackTrace();
            setLoginBusy(false, null);
            message("Unable to open dashboard: " + (ex.getMessage() == null ? ex.toString() : ex.getMessage()), true);
            return;
        }
        setLoginBusy(false, null);
        long elapsed = PerformanceMonitor.finish("login-click");
        if (elapsed >= 0) PerformanceBudgets.record("login", elapsed, PerformanceBudgets.LOGIN_MS);
    }

    private void promptForcedPasswordChange(AppUser user) {
        OwnedDialog dialog = new OwnedDialog(btnLogin != null && btnLogin.getScene() != null ? btnLogin.getScene().getWindow() : null);
        dialog.setTitle("Set Your Permanent Password - Jasvi ERP");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().setMinWidth(660);
        dialog.getDialogPane().setPrefWidth(700);
        dialog.getDialogPane().setMinHeight(600);
        dialog.getDialogPane().setPrefHeight(660);

        Label heading = new Label("Set Your Permanent Password");
        heading.getStyleClass().add("auth-eyebrow");
        Label desc = new Label("Your account was unlocked with temporary credentials. For security, please set your permanent password to continue into the ERP. You cannot reuse this temporary password or any of your last 3 previous passwords.");
        desc.setWrapText(true);
        desc.setMaxWidth(620);
        desc.getStyleClass().add("auth-description");

        PasswordField txtCurr = new PasswordField();
        txtCurr.setPromptText("Current Temporary Password");
        txtCurr.setPrefHeight(44);
        txtCurr.setMaxWidth(Double.MAX_VALUE);
        txtCurr.getStyleClass().add("auth-input");
        if (txtPassword.getText() != null && !txtPassword.getText().isBlank()) {
            txtCurr.setText(txtPassword.getText());
        }

        PasswordField txtNew = new PasswordField();
        txtNew.setPromptText("New Password (8+ characters, letters & numbers)");
        txtNew.setPrefHeight(44);
        txtNew.setMaxWidth(Double.MAX_VALUE);
        txtNew.getStyleClass().add("auth-input");

        PasswordField txtConfirm = new PasswordField();
        txtConfirm.setPromptText("Confirm New Password");
        txtConfirm.setPrefHeight(44);
        txtConfirm.setMaxWidth(Double.MAX_VALUE);
        txtConfirm.getStyleClass().add("auth-input");

        Label lblErr = new Label();
        lblErr.setWrapText(true);
        lblErr.setMaxWidth(620);
        lblErr.getStyleClass().add("field-error");
        lblErr.setVisible(false);
        lblErr.setManaged(false);

        Button btnCancel = new Button("Cancel");
        btnCancel.getStyleClass().addAll("approved-button", "approved-secondary-button");
        btnCancel.setPrefHeight(48);
        btnCancel.setMinWidth(120);
        btnCancel.setOnAction(ev -> {
            dialog.setResult(ButtonType.CLOSE);
            dialog.close();
            SessionService.clear();
            ApiSession.clear();
            setLoginBusy(false, null);
        });

        Button btnSave = new Button("SET PASSWORD & ENTER ERP");
        btnSave.getStyleClass().addAll("auth-primary-button", "approved-button");
        btnSave.setMaxWidth(Double.MAX_VALUE);
        btnSave.setPrefHeight(48);
        HBox.setHgrow(btnSave, Priority.ALWAYS);
        HBox actionRow = new HBox(14, btnCancel, btnSave);
        actionRow.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);

        VBox content = new VBox(14,
                new StackPane(IconFactory.icon("security", 36)),
                heading, desc,
                new Label("Current Temporary Password *"), txtCurr,
                new Label("New Password *"), txtNew,
                new Label("Confirm New Password *"), txtConfirm,
                lblErr, actionRow
        );
        content.setPadding(new javafx.geometry.Insets(24, 36, 28, 36));
        content.setPrefWidth(680);
        content.setMinWidth(640);
        content.getStyleClass().addAll("auth-card", "dialog-pane");

        btnSave.setOnAction(e -> {
            String curr = txtCurr.getText() == null ? "" : txtCurr.getText();
            String n1 = txtNew.getText() == null ? "" : txtNew.getText();
            String n2 = txtConfirm.getText() == null ? "" : txtConfirm.getText();
            if (curr.isBlank()) {
                lblErr.setText("Current temporary password is required.");
                lblErr.setVisible(true); lblErr.setManaged(true);
                return;
            }
            if (n1.length() < 8 || !n1.matches(".*[A-Za-z].*") || !n1.matches(".*[0-9].*")) {
                lblErr.setText("Password must be at least 8 characters and contain letters and numbers.");
                lblErr.setVisible(true); lblErr.setManaged(true);
                return;
            }
            if (!n1.equals(n2)) {
                lblErr.setText("New passwords do not match.");
                lblErr.setVisible(true); lblErr.setManaged(true);
                return;
            }
            btnSave.setDisable(true);
            btnCancel.setDisable(true);
            btnSave.setText("UPDATING PASSWORD...");
            lblErr.setVisible(false);
            lblErr.setManaged(false);
            UiTaskExecutor.submitAction("force-password-change", () -> {
                users.changePassword(user.getId(), curr, n1);
                return true;
            }, success -> {
                dialog.setResult(ButtonType.CLOSE);
                dialog.close();
                user.setForcePasswordChange(false);
                hideIncidentBanner();
                txtPassword.setText(n1);
            }, ex -> {
                btnSave.setDisable(false);
                btnCancel.setDisable(false);
                btnSave.setText("SET PASSWORD & ENTER ERP");
                lblErr.setText(ex.getMessage() == null ? "Password update failed." : ex.getMessage());
                lblErr.setVisible(true); lblErr.setManaged(true);
            });
        });

        dialog.getDialogPane().setContent(content);
        dialog.showAndWait();
    }

    @FXML private void copyIncidentTicket() {
        if (activeIncidentTicketId != null && !activeIncidentTicketId.isBlank()) {
            ClipboardContent content = new ClipboardContent();
            content.putString(activeIncidentTicketId);
            Clipboard.getSystemClipboard().setContent(content);
            if (btnCopyTicket != null) btnCopyTicket.setText("Copied!");
        }
    }

    @FXML private void checkUnlockStatusNow() {
        String identity = txtUsername.getText() == null ? "" : txtUsername.getText().trim();
        if (identity.isBlank()) return;
        if (btnCheckUnlockStatus != null) {
            btnCheckUnlockStatus.setDisable(true);
            btnCheckUnlockStatus.setText("Checking...");
        }
        UiTaskExecutor.submitActionWithOverlay(rootPane, "Checking ticket & unlock status…", "manual-status-check",
                () -> users.getAccountStatus(identity, activeLockStatusToken, activeIncidentTicketId), status -> {
                    if (btnCheckUnlockStatus != null) {
                        btnCheckUnlockStatus.setText("Check Status Now");
                        btnCheckUnlockStatus.setDisable(false);
                    }
                    if (status != null && status.exists()) {
                        handleAccountStatusUpdate(status);
                        if (status.locked() && lblPollerStatus != null) {
                            String ticketRef = status.ticketId() != null && !status.ticketId().isBlank()
                                    ? "Ticket #" + status.ticketId().trim()
                                    : activeIncidentTicketId != null ? "Ticket #" + activeIncidentTicketId : "Pending unlock";
                            lblPollerStatus.setText("⏳ Live Sentinel: Checked just now — account remains locked (" + ticketRef + "). Auto-checking every 10s...");
                        }
                    }
                }, err -> {
                    if (btnCheckUnlockStatus != null) {
                        btnCheckUnlockStatus.setText("Check Status Now");
                        btnCheckUnlockStatus.setDisable(false);
                    }
                    if (lblPollerStatus != null) {
                        lblPollerStatus.setText("⏳ Live Sentinel: Could not reach server right now. Auto-checking every 10s...");
                    }
                });
    }

    private void showIncidentBanner(String ticketId, String message) {
        if (incidentBanner == null) return;
        String cleanTicket = ticketId != null && !ticketId.isBlank() ? ticketId.trim() : null;
        boolean hasTicket = cleanTicket != null;
        this.activeIncidentTicketId = cleanTicket;
        incidentBanner.getStyleClass().removeAll("auth-incident-unlocked");
        if (!incidentBanner.getStyleClass().contains("auth-incident-banner")) {
            incidentBanner.getStyleClass().add("auth-incident-banner");
        }
        if (lblIncidentIcon != null) lblIncidentIcon.setText(hasTicket ? "🚨" : "🔒");
        if (lblIncidentTitle != null) {
            lblIncidentTitle.setText(hasTicket ? "Account Permanently Locked" : "Administrator Account Temporarily Locked");
        }
        if (lblIncidentSubtitle != null) {
            lblIncidentSubtitle.setText(hasTicket
                    ? "Super Admin has been alerted via high-priority Email & WhatsApp."
                    : "Use Forgot Password to reset (1 attempt — failing once permanently locks your ID & alerts Super Admin).");
        }
        if (lblIncidentTicketBadge != null) {
            lblIncidentTicketBadge.setText(hasTicket ? "Ticket #" + cleanTicket : "");
            lblIncidentTicketBadge.setVisible(hasTicket);
            lblIncidentTicketBadge.setManaged(hasTicket);
        }
        if (btnCopyTicket != null) {
            btnCopyTicket.setText("Copy");
            btnCopyTicket.setVisible(hasTicket);
            btnCopyTicket.setManaged(hasTicket);
        }
        if (lblPollerStatus != null) {
            lblPollerStatus.setText(hasTicket
                    ? "⏳ Live Sentinel: Checking unlock status every 10s..."
                    : "⏳ Ready for Forgot Password recovery (also monitoring for administrator unlock)...");
        }
        incidentBanner.setVisible(true);
        incidentBanner.setManaged(true);
    }

    private void hideIncidentBanner() {
        if (incidentBanner == null) return;
        incidentBanner.setVisible(false);
        incidentBanner.setManaged(false);
        activeIncidentTicketId = null;
    }

    private void handleAccountStatusUpdate(org.example.api.auth.AuthApiClient.AccountStatusResponse status) {
        if (status == null || !status.exists()) return;
        if (status.locked()) {
            String newTicket = status.ticketId() != null && !status.ticketId().isBlank() ? status.ticketId().trim() : null;
            boolean upgradedToEscalated = newTicket != null && !newTicket.equals(this.activeIncidentTicketId);
            if (incidentBanner != null && (!incidentBanner.isVisible() || upgradedToEscalated)) {
                showIncidentBanner(newTicket, "This account is currently locked.");
            }
        } else {
            // UNLOCKED!
            stopLiveUnlockTracker();
            if (incidentBanner != null && incidentBanner.isVisible()) {
                if (!incidentBanner.getStyleClass().contains("auth-incident-unlocked")) {
                    incidentBanner.getStyleClass().add("auth-incident-unlocked");
                }
                if (lblIncidentIcon != null) lblIncidentIcon.setText("✅");
                if (lblIncidentTitle != null) lblIncidentTitle.setText("Account Unlocked by Super Admin!");
                if (lblIncidentSubtitle != null) {
                    lblIncidentSubtitle.setText(status.forcePasswordChange()
                            ? "Temporary credentials active. Sign in to set your permanent password."
                            : "Your account is active. Please enter your password to sign in.");
                }
                if (lblPollerStatus != null) lblPollerStatus.setText("Ready for sign in.");
            }
            clearFieldError(txtPassword, lblPasswordError);
            message("✅ Account Unlocked by Super Admin! You may now sign in.", false);
            if (txtPassword != null) {
                txtPassword.setDisable(false);
                txtPassword.requestFocus();
            }
        }
    }

    private volatile boolean trackingUnlock = false;
    private Thread unlockTrackerThread;

    private synchronized void startLiveUnlockTracker(String identity) {
        startLiveUnlockTracker(identity, null);
    }

    private synchronized void startLiveUnlockTracker(String identity, String initialTicketId) {
        if (identity == null || identity.isBlank()) return;
        stopLiveUnlockTracker();
        trackingUnlock = true;
        unlockTrackerThread = Thread.ofVirtual().name("live-unlock-tracker").start(() -> {
            int checks = 0;
            while (trackingUnlock && checks < 60) {
                try {
                    Thread.sleep(10000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (!trackingUnlock) break;
                try {
                    var status = users.getAccountStatus(identity, activeLockStatusToken, activeIncidentTicketId);
                    if (status != null && status.exists()) {
                        javafx.application.Platform.runLater(() -> handleAccountStatusUpdate(status));
                        if (!status.locked()) break;
                    }
                } catch (Exception ignored) {}
                checks++;
            }
            trackingUnlock = false;
        });
    }

    private synchronized void stopLiveUnlockTracker() {
        trackingUnlock = false;
        if (unlockTrackerThread != null) {
            unlockTrackerThread.interrupt();
            unlockTrackerThread = null;
        }
    }
}
