package com.stockpilot.e2e;

import org.junit.jupiter.api.*;
import org.openqa.selenium.*;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class StockPilotFullE2ETest {

    @LocalServerPort
    private int port;

    private WebDriver driver;
    private WebDriverWait wait;

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    @BeforeEach
    void setUp() {
        ChromeOptions options = new ChromeOptions();
        options.addArguments(
                "--headless=new",
                "--no-sandbox",
                "--disable-dev-shm-usage",
                "--disable-gpu",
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

    private void safeClick(WebElement el) {
        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block: 'center'});", el);
        try {
            wait.until(ExpectedConditions.elementToBeClickable(el)).click();
        } catch (WebDriverException ex) {
            ((JavascriptExecutor) driver).executeScript("arguments[0].click();", el);
        }
    }

    private void safeClick(By locator) {
        WebElement el = wait.until(ExpectedConditions.presenceOfElementLocated(locator));
        safeClick(el);
    }

    private void waitForSuccessAlert() {
        try {
            wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("success-alert")));
        } catch (TimeoutException e) {
            String errorText = driver.findElements(By.id("error-alert")).stream()
                    .map(WebElement::getText)
                    .findFirst()
                    .orElse("none");
            throw new AssertionError("Expected #success-alert but timed out. URL=" + driver.getCurrentUrl()
                    + ", #error-alert=" + errorText, e);
        }
    }

    private void loginAs(String username, String password) {
        driver.get(baseUrl() + "/login");
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("username"))).clear();
        driver.findElement(By.id("username")).sendKeys(username);
        driver.findElement(By.id("password")).clear();
        driver.findElement(By.id("password")).sendKeys(password);
        driver.findElement(By.id("login-form")).submit();
        try {
            wait.until(ExpectedConditions.presenceOfElementLocated(By.id("logout-btn")));
        } catch (TimeoutException e) {
            throw new AssertionError("Login failed for " + username + ". Current URL=" + driver.getCurrentUrl()
                    + ", title=" + driver.getTitle(), e);
        }
    }

    private void logout() {
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("logout-btn"))).submit();
        wait.until(ExpectedConditions.urlContains("/login?logout"));
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("login-form")));
        driver.quit();
        setUp();
    }

    private void selectByPartialText(By selectLocator, String partialText) {
        Select select = new Select(wait.until(ExpectedConditions.visibilityOfElementLocated(selectLocator)));
        for (WebElement option : select.getOptions()) {
            if (option.getText().contains(partialText)) {
                select.selectByVisibleText(option.getText());
                return;
            }
        }
        throw new IllegalStateException("Option containing '" + partialText + "' not found in " + selectLocator);
    }

    @Test
    @Order(1)
    void test1_loginAndRoleBasedAccessAcrossUsersAndAuditLogs() {
        // 1. Wrong password check on /login (Screen 1)
        driver.get(baseUrl() + "/login");
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("username"))).sendKeys("admin");
        driver.findElement(By.id("password")).sendKeys("wrong-pass");
        safeClick(By.id("login-submit"));
        WebElement errorBox = wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("login-error")));
        assertThat(errorBox.isDisplayed()).isTrue();

        // 2. Staff login -> admin & master data links hidden & direct access forbidden
        loginAs("staff", "staff123");
        assertThat(driver.findElements(By.id("nav-users"))).isEmpty();
        assertThat(driver.findElements(By.id("nav-audit-logs"))).isEmpty();
        assertThat(driver.findElements(By.id("nav-products"))).isEmpty();
        assertThat(driver.findElements(By.id("nav-categories"))).isEmpty();
        assertThat(driver.findElements(By.id("nav-warehouses"))).isEmpty();
        assertThat(driver.findElements(By.id("nav-zones"))).isEmpty();
        assertThat(driver.findElements(By.id("nav-suppliers"))).isEmpty();
        assertThat(driver.findElements(By.id("nav-customers"))).isEmpty();

        driver.get(baseUrl() + "/users");
        assertThat(driver.getPageSource()).containsAnyOf("403", "Forbidden", "Yetkisiz");

        driver.get(baseUrl() + "/audit-logs");
        assertThat(driver.getPageSource()).containsAnyOf("403", "Forbidden", "Yetkisiz");

        driver.get(baseUrl() + "/customers");
        assertThat(driver.getPageSource()).containsAnyOf("403", "Forbidden", "Yetkisiz");

        driver.get(baseUrl() + "/products");
        assertThat(driver.getPageSource()).containsAnyOf("403", "Forbidden", "Yetkisiz");

        driver.get(baseUrl() + "/dashboard");
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("logout-btn")));
        logout();

        // 3. Admin login -> /users (Screen 3) & /audit-logs (Screen 18)
        loginAs("admin", "admin123");
        driver.get(baseUrl() + "/users");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Kullanıcı");
        List<WebElement> userRows = driver.findElements(By.cssSelector("#users-table tbody tr"));
        assertThat(userRows.size()).isGreaterThanOrEqualTo(4);

        driver.get(baseUrl() + "/audit-logs");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Denetim");
        List<WebElement> logRows = driver.findElements(By.cssSelector("#audit-logs-table tbody tr"));
        assertThat(logRows).isNotEmpty();
    }

    @Test
    @Order(2)
    void test2_masterDataScreensAndProductCreateForm() {
        loginAs("admin", "admin123");

        // Screen 2: /dashboard
        driver.get(baseUrl() + "/dashboard");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Kontrol Paneli");
        assertThat(driver.findElement(By.id("kpi-total-products")).getText()).isNotBlank();

        // Screen 4: /warehouses
        driver.get(baseUrl() + "/warehouses");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Depolar");
        assertThat(driver.findElements(By.cssSelector("#warehouses-table tbody tr")).size()).isGreaterThanOrEqualTo(3);

        // Screen 5: /zones
        driver.get(baseUrl() + "/zones");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Raf ve Bölgeler");
        assertThat(driver.findElements(By.cssSelector("#zones-table tbody tr")).size()).isGreaterThanOrEqualTo(6);

        // Screen 6: /categories
        driver.get(baseUrl() + "/categories");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Kategoriler");
        assertThat(driver.findElements(By.cssSelector("#categories-table tbody tr")).size()).isGreaterThanOrEqualTo(4);
        assertThat(driver.findElements(By.cssSelector("#units-table tbody tr")).size()).isGreaterThanOrEqualTo(4);

        // Screen 9: /suppliers
        driver.get(baseUrl() + "/suppliers");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Tedarikçiler");
        assertThat(driver.findElements(By.cssSelector("#suppliers-table tbody tr")).size()).isGreaterThanOrEqualTo(3);

        // Screen 10: /customers
        driver.get(baseUrl() + "/customers");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Müşteriler");
        assertThat(driver.findElements(By.cssSelector("#customers-table tbody tr")).size()).isGreaterThanOrEqualTo(3);

        // Screen 7 -> Screen 8: /products -> /products/form -> create new product
        driver.get(baseUrl() + "/products");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Ürün Kataloğu");
        safeClick(By.id("new-product-btn"));

        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("product-form")));
        String uniqueSku = "SKU-E2E-" + System.currentTimeMillis();
        driver.findElement(By.id("sku")).sendKeys(uniqueSku);
        driver.findElement(By.id("name")).sendKeys("Selenium E2E Test Ürünü");
        driver.findElement(By.id("unitCost")).clear();
        driver.findElement(By.id("unitCost")).sendKeys("100.00");
        driver.findElement(By.id("salePrice")).clear();
        driver.findElement(By.id("salePrice")).sendKeys("180.00");
        driver.findElement(By.id("minStockLevel")).clear();
        driver.findElement(By.id("minStockLevel")).sendKeys("5");
        safeClick(By.id("product-submit-btn"));

        waitForSuccessAlert();
        assertThat(driver.findElement(By.id("products-table")).getText()).contains(uniqueSku);
    }

    @Test
    @Order(3)
    void test3_stockBalancesAndAtomicWarehouseTransfer() {
        loginAs("manager", "manager123");

        // Screen 11: /stocks
        driver.get(baseUrl() + "/stocks");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Stok Bakiyeleri");
        assertThat(driver.findElements(By.cssSelector("#stocks-table tbody tr"))).isNotEmpty();

        // Screen 12: /stocks/transfer
        driver.get(baseUrl() + "/stocks/transfer");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("stock-transfer-form"))).isDisplayed())
                .isTrue();

        selectByPartialText(By.id("trProductId"), "SKU-1001");
        selectByPartialText(By.id("sourceWarehouseId"), "WH-IST");
        selectByPartialText(By.id("sourceZoneId"), "IST-DRY-B1");
        selectByPartialText(By.id("targetWarehouseId"), "WH-ANK");
        selectByPartialText(By.id("targetZoneId"), "ANK-GEN-A1");
        driver.findElement(By.id("trQuantity")).clear();
        driver.findElement(By.id("trQuantity")).sendKeys("5");
        driver.findElement(By.id("trNote")).sendKeys("E2E Atomik Transfer");
        safeClick(By.id("transfer-submit-btn"));

        waitForSuccessAlert();

        // Screen 13: /stock-movements
        driver.get(baseUrl() + "/stock-movements");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Stok Hareketleri");
        String movText = driver.findElement(By.id("movements-table")).getText();
        assertThat(movText).contains("TRANSFER_OUT").contains("TRANSFER_IN");
    }

    @Test
    @Order(4)
    void test4_purchaseOrderCreateApproveAndReceiveFlow() {
        loginAs("manager", "manager123");

        // Screen 14 -> Screen 15: /purchase-orders -> /purchase-orders/new
        driver.get(baseUrl() + "/purchase-orders");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Satın Alma Siparişleri");
        safeClick(By.id("new-po-btn"));

        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("po-create-form")));
        selectByPartialText(By.id("warehouseId"), "WH-IST");
        selectByPartialText(By.id("zoneId"), "IST-DRY-B1");
        selectByPartialText(By.id("productId"), "SKU-1001");
        driver.findElement(By.id("quantity")).clear();
        driver.findElement(By.id("quantity")).sendKeys("10");
        safeClick(By.id("po-submit-btn"));

        waitForSuccessAlert();

        // Approve newest (first row) PO
        WebElement firstRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.cssSelector("#purchase-orders-table tbody tr:first-child")));
        assertThat(firstRow.getText()).contains("DRAFT");
        safeClick(firstRow.findElement(By.xpath(".//button[contains(text(),'Onayla')]")));

        waitForSuccessAlert();

        // Receive newest (first row) PO
        firstRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.cssSelector("#purchase-orders-table tbody tr:first-child")));
        assertThat(firstRow.getText()).contains("APPROVED");
        safeClick(firstRow.findElement(By.xpath(".//button[contains(text(),'Mal Kabulü Yap')]")));

        waitForSuccessAlert();
        firstRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.cssSelector("#purchase-orders-table tbody tr:first-child")));
        assertThat(firstRow.getText()).contains("RECEIVED");
    }

    @Test
    @Order(5)
    void test5_salesOrderAndShipmentFullFlow() {
        loginAs("manager", "manager123");

        // Screen 16: /sales-orders
        driver.get(baseUrl() + "/sales-orders");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Satış Siparişleri");

        selectByPartialText(By.id("warehouseId"), "WH-IST");
        selectByPartialText(By.id("zoneId"), "IST-DRY-B1");
        selectByPartialText(By.id("productId"), "SKU-1001");
        driver.findElement(By.id("quantity")).clear();
        driver.findElement(By.id("quantity")).sendKeys("3");
        safeClick(By.id("so-submit-btn"));

        waitForSuccessAlert();

        // Approve newest SO (first row)
        WebElement firstSoRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.cssSelector("#sales-orders-table tbody tr:first-child")));
        String soNumber = firstSoRow.findElement(By.cssSelector("td:first-child")).getText();
        assertThat(firstSoRow.getText()).contains("DRAFT");
        safeClick(firstSoRow.findElement(By.xpath(".//button[contains(text(),'Onayla')]")));

        waitForSuccessAlert();

        // Screen 17: /shipments
        driver.get(baseUrl() + "/shipments");
        assertThat(wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("page-title"))).getText())
                .contains("Sevkiyatlar");

        WebElement targetShipmentRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//table[@id='shipments-table']//tr[contains(., '" + soNumber + "')]")));
        assertThat(targetShipmentRow.getText()).contains("PREPARING");
        targetShipmentRow.findElement(By.name("carrier")).sendKeys("E2E Kargo");
        targetShipmentRow.findElement(By.name("trackingNo")).sendKeys("E2E-TRK-001");
        safeClick(targetShipmentRow.findElement(By.xpath(".//button[contains(text(),'Sevk Et')]")));

        waitForSuccessAlert();

        targetShipmentRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//table[@id='shipments-table']//tr[contains(., '" + soNumber + "')]")));
        assertThat(targetShipmentRow.getText()).contains("IN_TRANSIT");
        safeClick(targetShipmentRow.findElement(By.xpath(".//button[contains(text(),'Teslim Edildi')]")));

        waitForSuccessAlert();
        targetShipmentRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//table[@id='shipments-table']//tr[contains(., '" + soNumber + "')]")));
        assertThat(targetShipmentRow.getText()).contains("DELIVERED");
    }
}
