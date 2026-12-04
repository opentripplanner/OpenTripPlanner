package org.opentripplanner.routing.algorithm.raptoradapter.transit.cost;

import javax.annotation.Nullable;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;

public class CostCalculatorFactory {

  public static <T extends DefaultTripSchedule> RaptorCostCalculator<T> createCostCalculator(
    GeneralizedCostParameters generalizedCostParameters,
    @Nullable int[] stopBoardAlightTransferCosts
  ) {
    RaptorCostCalculator<T> calculator = new DefaultCostCalculator<>(
      generalizedCostParameters,
      stopBoardAlightTransferCosts
    );

    if (generalizedCostParameters.wheelchairEnabled()) {
      calculator = new WheelchairCostCalculator<>(
        calculator,
        generalizedCostParameters.wheelchairAccessibility()
      );
    }

    // append RouteCostCalculator to calculator stack if (un)preferred routes exist
    if (!generalizedCostParameters.unpreferredPatterns().isEmpty()) {
      calculator = new PatternCostCalculator<>(
        calculator,
        generalizedCostParameters.unpreferredPatterns(),
        generalizedCostParameters.unnpreferredCost()
      );
    }

    // 酔いの表が読み込めていれば、酔いのコストを重ねる（-Dsickness.dir=... で指定）
    SicknessData sicknessData = SicknessData.instance();
    if (sicknessData != null) {
      calculator = new SicknessCostCalculator<>(calculator, sicknessData);
    }

    return calculator;
  }
}
