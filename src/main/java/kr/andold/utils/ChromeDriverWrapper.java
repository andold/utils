package kr.andold.utils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.openqa.selenium.By;
import org.openqa.selenium.Dimension;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.Keys;
import org.openqa.selenium.PageLoadStrategy;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.UnhandledAlertException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.interactions.Actions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class ChromeDriverWrapper extends ChromeDriver {
	private static final int PAUSE = 100;
	private static final Duration DEFAULT_TIMEOUT_DURATION = Duration.ofSeconds(8);
	private static final Duration DEFAULT_TIMEOUT_DURATION_LONG = Duration.ofSeconds(120);
	private WebDriverWait wait;

	@Data
	@Builder
	public static class Navigate {
		public String title;

		public By identifierFrame;
		public By identifier;

		public By identifierNot;

		public By linkFrame;
		public By link;
		public By mouseHover;

		public String url;

		//	loading이 iframe 안에 있으면 loadingFrame으로 지정한다. loadingClick은 loading이 보일 때 누를 요소(팝업 닫기 등)
		public By loadingFrame;
		public By loading;
		public By loadingClick;

		public Navigate expected;
		
		@Override
		public String toString() {
			String string = new String("{" + title);
			if (identifier != null) {
				string += ", id";
			}
			if (link != null) {
				string += ", link";
			}
			if (mouseHover != null) {
				string += ", mouse";
			}
			if (url != null) {
				string += ", url";
			}
			if (loading != null) {
				string += ", loading";
			}
			if (expected != null) {
				string += (", " + expected.title);
			}

			return string + "}";
		}
	}

	public static ChromeDriverWrapper defaultChromeDriver(String webdriverPath, String userDataDir) {
		log.info("{} defaultChromeDriver(『{}』, 『{}』)", Utility.indentStart(), webdriverPath, userDataDir);
		long started = System.currentTimeMillis();

		System.setProperty("webdriver.chrome.driver", webdriverPath);
		ChromeOptions options = new ChromeOptions();
		options.addArguments("--remote-allow-origins=*");
		options.addArguments("--incognito");
		options.addArguments("--window-size=1024,768");
		options.addArguments(String.format("--user-data-dir=%s", userDataDir));

		//options.addArguments("--start-maximized");
		options.addArguments("--disable-blink-features=AutomationControlled");
		options.addArguments("--disable-dev-shm-usage");
		//options.addArguments("--disable-extensions");
		options.addArguments("--disable-gpu");
		options.addArguments("--disable-infobars");
		options.addArguments("--no-sandbox");
		options.setPageLoadStrategy(PageLoadStrategy.NONE);
		
		ChromeDriverWrapper driver = new ChromeDriverWrapper(options);
		driver.wait = new WebDriverWait(driver, Duration.ofSeconds(8));

		log.info("{} {} defaultChromeDriver(『{}』, 『{}』) - {}", Utility.indentEnd(), "driver", webdriverPath, userDataDir, Utility.toStringPastTimeReadable(started));
		return driver;
	}

	public ChromeDriverWrapper() {
		super();
		this.wait = new WebDriverWait(this, Duration.ofSeconds(8));
	}
	public ChromeDriverWrapper(ChromeOptions options) {
		super(options);
		this.wait = new WebDriverWait(this, Duration.ofSeconds(8));
	}

	public boolean alertIsPresent(Duration duration) {
		try {
			WebDriverWait wait = new WebDriverWait(this, duration);
			wait.until(ExpectedConditions.alertIsPresent());
			return true;
		} catch (TimeoutException e) {
		}

		return false;
	}

	public boolean setInputValue(By by, String value) {
		try {
			WebElement e = findElement(by);
			if (e == null) {
				return false;
			}

			JavascriptExecutor jsExecutor = (JavascriptExecutor)this;
			jsExecutor.executeScript("arguments[0].value = \"" + value + "\"", e);

			return true;
		} catch (Exception e) {
		}

		return false;
	}

    /**
     * @deprecated Use findElement(By by, Duration duration)
     */
	@Deprecated
	public WebElement findElement(By xpath, int milli) throws Exception {
		log.info("{} findElement(..., {})", Utility.indentStart(), milli);
		long started = System.currentTimeMillis();
		long end = started + milli;

		//	milli가 0 이하여도 한 번은 찾는다. 끝내 못 찾으면 마지막 예외(보통 NoSuchElementException)를 던진다.
		Exception previous = null;
		for (;;) {
			try {
				WebElement e = super.findElement(xpath);

				log.info("{} {} findElement(..., {}) - {}", Utility.indentEnd(), "SUCCESS", milli, Utility.toStringPastTimeReadable(started));
				return e;
			} catch (Exception e) {
				previous = e;
			}

			if (System.currentTimeMillis() >= end) {
				break;
			}
			Utility.sleep(PAUSE);
		}

		log.info("{} {} findElement(..., {}) - {}", Utility.indentEnd(), "FAILURE", milli, Utility.toStringPastTimeReadable(started));
		throw previous;
	}

	public WebElement findElement(By by, Duration duration) throws Exception {
		Exception previous = null;

		try {
			WebElement result = null;
			Duration durationPrevious = manage().timeouts().getImplicitWaitTimeout();
			manage().timeouts().implicitlyWait(duration);

			try {
				result = findElement(by);
			} catch (Exception e) {
				previous = e;
			}

			manage().timeouts().implicitlyWait(durationPrevious);
			if (previous == null) {
				return result;
			}
		} catch (Exception e) {
			previous = e;
		}

		throw previous;
	}

	public WebElement findElement(By xpath, int milli, String... marks) throws Exception {
		Exception exception = null;
		WebElement element = null;
		while (milli >= 0) {
			try {
				element = super.findElement(xpath);
				String text = element.getText();
				boolean found = false;
				for (String mark : marks) {
					if (mark.contentEquals(text)) {
						found = true;
						break;
					}
				}

				if (found) {
					Utility.sleep(PAUSE);
					milli -= PAUSE;
					continue;
				}

				return element;
			} catch (Exception e) {
				exception = e;
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}

		if (element == null && exception == null) {
			return null;
		}

		if (exception == null) {
			return element;
		}

		throw exception;
	}

	public WebElement findElement(WebElement element, By xpath, int timeout) {
		while (timeout > 0) {
			try {
				return element.findElement(xpath);
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			timeout -= PAUSE;
		}
		return null;
	}

	public WebElement findElement(WebElement element, By by, Duration duration) {
		long milli = duration.getSeconds() * 1000;
		while (milli >= 0) {
			try {
				return element.findElement(by);
			} catch (Exception e) {
			}

			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		return null;
	}

	public boolean waitUntilTextMatch(By xpath, String pattern, Duration duration) {
		log.info("{} waitUntilTextMatch(..., 『{}』, {})", Utility.indentStart(), pattern, duration);
		long started = System.currentTimeMillis();

		try {
			WebDriverWait wait = new WebDriverWait(this, duration);
			wait.until(ExpectedConditions.textMatches(xpath, Pattern.compile(pattern)));
			log.info("{} {} waitUntilTextMatch(..., 『{}』, {}) - {}", Utility.indentEnd(), true, pattern, duration, Utility.toStringPastTimeReadable(started));
			return true;
		} catch (Exception e) {
		}

		log.info("{} {} waitUntilTextMatch(..., 『{}』, {}) - {}", Utility.indentEnd(), false, pattern, duration, Utility.toStringPastTimeReadable(started));
		return false;
	}

	public boolean waitUntilTextMatch(By xpath, String pattern) {
		log.info("{} waitUntilTextMatch(..., 『{}』)", Utility.indentStart(), pattern);
		long started = System.currentTimeMillis();

		try {
			wait.until(ExpectedConditions.textMatches(xpath, Pattern.compile(pattern)));
			log.info("{} {} waitUntilTextMatch(..., 『{}』) - {}", Utility.indentEnd(), true, pattern, Utility.toStringPastTimeReadable(started));
			return true;
		} catch (Exception e) {
		}

		log.info("{} {} waitUntilTextMatch(..., 『{}』, {}) - {}", Utility.indentEnd(), false, pattern, Utility.toStringPastTimeReadable(started));
		return false;
	}

	public boolean waitUntilTextMatch(WebElement element, By by, String pattern) {
		log.trace("{} waitUntilTextMatch(..., 『{}』)", Utility.indentStart(), pattern);

		String text = "";
		Pattern p = Pattern.compile(pattern);
		Duration duration = manage().timeouts().getImplicitWaitTimeout();
		long milli = duration.getSeconds() * 1000 + duration.getNano() / 1000;
		while (milli >= 0) {
			try {
				WebElement e = findElement(element, by, Duration.ZERO);
				text = e.getText();
				boolean found = p.matcher(text).find();
				if (found) {
					log.trace("{} 『{}:{}』waitUntilTextMatch(..., 『{}』)", Utility.indentEnd(), found, text, pattern);
					return found;
				}
			} catch (Exception e) {
			}

			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}

		log.trace("{} 『{}:{}』waitUntilTextMatch(..., 『{}』)", Utility.indentEnd(), false, text, pattern);
		return false;
	}

	public boolean waitUntilTextNotInclude(By xpath, int milli, String... marks) throws Exception {
		log.info("{} waitUntilTextNotInclude(..., {}, 『{}』)", Utility.indentStart(), milli, Utility.ellipsisEscape(marks, 16));
		long started = System.currentTimeMillis();

		while (milli >= 0) {
			try {
				boolean found = false;
				String text = getText(xpath, 1, "waitUntilTextInclude");
				for (String mark : marks) {
					if (mark.length() == 0 && text.length() > 0) {
						log.info("{} {} waitUntilTextNotInclude(..., {}, 『{}』) - {}", Utility.indentEnd(), true, milli, "marks", Utility.toStringPastTimeReadable(started));
						return true;
					}
					if (text.contains(mark)) {
						found = true;
						break;
					}
				}

				if (found) {
					Utility.sleep(PAUSE);
					milli -= PAUSE;
					continue;
				}

				log.info("{} {} waitUntilTextNotInclude(..., {}, 『{}』) - {}", Utility.indentEnd(), true, milli, "marks", Utility.toStringPastTimeReadable(started));
				return true;
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}

		log.info("{} {} waitUntilTextNotInclude(..., {}, 『{}』) - {}", Utility.indentEnd(), false, milli, "marks", Utility.toStringPastTimeReadable(started));
		return false;
	}

	public boolean waitUntilTextNotInclude(By by, String mark) throws Exception {
		Duration duration = manage().timeouts().getImplicitWaitTimeout();
		int milli = (int) (duration.getSeconds() * 1000 + duration.getNano() / 1000);
		return waitUntilTextNotInclude(by, milli, mark);
	}

	public boolean waitUntilTextNotInclude(By by, String mark, Duration duration) {
		try {
			return waitUntilTextNotInclude(by, (int)duration.getSeconds() * 1000, mark);
		} catch (Exception e) {
		}
		return false;
	}

	public boolean waitUntilTextNotBlank(By xpath, int milli) {
		log.info("{} waitUntilTextNotBlank(..., {})", Utility.indentStart(), milli);
		long started = System.currentTimeMillis();

		while (milli >= 0) {
			try {
				String text = getText(xpath, 1, "waitUntilTextNotBlank");
				if (text.isBlank()) {
					Utility.sleep(PAUSE);
					milli -= PAUSE;
					continue;
				}

				log.info("{} {} waitUntilTextNotBlank(..., {}) - {}", Utility.indentEnd(), true, milli, Utility.toStringPastTimeReadable(started));
				return true;
			} catch (Exception e) {
			}
		}

		log.info("{} {} waitUntilTextNotBlank(..., {}, 『{}』) - {}", Utility.indentEnd(), false, milli, "marks", Utility.toStringPastTimeReadable(started));
		return false;
	}

	public boolean waitUntilTextInclude(By xpath, int milli, String... marks) throws Exception {
		log.info("{} waitUntilTextInclude(..., {}, 『{}』)", Utility.indentStart(), milli, "marks");
		long started = System.currentTimeMillis();

		while (milli >= 0) {
			try {
				String text = getText(xpath, 1, "waitUntilTextInclude");
				for (String mark : marks) {
					if (text.contains(mark)) {
						log.info("{} {} waitUntilTextInclude(..., {}, 『{}』) - {}", Utility.indentEnd(), true, milli, "marks", Utility.toStringPastTimeReadable(started));
						return true;
					}
				}
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}

		log.info("{} {} waitUntilTextInclude(..., {}, 『{}』) - {}", Utility.indentEnd(), false, milli, "marks", Utility.toStringPastTimeReadable(started));
		return false;
	}

	public boolean waitUntilTextInclude(By by, String mark, Duration duration) {
		try {
			return waitUntilTextInclude(by, (int)duration.getSeconds() * 1000, mark);
		} catch (Exception e) {
		}

		return false;
	}

	public WebElement findElementIncludeText(By xpath, int milli, String string) throws Exception {
		Exception exception = null;
		while (milli >= 0) {
			try {
				List<WebElement> elements = super.findElements(xpath);
				for (WebElement e : elements) {
					String text = e.getText();
					if (text.indexOf(string) >= 0) {
						return e;
					}
				}

				Utility.sleep(PAUSE);
				milli -= PAUSE;
			} catch (Exception e) {
				exception = e;
			}
		}

		if (exception != null) {
			throw exception;
		}

		throw new Exception();
	}

	public WebElement findElementIncludeTextAndClass(By xpath, int milli, String string, String clazz) throws Exception {
		Exception exception = null;
		while (milli >= 0) {
			try {
				List<WebElement> elements = super.findElements(xpath);
				for (WebElement e : elements) {
					String text = e.getText();
					String attribute = e.getAttribute("class");
					if (text.indexOf(string) >= 0 && attribute.indexOf(clazz) >= 0) {
						return e;
					}

					Utility.sleep(PAUSE);
					milli -= PAUSE;
				}

			} catch (Exception e) {
				exception = e;
			}
		}

		throw exception;
	}

	public boolean clickIncludeTextInAttribute(By xpath, int timeout, String attrName, String text) {
		while (timeout > 0) {
			try {
				List<WebElement> elements = super.findElements(xpath);
				for (WebElement e : elements) {
					String attribute = e.getAttribute(attrName);
					if (attribute.indexOf(text) >= 0) {
						e.click();
						return true;
					}

					Utility.sleep(PAUSE);
					timeout -= PAUSE;
				}

			} catch (Exception e) {
			}
		}
		return false;
	}

	public static int compareFloat(Float left, Float right, Float epsilon) {
		if (left == null && right == null) {
			return 0;
		}
		if (left == null) {
			return -1;
		}
		if (right == null) {
			return 1;
		}
		
		Float delta = Math.abs(left - right);
		if (delta < epsilon) {
			return 0;
		}
		
		if (delta < 0) {
			return -1;
		}

		return 1;
	}

	/**
     * @deprecated Use domPropertyToBe(By by, String attribute, String pattern, Duration duration)
     */
	@Deprecated
	public Boolean domAttributeToBe(By by, String attribute, String pattern, Duration duration) {
		log.trace("{} domAttributeToBe(..., 『{}』, 『{}』, ...)", Utility.indentStart(), attribute, pattern);
		long started = System.currentTimeMillis();

		try {
			WebElement element = findElement(by, duration);
			WebDriverWait wait = new WebDriverWait(this, duration);
			Boolean result = wait.until(ExpectedConditions.domAttributeToBe(element, attribute, pattern));

			log.trace("{} {} domAttributeToBe(..., 『{}』, 『{}』, ...) - {}", Utility.indentEnd(), result, attribute, pattern, Utility.toStringPastTimeReadable(started));
			return result;
		} catch (Exception e) {
		}

		log.trace("{} {} domAttributeToBe(..., 『{}』, 『{}』, ...) - {}", Utility.indentEnd(), false, attribute, pattern, Utility.toStringPastTimeReadable(started));
		return false;
	}

	public Boolean domPropertyToBe(By by, String attribute, String pattern, Duration duration) {
		log.trace("{} domPropertyToBe(..., 『{}』, 『{}』, ...)", Utility.indentStart(), attribute, pattern);
		long started = System.currentTimeMillis();

		try {
			WebElement element = findElement(by, duration);
			WebDriverWait wait = new WebDriverWait(this, duration);
			Boolean result = wait.until(ExpectedConditions.domPropertyToBe(element, attribute, pattern));

			log.trace("{} {} domPropertyToBe(..., 『{}』, 『{}』, ...) - {}", Utility.indentEnd(), result, attribute, pattern, Utility.toStringPastTimeReadable(started));
			return result;
		} catch (Exception e) {
		}

		log.trace("{} {} domPropertyToBe(..., 『{}』, 『{}』, ...) - {}", Utility.indentEnd(), false, attribute, pattern, Utility.toStringPastTimeReadable(started));
		return false;
	}

	public String getDomProperty(By by, String attribute, Duration duration) {
		String result = "";
		Duration backupDuration = super.manage().timeouts().getImplicitWaitTimeout();

		try {
			super.manage().timeouts().implicitlyWait(duration);
			WebElement found = findElement(by);
			result = found.getDomProperty(attribute);
		} catch (Exception e) {
			log.error("Exception:: {}", e.getLocalizedMessage(), e);
		}

		super.manage().timeouts().implicitlyWait(backupDuration);
		return result;
	}
	public String getDomProperty(WebElement element, By by, String attribute, Duration duration) {
		String result = "";
		Duration backupDuration = super.manage().timeouts().getImplicitWaitTimeout();

		try {
			super.manage().timeouts().implicitlyWait(duration);
			WebElement found = element.findElement(by);
			result = found.getDomProperty(attribute);
		} catch (Exception e) {
			log.error("Exception:: {}", e.getLocalizedMessage(), e);
		}

		super.manage().timeouts().implicitlyWait(backupDuration);
		return result;
	}

	/**
     * @deprecated Use findElements(By by, Duration duration)
     */
	@Deprecated
	public List<WebElement> findElements(By xpath, int milli) throws Exception {
		List<WebElement> elements = null;
		while (milli >= 0) {
			try {
				elements = super.findElements(xpath);
				if (!elements.isEmpty()) {
					return elements;
				}
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		return elements;
	}

	public List<WebElement> findElements(By by, Duration duration) {
		List<WebElement> result = new ArrayList<>();

		try {
			Duration durationPrevious = manage().timeouts().getImplicitWaitTimeout();
			this.manage().timeouts().implicitlyWait(duration);

			try {
				result = findElements(by);
			} catch (Exception e) {
			}

			manage().timeouts().implicitlyWait(durationPrevious);
		} catch (Exception e) {
		}

		return result;
	}

	public void clear(By xpath) {
		try {
			List<WebElement> es = findElements(xpath);
			if (es == null || es.isEmpty()) {
				return;
			}

			JavascriptExecutor jsExecutor = (JavascriptExecutor)this;
			es.forEach(e -> jsExecutor.executeScript("arguments[0].parentNode.removeChild(arguments[0])", e));
		} catch (Exception e) {
		}
	}

	//	timeout은 밀리초. 0이면 기다리지 않고 한 번만 찾는다.
	public void setText(By by, String text, int timeout) {
		try {
			WebElement e = findElement(by, Duration.ofMillis(timeout));
			if (e == null) {
				return;
			}

			JavascriptExecutor jsExecutor = (JavascriptExecutor)this;
			jsExecutor.executeScript("arguments[0].innerHTML = \"" + text + "\"", e);
		} catch (Exception e) {
			//	Selenium 예외 메시지는 여러 줄이고 길어서 앞부분만 남긴다.
			log.warn("{} setText(『{}』, 『{}』, {}) - 『{}』 『{}』", Utility.indentMiddle(), by, Utility.ellipsisEscape(text, 16), timeout, e.getClass().getSimpleName(), Utility.ellipsisEscape(e.getMessage(), 64));
		}
	}

	public List<WebElement> findElements(By xpath, String mark, int milli) throws Exception {
		Exception previous = null;
		while (milli >= 0) {
			try {
				List<WebElement> es = super.findElements(xpath);
				String text = toString(es);
				if (!mark.contentEquals(text)) {
					return es;
				}
			} catch (Exception e) {
				previous = e;
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		throw previous;
	}

	public boolean isEmpty(By xpath) {
		try {
			List<WebElement> es = super.findElements(xpath);
			return es.isEmpty();
		} catch (Exception e) {
		}
		return true;
	}

	public boolean isEmpty(By xpath, int milli) {
		while (milli >= 0) {
			try {
				List<WebElement> es = super.findElements(xpath);
				return es.isEmpty();
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		return true;
	}

	public boolean isPresence(By by, Duration duration) {
		try {
			WebElement element = findElement(by, duration);
			return element != null;
		} catch (Exception e) {
		}
		return false;
	}
	//	하나라도 있으면 있는거다.
	public boolean isPresence(WebElement element, By by, Duration duration) {
		boolean result = false;
		Duration backupDuration = super.manage().timeouts().getImplicitWaitTimeout();

		try {
			super.manage().timeouts().implicitlyWait(duration);
			WebElement found = element.findElement(by);
			result = found != null;
		} catch (Exception e) {
//			log.error("Exception:: {}", e.getLocalizedMessage(), e);
		}

		super.manage().timeouts().implicitlyWait(backupDuration);
		return result;
	}

	public void click(By by, Duration duration) {
		try {
			findElement(by, duration).click();
		} catch (Exception e) {
		}
	}

	public void click(By by) {
		try {
			findElement(by).click();
		} catch (Exception e) {
		}
	}

	public void click(WebElement first, By by) {
		try {
			first.findElement(by).click();
		} catch (Exception e) {
		}
	}

	public boolean clickIfExist(By xpath) {
		try {
			WebElement e = super.findElement(xpath);
			e.click();
			return true;
		} catch (Exception e) {
		}
		return false;
	}

	public boolean clickIfExist(WebElement element, By by) {
		try {
			WebElement e = element.findElement(by);
			e.click();
			return true;
		} catch (Exception e) {
		}
		return false;
	}

	public String toString(List<WebElement> es) {
		StringBuffer buffer = new StringBuffer();
		es.forEach(e -> buffer.append(e.getText()));
		return new String(buffer);
	}

	public String extractTextContentFromTrElement(WebElement tr) {
		return extractTextContentFromTrElement(tr, "");
	}

	private static String extractTextContentFromTrElement(WebElement tr, String prefix) {
		StringBuffer sb = new StringBuffer(prefix);
		tr.findElements(By.tagName("th")).forEach(th -> {
			sb.append(th.getAttribute("textContent"));
			sb.append("\t");
		});
		tr.findElements(By.tagName("td")).forEach(td -> {
			sb.append(td.getAttribute("textContent"));
			sb.append("\t");
		});
		sb.append("\n");
		return new String(sb);
	}

	public String extractTextContentFromTableElement(WebElement e) {
		return extractTextContentFromTableElement(e, "");
	}

	public String extractTextContentFromTableElement(WebElement e, String prefix) {
		log.info("{} extractTextFromTableElement(..., 『{}』)", Utility.indentStart(), Utility.ellipsisEscape(prefix, 16));
		long started = System.currentTimeMillis();

		StringBuffer sb = new StringBuffer();
		e.findElements(By.tagName("tr")).forEach(tr -> sb.append(extractTextContentFromTrElement(tr, prefix)));
		String result = new String(sb);

		log.info("{} {} extractTextFromTableElement(..., 『{}』) - {}", Utility.indentEnd(), Utility.ellipsisEscape(result, 32), Utility.ellipsisEscape(prefix, 16), Utility.toStringPastTimeReadable(started));
		return result;
	}

	public String extractTextFromTableElement(WebElement e) {
		return extractTextFromTableElement(e, "");
	}

	public String extractTextFromTableElement(WebElement e, String prefix) {
		log.info("{} extractTextFromTableElement(..., 『{}』)", Utility.indentStart(), Utility.ellipsisEscape(prefix, 16));
		long started = System.currentTimeMillis();

		StringBuffer sb = new StringBuffer();
		e.findElements(By.tagName("tr")).forEach(tr -> sb.append(extractTextFromTrElement(tr, prefix)));
		String result = new String(sb);

		log.info("{} {} extractTextFromTableElement(..., 『{}』) - {}", Utility.indentEnd(), Utility.ellipsisEscape(result, 32), Utility.ellipsisEscape(prefix, 16), Utility.toStringPastTimeReadable(started));
		return result;
	}

	private String extractTextFromTrElement(WebElement tr, String prefix) {
		StringBuffer sb = new StringBuffer(prefix);
		tr.findElements(By.tagName("th")).forEach(th -> {
			sb.append(th.getText().replaceAll("[\n\t]+", " "));
			sb.append("\t");
		});
		tr.findElements(By.tagName("td")).forEach(td -> {
			sb.append(td.getText().replaceAll("[\n\t]+", " "));
			sb.append("\t");
		});
		sb.append("\n");
		return new String(sb);
	}

	public String getText(By by) {
		try {
			WebElement element = super.findElement(by);
			return element.getText();
		} catch (Exception e) {
		}
		return "NaN";
	}
	public String getText(By by, Duration duration) {
		String result = "NaN";

		try {
			Duration durationPrevious = manage().timeouts().getImplicitWaitTimeout();
			manage().timeouts().implicitlyWait(duration);

			try {
				WebElement element = super.findElement(by);
				result = element.getText();
			} catch (Exception e) {
			}

			manage().timeouts().implicitlyWait(durationPrevious);
		} catch (Exception e) {
		}

		return result;
	}
	public String getTextEscape(WebElement element, By by, Duration duration) {
		return Utility.escape(getText(element, by, duration));
	}

	public String getTextEscape(WebElement element, By by, Duration duration, int left) {
		return Utility.ellipsisEscape(getText(element, by, duration), left);
	}

	public String getText(By by, String defaultValue) {
		try {
			WebElement element = super.findElement(by);
			return element.getText();
		} catch (Exception e) {
		}
		return defaultValue;
	}

    /**
     * @deprecated Use getText(By by, Duration duration, String defaultValue)
     */
	@Deprecated
	public String getText(By xpath, int milli, String defaultValue) {
		long end = System.currentTimeMillis() + milli;
		List<WebElement> elements = null;
		do {
			try {
				elements = super.findElements(xpath);
				if (!elements.isEmpty()) {
					return elements.get(elements.size() - 1).getText();
				}
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
		} while (System.currentTimeMillis() < end);
		return defaultValue;
	}

	public String getText(By by, Duration duration, String defaultValue) {
		String result = defaultValue;

		try {
			Duration durationPrevious = manage().timeouts().getImplicitWaitTimeout();
			manage().timeouts().implicitlyWait(duration);

			try {
				WebElement element = super.findElement(by);
				result = element.getText();
			} catch (Exception e) {
			}

			manage().timeouts().implicitlyWait(durationPrevious);
		} catch (Exception e) {
		}

		return result;
	}

	public String getTextLast(By xpath, int milli, String value) {
		try {
			List<WebElement> es = findElements(xpath, milli);
			if (es != null && es.size() > 0) {
				WebElement e = es.get(es.size() - 1);
				return e.getText();
			}
		} catch (Exception e) {
		}

		return value;
	}

	public String getTextFromTableElement(WebElement table, String prefix) {
		String lines = table.getText();
		StringBuffer sb = new StringBuffer();
		for (String line : lines.split("\r?\n")) {
			sb.append(prefix);
			sb.append(line);
			sb.append("\n");
		}
		return sb.toString();
	}

	public boolean waitUntilIsDisplayed(By xpath, boolean b, int milli) {
		while (milli >= 0) {
			try {
				WebElement e = super.findElement(xpath);
				if (e.isDisplayed() == b) {
					return true;
				}
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		return false;
	}

	public boolean waitUntilIsDisplayed(By by, boolean b, Duration duration) {
		int milli = (int)duration.getSeconds() * 1000;
		while (milli  >= 0) {
			try {
				WebElement e = findElement(by, Duration.ZERO);
				if (e.isDisplayed() == b) {
					return true;
				}
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		return false;
	}

	public WebElement lastElement(By xpath, int timeout) {
		try {
			List<WebElement> es = findElements(xpath, timeout);
			if (es == null || es.isEmpty()) {
				return null;
			}

			return es.get(es.size() - 1);
		} catch (Exception e) {
		}
		return null;
	}

	public boolean match(By by, String pattern, Duration duration) {
		log.trace("{} match(..., 『{}』)", Utility.indentStart(), pattern);
		long started = System.currentTimeMillis();

		try {
			//	getText(by, duration)은 요소가 없으면 "NaN"을 돌려주므로 쓰지 않는다. 요소가 없으면 예외로 빠져 false가 된다.
			String text = findElement(by, duration).getText();
			boolean result = Pattern.compile(pattern).matcher(text).find();

			log.trace("{} 『{}』 match(..., 『{}』) - {}", Utility.indentEnd(), result, pattern, Utility.toStringPastTimeReadable(started));
			return result;
		} catch (Exception e) {
		}

		log.trace("{} {} match(..., 『{}』) - {}", Utility.indentEnd(), false, pattern, Utility.toStringPastTimeReadable(started));
		return false;
	}

	public void waitUntilAbsence(By by, Duration duration) {
		for (int cx = 0, sizex = (int)duration.getSeconds(); cx < sizex; cx++) {
			if (!isPresence(by, Duration.ZERO)) {
				return;
			}
			
			Utility.sleep(1000);
		}
	}

	public boolean waitUntilAttributeContains(WebElement element, By by, String attribute, String value, Duration duration) {
		boolean result = false;
		Duration backupDuration = super.manage().timeouts().getImplicitWaitTimeout();

		try {
			WebElement found = element.findElement(by);
			WebDriverWait wait = new WebDriverWait(this, duration);
			wait.until(ExpectedConditions.attributeContains(found, attribute, value));
			result = found != null;
//			log.info("{} waitUntilAttributeContains(..., 『{}』, 『{}』, ...)", Utility.indentEnd(), attribute, value);
		} catch (Exception e) {
//			log.error("Exception:: {}", e.getLocalizedMessage(), e);
		}

		super.manage().timeouts().implicitlyWait(backupDuration);
		return result;
	}

	public boolean waitUntilDisplayed(WebElement element, boolean show) {
		Duration duration = manage().timeouts().getImplicitWaitTimeout();
		long milli = duration.getSeconds() * 1000;
		while (milli  >= 0) {
			try {
				if (element.isDisplayed() == show) {
					return true;
				}
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		return false;
	}

	public boolean waitUntilDisplayed(WebElement element, By by, boolean show) {
		Duration duration = manage().timeouts().getImplicitWaitTimeout();
		long milli = duration.getSeconds() * 1000;
		while (milli >= 0) {
			try {
				WebElement e = findElement(element, by, Duration.ZERO);
				if (e.isDisplayed() == show) {
					return true;
				}
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		return false;
	}

	public boolean waitUntilExist(By xpath, boolean b, int milli) {
		while (milli >= 0) {
			try {
				super.findElement(xpath);
				if (b) {
					return true;
				}
			} catch (Exception e) {
				if (!b) {
					return true;
				}
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		return false;
	}

	public boolean waitUntilExist(By by, boolean show, Duration duration) {
		int milli = (int) (duration.getSeconds() * 1000 + duration.getNano() / 1000);
		return waitUntilExist(by, show, milli);
	}

	public boolean waitUntilNotIncludeTextLast(By xpath, int milli, String previous) {
		while (milli >= 0) {
			try {
				String current = getTextLast(xpath, 1, previous);
				if (!current.contentEquals(previous)) {
					return true;
				}
			} catch (Exception e) {
			}
			Utility.sleep(PAUSE);
			milli -= PAUSE;
		}
		return false;
	}

	public String getText(List<WebElement> result) {
		StringBuffer sb = new StringBuffer();
		for (WebElement e : result) {
			sb.append(e.getText());
		}
		return sb.toString();
	}

	public String getText(WebElement element, By by) {
		try {
			WebElement result = element.findElement(by);
			return result.getText();
		} catch (Exception e) {
		}
		return "NaN";
	}
	public String getText(WebElement element, By by, Duration duration) {
		String result = "NaN";
		try {
			Duration durationPrevious = manage().timeouts().getImplicitWaitTimeout();
			manage().timeouts().implicitlyWait(duration);

			try {
				result = element.findElement(by).getText();
			} catch (Exception e) {
			}

			manage().timeouts().implicitlyWait(durationPrevious);
		} catch (Exception e) {
		}

		return result;
	}

	public String getTextEscape(By by, Duration duration) {
		return Utility.escape(getText(by, duration));
	}
	public String getTextEscape(By by, Duration duration, int chars) {
		return Utility.ellipsisEscape(getText(by, duration), chars);
	}
	public String getTextEscape(By by, Duration duration, int left, int right) {
		return Utility.ellipsisEscape(getText(by, duration), left, right);
	}

	/**
     * @deprecated Use getDomProperty(By by, String attribute, Duration duration)
     */
	@Deprecated
	public String getAttribute(WebElement e, String attributeName, String prefix) {
		String lines = e.getAttribute(attributeName);
		StringBuffer sb = new StringBuffer();
		for (String line : lines.split("\r?\n")) {
			sb.append(prefix);
			sb.append(line);
			sb.append("\n");
		}
		return sb.toString();
	}
	/**
     * @deprecated Use getDomProperty(WebElement element, By by, String attribute, Duration duration)
     */
	@Deprecated
	public String getAttribute(WebElement element, By by, String attribute, Duration duration) {
		String result = "";
		Duration backupDuration = super.manage().timeouts().getImplicitWaitTimeout();

		try {
			super.manage().timeouts().implicitlyWait(duration);
			WebElement found = element.findElement(by);
			result = found.getAttribute(attribute);
		} catch (Exception e) {
			log.error("Exception:: {}", e.getLocalizedMessage(), e);
		}

		super.manage().timeouts().implicitlyWait(backupDuration);
		return result;
	}
	@Deprecated
	public String getAttributeLast(By xpath, String attributeName, int milli, String value) {
		try {
			List<WebElement> es = findElements(xpath, milli);
			if (es != null && es.size() > 0) {
				WebElement e = es.get(es.size() - 1);
				return e.getAttribute(attributeName);
			}
		} catch (Exception e) {
		}

		return value;
	}

	public Set<String> getNewHandles(Set<String> befores) {
		Set<String> afters = super.getWindowHandles();
		Set<String> news = new HashSet<String>();
		for (String handle : afters) {
			if (befores.contains(handle)) {
				continue;
			}
			
			news.add(handle);
		}
		
		return news;
	}

	public List<WebElement> findElements(WebElement element, By by) {
		try {
			return element.findElements(by);
		} catch (Exception e) {
		}

		return null;
	}

	public boolean visibilityOf(WebElement element) {
		try {
			wait.until(ExpectedConditions.visibilityOf(element));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean visibilityOfElementLocated(By by) {
		try {
			wait.until(ExpectedConditions.visibilityOfElementLocated(by));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean elementToBeClickable(By by) {
		try {
			wait.until(ExpectedConditions.elementToBeClickable(by));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean invisibilityOfElementLocated(By by) {
		try {
			wait.until(ExpectedConditions.invisibilityOfElementLocated(by));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean invisibilityOfElementLocated(By by, Duration duration) {
		try {
			WebDriverWait wait = new WebDriverWait(this, duration);
			wait.until(ExpectedConditions.invisibilityOfElementLocated(by));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean frameToBeAvailableAndSwitchToIt(String frame, Duration duration) {
		try {
			WebDriverWait wait = new WebDriverWait(this, duration);
			wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(frame));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}
	public boolean frameToBeAvailableAndSwitchToIt(String frame, Duration duration, boolean showException) {
		try {
			WebDriverWait wait = new WebDriverWait(this, duration);
			wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(frame));
			return true;
		} catch (Exception e) {
			if (showException) {
				log.warn("Exception:: {}", e.getLocalizedMessage(), e);
			}
		}
		return false;
	}

	public boolean visibilityOfElementLocated(By by, Duration duration) {
		for (;;) {
			try {
				WebDriverWait wait = new WebDriverWait(this, duration);
				wait.until(ExpectedConditions.visibilityOfElementLocated(by));
				return true;
			} catch (UnhandledAlertException e) {
			} catch (Exception e) {
				log.warn("Exception:: {}", e.getLocalizedMessage(), e);
				break;
			}
		}
		return false;
	}

	public WebDriver frame(By by, Duration duration) {
        try {
			return switchTo().frame(findElement(by, duration));
		} catch (Exception e) {
//			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return null;
	}

	public boolean frameToBeAvailableAndSwitchToIt(String frame) {
		try {
			wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(frame));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean elementToBeClickable(By by, Duration duration) {
		try {
			WebDriverWait wait = new WebDriverWait(this, duration);
			wait.until(ExpectedConditions.elementToBeClickable(by));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean presenceOfElementLocated(By by) {
		try {
			wait.until(ExpectedConditions.presenceOfElementLocated(by));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean presenceOfElementLocated(By by, Duration duration) {
		try {
			WebDriverWait wait = new WebDriverWait(this, duration);
			wait.until(ExpectedConditions.presenceOfElementLocated(by));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public void notPresenceOfAllElementsLocatedBy(By by, int milli) {
		long end = System.currentTimeMillis() + milli;
		do {
			try {
				wait.until(ExpectedConditions.presenceOfAllElementsLocatedBy(by));
				wait(PAUSE);
			} catch (Exception e) {
			}
		} while (System.currentTimeMillis() < end);
	}

	public boolean mouseHover(By by) {
		try {
			WebElement ele = findElement(by);
			Actions action = new Actions(this);
			action.moveToElement(ele).perform();
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean mouseClick(By by) {
		try {
			WebElement ele = findElement(by);
			Actions actions = new Actions(this);
			actions.moveToElement(ele).perform();
			actions.click().build().perform();
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean scrollTo(By by) {
		try {
			WebElement element = findElement(by);
			((JavascriptExecutor)this).executeScript("arguments[0].scrollIntoView(true);", element);
			Actions actions = new Actions(this);
			actions.moveToElement(element);
			actions.perform();
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean scrollTo(WebElement element) {
		try {
			((JavascriptExecutor)this).executeScript("arguments[0].scrollIntoView(true);", element);
			Actions actions = new Actions(this);
			actions.moveToElement(element);
			actions.perform();
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public boolean scrollTo(WebElement element, By by) {
		try {
			WebElement e = element.findElement(by);
			return scrollTo(e);
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}

	public void sendKeys(By by, String path) {
		try {
			WebElement element = super.findElement(by);
			element.sendKeys(path);
		} catch (Exception e) {
			log.error("Exception:: {}", e.getLocalizedMessage(), e);
		}
	}

	public void sendKeys(By by, Keys keys) {
		try {
			WebElement element = super.findElement(by);
			element.sendKeys(keys);
		} catch (Exception e) {
			log.error("Exception:: {}", e.getLocalizedMessage(), e);
		}
	}

	public boolean numberOfElementsToBeMoreThan(By by, int i) {
		try {
			wait.until(ExpectedConditions.numberOfElementsToBeMoreThan(by, i));
			return true;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return false;
	}
	public boolean numberOfElementsToBeMoreThan(By by, int size, Duration duration) {
		try {
			WebDriverWait wait = new WebDriverWait(this, duration);
			wait.until(ExpectedConditions.numberOfElementsToBeMoreThan(by, size));
			return true;
		} catch (Exception e) {
			//log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}

		return false;
	}

	public void refresh() {
		Window window = manage().window();
		Dimension size = window.getSize();
		window.setSize(new Dimension(size.getWidth() / 2, size.getHeight() / 2));
		window.setSize(size);
		
		String url = this.getCurrentUrl();
		this.get(url);
		this.visibilityOfElementLocated(By.tagName("body"));
	}

	public boolean isClickable(By by) {
		try {
			WebElement element = findElement(by);
			return element.isDisplayed();
		} catch (Exception e) {
		}
		return false;
	}

	public boolean isDisplayed(By by) {
		try {
			WebElement element = findElement(by);
			return element.isDisplayed();
		} catch (Exception e) {
		}
		return false;
	}

	public boolean isDisplayed(By by, Duration duration) {
		try {
			WebElement element = findElement(by, duration);
			return element.isDisplayed();
		} catch (Exception e) {
		}
		return false;
	}

	public boolean isDisplayed(WebElement element, By by) {
		try {
			WebElement result = element.findElement(by);
			return result.isDisplayed();
		} catch (Exception e) {
		}
		return false;
	}
	public boolean isDisplayed(WebElement element, By by, Duration duration) {
		boolean result = false;
		try {
			Duration durationPrevious = manage().timeouts().getImplicitWaitTimeout();
			manage().timeouts().implicitlyWait(duration);

			try {
				result = element.findElement(by).isDisplayed();
			} catch (Exception e) {
			}

			manage().timeouts().implicitlyWait(durationPrevious);
		} catch (Exception e) {
		}

		return result;
	}

	public String innerHtml(By by) {
		try {
			WebElement element = findElement(by);
			String contents = (String)((JavascriptExecutor)this).executeScript("return arguments[0].innerHTML;", element);
			return contents;
		} catch (Exception e) {
			log.warn("Exception:: {}", e.getLocalizedMessage(), e);
		}
		return "";
	}

	private boolean isIdentified(By identifierFrame, By identifier, By identifierNot) {
		switchToFrame(identifierFrame);
		if (!isDisplayed(identifier, Duration.ZERO)) {
			return false;
		}

		if (identifierNot == null) {
			return true;
		}

		switchTo().defaultContent();
		if (isDisplayed(identifierNot, Duration.ZERO)) {
			return false;
		}

		return true;
	}

	//	기본 문서로 돌아간 뒤, by가 있으면 그 frame 안으로 들어간다.
	private void switchToFrame(By by) {
		switchTo().defaultContent();
		if (by == null) {
			return;
		}

		frame(by, Duration.ZERO);
		log.debug("{} switchToFrame(『{}』) - 『{}』", Utility.indentMiddle(), by, getTextEscape(By.xpath("//body"), Duration.ZERO, 32));
	}

	//	identifierFrame과 상관없이 loadingFrame에서 찾는다. loadingFrame이 없으면 기본 문서에서 찾는다.
	private boolean isLoading(Navigate data) {
		if (data.loading == null) {
			return false;
		}

		switchToFrame(data.loadingFrame);
		return isDisplayed(data.loading, Duration.ZERO);
	}

	//	isLoading()이 true를 돌려준 직후에 부른다. loadingClick은 loading과 같은 frame에서 찾는다.
	private void waitLoading(Navigate data, String step, long cx, long sizex) {
		log.info("{} 『loading::{}/{}』navigate(..., 『{}』) - 로딩 중, 기다립니다 ({})", Utility.indentMiddle(), cx, sizex, data, step);
		if (data.loadingClick != null) {
			click(data.loadingClick);
		}
		Utility.sleep(1000);
	}

	//	linkFrame에서 by(link 또는 mouseHover)가 보일 때까지 기다리고 linkFrame으로 전환해 둔다. 기다리는 중에 이미 도착해 있으면 true
	private boolean waitLink(Navigate data, By by, String step) {
		boolean identified = false;
		for (long cx = 0, sizex = DEFAULT_TIMEOUT_DURATION.getSeconds(); cx < sizex; cx++) {
			if (isIdentified(data.identifierFrame, data.identifier, data.identifierNot)) {
				identified = true;
				break;
			}

			if (isLoading(data)) {
				sizex = Math.min(DEFAULT_TIMEOUT_DURATION_LONG.getSeconds(), sizex + 1);
				waitLoading(data, step, cx, sizex);
				continue;
			}

			switchToFrame(data.linkFrame);
			if (isDisplayed(by, Duration.ZERO)) {
				break;
			}

			Utility.sleep(1000);

			log.debug("{} 『{}::{}/{}』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), step, cx, sizex, data, getText(by, Duration.ZERO));
		}

		switchToFrame(data.linkFrame);
		return identified;
	}

	public boolean navigate(Navigate data) {
		log.debug("{} navigate(..., 『{}』)", Utility.indentStart(), data);
		if (data == null) {
			log.debug("{} 『ALREADY {}』 navigate(..., 『{}』", Utility.indentEnd(), true, data);
			return true;
		}

		try {
			log.debug("{} 『id』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, getText(data.identifier, Duration.ZERO));
			if (isIdentified(data.identifierFrame, data.identifier, data.identifierNot)) {
				switchToFrame(data.identifierFrame);
				log.debug("{} 『ALREADY {}』 『id』navigate(..., 『{}』", Utility.indentEnd(), true, data);
				return true;
			}
			log.debug("{} 『id』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, getText(data.identifier, Duration.ZERO));

			navigate(data.expected);

			if (data.url != null) {
				log.debug("{} 『url』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, data.url);
				get(data.url);
				log.debug("{} 『url』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, data.url);
			}

			if (data.link != null) {
				if (waitLink(data, data.link, "link")) {
					//	expected로 이동하고 보니 이미 도착해 있으면 다시 누르지 않는다.
					log.debug("{} 『ALREADY {}』 『link』navigate(..., 『{}』) - 클릭 생략", Utility.indentMiddle(), true, data);
				} else {
					log.debug("{} 『link』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, getText(data.link, Duration.ZERO));
					click(data.link);
					log.debug("{} 『link』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, getText(data.link, Duration.ZERO));
				}
			}

			if (data.mouseHover != null) {
				waitLink(data, data.mouseHover, "mouseHover");
				log.debug("{} 『mouseHover』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, getText(data.mouseHover, Duration.ZERO));
				mouseHover(data.mouseHover);
				log.debug("{} 『mouseHover』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, getText(data.mouseHover, Duration.ZERO));
			}

			log.debug("{} 『wait』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, getTextEscape(data.identifier, Duration.ZERO, 32, 16));
			for (long cx = 0, sizex = DEFAULT_TIMEOUT_DURATION.getSeconds(); cx < sizex; cx++) {
				if (isIdentified(data.identifierFrame, data.identifier, data.identifierNot)) {
					break;
				}

				if (isLoading(data)) {
					sizex = Math.min(DEFAULT_TIMEOUT_DURATION_LONG.getSeconds(), sizex + 1);
					waitLoading(data, "identifier", cx, sizex);
					continue;
				}

				Utility.sleep(1000);

				switchToFrame(data.identifierFrame);
				log.debug("{} 『wait::{}/{}』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), cx, sizex, data, getTextEscape(data.identifier, Duration.ZERO, 32, 16));
			}

			switchToFrame(data.identifierFrame);
			log.debug("{} 『wait』navigate(..., 『{}』) - 『{}』", Utility.indentMiddle(), data, getTextEscape(data.identifier, Duration.ZERO, 32, 16));

			log.debug("{} 『SUCCESS::{}』 navigate(..., 『{}』)", Utility.indentEnd(), true, data);
			return true;
		} catch (Exception e) {
			log.error("Exception:: {}", e.getLocalizedMessage(), e);
		}

		log.debug("{} 『FAILURE::{}』 navigate(..., 『{}』)", Utility.indentEnd(), false, data);
		return false;
	}

}
