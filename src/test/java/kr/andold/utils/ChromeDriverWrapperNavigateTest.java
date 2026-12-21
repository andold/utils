package kr.andold.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.chrome.ChromeOptions;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import kr.andold.utils.ChromeDriverWrapper.Navigate;

//	headless Chrome으로 테스트 페이지를 열어 확인한다. Chrome을 띄울 수 없으면 건너뛴다.
class ChromeDriverWrapperNavigateTest {
	private static final By FRAME = By.id("frame");
	private static final By LINK = By.id("link");
	private static final By HOVER = By.id("hover");
	private static final By DONE = By.id("done");
	private static final By LOADING = By.id("loading");
	private static final By CLOSE = By.id("close");

	//	iframe의 srcdoc 속성에도 넣으므로 큰따옴표를 쓰지 않는다. send()로 보낸 이름은 기본 문서와 iframe의 on에서 모두 실행된다.
	private static final String HEADER = "<!doctype html><meta charset='utf-8'><script>"
		+ "const show = id => document.getElementById(id).style.display = 'block';"
		+ "const hide = id => document.getElementById(id).style.display = 'none';"
		+ "const on = {};"
		+ "const send = name => top.postMessage(name, '*');"
		+ "onmessage = event => { on[event.data]?.(); for (let i = 0; i < window.length; i++) window[i].postMessage(event.data, '*'); };"
		+ "</script>";
	private static final String DONE_HIDDEN = "<div id='done' style='display:none'>도착</div>";
	//	로딩이 감지되면 appender가 loaded를 보낸다. 시간으로 끝내면 느린 PC에서는 감지하기 전에 끝나 버린다.
	private static final String LOADING_UNTIL_DETECTED = "<div id='loading'>로딩</div><script>on.loaded = () => hide('loading')</script>";

	@TempDir static Path directory;
	private static ChromeDriverWrapper driver;

	private final Logger logger = (Logger) LoggerFactory.getLogger(ChromeDriverWrapper.class);
	private final List<String> loadings = new ArrayList<>();
	private final AppenderBase<ILoggingEvent> appender = new AppenderBase<>() {
		@Override
		protected void append(ILoggingEvent event) {
			String message = event.getFormattedMessage();
			if (message.contains("로딩 중")) {
				loadings.add(message);
				driver.executeScript("top.postMessage('loaded', '*')");
			}
		}
	};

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
	void before() {
		driver.get("about:blank");
		appender.start();
		logger.addAppender(appender);
	}

	@AfterEach
	void after() {
		logger.detachAppender(appender);
	}

	@Test
	void loadingOutsideIdentifierFrame() throws Exception {
		String url = page(LOADING_UNTIL_DETECTED + iframe(DONE_HIDDEN + "<script>on.loaded = () => show('done')</script>"));

		driver.navigate(Navigate.builder().title("도착").url(url).identifierFrame(FRAME).identifier(DONE).loading(LOADING).build());

		assertArrived();
		assertLoading("identifier");
	}

	@Test
	void loadingOutsideIdentifierFrameWhileWaitingLink() throws Exception {
		driver.get(page("<div id='loading'>로딩</div><div id='link' style='display:none' onclick=\"send('arrived')\">이동</div>"
			+ "<script>on.loaded = () => { hide('loading'); show('link'); }</script>"
			+ iframe(DONE_HIDDEN + "<script>on.arrived = () => show('done')</script>")));

		driver.navigate(Navigate.builder().title("도착").link(LINK).identifierFrame(FRAME).identifier(DONE).loading(LOADING).build());

		assertArrived();
		assertLoading("link");
	}

	@Test
	void loadingFrameWhileWaitingIdentifier() throws Exception {
		String url = page(iframe(LOADING_UNTIL_DETECTED) + DONE_HIDDEN + "<script>on.loaded = () => show('done')</script>");

		driver.navigate(Navigate.builder().title("도착").url(url).identifier(DONE).loadingFrame(FRAME).loading(LOADING).build());

		assertArrived();
		assertLoading("identifier");
	}

	@Test
	void loadingFrameWhileWaitingLink() throws Exception {
		driver.get(page(iframe(LOADING_UNTIL_DETECTED) + DONE_HIDDEN
			+ "<div id='link' style='display:none' onclick=\"show('done')\">이동</div><script>on.loaded = () => show('link')</script>"));

		driver.navigate(Navigate.builder().title("도착").link(LINK).identifier(DONE).loadingFrame(FRAME).loading(LOADING).build());

		assertArrived();
		assertLoading("link");
	}

	@Test
	void loadingFrameWhileWaitingMouseHover() throws Exception {
		driver.get(page(iframe(LOADING_UNTIL_DETECTED) + DONE_HIDDEN
			+ "<div id='hover' style='display:none' onmouseover=\"show('done')\">메뉴</div><script>on.loaded = () => show('hover')</script>"));

		driver.navigate(Navigate.builder().title("도착").mouseHover(HOVER).identifier(DONE).loadingFrame(FRAME).loading(LOADING).build());

		assertArrived();
		assertLoading("mouseHover");
	}

	//	닫기를 눌러야만 사라지는 팝업
	@Test
	void loadingClickInLoadingFrame() throws Exception {
		String url = page(iframe("<div id='loading'>안내<button id='close' onclick='hide(`loading`);send(`arrived`)'>닫기</button></div>")
			+ DONE_HIDDEN + "<script>on.arrived = () => show('done')</script>");

		driver.navigate(Navigate.builder().title("도착").url(url).identifier(DONE).loadingFrame(FRAME).loading(LOADING).loadingClick(CLOSE).build());

		assertArrived();
		assertLoading("identifier");
	}

	@Test
	void loadingClickWhileWaitingLink() throws Exception {
		driver.get(page("<div id='loading'>안내<button id='close' onclick=\"hide('loading');show('link')\">닫기</button></div>"
			+ "<div id='link' style='display:none' onclick=\"show('done')\">이동</div>" + DONE_HIDDEN));

		driver.navigate(Navigate.builder().title("도착").link(LINK).identifier(DONE).loading(LOADING).loadingClick(CLOSE).build());

		assertArrived();
		assertLoading("link");
	}

	//	링크를 다시 누르면 도착 표시가 사라지는 페이지
	@Test
	void skipLinkIfArrivedByExpected() throws Exception {
		driver.get(page("<div id='previous' onclick=\"show('menu');show('done')\">이전 단계</div><div id='menu' style='display:none'>메뉴</div>"
			+ "<div id='link' onclick=\"hide('done')\">이동</div>" + DONE_HIDDEN));
		Navigate previous = Navigate.builder().title("이전 단계").link(By.id("previous")).identifier(By.id("menu")).build();

		driver.navigate(Navigate.builder().title("도착").link(LINK).identifier(DONE).expected(previous).build());

		assertArrived();
	}

	//	링크를 누르고 잠시 뒤에 나타나는 메뉴
	@Test
	void waitMouseHoverAfterLink() throws Exception {
		driver.get(page("<div id='link' onclick=\"setTimeout(() => show('hover'), 500)\">이동</div>"
			+ "<div id='hover' style='display:none' onmouseover=\"show('done')\">메뉴</div>" + DONE_HIDDEN));

		driver.navigate(Navigate.builder().title("도착").link(LINK).mouseHover(HOVER).identifier(DONE).build());

		assertArrived();
	}

	@Test
	void stayInIdentifierFrame() throws Exception {
		String url = page("<div id='not' style='display:none'>다른 화면</div>" + iframe("<div id='done'>도착</div>"));
		Navigate data = Navigate.builder().title("도착").url(url).identifierFrame(FRAME).identifier(DONE).identifierNot(By.id("not")).build();

		driver.navigate(data);
		assertArrived();

		//	이미 도착해 있을 때
		driver.navigate(data);
		assertArrived();
	}

	@Test
	void noLoading() throws Exception {
		String url = page("<div id='loading' style='display:none'>로딩</div>" + DONE_HIDDEN + "<script>setTimeout(() => show('done'), 500)</script>");

		driver.navigate(Navigate.builder().title("도착").url(url).identifier(DONE).loading(LOADING).build());

		assertArrived();
		assertEquals(List.of(), loadings);
	}

	//	navigate()가 identifierFrame으로 전환해 두므로 바로 찾을 수 있어야 한다.
	private void assertArrived() {
		assertTrue(driver.isDisplayed(DONE, Duration.ZERO), "도착하지 못했거나 identifierFrame이 아님");
	}

	private void assertLoading(String step) {
		assertFalse(loadings.isEmpty(), "로딩을 감지하지 못함");
		assertTrue(loadings.get(0).contains("/9』"), () -> "대기 한도가 8에서 늘어나지 않음: " + loadings.get(0));
		assertTrue(loadings.stream().allMatch(message -> message.endsWith("(" + step + ")")), loadings::toString);
	}

	private static String page(String body) throws IOException {
		Path path = Files.createTempFile(directory, "page", ".html");
		Files.writeString(path, HEADER + body);
		return path.toUri().toString();
	}

	private static String iframe(String body) {
		return "<iframe id='frame' srcdoc=\"" + HEADER + body + "\"></iframe>";
	}

}
