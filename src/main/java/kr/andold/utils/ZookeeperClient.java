package kr.andold.utils;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

import org.apache.zookeeper.AddWatchMode;
import org.apache.zookeeper.CreateMode;
import org.apache.zookeeper.KeeperException;
import org.apache.zookeeper.WatchedEvent;
import org.apache.zookeeper.Watcher;
import org.apache.zookeeper.ZooDefs.Ids;
import org.apache.zookeeper.ZooKeeper;
import org.apache.zookeeper.client.ZKClientConfig;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class ZookeeperClient implements Watcher {
	private static final String ZNODE_PREFIX = "c_";
	private static final int SESSION_TIMEOUT_MILLI = 3000;
	private static final int REQUEST_TIMEOUT_MILLI = 10000;

	@Getter private volatile boolean isMaster = false;
	@Getter private volatile String currentZNodeName = "";

	// 클라이언트 교체와 상태 변경을 보호한다. 이 잠금을 잡은 채로 ZooKeeper 요청이나 close()를 하지 않는다.
	private final Object lock = new Object();
	private final int requestTimeoutMilli;

	private volatile ZooKeeper zookeeper;
	private volatile String connectString;
	private volatile String znodeElectPath;

	public ZookeeperClient() {
		this(REQUEST_TIMEOUT_MILLI);
	}

	// 테스트에서 요청 타임아웃을 짧게 하려고 둔다.
	ZookeeperClient(int requestTimeoutMilli) {
		this.requestTimeoutMilli = requestTimeoutMilli;
	}

	public String status(boolean logging) {
		List<String> children = null;
		ZooKeeper client = zookeeper;
		if (client == null) {
			log.warn("{} status({}) - 『ZooKeeper 클라이언트 없음』", Utility.indentMiddle(), logging);
		} else {
			long started = elapsedMilli();
			try {
				children = client.getChildren(znodeElectPath, false);
				if (children != null) {
					Collections.sort(children);
				}
			} catch (KeeperException e) {
				log.error("KeeperException:: {}", e.getMessage(), e);
				reconnectIfUnusable(client, e, started);
			} catch (InterruptedException e) {
				log.error("InterruptedException:: {}", e.getMessage(), e);
				Thread.currentThread().interrupt();
			} catch (Exception e) {
				log.error("Exception:: {}", e.getMessage(), e);
			}
		}

		String result = String.format("『%s』『%b』『%s』", currentZNodeName, isMaster, children);
		if (logging) {
			log.info("{} {} status({})", Utility.indentMiddle(), result, logging);
		}

		return result;
	}

	public void run(String connectString, String znodeElectPath) {
		log.info("{} run(『{}』, 『{}』)", Utility.indentStart(), connectString, znodeElectPath);

		ZooKeeper previous;
		synchronized (lock) {
			this.connectString = connectString;
			this.znodeElectPath = znodeElectPath;
			previous = replaceClient(createClient());
		}
		closeInBackground(previous);

		log.info("{} run(『{}』, 『{}』)", Utility.indentEnd(), connectString, znodeElectPath);
	}

	// 재연결하지 않고 끝낸다.
	void close() {
		ZooKeeper previous;
		synchronized (lock) {
			previous = replaceClient(null);
		}
		closeInBackground(previous);
	}

	// client가 아직 현재 클라이언트일 때만 새로 만든다. 여러 스레드가 동시에 불러도 한 번만 교체된다.
	private void reconnect(ZooKeeper client) {
		log.info("{} reconnect(『{}』)", Utility.indentStart(), currentZNodeName);

		synchronized (lock) {
			if (client != zookeeper) {
				log.info("{} reconnect(『{}』) - 『이미 교체됨』", Utility.indentEnd(), currentZNodeName);
				return;
			}
			replaceClient(createClient());
		}
		closeInBackground(client);

		log.info("{} reconnect(『{}』)", Utility.indentEnd(), currentZNodeName);
	}

	// 더 쓸 수 없는 클라이언트이면 새로 만든다. SendThread가 죽은 클라이언트는 스스로 재연결하지 못한다.
	private boolean reconnectIfUnusable(ZooKeeper client, KeeperException e, long started) {
		switch (e.code()) {
		case REQUESTTIMEOUT:
		case SESSIONEXPIRED:
			break;
		case CONNECTIONLOSS:
			// ZooKeeper 3.9.3은 요청 타임아웃을 정리하면서 오류 코드를 CONNECTIONLOSS로 덮어쓰므로 걸린 시간으로 구분한다.
			if (elapsedMilli() - started < requestTimeoutMilli) {
				return false;
			}
			break;
		default:
			return false;
		}

		reconnect(client);
		return true;
	}

	private static long elapsedMilli() {
		return System.nanoTime() / 1000000;
	}

	// lock을 잡고 호출한다.
	private ZooKeeper replaceClient(ZooKeeper client) {
		ZooKeeper previous = zookeeper;
		isMaster = false;
		currentZNodeName = "";
		zookeeper = client;
		return previous;
	}

	// lock을 잡고 호출한다. 생성자는 접속을 기다리지 않는다.
	private ZooKeeper createClient() {
		ZKClientConfig config = new ZKClientConfig();
		config.setProperty(ZKClientConfig.ZOOKEEPER_REQUEST_TIMEOUT, String.valueOf(requestTimeoutMilli));
		ClientWatcher watcher = new ClientWatcher();
		try {
			watcher.client = new ZooKeeper(connectString, SESSION_TIMEOUT_MILLI, watcher, config);
		} catch (IOException e) {
			log.error("IOException:: {}", e.getMessage(), e);
		}
		return watcher.client;
	}

	// close()도 응답을 기다리므로 호출한 스레드가 막히지 않게 따로 닫는다.
	private void closeInBackground(ZooKeeper client) {
		if (client == null) {
			return;
		}

		Thread.ofPlatform().daemon().name("zookeeper-client-close").start(() -> {
			try {
				client.close();
			} catch (Exception e) {
				log.error("Exception:: {}", e.getMessage(), e);
			}
		});
	}

	// 이벤트를 보낸 클라이언트를 구분하기 위해 클라이언트마다 하나씩 만든다.
	private class ClientWatcher implements Watcher {
		private ZooKeeper client;

		@Override
		public void process(WatchedEvent event) {
			ZooKeeper source;
			// 생성자가 끝나기 전에 온 이벤트는 client가 정해질 때까지 기다린다.
			synchronized (lock) {
				source = client;
			}
			ZookeeperClient.this.process(source, event);
		}
	}

	@Override
	public void process(WatchedEvent event) {
		process(zookeeper, event);
	}

	private void process(ZooKeeper client, WatchedEvent event) {
		if (client == null || client != zookeeper) {
			log.info("{} process(『{}』) - 『현재 클라이언트가 아니므로 무시』", Utility.indentMiddle(), event);
			return;
		}

		log.info("{} process(『{}』) - 『{}:{}』『{}』", Utility.indentStart(), event, event.getType(), event.getState(), currentZNodeName);

		switch(event.getType()) {
		case None:
			switch(event.getState()) {
			case AuthFailed:
				break;
			case ConnectedReadOnly:
				break;
			case Disconnected:
				setMaster(client, false);
				break;
			case Closed:
			case Expired:
				reconnect(client);
				break;
			case SaslAuthenticated:
				break;
			case SyncConnected:
				joinElection(client);
				break;
			default:
				break;
			}
			break;
		case NodeDeleted:
		case NodeCreated:
		case NodeDataChanged:
		case NodeChildrenChanged:
			updateMaster(client);
			break;
		default:
			break;
		}
		
		log.info("{} process(『{}』) - 『{}:{}』『{}』", Utility.indentEnd(), event, event.getType(), event.getState(), currentZNodeName);
	}

	private void joinElection(ZooKeeper client) {
		String zNodeName = currentZNodeName;
		long started = elapsedMilli();
		try {
			if (zNodeName.startsWith(ZNODE_PREFIX)) {
				deleteIfExists(client, znodeElectPath + "/" + zNodeName);
				setCurrentZNodeName(client, "");
			}
			client.addWatch(znodeElectPath, AddWatchMode.PERSISTENT);
		} catch (KeeperException e) {
			log.error("KeeperException:: {}", e.getMessage(), e);
			reconnectIfUnusable(client, e, started);
			return;
		} catch (InterruptedException e) {
			log.error("InterruptedException:: {}", e.getMessage(), e);
			return;
		}

		started = elapsedMilli();
		try {
			String zNodeFullPath = client.create(znodeElectPath + "/" + ZNODE_PREFIX, new byte[] {}, Ids.OPEN_ACL_UNSAFE, CreateMode.EPHEMERAL_SEQUENTIAL);
			setCurrentZNodeName(client, zNodeFullPath.replace(znodeElectPath + "/", ""));
		} catch (KeeperException e) {
			log.error("KeeperException:: {}", e.getMessage(), e);
			if (!reconnectIfUnusable(client, e, started) && e.code() == KeeperException.Code.CONNECTIONLOSS) {
				// 서버에는 만들어졌는데 이름을 모르는 znode가 남을 수 있으므로 세션째 버린다.
				reconnect(client);
			}
			return;
		} catch (InterruptedException e) {
			log.error("InterruptedException:: {}", e.getMessage(), e);
			return;
		}

		updateMaster(client);
	}

	private void deleteIfExists(ZooKeeper client, String path) throws KeeperException, InterruptedException {
		try {
			client.delete(path, -1);
		} catch (KeeperException.NoNodeException e) {
			log.info("{} deleteIfExists(..., 『{}』) - 『이미 없음』", Utility.indentMiddle(), path);
		}
	}

	private void updateMaster(ZooKeeper client) {
		long started = elapsedMilli();
		try {
			List<String> children = client.getChildren(znodeElectPath, false);
			Collections.sort(children);
			setMaster(client, !children.isEmpty() && children.get(0).equals(currentZNodeName));
			log.info("{} updateMaster() - {} {} {}", Utility.indentMiddle(), children, currentZNodeName, isMaster);
		} catch (KeeperException e) {
			log.error("KeeperException:: {}", e.getMessage(), e);
			setMaster(client, false);
			reconnectIfUnusable(client, e, started);
		} catch (Exception e) {
			log.error("Exception:: {}", e.getMessage(), e);
			setMaster(client, false);
		}
	}

	// 응답을 기다리는 사이에 교체된 클라이언트의 결과는 반영하지 않는다.
	private void setMaster(ZooKeeper client, boolean value) {
		synchronized (lock) {
			if (client == zookeeper) {
				isMaster = value;
			}
		}
	}

	private void setCurrentZNodeName(ZooKeeper client, String value) {
		synchronized (lock) {
			if (client == zookeeper) {
				currentZNodeName = value;
			}
		}
	}

}
