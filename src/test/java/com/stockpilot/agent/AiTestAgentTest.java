package com.stockpilot.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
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
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.fail;

class AiTestAgentTest {

    private static final String DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite";
    private static final String GEMINI_ENDPOINT_TEMPLATE =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void analyzeTestResultsAndCodeQualityWithGemini() throws Exception {
        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            fail("GEMINI_API_KEY ortam değişkeni tanımlı değil veya boş. AI Test Ajanı pipeline'ı durdurdu.");
        }

        String surefireSummary = collectSurefireSummary();
        String codeContext = collectServiceAndSecurityContext();

        String prompt = """
                Sen StockPilot (Spring Boot 3.4.1 / Java 23, 17 tablo, 18 ekran, 3 rol: ADMIN, MANAGER, STAFF)
                projesinin kıdemli QA ve Güvenlik Denetçisisin.
                Aşağıdaki JUnit test raporlarını ve servis/güvenlik katmanı özetini incele:

                === JUNIT TEST RAPORLARI ===
                %s

                === SERVİS VE GÜVENLİK BAĞLAMI ===
                %s

                Lütfen Türkçe olarak kısa ve yapılandırılmış bir denetim raporu üret:
                1. Test Kapsamı Değerlendirmesi (17 tablo, 18 ekran, 3 rol, stok rezervasyonu/iadesi).
                2. Önerilen Uç (Edge-Case) Test Senaryoları.
                3. Son satırda kesin kalite kararını YALNIZCA şu iki etiketten biriyle belirt:
                   STATUS: PASS
                   veya
                   STATUS: CRITICAL_FAILURE
                """.formatted(surefireSummary, codeContext);

        String requestBody = objectMapper.writeValueAsString(Map.of(
                "contents", List.of(Map.of(
                        "parts", List.of(Map.of("text", prompt))
                ))
        ));

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        String envModel = System.getenv("GEMINI_MODEL");
        String model = (envModel != null && !envModel.isBlank()) ? envModel.trim() : DEFAULT_GEMINI_MODEL;
        String endpoint = GEMINI_ENDPOINT_TEMPLATE.formatted(model);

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

        if (response.statusCode() == 503 || response.statusCode() == 429) {
            String fallbackNotice = "WARNING: Gemini API geçici yoğunluk nedeniyle HTTP "
                    + response.statusCode() + " döndürdü (3 deneme). Pipeline geçici API yoğunluğu nedeniyle durdurulmadı.\n\n"
                    + "Surefire Özeti:\n" + surefireSummary;
            System.out.println(fallbackNotice);
            writeReports(fallbackNotice);
            return;
        }

        if (response.statusCode() != 200) {
            fail("Gemini API HTTP " + response.statusCode() + " hatası döndü: " + response.body());
        }

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
        if (textNode.isMissingNode() || textNode.asText().isBlank()) {
            fail("Gemini API geçerli bir analiz metni döndürmedi: " + response.body());
        }

        String analysisReport = textNode.asText();
        System.out.println("========== STOCKPILOT AI TEST AGENT RAPORU ==========");
        System.out.println(analysisReport);
        System.out.println("=====================================================");

        writeReports(analysisReport);

        if (analysisReport.contains("STATUS: CRITICAL_FAILURE") || !analysisReport.contains("STATUS: PASS")) {
            fail("AI Test Ajanı kritik kalite/güvenlik uyarısı verdi veya STATUS: PASS üretmedi.");
        }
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

    private String collectServiceAndSecurityContext() throws IOException {
        StringBuilder sb = new StringBuilder();
        appendDirectorySummary(sb, Path.of("src", "main", "java", "com", "stockpilot", "service"));
        appendDirectorySummary(sb, Path.of("src", "main", "java", "com", "stockpilot", "security"));
        appendDirectorySummary(sb, Path.of("src", "main", "java", "com", "stockpilot", "config"));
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
                        .limit(20)
                        .forEach(l -> sb.append("  ").append(l.trim()).append("\n"));
            }
        }
    }
}
