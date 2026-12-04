package org.example.server.update;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class UpdateDistributionControllerTest {
    @Test
    void exposesServerOwnedReleaseMetadataWithoutRepositoryCredentials() throws Exception {
        UpdateDistributionService service = mock(UpdateDistributionService.class);
        when(service.latest(false)).thenReturn(new UpdateDistributionService.ReleaseView(
                "v10.9.8", "DSE ERP", "Notes", "2026-09-14T17:57:36Z", false,
                List.of(new UpdateDistributionService.AssetView(42, "installer.exe", 1234,
                        "/api/updates/assets/42", "application/octet-stream")),
                ""));
        MockMvc mvc = standaloneSetup(new UpdateDistributionController(service)).build();

        mvc.perform(get("/api/updates/releases/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagName").value("v10.9.8"))
                .andExpect(jsonPath("$.assets[0].downloadUrl").value("/api/updates/assets/42"))
                .andExpect(jsonPath("$.htmlUrl").value(""));
    }

    @Test
    void redirectsAssetRequestDirectlyToSignedCdnWhenAvailable() throws Exception {
        UpdateDistributionService service = mock(UpdateDistributionService.class);
        URI cdn = URI.create("https://release-assets.githubusercontent.com/signed/installer.exe?token=ephemeral");
        when(service.resolveAsset(42L, "bytes=0-"))
                .thenReturn(new UpdateDistributionService.AssetResolution.Redirect(cdn));
        MockMvc mvc = standaloneSetup(new UpdateDistributionController(service)).build();

        mvc.perform(get("/api/updates/assets/42").header("Range", "bytes=0-"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", cdn.toString()))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void streamsAssetFallbackWhenUpstreamReturnsDirectBody() throws Exception {
        UpdateDistributionService service = mock(UpdateDistributionService.class);
        HttpResponse<java.io.InputStream> upstream = mock(HttpResponse.class);
        when(upstream.statusCode()).thenReturn(200);
        when(upstream.headers()).thenReturn(HttpHeaders.of(
                Map.of("content-type", List.of("application/octet-stream"), "content-length", List.of("5")),
                (k, v) -> true));
        when(upstream.body()).thenReturn(new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)));
        when(service.resolveAsset(42L, null))
                .thenReturn(new UpdateDistributionService.AssetResolution.Stream(upstream));
        MockMvc mvc = standaloneSetup(new UpdateDistributionController(service)).build();

        mvc.perform(get("/api/updates/assets/42"))
                .andExpect(status().isOk())
                .andExpect(header().string("content-type", "application/octet-stream"))
                .andExpect(content().string("hello"));
    }
}
