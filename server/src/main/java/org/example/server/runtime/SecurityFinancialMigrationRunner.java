package org.example.server.runtime;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.example.server.persistence.JpaNativeRepository;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Applies the security and financial-integrity upgrade exactly once per shared
 * PostgreSQL database. Every statement runs through the application's
 * JPA/Hibernate-owned persistence boundary in one transaction.
 */
@Component
public final class SecurityFinancialMigrationRunner implements ApplicationRunner {
    private static final List<Migration> MIGRATIONS = List.of(
            new Migration("V5_1_18__security_financial_integrity",
                    "db/migration/V5_1_18__security_financial_integrity.sql"),
            new Migration("V7_1_3__sale_gstin_details",
                    "db/migration/V7_1_3__sale_gstin_details.sql"),
            new Migration("V7_1_5__multiple_sales_charges",
                    "db/migration/V7_1_5__multiple_sales_charges.sql"),
            new Migration("V7_1_6__delivery_flag_and_notification_category",
                    "db/migration/V7_1_6__delivery_flag_and_notification_category.sql"),
            new Migration("V7_1_7__release_schema_repair",
                    "db/migration/V7_1_7__release_schema_repair.sql"),
            new Migration("V7_1_8__remove_po_date_format_master",
                    "db/migration/V7_1_8__remove_po_date_format_master.sql"),
            new Migration("V7_1_8_1__remove_legacy_auto_po_order",
                    "db/migration/V7_1_8_1__remove_legacy_auto_po_order.sql"),
            new Migration("V7_1_8_2__enforce_customer_po_reference",
                    "db/migration/V7_1_8_2__enforce_customer_po_reference.sql"),
            new Migration("V7_3_2__reminder_reliability",
                    "db/migration/V7_3_2__reminder_reliability.sql"),
            new Migration("V7_3_2_1__permission_catalog_alignment",
                    "db/migration/V7_3_2_1__permission_catalog_alignment.sql"),
            new Migration("V7_3_17__purchase_inventory_lifecycle",
                    "db/migration/V7_3_17__purchase_inventory_lifecycle.sql"),
            new Migration("V7_3_17_1__canonical_login_timestamp",
                    "db/migration/V7_3_17_1__canonical_login_timestamp.sql"),
            new Migration("V7_3_18__purchase_invoice_format",
                    "db/migration/V7_3_18__purchase_invoice_format.sql"),
            new Migration("V7_30_28__central_reference_and_quotation_attachment",
                    "db/migration/V7_30_28__central_reference_and_quotation_attachment.sql"),
            new Migration("V7_30_29__return_refunds_and_reference_cleanup",
                    "db/migration/V7_30_29__return_refunds_and_reference_cleanup.sql"),
            new Migration("V7_30_30__quotation_runtime_repair",
                    "db/migration/V7_30_30__quotation_runtime_repair.sql"),
            new Migration("V7_30_31__release_schema_guard",
                    "db/migration/V7_30_31__release_schema_guard.sql"),
            new Migration("V7_30_40__performance_indexes",
                    "db/migration/V7_30_40__performance_indexes.sql"),
            new Migration("V8_1_0__purchase_parity_excel_studio",
                    "db/migration/V8_1_0__purchase_parity_excel_studio.sql"),
            new Migration("V8_2_0__excel_purchase_documents",
                    "db/migration/V8_2_0__excel_purchase_documents.sql"),
            new Migration("V8_2_4__reminder_status_compatibility",
                    "db/migration/V8_2_4__reminder_status_compatibility.sql"),
            new Migration("V8_4_1__multi_user_authority",
                    "db/migration/V8_4_1__multi_user_authority.sql"),
            new Migration("V8_4_5__authentication_lockout_policy",
                    "db/migration/V8_4_5__authentication_lockout_policy.sql"),
            new Migration("V8_5_0__role_mfa_approval_navigation",
                    "db/migration/V8_5_0__role_mfa_approval_navigation.sql"),
            new Migration("V8_5_1__role_master_lookup_authority",
                    "db/migration/V8_5_1__role_master_lookup_authority.sql"),
            new Migration("V8_5_5__permission_matrix_authority",
                    "db/migration/V8_5_5__permission_matrix_authority.sql"),
            new Migration("V8_5_8__purchase_recon",
                    "db/migration/V8_5_8__purchase_recon.sql"),
            new Migration("V9_0_0__multi_user_audit_versioning",
                    "db/migration/V9_0_0__multi_user_audit_versioning.sql"),
            new Migration("V9_0_0_1__persistent_auth_sessions",
                    "db/migration/V9_0_0_1__persistent_auth_sessions.sql"),
            new Migration("V9_0_0_2__signed_auth_sessions",
                    "db/migration/V9_0_0_2__signed_auth_sessions.sql"),
            new Migration("V9_0_1__purchase_recon_actions",
                    "db/migration/V9_0_1__purchase_recon_actions.sql"),
            new Migration("V9_0_3__import_scalability",
                    "db/migration/V9_0_3__import_scalability.sql"),
            new Migration("V9_0_4__bank_reconciliation_rounding",
                    "db/migration/V9_0_4__bank_reconciliation_rounding.sql"),
            new Migration("V9_0_6__business_integrity_hardening",
                    "db/migration/V9_0_6__business_integrity_hardening.sql"),
            new Migration("V9_0_9__corrective_integrity_hardening",
                    "db/migration/V9_0_9__corrective_integrity_hardening.sql"),
            new Migration("V9_0_11__finance_runtime_repair",
                    "db/migration/V9_0_11__finance_runtime_repair.sql"),
            new Migration("V9_0_12__sales_tax_mode_compatibility",
                    "db/migration/V9_0_12__sales_tax_mode_compatibility.sql"),
            new Migration("V9_0_14__quotation_register_hardening",
                    "db/migration/V9_0_14__quotation_register_hardening.sql"),
            new Migration("V9_0_15__reference_and_quotation_source_hardening",
                    "db/migration/V9_0_15__reference_and_quotation_source_hardening.sql"),
            new Migration("V9_0_16__quotation_source_navigation_hardening",
                    "db/migration/V9_0_16__quotation_source_navigation_hardening.sql"),
            new Migration("V9_0_18__quotation_source_master_authority",
                    "db/migration/V9_0_18__quotation_source_master_authority.sql"),
            new Migration("V9_0_19__quotation_source_master_resolution",
                    "db/migration/V9_0_19__quotation_source_master_resolution.sql"),
            new Migration("V9_0_22__quotation_source_generic_master",
                    "db/migration/V9_0_22__quotation_source_generic_master.sql"),
            new Migration("V9_0_24__return_lifecycle_authority",
                    "db/migration/V9_0_24__return_lifecycle_authority.sql"),
            new Migration("V9_0_25__return_lifecycle_completion",
                    "db/migration/V9_0_25__return_lifecycle_completion.sql"),
            new Migration("V9_0_26__master_lookup_reference_authority",
                    "db/migration/V9_0_26__master_lookup_reference_authority.sql"),
            new Migration("V9_0_28__financial_authority_integrity",
                    "db/migration/V9_0_28__financial_authority_integrity.sql"),
            new Migration("V9_0_40__scheduled_reporting",
                    "db/migration/V9_0_40__scheduled_reporting.sql"),
            new Migration("V9_0_46__master_role_reference_cleanup",
                    "db/migration/V9_0_46__master_role_reference_cleanup.sql"),
            new Migration("V9_0_47__financial_multi_user_hardening",
                    "db/migration/V9_0_47__financial_multi_user_hardening.sql"),
            new Migration("V9_0_48__release_gate_2_3_hardening",
                    "db/migration/V9_0_48__release_gate_2_3_hardening.sql"),
            new Migration("V9_0_50__registration_approval_totp",
                    "db/migration/V9_0_50__registration_approval_totp.sql"),
            new Migration("V9_0_52__customer_360",
                    "db/migration/V9_0_52__customer_360.sql"),
            new Migration("V9_0_56__customer360_runtime_guard",
                    "db/migration/V9_0_56__customer360_runtime_guard.sql"),
            new Migration("V9_0_56_1__customer360_upgrade_compatibility",
                    "db/migration/V9_0_56_1__customer360_upgrade_compatibility.sql"),
            new Migration("V9_0_56_2__customer360_schema_repair",
                    "db/migration/V9_0_56_2__customer360_schema_repair.sql"),
            new Migration("V9_0_58__mfa_policy",
                    "db/migration/V9_0_58__mfa_policy.sql"),
            new Migration("V9_0_59__full_application_defect_corrections",
                    "db/migration/V9_0_59__full_application_defect_corrections.sql"),
            new Migration("V9_0_62__remove_project_execution",
                    "db/migration/V9_0_62__remove_project_execution.sql"),
            new Migration("V9_0_63__workspace_master_email_stability",
                    "db/migration/V9_0_63__workspace_master_email_stability.sql"),
            new Migration("V10_0_0__account_type_master",
                    "db/migration/V10_0_0__account_type_master.sql"),
            new Migration("V10_0_1__per_user_notifications",
                    "db/migration/V10_0_1__per_user_notifications.sql"),
            new Migration("V10_0_2__central_audit_trail",
                    "db/migration/V10_0_2__central_audit_trail.sql"),
            new Migration("V10_0_18__final_defect_hardening",
                    "db/migration/V10_0_18__final_defect_hardening.sql"),
            new Migration("V10_0_20__authenticator_enrollment_recovery",
                    "db/migration/V10_0_20__authenticator_enrollment_recovery.sql"),
            new Migration("V10_0_27__performance_indexes",
                    "db/migration/V10_0_27__performance_indexes.sql"),
            new Migration("V10_0_28__defect_hardening",
                    "db/migration/V10_0_28__defect_hardening.sql"),
            new Migration("V10_0_29_1__chart_of_accounts_and_gl",
                    "db/migration/V10_0_29_1__chart_of_accounts_and_gl.sql"),
            new Migration("V10_0_29_2__gst_compliance_tables",
                    "db/migration/V10_0_29_2__gst_compliance_tables.sql"),
            new Migration("V10_0_29_3__automation_and_feature_flags",
                    "db/migration/V10_0_29_3__automation_and_feature_flags.sql"),
            new Migration("V10_0_29_4__warehouse_batch_serial",
                    "db/migration/V10_0_29_4__warehouse_batch_serial.sql"),
            new Migration("V10_0_29_5__security_permissions_alignment",
                    "db/migration/V10_0_29_5__security_permissions_alignment.sql"),
            new Migration("V10_0_30_1__credit_debit_eway_financials",
                    "db/migration/V10_0_30_1__credit_debit_eway_financials.sql"),
            new Migration("V10_0_31_1__gst_gstr1_and_financials_enhancement",
                    "db/migration/V10_0_31_1__gst_gstr1_and_financials_enhancement.sql"),
            new Migration("V10_0_34_1__company_settings_master_lookups",
                    "db/migration/V10_0_34_1__company_settings_master_lookups.sql"),
            new Migration("V10_0_35__bank_reference_format_master",
                    "db/migration/V10_0_35__bank_reference_format_master.sql"),
            new Migration("V10_0_36__bank_statement_reference_format",
                    "db/migration/V10_0_36__bank_statement_reference_format.sql"),
            new Migration("V10_0_37__standardize_reference_formats",
                    "db/migration/V10_0_37__standardize_reference_formats.sql"),
            new Migration("V10_0_38__whatsapp_waha_channel_schema",
                    "db/migration/V10_0_38__whatsapp_waha_channel_schema.sql"),
            new Migration("V10_0_39__bank_statement_unique_reference",
                    "db/migration/V10_0_39__bank_statement_unique_reference.sql"),
            new Migration("V10_0_40__standardize_all_27_references",
                    "db/migration/V10_0_40__standardize_all_27_references.sql"),
            new Migration("V10_0_41__standardize_all_master_and_payment_references",
                    "db/migration/V10_0_41__standardize_all_master_and_payment_references.sql"),
            new Migration("V11_0_28__alert_whatsapp_master_lookup",
                    "db/migration/V11_0_28__alert_whatsapp_master_lookup.sql"),
            new Migration("V11_0_29__user_phone_authentication",
                    "db/migration/V11_0_29__user_phone_authentication.sql"),
            new Migration("V11_0_30__clean_whatsapp_master_category",
                    "db/migration/V11_0_30__clean_whatsapp_master_category.sql"),
            new Migration("V11_0_32__whatsapp_cleanup_and_tally_automation",
                    "db/migration/V11_0_32__whatsapp_cleanup_and_tally_automation.sql"),
            new Migration("V11_0_33__tally_automation_and_screen_permissions",
                    "db/migration/V11_0_33__tally_automation_and_screen_permissions.sql"),
            new Migration("V11_0_34__consolidate_whatsapp_category_and_lookup",
                    "db/migration/V11_0_34__consolidate_whatsapp_category_and_lookup.sql"),
            new Migration("V11_0_35__consolidate_whatsapp_master_category",
                    "db/migration/V11_0_35__consolidate_whatsapp_master_category.sql"),
            new Migration("V11_0_36__sync_party_live_contact_snapshots",
                    "db/migration/V11_0_36__sync_party_live_contact_snapshots.sql"),
            new Migration("V11_0_41__client_extraction_templates",
                    "db/migration/V11_0_41__client_extraction_templates.sql"),
            new Migration("V11_0_42__gst_full_intelligence",
                    "db/migration/V11_0_42__gst_full_intelligence.sql"),
            new Migration("V11_0_43__system_super_admin_and_licensing",
                    "db/migration/V11_0_43__system_super_admin_and_licensing.sql"),
            new Migration("V11_0_44__system_licensing_and_client_dossier",
                    "db/migration/V11_0_44__system_licensing_and_client_dossier.sql"),
            new Migration("V11_0_45__client_registry_tunnel_and_template_repair",
                    "db/migration/V11_0_45__client_registry_tunnel_and_template_repair.sql"),
            new Migration("V11_0_46__auto_bind_hardware_and_client_registry_cleanup",
                    "db/migration/V11_0_46__auto_bind_hardware_and_client_registry_cleanup.sql"),
            new Migration("V11_0_47__expand_tally_bill_numeric_columns",
                    "db/migration/V11_0_47__expand_tally_bill_numeric_columns.sql"),
            new Migration("V11_0_48__licensing_commercial_catalog_and_prelogin_registration",
                    "db/migration/V11_0_48__licensing_commercial_catalog_and_prelogin_registration.sql"),
            new Migration("V11_0_49__client_telemetry_heartbeat_and_automated_dispatch",
                    "db/migration/V11_0_49__client_telemetry_heartbeat_and_automated_dispatch.sql"),
            new Migration("V11_0_50__whatsapp_department_routing_schema",
                    "db/migration/V11_0_50__whatsapp_department_routing_schema.sql"),
            new Migration("V11_0_50_1__offline_postgresql_sync_schema",
                    "db/migration/V11_0_50_1__offline_postgresql_sync_schema.sql"),
            new Migration("V11_0_55__agreement_based_licensing_entitlements",
                    "db/migration/V11_0_55__agreement_based_licensing_entitlements.sql"),
            new Migration("V11_0_60__client_user_work_session_telemetry",
                    "db/migration/V11_0_60__client_user_work_session_telemetry.sql"),
            new Migration("V11_0_64__payment_email_status",
                    "db/migration/V11_0_64__payment_email_status.sql"),
            new Migration("V11_0_65__client_user_session_log",
                    "db/migration/V11_0_65__client_user_session_log.sql"),
            new Migration("V11_0_67__client_registry_cloud_workstation_unification",
                    "db/migration/V11_0_67__client_registry_cloud_workstation_unification.sql"),
            new Migration("V11_0_68__payment_and_refund_whatsapp_status",
                    "db/migration/V11_0_68__payment_and_refund_whatsapp_status.sql"),
            new Migration("V11_0_75__bank_statement_rules",
                    "db/migration/V11_0_75__bank_statement_rules.sql"),
            new Migration("V11_0_76__universal_granular_permissions",
                    "db/migration/V11_0_76__universal_granular_permissions.sql"),
            new Migration("V11_0_77__universal_complete_screen_actions",
                    "db/migration/V11_0_77__universal_complete_screen_actions.sql"),
            new Migration("V11_0_78__universal_remaining_module_actions",
                    "db/migration/V11_0_78__universal_remaining_module_actions.sql"),
            new Migration("V11_0_79__party_contact_notification_preferences",
                    "db/migration/V11_0_79__party_contact_notification_preferences.sql"),
            new Migration("V11_0_80__universal_submenus_and_action_permissions",
                    "db/migration/V11_0_80__universal_submenus_and_action_permissions.sql"),
            new Migration("V11_0_81__enhanced_login_security_and_password_history",
                    "db/migration/V11_0_81__enhanced_login_security_and_password_history.sql"),
            new Migration("V11_0_82__emergency_security_tokens",
                    "db/migration/V11_0_82__emergency_security_tokens.sql"),
            new Migration("V11_0_83__clear_stale_login_throttle",
                    "db/migration/V11_0_83__clear_stale_login_throttle.sql"),
            new Migration("V11_0_84__reset_shailesh_account",
                    "db/migration/V11_0_84__reset_shailesh_account.sql"),
            new Migration("V11_0_85__add_force_password_change",
                    "db/migration/V11_0_85__add_force_password_change.sql"),
            new Migration("V11_0_86__company_template_linking",
                    "db/migration/V11_0_86__company_template_linking.sql"),
            new Migration("V11_0_87__bank_statement_line_reference",
                    "db/migration/V11_0_87__bank_statement_line_reference.sql"),
            new Migration("V11_0_88__gl_integrity_reconciliation_and_fy_close",
                    "db/migration/V11_0_88__gl_integrity_reconciliation_and_fy_close.sql"),
            new Migration("V11_0_89__bank_statement_suggested_match_type",
                    "db/migration/V11_0_89__bank_statement_suggested_match_type.sql"),
            new Migration("V11_0_90__team_chat_and_presence",
                    "db/migration/V11_0_90__team_chat_and_presence.sql"),
            new Migration("V11_0_91__bank_rules_v2_and_party_aliases",
                    "db/migration/V11_0_91__bank_rules_v2_and_party_aliases.sql"),
            new Migration("V11_0_92__sales_customer_health_and_pricing",
                    "db/migration/V11_0_92__sales_customer_health_and_pricing.sql"),
            new Migration("V11_0_93__email_outbox_bank_gl_subscription_tracking",
                    "db/migration/V11_0_93__email_outbox_bank_gl_subscription_tracking.sql"),
            new Migration("V11_0_94__superadmin_independent_mfa_flag",
                    "db/migration/V11_0_94__superadmin_independent_mfa_flag.sql"),
            new Migration("V11_0_95__sync_superadmin_mfa_flag_to_user_row",
                    "db/migration/V11_0_95__sync_superadmin_mfa_flag_to_user_row.sql"),
            new Migration("V11_0_96__public_enquiries_register",
                    "db/migration/V11_0_96__public_enquiries_register.sql"),
            new Migration("V11_0_97__user_avatar_support",
                    "db/migration/V11_0_97__user_avatar_support.sql"),
            new Migration("V11_0_98__quotation_enquiry_bidirectional_link",
                    "db/migration/V11_0_98__quotation_enquiry_bidirectional_link.sql"),
            new Migration("V11_0_99__party_enquiry_flag",
                    "db/migration/V11_0_99__party_enquiry_flag.sql"),
            new Migration("V11_0_100__licensing_and_bank_recon_repairs",
                    "db/migration/V11_0_100__licensing_and_bank_recon_repairs.sql"),
            new Migration("V11_0_101__reconcile_gl_balances_from_journal_lines",
                    "db/migration/V11_0_101__reconcile_gl_balances_from_journal_lines.sql"),
            new Migration("V11_0_102__registration_approval_tokens",
                    "db/migration/V11_0_102__registration_approval_tokens.sql"),
            new Migration("V11_0_103__license_lead_rejection_metadata",
                    "db/migration/V11_0_103__license_lead_rejection_metadata.sql"),
            new Migration("V11_0_104__company_scoped_registration_visibility",
                    "db/migration/V11_0_104__company_scoped_registration_visibility.sql")
    );
    private static final long MIGRATION_LOCK = 51018001L;
    private final JpaNativeRepository database;
    private final TransactionTemplate transaction;

    public SecurityFinancialMigrationRunner(JpaNativeRepository database,
                                            PlatformTransactionManager transactionManager) {
        this.database = database;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments arguments) throws IOException {
        List<LoadedMigration> migrations = new ArrayList<>(MIGRATIONS.size());
        for (Migration migration : MIGRATIONS) {
            migrations.add(new LoadedMigration(migration.key(), loadStatements(migration.resource())));
        }
        transaction.executeWithoutResult(status -> {
            database.query("SELECT pg_advisory_xact_lock(?)",
                    (row, index) -> row.getObject(1), MIGRATION_LOCK);
            database.execute("""
                    CREATE TABLE IF NOT EXISTS dse_schema_migration (
                        migration_key VARCHAR(160) PRIMARY KEY,
                        applied_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            for (LoadedMigration migration : migrations) {
                Long applied = database.queryForObject(
                        "SELECT COUNT(*) FROM dse_schema_migration WHERE migration_key=?",
                        Long.class, migration.key());
                if (applied != null && applied > 0) continue;
                migration.statements().forEach(database::execute);
                database.update("INSERT INTO dse_schema_migration(migration_key) VALUES (?)", migration.key());
            }
            verifyRequiredSchema();
        });
    }

    /**
     * Refuses to advertise a healthy backend when a release-required column is
     * missing. This converts a later generic HTTP 500 into a precise startup
     * failure and protects every screen that depends on the upgraded schema.
     */
    private void verifyRequiredSchema() {
        requireColumn("sales_header", "same_as_billing");
        requireColumn("notifications", "category");
        requireColumn("reminder_register", "status");
        requireColumn("reminder_register", "snoozed_until");
        requireColumn("reminder_register", "completed_at");
        requireColumn("reminder_register", "created_by");
        requireColumn("reminder_register", "updated_at");
        requireColumn("purchase_header", "inventory_posted");
        requireColumn("users", "last_login_utc");
        requireColumn("users", "failed_attempts");
        requireColumn("users", "mfa_failed_attempts");
        requireColumn("users", "lock_reason");
        requireColumn("sales_header", "inventory_posted");
        requireColumn("sales_header", "approval_status");
        requireColumn("sales_header", "requested_document_status");
        requireColumn("purchase_header", "approval_status");
        requireColumn("purchase_header", "requested_document_status");
        requireColumn("notifications", "module_key");
        requireColumn("notifications", "record_id");
        requireColumn("notifications", "action_code");
        requireTable("return_refund");
        requireColumn("return_refund", "attachment_path");
        requireColumn("return_refund", "bank_statement_transaction_id");
        requireColumn("return_refund", "rounding_adjustment");
        requireColumn("bank_reconciliation_allocation", "rounding_adjustment");
        requireColumn("quotation_header", "attachment_path");
        requireColumn("quotation_header", "follow_up_date");
        requireColumn("quotation_header", "converted_invoice_no");
        requireColumn("quotation_header", "discount_amount");
        requireColumn("quotation_line", "discount_percent");
        requireColumn("sales_line", "category_snapshot");
        requireColumn("purchase_line", "category_snapshot");
        requireColumn("quotation_line", "category_snapshot");
        requireColumn("quotation_line", "hsn_snapshot");
        requireColumn("quotation_line", "unit_snapshot");
        requireColumn("purchase_header", "billing_address");
        requireColumn("purchase_header", "delivery_address");
        requireColumn("purchase_header", "gst_type");
        requireColumn("purchase_header", "same_as_billing");
        requireTable("purchase_charge");
        requireTable("document_attachment");
        requireTable("reference_counter");
        requireTable("server_resource");
        requireTable("server_backup_policy");
        requireTable("deployment_promotion");
        requireColumn("sales_header", "row_version");
        requireColumn("purchase_header", "row_version");
        requireColumn("finance_register", "row_version");
        requireColumn("finance_register", "account_name");
        requireColumn("finance_register", "bill_path");
        requireColumn("finance_register", "reconciled");
        requireColumn("bank_reconciliation_allocation", "finance_entry_id");
        requireColumn("bank_reconciliation_allocation", "rounding_adjustment");
        requireColumn("bank_reconciliation_allocation", "reversed_at");
        requireColumn("party_master", "row_version");
        requireColumn("item_master", "row_version");
        requireColumn("item_master", "gst_supply_type");
        requireColumn("lookup_master", "row_version");
        requireColumn("master_category", "row_version");
        requireColumn("recon_supplier", "row_version");
        requireColumn("purchase_recon", "row_version");
        requireColumn("quotation_header", "row_version");
        requireColumn("users", "row_version");
        requireColumn("users", "totp_secret_enc");
        requireColumn("users", "approval_status");
        requireTable("registration_request");
        requireColumn("payment_record", "row_version");
        requireColumn("bank_statement_transaction", "row_version");
        requireColumn("bank_statement_transaction", "transaction_reference");
        requireColumn("bank_statement_import", "row_version");
        requireTable("party_contact");
        requireColumn("party_contact", "party_id");
        requireColumn("party_contact", "row_version");
        requireColumn("party_contact", "created_at");
        requireColumn("party_contact", "updated_at");
        requireTable("party_note");
        requireColumn("party_note", "party_id");
        requireColumn("party_note", "row_version");
        requireColumn("party_note", "created_at");
        requireColumn("party_note", "updated_at");
        requireColumn("party_master", "attachment_path");
        requireTable("role_permission_revision");
        requireColumn("role_permission_revision", "row_version");
        requireTable("auth_session");
        requireColumn("auth_session", "token_hash");
        requireColumn("auth_session", "expires_at");
        requireColumn("users", "auth_version");
        requireTable("auth_signing_key");
        requireColumn("auth_signing_key", "secret_base64");
        requireTable("auth_token_revocation");
        requireColumn("auth_token_revocation", "token_hash");
        requireColumn("auth_token_revocation", "expires_at");
        requireColumn("purchase_header", "supplier_name_snapshot");
        requireColumn("purchase_line", "item_description_snapshot");
        requireColumn("purchase_line", "unit_cost_snapshot");
        requireColumn("sales_header", "rejected_by");
        requireColumn("sales_header", "rejected_at");
        requireColumn("purchase_header", "rejected_by");
        requireColumn("purchase_header", "rejected_at");
        requireTable("report_schedule");
        requireColumn("report_schedule", "row_version");
        requireTable("report_schedule_run");
        requireColumn("return_register", "row_version");
        requireColumn("registration_request", "mfa_attempts");
        requireColumn("registration_request", "expires_at");
        requireTable("auth_challenge");
        requireTable("auth_totp_login_challenge");
        requireTable("auth_totp_enrollment_pending");
        requireTable("login_throttle");
        requireTable("backup_scheduler_state");
        requireTable("audit_event");
        requireTable("audit_change");
        requireTable("credit_note_header");
        requireTable("debit_note_header");
        requireTable("client_user_session_log");
        requireColumn("client_user_telemetry", "deployment_mode");
        requireColumn("client_user_session_log", "deployment_mode");
        requireColumn("client_user_session_log", "company_name");
        requireColumn("bank_reconciliation_rules", "min_amount");
        requireTable("party_bank_alias");
        requireFunction("dse_safe_date");
    }

    private void requireFunction(String functionName) {
        Long count = database.queryForObject("""
                SELECT COUNT(*)
                FROM pg_proc p
                JOIN pg_namespace n ON n.oid=p.pronamespace
                WHERE n.nspname=current_schema()
                  AND p.proname=?
                """, Long.class, functionName);
        if (count == null || count == 0) {
            throw new IllegalStateException(
                    "Required database function is missing after migration: " + functionName);
        }
    }

    private void requireTable(String table) {
        Long count = database.queryForObject("""
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = current_schema()
                  AND table_name = ?
                """, Long.class, table);
        if (count == null || count == 0) {
            throw new IllegalStateException(
                    "Required database table is missing after migration: " + table);
        }
    }

    private void requireColumn(String table, String column) {
        Long count = database.queryForObject("""
                SELECT COUNT(*)
                FROM information_schema.columns
                WHERE table_schema = current_schema()
                  AND table_name = ?
                  AND column_name = ?
                """, Long.class, table, column);
        if (count == null || count == 0) {
            throw new IllegalStateException(
                    "Required database column is missing after migration: " + table + "." + column);
        }
    }

    private static List<String> loadStatements(String resourcePath) throws IOException {
        ClassPathResource resource = new ClassPathResource(resourcePath);
        String script;
        try (InputStream input = resource.getInputStream()) {
            script = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        return splitStatements(script);
    }

    /**
     * Splits the deliberately plain migration script without accepting
     * procedural blocks. Semicolons inside SQL string literals are preserved.
     */
    static List<String> splitStatements(String script) {
        StringBuilder withoutComments = new StringBuilder(script.length());
        for (String line : script.split("\\R", -1)) {
            int comment = line.indexOf("--");
            withoutComments.append(comment >= 0 ? line.substring(0, comment) : line).append('\n');
        }

        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        String dollarQuote = null;
        String cleaned = withoutComments.toString();
        for (int index = 0; index < cleaned.length(); index++) {
            char character = cleaned.charAt(index);

            if (dollarQuote != null) {
                if (cleaned.startsWith(dollarQuote, index)) {
                    current.append(dollarQuote);
                    index += dollarQuote.length() - 1;
                    dollarQuote = null;
                } else {
                    current.append(character);
                }
                continue;
            }

            if (!quoted && character == '$') {
                int endTag = cleaned.indexOf('$', index + 1);
                if (endTag > index) {
                    String candidate = cleaned.substring(index, endTag + 1);
                    if (candidate.matches("\\$[A-Za-z0-9_]*\\$")) {
                        dollarQuote = candidate;
                        current.append(candidate);
                        index = endTag;
                        continue;
                    }
                }
            }

            if (character == '\'') {
                current.append(character);
                if (quoted && index + 1 < cleaned.length() && cleaned.charAt(index + 1) == '\'') {
                    current.append(cleaned.charAt(++index));
                } else {
                    quoted = !quoted;
                }
            } else if (character == ';' && !quoted) {
                addStatement(statements, current);
            } else {
                current.append(character);
            }
        }
        if (quoted || dollarQuote != null) {
            throw new IllegalStateException("Unterminated SQL quote in migration script");
        }
        addStatement(statements, current);
        return statements;
    }

    private static void addStatement(List<String> statements, StringBuilder current) {
        String statement = current.toString().trim();
        if (!statement.isEmpty()) statements.add(statement);
        current.setLength(0);
    }

    private record Migration(String key, String resource) {}
    private record LoadedMigration(String key, List<String> statements) {}
}
