package org.opentripplanner.street.geometry;

public class UnsupportedGeometryException extends Exception {

  public String message;

  public UnsupportedGeometryException(String message) {
    super(message);
    this.message = message;
  }
}
