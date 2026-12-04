package org.example.controller;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LicenseRenewalDialogControllerTest {

    @Test
    void parseCatalogPlansSupportsServerColumnKeysAndFiltersInactiveOrNonPositivePlans() {
        List<Map<String, Object>> serverRows = List.of(
                Map.of(
                        "id", 1,
                        "tier_code", "SILVER",
                        "plan_name", "Silver Starter",
                        "annual_fee", new BigDecimal("2500.00"),
                        "validity_days", 365,
                        "is_active", 1
                ),
                Map.of(
                        "id", 2,
                        "tier_code", "GOLD",
                        "plan_name", "Gold Standard",
                        "annual_fee", 3500.00d,
                        "validity_days", 365,
                        "is_active", 1
                ),
                Map.of(
                        "id", 3,
                        "tier_code", "LEGACY",
                        "plan_name", "Inactive Plan",
                        "annual_fee", 1999.00d,
                        "validity_days", 365,
                        "is_active", 0
                ),
                Map.of(
                        "id", 4,
                        "tier_code", "FREE",
                        "plan_name", "Free Tier",
                        "annual_fee", 0.00d,
                        "validity_days", 30,
                        "is_active", 1
                ),
                Map.of(
                        "plan_code", "PLATINUM",
                        "display_name", "Platinum Enterprise",
                        "tier", "PLATINUM",
                        "price_inr", 7500.0d,
                        "validity_days", 365
                )
        );

        List<LicenseRenewalDialogController.PlanOption> plans = LicenseRenewalDialogController.parseCatalogPlans(serverRows);

        assertEquals(3, plans.size());
        assertEquals("SILVER", plans.get(0).planCode());
        assertEquals("Silver Starter", plans.get(0).displayName());
        assertEquals(2500.0d, plans.get(0).priceInr(), 0.001);
        assertEquals("GOLD", plans.get(1).tier());
        assertEquals(3500.0d, plans.get(1).priceInr(), 0.001);
        assertEquals("PLATINUM", plans.get(2).planCode());
        assertEquals(7500.0d, plans.get(2).priceInr(), 0.001);
    }

    @Test
    void validatePurchaseRequestSelectionBlocksSamePlanMidTermAndAllowsUpgradeAndNearExpiryRenewal() {
        var activeGold200d = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "ACTIVE", "JASVI-GOLD-1", "Apex Flows", "MID1", "MID1", "GOLD",
                java.time.Instant.now().plus(200, java.time.temporal.ChronoUnit.DAYS),
                200, true, "Active"
        );
        var goldOption = new LicenseRenewalDialogController.PlanOption("GOLD", "Gold Standard", "GOLD", 3500, 365);
        var silverOption = new LicenseRenewalDialogController.PlanOption("SILVER", "Silver Starter", "SILVER", 2500, 365);
        var platinumOption = new LicenseRenewalDialogController.PlanOption("PLATINUM", "Platinum Enterprise", "PLATINUM", 7500, 365);

        assertNotNull(LicenseRenewalDialogController.validatePurchaseRequestSelection(activeGold200d, goldOption, null),
                "Same-tier GOLD -> GOLD request with 200 days remaining must be blocked");
        assertNotNull(LicenseRenewalDialogController.validatePurchaseRequestSelection(activeGold200d, silverOption, null),
                "Mid-term downgrade GOLD -> SILVER must be blocked");
        assertNull(LicenseRenewalDialogController.validatePurchaseRequestSelection(activeGold200d, platinumOption, null),
                "Upgrade GOLD -> PLATINUM must be allowed");

        var expiringGold10d = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "EXPIRING_SOON", "JASVI-GOLD-1", "Apex Flows", "MID1", "MID1", "GOLD",
                java.time.Instant.now().plus(10, java.time.temporal.ChronoUnit.DAYS),
                10, true, "Expiring soon"
        );
        assertNull(LicenseRenewalDialogController.validatePurchaseRequestSelection(expiringGold10d, goldOption, null),
                "Near-expiry GOLD -> GOLD renewal within 30 days must be allowed");
    }

    @Test
    void evaluateLoginLicenseGateLocksUnlicensedControlsAndOpensAdminBootstrapOnlyAfterActivation() {
        var unlicensed = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "UNLICENSED", "UNLICENSED", "New Co", "MID1", "MID1", "NONE",
                java.time.Instant.now(), 0, false, "Unlicensed"
        );
        var active = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "ACTIVE", "KEY-1", "New Co", "MID1", "MID1", "GOLD",
                java.time.Instant.now().plus(365, java.time.temporal.ChronoUnit.DAYS), 365, true, "Active"
        );
        var expired = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "EXPIRED", "KEY-1", "Old Co", "MID1", "MID1", "GOLD",
                java.time.Instant.now().minus(5, java.time.temporal.ChronoUnit.DAYS), -5, false, "Expired"
        );
        var noAdminSetup = new org.example.api.setup.SetupApiClient.SetupStatusDto(true, 1, 0, true, false, true);
        var adminExistsSetup = new org.example.api.setup.SetupApiClient.SetupStatusDto(false, 2, 1, true, false, false);

        var gateUnlicensed = LoginController.evaluateLoginLicenseGate(unlicensed, noAdminSetup);
        assertTrue(gateUnlicensed.lockStandardControls());
        assertFalse(gateUnlicensed.openAdminBootstrapModal());

        var gateActivatedNeedAdmin = LoginController.evaluateLoginLicenseGate(active, noAdminSetup);
        assertTrue(gateActivatedNeedAdmin.lockStandardControls());
        assertTrue(gateActivatedNeedAdmin.openAdminBootstrapModal());

        var gateReady = LoginController.evaluateLoginLicenseGate(active, adminExistsSetup);
        assertFalse(gateReady.lockStandardControls());
        assertFalse(gateReady.openAdminBootstrapModal());

        var gateExpiredExisting = LoginController.evaluateLoginLicenseGate(expired, adminExistsSetup);
        assertFalse(gateExpiredExisting.lockStandardControls(), "Expired existing company retains read-only login access to renew");
    }

    @Test
    void hasLicenseActivatedOrUpgradedDistinguishesFreshActivationUpgradesAndUnchangedPlans() {
        var now = java.time.Instant.now();
        var unlicensed = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "UNLICENSED", "UNLICENSED", "New Co", "M1", "M1", "NONE", now, 0, false, "Unlicensed");
        var expired = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "EXPIRED", "KEY-OLD", "New Co", "M1", "M1", "GOLD", now.minus(2, java.time.temporal.ChronoUnit.DAYS), -2, false, "Expired");
        var goldCurrent = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "ACTIVE", "KEY-GOLD-1", "New Co", "M1", "M1", "GOLD", now.plus(200, java.time.temporal.ChronoUnit.DAYS), 200, true, "Active");
        var goldExtended = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "ACTIVE", "KEY-GOLD-1", "New Co", "M1", "M1", "GOLD", now.plus(565, java.time.temporal.ChronoUnit.DAYS), 565, true, "Renewed");
        var platinumUpgraded = new org.example.api.licensing.LicenseApiClient.LicenseStatusDto(
                "ACTIVE", "KEY-PLAT-2", "New Co", "M1", "M1", "PLATINUM", now.plus(365, java.time.temporal.ChronoUnit.DAYS), 365, true, "Upgraded");

        assertTrue(LicenseRenewalDialogController.hasLicenseActivatedOrUpgraded(unlicensed, goldCurrent, "GOLD"));
        assertTrue(LicenseRenewalDialogController.hasLicenseActivatedOrUpgraded(expired, goldCurrent, "GOLD"));
        assertFalse(LicenseRenewalDialogController.hasLicenseActivatedOrUpgraded(goldCurrent, goldCurrent, "PLATINUM"),
                "Pre-existing GOLD license must not satisfy a pending PLATINUM upgrade");
        assertTrue(LicenseRenewalDialogController.hasLicenseActivatedOrUpgraded(goldCurrent, platinumUpgraded, "PLATINUM"));
        assertTrue(LicenseRenewalDialogController.hasLicenseActivatedOrUpgraded(goldCurrent, goldExtended, "GOLD"));
    }
}
