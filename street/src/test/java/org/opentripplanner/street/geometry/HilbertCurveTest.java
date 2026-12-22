package org.opentripplanner.street.geometry;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class HilbertCurveTest {

  private record Point(String name, double x, double y) {}

  @Test
  void indexVisitsEveryCellOnceAndStepsToANeighbour() {
    int size = 16;
    var xs = new int[size * size];
    var ys = new int[size * size];
    var seen = new HashSet<Long>();
    for (int x = 0; x < size; x++) {
      for (int y = 0; y < size; y++) {
        long d = HilbertCurve.index(size, x, y);
        seen.add(d);
        xs[(int) d] = x;
        ys[(int) d] = y;
      }
    }
    assertEquals(size * size, seen.size());
    for (int d = 1; d < size * size; d++) {
      assertEquals(1, Math.abs(xs[d] - xs[d - 1]) + Math.abs(ys[d] - ys[d - 1]), "d=" + d);
    }
  }

  @Test
  void sortFollowsTheCurve() {
    // The first-order curve visits the quadrants in the order: lower-left, upper-left,
    // upper-right, lower-right
    var lowerLeft = new Point("LL", 10.0, 60.0);
    var upperLeft = new Point("UL", 10.0, 61.0);
    var upperRight = new Point("UR", 11.0, 61.0);
    var lowerRight = new Point("LR", 11.0, 60.0);

    var result = HilbertCurve.sort(
      List.of(upperRight, lowerRight, lowerLeft, upperLeft),
      Point::x,
      Point::y
    );

    assertEquals(List.of(lowerLeft, upperLeft, upperRight, lowerRight), result);
  }

  @Test
  void sortIsStableForElementsInTheSameCell() {
    var a = new Point("A", 10.0, 60.0);
    var b = new Point("B", 10.0, 60.0);
    var c = new Point("C", 11.0, 61.0);

    assertEquals(List.of(a, b, c), HilbertCurve.sort(List.of(c, a, b), Point::x, Point::y));
    assertEquals(List.of(b, a, c), HilbertCurve.sort(List.of(b, c, a), Point::x, Point::y));
  }

  @Test
  void sortSmallInput() {
    var a = new Point("A", 10.0, 60.0);
    assertEquals(List.of(), HilbertCurve.sort(List.<Point>of(), Point::x, Point::y));
    assertEquals(List.of(a), HilbertCurve.sort(List.of(a), Point::x, Point::y));
  }
}
