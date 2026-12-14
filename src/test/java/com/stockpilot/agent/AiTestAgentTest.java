package com.stockpilot.agent;

import com.stockpilot.repository.StockRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.servlet.session.tracking-modes=cookie"
)
class AiTestAgentTest {

    @LocalServerPort
    private int port;

    @Autowired
    private StockRepository stockRepository;

    @Test
    void aiAgentGeneratesAndExecutesMissingEdgeCaseTestsAndProducesReport() throws Exception {
        AiTestAgent agent = new AiTestAgent(stockRepository, port);
        AiTestAgent.AgentRunResult result = agent.run();

        Path reportPath = result.reportPath();
        assertThat(Files.exists(reportPath))
                .as("ai-test-report.md dosyası oluşturulmalıdır")
                .isTrue();

        String reportContent = Files.readString(reportPath, StandardCharsets.UTF_8);
        assertThat(reportContent).isNotBlank();
        assertThat(reportContent).contains("Analiz Edilen Gereksinimler ve Mevcut Test Kapsamı");
        assertThat(reportContent).contains("AI Agent Tarafından Tespit Edilen Eksik Senaryolar");
        assertThat(reportContent).contains("Dinamik Olarak Çalıştırılan Testlerin Yürütme Sonuçları");
        assertThat(reportContent).contains("Hata Durumları ve Logların Kök Neden Analizi");
        assertThat(reportContent).contains("CI/CD Kalite Kapısı (Quality Gate) Kararı");

        assertThat(result.generatedScenarios()).hasSizeGreaterThanOrEqualTo(4);
        assertThat(result.hasCriticalSystemError())
                .as("Dinamik AI test yürütmesinde kritik sistem hatası (HTTP 500 veya negatif stok) olmamalıdır")
                .isFalse();
    }
}
