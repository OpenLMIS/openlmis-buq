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

import static com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastRejection;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.domain.forecasting.ForecastStatusChange;
import org.openlmis.buq.dto.BaseDto;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;

@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public final class ForecastDto extends BaseDto {

  private UUID facilityId;
  private UUID programId;
  private Integer targetYear;
  private ForecastStatus status;
  private Integer catchmentPopulation;
  private UUID supervisoryNodeId;

  @JsonFormat(shape = STRING)
  private ZonedDateTime createdDate;

  @JsonFormat(shape = STRING)
  private ZonedDateTime modifiedDate;

  // absent from search results
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private List<ForecastLineItemDto> lineItems;

  // absent from search results
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private List<ForecastStatusChangeDto> statusChanges;

  // returned by prepare only
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private List<Product> productsWithoutSetting;

  /**
   * Creates new instance based on domain object, with the program's products that have no
   * forecasting setting.
   */
  public static ForecastDto newInstance(Forecast forecast,
      List<BasicOrderableDto> productsWithoutSetting) {
    return newInstance(forecast, Collections.emptyMap(), productsWithoutSetting);
  }

  /**
   * Creates new instance based on domain object, with its rejections as {@link
   * #newInstance(Forecast, Map)} does and the program's products that have no forecasting
   * setting.
   */
  public static ForecastDto newInstance(Forecast forecast,
      Map<UUID, ForecastRejection> rejectionsByStatusChangeId,
      List<BasicOrderableDto> productsWithoutSetting) {
    ForecastDto dto = newInstance(forecast, rejectionsByStatusChangeId);
    dto.setProductsWithoutSetting(productsWithoutSetting.stream()
        .map(Product::newInstance)
        .collect(Collectors.toList()));
    return dto;
  }

  /**
   * Creates new instance based on domain object, with its line items and its status history in
   * the order it happened. A change to REJECTED carries its rejection from the given map, keyed
   * by status change id.
   */
  public static ForecastDto newInstance(Forecast forecast,
      Map<UUID, ForecastRejection> rejectionsByStatusChangeId) {
    ForecastDto dto = newSummary(forecast);
    dto.setLineItems(forecast.getLineItems().stream()
        .map(ForecastLineItemDto::newInstance)
        .collect(Collectors.toList()));
    dto.setStatusChanges(forecast.getStatusChanges().stream()
        // a submit that also authorizes saves both changes in one flush, often with equal times
        .sorted(Comparator.comparing(ForecastStatusChange::getOccurredDate,
            Comparator.nullsLast(Comparator.<ZonedDateTime>naturalOrder()))
            .thenComparing(ForecastStatusChange::getStatus))
        .map(statusChange -> ForecastStatusChangeDto.newInstance(statusChange,
            rejectionsByStatusChangeId.get(statusChange.getId())))
        .collect(Collectors.toList()));
    return dto;
  }

  /**
   * Creates new instance based on domain object, without line items or status history.
   */
  public static ForecastDto newSummary(Forecast forecast) {
    ForecastDto dto = new ForecastDto();
    dto.setId(forecast.getId());
    dto.setFacilityId(forecast.getFacilityId());
    dto.setProgramId(forecast.getProgramId());
    dto.setTargetYear(forecast.getTargetYear());
    dto.setStatus(forecast.getStatus());
    dto.setCatchmentPopulation(forecast.getCatchmentPopulation());
    dto.setSupervisoryNodeId(forecast.getSupervisoryNodeId());
    dto.setCreatedDate(forecast.getCreatedDate());
    dto.setModifiedDate(forecast.getModifiedDate());
    return dto;
  }

  @Getter
  @Setter
  @NoArgsConstructor
  @EqualsAndHashCode
  @ToString
  public static final class Product {
    private UUID id;
    private String productCode;
    private String fullProductName;

    static Product newInstance(BasicOrderableDto orderable) {
      Product product = new Product();
      product.setId(orderable.getId());
      product.setProductCode(orderable.getProductCode());
      product.setFullProductName(orderable.getFullProductName());
      return product;
    }
  }

}
