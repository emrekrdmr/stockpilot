# StockPilot - Akıllı Depo ve Stok Yönetim Sistemi

**StockPilot**, Java 23 ve Spring Boot 3.4.1 kullanılarak geliştirilmiş; depolar arası stok takibi, stok girişi ve kural tabanlı stok transferi işlemlerini yöneten, 4 katmanlı otomatik test piramidine (Unit, Integration, Selenium E2E, Gemini AI Test Agent) ve uçtan uca GitHub Actions CI/CD hattına sahip bir web uygulamasıdır.

---

## Mimari Yapı

Uygulama temiz katmanlı mimari prensiplerine göre tasarlanmıştır:

- **`com.stockpilot.model`**: JPA varlıkları (`Warehouse`, `Product`, `Stock`, `StockMovement`, `MovementType`).
- **`com.stockpilot.repository`**: Spring Data JPA arayüzleri (`WarehouseRepository`, `ProductRepository`, `StockRepository`, `StockMovementRepository`).
- **`com.stockpilot.service`**: İş kurallarını ve `@Transactional` bütünlüğünü yöneten `StockService` (sıfır/negatif miktar engeli, aynı depo transfer engeli, yetersiz stokta `InsufficientStockException`).
- **`com.stockpilot.controller`**: Web isteklerini ve Thymeleaf form yönlendirmelerini yöneten `StockController`.
- **`com.stockpilot.config`**: İlk açılışta `"Merkez Depo"`, `"Şube Depo"` ve örnek ürünleri yükleyen `DataInitializer`.
- **`src/main/resources/templates/index.html`**: Bootstrap 5 tabanlı sade yönetim arayüzü.

---

## Yerel Kurulum ve Çalıştırma

Projede Maven Wrapper (`mvnw` / `mvnw.cmd`) bulunduğu için sisteminizde harici Maven kurulu olmasına gerek yoktur (JDK 23 yeterlidir).

```powershell
# Uygulamayı çalıştır
.\mvnw.cmd spring-boot:run
```

Uygulama başlatıldıktan sonra:
- **Web Arayüzü:** `http://localhost:8080/`
- **H2 Veritabanı Konsolu:** `http://localhost:8080/h2-console`

### Docker ile Çalıştırma

```bash
./mvnw package -DskipTests
docker build -t stockpilot:latest .
docker run -p 8080:8080 stockpilot:latest
```

---

## 4 Katmanlı Test Stratejisi

| Katman | Sınıf / Konum | Teknoloji | Çalıştırma Komutu |
| :--- | :--- | :--- | :--- |
| **1. Unit Tests** | `StockServiceUnitTest` | JUnit 5, Mockito | `.\mvnw.cmd test` |
| **2. Integration Tests** | `StockServiceTest`, `StockControllerTest`, `StockIntegrationTest` | Spring Boot Test, MockMvc, H2 | `.\mvnw.cmd test` |
| **3. Selenium E2E Tests** | `StockE2ETest` | Selenium 4, Headless Chrome | `.\mvnw.cmd test -Dtest=StockE2ETest` |
| **4. AI Agent Tests** | `AiTestAgent`, `AiTestAgentTest` | Java `HttpClient`, Gemini API | `.\mvnw.cmd test -Dtest=AiTestAgentTest` |

> **Not:** `AiTestAgentTest` gerçek LLM API (`GEMINI_API_KEY`) gerektirir; anahtar tanımlı değilse veya API başarısız olursa `IllegalStateException` fırlatarak pipeline'ı durdurur. Başarılı koşumda proje köküne `ai-test-report.md` raporunu üretir.

---

## CI/CD Pipeline Akışı (`.github/workflows/ci-cd.yml`)

```mermaid
flowchart LR
    A["Push / PR (main)"] --> B["1. unit-and-integration-tests"]
    B -->|Surefire Artifact| C["2. e2e-tests (Headless Chrome)"]
    C --> D["3. ai-agent-tests (Gemini API)"]
    D -->|ai-test-report.md| E["4. build-and-deploy (Push to main)"]
    E --> F["JAR + Docker Build & HTTP 200 Check + Cloud Hook"]
```

1. **`unit-and-integration-tests`**: `./mvnw test` ile 16 Unit/Integration testini çalıştırır ve `target/surefire-reports/` çıktısını artifact olarak yükler.
2. **`e2e-tests`**: Google Chrome kurulumu sonrası `./mvnw test -Dtest=StockE2ETest` ile 3 gerçek tarayıcı E2E senaryosunu doğrular.
3. **`ai-agent-tests`**: İlk aşamadaki Surefire raporlarını indirir, `GEMINI_API_KEY` secret'ı ile `./mvnw test -Dtest=AiTestAgentTest` çalıştırır ve üretilen `ai-test-report.md` dosyasını artifact olarak yayınlar.
4. **`build-and-deploy`**: Yalnızca `main` dalına yapılan `push` işlemlerinde çalışır; `./mvnw package -DskipTests` ile JAR üretir, `Dockerfile` ile imaj oluşturur, konteyneri ayağa kaldırıp `http://localhost:8080/` üzerinden `HTTP 200` sağlık kontrolü yapar ve `RENDER_DEPLOY_HOOK_URL` tanımlıysa bulut dağıtımını tetikler.
