/*
 * This program is part of the OpenLMIS logistics management information system platform software.
 * Copyright © 2017 VillageReach
 *
 * This program is free software: you can redistribute it and/or modify it under the terms
 * of the GNU Affero General Public License as published by the Free Software Foundation, either
 * version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU Affero General Public License for more details. You should have received a copy of
 * the GNU Affero General Public License along with this program. If not, see
 * http://www.gnu.org/licenses.  For additional information contact info@OpenLMIS.org.
 */

package org.openlmis.buq.service.forecasting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.openlmis.buq.domain.forecasting.ForecastLineItem;
import org.openlmis.buq.domain.forecasting.ForecastingSetting;
import org.openlmis.buq.domain.forecasting.SupplyRatio;
import org.openlmis.buq.domain.forecasting.SupplyRatioType;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.util.Message;
import org.springframework.stereotype.Component;

/**
 * Computes forecast line items. Every rounded quantity is a single division of exact products,
 * so no intermediate value (such as the wastage factor) is ever rounded.
 */
@Component
public class ForecastCalculator {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal MONTHS_IN_YEAR = BigDecimal.valueOf(12);
  private static final BigDecimal MAX_AMOUNT = BigDecimal.valueOf(Integer.MAX_VALUE);

  /**
   * Returns round(catchment × percentage / 100), rounding half up.
   */
  public int targetPopulation(int catchmentPopulation, BigDecimal populationPercentage) {
    return toAmount(BigDecimal.valueOf(catchmentPopulation)
        .multiply(populationPercentage)
        .divide(HUNDRED, 0, RoundingMode.HALF_UP));
  }

  /**
   * Returns round(target × coverage / 100 × 100 / (100 − wastage) × doses), rounding half up.
   * The wastage factor 100 / (100 − wastage) is folded into one division.
   */
  public int annualDemand(int targetPopulation, BigDecimal coveragePercentage,
      BigDecimal wastagePercentage, int dosesPerTarget) {
    return toAmount(BigDecimal.valueOf(targetPopulation)
        .multiply(coveragePercentage)
        .multiply(BigDecimal.valueOf(dosesPerTarget))
        .divide(HUNDRED.subtract(wastagePercentage), 0, RoundingMode.HALF_UP));
  }

  /**
   * Returns round(annual demand × buffer months / 12), rounding half up.
   */
  public int bufferStock(int annualDemand, BigDecimal bufferMonths) {
    return toAmount(BigDecimal.valueOf(annualDemand)
        .multiply(bufferMonths)
        .divide(MONTHS_IN_YEAR, 0, RoundingMode.HALF_UP));
  }

  /**
   * Creates the vaccine line item of the given setting for the given catchment population.
   */
  public ForecastLineItem vaccineLineItem(ForecastingSetting setting, int catchmentPopulation) {
    int targetPopulation = targetPopulation(catchmentPopulation,
        setting.getPopulationSegment().getPopulationPercentage());
    int annualDemand = annualDemand(targetPopulation, setting.getCoveragePercentage(),
        setting.getWastagePercentage(), setting.getDosesPerTarget());
    int bufferStock = bufferStock(annualDemand, setting.getBufferMonths());
    int forecastedAmount = toAmount(BigDecimal.valueOf((long) annualDemand + bufferStock));

    return ForecastLineItem.vaccine(setting, targetPopulation, annualDemand, bufferStock,
        forecastedAmount);
  }

  /**
   * Creates one supply line item per supply reached through the vaccines' supply ratios, each
   * summed over the vaccines and ordered by the supply's orderable id. Per vaccine: a dose
   * ratio gives ceil(forecasted × ratio), a vial ratio ceil(ceil(forecasted / net content) ×
   * ratio), and a box ratio ceil((that vaccine's dose and vial quantities) × ratio).
   */
  public List<ForecastLineItem> supplyLineItems(List<ForecastLineItem> vaccineLineItems,
      Map<UUID, List<SupplyRatio>> ratiosByVaccineId,
      Map<UUID, BasicOrderableDto> orderablesById) {
    Map<UUID, BigDecimal> amountsBySupplyId = new TreeMap<>();

    for (ForecastLineItem vaccine : vaccineLineItems) {
      List<SupplyRatio> ratios = ratiosByVaccineId.getOrDefault(vaccine.getOrderableId(),
          Collections.emptyList());
      BigDecimal forecasted = BigDecimal.valueOf(vaccine.getForecastedAmount());
      BigDecimal doseAndVialQuantity = BigDecimal.ZERO;

      for (SupplyRatio ratio : ratios) {
        BigDecimal quantity;
        if (SupplyRatioType.DOSE == ratio.getType()) {
          quantity = ceil(forecasted.multiply(ratio.getRatio()));
        } else if (SupplyRatioType.VIAL == ratio.getType()) {
          BigDecimal vials = forecasted.divide(
              netContent(orderablesById, vaccine.getOrderableId()), 0, RoundingMode.CEILING);
          quantity = ceil(vials.multiply(ratio.getRatio()));
        } else {
          continue;
        }
        doseAndVialQuantity = doseAndVialQuantity.add(quantity);
        amountsBySupplyId.merge(ratio.getSupplyOrderableId(), quantity, BigDecimal::add);
      }

      for (SupplyRatio ratio : ratios) {
        if (SupplyRatioType.BOX == ratio.getType()) {
          amountsBySupplyId.merge(ratio.getSupplyOrderableId(),
              ceil(doseAndVialQuantity.multiply(ratio.getRatio())), BigDecimal::add);
        }
      }
    }

    List<ForecastLineItem> supplies = new ArrayList<>();
    amountsBySupplyId.forEach((supplyId, amount) -> {
      refuseForecastVaccine(supplyId, vaccineLineItems, orderablesById);
      supplies.add(ForecastLineItem.supply(supplyId, toAmount(amount)));
    });
    return supplies;
  }

  // A forecast holds one line item per product, so a supply can't also be a forecast vaccine.
  private void refuseForecastVaccine(UUID supplyId, List<ForecastLineItem> vaccineLineItems,
      Map<UUID, BasicOrderableDto> orderablesById) {
    boolean forecastAsVaccine = vaccineLineItems.stream()
        .anyMatch(vaccine -> supplyId.equals(vaccine.getOrderableId()));
    if (forecastAsVaccine) {
      BasicOrderableDto orderable = orderablesById.get(supplyId);
      Object product = null == orderable ? supplyId : orderable.getProductCode();
      throw new ValidationMessageException(
          new Message(MessageKeys.ERROR_FORECAST_SUPPLY_HAS_SETTING, product));
    }
  }

  private BigDecimal netContent(Map<UUID, BasicOrderableDto> orderablesById, UUID vaccineId) {
    BasicOrderableDto orderable = orderablesById.get(vaccineId);
    if (null == orderable || orderable.getNetContent() < 1) {
      Object product = null == orderable ? vaccineId : orderable.getProductCode();
      throw new ValidationMessageException(
          new Message(MessageKeys.ERROR_FORECAST_NET_CONTENT_INVALID, product));
    }
    return BigDecimal.valueOf(orderable.getNetContent());
  }

  private BigDecimal ceil(BigDecimal value) {
    return value.setScale(0, RoundingMode.CEILING);
  }

  private int toAmount(BigDecimal value) {
    if (value.compareTo(MAX_AMOUNT) > 0) {
      throw new ValidationMessageException(
          new Message(MessageKeys.ERROR_FORECAST_AMOUNT_TOO_LARGE, value.toPlainString()));
    }
    return value.intValueExact();
  }

}
