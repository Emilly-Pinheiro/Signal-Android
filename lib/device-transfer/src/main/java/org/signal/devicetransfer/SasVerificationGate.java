package org.signal.devicetransfer;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;

import org.signal.core.util.logging.Log;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Coordinates user SAS verification waiting and peer confirmation byte exchange for
 * {@link NetworkClientThread} and {@link NetworkServerThread}.
 */
final class SasVerificationGate {

  private static final int CONFIRMATION_BYTE = 0x43;

  private final Object           verificationLock = new Object();
  private volatile Boolean       isVerified;

  void reset() {
    synchronized (verificationLock) {
      isVerified = null;
    }
  }

  @AnyThread
  void setVerified(boolean isVerified) {
    this.isVerified = isVerified;
    synchronized (verificationLock) {
      verificationLock.notify();
    }
  }

  void awaitAndExchangeConfirmation(@NonNull InputStream inputStream,
                                    @NonNull OutputStream outputStream,
                                    @NonNull String tag,
                                    @NonNull String peerRole)
      throws IOException, DeviceTransferAuthentication.DeviceTransferAuthenticationException
  {
    Log.i(tag, "Waiting for user to verify sas");
    awaitUserVerification();
    Log.d(tag, "Waiting for " + peerRole + " to tell us they also verified");
    outputStream.write(CONFIRMATION_BYTE);
    outputStream.flush();
    try {
      int result = inputStream.read();
      if (result == -1) {
        Log.w(tag, "Something happened waiting for " + peerRole + " to verify");
        throw new DeviceTransferAuthentication.DeviceTransferAuthenticationException(peerRole + " disconnected while we waited");
      }
    } catch (IOException e) {
      Log.w(tag, "Something happened waiting for " + peerRole + " to verify", e);
      throw new DeviceTransferAuthentication.DeviceTransferAuthenticationException(e);
    }
  }

  private void awaitUserVerification() throws DeviceTransferAuthentication.DeviceTransferAuthenticationException {
    synchronized (verificationLock) {
      try {
        while (isVerified == null) {
          verificationLock.wait();
        }
        if (!isVerified) {
          throw new DeviceTransferAuthentication.DeviceTransferAuthenticationException("User verification failed");
        }
      } catch (InterruptedException e) {
        throw new DeviceTransferAuthentication.DeviceTransferAuthenticationException(e);
      }
    }
  }
}
