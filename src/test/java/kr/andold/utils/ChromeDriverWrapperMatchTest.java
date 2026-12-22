package kr.andold.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.chrome.ChromeOptions;

//	match()가 패턴이 맞을 때만 true를 돌려주는지 headless Chrome으로 확인한다. Chrome을 띄울 수 없으면 건너뛴다.
class ChromeDriverWrapperMatchTest {
	private static final By TARGET = By.id("target");
	private static final By ABSENT = By.id("absent");
	private static final String TARGET_HTML = "<div id='target'>Create #12</div>";

	@TempDir static Path directory;
	private static ChromeDriverWrapper driver;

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
	}

	@Test
	void matchPattern() {
		assertTrue(driver.match(TARGET, "Create #[0-9]+", Duration.ZERO));
	}

	@Test
	void notMatchPattern() {
		assertFalse(driver.match(TARGET, "Remove #[0-9]+", Duration.ZERO));
	}

	//	어떤 글자와도 맞는 패턴이어도, 요소가 없으면 false다.
	@Test
	void absentElement() {
		assertFalse(driver.match(ABSENT, ".*", Duration.ZERO));
	}

	//	duration 동안 요소가 나타나기를 기다린다.
	@Test
	void waitUntilPresent() throws IOException {
		driver.get(page("<script>setTimeout(() => document.body.innerHTML = \"" + TARGET_HTML + "\", 500)</script>"));

		assertTrue(driver.match(TARGET, "Create #[0-9]+", Duration.ofSeconds(4)));
	}

	private static String page(String body) throws IOException {
		Path path = Files.createTempFile(directory, "page", ".html");
		Files.writeString(path, "<!doctype html><meta charset='utf-8'>" + body);
		return path.toUri().toString();
	}

}
