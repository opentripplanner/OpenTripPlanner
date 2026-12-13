package org.opentripplanner.framework.io;

import java.net.SocketTimeoutException;
import org.apache.hc.core5.http.ConnectionRequestTimeoutException;

public class OtpHttpClientException extends RuntimeException {

  public OtpHttpClientException(Throwable cause) {
    super(cause.getMessage(), cause);
  }

  public OtpHttpClientException(String message) {
    super(message);
  }

  /**
   * Checks whether the exception was caused by an HTTP timeout.
   */
  public static boolean isTimeout(Throwable exception) {
    for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
      if (
        cause instanceof SocketTimeoutException ||
        cause instanceof ConnectionRequestTimeoutException
      ) {
        return true;
      }
    }
    return false;
  }
}
