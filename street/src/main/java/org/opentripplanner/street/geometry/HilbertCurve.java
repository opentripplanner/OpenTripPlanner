package org.opentripplanner.street.geometry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Sort elements in the order of a <a href="https://en.wikipedia.org/wiki/Hilbert_curve">Hilbert
 * curve</a> over their (x, y) position. Elements that are close to each other in space are, in
 * most cases, also close to each other in the sorted list.
 * <p>
 * We can use this to give the elements a memory layout where neighbouring elements sit close
 * together in the heap. This reduces cache and TLB misses.
 * <p>
 * The bounding box of all elements is divided into a {@code 2^16 x 2^16} grid. Elements in the
 * same grid cell keep their input order.
 */
public final class HilbertCurve {

  /** Number of bits for each axis. */
  private static final int ORDER = 16;

  /** Number of grid cells along each axis. */
  private static final int SIZE = 1 << ORDER;

  /** The Hilbert index uses {@code 2 * ORDER} bits; the element index uses the lower 31 bits. */
  private static final int INDEX_BITS = 31;
  private static final long INDEX_MASK = (1L << INDEX_BITS) - 1;

  private HilbertCurve() {}

  /**
   * Return a new list with the given elements sorted along a Hilbert curve. The sort is stable:
   * elements in the same grid cell keep the order of the input collection.
   *
   * @param x the x position of an element, for example the longitude
   * @param y the y position of an element, for example the latitude
   */
  public static <T> List<T> sort(
    Collection<T> elements,
    ToDoubleFunction<? super T> x,
    ToDoubleFunction<? super T> y
  ) {
    // Copy first, the collection may be modified concurrently
    var input = new ArrayList<T>(elements);
    int n = input.size();
    if (n < 2) {
      return input;
    }

    double minX = Double.MAX_VALUE,
      minY = Double.MAX_VALUE;
    double maxX = -Double.MAX_VALUE,
      maxY = -Double.MAX_VALUE;
    var xs = new double[n];
    var ys = new double[n];
    for (int i = 0; i < n; ++i) {
      xs[i] = x.applyAsDouble(input.get(i));
      ys[i] = y.applyAsDouble(input.get(i));
      minX = Math.min(minX, xs[i]);
      maxX = Math.max(maxX, xs[i]);
      minY = Math.min(minY, ys[i]);
      maxY = Math.max(maxY, ys[i]);
    }
    double scaleX = (SIZE - 1) / Math.max(maxX - minX, 1e-9);
    double scaleY = (SIZE - 1) / Math.max(maxY - minY, 1e-9);

    // Pack the Hilbert index and the element index into one long, so we can sort a primitive
    // array. The element index breaks ties, so the sort is stable.
    var keys = new long[n];
    for (int i = 0; i < n; ++i) {
      int cx = (int) ((xs[i] - minX) * scaleX);
      int cy = (int) ((ys[i] - minY) * scaleY);
      keys[i] = (index(SIZE, cx, cy) << INDEX_BITS) | i;
    }
    Arrays.sort(keys);

    var result = new ArrayList<T>(n);
    for (long key : keys) {
      result.add(input.get((int) (key & INDEX_MASK)));
    }
    return result;
  }

  /**
   * The position of the grid cell {@code (x, y)} along the Hilbert curve on a {@code size x size}
   * grid. The curve starts in cell {@code (0, 0)} and ends in cell {@code (size - 1, 0)}.
   *
   * @param size the number of cells along each axis, must be a power of 2
   */
  static long index(int size, int x, int y) {
    long d = 0;
    for (int s = size / 2; s > 0; s /= 2) {
      int rx = (x & s) > 0 ? 1 : 0;
      int ry = (y & s) > 0 ? 1 : 0;
      d += (long) s * s * ((3 * rx) ^ ry);
      // Rotate the quadrant, so the sub-curve has the right orientation
      if (ry == 0) {
        if (rx == 1) {
          x = size - 1 - x;
          y = size - 1 - y;
        }
        int t = x;
        x = y;
        y = t;
      }
    }
    return d;
  }
}
