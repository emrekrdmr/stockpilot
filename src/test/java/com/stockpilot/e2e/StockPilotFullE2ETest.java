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
import java.util.Map;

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
                "--window-size=1920,1080",
                "--incognito"
        );
        options.setExperimentalOption("prefs", Map.of(
                "credentials_enable_service", false,
                "profile.password_manager_enabled", false
        ));
        driver = new ChromeDriver(options);
        wait = new WebDriverWait(driver, Duration.ofSeconds(20));
    }

    @AfterEach
    void tearDown() {
        if (driver != null) {
            driver.quit();
        }
    }

    private void safeClick(WebElement el) {
        ((JavascriptExecutor) driver).executeScript(
                "arguments[0].scrollIntoView({block: 'center', behavior: 'instant'});", el);
        try {
            wait.until(ExpectedConditions.elementToBeClickable(el)).click();
        } catch (ElementClickInterceptedException ex) {
            ((JavascriptExecutor) driver).executeScript("arguments[0].click();", el);
        }
    }

    private void safeClick(By locator) {
        wait.until(ExpectedConditions.presenceOfElementLocated(locator));
        WebElement el = wait.until(ExpectedConditions.visibilityOfElementLocated(locator));
        safeClick(el);
    }

    private WebElement waitForVisible(By locator) {
        wait.until(ExpectedConditions.presenceOfElementLocated(locator));
        return wait.until(ExpectedConditions.visibilityOfElementLocated(locator));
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

    private String waitForErrorAlert() {
        try {
            return wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("error-alert"))).getText();
        } catch (TimeoutException e) {
            String successText = driver.findElements(By.id("success-alert")).stream()
                    .map(WebElement::getText)
                    .findFirst()
                    .orElse("none");
            throw new AssertionError("Expected #error-alert but timed out. URL=" + driver.getCurrentUrl()
                    + ", #success-alert=" + successText, e);
        }
    }

    private void loginAs(String username, String password) {
        if (!driver.getCurrentUrl().contains("/login")) {
            driver.get(baseUrl() + "/login");
        }
        WebElement userEl = wait.until(ExpectedConditions.elementToBeClickable(By.id("username")));
        userEl.clear();
        userEl.sendKeys(username);
        WebElement passEl = wait.until(ExpectedConditions.elementToBeClickable(By.id("password")));
        passEl.clear();
        passEl.sendKeys(password);
        if (!username.equals(userEl.getAttribute("value")) || !password.equals(passEl.getAttribute("value"))) {
            userEl.clear();
            userEl.sendKeys(username);
            passEl.clear();
            passEl.sendKeys(password);
        }
        driver.findElement(By.id("login-form")).submit();
        try {
            wait.until(ExpectedConditions.presenceOfElementLocated(By.id("logout-btn")));
        } catch (TimeoutException e) {
            throw new AssertionError("Login failed for " + username + ". Current URL=" + driver.getCurrentUrl()
                    + ", title=" + driver.getTitle() + ", body=" + driver.findElement(By.tagName("body")).getText(), e);
        }
    }

    private void logout() {
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("logout-btn"))).submit();
        wait.until(ExpectedConditions.urlContains("/login?logout"));
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("login-form")));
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

    @Test
    @Order(6)
    void test6_UserAndMasterDataCrudActions() {
        String suffix = String.valueOf(System.currentTimeMillis() % 10000);
        loginAs("admin", "admin123");

        // /users: create user + toggle active/inactive
        driver.get(baseUrl() + "/users");
        String newUsername = "e2eusr" + suffix;
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("username"))).sendKeys(newUsername);
        driver.findElement(By.id("password")).sendKeys("pass123");
        driver.findElement(By.id("fullName")).sendKeys("E2E Personel " + suffix);
        driver.findElement(By.id("email")).sendKeys(newUsername + "@stockpilot.com");
        new Select(driver.findElement(By.id("roleName"))).selectByValue("STAFF");
        safeClick(By.id("user-submit-btn"));
        waitForSuccessAlert();

        WebElement createdUserRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//table[@id='users-table']//tr[contains(., '" + newUsername + "')]")));
        safeClick(createdUserRow.findElement(By.xpath(".//button[contains(text(),'Pasife Al')]")));
        waitForSuccessAlert();

        // /warehouses: create warehouse
        driver.get(baseUrl() + "/warehouses");
        String whCode = "WH-" + suffix;
        waitForVisible(By.id("code")).sendKeys(whCode);
        driver.findElement(By.id("name")).sendKeys("E2E Depo " + suffix);
        driver.findElement(By.id("city")).sendKeys("Bursa");
        driver.findElement(By.id("address")).sendKeys("OSB No:" + suffix);
        driver.findElement(By.id("capacity")).clear();
        driver.findElement(By.id("capacity")).sendKeys("1200");
        safeClick(By.id("warehouse-submit-btn"));
        waitForSuccessAlert();

        // /zones: create zone in the new warehouse
        driver.get(baseUrl() + "/zones");
        selectByPartialText(By.id("warehouseId"), whCode);
        String zoneCode = "ZN-" + suffix;
        driver.findElement(By.id("zoneCode")).sendKeys(zoneCode);
        new Select(driver.findElement(By.id("zoneType"))).selectByValue("DRY");
        safeClick(By.id("zone-submit-btn"));
        waitForSuccessAlert();

        // /categories: create category and unit
        driver.get(baseUrl() + "/categories");
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("catCode"))).sendKeys("CAT" + suffix);
        driver.findElement(By.id("catName")).sendKeys("E2E Kategori " + suffix);
        driver.findElement(By.id("catDesc")).sendKeys("Test açıklaması");
        safeClick(By.id("category-submit-btn"));
        waitForSuccessAlert();

        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("unitCode"))).sendKeys("U" + suffix);
        driver.findElement(By.id("unitName")).sendKeys("E2E Birim " + suffix);
        safeClick(By.id("unit-submit-btn"));
        waitForSuccessAlert();
    }

    @Test
    @Order(7)
    void test7_SupplierCustomerAndProductEditActions() {
        String suffix = String.valueOf(System.currentTimeMillis() % 10000);
        loginAs("manager", "manager123");

        // /suppliers: create supplier
        driver.get(baseUrl() + "/suppliers");
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("taxNo"))).sendKeys("9900" + suffix);
        driver.findElement(By.id("name")).sendKeys("E2E Tedarikçi " + suffix);
        driver.findElement(By.id("contactPerson")).sendKeys("Ali Veli");
        driver.findElement(By.id("phone")).sendKeys("0212 111 2233");
        driver.findElement(By.id("email")).sendKeys("sup" + suffix + "@test.com");
        safeClick(By.id("supplier-submit-btn"));
        waitForSuccessAlert();

        // /customers: create customer
        driver.get(baseUrl() + "/customers");
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("taxNo"))).sendKeys("8800" + suffix);
        driver.findElement(By.id("name")).sendKeys("E2E Müşteri " + suffix);
        driver.findElement(By.id("contactPerson")).sendKeys("Ayşe Kaya");
        driver.findElement(By.id("phone")).sendKeys("0312 444 5566");
        driver.findElement(By.id("city")).sendKeys("Ankara");
        driver.findElement(By.id("email")).sendKeys("cus" + suffix + "@test.com");
        safeClick(By.id("customer-submit-btn"));
        waitForSuccessAlert();

        // /products: edit first product
        driver.get(baseUrl() + "/products");
        WebElement editBtn = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.cssSelector("#products-table tbody tr:first-child a")));
        safeClick(editBtn);

        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("product-form")));
        driver.findElement(By.id("minStockLevel")).clear();
        driver.findElement(By.id("minStockLevel")).sendKeys("18");
        safeClick(By.id("product-submit-btn"));
        waitForSuccessAlert();
    }

    @Test
    @Order(8)
    void test8_ManualStockInOutAndShipmentCancelFlow() {
        loginAs("manager", "manager123");

        // /stocks/transfer: manual IN
        driver.get(baseUrl() + "/stocks/transfer");
        selectByPartialText(By.id("movProductId"), "SKU-1001");
        selectByPartialText(By.id("movWarehouseId"), "WH-IST");
        selectByPartialText(By.id("movZoneId"), "IST-DRY-B1");
        new Select(driver.findElement(By.id("movementType"))).selectByValue("IN");
        driver.findElement(By.id("movQuantity")).clear();
        driver.findElement(By.id("movQuantity")).sendKeys("10");
        driver.findElement(By.id("movNote")).sendKeys("E2E Manuel Giriş");
        safeClick(By.id("movement-submit-btn"));
        waitForSuccessAlert();

        // /stocks/transfer: manual OUT
        driver.get(baseUrl() + "/stocks/transfer");
        selectByPartialText(By.id("movProductId"), "SKU-1001");
        selectByPartialText(By.id("movWarehouseId"), "WH-IST");
        selectByPartialText(By.id("movZoneId"), "IST-DRY-B1");
        new Select(driver.findElement(By.id("movementType"))).selectByValue("OUT");
        driver.findElement(By.id("movQuantity")).clear();
        driver.findElement(By.id("movQuantity")).sendKeys("2");
        driver.findElement(By.id("movNote")).sendKeys("E2E Manuel Çıkış");
        safeClick(By.id("movement-submit-btn"));
        waitForSuccessAlert();

        // /sales-orders: create DRAFT + approve
        driver.get(baseUrl() + "/sales-orders");
        selectByPartialText(By.id("warehouseId"), "WH-IST");
        selectByPartialText(By.id("zoneId"), "IST-DRY-B1");
        selectByPartialText(By.id("productId"), "SKU-1001");
        driver.findElement(By.id("quantity")).clear();
        driver.findElement(By.id("quantity")).sendKeys("2");
        safeClick(By.id("so-submit-btn"));
        waitForSuccessAlert();

        WebElement firstSoRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.cssSelector("#sales-orders-table tbody tr:first-child")));
        String soNumber = firstSoRow.findElement(By.cssSelector("td:first-child")).getText();
        safeClick(firstSoRow.findElement(By.xpath(".//button[contains(text(),'Onayla')]")));
        waitForSuccessAlert();

        // /shipments: ship (IN_TRANSIT) -> cancel (CANCELLED)
        driver.get(baseUrl() + "/shipments");
        WebElement shipmentRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//table[@id='shipments-table']//tr[contains(., '" + soNumber + "')]")));
        shipmentRow.findElement(By.name("carrier")).sendKeys("İptal Test Kargo");
        shipmentRow.findElement(By.name("trackingNo")).sendKeys("TRK-CANC-1");
        safeClick(shipmentRow.findElement(By.xpath(".//button[contains(text(),'Sevk Et')]")));
        waitForSuccessAlert();

        shipmentRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//table[@id='shipments-table']//tr[contains(., '" + soNumber + "')]")));
        assertThat(shipmentRow.getText()).contains("IN_TRANSIT");
        safeClick(shipmentRow.findElement(By.name("physicallyReturned")));
        safeClick(shipmentRow.findElement(By.xpath(".//button[contains(text(),'İptal Et')]")));
        waitForSuccessAlert();

        shipmentRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//table[@id='shipments-table']//tr[contains(., '" + soNumber + "')]")));
        assertThat(shipmentRow.getText()).contains("CANCELLED");
    }

    @Test
    @Order(9)
    void test9_NegativeBusinessRuleAlertsInUi() {
        loginAs("manager", "manager123");

        // 1. Excessive OUT quantity -> #error-alert
        driver.get(baseUrl() + "/stocks/transfer");
        selectByPartialText(By.id("movProductId"), "SKU-1001");
        selectByPartialText(By.id("movWarehouseId"), "WH-IST");
        selectByPartialText(By.id("movZoneId"), "IST-DRY-B1");
        new Select(driver.findElement(By.id("movementType"))).selectByValue("OUT");
        driver.findElement(By.id("movQuantity")).clear();
        driver.findElement(By.id("movQuantity")).sendKeys("999999");
        safeClick(By.id("movement-submit-btn"));
        assertThat(waitForErrorAlert()).contains("Yetersiz");

        // 2. Identical source & target transfer -> #error-alert
        driver.get(baseUrl() + "/stocks/transfer");
        selectByPartialText(By.id("trProductId"), "SKU-1001");
        selectByPartialText(By.id("sourceWarehouseId"), "WH-IST");
        selectByPartialText(By.id("sourceZoneId"), "IST-DRY-B1");
        selectByPartialText(By.id("targetWarehouseId"), "WH-IST");
        selectByPartialText(By.id("targetZoneId"), "IST-DRY-B1");
        driver.findElement(By.id("trQuantity")).clear();
        driver.findElement(By.id("trQuantity")).sendKeys("1");
        safeClick(By.id("transfer-submit-btn"));
        assertThat(waitForErrorAlert()).contains("aynı olamaz");

        // 3. Duplicate SKU -> #error-alert
        driver.get(baseUrl() + "/products/form");
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("sku"))).sendKeys("SKU-1001");
        driver.findElement(By.id("name")).sendKeys("Mükerrer Ürün");
        driver.findElement(By.id("unitCost")).clear();
        driver.findElement(By.id("unitCost")).sendKeys("10.00");
        driver.findElement(By.id("salePrice")).clear();
        driver.findElement(By.id("salePrice")).sendKeys("20.00");
        driver.findElement(By.id("minStockLevel")).clear();
        driver.findElement(By.id("minStockLevel")).sendKeys("1");
        safeClick(By.id("product-submit-btn"));
        assertThat(waitForErrorAlert()).isNotBlank();
    }

    @Test
    @Order(10)
    void test10_AdminSelfLockoutProtectionInUi() {
        loginAs("admin", "admin123");

        driver.get(baseUrl() + "/users");
        WebElement adminRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//table[@id='users-table']//tr[td[2][text()='admin']]")));
        safeClick(adminRow.findElement(By.xpath(".//button[contains(text(),'Pasife Al')]")));

        assertThat(waitForErrorAlert()).contains("son aktif ADMIN");
        adminRow = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//table[@id='users-table']//tr[td[2][text()='admin']]")));
        assertThat(adminRow.getText()).contains("Aktif");
    }
}
