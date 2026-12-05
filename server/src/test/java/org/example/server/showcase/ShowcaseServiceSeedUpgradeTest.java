package org.example.server.showcase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.server.authority.ServerResourceService;
import org.example.server.persistence.JpaNativeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class ShowcaseServiceSeedUpgradeTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void upgradesLegacyCncPayloadAndServesSeededHydrotestCatalog() throws Exception {
        AtomicReference<String> storedRow = new AtomicReference<>(
                "{\"version\":1,\"machinery\":[{\"id\":\"mach-vmc\"}],\"portfolio\":{}}");

        JpaNativeRepository returningRepo = new JpaNativeRepository() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> List<T> query(String sql, BiFunction<NativeRow, Integer, T> mapper, Object... args) {
                String current = storedRow.get();
                return current == null ? List.of() : List.of((T) current);
            }

            @Override
            public int update(String sql, Object... args) {
                if (args != null && args.length >= 2) {
                    storedRow.set(String.valueOf(args[1]));
                }
                return 1;
            }
        };

        ShowcaseService service = new ShowcaseService(returningRepo, mock(ServerResourceService.class));
        JsonNode root = JSON.readTree(service.getShowcaseJson());

        assertEquals(2, root.path("catalogSchemaVersion").asInt());
        assertEquals(11, root.path("products").size());
        assertEquals(4, root.path("heroSlides").size());
        assertEquals(5, root.path("categories").size());
        assertEquals("JASVI INDUSTRIES", root.path("siteConfig").path("companyName").asText());

        String customV2 = "{\"catalogSchemaVersion\":2,\"products\":[{\"slug\":\"custom-valve\",\"name\":\"Custom Valve\"}]}";
        service.saveShowcaseJson(customV2);
        JsonNode updated = JSON.readTree(service.reloadFromDatabaseOrClasspath());
        assertEquals(1, updated.path("products").size());
        assertEquals("custom-valve", updated.path("products").get(0).path("slug").asText());

        var saveMethod = ShowcaseService.class.getMethod("saveShowcaseJson", String.class);
        Transactional tx = saveMethod.getAnnotation(Transactional.class);
        assertNotNull(tx, "saveShowcaseJson must declare @Transactional so native upsert never fails with No active transaction");
        assertFalse(tx.readOnly(), "saveShowcaseJson @Transactional must be read-write");
    }
}
