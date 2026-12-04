package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import org.opentripplanner.raptor.spi.RaptorCostCalculator;
import org.opentripplanner.raptor.spi.RaptorCostConverter;
import org.opentripplanner.raptor.spi.RaptorTransferConstraint;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;

/**
 * バスを降りるときに、その区間の「酔いの点数」に応じたコストを足す。
 * <p>
 * S = (a_curve * N_curve/L + a_signal * N_signal/L + a_stop * N_stop/L) * sqrt(T_ride)
 * <ul>
 *   <li>N_curve, N_signal, L : hops.csv の、乗ったバス停から降りたバス停までの合計（Lはkm）</li>
 *   <li>N_stop : 途中のバス停の数</li>
 *   <li>T_ride : 乗っていた時間（分）</li>
 * </ul>
 * 追加するコスト = BETA_SECONDS * S（秒）。
 * <p>
 * PatternCostCalculator と同じく、ほかの計算の上に重ねて使う。
 */
class SicknessCostCalculator<T extends DefaultTripSchedule> implements RaptorCostCalculator<T> {

  // ===== 重み（仮の値） =====
  static final double ALPHA_CURVE = 1.0;
  static final double ALPHA_SIGNAL = 1.0;
  static final double ALPHA_STOP = 1.0;
  /** 酔い1点を、何秒の遠回りと同じとみなすか */
  static final double BETA_SECONDS = 10.0;
  /** これより短い区間（km）は計算しない（0で割るのを防ぐ） */
  static final double MIN_LENGTH_KM = 0.05;
  // =========================

  private final RaptorCostCalculator<T> delegate;
  private final SicknessData data;

  SicknessCostCalculator(RaptorCostCalculator<T> delegate, SicknessData data) {
    this.delegate = delegate;
    this.data = data;
  }

  @Override
  public int boardingCost(
    boolean firstBoarding,
    int prevArrivalTime,
    int boardStopIndex,
    int boardTime,
    T trip,
    RaptorTransferConstraint transferConstraints
  ) {
    return delegate.boardingCost(
      firstBoarding,
      prevArrivalTime,
      boardStopIndex,
      boardTime,
      trip,
      transferConstraints
    );
  }

  @Override
  public int transitCost(int transitDuration, T tripScheduledBoarded) {
    return delegate.transitCost(transitDuration, tripScheduledBoarded);
  }

  @Override
  public int transitArrivalCost(
    int boardCost,
    int alightSlack,
    int transitDuration,
    T trip,
    int toStopIndex
  ) {
    int defaultCost = delegate.transitArrivalCost(
      boardCost,
      alightSlack,
      transitDuration,
      trip,
      toStopIndex
    );
    double seconds = sicknessSeconds(transitDuration, trip, toStopIndex);
    return seconds > 0 ? defaultCost + RaptorCostConverter.toRaptorCost(seconds) : defaultCost;
  }

  /** 酔いの追加コスト（秒）。計算できないときは 0。 */
  double sicknessSeconds(int transitDuration, T trip, int toStopIndex) {
    if (!(trip instanceof TripSchedule schedule)) {
      return 0;
    }
    SicknessData.Cumulative cum = data.forTrip(
      schedule.getOriginalTripTimes().getTrip().getId().getId()
    );
    if (cum == null) {
      // 表に無い便（市営バス以外など）は足さない
      return 0;
    }
    var pattern = trip.pattern();
    int nStops = pattern.numberOfStopsInPattern();
    if (nStops != cum.numberOfStops()) {
      // OTPのバス停の並びと表が合わないときは足さない
      return 0;
    }
    // 降りたバス停の位置と、乗ったバス停の位置を探す。
    // 乗った時刻 = 降りたバス停の到着時刻 - 乗っていた時間
    for (int alight = nStops - 1; alight > 0; alight--) {
      if (pattern.stopIndex(alight) != toStopIndex) {
        continue;
      }
      int boardTime = trip.arrival(alight) - transitDuration;
      for (int board = alight - 1; board >= 0; board--) {
        if (trip.departure(board) == boardTime) {
          return BETA_SECONDS * score(cum, board, alight, transitDuration);
        }
      }
    }
    return 0;
  }

  static double score(SicknessData.Cumulative c, int board, int alight, int transitDurationSec) {
    double lengthKm = (c.distM()[alight] - c.distM()[board]) / 1000.0;
    if (lengthKm < MIN_LENGTH_KM) {
      return 0;
    }
    int curves = c.curves()[alight] - c.curves()[board];
    int signals = c.signals()[alight] - c.signals()[board];
    int stops = alight - board - 1;
    double density =
      (ALPHA_CURVE * curves + ALPHA_SIGNAL * signals + ALPHA_STOP * stops) / lengthKm;
    double rideMin = Math.max(0, transitDurationSec) / 60.0;
    return density * Math.sqrt(rideMin);
  }

  @Override
  public int waitCost(int waitTimeInSeconds) {
    return delegate.waitCost(waitTimeInSeconds);
  }

  @Override
  public int calculateRemainingMinCost(
    int minTravelDuration,
    int minNumTransfers,
    int fromStopIndex
  ) {
    return delegate.calculateRemainingMinCost(minTravelDuration, minNumTransfers, fromStopIndex);
  }

  @Override
  public int costEgress(int stopIndex, boolean egressHasRides) {
    return delegate.costEgress(stopIndex, egressHasRides);
  }
}
