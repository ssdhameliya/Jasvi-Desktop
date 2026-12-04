package org.example.server.admin;
import java.util.List;
public final class AdminDtos { private AdminDtos(){}
 public record UserDto(int id,String username,String fullName,String email,String phone,String role,String department,String accessLevel,String branch,boolean active,boolean locked,boolean mfaEnabled,String lastLogin,long rowVersion,String mfaStatus){
     public UserDto(int id,String username,String fullName,String email,String phone,String role,String department,String accessLevel,String branch,boolean active,boolean locked,boolean mfaEnabled,String lastLogin,long rowVersion){
         this(id,username,fullName,email,phone,role,department,accessLevel,branch,active,locked,mfaEnabled,lastLogin,rowVersion,mfaEnabled?"ACTIVE":"DISABLED");
     }
 }
 public record UserSaveRequest(Integer id,String username,String password,String fullName,String email,String phone,String role,String department,String accessLevel,String branch,boolean active,boolean locked,boolean mfaEnabled,long rowVersion){}
 public record RoleDto(int id,String code,String displayName,String description,boolean active,long userCount){}
 public record RoleSaveRequest(Integer id,String name,String description,boolean active){}
 public record RegistrationRoleDto(String code,String displayName){}
 public record RegistrationRoleSaveRequest(String role){}
 public record PermissionDto(long id,String module,String action,String description,boolean allowed){}
 public record PermissionSave(long id,boolean allowed){}
 public record PermissionSetDto(long rowVersion,List<PermissionDto> permissions){}
 public record PermissionSaveRequest(String role,List<PermissionSave> permissions,long rowVersion){}
 public record PasswordRequest(String password){}
 public record LockRequest(boolean locked){}
 public record MfaState(boolean required,String status,String message){}
 public record AuditRequest(int userId,String action,String detail){}
 public record RegistrationRequestDto(long id,String username,String fullName,String email,String requestedRole,boolean emailVerified,boolean mfaVerified,String status,String requestedAt,String reviewedBy,String reviewedAt,String rejectionReason,long rowVersion,String companyName,String companyCode,String machineId,String notifiedAdmins){
     public RegistrationRequestDto(long id,String username,String fullName,String email,String requestedRole,boolean emailVerified,boolean mfaVerified,String status,String requestedAt,String reviewedBy,String reviewedAt,String rejectionReason,long rowVersion){
         this(id,username,fullName,email,requestedRole,emailVerified,mfaVerified,status,requestedAt,reviewedBy,reviewedAt,rejectionReason,rowVersion,"","","","");
     }
 }
 public record RegistrationDecisionRequest(String role,String reason,long rowVersion){}
 public record ServerLogEntry(String time,String level,String thread,String logger,String message,String stackTrace){}
 public record Ok(boolean success,String message){}
}
