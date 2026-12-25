package com.stockpilot.e2e;

import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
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
        wait = new WebDriverWait(driver, Duration.ofSeconds(15));
    }

    @AfterEach
    void tearDown() {
        if (driver != null) {
            driver.quit();
        }
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private void loginAs(String username, String password) {
        driver.get(url("/login"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("username")));
        driver.findElement(By.id("username")).sendKeys(username);
        driver.findElement(By.id("password")).sendKeys(password);
        driver.findElement(By.cssSelector("button[type='submit']")).click();
        wait.until(ExpectedConditions.not(ExpectedConditions.urlContains("/login")));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.cssSelector("form[action='/logout']")));
    }

    @Test
    @Order(1)
    void invalidLoginShowsErrorMessage() {
        driver.get(url("/login"));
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

    @Test
    @Order(2)
    void adminDashboardHasNoFormsAndAdminScreensLoad() {
        loginAs("admin", "admin123");

        String homeSource = driver.getPageSource();
        assertThat(homeSource).contains("Sistem &amp; Altyapı Özeti (ADMIN)");
        assertThat(driver.findElements(By.cssSelector("form[action='/stocks/transfer']"))).isEmpty();
        assertThat(driver.findElements(By.cssSelector("form[action='/stocks/in']"))).isEmpty();

        for (String path : new String[]{"/users", "/warehouses", "/shelves", "/audit-logs"}) {
            driver.get(url(path));
            wait.until(ExpectedConditions.presenceOfElementLocated(By.tagName("table")));
            assertThat(driver.findElements(By.tagName("table"))).isNotEmpty();
        }
    }

    @Test
    @Order(3)
    void adminCanCreateShelfOnShelvesPage() {
        loginAs("admin", "admin123");
        driver.get(url("/shelves"));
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
    @Order(4)
    void adminIsForbiddenFromProductsAndCommercialPages() {
        loginAs("admin", "admin123");

        for (String forbiddenPath : new String[]{"/products", "/categories", "/suppliers", "/stocks", "/movements"}) {
            driver.get(url(forbiddenPath));
            assertThat(driver.getPageSource()).containsAnyOf("403", "Forbidden", "Whitelabel Error Page");
        }
    }

    @Test
    @Order(5)
    void managerDashboardAndCatalogSupplierCreationWork() {
        loginAs("manager", "manager123");
        assertThat(driver.getPageSource()).contains("Katalog &amp; Ticari Planlama Özeti (MANAGER)");
        assertThat(driver.findElements(By.cssSelector("form[action='/stocks/transfer']"))).isEmpty();

        driver.get(url("/categories"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.name("name")));
        driver.findElement(By.name("name")).sendKeys("E2E Kategori");
        driver.findElement(By.name("description")).sendKeys("Selenium");
        driver.findElement(By.cssSelector("form[action='/categories'] button[type='submit']")).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success")));
        assertThat(driver.getPageSource()).contains("E2E Kategori");

        driver.get(url("/suppliers"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.name("name")));
        driver.findElement(By.name("name")).sendKeys("E2E Tedarikçi A.Ş.");
        driver.findElement(By.name("contactEmail")).sendKeys("e2e@tedarik.com");
        driver.findElement(By.cssSelector("form[action='/suppliers'] button[type='submit']")).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success")));
        assertThat(driver.getPageSource()).contains("E2E Tedarikçi A.Ş.");
    }

    @Test
    @Order(6)
    void managerCanCreateAndApprovePurchaseOrder() {
        loginAs("manager", "manager123");
        driver.get(url("/purchase-orders"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.name("orderNumber")));

        driver.findElement(By.name("orderNumber")).sendKeys("PO-E2E-101");
        new Select(driver.findElement(By.name("status"))).selectByValue("PENDING");
        driver.findElement(By.name("totalAmount")).sendKeys("1500.00");
        driver.findElement(By.cssSelector("form[action='/purchase-orders'] button[type='submit']")).click();

        wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success")));
        assertThat(driver.getPageSource()).contains("PO-E2E-101");

        WebElement approveBtn = driver.findElement(By.xpath(
                "//tr[td/code[text()='PO-E2E-101']]//form[contains(@action,'/approve')]/button"));
        approveBtn.click();

        WebElement approvedAlert = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success")));
        assertThat(approvedAlert.getText()).contains("APPROVED");
    }

    @Test
    @Order(7)
    void managerCanCreateAndApproveSalesOrder() {
        loginAs("manager", "manager123");
        driver.get(url("/sales-orders"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.name("orderNumber")));

        driver.findElement(By.name("orderNumber")).sendKeys("SO-E2E-101");
        new Select(driver.findElement(By.name("status"))).selectByValue("DRAFT");
        driver.findElement(By.name("totalAmount")).sendKeys("3200.00");
        driver.findElement(By.cssSelector("form[action='/sales-orders'] button[type='submit']")).click();

        wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success")));
        assertThat(driver.getPageSource()).contains("SO-E2E-101");

        WebElement approveBtn = driver.findElement(By.xpath(
                "//tr[td/code[text()='SO-E2E-101']]//form[contains(@action,'/approve')]/button"));
        approveBtn.click();

        WebElement confirmedAlert = wait.until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".alert.alert-success")));
        assertThat(confirmedAlert.getText()).contains("CONFIRMED");
    }

    @Test
    @Order(8)
    void managerAllowedScreensLoadWithoutErrors() {
        loginAs("manager", "manager123");
        for (String path : new String[]{"/products", "/brands", "/customers", "/audits", "/stocks", "/movements"}) {
            driver.get(url(path));
            wait.until(ExpectedConditions.presenceOfElementLocated(By.tagName("table")));
            assertThat(driver.findElements(By.tagName("table"))).isNotEmpty();
        }
    }

    @Test
    @Order(9)
    void staffDashboardHasShortcutsAndNoForms() {
        loginAs("staff", "staff123");
        String pageSource = driver.getPageSource();
        assertThat(pageSource).contains("Depo Saha Operasyon Özeti (STAFF)");
        assertThat(pageSource).contains("Merkez Depo");
        assertThat(pageSource).contains("Şube Depo");
        assertThat(driver.findElements(By.cssSelector("form[action='/stocks/transfer']"))).isEmpty();
    }

    private void setInputValue(By locator, String value) {
        WebElement input = wait.until(ExpectedConditions.elementToBeClickable(locator));
        input.click();
        input.clear();
        input.sendKeys(value);
        wait.until(d -> value.equals(d.findElement(locator).getAttribute("value")));
    }

    private WebElement clickAndWaitForAlert(By buttonLocator, String expectedPath, By alertLocator) {
        WebElement button = wait.until(ExpectedConditions.elementToBeClickable(buttonLocator));
        button.submit();
        wait.until(ExpectedConditions.stalenessOf(button));
        wait.until(ExpectedConditions.urlContains(expectedPath));
        try {
            return wait.until(ExpectedConditions.visibilityOfElementLocated(alertLocator));
        } catch (RuntimeException ex) {
            throw new AssertionError(
                    "Alert timeout! URL=" + driver.getCurrentUrl()
                            + ", matchingAlerts=" + driver.findElements(alertLocator).size()
                            + ", hasSuccessText=" + driver.getPageSource().contains("alert-success")
                            + ", hasDangerText=" + driver.getPageSource().contains("alert-danger"),
                    ex);
        }
    }

    @Test
    @Order(10)
    void staffCanTransferStockOnMovementsPage() {
        loginAs("staff", "staff123");
        driver.get(url("/movements"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("sourceWarehouse")));

        new Select(driver.findElement(By.id("sourceWarehouse"))).selectByVisibleText("Merkez Depo");
        new Select(driver.findElement(By.id("targetWarehouse"))).selectByVisibleText("Şube Depo");
        new Select(driver.findElement(By.id("transferProduct")))
                .selectByVisibleText("SP-1001 - Kablosuz Barkod Okuyucu");

        setInputValue(By.id("transferQuantity"), "5");

        WebElement successAlert = clickAndWaitForAlert(
                By.cssSelector("form[action='/stocks/transfer'] button[type='submit']"),
                "/movements",
                By.cssSelector(".alert.alert-success"));
        assertThat(successAlert.getText()).contains("Depolar arası stok transferi başarıyla gerçekleştirildi.");

        driver.get(url("/stocks"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.tagName("table")));
        String stocksSource = driver.getPageSource();
        assertThat(stocksSource).contains("45 adet");
        assertThat(stocksSource).contains("15 adet");
    }

    @Test
    @Order(11)
    void staffInsufficientStockTransferShowsDangerAlert() {
        loginAs("staff", "staff123");
        driver.get(url("/movements"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("sourceWarehouse")));

        new Select(driver.findElement(By.id("sourceWarehouse"))).selectByVisibleText("Şube Depo");
        new Select(driver.findElement(By.id("targetWarehouse"))).selectByVisibleText("Merkez Depo");
        new Select(driver.findElement(By.id("transferProduct")))
                .selectByVisibleText("SP-1001 - Kablosuz Barkod Okuyucu");

        setInputValue(By.id("transferQuantity"), "9999");

        WebElement dangerAlert = clickAndWaitForAlert(
                By.cssSelector("form[action='/stocks/transfer'] button[type='submit']"),
                "/movements",
                By.cssSelector(".alert.alert-danger"));
        assertThat(dangerAlert.getText()).contains("Yetersiz stok!");
    }

    @Test
    @Order(12)
    void staffCanRemoveStockOnMovementsPage() {
        loginAs("staff", "staff123");
        driver.get(url("/movements"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.id("outWarehouse")));

        new Select(driver.findElement(By.id("outWarehouse"))).selectByVisibleText("Merkez Depo (İstanbul)");
        new Select(driver.findElement(By.id("outProduct")))
                .selectByVisibleText("SP-1001 - Kablosuz Barkod Okuyucu");

        setInputValue(By.id("outQuantity"), "3");

        WebElement successAlert = clickAndWaitForAlert(
                By.cssSelector("form[action='/stocks/out'] button[type='submit']"),
                "/movements",
                By.cssSelector(".alert.alert-success"));
        assertThat(successAlert.getText()).contains("Stok çıkışı başarıyla tamamlandı.");
        assertThat(driver.getPageSource()).contains("OUT");

        driver.get(url("/stocks"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.tagName("table")));
        assertThat(driver.getPageSource()).contains("42 adet");
    }

    @Test
    @Order(13)
    void staffCanReceiveApprovedPurchaseOrderOnMovementsPage() {
        loginAs("staff", "staff123");
        driver.get(url("/movements"));

        WebElement successAlert = clickAndWaitForAlert(
                By.xpath("//form[contains(@action,'/receive')]/button"),
                "/movements",
                By.cssSelector(".alert.alert-success"));
        assertThat(successAlert.getText()).contains("Sipariş teslim alındı");
    }

    @Test
    @Order(14)
    void staffCanCreateAndDeliverShipmentOnShipmentsPage() {
        loginAs("staff", "staff123");
        driver.get(url("/shipments"));
        wait.until(ExpectedConditions.presenceOfElementLocated(By.name("trackingNumber")));

        driver.findElement(By.name("trackingNumber")).sendKeys("TRK-E2E-101");
        driver.findElement(By.name("carrier")).sendKeys("Sürat Kargo");

        clickAndWaitForAlert(
                By.cssSelector("form[action='/shipments'] button[type='submit']"),
                "/shipments",
                By.cssSelector(".alert.alert-success"));
        assertThat(driver.getPageSource()).contains("TRK-E2E-101");

        // PREPARING -> IN_TRANSIT
        WebElement inTransitAlert = clickAndWaitForAlert(
                By.xpath("//tr[td/code[text()='TRK-E2E-101']]//form[contains(@action,'/status')]/button"),
                "/shipments",
                By.cssSelector(".alert.alert-success"));
        assertThat(inTransitAlert.getText()).contains("IN_TRANSIT");

        // IN_TRANSIT -> DELIVERED
        WebElement deliveredAlert = clickAndWaitForAlert(
                By.xpath("//tr[td/code[text()='TRK-E2E-101']]//form[contains(@action,'/status')]/button"),
                "/shipments",
                By.cssSelector(".alert.alert-success"));
        assertThat(deliveredAlert.getText()).contains("DELIVERED");
    }

    @Test
    @Order(15)
    void staffUserCannotAccessAdminUsersPage() {
        loginAs("staff", "staff123");
        driver.get(url("/users"));

        String pageSource = driver.getPageSource();
        assertThat(pageSource).containsAnyOf("403", "Forbidden", "Whitelabel Error Page");
        assertThat(driver.getTitle()).doesNotContain("Kullanıcı & Rol Yönetimi");
    }
}
