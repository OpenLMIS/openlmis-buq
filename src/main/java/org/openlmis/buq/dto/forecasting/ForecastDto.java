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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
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
  private List<ForecastLineItemDto> lineItems = new ArrayList<>();
  private List<Product> productsWithoutSetting = new ArrayList<>();

  /**
   * Creates new instance based on domain object, with the program's products that have no
   * forecasting setting.
   */
  public static ForecastDto newInstance(Forecast forecast,
      List<BasicOrderableDto> productsWithoutSetting) {
    ForecastDto dto = new ForecastDto();
    dto.setId(forecast.getId());
    dto.setFacilityId(forecast.getFacilityId());
    dto.setProgramId(forecast.getProgramId());
    dto.setTargetYear(forecast.getTargetYear());
    dto.setStatus(forecast.getStatus());
    dto.setCatchmentPopulation(forecast.getCatchmentPopulation());
    dto.setLineItems(forecast.getLineItems().stream()
        .map(ForecastLineItemDto::newInstance)
        .collect(Collectors.toList()));
    dto.setProductsWithoutSetting(productsWithoutSetting.stream()
        .map(Product::newInstance)
        .collect(Collectors.toList()));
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
