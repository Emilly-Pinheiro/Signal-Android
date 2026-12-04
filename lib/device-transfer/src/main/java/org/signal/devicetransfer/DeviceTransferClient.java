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

import java.util.concurrent.TimeUnit;

/**
 * Encapsulates the logic to find and establish a WiFi Direct connection with another
 * device and then perform an arbitrary {@link ClientTask} with the TCP socket.
 * <p>
 * The client attempts multiple times to establish the network and deal with connectivity
 * problems. It will also retry the task if an issue occurs while running it.
 * <p>
 * The client is setup to retry indefinitely and will only bail on its own if it's
 * unable to start {@link WifiDirect} or the network client connects and then completes
 * or failed. A call to {@link #stop()} is required to stop client from the "outside."
 * <p>
 * Summary of mitigations:
 * <ul>
 *   <li>Completely tear down and restart WiFi direct if no server is found within the timeout.</li>
 *   <li>Retry connecting to the WiFi Direct network, and after all retries fail it does a complete tear down and restart.</li>
 *   <li>Retry connecting to the server until successful, disconnected from WiFi Direct network, or told to stop.</li>
 * </ul>
 */
final class DeviceTransferClient extends DeviceTransferEndpoint {

  private static final String TAG = Log.tag(DeviceTransferClient.class);

  private static final int START_CLIENT               = 0;
  private static final int STOP_CLIENT                = 1;
  private static final int START_NETWORK_CLIENT       = 2;
  private static final int NETWORK_DISCONNECTED       = 3;
  private static final int CONNECT_TO_SERVICE         = 4;
  private static final int RESTART_CLIENT             = 5;
  private static final int START_IP_EXCHANGE          = 6;
  private static final int IP_EXCHANGE_SUCCESS        = 7;
  private static final int SET_VERIFIED               = 8;
  private static final int NETWORK_CONNECTION_CHANGED = 9;

  private       int                 remotePort;
  private final ClientTask          clientTask;
  private       NetworkClientThread clientThread;
  private final Runnable            autoRestart;

  @AnyThread
  public DeviceTransferClient(@NonNull Context context,
                              @NonNull ClientTask clientTask,
                              @Nullable ShutdownCallback shutdownCallback)
  {
    super(context, TAG, "client-cnc", START_CLIENT, STOP_CLIENT, SET_VERIFIED, shutdownCallback);
    this.clientTask  = clientTask;
    this.autoRestart = () -> {
      Log.i(TAG, "Restarting WiFi Direct since we haven't found anything yet and it could be us.");
      handler.sendEmptyMessage(RESTART_CLIENT);
    };
  }

  @Override
  public boolean handleMessage(@NonNull Message message) {
    Log.d(TAG, "Handle message: " + message.what);
    switch (message.what) {
      case START_CLIENT:
        startWifiDirect();
        break;
      case STOP_CLIENT:
        shutdown();
        break;
      case START_NETWORK_CLIENT:
        startNetworkClient((String) message.obj);
        break;
      case NETWORK_DISCONNECTED:
        stopNetworkClient();
        break;
      case CONNECT_TO_SERVICE:
        stopServiceDiscovery();
        connectToService((String) message.obj, message.arg1);
        break;
      case RESTART_CLIENT:
        stopNetworkClient();
        stopWifiDirect();
        startWifiDirect();
        break;
      case START_IP_EXCHANGE:
        startIpExchange((String) message.obj);
        break;
      case IP_EXCHANGE_SUCCESS:
        ipExchangeSuccessful((String) message.obj);
        break;
      case SET_VERIFIED:
        if (clientThread != null) {
          clientThread.setVerified((Boolean) message.obj);
        }
        break;
      case NETWORK_CONNECTION_CHANGED:
        requestNetworkInfo((Boolean) message.obj);
        break;
      case NetworkClientThread.NETWORK_CLIENT_SSL_ESTABLISHED:
        update(TransferStatus.verificationRequired((Integer) message.obj));
        break;
      case NetworkClientThread.NETWORK_CLIENT_CONNECTED:
        update(TransferStatus.serviceConnected());
        break;
      case NetworkClientThread.NETWORK_CLIENT_DISCONNECTED:
        update(TransferStatus.networkConnected());
        break;
      case NetworkClientThread.NETWORK_CLIENT_STOPPED:
        update(TransferStatus.shutdown());
        internalShutdown();
        break;
      default:
        internalShutdown();
        throw new AssertionError("Unknown message: " + message.what);
    }
    return false;
  }

  private void startWifiDirect() {
    if (wifiDirect != null) {
      Log.e(TAG, "Client already started");
      return;
    }

    update(TransferStatus.startingUp());

    try {
      wifiDirect = new WifiDirect(context);
      wifiDirect.initialize(new WifiDirectListener());
      wifiDirect.discoverService();
      Log.i(TAG, "Started service discovery, searching for service...");
      update(TransferStatus.discovery());
      handler.postDelayed(autoRestart, TimeUnit.SECONDS.toMillis(15));
    } catch (WifiDirectUnavailableException e) {
      handleWifiDirectUnavailable(e);
    }
  }

  private void stopServiceDiscovery() {
    if (wifiDirect == null) {
      return;
    }

    try {
      Log.i(TAG, "Stopping service discovery");
      wifiDirect.stopServiceDiscovery();
    } catch (WifiDirectUnavailableException e) {
      internalShutdown();
      update(TransferStatus.failed());
    }
  }

  @Override
  protected void stopWifiDirect() {
    handler.removeCallbacks(autoRestart);
    super.stopWifiDirect();
  }

  private void startNetworkClient(@NonNull String serverHostAddress) {
    if (clientThread != null) {
      Log.i(TAG, "Client already running");
      return;
    }

    Log.i(TAG, "Connection established, spinning up network client.");
    clientThread = new NetworkClientThread(context,
                                           clientTask,
                                           serverHostAddress,
                                           remotePort,
                                           handler);
    clientThread.start();
  }

  @Override
  protected void stopNetworkThread() {
    stopNetworkClient();
  }

  private void stopNetworkClient() {
    if (clientThread != null) {
      Log.i(TAG, "Shutting down ClientThread");
      stopThread(clientThread, clientThread::shutdown, "Client thread");
      clientThread = null;
    }
  }

  private void connectToService(@NonNull String deviceAddress, int port) {
    if (wifiDirect == null) {
      Log.w(TAG, "WifiDirect is not initialized, we shouldn't be here.");
      return;
    }

    if (clientThread != null) {
      Log.i(TAG, "Client is running we shouldn't be connecting again");
      return;
    }

    handler.removeCallbacks(autoRestart);

    int tries = 5;
    while ((tries--) > 0) {
      try {
        wifiDirect.connect(deviceAddress);
        update(TransferStatus.networkConnected());
        remotePort = port;
        return;
      } catch (WifiDirectUnavailableException e) {
        Log.w(TAG, "Unable to connect, tries: " + tries);
        try {
          Thread.sleep(TimeUnit.SECONDS.toMillis(2));
        } catch (InterruptedException ignored) {
          Log.i(TAG, "Interrupted while connecting to service, bail now!");
          return;
        }
      }
    }

    handler.sendMessage(handler.obtainMessage(RESTART_CLIENT));
  }

  private void requestNetworkInfo(boolean isNetworkConnected) {
    if (wifiDirect == null) {
      return;
    }

    if (isNetworkConnected) {
      Log.i(TAG, "Network connected, requesting network info");
      try {
        wifiDirect.requestNetworkInfo();
      } catch (WifiDirectUnavailableException e) {
        Log.e(TAG, e);
        internalShutdown();
        update(TransferStatus.failed());
      }
    } else {
      Log.i(TAG, "Network disconnected");
      handler.sendEmptyMessage(NETWORK_DISCONNECTED);
    }
  }

  private void startIpExchange(@NonNull String groupOwnerHostAddress) {
    ipExchangeThread = IpExchange.getIp(groupOwnerHostAddress, remotePort, handler, IP_EXCHANGE_SUCCESS);
  }

  private void ipExchangeSuccessful(@NonNull String host) {
    stopIpExchange();
    handler.sendMessage(handler.obtainMessage(START_NETWORK_CLIENT, host));
  }

  final class WifiDirectListener implements WifiDirect.WifiDirectConnectionListener {

    @Override
    public void onServiceDiscovered(@NonNull WifiP2pDevice serviceDevice, @NonNull String extraInfo) {
      int port;
      try {
        port = Integer.parseInt(extraInfo);
      } catch (NumberFormatException e) {
        Log.w(TAG, "Ignoring service with malformed extra info.");
        return;
      }
      handler.sendMessage(handler.obtainMessage(CONNECT_TO_SERVICE, port, 0, serviceDevice.deviceAddress));
    }

    @Override
    public void onNetworkConnected(@NonNull WifiP2pInfo info) {
      if (info.isGroupOwner) {
        handler.sendEmptyMessage(START_IP_EXCHANGE);
      } else if (info.groupOwnerAddress != null) {
        handler.sendMessage(handler.obtainMessage(START_NETWORK_CLIENT, info.groupOwnerAddress.getHostAddress()));
      } else {
        Log.d(TAG, "Group owner address null, re-requesting networking information.");
        handler.sendMessage(handler.obtainMessage(NETWORK_CONNECTION_CHANGED, true));
      }
    }

    @Override
    public void onNetworkFailure() {
      handler.sendEmptyMessage(NETWORK_DISCONNECTED);
    }

    @Override
    public void onConnectionChanged(@NonNull NetworkInfo networkInfo) {
      handler.sendMessage(handler.obtainMessage(NETWORK_CONNECTION_CHANGED, networkInfo.isConnected()));
    }

  }
}
