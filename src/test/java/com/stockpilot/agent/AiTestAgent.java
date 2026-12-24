package com.stockpilot.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockpilot.model.Stock;
import com.stockpilot.repository.StockRepository;
import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class AiTestAgent {

    private static final String GEMINI_ENDPOINT_TEMPLATE =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s";
    private static final List<String> GEMINI_MODELS = List.of(
            "gemini-3.5-flash-lite",
            "gemini-3.5-flash"
    );
    private static final int MAX_ATTEMPTS = 8;
    private static final long[] RETRY_DELAYS_SECONDS = {4, 6, 8, 10, 12, 15, 15};

    private final ObjectMapper objectMapper;
    private final HttpClient llmHttpClient;
    private final StockRepository stockRepository;
    private final int serverPort;

    public AiTestAgent(StockRepository stockRepository, int serverPort) {
        this.objectMapper = new ObjectMapper();
        this.llmHttpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        this.stockRepository = stockRepository;
        this.serverPort = serverPort;
    }

    public AgentRunResult run() throws IOException, InterruptedException {
        String apiKey = requireGeminiApiKey();

        // 1. Gereksinim, kod ve mevcut test analizi
        String serviceSource = readProjectFile("src/main/java/com/stockpilot/service/StockService.java");
        String controllerSource = readProjectFile("src/main/java/com/stockpilot/controller/StockController.java");
        String unitTestSource = readProjectFile("src/test/java/com/stockpilot/unit/StockServiceUnitTest.java");
        String integrationTestSource = readProjectFile("src/test/java/com/stockpilot/integration/StockIntegrationTest.java");
        String e2eTestSource = readProjectFile("src/test/java/com/stockpilot/e2e/StockE2ETest.java");

        // 2. LLM ile eksik test senaryosu üretimi (Structured JSON Output)
        List<GeneratedScenario> scenarios = generateMissingScenarios(
                apiKey, serviceSource, controllerSource, unitTestSource, integrationTestSource, e2eTestSource);

        if (scenarios.size() < 4) {
            throw new IllegalStateException(
                    "LLM en az 4 eksik test senaryosu üretmeliydi, üretilen adet: " + scenarios.size());
        }

        // 3. Üretilen senaryoların gerçek çalışan Spring Boot uygulaması üzerinde otonom çalıştırılması
        List<ScenarioExecutionResult> executionResults = executeScenarios(scenarios);

        // 4. Önceki surefire raporları + mevcut sonuçlar ile kök neden analizi ve raporlama
        String surefireSummary = collectSurefireReports();
        String markdownReport = generateAnalysisReport(
                apiKey, surefireSummary, scenarios, executionResults);

        Path reportPath = Path.of("ai-test-report.md");
        Files.writeString(reportPath, markdownReport, StandardCharsets.UTF_8);

        boolean hasCriticalError = executionResults.stream()
                .anyMatch(ScenarioExecutionResult::criticalSystemError);

        return new AgentRunResult(reportPath, scenarios, executionResults, hasCriticalError);
    }

    private String requireGeminiApiKey() {
        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "GEMINI_API_KEY ortam değişkeni tanımlı değil veya boş. "
                            + "AI Test Agent gerçek LLM API olmadan çalıştırılamaz.");
        }
        return apiKey.trim();
    }

    private String readProjectFile(String relativePath) throws IOException {
        Path path = Path.of(relativePath);
        if (!Files.exists(path)) {
            throw new IllegalStateException("Analiz edilecek dosya bulunamadı: " + path.toAbsolutePath());
        }
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private List<GeneratedScenario> generateMissingScenarios(
            String apiKey,
            String serviceSource,
            String controllerSource,
            String unitTestSource,
            String integrationTestSource,
            String e2eTestSource) throws IOException, InterruptedException {

        String prompt = """
                Sen kıdemli bir QA otomasyon ve güvenlik/sınır testi mühendisisin.
                Aşağıdaki StockPilot Spring Boot uygulamasının kaynak kodlarını ve mevcut testlerini analiz et.

                Sistem Mimarisi (15 Tablo, 3 Rol: ADMIN/MANAGER/STAFF, 17 Ekran):
                - Çekirdek Tablolar: Warehouse, Product, Stock, StockMovement
                - Genişletilmiş Tablolar: AppUser, Category, Brand, Supplier, Customer, Shelf, PurchaseOrder, SalesOrder, Shipment, StockAudit, AuditLog
                - Yeni Endpoint'ler: /categories, /brands, /suppliers, /customers, /shelves, /purchase-orders, /sales-orders, /shipments, /audits, /users

                Başlangıç Verileri (DataInitializer):
                - Depo ID 1: Merkez Depo (İstanbul), Depo ID 2: Şube Depo (Ankara)
                - Ürün ID 1: SP-1001 (fiyat: 2450.00), Ürün ID 2: SP-1002 (fiyat: 5800.00)
                - Tedarikçi ID 1, Müşteri ID 1, Satış Siparişi ID 1 mevcut

                [StockService.java]
                %s

                [StockController.java]
                %s

                [StockServiceUnitTest.java]
                %s

                [StockIntegrationTest.java]
                %s

                [StockE2ETest.java]
                %s

                GÖREV:
                Mevcut testlerde kapsanmayan EN AZ 4 kritik sınır/hata senaryosu (edge case) üret
                (örneğin: boş kategori/tedarikçi/müşteri adı, negatif raf kapasitesi, negatif sipariş tutarı,
                stok çıkışında yetersiz/sıfır miktar, mükerrer SKU ile ürün ekleme, var olmayan depo/ürün ID ile işlem vb.).

                YALNIZCA geçerli bir JSON dizisi (JSON array) döndür. Her eleman şu alanlara sahip olmalıdır:
                - "testName": string
                - "rationale": string (mevcut testlerde neden eksik olduğu ve neyi hedeflediği)
                - "endpoint": string ("/warehouses", "/products", "/stocks/in", "/stocks/out", "/stocks/transfer", "/categories", "/brands", "/suppliers", "/customers", "/shelves", "/purchase-orders", "/sales-orders", "/audits")
                - "method": string ("POST")
                - "formParams": object (string key -> string value, controller @RequestParam adlarıyla birebir uyumlu)
                - "expectedBehavior": string ("SUCCESS_REDIRECT" veya "VALIDATION_OR_BUSINESS_ERROR")
                """.formatted(serviceSource, controllerSource, unitTestSource, integrationTestSource, e2eTestSource);

        String rawJson = callGemini(apiKey, prompt, true);
        String cleanedJson = stripMarkdownCodeFences(rawJson);

        try {
            return objectMapper.readValue(cleanedJson, new TypeReference<List<GeneratedScenario>>() {});
        } catch (IOException ex) {
            throw new IllegalStateException("LLM çıktısı geçerli senaryo JSON formatında ayrıştırılamadı: " + rawJson, ex);
        }
    }

    private List<ScenarioExecutionResult> executeScenarios(List<GeneratedScenario> scenarios)
            throws IOException, InterruptedException {

        CookieManager cookieManager = new CookieManager();
        cookieManager.setCookiePolicy(CookiePolicy.ACCEPT_ALL);

        HttpClient appClient = HttpClient.newBuilder()
                .cookieHandler(cookieManager)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        String csrfToken = loginAsAdminAndFetchCsrf(appClient);
        List<ScenarioExecutionResult> results = new ArrayList<>();

        for (GeneratedScenario scenario : scenarios) {
            String formBody = encodeFormParams(scenario.formParams());
            if (csrfToken != null && !csrfToken.isBlank()) {
                formBody = formBody.isEmpty()
                        ? "_csrf=" + URLEncoder.encode(csrfToken, StandardCharsets.UTF_8)
                        : formBody + "&_csrf=" + URLEncoder.encode(csrfToken, StandardCharsets.UTF_8);
            }
            String targetUrl = "http://localhost:" + serverPort + scenario.endpoint();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(formBody))
                    .build();

            HttpResponse<String> response = appClient.send(request, HttpResponse.BodyHandlers.ofString());
            int statusCode = response.statusCode();
            String redirectBody = "";

            if (statusCode >= 300 && statusCode < 400) {
                String location = response.headers().firstValue("Location").orElse("/");
                URI redirectUri = location.startsWith("http")
                        ? URI.create(location)
                        : URI.create("http://localhost:" + serverPort + location);
                HttpRequest getAfterRedirect = HttpRequest.newBuilder()
                        .uri(redirectUri)
                        .timeout(Duration.ofSeconds(10))
                        .GET()
                        .build();
                HttpResponse<String> redirectResponse =
                        appClient.send(getAfterRedirect, HttpResponse.BodyHandlers.ofString());
                redirectBody = redirectResponse.body();
                if (redirectResponse.statusCode() >= 500) {
                    statusCode = redirectResponse.statusCode();
                }
            }

            boolean negativeStockDetected = stockRepository.findAll().stream()
                    .map(Stock::getQuantity)
                    .anyMatch(qty -> qty == null || qty < 0);

            boolean criticalError = statusCode >= 500 || negativeStockDetected;
            boolean passed = evaluateExpectation(scenario.expectedBehavior(), statusCode, redirectBody, criticalError);

            String detail = buildExecutionDetail(statusCode, redirectBody, negativeStockDetected);
            results.add(new ScenarioExecutionResult(scenario, statusCode, passed, criticalError, detail));
        }

        return results;
    }

    private String loginAsAdminAndFetchCsrf(HttpClient appClient) throws IOException, InterruptedException {
        HttpRequest loginGet = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + serverPort + "/login"))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        HttpResponse<String> loginPage = appClient.send(loginGet, HttpResponse.BodyHandlers.ofString());
        String loginCsrf = extractCsrfToken(loginPage.body());

        String loginBody = "username=admin&password=admin123"
                + (loginCsrf != null ? "&_csrf=" + URLEncoder.encode(loginCsrf, StandardCharsets.UTF_8) : "");

        HttpRequest loginPost = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + serverPort + "/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .timeout(Duration.ofSeconds(10))
                .POST(HttpRequest.BodyPublishers.ofString(loginBody))
                .build();
        appClient.send(loginPost, HttpResponse.BodyHandlers.ofString());

        HttpRequest homeGet = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + serverPort + "/"))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        HttpResponse<String> homePage = appClient.send(homeGet, HttpResponse.BodyHandlers.ofString());
        return extractCsrfToken(homePage.body());
    }

    private String extractCsrfToken(String html) {
        if (html == null) {
            return null;
        }
        String marker = "name=\"_csrf\" value=\"";
        int idx = html.indexOf(marker);
        if (idx < 0) {
            return null;
        }
        int start = idx + marker.length();
        int end = html.indexOf('"', start);
        return end > start ? html.substring(start, end) : null;
    }

    private boolean evaluateExpectation(
            String expectedBehavior, int statusCode, String redirectBody, boolean criticalError) {
        if (criticalError) {
            return false;
        }
        boolean hasAlertDanger = redirectBody.contains("alert-danger");
        boolean hasAlertSuccess = redirectBody.contains("alert-success");

        if ("SUCCESS_REDIRECT".equalsIgnoreCase(expectedBehavior)) {
            return statusCode >= 300 && statusCode < 400 && !hasAlertDanger && hasAlertSuccess;
        }
        // VALIDATION_OR_BUSINESS_ERROR
        boolean redirectedWithError = statusCode >= 300 && statusCode < 400 && hasAlertDanger;
        boolean clientValidationError = statusCode >= 400 && statusCode < 500;
        return redirectedWithError || clientValidationError;
    }

    private String buildExecutionDetail(int statusCode, String redirectBody, boolean negativeStockDetected) {
        if (negativeStockDetected) {
            return "KRİTİK HATA: Veritabanında negatif stok miktarı tespit edildi!";
        }
        if (statusCode >= 500) {
            return "KRİTİK HATA: HTTP " + statusCode + " sunucu hatası alındı.";
        }
        if (redirectBody.contains("alert-danger")) {
            return "HTTP " + statusCode + " -> Yönlendirme sonrası arayüzde hata uyarısı (.alert-danger) doğrulandı.";
        }
        if (redirectBody.contains("alert-success")) {
            return "HTTP " + statusCode + " -> Yönlendirme sonrası arayüzde başarı uyarısı (.alert-success) doğrulandı.";
        }
        return "HTTP " + statusCode + " yanıtı alındı.";
    }

    private String encodeFormParams(Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            return "";
        }
        return params.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                        + "="
                        + URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private String collectSurefireReports() throws IOException {
        Path reportsDir = Path.of("target/surefire-reports");
        if (!Files.exists(reportsDir)) {
            return "Önceki Surefire raporu bulunamadı.";
        }
        StringBuilder sb = new StringBuilder();
        try (Stream<Path> files = Files.list(reportsDir)) {
            List<Path> txtReports = files
                    .filter(p -> p.getFileName().toString().endsWith(".txt"))
                    .sorted()
                    .toList();
            for (Path report : txtReports) {
                sb.append("--- ").append(report.getFileName()).append(" ---\n");
                sb.append(Files.readString(report, StandardCharsets.UTF_8)).append("\n");
            }
        }
        return sb.isEmpty() ? "Surefire metin raporu bulunamadı." : sb.toString();
    }

    private String generateAnalysisReport(
            String apiKey,
            String surefireSummary,
            List<GeneratedScenario> scenarios,
            List<ScenarioExecutionResult> executionResults) throws IOException, InterruptedException {

        String resultsJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(executionResults);

        String prompt = """
                Aşağıdaki verileri kullanarak Türkçe, teknik ve kapsamlı bir Markdown raporu oluştur.
                Rapor KESİNLİKLE aşağıdaki 5 bölüm başlığını değiştirmeden, sabit şablona birebir uyarak içermelidir:
                ## 1. Analiz Edilen Gereksinimler ve Mevcut Test Kapsamı
                ## 2. AI Agent Tarafından Tespit Edilen Eksik Senaryolar
                ## 3. Dinamik Olarak Çalıştırılan Testlerin Yürütme Sonuçları
                ## 4. Hata Durumları ve Logların Kök Neden Analizi
                ## 5. CI/CD Kalite Kapısı (Quality Gate) Kararı

                Önceki Surefire Test Raporları:
                %s

                Dinamik Olarak Üretilen ve Çalıştırılan Senaryoların Sonuçları (JSON):
                %s

                Kurallar:
                - 3. bölümde mutlaka Markdown tablosu (Senaryo Adı | Endpoint | Beklenen | HTTP Kodu | Durum | Detay) kullan.
                - 5. bölümde kritik sistem hatası (HTTP 500 veya negatif stok) yoksa `PASS`, varsa `FAIL` kararını gerekçesiyle belirt.
                - Sadece Markdown içeriğini döndür.
                """.formatted(surefireSummary, resultsJson);

        return callGemini(apiKey, prompt, false);
    }

    private String callGemini(String apiKey, String prompt, boolean expectJson)
            throws IOException, InterruptedException {

        Map<String, Object> requestPayload = expectJson
                ? Map.of(
                        "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                        "generationConfig", Map.of("responseMimeType", "application/json"))
                : Map.of(
                        "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));

        String body = objectMapper.writeValueAsString(requestPayload);
        String encodedKey = URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
        String lastErrorMessage = "";
        int modelIndex = 0;

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String model = GEMINI_MODELS.get(modelIndex);
            String url = GEMINI_ENDPOINT_TEMPLATE.formatted(model, encodedKey);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(60))
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response;
            try {
                response = llmHttpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (IOException | InterruptedException ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                throw new IllegalStateException("Gemini API çağrısı sırasında ağ/bağlantı hatası oluştu.", ex);
            }

            int statusCode = response.statusCode();
            if (statusCode >= 200 && statusCode < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
                if (textNode.isMissingNode() || textNode.asText().isBlank()) {
                    throw new IllegalStateException("Gemini API yanıtında beklenen metin içeriği bulunamadı: " + response.body());
                }
                return textNode.asText();
            }

            lastErrorMessage = "Model=" + model + ", HTTP " + statusCode + " - " + response.body();
            if (statusCode == 404) {
                modelIndex = (modelIndex + 1) % GEMINI_MODELS.size();
                continue;
            }

            boolean isTransient = statusCode == 503 || statusCode == 429;
            if (!isTransient) {
                throw new IllegalStateException("Gemini API kalıcı hata yanıtı döndürdü (" + lastErrorMessage + ")");
            }

            if (attempt < MAX_ATTEMPTS - 1) {
                long delaySeconds = RETRY_DELAYS_SECONDS[Math.min(attempt, RETRY_DELAYS_SECONDS.length - 1)];
                Thread.sleep(delaySeconds * 1000L);
                if (attempt % 2 == 1) {
                    modelIndex = (modelIndex + 1) % GEMINI_MODELS.size();
                }
            }
        }

        throw new IllegalStateException(
                "Gemini API " + MAX_ATTEMPTS + " deneme sonrasında 503/429/404 nedeniyle yanıt vermedi. Son hata: " + lastErrorMessage);
    }

    private String stripMarkdownCodeFences(String raw) {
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

    public record GeneratedScenario(
            String testName,
            String rationale,
            String endpoint,
            String method,
            Map<String, String> formParams,
            String expectedBehavior) {
    }

    public record ScenarioExecutionResult(
            GeneratedScenario scenario,
            int httpStatus,
            boolean passed,
            boolean criticalSystemError,
            String detail) {
    }

    public record AgentRunResult(
            Path reportPath,
            List<GeneratedScenario> generatedScenarios,
            List<ScenarioExecutionResult> executionResults,
            boolean hasCriticalSystemError) {
    }
}
