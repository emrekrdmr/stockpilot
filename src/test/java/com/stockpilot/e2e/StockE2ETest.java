package com.stockpilot.e2e;

import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.servlet.session.tracking-modes=cookie"
)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class StockE2ETest {

    @LocalServerPort
    private int port;

    private WebDriver driver;
    private WebDriverWait wait;

    @BeforeEach
    void setUp() {
        ChromeOptions options = new ChromeOptions();
        options.addArguments(
                "--headless=new",
                "--no-sandbox",
                "--disable-dev-shm-usage",
                "--window-size=1920,1080"
        );
        driver = new ChromeDriver(options);
        wait = new WebDriverWait(driver, Duration.ofSeconds(10));
    }

    @AfterEach
    void tearDown() {
        if (driver != null) {
            driver.quit();
        }
    }

    private String baseUrl() {
        return "http://localhost:" + port + "/";
    }

    private void loginAsAdmin() {
        driver.get("http://localhost:" + port + "/login");
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("username")));
        driver.findElement(By.id("username")).sendKeys("admin");
        driver.findElement(By.id("password")).sendKeys("admin123");
        driver.findElement(By.cssSelector("button[type='submit']")).click();
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("sourceWarehouse")));
    }

    @Test
    @Order(1)
    void homePageDisplaysTitleAndSeededWarehouses() {
        loginAsAdmin();

        wait.until(ExpectedConditions.titleContains("StockPilot"));
        assertThat(driver.getTitle()).isEqualTo("StockPilot - Akıllı Depo ve Stok Yönetim Sistemi");

        String pageSource = driver.getPageSource();
        assertThat(pageSource).contains("Merkez Depo");
        assertThat(pageSource).contains("Şube Depo");
        assertThat(pageSource).contains("SP-1001");
        assertThat(pageSource).contains("50 adet");
        assertThat(pageSource).contains("10 adet");
    }

    @Test
    @Order(2)
    void validStockTransferViaUiShowsSuccessAlertAndUpdatesStockTable() {
        loginAsAdmin();

        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("sourceWarehouse")));

        new Select(driver.findElement(By.id("sourceWarehouse"))).selectByVisibleText("Merkez Depo");
        new Select(driver.findElement(By.id("targetWarehouse"))).selectByVisibleText("Şube Depo");
        new Select(driver.findElement(By.id("transferProduct")))
                .selectByVisibleText("SP-1001 - Kablosuz Barkod Okuyucu");

        WebElement quantityInput = driver.findElement(By.id("transferQuantity"));
        quantityInput.clear();
        quantityInput.sendKeys("5");

        driver.findElement(By.cssSelector("form[action='/stocks/transfer'] button[type='submit']")).click();

        WebElement successAlert = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success"))
        );
        assertThat(successAlert.getText()).contains("Depolar arası stok transferi başarıyla gerçekleştirildi.");

        String pageSource = driver.getPageSource();
        assertThat(pageSource).contains("45 adet");
        assertThat(pageSource).contains("15 adet");
    }

    @Test
    @Order(3)
    void insufficientStockTransferViaUiShowsDangerAlert() {
        loginAsAdmin();

        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("sourceWarehouse")));

        new Select(driver.findElement(By.id("sourceWarehouse"))).selectByVisibleText("Şube Depo");
        new Select(driver.findElement(By.id("targetWarehouse"))).selectByVisibleText("Merkez Depo");
        new Select(driver.findElement(By.id("transferProduct")))
                .selectByVisibleText("SP-1001 - Kablosuz Barkod Okuyucu");

        WebElement quantityInput = driver.findElement(By.id("transferQuantity"));
        quantityInput.clear();
        quantityInput.sendKeys("9999");

        driver.findElement(By.cssSelector("form[action='/stocks/transfer'] button[type='submit']")).click();

        WebElement dangerAlert = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-danger"))
        );
        assertThat(dangerAlert.getText()).contains("Yetersiz stok!");
    }

    @Test
    @Order(4)
    void stockOutViaUiDecreasesStockAndLogsOutMovement() {
        loginAsAdmin();

        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("outWarehouse")));

        new Select(driver.findElement(By.id("outWarehouse"))).selectByVisibleText("Merkez Depo (İstanbul)");
        new Select(driver.findElement(By.id("outProduct")))
                .selectByVisibleText("SP-1001 - Kablosuz Barkod Okuyucu");

        WebElement quantityInput = driver.findElement(By.id("outQuantity"));
        quantityInput.clear();
        quantityInput.sendKeys("3");

        driver.findElement(By.cssSelector("form[action='/stocks/out'] button[type='submit']")).click();

        WebElement successAlert = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success"))
        );
        assertThat(successAlert.getText()).contains("Stok çıkışı başarıyla tamamlandı.");

        String pageSource = driver.getPageSource();
        assertThat(pageSource).contains("42 adet");
        assertThat(pageSource).contains("OUT");
    }

    private void loginAs(String username, String password) {
        driver.get("http://localhost:" + port + "/login");
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("username")));
        driver.findElement(By.id("username")).sendKeys(username);
        driver.findElement(By.id("password")).sendKeys(password);
        driver.findElement(By.cssSelector("button[type='submit']")).click();
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("sourceWarehouse")));
    }

    private void assertScreenLoads(String path, String expectedTitlePart) {
        loginAsAdmin();
        driver.get("http://localhost:" + port + path);
        wait.until(ExpectedConditions.titleContains(expectedTitlePart));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.tagName("table")));
        assertThat(driver.getTitle()).contains(expectedTitlePart);
        assertThat(driver.findElements(By.tagName("table"))).isNotEmpty();
    }

    @Test
    @Order(5)
    void invalidLoginShowsErrorMessage() {
        driver.get("http://localhost:" + port + "/login");
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("username")));
        driver.findElement(By.id("username")).sendKeys("wronguser");
        driver.findElement(By.id("password")).sendKeys("wrongpass");
        driver.findElement(By.cssSelector("button[type='submit']")).click();

        WebElement errorAlert = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-danger"))
        );
        assertThat(driver.getCurrentUrl()).contains("/login");
        assertThat(errorAlert.getText()).contains("Geçersiz");
    }

    @Test @Order(6) void warehousesScreenLoads() { assertScreenLoads("/warehouses", "Depo Yönetimi"); }
    @Test @Order(7) void productsScreenLoads() { assertScreenLoads("/products", "Ürün Kataloğu"); }
    @Test @Order(8) void stocksScreenLoads() { assertScreenLoads("/stocks", "Anlık Stok Durumu"); }
    @Test @Order(9) void movementsScreenLoads() { assertScreenLoads("/movements", "Stok Hareket Geçmişi"); }
    @Test @Order(10) void categoriesScreenLoads() { assertScreenLoads("/categories", "Kategori Yönetimi"); }
    @Test @Order(11) void brandsScreenLoads() { assertScreenLoads("/brands", "Marka Yönetimi"); }
    @Test @Order(12) void suppliersScreenLoads() { assertScreenLoads("/suppliers", "Tedarikçi Yönetimi"); }
    @Test @Order(13) void customersScreenLoads() { assertScreenLoads("/customers", "Müşteri Yönetimi"); }
    @Test @Order(14) void shelvesScreenLoads() { assertScreenLoads("/shelves", "Depo Raf"); }
    @Test @Order(15) void purchaseOrdersScreenLoads() { assertScreenLoads("/purchase-orders", "Satın Alma Siparişleri"); }
    @Test @Order(16) void salesOrdersScreenLoads() { assertScreenLoads("/sales-orders", "Satış Siparişleri"); }
    @Test @Order(17) void shipmentsScreenLoads() { assertScreenLoads("/shipments", "Sevkiyat"); }
    @Test @Order(18) void auditsScreenLoads() { assertScreenLoads("/audits", "Depo Sayım"); }
    @Test @Order(19) void usersScreenLoads() { assertScreenLoads("/users", "Kullanıcı"); }
    @Test @Order(20) void auditLogsScreenLoads() { assertScreenLoads("/audit-logs", "Sistem İşlem Logları"); }

    @Test
    @Order(21)
    void createCategoryViaUiShowsInTable() {
        loginAsAdmin();
        driver.get("http://localhost:" + port + "/categories");
        wait.until(ExpectedConditions.presenceOfElementLocated(By.name("name")));
        driver.findElement(By.name("name")).sendKeys("E2E Kategori");
        driver.findElement(By.name("description")).sendKeys("Selenium ile eklendi");
        driver.findElement(By.cssSelector("form[action='/categories'] button[type='submit']")).click();

        WebElement successAlert = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success")));
        assertThat(successAlert.getText()).contains("Kategori eklendi.");
        assertThat(driver.getPageSource()).contains("E2E Kategori");
    }

    @Test
    @Order(22)
    void createSupplierViaUiShowsInTable() {
        loginAsAdmin();
        driver.get("http://localhost:" + port + "/suppliers");
        wait.until(ExpectedConditions.presenceOfElementLocated(By.name("name")));
        driver.findElement(By.name("name")).sendKeys("E2E Tedarikçi A.Ş.");
        driver.findElement(By.name("contactEmail")).sendKeys("e2e@tedarik.com");
        driver.findElement(By.cssSelector("form[action='/suppliers'] button[type='submit']")).click();

        WebElement successAlert = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success")));
        assertThat(successAlert.getText()).contains("Tedarikçi eklendi.");
        assertThat(driver.getPageSource()).contains("E2E Tedarikçi A.Ş.");
    }

    @Test
    @Order(23)
    void createShelfViaUiShowsInTable() {
        loginAsAdmin();
        driver.get("http://localhost:" + port + "/shelves");
        wait.until(ExpectedConditions.presenceOfElementLocated(By.name("code")));
        driver.findElement(By.name("code")).sendKeys("E2E-R-99");
        driver.findElement(By.name("zone")).sendKeys("Z Blok");
        driver.findElement(By.name("capacity")).sendKeys("175");
        driver.findElement(By.cssSelector("form[action='/shelves'] button[type='submit']")).click();

        WebElement successAlert = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success")));
        assertThat(successAlert.getText()).contains("Raf başarıyla eklendi.");
        assertThat(driver.getPageSource()).contains("E2E-R-99");
    }

    @Test
    @Order(24)
    void staffUserCannotAccessAdminUsersPage() {
        loginAs("staff", "staff123");
        driver.get("http://localhost:" + port + "/users");

        String pageSource = driver.getPageSource();
        assertThat(pageSource).containsAnyOf("403", "Forbidden", "Whitelabel Error Page");
        assertThat(driver.getTitle()).doesNotContain("Kullanıcı & Rol Yönetimi");
    }
}
