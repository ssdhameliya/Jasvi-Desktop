package org.example.update;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Regression for the 10.0.11 stale-installer same-size cache failure. */
class UpdateCacheIntegrityTest {
    @TempDir Path temp;

    @Test
    void sameSizeWrongInstallerIsNeverTrustedAndPurgeRemovesPartialToo() throws Exception {
        Path installer=temp.resolve("DSE-ERP-current-Windows-x64.exe");
        byte[] official="official-installer".getBytes();
        byte[] stale="stale----installer".getBytes();
        assertEquals(official.length,stale.length,"fixture must reproduce same-size stale cache");
        Files.write(installer,stale);
        Files.writeString(installer.resolveSibling(installer.getFileName()+".part"),"partial");
        String expected=sha256(temp.resolve("official.bin"),official);

        assertFalse(UpdateService.cachedInstallerMatches(installer,official.length,expected));
        UpdateService.purgeCachedInstaller(installer);
        assertFalse(Files.exists(installer));
        assertFalse(Files.exists(installer.resolveSibling(installer.getFileName()+".part")));
    }

    @Test
    void correctlyHashedCachedInstallerCanBeReused() throws Exception {
        Path installer=temp.resolve("DSE-ERP-current-macOS-arm64.dmg");
        byte[] official="verified-installer".getBytes();
        Files.write(installer,official);
        String expected=ChecksumVerifier.sha256(installer);
        assertTrue(UpdateService.cachedInstallerMatches(installer,official.length,expected));
    }

    @Test
    void startupCleanupRemovesCurrentAndOlderInstallersButPreservesPendingNewerAndUserFiles() throws Exception {
        Path updates = Files.createDirectories(temp.resolve("Updates"));
        Path olderExe = Files.writeString(updates.resolve("DSE-ERP-2.0.0-Windows-x64.exe"), "old-exe");
        Path currentExe = Files.writeString(updates.resolve("DSE-ERP-2.0.2-Windows-x64.exe"), "current-exe");
        Path currentPart = Files.writeString(updates.resolve("DSE-ERP-2.0.2-Windows-x64.exe.part"), "part");
        Path olderDmg = Files.writeString(updates.resolve("DSE-ERP-2.0.1-macOS-arm64.dmg"), "old-dmg");
        Path pendingNewer = Files.writeString(updates.resolve("DSE-ERP-2.0.3-Windows-x64.exe"), "newer-exe");
        Path unrelatedFile = Files.writeString(updates.resolve("my-other-tool.exe"), "keep");
        Path notesFile = Files.writeString(updates.resolve("notes.txt"), "keep");

        int removed = UpdateService.cleanupInstallersInFolder(updates, null, SemanticVersion.parse("2.0.2"));

        assertEquals(4, removed);
        assertFalse(Files.exists(olderExe));
        assertFalse(Files.exists(currentExe));
        assertFalse(Files.exists(currentPart));
        assertFalse(Files.exists(olderDmg));
        assertTrue(Files.exists(pendingNewer), "pending newer update should be preserved");
        assertTrue(Files.exists(unrelatedFile), "non-DSE user files must never be deleted");
        assertTrue(Files.exists(notesFile), "non-installer files must never be deleted");
    }

    @Test
    void preDownloadCleanupRemovesStaleInstallersWhileKeepingActiveTargetAndPart() throws Exception {
        Path updates = Files.createDirectories(temp.resolve("PreDownload"));
        Path stale1 = Files.writeString(updates.resolve("DSE-ERP-2.0.0-Windows-x64.exe"), "stale1");
        Path stale2 = Files.writeString(updates.resolve("DSE-ERP-2.0.1-Windows-x64.exe"), "stale2");
        Path target = Files.writeString(updates.resolve("DSE-ERP-2.0.2-Windows-x64.exe"), "active");
        Path targetPart = Files.writeString(updates.resolve("DSE-ERP-2.0.2-Windows-x64.exe.part"), "resume");

        int removed = UpdateService.cleanupInstallersInFolder(updates, target, null);

        assertEquals(2, removed);
        assertFalse(Files.exists(stale1));
        assertFalse(Files.exists(stale2));
        assertTrue(Files.exists(target));
        assertTrue(Files.exists(targetPart));
    }

    @Test
    void helperCleanupRemovesObsoleteHelperScriptsOnly() throws Exception {
        Path helpers = Files.createDirectories(temp.resolve("helpers"));
        Path oldPs1 = Files.writeString(helpers.resolve("install-dse-erp-2.0.1.ps1"), "old");
        Path currentPs1 = Files.writeString(helpers.resolve("install-dse-erp-2.0.2.ps1"), "current");
        Path oldMac = Files.writeString(helpers.resolve("install-dse-erp-2.0.0.command"), "old");
        Path newerPs1 = Files.writeString(helpers.resolve("install-dse-erp-2.0.3.ps1"), "newer");
        Path customScript = Files.writeString(helpers.resolve("custom-helper.ps1"), "keep");

        int removed = UpdateService.cleanupHelpersInFolder(helpers, SemanticVersion.parse("2.0.2"));

        assertEquals(3, removed);
        assertFalse(Files.exists(oldPs1));
        assertFalse(Files.exists(currentPs1));
        assertFalse(Files.exists(oldMac));
        assertTrue(Files.exists(newerPs1));
        assertTrue(Files.exists(customScript));
    }

    @Test
    void downloadFollowsCdnRedirectAndPreservesPartialRangeResume() throws Exception {
        byte[] full = "HEADER-INSTALLER-PAYLOAD".getBytes(StandardCharsets.UTF_8);
        AtomicReference<String> cdnRange = new AtomicReference<>();
        HttpServer cdn = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        cdn.createContext("/cdn/installer.exe", exchange -> {
            String range = exchange.getRequestHeaders().getFirst("Range");
            cdnRange.set(range);
            if ("bytes=6-".equals(range)) {
                byte[] tail = new byte[full.length - 6];
                System.arraycopy(full, 6, tail, 0, tail.length);
                exchange.getResponseHeaders().add("Content-Range", "bytes 6-" + (full.length - 1) + "/" + full.length);
                exchange.sendResponseHeaders(206, tail.length);
                exchange.getResponseBody().write(tail);
            } else {
                exchange.sendResponseHeaders(200, full.length);
                exchange.getResponseBody().write(full);
            }
            exchange.close();
        });
        cdn.start();

        HttpServer gateway = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        gateway.createContext("/api/updates/assets/42", exchange -> {
            exchange.getResponseHeaders().add("Location", "http://127.0.0.1:" + cdn.getAddress().getPort() + "/cdn/installer.exe");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        gateway.start();

        try {
            Path target = temp.resolve("DSE-ERP-2.0.2-Windows-x64.exe");
            Files.write(target.resolveSibling(target.getFileName() + ".part"), "HEADER".getBytes(StandardCharsets.UTF_8));
            var asset = new UpdateRelease.Asset(
                    target.getFileName().toString(),
                    full.length,
                    URI.create("http://127.0.0.1:" + gateway.getAddress().getPort() + "/api/updates/assets/42"),
                    "application/octet-stream");
            AtomicReference<Double> lastFraction = new AtomicReference<>(0d);
            Path downloaded = new UpdateService().downloadToTarget(asset, target, (fraction, copied, total, speed) -> lastFraction.set(fraction));

            assertEquals("bytes=6-", cdnRange.get(), "CDN redirect target must receive the partial Range resume header");
            assertArrayEquals(full, Files.readAllBytes(downloaded));
            assertEquals(1d, lastFraction.get());
        } finally {
            gateway.stop(0);
            cdn.stop(0);
        }
    }

    private static String sha256(Path file,byte[] bytes) throws Exception {
        Files.write(file,bytes);
        return ChecksumVerifier.sha256(file);
    }
}
