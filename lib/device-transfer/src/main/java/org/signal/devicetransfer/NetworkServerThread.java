package org.signal.devicetransfer;

import android.content.Context;
import android.os.Handler;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;

import org.signal.core.util.StreamUtil;
import org.signal.core.util.logging.Log;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Performs the networking setup/tear down for the server. This includes
 * connecting to the client, generating TLS keys, performing the TLS/SAS verification,
 * running an arbitrarily provided {@link ServerTask}, and then cleaning up.
 */
final class NetworkServerThread extends Thread {

  private static final String TAG = Log.tag(NetworkServerThread.class);

  public static final int NETWORK_SERVER_STARTED         = 1001;
  public static final int NETWORK_SERVER_STOPPED         = 1002;
  public static final int NETWORK_CLIENT_CONNECTED       = 1003;
  public static final int NETWORK_CLIENT_DISCONNECTED    = 1004;
  public static final int NETWORK_CLIENT_SSL_ESTABLISHED = 1005;

  private volatile ServerSocket serverSocket;
  private volatile Socket       clientSocket;
  private volatile boolean      isRunning;

  private final Context                           context;
  private final ServerTask                        serverTask;
  private final SelfSignedIdentity.SelfSignedKeys keys;
  private final Handler                           handler;
  private final SasVerificationGate               verificationGate;

  public NetworkServerThread(@NonNull Context context,
                             @NonNull ServerTask serverTask,
                             @NonNull SelfSignedIdentity.SelfSignedKeys keys,
                             @NonNull Handler handler)
  {
    this.context          = context;
    this.serverTask       = serverTask;
    this.keys             = keys;
    this.handler          = handler;
    this.verificationGate = new SasVerificationGate();
  }

  @Override
  public void run() {
    Log.i(TAG, "Server thread running");
    isRunning = true;

    Log.i(TAG, "Starting up server socket...");
    try {
      serverSocket = SelfSignedIdentity.getServerSocketFactory(keys).createServerSocket(0);
      handler.sendMessage(handler.obtainMessage(NETWORK_SERVER_STARTED, serverSocket.getLocalPort(), 0));
      while (shouldKeepRunning() && !serverSocket.isClosed()) {
        Log.i(TAG, "Waiting for client socket accept...");

        boolean transferStarted = false;

        try {
          clientSocket = serverSocket.accept();

          if (!isRunning) {
            break;
          }

          verificationGate.reset();

          InputStream  inputStream        = clientSocket.getInputStream();
          OutputStream outputStream       = clientSocket.getOutputStream();
          int          authenticationCode = DeviceTransferAuthentication.generateServerAuthenticationCode(keys.getX509Encoded(), inputStream, outputStream);

          handler.sendMessage(handler.obtainMessage(NETWORK_CLIENT_SSL_ESTABLISHED, authenticationCode));

          verificationGate.awaitAndExchangeConfirmation(inputStream, outputStream, TAG, "client");

          transferStarted = true;
          handler.sendEmptyMessage(NETWORK_CLIENT_CONNECTED);
          serverTask.run(context, inputStream);

          outputStream.write(0x53);
          outputStream.flush();
        } catch (IOException | DeviceTransferAuthentication.DeviceTransferAuthenticationException e) {
          if (!isRunning) {
            Log.i(TAG, "Server shutting down...");
          } else if (transferStarted) {
            Log.w(TAG, "Lost connection after the transfer started, aborting instead of accepting another client.", e);
            isRunning = false;
          } else {
            Log.i(TAG, "Error connecting with or authenticating client, continuing to accept peers.", e);
          }
        } finally {
          StreamUtil.close(clientSocket);
          handler.sendEmptyMessage(NETWORK_CLIENT_DISCONNECTED);
        }
      }
    } catch (RuntimeException e) {
      throw e;
    } catch (Exception e) {
      Log.w(TAG, e);
    } finally {
      StreamUtil.close(serverSocket);
    }

    Log.i(TAG, "Server exiting");
    isRunning = false;
    handler.sendEmptyMessage(NETWORK_SERVER_STOPPED);
  }

  private boolean shouldKeepRunning() {
    return !isInterrupted() && isRunning;
  }

  @AnyThread
  public int getLocalPort() {
    ServerSocket localServerSocket = serverSocket;
    if (localServerSocket != null) {
      return localServerSocket.getLocalPort();
    }
    return 0;
  }

  @AnyThread
  public void setVerified(boolean isVerified) {
    verificationGate.setVerified(isVerified);
  }

  @AnyThread
  public void shutdown() {
    isRunning = false;
    StreamUtil.close(clientSocket);
    StreamUtil.close(serverSocket);
    interrupt();
  }
}
