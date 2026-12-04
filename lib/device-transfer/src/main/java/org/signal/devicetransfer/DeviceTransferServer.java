package org.signal.devicetransfer;

import android.content.Context;
import android.net.NetworkInfo;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pInfo;
import android.os.Message;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.signal.core.util.logging.Log;
import org.signal.devicetransfer.SelfSignedIdentity.SelfSignedKeys;

import java.util.concurrent.TimeUnit;

/**
 * Encapsulates the logic to advertise the availability of a transfer service over a WiFi Direct
 * network, establish a WiFi Direct network, and then act as a TCP server for a {@link DeviceTransferClient}.
 * <p>
 * Once up an running, the server will continue to run until told to stop. Unlike the client the
 * server has a harder time knowing there are problems and thus doesn't have mitigations to help
 * with connectivity issues. Once connected to a client, the TCP server will run until told to stop.
 * This means that multiple serial connections to it could be made if needed.
 * <p>
 * Testing found that restarting the client worked better than restarting the server when having WiFi
 * Direct setup issues.
 */
final class DeviceTransferServer extends DeviceTransferEndpoint {

  private static final String TAG = Log.tag(DeviceTransferServer.class);

  private static final int START_SERVER               = 0;
  private static final int STOP_SERVER                = 1;
  private static final int START_IP_EXCHANGE          = 2;
  private static final int IP_EXCHANGE_SUCCESS        = 3;
  private static final int NETWORK_FAILURE            = 4;
  private static final int SET_VERIFIED               = 5;
  private static final int NETWORK_CONNECTION_CHANGED = 6;
  private static final int REFRESH_DISCOVERY          = 7;

  private static final long REFRESH_DISCOVERY_INTERVAL = TimeUnit.SECONDS.toMillis(30);

  private       NetworkServerThread serverThread;
  private final ServerTask          serverTask;
  private       boolean             networkConnected;

  @AnyThread
  public DeviceTransferServer(@NonNull Context context,
                              @NonNull ServerTask serverTask,
                              @Nullable ShutdownCallback shutdownCallback)
  {
    super(context, TAG, "server-cnc", START_SERVER, STOP_SERVER, SET_VERIFIED, shutdownCallback);
    this.serverTask = serverTask;
  }

  @Override
  public boolean handleMessage(@NonNull Message message) {
    Log.d(TAG, "Handle message: " + message.what);
    switch (message.what) {
      case START_SERVER:
        startNetworkServer();
        break;
      case STOP_SERVER:
        shutdown();
        break;
      case START_IP_EXCHANGE:
        startIpExchange((String) message.obj);
        break;
      case IP_EXCHANGE_SUCCESS:
        ipExchangeSuccessful();
        break;
      case SET_VERIFIED:
        if (serverThread != null) {
          serverThread.setVerified((Boolean) message.obj);
        }
        break;
      case NETWORK_CONNECTION_CHANGED:
        requestNetworkInfo((Boolean) message.obj);
        break;
      case REFRESH_DISCOVERY:
        refreshDiscovery();
        break;
      case NetworkServerThread.NETWORK_SERVER_STARTED:
        startWifiDirect(message.arg1);
        break;
      case NetworkServerThread.NETWORK_SERVER_STOPPED:
        update(TransferStatus.shutdown());
        internalShutdown();
        break;
      case NetworkServerThread.NETWORK_CLIENT_CONNECTED:
        stopDiscoveryService();
        update(TransferStatus.serviceConnected());
        break;
      case NetworkServerThread.NETWORK_CLIENT_DISCONNECTED:
        update(TransferStatus.networkConnected());
        break;
      case NetworkServerThread.NETWORK_CLIENT_SSL_ESTABLISHED:
        update(TransferStatus.verificationRequired((Integer) message.obj));
        break;
      default:
        internalShutdown();
        throw new AssertionError("Unknown message: " + message.what);
    }
    return false;
  }

  private void startWifiDirect(int port) {
    if (wifiDirect != null) {
      Log.e(TAG, "Server already started");
      return;
    }

    try {
      wifiDirect = new WifiDirect(context);
      wifiDirect.initialize(new WifiDirectListener());
      wifiDirect.startDiscoveryService(String.valueOf(port));
      Log.i(TAG, "Started discovery service, waiting for connections...");
      update(TransferStatus.discovery());
      handler.sendEmptyMessageDelayed(REFRESH_DISCOVERY, REFRESH_DISCOVERY_INTERVAL);
    } catch (WifiDirectUnavailableException e) {
      handleWifiDirectUnavailable(e);
    }
  }

  private void stopDiscoveryService() {
    if (wifiDirect == null) {
      return;
    }

    handler.removeMessages(REFRESH_DISCOVERY);

    try {
      Log.i(TAG, "Stopping discovery service");
      wifiDirect.stopDiscoveryService();
    } catch (WifiDirectUnavailableException e) {
      internalShutdown();
      update(TransferStatus.failed());
    }
  }

  private void refreshDiscovery() {
    if (wifiDirect == null || networkConnected) {
      return;
    }

    try {
      Log.i(TAG, "Still waiting for a client, refreshing peer discovery");
      wifiDirect.refreshPeerDiscovery();
      handler.sendEmptyMessageDelayed(REFRESH_DISCOVERY, REFRESH_DISCOVERY_INTERVAL);
    } catch (WifiDirectUnavailableException e) {
      Log.w(TAG, e);
    }
  }

  @Override
  protected void stopWifiDirect() {
    handler.removeMessages(REFRESH_DISCOVERY);
    super.stopWifiDirect();
  }

  private void requestNetworkInfo(boolean isNetworkConnected) {
    if (wifiDirect == null) {
      return;
    }

    if (isNetworkConnected) {
      networkConnected = true;
      try {
        wifiDirect.requestNetworkInfo();
      } catch (WifiDirectUnavailableException e) {
        Log.e(TAG, e);
        internalShutdown();
        update(TransferStatus.failed());
      }
    } else if (networkConnected) {
      networkConnected = false;
      Log.i(TAG, "Network disconnected, restarting WiFi Direct to advertise again");
      stopIpExchange();
      stopWifiDirect();
      if (serverThread != null) {
        serverThread.setVerified(false);
        startWifiDirect(serverThread.getLocalPort());
      }
    }
  }

  private void startNetworkServer() {
    if (serverThread != null) {
      Log.i(TAG, "Server already running");
      return;
    }

    try {
      update(TransferStatus.startingUp());
      SelfSignedKeys keys = SelfSignedIdentity.create();
      Log.i(TAG, "Spinning up network server.");
      serverThread = new NetworkServerThread(context, serverTask, keys, handler);
      serverThread.start();
    } catch (KeyGenerationFailedException e) {
      Log.w(TAG, "Error generating keys", e);
      internalShutdown();
      update(TransferStatus.failed());
    }
  }

  @Override
  protected void stopNetworkThread() {
    stopServer();
  }

  private void stopServer() {
    if (serverThread != null) {
      Log.i(TAG, "Shutting down ServerThread");
      stopThread(serverThread, serverThread::shutdown, "Server thread");
      serverThread = null;
    }
  }

  private void startIpExchange(@NonNull String groupOwnerHostAddress) {
    ipExchangeThread = IpExchange.giveIp(groupOwnerHostAddress, serverThread.getLocalPort(), handler, IP_EXCHANGE_SUCCESS);
  }

  private void ipExchangeSuccessful() {
    stopIpExchange();
  }

  final class WifiDirectListener implements WifiDirect.WifiDirectConnectionListener {

    @Override
    public void onNetworkConnected(@NonNull WifiP2pInfo info) {
      if (!info.isGroupOwner) {
        handler.sendMessage(handler.obtainMessage(START_IP_EXCHANGE, info.groupOwnerAddress.getHostAddress()));
      }
    }

    @Override
    public void onNetworkFailure() {
      handler.sendEmptyMessage(NETWORK_FAILURE);
    }

    @Override
    public void onConnectionChanged(@NonNull NetworkInfo networkInfo) {
      handler.sendMessage(handler.obtainMessage(NETWORK_CONNECTION_CHANGED, networkInfo.isConnected()));
    }

    @Override
    public void onServiceDiscovered(@NonNull WifiP2pDevice serviceDevice, @NonNull String extraInfo) { }
  }
}
