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

package org.openlmis.buq.dto.forecasting;

import java.math.BigDecimal;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.openlmis.buq.domain.forecasting.ForecastLineItem;
import org.openlmis.buq.domain.forecasting.ForecastLineItemType;
import org.openlmis.buq.dto.BaseDto;

@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public final class ForecastLineItemDto extends BaseDto {

  private UUID orderableId;
  private ForecastLineItemType type;
  private UUID populationSegmentId;
  private Integer dosesPerTarget;
  private BigDecimal coveragePercentage;
  private BigDecimal wastagePercentage;
  private BigDecimal bufferMonths;
  private Integer targetPopulation;
  private Integer annualDemand;
  private Integer bufferStock;
  private Integer forecastedAmount;

  /**
   * Creates new instance based on domain object; a supply line item has only its amount.
   */
  public static ForecastLineItemDto newInstance(ForecastLineItem lineItem) {
    ForecastLineItemDto dto = new ForecastLineItemDto();
    dto.setId(lineItem.getId());
    dto.setOrderableId(lineItem.getOrderableId());
    dto.setType(lineItem.getType());
    if (null != lineItem.getPopulationSegment()) {
      dto.setPopulationSegmentId(lineItem.getPopulationSegment().getId());
    }
    dto.setDosesPerTarget(lineItem.getDosesPerTarget());
    dto.setCoveragePercentage(lineItem.getCoveragePercentage());
    dto.setWastagePercentage(lineItem.getWastagePercentage());
    dto.setBufferMonths(lineItem.getBufferMonths());
    dto.setTargetPopulation(lineItem.getTargetPopulation());
    dto.setAnnualDemand(lineItem.getAnnualDemand());
    dto.setBufferStock(lineItem.getBufferStock());
    dto.setForecastedAmount(lineItem.getForecastedAmount());
    return dto;
  }

}
