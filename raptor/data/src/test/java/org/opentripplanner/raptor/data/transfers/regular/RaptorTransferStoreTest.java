package org.opentripplanner.raptor.data.transfers.regular;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;
import org.opentripplanner.raptor.spi.RaptorTransfer;

class RaptorTransferStoreTest {

  private static final int STOP_A = 0;
  private static final int STOP_B = 1;
  private static final int STOP_C = 2;
  private static final int TIME_AB = 100;
  private static final int TIME_AC = 200;
  private static final int C1_AB = 10;
  private static final int C1_AC = 20;
  private static final TxEntry TX_AB = new TxEntry(STOP_B, TIME_AB, C1_AB);
  private static final TxEntry TX_AC = new TxEntry(STOP_C, TIME_AC, C1_AC);
  private static final TxEntry TX_BA = new TxEntry(STOP_A, TIME_AB, C1_AB);
  private static final TxEntry TX_CA = new TxEntry(STOP_A, TIME_AC, C1_AC);

  @Test
  void simpleCase() {
    RaptorTransferStore subject = RaptorTransferStore.of(3)
      .addTransfer(STOP_A, STOP_B, TIME_AB, C1_AB)
      .addTransfer(STOP_A, STOP_C, TIME_AC, C1_AC)
      .build();

    assertThat(collect(subject.getTransfersFromStop(STOP_A))).containsExactly(TX_AB, TX_AC);
    assertThat(collect(subject.getTransfersFromStop(STOP_B))).isEmpty();
    assertThat(collect(subject.getTransfersFromStop(STOP_C))).isEmpty();

    assertThat(collect(subject.getTransfersToStop(STOP_A))).isEmpty();
    assertThat(collect(subject.getTransfersToStop(STOP_B))).containsExactly(TX_BA);
    assertThat(collect(subject.getTransfersToStop(STOP_C))).containsExactly(TX_CA);
  }

  @Test
  void transfersAreSortedByDuration() {
    RaptorTransferStore subject = RaptorTransferStore.of(3)
      .addTransfer(STOP_A, STOP_C, TIME_AC, C1_AC)
      .addTransfer(STOP_A, STOP_B, TIME_AB, C1_AB)
      .build();

    assertThat(collect(subject.getTransfersFromStop(STOP_A)))
      .containsExactly(TX_AB, TX_AC)
      .inOrder();
  }

  @Test
  void transfersWithSameDurationKeepInsertionOrder() {
    RaptorTransferStore subject = RaptorTransferStore.of(4)
      .addTransfer(STOP_A, STOP_C, TIME_AB, C1_AC)
      .addTransfer(STOP_A, STOP_B, TIME_AB, C1_AB)
      .addTransfer(STOP_A, 3, 50, 5)
      .build();

    assertThat(collect(subject.getTransfersFromStop(STOP_A)))
      .containsExactly(new TxEntry(3, 50, 5), new TxEntry(STOP_C, TIME_AB, C1_AC), TX_AB)
      .inOrder();
  }

  @Test
  void theIteratorIsAFlyweightAndHasNextDoesNotAdvance() {
    RaptorTransferStore subject = RaptorTransferStore.of(3)
      .addTransfer(STOP_A, STOP_B, TIME_AB, C1_AB)
      .addTransfer(STOP_A, STOP_C, TIME_AC, C1_AC)
      .build();

    var it = subject.getTransfersFromStop(STOP_A);
    assertTrue(it.hasNext());
    assertTrue(it.hasNext());
    var first = it.next();
    var second = it.next();

    // The same object is reused, only the second transfer is visible after the second next()
    assertSame(second, first);
    assertEquals(STOP_C, first.stop());
    assertFalse(it.hasNext());
    assertFalse(it.hasNext());
  }

  @Test
  void aMaterializedTransferIsValidAfterTheIteratorIsAdvanced() {
    RaptorTransferStore subject = RaptorTransferStore.of(3)
      .addTransfer(STOP_A, STOP_B, TIME_AB, C1_AB)
      .addTransfer(STOP_A, STOP_C, TIME_AC, C1_AC)
      .build();

    var it = subject.getTransfersFromStop(STOP_A);
    var first = it.next();
    var materialized = first.materialize();
    it.next();

    assertNotSame(first, materialized);
    assertEquals(STOP_B, materialized.stop());
    assertEquals(TIME_AB, materialized.durationInSeconds());
    assertEquals(C1_AB, materialized.c1());
    assertSame(materialized, materialized.materialize());
    assertEquals(new DefaultRaptorTransfer(STOP_B, TIME_AB, C1_AB), materialized);
  }

  @Test
  void theCursorIsSafeBeforeTheFirstAndAfterTheLastTransfer() {
    RaptorTransferStore subject = RaptorTransferStore.of(3)
      .addTransfer(STOP_A, STOP_B, TIME_AB, C1_AB)
      .build();

    var it = subject.getTransfersFromStop(STOP_A);
    // toString is safe before the first next(), and next() fails after the last
    assertFalse(it.toString().isEmpty());
    it.next();
    assertThat(it.toString()).contains("On-Street");
    assertThrows(NoSuchElementException.class, it::next);
  }

  @Test
  void testIteratorHasNextForEmptySet() {
    RaptorTransferStore subject = RaptorTransferStore.of(3)
      .addTransfer(STOP_A, STOP_B, 100, 10)
      .build();

    assertFalse(subject.getTransfersFromStop(STOP_C).hasNext());
  }

  @Test
  void toStringDoesNotListTheTransfers() {
    RaptorTransferStore subject = RaptorTransferStore.of(3)
      .addTransfer(STOP_A, STOP_B, TIME_AB, C1_AB)
      .build();

    assertEquals(
      "RaptorTransferStore{fromStops: RaptorTransfers{size: 3}, toStops: RaptorTransfers{size: 3}}",
      subject.toString()
    );
  }

  @Test
  void equalsAndHashCodeAreTheIdentityOfTheStore() {
    var a = RaptorTransferStore.of(3).addTransfer(STOP_A, STOP_B, TIME_AB, C1_AB).build();
    var sameTransfers = RaptorTransferStore.of(3)
      .addTransfer(STOP_A, STOP_B, TIME_AB, C1_AB)
      .build();

    assertEquals(a, a);
    assertEquals(a.hashCode(), a.hashCode());
    assertNotEquals(sameTransfers, a);
  }

  private static List<TxEntry> collect(Iterator<? extends RaptorTransfer> it) {
    List<TxEntry> result = new ArrayList<>();
    while (it.hasNext()) {
      RaptorTransfer t = it.next();
      result.add(new TxEntry(t.stop(), t.durationInSeconds(), t.c1()));
    }
    return result;
  }

  private record TxEntry(int stop, int durationInSeconds, int c1) {}
}
