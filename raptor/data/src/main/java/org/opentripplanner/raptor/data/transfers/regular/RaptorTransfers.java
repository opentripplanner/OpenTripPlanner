package org.opentripplanner.raptor.data.transfers.regular;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import org.opentripplanner.raptor.spi.Flyweight;
import org.opentripplanner.raptor.spi.RaptorTransfer;
import org.opentripplanner.utils.tostring.ToStringBuilder;

/**
 * Stores the regular transfers of all stops without an object per transfer. This saves memory and
 * keeps the transfers of a stop together in memory, which is important on the hot Raptor search
 * path. The transfers of a stop are read with a flyweight iterator, see
 * {@link org.opentripplanner.raptor.spi.RaptorTransferDataProvider}.
 * <p>
 * The transfers of each stop are <b>sorted by duration</b>, transfers with the same duration
 * keep their insertion order. THIS IS EXPECTED BY RAPTOR, AND REMOVING THE SORT WOULD CAUSE
 * RAPTOR TO MISS OPTIMAL PATHS. The Raptor search stops at the first transfer that is too long,
 * so it relies on this order, see {@code StdRangeRaptorWorkerState}.
 * <p>
 * This class is immutable: neither the outer array nor a row is modified after construction. That
 * makes it safe to share rows between instances, see {@link #withRows(Map)}.
 */
final class RaptorTransfers implements Serializable {

  static final int[] EMPTY_ROW = new int[0];

  /** Number of ints for each transfer in a row: stop, duration and c1. */
  static final int STRIDE = 3;

  /** The offset of the stop, relative to the first int of a transfer in a row. */
  static final int STOP = 0;

  /** The offset of the duration, relative to the first int of a transfer in a row. */
  static final int DURATION = 1;

  /** The offset of the c1, relative to the first int of a transfer in a row. */
  static final int C1 = 2;

  /**
   * One row for each stop. A row is the transfers of the stop packed as
   * {@code [stop, duration, c1, stop, duration, c1, ...]}.
   */
  private final int[][] rows;

  /** The rows are sorted by duration, the given rows are sorted in place. */
  RaptorTransfers(int[][] rows) {
    for (var row : rows) {
      sortByDuration(row);
    }
    this.rows = rows;
  }

  private RaptorTransfers(int[][] rows, boolean sorted) {
    this.rows = rows;
  }

  /**
   * The returned iterator is a flyweight, the element returned by {@code next()} is the iterator
   * itself and is only valid until the next call to {@code next()}.
   */
  @Flyweight
  Iterator<? extends RaptorTransfer> getTransfers(int sourceStop) {
    return new TransferCursor(rows[sourceStop]);
  }

  /** The packed transfers of {@code sourceStop}. The returned array must not be modified. */
  int[] row(int sourceStop) {
    return rows[sourceStop];
  }

  /**
   * Return a copy with the rows of the given source stops replaced. Only the outer array is
   * copied, all other rows are shared with this instance.
   */
  RaptorTransfers withRows(Map<Integer, int[]> rowsBySourceStop) {
    var copy = rows.clone();
    rowsBySourceStop.forEach((sourceStop, row) -> {
      sortByDuration(row);
      copy[sourceStop] = row;
    });
    return new RaptorTransfers(copy, true);
  }

  /**
   * Sort the packed transfers of a row by duration, in place. The sort is stable: transfers with
   * the same duration keep their order.
   * <p>
   * A transfer is three ints in the row, not an object, so the row can not be sorted with a
   * comparator. A sort key is created for each transfer instead, see {@link #sortKey(int, int)}.
   * The keys are sorted as plain longs, and the transfers are then copied in the order of the keys.
   * This is fast and creates no object per transfer.
   * <p>
   * The position of a transfer is its number in the row: 0, 1, 2 and so on. It is not the index of
   * its first int in the row, which is the position multiplied by {@link #STRIDE}.
   */
  private static void sortByDuration(int[] row) {
    int size = row.length / STRIDE;
    if (size < 2) {
      return;
    }
    long[] keys = new long[size];
    for (int position = 0; position < size; ++position) {
      keys[position] = sortKey(row[position * STRIDE + DURATION], position);
    }
    Arrays.sort(keys);

    int[] sorted = new int[row.length];
    for (int newPosition = 0; newPosition < size; ++newPosition) {
      int oldPosition = positionOf(keys[newPosition]);
      System.arraycopy(row, oldPosition * STRIDE, sorted, newPosition * STRIDE, STRIDE);
    }
    System.arraycopy(sorted, 0, row, 0, row.length);
  }

  /**
   * The sort key of a transfer: the duration in the upper 32 bits and the position of the transfer
   * in the lower 32 bits. Two keys compare by duration first. If the durations are equal, they
   * compare by position, which keeps the original order.
   */
  private static long sortKey(int duration, int position) {
    return ((long) duration << 32) | position;
  }

  /** The position of the transfer of a {@link #sortKey(int, int)}, the lower 32 bits. */
  private static int positionOf(long sortKey) {
    return (int) sortKey;
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(RaptorTransfers.class).addNum("size", rows.length).toString();
  }

  /**
   * The flyweight iterator and transfer.
   * <p>
   * The cursor points to no transfer before the first call to {@code next()}, and the transfer
   * methods fail in this state. This can not happen to a caller: a cursor is only created in
   * {@link #getTransfers(int)}, which returns it as an {@code Iterator}. The only way to get the
   * cursor as a {@link RaptorTransfer} is to call {@code next()}, and then it points to a transfer.
   */
  private static final class TransferCursor implements Iterator<RaptorTransfer>, RaptorTransfer {

    private final int[] row;

    /** The index in the row of the first int of the current transfer. */
    private int offset = -STRIDE;

    TransferCursor(int[] row) {
      this.row = row;
    }

    @Override
    public boolean hasNext() {
      return offset + STRIDE < row.length;
    }

    @Override
    public RaptorTransfer next() {
      if (!hasNext()) {
        throw new NoSuchElementException();
      }
      offset += STRIDE;
      return this;
    }

    @Override
    public int stop() {
      return row[offset + STOP];
    }

    @Override
    public int durationInSeconds() {
      return row[offset + DURATION];
    }

    @Override
    public int c1() {
      return row[offset + C1];
    }

    @Override
    public RaptorTransfer materialize() {
      return new DefaultRaptorTransfer(stop(), durationInSeconds(), c1());
    }

    @Override
    public String toString() {
      // The cursor points to no transfer before the first next(), so there is no transfer to
      // print. A debugger can call this method in that state.
      return offset < 0 ? "Transfer cursor" : asString();
    }
  }
}
