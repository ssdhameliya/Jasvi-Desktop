package org.example.server.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration publicShowcase = new CorsConfiguration();
        publicShowcase.setAllowedOriginPatterns(List.of(
                "https://web-uat.jasviindustries.in",
                "https://jasviindustries.in",
                "https://www.jasviindustries.in",
                "http://localhost:*",
                "http://127.0.0.1:*"
        ));
        publicShowcase.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        publicShowcase.setAllowedHeaders(List.of("Content-Type", "Accept", "Origin"));
        publicShowcase.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/public/showcase/**", publicShowcase);
        source.registerCorsConfiguration("/api/public/enquiry-view", publicShowcase);
        source.registerCorsConfiguration("/api/public/enquiry-view/**", publicShowcase);
        return source;
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain securityFilterChain(HttpSecurity http, BearerTokenAuthenticationFilter bearerFilter)
            throws Exception {
        http.cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers
                        .referrerPolicy(ref -> ref.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                        .requestMatchers("/error", "/", "/gateway", "/api/runtime/health", "/api/sync/v1/health",
                                "/api/updates/**", "/api/auth/health", "/api/auth/login",
                                "/api/auth/login/mfa/enrollment", "/api/auth/login/mfa/complete",
                                "/api/auth/login/mfa/resend", "/api/auth/login/mfa/recovery/request",
                                "/api/auth/login/mfa/recovery/complete", "/api/setup/bootstrap", "/api/setup/workspace", "/api/setup/status",
                                "/api/auth/login-roles", "/api/auth/registration-roles",
                                "/api/auth/registration/captcha", "/api/auth/password-reset/captcha", "/api/auth/captcha", "/api/auth/registration/request",
                                "/api/auth/registration/email/verify", "/api/auth/registration/mfa/complete",
                                "/api/auth/registration/status",
                                "/api/auth/registration/review", "/api/auth/registration/review/**",
                                "/api/auth/password-reset/request", "/api/auth/password-reset/complete",
                                "/payment-status", "/payment-status/**", "/api/public/showcase/**", "/api/public/enquiry-view", "/api/public/enquiry-view/**", "/public/enquiry-view", "/public/enquiry-view/**", "/public/payment-status", "/public/payment-status/**", "/api/public/payment-status", "/api/public/payment-status/**", "/api/license/status", "/api/license/upi-payload",
                                "/api/license/upi-qr-image", "/api/license/activate", "/api/license/catalog",
                                "/api/license/self-register", "/api/license/check-lead", "/api/license/cloud-refresh",
                                "/api/license/recovery-policy", "/api/license/owner-recovery",
                                "/api/license/heartbeat", "/api/license/bootstrap-notice", "/api/license/super/kick-client",
                                "/api/security/emergency/action", "/api/security/emergency/status", "/api/auth/account-status")
                        .permitAll()
                        .requestMatchers("/api/license/super/**", "/api/license/registry/**").hasAuthority("ROLE_SUPER_ADMIN")
                        .requestMatchers("/api/remote-access/**").hasAnyAuthority("ROLE_SUPER_ADMIN", "ROLE_ADMIN")
                        .requestMatchers(HttpMethod.GET,
                                "/api/authority/resources/BUSINESS_ASSET/application.markImagePath",
                                "/api/authority/resources/BUSINESS_ASSET/application.brandImagePath",
                                "/api/authority/resources/BUSINESS_ASSET/application.backgroundImagePath",
                                "/api/authority/resources/BUSINESS_ASSET/company.logoPath",
                                "/api/authority/resources/BUSINESS_ASSET/application.mark",
                                "/api/authority/resources/BUSINESS_ASSET/application.banner",
                                "/api/authority/resources/BUSINESS_ASSET/application.background",
                                "/api/authority/resources/BUSINESS_ASSET/invoice.header.logo")
                        .permitAll()
                        .requestMatchers("/api/auth/effective-permissions", "/api/auth/session",
                                "/api/sync/v1/**", "/api/chat/**")
                        .authenticated()
                        .requestMatchers("/api/admin/showcase/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "SETTINGS.EDIT")
                        .requestMatchers("/api/admin/diagnostics/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "SYSTEM.VIEW")
                        .requestMatchers(HttpMethod.GET, "/api/admin/users/**", "/api/admin/roles",
                                "/api/admin/permissions", "/api/admin/permissions/set")
                        .hasAnyAuthority("ROLE_ADMIN", "USERS.VIEW", "USERS.MANAGE_PERMISSIONS")
                        .requestMatchers(HttpMethod.GET, "/api/admin/registration-role", "/api/admin/registrations/**")
                        .hasAnyAuthority("ROLE_ADMIN", "USERS.MANAGE_ROLES")
                        .requestMatchers(HttpMethod.PUT, "/api/admin/registration-role")
                        .hasAnyAuthority("ROLE_ADMIN", "USERS.MANAGE_ROLES")
                        .requestMatchers(HttpMethod.POST, "/api/admin/registrations/**")
                        .hasAnyAuthority("ROLE_ADMIN", "USERS.MANAGE_ROLES")
                        .requestMatchers(HttpMethod.POST, "/api/admin/users")
                        .hasAnyAuthority("ROLE_ADMIN", "USERS.CREATE")
                        .requestMatchers(HttpMethod.PUT, "/api/admin/users/**")
                        .hasAnyAuthority("ROLE_ADMIN", "USERS.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/admin/users/**")
                        .hasAnyAuthority("ROLE_ADMIN", "USERS.DELETE")
                        .requestMatchers(HttpMethod.POST, "/api/admin/users/*/password", "/api/admin/users/*/lock",
                                "/api/admin/users/*/mfa/reset", "/api/admin/audit")
                        .hasAnyAuthority("ROLE_ADMIN", "USERS.EDIT")
                        .requestMatchers(HttpMethod.PUT, "/api/admin/permissions")
                        .hasAnyAuthority("ROLE_ADMIN", "USERS.MANAGE_PERMISSIONS")
                        .requestMatchers("/api/auth/register").hasAnyAuthority("ROLE_ADMIN", "USERS.CREATE")
                        .requestMatchers("/api/operations/sales/approve", "/api/operations/sales/reject")
                        .hasAnyAuthority("ROLE_ADMIN", "SALES.APPROVE")
                        .requestMatchers("/api/operations/purchases/approve", "/api/operations/purchases/reject")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE.APPROVE")
                        .requestMatchers(HttpMethod.GET, "/api/operations/sales/**")
                        .hasAnyAuthority("ROLE_ADMIN", "SALES.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/operations/sales/**")
                        .hasAnyAuthority("ROLE_ADMIN", "SALES.CREATE", "SALES.EDIT")
                        .requestMatchers(HttpMethod.PUT, "/api/operations/sales/**")
                        .hasAnyAuthority("ROLE_ADMIN", "SALES.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/operations/sales/**")
                        .hasAnyAuthority("ROLE_ADMIN", "SALES.DELETE")
                        .requestMatchers(HttpMethod.GET, "/api/operations/purchases/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/operations/purchases/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE.CREATE", "PURCHASE.EDIT")
                        .requestMatchers(HttpMethod.PUT, "/api/operations/purchases/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/operations/purchases/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE.DELETE")
                        .requestMatchers(HttpMethod.GET, "/api/operations/finance/**")
                        .hasAnyAuthority("ROLE_ADMIN", "BANK_EXPENSE.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/operations/finance/**")
                        .hasAnyAuthority("ROLE_ADMIN", "BANK_EXPENSE.CREATE")
                        .requestMatchers(HttpMethod.PUT, "/api/operations/finance/**")
                        .hasAnyAuthority("ROLE_ADMIN", "BANK_EXPENSE.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/operations/finance/**")
                        .hasAnyAuthority("ROLE_ADMIN", "BANK_EXPENSE.DELETE")
                        .requestMatchers(HttpMethod.GET, "/api/purchase-recon/suppliers/**")
                        .hasAnyAuthority("ROLE_ADMIN", "RECON_SUPPLIER.VIEW", "PURCHASE_RECON.VIEW",
                                "PURCHASE_RECON.CREATE", "PURCHASE_RECON.EDIT", "PURCHASE_RECON.IMPORT")
                        .requestMatchers(HttpMethod.POST, "/api/purchase-recon/suppliers")
                        .hasAnyAuthority("ROLE_ADMIN", "RECON_SUPPLIER.CREATE")
                        .requestMatchers(HttpMethod.PUT, "/api/purchase-recon/suppliers/**")
                        .hasAnyAuthority("ROLE_ADMIN", "RECON_SUPPLIER.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/purchase-recon/suppliers/**")
                        .hasAnyAuthority("ROLE_ADMIN", "RECON_SUPPLIER.DELETE")
                        .requestMatchers(HttpMethod.GET, "/api/purchase-recon/records/**",
                                "/api/purchase-recon/metrics")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE_RECON.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/purchase-recon/records")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE_RECON.CREATE")
                        .requestMatchers(HttpMethod.PUT, "/api/purchase-recon/records/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE_RECON.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/purchase-recon/records/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE_RECON.DELETE")
                        .requestMatchers(HttpMethod.POST, "/api/purchase-recon/imports")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE_RECON.IMPORT")
                        .requestMatchers(HttpMethod.GET, "/api/support/documents/PURCHASE_RECON/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE_RECON.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/support/documents/PURCHASE_RECON/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE_RECON.EDIT")
                        .requestMatchers(HttpMethod.PUT, "/api/support/documents/PURCHASE_RECON/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE_RECON.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/support/documents/PURCHASE_RECON/**")
                        .hasAnyAuthority("ROLE_ADMIN", "PURCHASE_RECON.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/bank-statements/imports/**")
                        .hasAnyAuthority("ROLE_ADMIN", "BANK_EXPENSE.DELETE")
                        .requestMatchers("/api/bank-statements/**", "/api/reconciliation/**")
                        .hasAnyAuthority("ROLE_ADMIN", "BANK_EXPENSE.RECONCILE")
                        .requestMatchers("/api/tally-automation/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "TALLY.VIEW")
                        .requestMatchers(HttpMethod.GET, "/api/accounting/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "GENERAL_LEDGER.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/accounting/accounts")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "GENERAL_LEDGER.CREATE_ACCOUNT")
                        .requestMatchers(HttpMethod.PUT, "/api/accounting/accounts/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "GENERAL_LEDGER.EDIT_ACCOUNT")
                        .requestMatchers(HttpMethod.POST, "/api/accounting/journal-entries/*/post")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "GENERAL_LEDGER.POST_JOURNAL")
                        .requestMatchers(HttpMethod.POST, "/api/accounting/journal-entries/*/reverse")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "GENERAL_LEDGER.REVERSE_JOURNAL")
                        .requestMatchers(HttpMethod.POST, "/api/accounting/journal-entries")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "GENERAL_LEDGER.CREATE_JOURNAL")
                        .requestMatchers(HttpMethod.PUT, "/api/accounting/period-lock")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "GENERAL_LEDGER.LOCK_PERIOD")
                        .requestMatchers(HttpMethod.POST, "/api/accounting/fiscal-year-close")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "GENERAL_LEDGER.CLOSE_YEAR")
                        .requestMatchers(HttpMethod.GET, "/api/financial/aging/**", "/api/aging/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "AGING_ANALYSIS.VIEW", "GENERAL_LEDGER.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/financial/aging/remind/**", "/api/aging/remind/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "AGING_ANALYSIS.REMIND")
                        .requestMatchers(HttpMethod.GET, "/api/financial/**", "/api/financial-statements/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "FINANCIAL_STATEMENTS.VIEW", "GENERAL_LEDGER.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/gst/gstr3b/*/post-utilization")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "GST_COMPLIANCE.POST_GL", "GENERAL_LEDGER.CREATE_JOURNAL")
                        .requestMatchers(HttpMethod.GET, "/api/operations/stock/**")
                        .hasAnyAuthority("ROLE_ADMIN", "INVENTORY.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/operations/stock/**")
                        .hasAnyAuthority("ROLE_ADMIN", "INVENTORY.EDIT")
                        .requestMatchers(HttpMethod.GET, "/api/insights/dashboard")
                        .hasAnyAuthority("ROLE_ADMIN", "DASHBOARD.VIEW")
                        .requestMatchers(HttpMethod.GET, "/api/reporting/schedules/**")
                        .hasAnyAuthority("ROLE_ADMIN", "REPORTS.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/reporting/schedules")
                        .hasAnyAuthority("ROLE_ADMIN", "REPORTS.CREATE")
                        .requestMatchers(HttpMethod.POST, "/api/reporting/schedules/*/duplicate")
                        .hasAnyAuthority("ROLE_ADMIN", "REPORTS.CREATE")
                        .requestMatchers(HttpMethod.PUT, "/api/reporting/schedules/**")
                        .hasAnyAuthority("ROLE_ADMIN", "REPORTS.EDIT")
                        .requestMatchers(HttpMethod.POST, "/api/reporting/schedules/*/run",
                                "/api/reporting/schedules/*/pause", "/api/reporting/schedules/*/resume")
                        .hasAnyAuthority("ROLE_ADMIN", "REPORTS.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/reporting/schedules/**")
                        .hasAnyAuthority("ROLE_ADMIN", "REPORTS.DELETE")
                        .requestMatchers("/api/insights/reports/**", "/api/reporting/**",
                                "/api/support/business-report")
                        .hasAnyAuthority("ROLE_ADMIN", "REPORTS.VIEW")
                        .requestMatchers("/api/support/search").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/support/sales/*/duplicate")
                        .hasAnyAuthority("ROLE_ADMIN", "SALES.CREATE")
                        .requestMatchers(HttpMethod.GET, "/api/master/items/**")
                        .hasAnyAuthority("ROLE_ADMIN", "INVENTORY.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/master/items/**")
                        .hasAnyAuthority("ROLE_ADMIN", "INVENTORY.CREATE")
                        .requestMatchers(HttpMethod.PUT, "/api/master/items/**")
                        .hasAnyAuthority("ROLE_ADMIN", "INVENTORY.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/master/items/**")
                        .hasAnyAuthority("ROLE_ADMIN", "INVENTORY.DELETE")
                        .requestMatchers(HttpMethod.POST, "/api/master/lookups/**", "/api/master/categories/**")
                        .hasAnyAuthority("ROLE_ADMIN", "MASTERS.CREATE", "USERS.MANAGE_ROLES")
                        .requestMatchers(HttpMethod.PUT, "/api/master/lookups/**", "/api/master/categories/**")
                        .hasAnyAuthority("ROLE_ADMIN", "MASTERS.EDIT", "USERS.MANAGE_ROLES")
                        .requestMatchers(HttpMethod.DELETE, "/api/master/lookups/**", "/api/master/categories/**")
                        .hasAnyAuthority("ROLE_ADMIN", "MASTERS.DELETE", "USERS.MANAGE_ROLES")
                        .requestMatchers(HttpMethod.POST, "/api/authority/email/resend")
                        .hasAnyAuthority("ROLE_ADMIN", "COMMUNICATION.RESEND")
                        .requestMatchers(HttpMethod.POST, "/api/authority/email")
                        .hasAnyAuthority("ROLE_ADMIN", "COMMUNICATION.CREATE")
                        .requestMatchers(HttpMethod.GET, "/api/authority/resources/EXCEL_TEMPLATE/**")
                        .hasAnyAuthority("ROLE_ADMIN", "DOCUMENT_STUDIO.VIEW")
                        .requestMatchers(HttpMethod.PUT, "/api/authority/resources/EXCEL_TEMPLATE/**")
                        .hasAnyAuthority("ROLE_ADMIN", "DOCUMENT_STUDIO.EDIT", "DOCUMENT_STUDIO.MANAGE_TEMPLATES")
                        .requestMatchers(HttpMethod.DELETE, "/api/authority/resources/EXCEL_TEMPLATE/**")
                        .hasAnyAuthority("ROLE_ADMIN", "DOCUMENT_STUDIO.EDIT", "DOCUMENT_STUDIO.MANAGE_TEMPLATES")
                        .requestMatchers(HttpMethod.POST, "/api/authority/backups/recovery-package")
                        .hasAnyAuthority("ROLE_ADMIN", "BACKUP.EXPORT")
                        .requestMatchers(HttpMethod.GET, "/api/authority/backups/**")
                        .hasAnyAuthority("ROLE_ADMIN", "BACKUP.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/authority/backups")
                        .hasAnyAuthority("ROLE_ADMIN", "BACKUP.CREATE")
                        .requestMatchers(HttpMethod.POST, "/api/authority/backups/import")
                        .hasAnyAuthority("ROLE_ADMIN", "BACKUP.CREATE")
                        .requestMatchers(HttpMethod.POST, "/api/authority/backups/*/validate")
                        .hasAnyAuthority("ROLE_ADMIN", "BACKUP.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/authority/backups/*/restore/stage",
                                "/api/authority/backups/restore/stage")
                        .hasAnyAuthority("ROLE_ADMIN", "BACKUP.RESTORE", "BACKUP.EDIT")
                        .requestMatchers(HttpMethod.DELETE, "/api/authority/backups/**")
                        .hasAnyAuthority("ROLE_ADMIN", "BACKUP.DELETE")
                        .requestMatchers(HttpMethod.GET, "/api/support/backup/**")
                        .hasAnyAuthority("ROLE_ADMIN", "BACKUP.VIEW")
                        .requestMatchers("/api/support/backup/**").hasAnyAuthority("ROLE_ADMIN", "BACKUP.RESTORE", "BACKUP.EDIT")
                        .requestMatchers(HttpMethod.POST, "/api/support/executive-briefing/trigger")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "SETTINGS.EDIT")
                        .requestMatchers(HttpMethod.PUT, "/api/support/payments/*/email-status",
                                "/api/support/payments/*/whatsapp-status")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "SALES.VIEW", "SALES.EDIT", "PURCHASE.VIEW", "PURCHASE.EDIT")
                        .requestMatchers(HttpMethod.GET, "/api/support/settings", "/api/support/settings/**")
                        .authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/support/settings", "/api/support/settings/**")
                        .hasAnyAuthority("ROLE_ADMIN", "SETTINGS.EDIT")
                        .requestMatchers(HttpMethod.GET, "/api/authority/resources/BUSINESS_ASSET/**").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/authority/resources/BUSINESS_ASSET/**")
                        .hasAnyAuthority("ROLE_ADMIN", "SETTINGS.EDIT")
                        .requestMatchers("/api/authority/email/settings", "/api/authority/email/test")
                        .hasAuthority("ROLE_ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/authority/**").hasAuthority("ROLE_ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/authority/**").hasAuthority("ROLE_ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/enquiries/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "QUOTATION.VIEW", "SALES.VIEW", "COMMUNICATION.VIEW")
                        .requestMatchers(HttpMethod.POST, "/api/enquiries/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "QUOTATION.CREATE", "QUOTATION.EDIT", "SALES.EDIT")
                        .requestMatchers(HttpMethod.PUT, "/api/enquiries/**")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "QUOTATION.EDIT", "QUOTATION.CREATE", "SALES.EDIT")
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, error) -> {
                            Object reason = request
                                    .getAttribute(BearerTokenAuthenticationFilter.AUTH_FAILURE_ATTRIBUTE);
                            String code = reason == null ? TokenService.Status.MISSING.code() : String.valueOf(reason);
                            writeError(response, 401, code, "Authentication required");
                        })
                        .accessDeniedHandler((request, response, error) -> writeError(response, 403,
                                "AUTH_PERMISSION_DENIED", "Insufficient permission")))
                .addFilterBefore(bearerFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static void writeError(HttpServletResponse response, int status, String code, String message)
            throws java.io.IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"status\":" + status + ",\"code\":\"" + json(code)
                + "\",\"message\":\"" + json(message) + "\"}");
    }

    private static String json(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
