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
}
