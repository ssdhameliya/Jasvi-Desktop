package org.example.controller;

import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import org.example.api.admin.AdminApiClient;
import org.example.navigation.ScreenLifecycle;
import org.example.util.*;

import java.util.List;

public class RegistrationApprovalsController implements ScreenLifecycle {
    @FXML private StackPane pageIcon;
    @FXML private StackPane kpiPendingIcon, kpiVerifiedIcon;
    @FXML private Label lblPending,lblVerified,lblMessage;
    @FXML private TableView<Row> table;
    @FXML private TableColumn<Row,String> colCompany,colUser,colEmail,colRole,colEmailVerified,colMfa,colMachineId,colNotifiedAdmins,colRequested,colStatus;
    @FXML private ComboBox<String> cmbCompanyFilter;
    @FXML private ComboBox<AdminApiClient.RoleDto> cmbRole;
    @FXML private Button btnRefresh,btnApprove,btnReject;

    private final AdminApiClient api=new AdminApiClient();
    private final ObservableList<Row> rows=FXCollections.observableArrayList();
    private final javafx.collections.transformation.FilteredList<Row> filteredRows=new javafx.collections.transformation.FilteredList<>(rows, r->true);

    @FXML public void initialize(){
        if(pageIcon!=null)pageIcon.getChildren().setAll(IconFactory.icon("security",24));
        if(kpiPendingIcon!=null)kpiPendingIcon.getChildren().setAll(IconFactory.icon("pending",20));
        if(kpiVerifiedIcon!=null)kpiVerifiedIcon.getChildren().setAll(IconFactory.icon("complete",20));
        if(colCompany!=null)colCompany.setCellValueFactory(v->v.getValue().company);
        colUser.setCellValueFactory(v->v.getValue().user);
        colEmail.setCellValueFactory(v->v.getValue().email);
        colRole.setCellValueFactory(v->v.getValue().role);
        colEmailVerified.setCellValueFactory(v->v.getValue().emailVerified);
        colMfa.setCellValueFactory(v->v.getValue().mfa);
        if(colMachineId!=null)colMachineId.setCellValueFactory(v->v.getValue().machineId);
        if(colNotifiedAdmins!=null)colNotifiedAdmins.setCellValueFactory(v->v.getValue().notifiedAdmins);
        colRequested.setCellValueFactory(v->v.getValue().requested);
        colStatus.setCellValueFactory(v->v.getValue().status);
        colEmailVerified.setCellFactory(c->SemanticTableCells.status("status"));
        colMfa.setCellFactory(c->SemanticTableCells.status("status"));
        colStatus.setCellFactory(c->SemanticTableCells.status("status"));
        if(cmbCompanyFilter!=null){
            cmbCompanyFilter.getItems().setAll("All Companies");
            cmbCompanyFilter.setValue("All Companies");
            cmbCompanyFilter.valueProperty().addListener((obs,o,n)->applyCompanyFilter(n));
        }
        table.setItems(filteredRows);
        DynamicTableLayoutManager.install(table);
        UiActionIcons.apply(btnRefresh,"refresh","Refresh pending registrations");
        UiActionIcons.apply(btnApprove,"complete","Approve selected registration");
        UiActionIcons.apply(btnReject,"delete","Reject selected registration");
        refresh();
    }

    private void applyCompanyFilter(String selectedCompany){
        if(selectedCompany==null||selectedCompany.isBlank()||"All Companies".equals(selectedCompany)){
            filteredRows.setPredicate(r->true);
        }else{
            filteredRows.setPredicate(r->selectedCompany.equals(r.company.get()));
        }
    }

    @FXML private void refresh(){
        AdminApiClient.RoleDto selected=cmbRole.getValue();
        String selectedCompany=cmbCompanyFilter==null?null:cmbCompanyFilter.getValue();
        if(btnRefresh!=null)btnRefresh.setDisable(true);
        UiTaskExecutor.submitLatest("registration-approvals-refresh",
                ()->new ApprovalSnapshot(api.registrations(),api.roles()),
                snapshot->{
                    rows.setAll(snapshot.pending().stream().map(Row::new).toList());
                    if(cmbCompanyFilter!=null){
                        java.util.LinkedHashSet<String> companyOptions=new java.util.LinkedHashSet<>();
                        companyOptions.add("All Companies");
                        for(Row row:rows){
                            if(row.company.get()!=null&&!row.company.get().isBlank())companyOptions.add(row.company.get());
                        }
                        cmbCompanyFilter.getItems().setAll(companyOptions);
                        if(selectedCompany!=null&&companyOptions.contains(selectedCompany))cmbCompanyFilter.setValue(selectedCompany);
                        else cmbCompanyFilter.setValue("All Companies");
                    }
                    var roles=snapshot.roles().stream().filter(r->r.active()&&!"ADMIN".equalsIgnoreCase(r.code())).toList();
                    cmbRole.getItems().setAll(roles);
                    if(selected!=null&&roles.stream().anyMatch(r->r.code().equalsIgnoreCase(selected.code())))
                        cmbRole.getSelectionModel().select(roles.stream().filter(r->r.code().equalsIgnoreCase(selected.code())).findFirst().orElse(null));
                    lblPending.setText(String.valueOf(rows.size()));
                    lblVerified.setText(String.valueOf(rows.stream().filter(r->"Verified".equals(r.mfa.get())).count()));
                    if(btnRefresh!=null)btnRefresh.setDisable(false);
                    message("Pending registration queue refreshed.",false);
                },
                failure->{if(btnRefresh!=null)btnRefresh.setDisable(false);message(failure.getMessage(),true);});
    }

    @FXML private void approve(){
        Row r=table.getSelectionModel().getSelectedItem();
        if(r==null){message("Select a pending registration first.",true);return;}
        AdminApiClient.RoleDto role=cmbRole.getValue();
        String code=role==null?r.source.requestedRole():role.code();
        if("ADMIN".equalsIgnoreCase(code)){message("Administrator accounts cannot be approved from self-registration.",true);return;}
        var confirm=new OwnedAlert(Alert.AlertType.CONFIRMATION,"Approve "+r.source.fullName()+" as "+code+"?",ButtonType.YES,ButtonType.NO);
        if(confirm.showAndWait().orElse(ButtonType.NO)!=ButtonType.YES)return;
        message("Approving registration...",false);
        UiTaskExecutor.submitAction("registration-approve", () -> {
            api.approveRegistration(r.source.id(),code,r.source.rowVersion());
            return true;
        }, success -> {
            refresh();
            message("Registration approved. The user may now sign in with password + authenticator.",false);
        }, e -> message(e.getMessage() == null ? "Unable to approve registration" : e.getMessage(), true));
    }

    @FXML private void reject(){
        Row r=table.getSelectionModel().getSelectedItem();
        if(r==null){message("Select a pending registration first.",true);return;}
        OwnedTextInputDialog dialog=new OwnedTextInputDialog("");
        dialog.setTitle("Reject Registration");
        dialog.setHeaderText("Reason for rejecting "+r.source.fullName());
        String reason=dialog.showAndWait().orElse(null);
        if(reason==null)return;
        message("Rejecting registration...",false);
        UiTaskExecutor.submitAction("registration-reject", () -> {
            api.rejectRegistration(r.source.id(),reason,r.source.rowVersion());
            return true;
        }, success -> {
            refresh();
            message("Registration rejected.",false);
        }, e -> message(e.getMessage() == null ? "Unable to reject registration" : e.getMessage(), true));
    }

    @FXML private void back(){DashboardController.navigateFromChildPage("User Access & Permissions","/fxml/pages/UserAccess.fxml");}
    @Override public void onScreenHidden(){UiTaskExecutor.cancel("registration-approvals-refresh");}

    private void message(String text,boolean error){lblMessage.setText(text==null?"":text);lblMessage.getStyleClass().removeAll("message-error","message-success");lblMessage.getStyleClass().add(error?"message-error":"message-success");}
    private record ApprovalSnapshot(List<AdminApiClient.RegistrationRequestDto> pending,List<AdminApiClient.RoleDto> roles){}
    public static final class Row{
        final AdminApiClient.RegistrationRequestDto source;
        final StringProperty company,user,email,role,emailVerified,mfa,machineId,notifiedAdmins,requested,status;
        Row(AdminApiClient.RegistrationRequestDto d){
            source=d;
            String compName=d.companyName()==null?"":d.companyName().trim();
            String compCode=d.companyCode()==null?"":d.companyCode().trim();
            String compDisplay=!compName.isBlank()
                    ?(compCode.isBlank()?compName:compName+" ("+compCode+")")
                    :(compCode.isBlank()?"Unscoped / Default":compCode);
            String mach=d.machineId()==null?"":d.machineId().trim();
            if(mach.length()==16){
                mach=mach.substring(0,4)+"-"+mach.substring(4,8)+"-"+mach.substring(8,12)+"-"+mach.substring(12,16);
            }else if(mach.isBlank()){
                mach="-";
            }
            String notified=d.notifiedAdmins()==null||d.notifiedAdmins().isBlank()?"Admin Queue":d.notifiedAdmins().trim();
            company=new SimpleStringProperty(compDisplay);
            user=new SimpleStringProperty(d.fullName()+" ("+d.username()+")");
            email=new SimpleStringProperty(d.email());
            role=new SimpleStringProperty(d.requestedRole());
            emailVerified=new SimpleStringProperty(d.emailVerified()?"Verified":"Pending");
            mfa=new SimpleStringProperty(d.mfaVerified()?"Verified":"Pending");
            machineId=new SimpleStringProperty(mach);
            notifiedAdmins=new SimpleStringProperty(notified);
            requested=new SimpleStringProperty(d.requestedAt());
            status=new SimpleStringProperty(d.status());
        }
    }
}
