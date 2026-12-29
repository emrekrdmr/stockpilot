package com.stockpilot.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockpilot.entity.Product;
import com.stockpilot.entity.StockBalance;
import com.stockpilot.entity.StorageZone;
import com.stockpilot.entity.Warehouse;
import com.stockpilot.entity.enums.MovementType;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import com.stockpilot.service.MasterDataService;
import com.stockpilot.service.StockService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@SpringBootTest
@AutoConfigureMockMvc
class AiTestAgentTest {

    private static final String DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite";
    private static final String GEMINI_ENDPOINT_TEMPLATE =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent";
    private static final Set<String> REQUIRED_ACTIONS = Set.of(
            "NEGATIVE_PRODUCT_PRICE",
            "INSUFFICIENT_STOCK_OUT",
            "INVALID_SELF_TRANSFER",
            "UNAUTHORIZED_STAFF_ACTION"
    );
    private static final Set<String> RESTRICTED_STAFF_ENDPOINTS = Set.of(
            "/users", "/audit-logs", "/products", "/categories", "/warehouses", "/zones", "/suppliers", "/customers"
    );

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired private MockMvc mockMvc;
    @Autowired private MasterDataService masterDataService;
    @Autowired private StockService stockService;
    @Autowired private StockBalanceRepository stockBalanceRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private WarehouseRepository warehouseRepository;
    @Autowired private StorageZoneRepository storageZoneRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private UnitOfMeasureRepository unitOfMeasureRepository;

    @Test
    void generateAndExecuteDynamicBoundaryScenariosWithGemini() throws Exception {
        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            fail("GEMINI_API_KEY ortam değişkeni tanımlı değil veya boş. AI Test Ajanı pipeline'ı durdurdu.");
        }

        String surefireSummary = collectSurefireSummary();
        String codeContext = collectCodeContext();

        String prompt = """
                Sen StockPilot (Spring Boot 3.4.1 / Java 23, 17 tablo, 18 ekran, 3 rol: ADMIN, MANAGER, STAFF)
                projesinin dinamik QA Test Ajanısın.
                Aşağıdaki JUnit raporlarını ve kaynak kod özetini inceleyerek, birbirinden farklı tam 4 adet sınır/negatif test senaryosu üret.

                === JUNIT TEST RAPORLARI ===
                %s

                === KOD BAĞLAMI ===
                %s

                YANIT FORMATI: Sadece geçerli JSON döndür (markdown veya ek açıklama ekleme).
                Her biri tam 1 kez kullanılmak üzere 4 zorunlu action değeri:
                1. NEGATIVE_PRODUCT_PRICE (expected: "BUSINESS_RULE_EXCEPTION")
                2. INSUFFICIENT_STOCK_OUT (expected: "BUSINESS_RULE_EXCEPTION")
                3. INVALID_SELF_TRANSFER (expected: "BUSINESS_RULE_EXCEPTION")
                4. UNAUTHORIZED_STAFF_ACTION (expected: "HTTP_403", endpoint: /users, /audit-logs, /products, /warehouses veya /customers)

                JSON şeması:
                {
                  "summary": "Türkçe kısa değerlendirme",
                  "scenarios": [
                    {
                      "action": "NEGATIVE_PRODUCT_PRICE",
                      "description": "Senaryo açıklaması",
                      "expected": "BUSINESS_RULE_EXCEPTION",
                      "params": { "unitCost": -50, "salePrice": 100, "quantity": 999999, "endpoint": "/users" }
                    }
                  ]
                }
                """.formatted(surefireSummary, codeContext);

        Map<String, Object> scenarioItemSchema = Map.of(
                "type", "OBJECT",
                "properties", Map.of(
                        "action", Map.of(
                                "type", "STRING",
                                "enum", List.of(
                                        "NEGATIVE_PRODUCT_PRICE",
                                        "INSUFFICIENT_STOCK_OUT",
                                        "INVALID_SELF_TRANSFER",
                                        "UNAUTHORIZED_STAFF_ACTION"
                                )
                        ),
                        "description", Map.of("type", "STRING"),
                        "expected", Map.of(
                                "type", "STRING",
                                "enum", List.of("BUSINESS_RULE_EXCEPTION", "HTTP_403")
                        ),
                        "params", Map.of(
                                "type", "OBJECT",
                                "properties", Map.of(
                                        "unitCost", Map.of("type", "NUMBER"),
                                        "salePrice", Map.of("type", "NUMBER"),
                                        "quantity", Map.of("type", "INTEGER"),
                                        "endpoint", Map.of("type", "STRING")
                                )
                        )
                ),
                "required", List.of("action", "description", "expected", "params")
        );

        Map<String, Object> responseSchema = Map.of(
                "type", "OBJECT",
                "properties", Map.of(
                        "summary", Map.of("type", "STRING"),
                        "scenarios", Map.of(
                                "type", "ARRAY",
                                "items", scenarioItemSchema
                        )
                ),
                "required", List.of("summary", "scenarios")
        );

        String requestBody = objectMapper.writeValueAsString(Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "responseSchema", responseSchema
                )
        ));

        String envModel = System.getenv("GEMINI_MODEL");
        String primaryModel = (envModel != null && !envModel.isBlank()) ? envModel.trim() : DEFAULT_GEMINI_MODEL;
        LinkedHashSet<String> modelCandidates = new LinkedHashSet<>(List.of(
                primaryModel, "gemini-3.8-flash"
        ));

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        String lastRawText = "";
        String summary = "Özet üretilmedi.";
        JsonNode scenarios = null;
        int maxParseAttempts = 3; // 1 ilk deneme + en fazla 2 yeniden deneme

        for (int parseAttempt = 1; parseAttempt <= maxParseAttempts; parseAttempt++) {
            HttpResponse<String> response = sendWithModelFallback(
                    client, modelCandidates, apiKey.trim(), requestBody);
            if (response.statusCode() != 200) {
                fail("Gemini API HTTP " + response.statusCode() + " hatası döndü: " + previewRaw(response.body(), 500));
            }

            JsonNode root = objectMapper.readTree(response.body());
            lastRawText = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
            String cleanedJson = stripMarkdownFences(lastRawText);
            if (cleanedJson.isBlank()) {
                continue;
            }

            try {
                JsonNode agentPayload = objectMapper.readTree(cleanedJson);
                if (agentPayload.isObject()) {
                    summary = agentPayload.path("summary").asText("Özet üretilmedi.");
                } else {
                    summary = "Gemini API doğrudan senaryo dizisi üretti.";
                }
                JsonNode extracted = extractScenariosArray(agentPayload);
                if (hasFourValidDistinctScenarios(extracted)) {
                    scenarios = extracted;
                    break;
                }
                scenarios = extracted;
            } catch (Exception ignored) {
                // Geçersiz JSON durumunda yeniden deneme yapılır
            }
        }

        if (scenarios == null || !hasFourValidDistinctScenarios(scenarios)) {
            int count = scenarios != null && scenarios.isArray() ? scenarios.size() : 0;
            fail("Gemini API 3 deneme sonunda 4 geçerli ve farklı senaryo üretemedi (gelen sayı: "
                    + count + "). Ham yanıt (ilk 500 karakter): " + previewRaw(lastRawText, 500));
        }

        Set<String> seenActions = new HashSet<>();
        List<String> reportRows = new ArrayList<>();
        List<String> failures = new ArrayList<>();

        int index = 1;
        for (JsonNode scenario : scenarios) {
            String action = scenario.path("action").asText();
            String description = scenario.path("description").asText();
            String aiExpected = scenario.path("expected").asText();
            JsonNode params = scenario.path("params");

            if (!seenActions.add(action)) {
                failures.add("Tekrar eden senaryo aksiyonu tespit edildi: " + action);
            }

            ScenarioResult result = executeScenario(index, action, aiExpected, params);
            reportRows.add(String.format("| %d | `%s` | %s | `%s` | `%s` | %s | %s | %s |",
                    index, action, description.replace("|", "/"),
                    result.aiSuggestedParam(), result.executedParam(),
                    result.expectedOutcome(), result.actualOutcome(),
                    result.passed() ? "PASS" : "FAIL"));

            if (!result.passed()) {
                failures.add("Senaryo #" + index + " (" + action + ") başarısız: " + result.actualOutcome());
            }
            index++;
        }

        if (!seenActions.containsAll(REQUIRED_ACTIONS)) {
            Set<String> missing = new HashSet<>(REQUIRED_ACTIONS);
            missing.removeAll(seenActions);
            failures.add("Zorunlu aksiyon tipleri eksik: " + missing);
        }

        StringBuilder report = new StringBuilder();
        report.append("## Değerlendirme Özeti\n\n").append(summary).append("\n\n");
        report.append("## Çalıştırılan Dinamik Senaryolar\n\n");
        report.append("| # | Aksiyon | Açıklama | AI Önerilen Parametre | Yürütülen Parametre | Beklenen Sonuç | Gerçekleşen Sonuç | Durum |\n");
        report.append("|---|---|---|---|---|---|---|---|\n");
        reportRows.forEach(r -> report.append(r).append("\n"));

        System.out.println("========== STOCKPILOT AI TEST AGENT RAPORU ==========");
        System.out.println(report);
        System.out.println("=====================================================");

        writeReports(report.toString());

        if (!failures.isEmpty()) {
            fail("AI Test Ajanı doğrulama hatası:\n" + String.join("\n", failures));
        }
    }

    private ScenarioResult executeScenario(int index, String action, String aiExpected, JsonNode params) {
        try {
            switch (action) {
                case "NEGATIVE_PRODUCT_PRICE" -> {
                    BigDecimal unitCost = BigDecimal.valueOf(params.path("unitCost").asDouble(-50.0));
                    BigDecimal salePrice = BigDecimal.valueOf(params.path("salePrice").asDouble(-10.0));
                    String aiParam = "unitCost=" + unitCost + ", salePrice=" + salePrice;
                    if (unitCost.compareTo(BigDecimal.ZERO) >= 0 && salePrice.compareTo(BigDecimal.ZERO) >= 0) {
                        unitCost = new BigDecimal("-50.00");
                    }
                    String execParam = "unitCost=" + unitCost + ", salePrice=" + salePrice;
                    String expected = "BUSINESS_RULE_EXCEPTION";
                    if (!matchesExactExpected(aiExpected, expected)) {
                        return new ScenarioResult(aiParam, execParam, expected,
                                "AI beklenen çıktısı uyumsuz: " + aiExpected, false);
                    }
                    Long catId = categoryRepository.findAll().get(0).getId();
                    Long unitId = unitOfMeasureRepository.findAll().get(0).getId();
                    try {
                        masterDataService.saveProduct(null, "SKU-AI-" + index + "-" + System.currentTimeMillis(),
                                "AI Negatif Ürün", catId, unitId, unitCost, salePrice, 5, "admin");
                        return new ScenarioResult(aiParam, execParam, expected, "İstisna fırlatılmadı (kabul edildi)", false);
                    } catch (BusinessRuleException ex) {
                        return new ScenarioResult(aiParam, execParam, expected, "BUSINESS_RULE_EXCEPTION (" + ex.getMessage() + ")", true);
                    }
                }
                case "INSUFFICIENT_STOCK_OUT" -> {
                    int aiQty = params.path("quantity").asInt(999999);
                    StockBalance positiveBalance = stockBalanceRepository.findAll().stream()
                            .filter(b -> b.getProduct() != null && b.getProduct().isActive()
                                    && b.getWarehouse() != null && b.getWarehouse().isActive()
                                    && b.getZone() != null && b.getZone().isActive()
                                    && b.getAvailableQuantity() > 0)
                            .findFirst()
                            .orElse(null);

                    Warehouse wh;
                    StorageZone zone;
                    Product product;
                    int available;
                    int boundaryQty;
                    if (positiveBalance != null && positiveBalance.getAvailableQuantity() < Integer.MAX_VALUE) {
                        wh = positiveBalance.getWarehouse();
                        zone = positiveBalance.getZone();
                        product = positiveBalance.getProduct();
                        available = positiveBalance.getAvailableQuantity();
                        boundaryQty = available + 1;
                    } else {
                        Long catId = categoryRepository.findAll().get(0).getId();
                        Long unitId = unitOfMeasureRepository.findAll().get(0).getId();
                        product = masterDataService.saveProduct(null, "SKU-AI-ZERO-" + System.currentTimeMillis(),
                                "AI Sıfır Stok Ürün", catId, unitId, BigDecimal.TEN, BigDecimal.TEN, 1, "admin");
                        wh = warehouseRepository.findByActiveTrue().get(0);
                        zone = storageZoneRepository.findByWarehouseIdAndActiveTrue(wh.getId()).get(0);
                        available = 0;
                        boundaryQty = 1;
                    }
                    String aiParam = "sku=" + product.getSku() + ", aiQty=" + aiQty;
                    String execParam = "sku=" + product.getSku() + ", available=" + available + ", testQty=" + boundaryQty;
                    String expected = "BUSINESS_RULE_EXCEPTION";
                    if (!matchesExactExpected(aiExpected, expected)) {
                        return new ScenarioResult(aiParam, execParam, expected,
                                "AI beklenen çıktısı uyumsuz: " + aiExpected, false);
                    }
                    try {
                        stockService.recordManualMovement(product.getId(), wh.getId(), zone.getId(),
                                MovementType.OUT, boundaryQty, "AI Sınır Stok Testi", "manager");
                        return new ScenarioResult(aiParam, execParam, expected, "İstisna fırlatılmadı (çıkış yapıldı)", false);
                    } catch (BusinessRuleException ex) {
                        return new ScenarioResult(aiParam, execParam, expected, "BUSINESS_RULE_EXCEPTION (" + ex.getMessage() + ")", true);
                    }
                }
                case "INVALID_SELF_TRANSFER" -> {
                    int qty = Math.max(1, params.path("quantity").asInt(5));
                    Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
                    StorageZone zone = storageZoneRepository.findByWarehouseIdAndActiveTrue(wh.getId()).get(0);
                    Product product = productRepository.findByActiveTrue().get(0);
                    String paramSummary = wh.getCode() + "/" + zone.getZoneCode() + " -> aynı hedef, qty=" + qty;
                    String expected = "BUSINESS_RULE_EXCEPTION";
                    if (!matchesExactExpected(aiExpected, expected)) {
                        return new ScenarioResult(paramSummary, paramSummary, expected,
                                "AI beklenen çıktısı uyumsuz: " + aiExpected, false);
                    }
                    try {
                        stockService.transferStock(product.getId(), wh.getId(), zone.getId(),
                                wh.getId(), zone.getId(), qty, "AI Self Transfer", "manager");
                        return new ScenarioResult(paramSummary, paramSummary, expected, "İstisna fırlatılmadı (transfer yapıldı)", false);
                    } catch (BusinessRuleException ex) {
                        return new ScenarioResult(paramSummary, paramSummary, expected, "BUSINESS_RULE_EXCEPTION (" + ex.getMessage() + ")", true);
                    }
                }
                case "UNAUTHORIZED_STAFF_ACTION" -> {
                    String requestedEndpoint = params.path("endpoint").asText("/users");
                    String target = RESTRICTED_STAFF_ENDPOINTS.contains(requestedEndpoint) ? requestedEndpoint : "/users";
                    String aiParam = "GET " + requestedEndpoint + " (STAFF)";
                    String execParam = "GET " + target + " (STAFF)";
                    String expected = "HTTP_403";
                    if (!matchesExactExpected(aiExpected, expected)) {
                        return new ScenarioResult(aiParam, execParam, expected,
                                "AI beklenen çıktısı uyumsuz: " + aiExpected, false);
                    }
                    MvcResult mvcResult = mockMvc.perform(get(target).with(user("staff").roles("STAFF"))).andReturn();
                    int status = mvcResult.getResponse().getStatus();
                    return new ScenarioResult(aiParam, execParam, expected, "HTTP_" + status, status == 403);
                }
                default -> {
                    return new ScenarioResult("-", "-", "Geçerli aksiyon", "Bilinmeyen aksiyon tipi: " + action, false);
                }
            }
        } catch (Exception ex) {
            return new ScenarioResult("-", "-", "Beklenen hata", "Beklenmeyen hata: " + ex.getMessage(), false);
        }
    }

    private boolean matchesExactExpected(String aiExpected, String requiredConstant) {
        return aiExpected != null && requiredConstant.equalsIgnoreCase(aiExpected.trim());
    }

    private HttpResponse<String> sendWithModelFallback(
            HttpClient client, Set<String> modelCandidates, String apiKey, String requestBody)
            throws IOException, InterruptedException {
        HttpResponse<String> lastResponse = null;
        for (String model : modelCandidates) {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(GEMINI_ENDPOINT_TEMPLATE.formatted(model)))
                    .timeout(Duration.ofSeconds(60))
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();
            lastResponse = sendWithTransientRetry(client, request);
            int status = lastResponse.statusCode();
            if (status == 401 || status == 403) {
                return lastResponse;
            }
            if (status != 503 && status != 429 && status != 404) {
                return lastResponse;
            }
            Thread.sleep(2000);
        }
        return lastResponse;
    }

    private HttpResponse<String> sendWithTransientRetry(HttpClient client, HttpRequest request)
            throws IOException, InterruptedException {
        HttpResponse<String> response = null;
        int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 503 && response.statusCode() != 429) {
                return response;
            }
            if (attempt < maxAttempts) {
                Thread.sleep(3000);
            }
        }
        return response;
    }

    private JsonNode extractScenariosArray(JsonNode agentPayload) {
        if (agentPayload == null) {
            return objectMapper.createArrayNode();
        }
        if (agentPayload.isArray()) {
            return agentPayload;
        }
        if (agentPayload.isObject()) {
            for (String key : List.of("scenarios", "tests", "testCases")) {
                JsonNode candidate = agentPayload.get(key);
                if (candidate != null && candidate.isArray()) {
                    return candidate;
                }
            }
            Iterator<Map.Entry<String, JsonNode>> fields = agentPayload.fields();
            while (fields.hasNext()) {
                JsonNode value = fields.next().getValue();
                if (value != null && value.isArray()) {
                    return value;
                }
            }
        }
        return objectMapper.createArrayNode();
    }

    private boolean hasFourValidDistinctScenarios(JsonNode scenarios) {
        if (scenarios == null || !scenarios.isArray() || scenarios.size() < 4) {
            return false;
        }
        Set<String> actions = new HashSet<>();
        for (JsonNode s : scenarios) {
            String action = s.path("action").asText("");
            if (REQUIRED_ACTIONS.contains(action)) {
                actions.add(action);
            }
        }
        return actions.containsAll(REQUIRED_ACTIONS);
    }

    private String previewRaw(String raw, int maxLen) {
        if (raw == null) {
            return "";
        }
        return raw.length() <= maxLen ? raw : raw.substring(0, maxLen) + "...";
    }

    private String stripMarkdownFences(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        trimmed = trimmed.replaceAll("(?s)^```(?:json)?\\s*", "");
        trimmed = trimmed.replaceAll("(?s)\\s*```$", "");
        return trimmed.trim();
    }

    private void writeReports(String content) throws IOException {
        Path reportPath = Path.of("target", "ai-test-report.md");
        Files.createDirectories(reportPath.getParent());
        Files.writeString(reportPath, "# StockPilot AI Test Ajanı Raporu\n\n" + content + "\n");

        String stepSummary = System.getenv("GITHUB_STEP_SUMMARY");
        if (stepSummary != null && !stepSummary.isBlank()) {
            Files.writeString(
                    Path.of(stepSummary),
                    "\n## StockPilot AI Test Ajanı Raporu\n\n" + content + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND
            );
        }
    }

    private String collectSurefireSummary() throws Exception {
        Path reportsDir = Path.of("target", "surefire-reports");
        if (!Files.exists(reportsDir)) {
            return "Surefire rapor dizini bulunamadı (target/surefire-reports).";
        }

        int totalTests = 0;
        int totalFailures = 0;
        int totalErrors = 0;
        int totalSkipped = 0;
        List<String> classLines = new ArrayList<>();

        try (Stream<Path> files = Files.list(reportsDir)) {
            List<Path> xmlFiles = files
                    .filter(p -> p.getFileName().toString().startsWith("TEST-") && p.toString().endsWith(".xml"))
                    .sorted()
                    .toList();

            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            for (Path xml : xmlFiles) {
                Document doc = factory.newDocumentBuilder().parse(xml.toFile());
                Element suite = doc.getDocumentElement();
                String name = suite.getAttribute("name");
                int tests = Integer.parseInt(suite.getAttribute("tests"));
                int failures = Integer.parseInt(suite.getAttribute("failures"));
                int errors = Integer.parseInt(suite.getAttribute("errors"));
                int skipped = Integer.parseInt(suite.getAttribute("skipped"));

                totalTests += tests;
                totalFailures += failures;
                totalErrors += errors;
                totalSkipped += skipped;

                classLines.add(String.format("- %s: tests=%d, failures=%d, errors=%d, skipped=%d",
                        name, tests, failures, errors, skipped));
            }
        }

        return String.format("Toplam: tests=%d, failures=%d, errors=%d, skipped=%d%n%s",
                totalTests, totalFailures, totalErrors, totalSkipped, String.join("\n", classLines));
    }

    private String collectCodeContext() throws IOException {
        StringBuilder sb = new StringBuilder();
        appendDirectorySummary(sb, Path.of("src", "main", "java", "com", "stockpilot", "service"));
        appendDirectorySummary(sb, Path.of("src", "main", "java", "com", "stockpilot", "security"));
        appendDirectorySummary(sb, Path.of("src", "main", "java", "com", "stockpilot", "controller"));
        return sb.toString();
    }

    private void appendDirectorySummary(StringBuilder sb, Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                List<String> lines = Files.readAllLines(file);
                sb.append("### ").append(file.getFileName()).append(" (").append(lines.size()).append(" satır)\n");
                lines.stream()
                        .filter(l -> l.contains("public ") || l.contains("@PreAuthorize") || l.contains("@Transactional"))
                        .limit(15)
                        .forEach(l -> sb.append("  ").append(l.trim()).append("\n"));
            }
        }
    }

    private record ScenarioResult(
            String aiSuggestedParam,
            String executedParam,
            String expectedOutcome,
            String actualOutcome,
            boolean passed
    ) {
    }
}
