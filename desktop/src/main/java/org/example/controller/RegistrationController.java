package org.example.controller;

import org.example.navigation.ScreenLifecycle;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import org.example.api.auth.AuthApiClient;
import org.example.model.AppUser;
import org.example.service.BrandingService;
import org.example.service.BrandImagePresenter;
import org.example.service.UserService;
import org.example.update.BuildInfo;
import org.example.util.*;

import java.util.regex.Pattern;

public class RegistrationController implements ScreenLifecycle {
    private static final Pattern EMAIL=Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$");

    @FXML private ImageView imgBrandLogo,imgBrandMark;
    @FXML private StackPane brandLogoBox,brandMarkBox,registrationCenterHost;
    @FXML private VBox brandPanel,registrationFormBox,pendingApprovalHost;
    @FXML private Label lblBrandMark,lblBrandName,lblBrandTagline,lblBrandDescription,lblVersion,lblMessage,
            lblNameError,lblUsernameError,lblEmailError,lblPhoneError,lblCompanyError,lblResolvedCompany,
            lblRoleError,lblPasswordError,lblConfirmError,lblCaptchaQuestion,lblCaptchaError,lblOtpError,lblAuthenticatorStatus;
    @FXML private TextField txtName,txtUsername,txtEmail,txtPhone,txtCompanyCode,txtCaptcha,txtOtp,txtRole;
    @FXML private PasswordField txtPassword,txtConfirm;
    @FXML private Button btnVerifyCompany,btnRefreshCaptcha,btnSendOtp,btnVerifyEmail,btnBack,btnResumeSavedTracker;

    private static final java.util.prefs.Preferences REG_PREFS =
            java.util.prefs.Preferences.userNodeForPackage(RegistrationController.class);
    private static final java.util.concurrent.atomic.AtomicReference<AuthApiClient.RegistrationReceipt> PENDING_INITIAL_RECEIPT =
            new java.util.concurrent.atomic.AtomicReference<>();

    private final UserService users=new UserService();
    private final AdminReviewTrackerPane pendingReviewTracker=new AdminReviewTrackerPane();
    private AppUser pending;
    private AuthApiClient.RoleOption registrationRole;
    private String captchaId,challengeId,registrationStatusToken,submittedAtDisplay;
    private String resolvedCompanyCode="",resolvedCompanyName="";
    private boolean companyCodeRequired;
    private String trackedFullName="",trackedUsername="",trackedEmail="",trackedRequestedRole="",trackedCompanyName="",trackedCompanyCode="",trackedNotifiedAdmins="";
    private AdminReviewTrackerPane.ReviewState currentTrackerState=AdminReviewTrackerPane.ReviewState.PENDING;
    private boolean adminAlertsDispatched;
    private Long registrationId;
    private volatile boolean pollingApproval;
    private Thread approvalPollerThread;

    @FXML public void initialize(){
        BrandImagePresenter.applicationBanner(imgBrandLogo,brandLogoBox);
        BrandImagePresenter.contain(imgBrandMark,brandMarkBox);
        applyBranding();
        if(lblVersion!=null)lblVersion.setText("Version "+BuildInfo.version());
        UiActionIcons.apply(btnRefreshCaptcha,"refresh","Refresh CAPTCHA");
        UiActionIcons.apply(btnSendOtp,"email","Send email OTP");
        UiActionIcons.apply(btnVerifyEmail,"validate","Verify Email OTP");
        if(btnVerifyCompany!=null)UiActionIcons.apply(btnVerifyCompany,"validate","Verify Company Code");
        if(txtCompanyCode!=null){
            txtCompanyCode.textProperty().addListener((obs,oldVal,newVal)->{
                if(companyCodeRequired){
                    String typed=newVal==null?"":newVal.trim();
                    if(!typed.equalsIgnoreCase(resolvedCompanyCode)){
                        resolvedCompanyName="";
                        if(lblResolvedCompany!=null){lblResolvedCompany.setManaged(false);lblResolvedCompany.setVisible(false);}
                    }
                }
            });
        }
        UiActionIcons.apply(btnBack,"return","Back to login");
        if(btnResumeSavedTracker!=null)UiActionIcons.apply(btnResumeSavedTracker,"clock","Track previously submitted registration");
        if(pendingApprovalHost!=null){
            pendingReviewTracker.setOnPrimaryAction(() -> {
                stopApprovalPoller();
                clearPendingRegistrationReceipt();
                String approvedUser = !trackedUsername.isBlank() ? trackedUsername : (pending != null ? pending.getUsername() : "");
                LoginController.setPendingApprovedRegistration(approvedUser,
                        "Account approved! Sign in with your password and security verification.");
                SceneManager.showLogin();
            });
            pendingReviewTracker.setOnCheckNowAction(() -> pollApprovalStatusOnce(true));
            pendingReviewTracker.setOnSecondaryBackAction(() -> {
                if (currentTrackerState == AdminReviewTrackerPane.ReviewState.REJECTED) {
                    stopApprovalPoller();
                    clearPendingRegistrationReceipt();
                    refreshCaptcha();
                    Auth3dMotionSupport.transitionPanels(pendingApprovalHost, registrationFormBox);
                } else {
                    back();
                }
            });
            pendingApprovalHost.getChildren().setAll(pendingReviewTracker);
        }
        try{
            var roles=users.registrationRoles();
            registrationRole=roles.isEmpty()?null:roles.getFirst();
            txtRole.setText(registrationRole==null?"Unavailable":registrationRole.displayName());
            if(registrationRole==null) message("Self-registration role is not configured. Ask an Administrator to configure it.",true);
        }catch(Exception e){
            txtRole.setText("Unavailable");
            message("Unable to load registration role: "+e.getMessage(),true);
        }
        loadCompanyResolutionInitial();
        refreshCaptcha();
        var initial = PENDING_INITIAL_RECEIPT.getAndSet(null);
        if (initial != null && pendingApprovalHost != null) {
            javafx.application.Platform.runLater(() -> openTrackedReceipt(initial));
        } else {
            var saved = loadPendingRegistrationReceipt();
            if (saved != null && btnResumeSavedTracker != null) {
                btnResumeSavedTracker.setText("Track Saved Registration (" + saved.username() + ")");
                btnResumeSavedTracker.setVisible(true);
                btnResumeSavedTracker.setManaged(true);
            }
        }
    }

    private void applyBranding(){
        lblBrandName.setText(BrandingService.applicationName());
        lblBrandTagline.setText(BrandingService.tagline());
        lblBrandDescription.setText(BrandingService.loginDescription());
        Image logo=BrandingService.applicationBrandImage();
        if(logo!=null&&!logo.isError()){imgBrandLogo.setImage(logo);imgBrandLogo.setManaged(true);imgBrandLogo.setVisible(true);}
        Image mark=BrandingService.effectiveMarkImage();boolean a=mark!=null&&!mark.isError();
        imgBrandMark.setImage(a?mark:null);imgBrandMark.setManaged(a);imgBrandMark.setVisible(a);brandMarkBox.setManaged(a);brandMarkBox.setVisible(a);
        lblBrandMark.setManaged(false);lblBrandMark.setVisible(false);
        BrandImagePresenter.applyPanelBackground(registrationCenterHost, false);
    }

    private void loadCompanyResolutionInitial() {
        if (txtCompanyCode == null) return;
        UiTaskExecutor.submitLatest("registration-company-init", () -> users.resolveRegistrationCompany(null), resp -> {
            if (resp == null) return;
            companyCodeRequired = resp.codeRequired();
            if (!resp.codeRequired() && resp.found()) {
                resolvedCompanyCode = resp.companyCode() == null ? "" : resp.companyCode().trim();
                resolvedCompanyName = resp.companyName() == null ? "" : resp.companyName().trim();
                txtCompanyCode.setText(resolvedCompanyCode.isBlank() ? resolvedCompanyName : resolvedCompanyCode);
                txtCompanyCode.setEditable(false);
                txtCompanyCode.setFocusTraversable(false);
                if (!txtCompanyCode.getStyleClass().contains("locked-input")) txtCompanyCode.getStyleClass().add("locked-input");
                if (btnVerifyCompany != null) { btnVerifyCompany.setVisible(false); btnVerifyCompany.setManaged(false); }
                showResolvedCompanyBadge("✓ Company: " + resolvedCompanyName + (resolvedCompanyCode.isBlank() ? "" : " (" + resolvedCompanyCode + ")"), false);
            } else {
                txtCompanyCode.setEditable(true);
                txtCompanyCode.getStyleClass().remove("locked-input");
                if (btnVerifyCompany != null) { btnVerifyCompany.setVisible(true); btnVerifyCompany.setManaged(true); }
                if (lblResolvedCompany != null) {
                    lblResolvedCompany.setText(resp.message() == null || resp.message().isBlank()
                            ? "Enter the Company Code shared by your Company Administrator and click Verify."
                            : resp.message());
                    lblResolvedCompany.getStyleClass().removeAll("message-error", "message-success");
                    lblResolvedCompany.setManaged(true);
                    lblResolvedCompany.setVisible(true);
                }
            }
        }, err -> {
            // Keep editable so user can still retry or enter company code once server responds
            if (btnVerifyCompany != null) { btnVerifyCompany.setVisible(true); btnVerifyCompany.setManaged(true); }
        });
    }

    @FXML private void verifyCompanyCode() {
        if (txtCompanyCode == null) return;
        if (lblCompanyError != null) clear(lblCompanyError, txtCompanyCode);
        String code = txtCompanyCode.getText() == null ? "" : txtCompanyCode.getText().trim();
        if (code.isBlank()) {
            if (lblCompanyError != null) fieldError(txtCompanyCode, lblCompanyError, "Enter a Company Code to verify.");
            return;
        }
        if (btnVerifyCompany != null) btnVerifyCompany.setDisable(true);
        UiTaskExecutor.submitLatest("registration-company-verify", () -> users.resolveRegistrationCompany(code), resp -> {
            if (btnVerifyCompany != null) btnVerifyCompany.setDisable(false);
            if (resp != null && resp.found()) {
                resolvedCompanyCode = resp.companyCode() == null ? code.toUpperCase(java.util.Locale.ROOT) : resp.companyCode().trim();
                resolvedCompanyName = resp.companyName() == null ? "" : resp.companyName().trim();
                txtCompanyCode.setText(resolvedCompanyCode);
                boolean isLocal = "LOCAL".equalsIgnoreCase(resp.deploymentMode());
                String text = isLocal
                        ? "⚠ " + resolvedCompanyName + " (" + resolvedCompanyCode + ") runs on Local LAN Server"
                          + (resp.remoteUrl() != null && !resp.remoteUrl().isBlank() ? " • " + resp.remoteUrl() : "")
                          + ". " + (resp.message() != null ? resp.message() : "Register on that company's local server.")
                        : "✓ Verified: " + resolvedCompanyName + " (" + resolvedCompanyCode + ") • Cloud ERP";
                showResolvedCompanyBadge(text, isLocal);
            } else {
                resolvedCompanyCode = "";
                resolvedCompanyName = "";
                String msg = (resp != null && resp.message() != null && !resp.message().isBlank())
                        ? resp.message() : "No active company matches that Company Code.";
                if (lblCompanyError != null) fieldError(txtCompanyCode, lblCompanyError, msg);
                showResolvedCompanyBadge(msg, true);
            }
        }, err -> {
            if (btnVerifyCompany != null) btnVerifyCompany.setDisable(false);
            if (lblCompanyError != null) fieldError(txtCompanyCode, lblCompanyError, err.getMessage() == null ? "Unable to verify company code." : err.getMessage());
        });
    }

    private void showResolvedCompanyBadge(String text, boolean warningOrError) {
        if (lblResolvedCompany == null) return;
        lblResolvedCompany.setText(text == null ? "" : text);
        lblResolvedCompany.getStyleClass().removeAll("message-error", "message-success");
        lblResolvedCompany.getStyleClass().add(warningOrError ? "message-error" : "message-success");
        lblResolvedCompany.setManaged(text != null && !text.isBlank());
        lblResolvedCompany.setVisible(text != null && !text.isBlank());
    }

    @FXML private void refreshCaptcha(){
        try{var c=users.registrationCaptcha();captchaId=c.challengeId();Auth3dMotionSupport.applyCaptchaGraphic(lblCaptchaQuestion, c.imageBase64(), c.question());txtCaptcha.clear();}
        catch(Exception e){message(e.getMessage(),true);}
    }

    @FXML private void sendOtp(){
        if(!validateAccount())return;
        if(txtCaptcha.getText()==null||txtCaptcha.getText().isBlank()){fieldError(txtCaptcha,lblCaptchaError,"CAPTCHA answer is required.");return;}
        String typedCode=txtCompanyCode==null||txtCompanyCode.getText()==null?"":txtCompanyCode.getText().trim();
        if(!typedCode.isBlank()&&(resolvedCompanyName.isBlank()||!typedCode.equalsIgnoreCase(resolvedCompanyCode))){
            try{
                var res=users.resolveRegistrationCompany(typedCode);
                if(res!=null&&res.found()){
                    resolvedCompanyCode=res.companyCode()==null?typedCode:res.companyCode().trim();
                    resolvedCompanyName=res.companyName()==null?"":res.companyName().trim();
                    showResolvedCompanyBadge("LOCAL".equalsIgnoreCase(res.deploymentMode())
                            ? "⚠ " + resolvedCompanyName + " (" + resolvedCompanyCode + ") • " + (res.message() == null ? "" : res.message())
                            : "✓ Verified: " + resolvedCompanyName + " (" + resolvedCompanyCode + ")", "LOCAL".equalsIgnoreCase(res.deploymentMode()));
                }else if(companyCodeRequired){
                    String msg=res!=null&&res.message()!=null&&!res.message().isBlank()?res.message():"Invalid Company Code.";
                    if(lblCompanyError!=null)fieldError(txtCompanyCode,lblCompanyError,msg);
                    message(msg,true);
                    return;
                }
            }catch(Exception ex){
                if(companyCodeRequired){message(ex.getMessage(),true);return;}
            }
        }
        String effectiveCode=!resolvedCompanyCode.isBlank()?resolvedCompanyCode:typedCode;
        pending=new AppUser();pending.setFullName(txtName.getText().trim());pending.setUsername(txtUsername.getText().trim());pending.setEmail(txtEmail.getText().trim());pending.setPhone(txtPhone==null?"":txtPhone.getText().trim());pending.setPassword(txtPassword.getText());pending.setRole(registrationRole.code());pending.setMfaEnabled(true);
        try{
            var c=users.requestRegistrationOtp(pending,captchaId,txtCaptcha.getText().trim(),effectiveCode,resolvedCompanyName);
            challengeId=c.challengeId();
            message(c.message()+". Enter the email OTP below.",false);
            txtOtp.requestFocus();
        }catch(Exception e){
            message(RegistrationErrorPolicy.userMessage(e),true);
            if(RegistrationErrorPolicy.isCaptchaFailure(e)) refreshCaptcha();
        }
    }

    @FXML private void verifyEmail(){
        clear(lblOtpError,txtOtp);
        if(pending==null||challengeId==null){message("Complete CAPTCHA and send the email OTP first.",true);return;}
        if(txtOtp.getText()==null||txtOtp.getText().isBlank()){fieldError(txtOtp,lblOtpError,"Email OTP is required.");return;}
        String typedCode=txtCompanyCode==null||txtCompanyCode.getText()==null?"":txtCompanyCode.getText().trim();
        String effectiveCode=!resolvedCompanyCode.isBlank()?resolvedCompanyCode:typedCode;
        try{
            var setup=users.verifyRegistrationEmail(pending,challengeId,txtOtp.getText().trim(),effectiveCode,resolvedCompanyName);
            registrationId=setup.registrationId();
            lblAuthenticatorStatus.setText("Email verified. Complete authenticator setup in the QR scanner window.");
            showAuthenticatorSetup(setup);
        }catch(Exception e){message(e.getMessage(),true);}
    }

    private void showAuthenticatorSetup(AuthApiClient.RegistrationMfaSetupResponse setup){
        OwnedDialog<Boolean> dlg=new OwnedDialog<>(txtOtp);
        dlg.setTitle("Set Up Authenticator");
        org.example.util.AppDialogRenderer.configureCompact(dlg,"security");
        ButtonType cancel=ButtonType.CANCEL;
        ButtonType verify=new ButtonType("Verify & Submit for Approval",ButtonBar.ButtonData.OK_DONE);
        dlg.getDialogPane().getButtonTypes().addAll(cancel,verify);

        VBox content=new VBox(10);content.getStyleClass().add("authenticator-setup-card");
        Label title=new Label("Scan with Google or Microsoft Authenticator");title.getStyleClass().add("section-title");
        Label help=new Label("Scan the QR code, then enter the current 6-digit code. If scanning is unavailable, use the setup key below.");help.setWrapText(true);help.getStyleClass().add("auth-description");
        ImageView qr=new ImageView();qr.setFitWidth(240);qr.setFitHeight(240);qr.setPreserveRatio(true);qr.getStyleClass().add("authenticator-qr-image");
        try{qr.setImage(QrCodeImageFactory.create(setup.provisioningUri(),240));}
        catch(Exception e){help.setText(help.getText()+" QR rendering is unavailable on this workstation; use the setup key.");}

        TextField secret=new TextField(setup.manualSecret());secret.setEditable(false);secret.setFocusTraversable(false);secret.getStyleClass().addAll("auth-input","authenticator-secret");
        Button copy=new Button("Copy Setup Key");copy.getStyleClass().addAll("approved-button","approved-secondary-button");UiActionIcons.apply(copy,"copy","Copy setup key");
        copy.setOnAction(e->{ClipboardContent cc=new ClipboardContent();cc.putString(setup.manualSecret());Clipboard.getSystemClipboard().setContent(cc);});
        HBox secretRow=new HBox(8,secret,copy);HBox.setHgrow(secret,Priority.ALWAYS);

        TextField code=new TextField();code.setPromptText("Current 6-digit code");code.getStyleClass().add("auth-input");code.setMaxWidth(Double.MAX_VALUE);
        Label error=new Label();error.setManaged(false);error.setVisible(false);error.getStyleClass().add("field-error");
        content.getChildren().addAll(title,help,qr,new Label("Manual setup key"),secretRow,new Label("Authenticator code"),code,error);
        dlg.getDialogPane().setContent(content);

        Button verifyButton=(Button)dlg.getDialogPane().lookupButton(verify);
        UiActionIcons.apply(verifyButton,"security","Verify authenticator and submit for approval");
        verifyButton.addEventFilter(javafx.event.ActionEvent.ACTION,e->{
            String otp=code.getText()==null?"":code.getText().trim();
            if(!otp.matches("\\d{6}")){e.consume();error.setText("Enter the current 6-digit authenticator code.");error.setManaged(true);error.setVisible(true);code.requestFocus();return;}
            try{
                var receipt=users.completeRegistrationMfaWithReceipt(registrationId,otp);
                org.example.navigation.UnsavedChangesManager.markClean(txtName);
                lblAuthenticatorStatus.setText("✓ Authenticator verified. Registration is pending Administrator approval.");
                message("Registration submitted successfully. You cannot sign in until an Administrator approves the account.",false);
                btnSendOtp.setDisable(true);btnVerifyEmail.setDisable(true);txtOtp.setDisable(true);
                registrationStatusToken=receipt.statusToken();
                adminAlertsDispatched=receipt.adminAlertsDispatched();
                submittedAtDisplay=receipt.submittedAt();
                trackedFullName=pending!=null&&pending.getFullName()!=null?pending.getFullName():"";
                trackedUsername=pending!=null&&pending.getUsername()!=null?pending.getUsername():"";
                trackedEmail=pending!=null&&pending.getEmail()!=null?pending.getEmail():"";
                trackedRequestedRole=registrationRole!=null?registrationRole.displayName():"";
                trackedCompanyName=resolvedCompanyName;
                trackedCompanyCode=resolvedCompanyCode;
                if(registrationId!=null&&registrationStatusToken!=null&&!registrationStatusToken.isBlank()){
                    savePendingRegistrationReceipt(new AuthApiClient.RegistrationReceipt(
                            registrationId,"PENDING_ADMIN_APPROVAL",registrationStatusToken,
                            trackedUsername,trackedFullName,trackedEmail,trackedRequestedRole,
                            "",submittedAtDisplay==null?"":submittedAtDisplay,"",adminAlertsDispatched));
                }
                dlg.setResult(Boolean.TRUE);
                javafx.application.Platform.runLater(this::showPendingApprovalTracker);
            }catch(Exception ex){e.consume();error.setText(ex.getMessage()==null?"Authenticator verification failed.":ex.getMessage());error.setManaged(true);error.setVisible(true);code.requestFocus();}
        });
        javafx.application.Platform.runLater(code::requestFocus);
        dlg.showAndWait();
    }

    private boolean validateAccount(){
        clear(lblNameError,txtName);clear(lblUsernameError,txtUsername);clear(lblEmailError,txtEmail);if(lblPhoneError!=null&&txtPhone!=null)clear(lblPhoneError,txtPhone);if(lblCompanyError!=null&&txtCompanyCode!=null)clear(lblCompanyError,txtCompanyCode);clear(lblPasswordError,txtPassword);clear(lblConfirmError,txtConfirm);clear(lblRoleError,txtRole);
        boolean ok=true;
        if(blank(txtName)){fieldError(txtName,lblNameError,"Full name is required.");ok=false;}
        if(blank(txtUsername)){fieldError(txtUsername,lblUsernameError,"Username is required.");ok=false;}
        if(blank(txtEmail)||!EMAIL.matcher(txtEmail.getText().trim()).matches()){fieldError(txtEmail,lblEmailError,"Valid email is required.");ok=false;}
        String phoneDigits=txtPhone==null||txtPhone.getText()==null?"":txtPhone.getText().replaceAll("[^0-9]","");
        if(txtPhone!=null&&(blank(txtPhone)||phoneDigits.length()<7||phoneDigits.length()>15)){fieldError(txtPhone,lblPhoneError,"Valid phone number is required (7-15 digits).");ok=false;}
        if(companyCodeRequired&&txtCompanyCode!=null&&blank(txtCompanyCode)){fieldError(txtCompanyCode,lblCompanyError,"Company Code is required for this server.");ok=false;}
        if(registrationRole==null||"ADMIN".equalsIgnoreCase(registrationRole.code())){fieldError(txtRole,lblRoleError,"Administrator accounts cannot be self-registered.");ok=false;}
        if(blank(txtPassword)||txtPassword.getText().length()<8||!txtPassword.getText().matches(".*[A-Za-z].*")||!txtPassword.getText().matches(".*[0-9].*")){fieldError(txtPassword,lblPasswordError,"Use 8+ characters with a letter and number.");ok=false;}
        if(!txtPassword.getText().equals(txtConfirm.getText())){fieldError(txtConfirm,lblConfirmError,"Passwords do not match.");ok=false;}
        if(!ok)message("Please correct the highlighted fields.",true);return ok;
    }

    private boolean blank(TextInputControl c){return c.getText()==null||c.getText().trim().isEmpty();}
    private void fieldError(Control c,Label l,String m){l.setText(m);l.setManaged(true);l.setVisible(true);if(!c.getStyleClass().contains("invalid-field"))c.getStyleClass().add("invalid-field");}
    private void clear(Label l,Control c){l.setManaged(false);l.setVisible(false);c.getStyleClass().remove("invalid-field");}
    private void message(String t,boolean e){lblMessage.setText(t==null?"":t);lblMessage.getStyleClass().removeAll("message-error","message-success");lblMessage.getStyleClass().add(e?"message-error":"message-success");}
    @FXML private void back(){
        stopApprovalPoller();
        SceneManager.showLogin();
    }

    @FXML private void resumeSavedTracker() {
        var saved = loadPendingRegistrationReceipt();
        if (saved != null) {
            openTrackedReceipt(saved);
        }
    }

    public static void setInitialReviewReceipt(AuthApiClient.RegistrationReceipt receipt) {
        if (receipt != null && receipt.registrationId() > 0) {
            PENDING_INITIAL_RECEIPT.set(receipt);
        }
    }

    public static void savePendingRegistrationReceipt(AuthApiClient.RegistrationReceipt r) {
        if (r == null || r.registrationId() <= 0 || r.statusToken() == null || r.statusToken().isBlank()) return;
        String scope = activeReceiptServerScope();
        REG_PREFS.put("reg.server", scope);
        REG_PREFS.putLong("reg.id", r.registrationId());
        REG_PREFS.put("reg.token", r.statusToken());
        REG_PREFS.put("reg.status", r.status() == null ? "PENDING_ADMIN_APPROVAL" : r.status());
        REG_PREFS.put("reg.username", r.username() == null ? "" : r.username());
        REG_PREFS.put("reg.fullName", r.fullName() == null ? "" : r.fullName());
        REG_PREFS.put("reg.email", r.email() == null ? "" : r.email());
        REG_PREFS.put("reg.role", r.requestedRole() == null ? "" : r.requestedRole());
        REG_PREFS.put("reg.reason", r.rejectionReason() == null ? "" : r.rejectionReason());
        REG_PREFS.put("reg.submittedAt", r.submittedAt() == null ? "" : r.submittedAt());
        REG_PREFS.put("reg.reviewedAt", r.reviewedAt() == null ? "" : r.reviewedAt());
        REG_PREFS.putBoolean("reg.dispatched", r.adminAlertsDispatched());
    }

    public static AuthApiClient.RegistrationReceipt loadPendingRegistrationReceipt() {
        long id = REG_PREFS.getLong("reg.id", 0L);
        String tok = REG_PREFS.get("reg.token", "");
        if (id <= 0 || tok.isBlank()) return null;
        String storedScope = REG_PREFS.get("reg.server", "");
        if (!storedScope.isBlank() && !storedScope.equalsIgnoreCase(activeReceiptServerScope())) {
            return null;
        }
        return new AuthApiClient.RegistrationReceipt(
                id,
                REG_PREFS.get("reg.status", "PENDING_ADMIN_APPROVAL"),
                tok,
                REG_PREFS.get("reg.username", ""),
                REG_PREFS.get("reg.fullName", ""),
                REG_PREFS.get("reg.email", ""),
                REG_PREFS.get("reg.role", ""),
                REG_PREFS.get("reg.reason", ""),
                REG_PREFS.get("reg.submittedAt", ""),
                REG_PREFS.get("reg.reviewedAt", ""),
                REG_PREFS.getBoolean("reg.dispatched", false)
        );
    }

    public static void clearPendingRegistrationReceipt() {
        for (String key : java.util.List.of("reg.server", "reg.id", "reg.token", "reg.status",
                "reg.username", "reg.fullName", "reg.email", "reg.role", "reg.reason",
                "reg.submittedAt", "reg.reviewedAt", "reg.dispatched")) {
            REG_PREFS.remove(key);
        }
    }

    private static String activeReceiptServerScope() {
        String raw = org.example.config.ConfigManager.getDataApiBaseUrlUnbound();
        String s = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private void openTrackedReceipt(AuthApiClient.RegistrationReceipt receipt) {
        if (receipt == null || pendingApprovalHost == null) return;
        this.registrationId = receipt.registrationId();
        this.registrationStatusToken = receipt.statusToken();
        this.trackedUsername = receipt.username() == null ? "" : receipt.username();
        this.trackedFullName = receipt.fullName() == null ? "" : receipt.fullName();
        this.trackedEmail = receipt.email() == null ? "" : receipt.email();
        this.trackedRequestedRole = receipt.requestedRole() == null ? "" : receipt.requestedRole();
        this.submittedAtDisplay = receipt.submittedAt() == null ? "" : receipt.submittedAt();
        this.adminAlertsDispatched = receipt.adminAlertsDispatched();

        String status = receipt.status() == null ? "PENDING_ADMIN_APPROVAL" : receipt.status().trim().toUpperCase(java.util.Locale.ROOT);
        AdminReviewTrackerPane.ReviewState initialState = switch (status) {
            case "APPROVED" -> AdminReviewTrackerPane.ReviewState.APPROVED;
            case "REJECTED", "EXPIRED" -> AdminReviewTrackerPane.ReviewState.REJECTED;
            default -> AdminReviewTrackerPane.ReviewState.PENDING;
        };
        renderRegistrationTracker(
                initialState,
                trackedRequestedRole,
                "Password + Authenticator MFA",
                receipt.rejectionReason() == null ? "" : receipt.rejectionReason(),
                receipt.reviewedAt() == null ? "" : receipt.reviewedAt(),
                adminAlertsDispatched,
                initialState == AdminReviewTrackerPane.ReviewState.PENDING
                        ? "Syncing latest Administrator decision..."
                        : (initialState == AdminReviewTrackerPane.ReviewState.APPROVED
                            ? "✓ Account approved! Click 'Proceed to Sign In →' to access your workspace."
                            : "Review complete. Return or register again with corrected details.")
        );
        Auth3dMotionSupport.transitionPanels(registrationFormBox, pendingApprovalHost);
        if (initialState == AdminReviewTrackerPane.ReviewState.PENDING
                && registrationStatusToken != null && !registrationStatusToken.isBlank()) {
            pollApprovalStatusOnce(false);
            startApprovalPoller();
        }
    }

    @Override
    public void onScreenHidden() {
        UiTaskExecutor.cancel("registration-company-init");
        UiTaskExecutor.cancel("registration-company-verify");
        stopApprovalPoller();
    }

    private void showPendingApprovalTracker() {
        if (pendingApprovalHost == null) return;
        renderRegistrationTracker(
                AdminReviewTrackerPane.ReviewState.PENDING,
                registrationRole == null ? trackedRequestedRole : registrationRole.displayName(),
                "Password + Authenticator MFA",
                "",
                "",
                adminAlertsDispatched,
                "Auto-checking Administrator decision every 10 seconds..."
        );
        Auth3dMotionSupport.transitionPanels(registrationFormBox, pendingApprovalHost);
        startApprovalPoller();
    }

    private void renderRegistrationTracker(
            AdminReviewTrackerPane.ReviewState state,
            String assignedRole,
            String mfaRequirement,
            String rejectionReason,
            String reviewedAt,
            boolean dispatched,
            String syncNote
    ) {
        this.currentTrackerState = state;
        String applicantName = !trackedFullName.isBlank() ? trackedFullName : (pending != null ? pending.getFullName() : "");
        String username = !trackedUsername.isBlank() ? trackedUsername : (pending != null ? pending.getUsername() : "");
        String roleText = (assignedRole != null && !assignedRole.isBlank())
                ? assignedRole
                : (!trackedRequestedRole.isBlank() ? trackedRequestedRole
                : (registrationRole != null ? registrationRole.displayName() : "Assigned on approval"));
        String emailText = !trackedEmail.isBlank() ? trackedEmail : (pending != null ? pending.getEmail() : "");

        String badge = switch (state) {
            case PENDING -> "AWAITING ADMIN REVIEW";
            case APPROVED -> "APPROVED & ACTIVATED";
            case REJECTED -> "REQUEST NOT APPROVED";
        };
        String title = switch (state) {
            case PENDING -> "Administrator Review in Progress";
            case APPROVED -> "Your Account Is Approved!";
            case REJECTED -> "Registration Request Declined";
        };
        String subtitle = switch (state) {
            case PENDING -> dispatched
                    ? "Your Company Administrator has been alerted via Email / WhatsApp with a one-click approval link and is reviewing your account."
                    : "Your verified registration is queued in Administration → Registration Approvals for Company Administrator review.";
            case APPROVED -> "An Administrator approved your account. You can sign in immediately with your username and security verification.";
            case REJECTED -> (rejectionReason == null || rejectionReason.isBlank())
                    ? "Your registration request was not approved by the Company Administrator."
                    : "Administrator remarks: " + rejectionReason.trim();
        };

        AdminReviewTrackerPane.ReviewState step4State = switch (state) {
            case PENDING -> AdminReviewTrackerPane.ReviewState.PENDING;
            case APPROVED -> AdminReviewTrackerPane.ReviewState.APPROVED;
            case REJECTED -> AdminReviewTrackerPane.ReviewState.REJECTED;
        };
        String step4Detail = switch (state) {
            case PENDING -> dispatched
                    ? "Review request sent via Email / WhatsApp. Waiting for Admin action..."
                    : "Awaiting Admin decision inside Registration Approvals.";
            case APPROVED -> "Approved with role " + roleText + (reviewedAt == null || reviewedAt.isBlank() ? "." : " at " + reviewedAt + ".");
            case REJECTED -> "Declined" + (reviewedAt == null || reviewedAt.isBlank() ? "." : " at " + reviewedAt + ".");
        };

        var stages = java.util.List.of(
                new AdminReviewTrackerPane.TrackerStage("1. Account Details & Password Secured", "Requested Role: " + roleText, AdminReviewTrackerPane.ReviewState.APPROVED),
                new AdminReviewTrackerPane.TrackerStage("2. Email OTP Verification", "Verified " + emailText, AdminReviewTrackerPane.ReviewState.APPROVED),
                new AdminReviewTrackerPane.TrackerStage("3. Google / Microsoft Authenticator MFA", "Enrollment verified and bound", AdminReviewTrackerPane.ReviewState.APPROVED),
                new AdminReviewTrackerPane.TrackerStage("4. Company Administrator Review", step4Detail, step4State)
        );

        var details = new java.util.ArrayList<AdminReviewTrackerPane.DetailRow>();
        if (!applicantName.isBlank()) details.add(new AdminReviewTrackerPane.DetailRow("Applicant Name:", applicantName));
        if (!username.isBlank()) details.add(new AdminReviewTrackerPane.DetailRow("Username:", username));
        if (!trackedCompanyName.isBlank() || !trackedCompanyCode.isBlank()) {
            String compDisplay = !trackedCompanyName.isBlank()
                    ? trackedCompanyName + (trackedCompanyCode.isBlank() ? "" : " (" + trackedCompanyCode + ")")
                    : trackedCompanyCode;
            details.add(new AdminReviewTrackerPane.DetailRow("Company:", compDisplay));
        }
        details.add(new AdminReviewTrackerPane.DetailRow("Role:", roleText));
        if (state == AdminReviewTrackerPane.ReviewState.APPROVED && mfaRequirement != null && !mfaRequirement.isBlank()) {
            details.add(new AdminReviewTrackerPane.DetailRow("Sign-In Mode:", mfaRequirement));
        }
        if (registrationId != null) {
            details.add(new AdminReviewTrackerPane.DetailRow("Request ID:", "#" + registrationId));
        }
        if (submittedAtDisplay != null && !submittedAtDisplay.isBlank()) {
            details.add(new AdminReviewTrackerPane.DetailRow("Submitted At:", submittedAtDisplay));
        }
        String adminAlertSummary = dispatched
                ? (!trackedNotifiedAdmins.isBlank() ? "Sent to " + trackedNotifiedAdmins : "Email / WhatsApp approval link sent")
                : (!trackedNotifiedAdmins.isBlank() ? "Queued for " + trackedNotifiedAdmins : "Queued in Desktop Registration Approvals");
        details.add(new AdminReviewTrackerPane.DetailRow("Admin Alert:", adminAlertSummary));

        pendingReviewTracker.render(new AdminReviewTrackerPane.TrackerViewState(
                state,
                badge,
                title,
                subtitle,
                syncNote,
                stages,
                details,
                "Proceed to Sign In →",
                state == AdminReviewTrackerPane.ReviewState.APPROVED,
                "Check Status Now",
                state == AdminReviewTrackerPane.ReviewState.REJECTED ? "Start New Registration" : "Back to Login"
        ));
    }

    private void pollApprovalStatusOnce(boolean manual) {
        if (registrationId == null || registrationStatusToken == null || registrationStatusToken.isBlank()) {
            if (manual) {
                message("Status check token unavailable; return to Login or ask your Administrator to review.", true);
            }
            return;
        }
        if (manual) {
            pendingReviewTracker.setCheckBusy(true, "Checking with server for latest Administrator decision...");
        }
        UiTaskExecutor.submitLatest(
                "registration-status-poll",
                () -> users.getRegistrationStatus(registrationId, registrationStatusToken),
                resp -> {
                    pendingReviewTracker.setCheckBusy(false, null);
                    handleRegistrationStatusResponse(resp, manual);
                },
                err -> pendingReviewTracker.setCheckBusy(false, "Unable to reach server; waiting to retry...")
        );
    }

    private void handleRegistrationStatusResponse(AuthApiClient.RegistrationStatusResponse resp, boolean manual) {
        if (resp == null || !resp.found()) {
            if (manual) {
                renderRegistrationTracker(
                        AdminReviewTrackerPane.ReviewState.PENDING,
                        registrationRole == null ? trackedRequestedRole : registrationRole.displayName(),
                        "Password + Authenticator MFA",
                        "",
                        "",
                        adminAlertsDispatched,
                        "Could not verify latest status right now; will retry automatically."
                );
            }
            return;
        }
        if (resp.fullName() != null && !resp.fullName().isBlank()) trackedFullName = resp.fullName();
        if (resp.username() != null && !resp.username().isBlank()) trackedUsername = resp.username();
        if (resp.requestedRole() != null && !resp.requestedRole().isBlank()) trackedRequestedRole = resp.requestedRole();
        if (resp.companyName() != null && !resp.companyName().isBlank()) trackedCompanyName = resp.companyName();
        if (resp.companyCode() != null && !resp.companyCode().isBlank()) trackedCompanyCode = resp.companyCode();
        if (resp.notifiedAdmins() != null && !resp.notifiedAdmins().isBlank()) trackedNotifiedAdmins = resp.notifiedAdmins();
        if (resp.submittedAt() != null && !resp.submittedAt().isBlank()) submittedAtDisplay = resp.submittedAt();
        String normStatus = resp.status() == null ? "PENDING_ADMIN_APPROVAL" : resp.status().trim().toUpperCase(java.util.Locale.ROOT);
        if (registrationId != null && registrationStatusToken != null && !registrationStatusToken.isBlank()) {
            savePendingRegistrationReceipt(new AuthApiClient.RegistrationReceipt(
                    registrationId, normStatus, registrationStatusToken,
                    trackedUsername, trackedFullName, trackedEmail,
                    resp.assignedRole() != null && !resp.assignedRole().isBlank() ? resp.assignedRole() : trackedRequestedRole,
                    resp.rejectionReason() == null ? "" : resp.rejectionReason(),
                    submittedAtDisplay == null ? "" : submittedAtDisplay,
                    resp.reviewedAt() == null ? "" : resp.reviewedAt(),
                    resp.adminAlertsDispatched()
            ));
        }
        if ("APPROVED".equals(normStatus)) {
            stopApprovalPoller();
            renderRegistrationTracker(
                    AdminReviewTrackerPane.ReviewState.APPROVED,
                    resp.assignedRole(),
                    resp.mfaRequirement(),
                    "",
                    resp.reviewedAt(),
                    resp.adminAlertsDispatched(),
                    "✓ Approved! Click 'Proceed to Sign In →' to access your workspace."
            );
            return;
        }
        if ("REJECTED".equals(normStatus) || "EXPIRED".equals(normStatus)) {
            stopApprovalPoller();
            renderRegistrationTracker(
                    AdminReviewTrackerPane.ReviewState.REJECTED,
                    resp.requestedRole(),
                    "",
                    resp.rejectionReason(),
                    resp.reviewedAt(),
                    resp.adminAlertsDispatched(),
                    "Request closed. Return to Login or contact your Company Administrator."
            );
            return;
        }
        renderRegistrationTracker(
                AdminReviewTrackerPane.ReviewState.PENDING,
                resp.requestedRole(),
                "Password + Authenticator MFA",
                "",
                "",
                resp.adminAlertsDispatched(),
                "Still awaiting Administrator review • Last checked " + BusinessClock.formatTime(java.time.Instant.now())
        );
    }

    private synchronized void startApprovalPoller() {
        stopApprovalPoller();
        if (registrationId == null || registrationStatusToken == null || registrationStatusToken.isBlank()) return;
        pollingApproval = true;
        approvalPollerThread = Thread.ofVirtual().name("registration-approval-poller").start(() -> {
            int checks = 0;
            while (pollingApproval && checks < 120) {
                try {
                    Thread.sleep(10_000L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (!pollingApproval) break;
                try {
                    var resp = users.getRegistrationStatus(registrationId, registrationStatusToken);
                    if (resp != null && resp.found()) {
                        javafx.application.Platform.runLater(() -> handleRegistrationStatusResponse(resp, false));
                        String st = resp.status() == null ? "" : resp.status().trim().toUpperCase(java.util.Locale.ROOT);
                        if ("APPROVED".equals(st) || "REJECTED".equals(st) || "EXPIRED".equals(st)) {
                            break;
                        }
                    }
                } catch (Exception ignored) {}
                checks++;
            }
            pollingApproval = false;
        });
    }

    private synchronized void stopApprovalPoller() {
        pollingApproval = false;
        if (approvalPollerThread != null) {
            approvalPollerThread.interrupt();
            approvalPollerThread = null;
        }
        pendingReviewTracker.stopAnimations();
    }
}
