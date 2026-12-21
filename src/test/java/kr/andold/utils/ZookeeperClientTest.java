package kr.andold.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.function.BooleanSupplier;

import org.apache.zookeeper.CreateMode;
import org.apache.zookeeper.WatchedEvent;
import org.apache.zookeeper.Watcher;
import org.apache.zookeeper.Watcher.Event.EventType;
import org.apache.zookeeper.Watcher.Event.KeeperState;
import org.apache.zookeeper.ZooDefs.Ids;
import org.apache.zookeeper.ZooKeeper;
import org.apache.zookeeper.server.NIOServerCnxnFactory;
import org.apache.zookeeper.server.ServerCnxnFactory;
import org.apache.zookeeper.server.ZooKeeperServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import lombok.extern.slf4j.Slf4j;

@Slf4j
class ZookeeperClientTest {
	private static final String ELECT_PATH = "/elect";
	private static final int REQUEST_TIMEOUT_MILLI = 1000;
	private static final Duration LIMIT = Duration.ofSeconds(5);
	private static final Duration RECOVER = Duration.ofSeconds(20);

	@TempDir Path directory;

	private final List<ZookeeperClient> clients = new ArrayList<>();
	private ServerCnxnFactory factory;
	private ZooKeeperServer server;
	private int serverPort = 0;
	private Proxy proxy;

	@BeforeAll
	static void beforeAll() {
		((Logger) LoggerFactory.getLogger("org.apache.zookeeper")).setLevel(Level.ERROR);
	}

	@BeforeEach
	void before() throws Exception {
		startServer();
		proxy = new Proxy(serverPort);

		CountDownLatch connected = new CountDownLatch(1);
		ZooKeeper zookeeper = new ZooKeeper("127.0.0.1:" + serverPort, 3000, event -> connected.countDown());
		connected.await();
		zookeeper.create(ELECT_PATH, new byte[] {}, Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT);
		zookeeper.close();
	}

	@AfterEach
	void after() throws Exception {
		clients.forEach(ZookeeperClient::close);
		proxy.close();
		stopServer();
	}

	@Test
	void statusBeforeRun() {
		ZookeeperClient client = new ZookeeperClient();

		assertEquals("『』『false』『null』", client.status(true));
	}

	@Test
	void electOneMaster() throws Exception {
		ZookeeperClient first = run();
		await(first::isMaster);
		ZookeeperClient second = run();
		await(() -> !second.getCurrentZNodeName().isEmpty() && children().size() == 2);

		assertTrue(first.isMaster());
		assertFalse(second.isMaster());
		assertTrue(second.status(true).contains(first.getCurrentZNodeName()));

		first.close();

		await(second::isMaster);
		assertFalse(first.isMaster());
	}

	@Test
	void requestTimeoutThenRecover() throws Exception {
		ZookeeperClient client = run();
		await(client::isMaster);

		ZooKeeper previous = zookeeper(client);
		proxy.blocked = true;
		// 여러 스레드가 동시에 타임아웃을 겪어도 클라이언트는 하나만 남아야 한다.
		List<Thread> threads = new ArrayList<>();
		for (int cx = 0; cx < 4; cx++) {
			threads.add(Thread.ofPlatform().daemon().start(() -> client.status(true)));
		}
		assertTimeoutPreemptively(LIMIT, () -> client.status(true));
		for (Thread thread : threads) {
			assertTrue(thread.join(LIMIT));
		}
		assertNotSame(previous, zookeeper(client));
		assertFalse(client.isMaster());

		proxy.blocked = false;
		await(client::isMaster);
		assertOnlyOneClient(client);
	}

	@Test
	void sendThreadDeadThenRecover() throws Exception {
		ZookeeperClient client = run();
		await(client::isMaster);
		ZooKeeper dead = zookeeper(client);
		killSendThread(dead);

		assertTimeoutPreemptively(LIMIT, () -> client.status(true));
		assertNotSame(dead, zookeeper(client));

		await(client::isMaster);
		assertOnlyOneClient(client);
	}

	@Test
	void sessionExpired() throws Exception {
		ZookeeperClient client = run();
		await(client::isMaster);

		for (int cx = 0; cx < 3; cx++) {
			ZooKeeper expired = zookeeper(client);
			String zNodeName = client.getCurrentZNodeName();
			server.closeSession(expired.getSessionId());

			await(() -> client.isMaster() && !zNodeName.equals(client.getCurrentZNodeName()));
			assertNotSame(expired, zookeeper(client));
		}
		assertOnlyOneClient(client);
	}

	@Test
	void ignoreEventFromReplacedClient() throws Exception {
		ZookeeperClient client = run();
		await(client::isMaster);
		ZooKeeper previous = zookeeper(client);
		Field field = ZooKeeper.class.getDeclaredField("cnxn");
		field.setAccessible(true);
		Object cnxn = field.get(previous);
		server.closeSession(previous.getSessionId());
		await(() -> client.isMaster() && zookeeper(client) != previous);
		ZooKeeper current = zookeeper(client);
		String zNodeName = client.getCurrentZNodeName();

		// 교체된 클라이언트의 watcher로 뒤늦게 온 이벤트
		Watcher watcher = defaultWatcher(cnxn);
		for (KeeperState state : List.of(KeeperState.Disconnected, KeeperState.Expired, KeeperState.Closed, KeeperState.SyncConnected)) {
			watcher.process(new WatchedEvent(EventType.None, state, null));
		}

		assertTrue(client.isMaster());
		assertEquals(zNodeName, client.getCurrentZNodeName());
		assertEquals(current, zookeeper(client));
		assertOnlyOneClient(client);
	}

	@Test
	void serverRestart() throws Exception {
		ZookeeperClient client = run();
		await(client::isMaster);

		stopServer();
		await(() -> !client.isMaster());
		assertTimeoutPreemptively(LIMIT, () -> client.status(true));

		startServer();
		await(client::isMaster);
		assertOnlyOneClient(client);
	}

	@Test
	void runTwice() throws Exception {
		ZookeeperClient client = run();
		await(client::isMaster);
		client.run(proxy.connectString(), ELECT_PATH);

		await(client::isMaster);
		assertOnlyOneClient(client);
	}

	private ZookeeperClient run() {
		ZookeeperClient client = new ZookeeperClient(REQUEST_TIMEOUT_MILLI);
		clients.add(client);
		client.run(proxy.connectString(), ELECT_PATH);
		return client;
	}

	// 이전 세션이 정리될 때까지 기다린 뒤, 잠시 지나도 하나로 유지되는지 확인한다.
	private void assertOnlyOneClient(ZookeeperClient client) throws Exception {
		BooleanSupplier only = () -> children().equals(Set.of(client.getCurrentZNodeName()))
			&& server.getZKDatabase().getSessionCount() == 1
			&& server.getNumAliveConnections() == 1;
		await(only);
		Thread.sleep(1500);
		assertTrue(only.getAsBoolean(), () -> String.format("『%s』『%s』『%d』『%d』", children(), client.getCurrentZNodeName(), server.getZKDatabase().getSessionCount(), server.getNumAliveConnections()));
		assertTrue(client.isMaster());
	}

	private Set<String> children() {
		return server.getZKDatabase().getDataTree().getNode(ELECT_PATH).getChildren();
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		long until = System.nanoTime() + RECOVER.toNanos();
		while (!condition.getAsBoolean()) {
			assertTrue(System.nanoTime() < until, "제한 시간 안에 조건을 만족하지 못함");
			Thread.sleep(50);
		}
	}

	private static Object get(Class<?> type, Object target, String name) {
		try {
			Field field = type.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(target);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static ZooKeeper zookeeper(ZookeeperClient client) {
		return (ZooKeeper) get(ZookeeperClient.class, client, "zookeeper");
	}

	private static Watcher defaultWatcher(Object cnxn) {
		Object watchManager = get(cnxn.getClass(), cnxn, "watchManager");
		return (Watcher) get(watchManager.getClass(), watchManager, "defaultWatcher");
	}

	// 연결이 끊긴 뒤의 정리 중에 예외가 나게 해서, 상태는 CONNECTED인데 SendThread만 없는 클라이언트를 만든다.
	private void killSendThread(ZooKeeper zookeeper) throws Exception {
		Object cnxn = get(ZooKeeper.class, zookeeper, "cnxn");
		Thread sendThread = (Thread) get(cnxn.getClass(), cnxn, "sendThread");
		Field pendingQueue = cnxn.getClass().getDeclaredField("pendingQueue");
		pendingQueue.setAccessible(true);
		Object queue = pendingQueue.get(cnxn);
		pendingQueue.set(cnxn, null);
		proxy.disconnect();
		assertTrue(sendThread.join(LIMIT));
		pendingQueue.set(cnxn, queue);
		assertTrue(zookeeper.getState().isAlive());
	}

	private void startServer() throws Exception {
		File data = directory.toFile();
		server = new ZooKeeperServer(data, data, 500);
		factory = new NIOServerCnxnFactory();
		factory.configure(new InetSocketAddress(InetAddress.getLoopbackAddress(), serverPort), 100);
		factory.startup(server);
		serverPort = factory.getLocalPort();
	}

	private void stopServer() throws Exception {
		factory.shutdown();
		server.getZKDatabase().close();
	}

	// 서버 앞에서 요청을 삼키는 프록시. blocked이면 ping만 통과시켜 세션은 유지되고 요청에는 응답이 없게 한다.
	private static class Proxy implements Closeable {
		private static final int PING_XID = -2;

		private final ServerSocket listener = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
		private final int serverPort;
		private volatile boolean blocked = false;

		Proxy(int serverPort) throws IOException {
			this.serverPort = serverPort;
			start(this::accept);
		}

		String connectString() {
			return "127.0.0.1:" + listener.getLocalPort();
		}

		void disconnect() {
			sockets.forEach(Proxy::closeQuietly);
			sockets.clear();
		}

		@Override
		public void close() throws IOException {
			listener.close();
			disconnect();
		}

		private void accept() throws IOException {
			while (true) {
				Socket client = listener.accept();
				Socket server = new Socket();
				try {
					server.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), serverPort), 1000);
				} catch (IOException e) {
					closeQuietly(client);
					continue;
				}
				sockets.add(client);
				sockets.add(server);
				start(() -> pump(client, server, () -> forwardRequests(client, server)));
				start(() -> pump(client, server, () -> server.getInputStream().transferTo(client.getOutputStream())));
			}
		}

		private void pump(Socket client, Socket server, IoTask task) throws IOException {
			try {
				task.run();
			} finally {
				closeQuietly(client);
				closeQuietly(server);
			}
		}

		private void forwardRequests(Socket client, Socket server) throws IOException {
			DataInputStream in = new DataInputStream(client.getInputStream());
			DataOutputStream out = new DataOutputStream(server.getOutputStream());
			for (boolean handshake = true; true; handshake = false) {
				byte[] frame = new byte[in.readInt()];
				in.readFully(frame);
				if (blocked && !handshake && ByteBuffer.wrap(frame).getInt() != PING_XID) {
					continue;
				}
				byte[] packet = ByteBuffer.allocate(4 + frame.length).putInt(frame.length).put(frame).array();
				out.write(packet);
			}
		}

		private static void closeQuietly(Socket socket) {
			try {
				socket.close();
			} catch (IOException e) {
				log.trace("IOException:: {}", e.getMessage(), e);
			}
		}

		private static void start(IoTask task) {
			Thread.ofPlatform().daemon().name("zookeeper-test-proxy").start(() -> {
				try {
					task.run();
				} catch (IOException e) {
					log.trace("IOException:: {}", e.getMessage(), e);
				}
			});
		}

		private interface IoTask {
			void run() throws IOException;
		}
	}

}
