# StockPilot - Akıllı Depo ve Stok Yönetim Sistemi

**StockPilot**, Java 23 ve Spring Boot 3.4.1 kullanılarak geliştirilmiş; 17 ilişkisel tablo, 18 Thymeleaf ekranı, 3 rol (`ADMIN`, `MANAGER`, `STAFF`), 4 katmanlı otomatik test piramidi (Unit, Integration, Headless Selenium E2E, Gemini AI Test Agent) ve uçtan uca GitHub Actions CI/CD hattına sahip kurumsal bir stok ve depo yönetim sistemidir.

---

## Mimari Yapı

- **17 JPA Entity (`com.stockpilot.entity`)**: `Role`, `User`, `Warehouse`, `StorageZone`, `Category`, `UnitOfMeasure`, `Product`, `StockBalance`, `StockMovement`, `Supplier`, `Customer`, `PurchaseOrder`, `PurchaseOrderItem`, `SalesOrder`, `SalesOrderItem`, `Shipment`, `AuditLog` (`PurchaseOrder`, `SalesOrder`, `Shipment`, `StockBalance` üzerinde `@Version` iyimser kilitleme ile).
- **15 Spring MVC Controller (`com.stockpilot.controller`) & 18 Thymeleaf Ekranı (`src/main/resources/templates`)**:
  - **Genel (Tüm Roller):** `login.html`, `dashboard.html`
  - **Stok & Depo (Tüm Roller):** `stocks.html`, `stock-transfer.html` (`ADJUSTMENT` sadece `ADMIN`/`MANAGER`), `stock-movements.html`
  - **Sipariş & Sevkiyat (Tüm Roller):** `purchase-orders.html`, `purchase-order-new.html`, `sales-orders.html`, `shipments.html` (onay ve iptal işlemleri sadece `ADMIN`/`MANAGER`)
  - **Ana Veriler (`ADMIN` & `MANAGER`):** `products.html`, `product-form.html`, `categories.html`, `warehouses.html`, `zones.html`, `suppliers.html`, `customers.html`
  - **Yönetim (`ADMIN`):** `users.html`, `audit-logs.html`
- **Güvenlik ve Hata Yönetimi (`com.stockpilot.config`, `com.stockpilot.security`, `com.stockpilot.exception`)**: BCrypt şifreleme, `/h2-console/**` dahil `ADMIN` rol koruması, `@EnableMethodSecurity` ve `GlobalExceptionHandler`.

---

## Yerel Kurulum ve Çalıştırma

```powershell
# Uygulamayı çalıştır (varsayılan port: 8080, yerel H2 dosya DB: ./data/stockpilotdb)
.\mvnw.cmd spring-boot:run
```

Uygulama açıldığında örnek hesaplar (`DataInitializer` tarafından yüklenir):
- `admin` / `admin123` (`ADMIN`)
- `manager` / `manager123` (`MANAGER`)
- `staff` / `staff123` (`STAFF`)

- **Web Arayüzü:** `http://localhost:8080/`
- **H2 Veritabanı Konsolu (yalnızca `ADMIN`, `prod` profilinde kapalı):** `http://localhost:8080/h2-console`

### Canlı Ortam (Render Dashboard -> Environment & PostgreSQL)
Üretimde (`SPRING_PROFILES_ACTIVE=prod`) Render Dashboard -> **Environment** altında **5 zorunlu** değişken ve **1 opsiyonel** sürüm değişkeni tanımlanır (zorunlu değişkenler eksikse uygulama fail-fast olarak açılmaz; gerçek parolalar gizli tutulur):

| Değişken | Zorunluluk | Açıklama / Örnek Değer |
| :--- | :---: | :--- |
| `SPRING_PROFILES_ACTIVE` | Zorunlu | `prod` |
| `SPRING_DATASOURCE_URL` | Zorunlu | `jdbc:postgresql://<host>:<port>/<db_name>` |
| `SPRING_DATASOURCE_USERNAME` | Zorunlu | PostgreSQL kullanıcı adı |
| `SPRING_DATASOURCE_PASSWORD` | Zorunlu | PostgreSQL parolası (gizli) |
| `STOCKPILOT_ADMIN_PASSWORD` | Zorunlu | İlk kurulumda oluşturulacak `admin` parolası (gizli) |
| `GIT_COMMIT_SHA` | Opsiyonel | Canlı `/actuator/info` üzerinden sürüm doğrulaması için commit SHA (Render üzerinde `RENDER_GIT_COMMIT` otomatik sağlanır) |

- Ek ortam değişkeni verilmeden yerel çalıştırmada varsayılan dosya tabanlı H2 (`./data/stockpilotdb`) kullanılır; `prod` profilinde H2 Console (`spring.h2.console.enabled=false`), demo `manager`/`staff` hesapları ve giriş ekranındaki demo bilgi kutusu (`app.show-demo-credentials=false`) kapalıdır.

### Docker ile Çalıştırma

```bash
mvn -B clean package -DskipTests
docker build -t stockpilot:latest .
docker run -p 8080:8080 stockpilot:latest
```

---

## 4 Katmanlı Test Stratejisi (Toplam 104 Test)

> **Dağılım Notu:** 64 Birim + 29 Entegrasyon + 10 Selenium E2E = **103 Surefire test sonucu** + ayrı CI job'unda çalışan **1 dinamik `AiTestAgentTest`** = **Toplam 104 Test**.

| Katman | Sınıflar | Sayı | Çalıştırma Komutu (Linux / Windows) |
| :--- | :--- | :---: | :--- |
| **1. Unit Tests** | `StockServiceUnitTest`, `PurchaseOrderServiceUnitTest`, `SalesOrderServiceUnitTest`, `ShipmentServiceUnitTest`, `UserAndMasterDataUnitTest` | 64 | `mvn test -Dtest="*UnitTest"` / `.\mvnw.cmd test -Dtest="*UnitTest"` |
| **2. Integration Tests** | `DataInitializationAndH2IntegrationTest`, `RoleAuthorizationIntegrationTest`, `EndToEndBusinessFlowIntegrationTest` | 29 | `mvn test -Dtest="*IntegrationTest"` / `.\mvnw.cmd test -Dtest="*IntegrationTest"` |
| **3. Selenium E2E Tests** | `StockPilotFullE2ETest` (Headless Chrome, 18 ekran) | 10 | `mvn test -Dtest="*E2ETest"` / `.\mvnw.cmd test -Dtest="*E2ETest"` |
| **4. AI Agent Tests** | `AiTestAgentTest` (Java `HttpClient` + Gemini API) | 1 | `mvn test -Dtest=AiTestAgentTest` / `.\mvnw.cmd test -Dtest=AiTestAgentTest` |

> **Not:** Testler `src/test/resources/application.properties` üzerinden izole bellek içi H2 (`jdbc:h2:mem:stockpilottest`) kullanır ve yerel `./data/stockpilotdb` veritabanını etkilemez.

---

## CI/CD Pipeline ve GitHub Secrets (`.github/workflows/ci-cd.yml`)

```mermaid
flowchart LR
    A["Push / PR (main)"] --> B1["1a. unit-tests"]
    A --> B2["1b. integration-tests"]
    B1 -->|Surefire Artifact| C["2. e2e-tests (Headless Chrome)"]
    B2 -->|Surefire Artifact| C
    C -->|E2E Surefire Artifact| D["3. ai-agent-tests (Gemini API)"]
    D -->|target/ai-test-report.md| E["4. build-and-deploy (Push to main)"]
    E --> F["JAR + Docker Build & /actuator/health + Render Deploy & Health Check"]
```

Gerekli GitHub Repository Secrets:
- `GEMINI_API_KEY`: `AiTestAgentTest` için Google Gemini API anahtarı (eksik veya `CRITICAL_FAILURE` durumunda pipeline durur).
- `RENDER_DEPLOY_HOOK`: Render.com dağıtım tetikleyici URL'si.
- `APP_URL`: Canlı Render uygulamasının kök URL'si (`/login`, `/actuator/health` ve `/actuator/info` commit SHA kontrolü için).
- `RENDER_API_KEY` *(opsiyonel)*: Tanımlıysa Render deploy'un `live` durumuna geçişi API üzerinden beklenir.
