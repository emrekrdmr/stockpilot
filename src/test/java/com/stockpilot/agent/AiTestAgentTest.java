package com.stockpilot.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockpilot.entity.Product;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    private static final Set<String> RESTRICTED_STAFF_ENDPOINTS = Set.of(
            "/users", "/audit-logs", "/products", "/categories", "/warehouses", "/zones", "/suppliers", "/customers"
    );

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired private MockMvc mockMvc;
    @Autowired private MasterDataService masterDataService;
    @Autowired private StockService stockService;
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
                Aşağıdaki JUnit raporlarını ve kaynak kod özetini inceleyerek, çalıştırılabilir en az 4 adet sınır/negatif test senaryosu üret.

                === JUNIT TEST RAPORLARI ===
                %s

                === KOD BAĞLAMI ===
                %s

                YANIT FORMATI: Sadece geçerli JSON döndür (markdown veya ek açıklama ekleme).
                İzin verilen action değerleri:
                - NEGATIVE_PRODUCT_PRICE (negatif unitCost veya salePrice ile ürün kaydetme denemesi)
                - INSUFFICIENT_STOCK_OUT (mevcut stoktan yüksek miktarda OUT hareketi denemesi)
                - INVALID_SELF_TRANSFER (aynı depo ve aynı bölgeye transfer denemesi)
                - UNAUTHORIZED_STAFF_ACTION (STAFF rolü ile yetkisiz URL erişimi: /users, /audit-logs, /products, /warehouses, /customers)

                JSON şeması:
                {
                  "summary": "Türkçe kısa değerlendirme",
                  "scenarios": [
                    {
                      "action": "NEGATIVE_PRODUCT_PRICE",
                      "description": "Senaryo açıklaması",
                      "expected": "BusinessRuleException",
                      "params": { "unitCost": -50, "salePrice": 100, "quantity": 999999, "endpoint": "/users" }
                    }
                  ]
                }
                """.formatted(surefireSummary, codeContext);

        String requestBody = objectMapper.writeValueAsString(Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of("responseMimeType", "application/json")
        ));

        String envModel = System.getenv("GEMINI_MODEL");
        String model = (envModel != null && !envModel.isBlank()) ? envModel.trim() : DEFAULT_GEMINI_MODEL;
        String endpoint = GEMINI_ENDPOINT_TEMPLATE.formatted(model);

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey.trim())
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        HttpResponse<String> response = null;
        int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 503 && response.statusCode() != 429) {
                break;
            }
            if (attempt < maxAttempts) {
                Thread.sleep(3000);
            }
        }

        if (response.statusCode() != 200) {
            fail("Gemini API HTTP " + response.statusCode() + " hatası döndü (3 deneme sonrası): " + response.body());
        }

        JsonNode root = objectMapper.readTree(response.body());
        String rawJson = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
        String cleanedJson = stripMarkdownFences(rawJson);
        if (cleanedJson.isBlank()) {
            fail("Gemini API boş JSON yanıtı döndürdü.");
        }

        JsonNode agentPayload = objectMapper.readTree(cleanedJson);
        String summary = agentPayload.path("summary").asText("Özet üretilmedi.");
        JsonNode scenarios = agentPayload.path("scenarios");
        if (!scenarios.isArray() || scenarios.size() < 4) {
            fail("Gemini API en az 4 senaryo üretmeliydi, gelen sayı: " + scenarios.size());
        }

        List<String> reportRows = new ArrayList<>();
        List<String> failures = new ArrayList<>();

        int index = 1;
        for (JsonNode scenario : scenarios) {
            String action = scenario.path("action").asText();
            String description = scenario.path("description").asText();
            String expected = scenario.path("expected").asText();
            JsonNode params = scenario.path("params");

            ScenarioResult result = executeScenario(index, action, params);
            reportRows.add(String.format("| %d | `%s` | %s | `%s` | %s | %s | %s |",
                    index, action, description.replace("|", "/"),
                    result.inputSummary(), expected, result.actualOutcome(),
                    result.passed() ? "PASS" : "FAIL"));

            if (!result.passed()) {
                failures.add("Senaryo #" + index + " (" + action + ") başarısız: " + result.actualOutcome());
            }
            index++;
        }

        StringBuilder report = new StringBuilder();
        report.append("## Değerlendirme Özeti\n\n").append(summary).append("\n\n");
        report.append("## Çalıştırılan Dinamik Senaryolar\n\n");
        report.append("| # | Aksiyon | Açıklama | Girdi | Beklenen | Gerçekleşen | Sonuç |\n");
        report.append("|---|---|---|---|---|---|---|\n");
        reportRows.forEach(r -> report.append(r).append("\n"));

        System.out.println("========== STOCKPILOT AI TEST AGENT RAPORU ==========");
        System.out.println(report);
        System.out.println("=====================================================");

        writeReports(report.toString());

        if (!failures.isEmpty()) {
            fail("AI Test Ajanı senaryolarından başarısız olanlar var:\n" + String.join("\n", failures));
        }
    }

    private ScenarioResult executeScenario(int index, String action, JsonNode params) {
        try {
            switch (action) {
                case "NEGATIVE_PRODUCT_PRICE" -> {
                    BigDecimal unitCost = BigDecimal.valueOf(params.path("unitCost").asDouble(-50.0));
                    BigDecimal salePrice = BigDecimal.valueOf(params.path("salePrice").asDouble(-10.0));
                    if (unitCost.compareTo(BigDecimal.ZERO) >= 0 && salePrice.compareTo(BigDecimal.ZERO) >= 0) {
                        unitCost = new BigDecimal("-50.00");
                    }
                    Long catId = categoryRepository.findAll().get(0).getId();
                    Long unitId = unitOfMeasureRepository.findAll().get(0).getId();
                    String input = "unitCost=" + unitCost + ", salePrice=" + salePrice;
                    try {
                        masterDataService.saveProduct(null, "SKU-AI-" + index + "-" + System.currentTimeMillis(),
                                "AI Negatif Ürün", catId, unitId, unitCost, salePrice, 5, "admin");
                        return new ScenarioResult(input, "İstisna fırlatılmadı (kabul edildi)", false);
                    } catch (BusinessRuleException ex) {
                        return new ScenarioResult(input, "BusinessRuleException: " + ex.getMessage(), true);
                    }
                }
                case "INSUFFICIENT_STOCK_OUT" -> {
                    int qty = Math.max(100000, params.path("quantity").asInt(999999));
                    Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
                    StorageZone zone = storageZoneRepository.findByWarehouseIdAndActiveTrue(wh.getId()).get(0);
                    Product product = productRepository.findByActiveTrue().get(0);
                    String input = "sku=" + product.getSku() + ", qty=" + qty;
                    try {
                        stockService.recordManualMovement(product.getId(), wh.getId(), zone.getId(),
                                MovementType.OUT, qty, "AI Test Yetersiz Stok", "manager");
                        return new ScenarioResult(input, "İstisna fırlatılmadı (çıkış yapıldı)", false);
                    } catch (BusinessRuleException ex) {
                        return new ScenarioResult(input, "BusinessRuleException: " + ex.getMessage(), true);
                    }
                }
                case "INVALID_SELF_TRANSFER" -> {
                    int qty = Math.max(1, params.path("quantity").asInt(5));
                    Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
                    StorageZone zone = storageZoneRepository.findByWarehouseIdAndActiveTrue(wh.getId()).get(0);
                    Product product = productRepository.findByActiveTrue().get(0);
                    String input = wh.getCode() + "/" + zone.getZoneCode() + " -> aynı hedef, qty=" + qty;
                    try {
                        stockService.transferStock(product.getId(), wh.getId(), zone.getId(),
                                wh.getId(), zone.getId(), qty, "AI Self Transfer", "manager");
                        return new ScenarioResult(input, "İstisna fırlatılmadı (transfer yapıldı)", false);
                    } catch (BusinessRuleException ex) {
                        return new ScenarioResult(input, "BusinessRuleException: " + ex.getMessage(), true);
                    }
                }
                case "UNAUTHORIZED_STAFF_ACTION" -> {
                    String requestedEndpoint = params.path("endpoint").asText("/users");
                    String target = RESTRICTED_STAFF_ENDPOINTS.contains(requestedEndpoint) ? requestedEndpoint : "/users";
                    MvcResult mvcResult = mockMvc.perform(get(target).with(user("staff").roles("STAFF"))).andReturn();
                    int status = mvcResult.getResponse().getStatus();
                    return new ScenarioResult("GET " + target + " (STAFF)", "HTTP " + status, status == 403);
                }
                default -> {
                    return new ScenarioResult("-", "Bilinmeyen aksiyon tipi: " + action, false);
                }
            }
        } catch (Exception ex) {
            return new ScenarioResult("-", "Beklenmeyen hata: " + ex.getMessage(), false);
        }
    }

    private String stripMarkdownFences(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                return trimmed.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return trimmed;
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

    private record ScenarioResult(String inputSummary, String actualOutcome, boolean passed) {
    }
}
