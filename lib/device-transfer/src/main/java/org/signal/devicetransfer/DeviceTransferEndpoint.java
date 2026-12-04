package org.signal.devicetransfer;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;

import androidx.annotation.AnyThread;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.signal.core.util.ThreadUtil;
import org.signal.core.util.concurrent.SignalExecutors;
import org.signal.core.util.eventbus.EventBus;
import org.signal.core.util.logging.Log;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Abstract base endpoint for WiFi Direct device-to-device transfer ({@link DeviceTransferClient} and
 * {@link DeviceTransferServer}) implementing the shared command-and-control thread, lifecycle state
 * machine, status broadcasting, and resource teardown skeleton (Template Method).
 */
abstract class DeviceTransferEndpoint implements Handler.Callback {

  protected final Context                     context;
  protected final Handler                     handler;
  protected       WifiDirect                  wifiDirect;
  protected       IpExchange.IpExchangeThread ipExchangeThread;

  private final String           tag;
  private final int              startMessageWhat;
  private final int              stopMessageWhat;
  private final int              setVerifiedMessageWhat;
  private final ShutdownCallback shutdownCallback;
  private       HandlerThread    commandAndControlThread;

  private final AtomicBoolean started = new AtomicBoolean(false);
  private final AtomicBoolean stopped = new AtomicBoolean(false);

  private boolean  terminated;
  private Runnable onStopped;

  @AnyThread
  DeviceTransferEndpoint(@NonNull Context context,
                         @NonNull String tag,
                         @NonNull String threadName,
                         int startMessageWhat,
                         int stopMessageWhat,
                         int setVerifiedMessageWhat,
                         @Nullable ShutdownCallback shutdownCallback)
  {
    this.context                 = context;
    this.tag                     = tag;
    this.startMessageWhat        = startMessageWhat;
    this.stopMessageWhat         = stopMessageWhat;
    this.setVerifiedMessageWhat  = setVerifiedMessageWhat;
    this.shutdownCallback        = shutdownCallback;
    this.commandAndControlThread = SignalExecutors.getAndStartHandlerThread(threadName, ThreadUtil.PRIORITY_IMPORTANT_BACKGROUND_THREAD);
    this.handler                 = new Handler(commandAndControlThread.getLooper(), this);
  }

  protected final void update(@NonNull TransferStatus transferStatus) {
    Log.d(tag, "transferStatus: " + transferStatus.getTransferMode().name());
    EventBus.getDefault().postSticky(transferStatus);
  }

  @MainThread
  public void start() {
    if (started.compareAndSet(false, true)) {
      update(TransferStatus.ready());
      handler.sendEmptyMessage(startMessageWhat);
    }
  }

  @MainThread
  public void stop(@NonNull Runnable onStopped) {
    if (terminated) {
      ThreadUtil.postToMain(onStopped);
      return;
    }

    this.onStopped = onStopped;

    if (stopped.compareAndSet(false, true)) {
      handler.sendEmptyMessage(stopMessageWhat);
    }
  }

  @MainThread
  public void setVerified(boolean isVerified) {
    if (!stopped.get()) {
      handler.sendMessage(handler.obtainMessage(setVerifiedMessageWhat, isVerified));
    }
  }

  protected final void shutdown() {
    stopIpExchange();
    stopNetworkThread();
    stopWifiDirect();

    if (commandAndControlThread != null) {
      Log.i(tag, "Shutting down command and control");
      commandAndControlThread.quit();
      commandAndControlThread.interrupt();
      commandAndControlThread = null;
    }

    EventBus.getDefault().removeStickyEvent(TransferStatus.class);

    ThreadUtil.postToMain(this::onTerminated);
  }

  @MainThread
  private void onTerminated() {
    terminated = true;
    if (onStopped != null) {
      Runnable callback = onStopped;
      onStopped = null;
      callback.run();
    }
  }

  protected final void internalShutdown() {
    shutdown();
    if (shutdownCallback != null) {
      ThreadUtil.postToMain(shutdownCallback::shutdown);
    }
  }

  protected abstract void stopNetworkThread();

  protected void stopWifiDirect() {
    if (wifiDirect != null) {
      Log.i(tag, "Shutting down WiFi Direct");
      wifiDirect.shutdown();
      wifiDirect = null;
    }
  }

  protected final void stopIpExchange() {
    if (ipExchangeThread != null) {
      stopThread(ipExchangeThread, ipExchangeThread::shutdown, "IP Exchange thread");
      ipExchangeThread = null;
    }
  }

  protected final void stopThread(@NonNull Thread thread, @NonNull Runnable shutdownAction, @NonNull String label) {
    shutdownAction.run();
    try {
      thread.join(TimeUnit.SECONDS.toMillis(1));
    } catch (InterruptedException e) {
      Log.i(tag, label + " took too long to shutdown", e);
    }
  }

  protected final void handleWifiDirectUnavailable(@NonNull WifiDirectUnavailableException e) {
    Log.e(tag, e);
    internalShutdown();
    if (e.getReason() == WifiDirectUnavailableException.Reason.CHANNEL_INITIALIZATION ||
        e.getReason() == WifiDirectUnavailableException.Reason.WIFI_P2P_MANAGER) {
      update(TransferStatus.unavailable());
    } else {
      update(TransferStatus.failed());
    }
  }
}
