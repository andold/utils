package kr.andold.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.By;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.chrome.ChromeOptions;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

//	대기 시간을 0으로 줘도 한 번은 찾는지 headless Chrome으로 확인한다. Chrome을 띄울 수 없으면 건너뛴다.
class ChromeDriverWrapperSetTextTest {
	private static final By TARGET = By.id("target");
	private static final By ABSENT = By.id("absent");
	private static final String TARGET_HTML = "<div id='target'>옛 값</div>";

	@TempDir static Path directory;
	private static ChromeDriverWrapper driver;

	private final Logger logger = (Logger) LoggerFactory.getLogger(ChromeDriverWrapper.class);
	private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

	@BeforeAll
	static void beforeAll() {
		ChromeOptions options = new ChromeOptions();
		options.addArguments("--headless=new");
		try {
			driver = new ChromeDriverWrapper(options);
		} catch (WebDriverException e) {
			Assumptions.abort("Chrome을 띄울 수 없어 건너뜀: " + e.getMessage());
		}
	}

	@AfterAll
	static void afterAll() {
		if (driver != null) {
			driver.quit();
		}
	}

	@BeforeEach
	void before() throws IOException {
		driver.manage().timeouts().implicitlyWait(Duration.ZERO);
		driver.get(page(TARGET_HTML));
		appender.start();
		logger.addAppender(appender);
	}

	@AfterEach
	void after() {
		logger.detachAppender(appender);
	}

	@Test
	void setTextWithoutWait() {
		driver.setText(TARGET, "", 0);
		assertEquals("", driver.getText(TARGET));

		driver.setText(TARGET, "새 값", 0);
		assertEquals("새 값", driver.getText(TARGET));

		assertEquals(List.of(), warnings());
	}

	//	household-helper처럼 implicit wait가 걸려 있어도 기다리지 않고, 끝나면 implicit wait를 되돌려 둔다.
	@Test
	void setTextWithoutWaitAbsent() {
		Duration implicitWait = Duration.ofSeconds(10);
		driver.manage().timeouts().implicitlyWait(implicitWait);

		long started = System.currentTimeMillis();
		driver.setText(ABSENT, "새 값", 0);
		long elapsed = System.currentTimeMillis() - started;

		assertTrue(elapsed < implicitWait.toMillis() / 2, () -> "implicit wait만큼 기다림: " + elapsed + "ms");
		assertEquals(implicitWait, driver.manage().timeouts().getImplicitWaitTimeout());
		assertEquals("옛 값", driver.getText(TARGET));

		List<String> warnings = warnings();
		assertEquals(1, warnings.size(), warnings::toString);
		assertTrue(warnings.get(0).contains("NoSuchElementException"), warnings::toString);
	}

	//	0보다 크면 요소가 나타날 때까지 기다린다.
	@Test
	void setTextWaitUntilPresent() throws IOException {
		driver.get(page("<script>setTimeout(() => document.body.innerHTML = \"" + TARGET_HTML + "\", 500)</script>"));

		driver.setText(TARGET, "새 값", 4000);

		assertEquals("새 값", driver.getText(TARGET));
	}

	@SuppressWarnings("deprecation")
	@Test
	void findElementWithoutWait() throws Exception {
		assertEquals("옛 값", driver.findElement(TARGET, 0).getText());
		assertThrows(NoSuchElementException.class, () -> driver.findElement(ABSENT, 0));
	}

	private List<String> warnings() {
		return appender.list.stream().filter(event -> event.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList();
	}

	private static String page(String body) throws IOException {
		Path path = Files.createTempFile(directory, "page", ".html");
		Files.writeString(path, "<!doctype html><meta charset='utf-8'>" + body);
		return path.toUri().toString();
	}

}
