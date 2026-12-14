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

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import nl.jqno.equalsverifier.EqualsVerifier;
import nl.jqno.equalsverifier.Warning;
import org.junit.Test;
import org.openlmis.buq.ToStringTestUtils;
import org.openlmis.buq.builder.ForecastDataBuilder;
import org.openlmis.buq.builder.ForecastLineItemDataBuilder;
import org.openlmis.buq.builder.ForecastRejectionDataBuilder;
import org.openlmis.buq.builder.OrderableDtoDataBuilder;
import org.openlmis.buq.builder.PopulationSegmentDataBuilder;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastLineItem;
import org.openlmis.buq.domain.forecasting.ForecastLineItemType;
import org.openlmis.buq.domain.forecasting.ForecastRejection;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.domain.forecasting.ForecastStatusChange;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;

public class ForecastDtoTest {

  private final ForecastLineItem vaccine = new ForecastLineItemDataBuilder()
      .withPopulationSegment(new PopulationSegmentDataBuilder().build())
      .build();
  private final ForecastLineItem supply = new ForecastLineItemDataBuilder().asSupply().build();
  private final Forecast forecast = new ForecastDataBuilder()
      .withLineItem(vaccine)
      .withLineItem(supply)
      .build();
  private final BasicOrderableDto unconfigured = new OrderableDtoDataBuilder()
      .withProductCode("U-1")
      .withFullProductName("Unconfigured product")
      .buildAsDto();

  @Test
  public void equalsContract() {
    EqualsVerifier
        .forClass(ForecastDto.class)
        .withRedefinedSuperclass()
        .suppress(Warning.NONFINAL_FIELDS)
        .verify();
    EqualsVerifier
        .forClass(ForecastLineItemDto.class)
        .withRedefinedSuperclass()
        .suppress(Warning.NONFINAL_FIELDS)
        .verify();
    EqualsVerifier
        .forClass(ForecastStatusChangeDto.class)
        .withRedefinedSuperclass()
        .suppress(Warning.NONFINAL_FIELDS)
        .verify();
  }

  @Test
  public void shouldImplementToString() {
    ToStringTestUtils.verify(ForecastDto.class, new ForecastDto());
    ToStringTestUtils.verify(ForecastLineItemDto.class, new ForecastLineItemDto());
    ToStringTestUtils.verify(ForecastStatusChangeDto.class, new ForecastStatusChangeDto());
  }

  @Test
  public void shouldExportForecast() {
    ForecastDto dto = ForecastDto.newInstance(forecast, Collections.emptyList());

    assertThat(dto.getId()).isEqualTo(forecast.getId());
    assertThat(dto.getFacilityId()).isEqualTo(forecast.getFacilityId());
    assertThat(dto.getProgramId()).isEqualTo(forecast.getProgramId());
    assertThat(dto.getTargetYear()).isEqualTo(forecast.getTargetYear());
    assertThat(dto.getStatus()).isEqualTo(forecast.getStatus());
    assertThat(dto.getCatchmentPopulation()).isEqualTo(forecast.getCatchmentPopulation());
    assertThat(dto.getLineItems()).hasSize(2);
    assertThat(dto.getProductsWithoutSetting()).isEmpty();
  }

  @Test
  public void shouldExportVaccineLineItemWithItsSettingValues() {
    ForecastLineItemDto dto = ForecastDto.newInstance(forecast, Collections.emptyList())
        .getLineItems().get(0);

    assertThat(dto.getId()).isEqualTo(vaccine.getId());
    assertThat(dto.getOrderableId()).isEqualTo(vaccine.getOrderableId());
    assertThat(dto.getType()).isEqualTo(ForecastLineItemType.VACCINE);
    assertThat(dto.getPopulationSegmentId()).isEqualTo(vaccine.getPopulationSegment().getId());
    assertThat(dto.getDosesPerTarget()).isEqualTo(vaccine.getDosesPerTarget());
    assertThat(dto.getCoveragePercentage()).isEqualTo(vaccine.getCoveragePercentage());
    assertThat(dto.getWastagePercentage()).isEqualTo(vaccine.getWastagePercentage());
    assertThat(dto.getBufferMonths()).isEqualTo(vaccine.getBufferMonths());
    assertThat(dto.getTargetPopulation()).isEqualTo(vaccine.getTargetPopulation());
    assertThat(dto.getAnnualDemand()).isEqualTo(vaccine.getAnnualDemand());
    assertThat(dto.getBufferStock()).isEqualTo(vaccine.getBufferStock());
    assertThat(dto.getForecastedAmount()).isEqualTo(vaccine.getForecastedAmount());
  }

  @Test
  public void shouldExportSupplyLineItemWithoutSettingValues() {
    ForecastLineItemDto dto = ForecastDto.newInstance(forecast, Collections.emptyList())
        .getLineItems().get(1);

    assertThat(dto.getType()).isEqualTo(ForecastLineItemType.SUPPLY);
    assertThat(dto.getOrderableId()).isEqualTo(supply.getOrderableId());
    assertThat(dto.getForecastedAmount()).isEqualTo(supply.getForecastedAmount());
    assertThat(dto.getPopulationSegmentId()).isNull();
    assertThat(dto.getTargetPopulation()).isNull();
  }

  @Test
  public void shouldNameProductsWithoutSetting() {
    ForecastDto dto = ForecastDto.newInstance(forecast,
        Collections.singletonList(unconfigured));

    assertThat(dto.getProductsWithoutSetting()).hasSize(1);
    ForecastDto.Product product = dto.getProductsWithoutSetting().get(0);
    assertThat(product.getId()).isEqualTo(unconfigured.getId());
    assertThat(product.getProductCode()).isEqualTo("U-1");
    assertThat(product.getFullProductName()).isEqualTo("Unconfigured product");
  }

  @Test
  public void shouldExportStatusHistoryWithRejectionsInOccurrenceOrder() {
    Forecast rejected = new ForecastDataBuilder().withStatus(ForecastStatus.REJECTED).build();
    UUID authorId = UUID.randomUUID();
    ForecastStatusChange submitted = statusChange(rejected, ForecastStatus.SUBMITTED, authorId, 1);
    ForecastStatusChange rejection = statusChange(rejected, ForecastStatus.REJECTED, authorId, 2);
    rejected.getStatusChanges().addAll(Arrays.asList(rejection, submitted));
    ForecastRejection rejectionRecord = new ForecastRejectionDataBuilder()
        .withStatusChange(rejection)
        .build();

    ForecastDto dto = ForecastDto.newInstance(rejected,
        Collections.singletonMap(rejection.getId(), rejectionRecord));

    assertThat(dto.getSupervisoryNodeId()).isEqualTo(rejected.getSupervisoryNodeId());
    assertThat(dto.getLineItems()).isEmpty();
    assertThat(dto.getProductsWithoutSetting()).isNull();
    assertThat(dto.getStatusChanges()).extracting(ForecastStatusChangeDto::getStatus)
        .containsExactly(ForecastStatus.SUBMITTED, ForecastStatus.REJECTED);
    ForecastStatusChangeDto first = dto.getStatusChanges().get(0);
    assertThat(first.getId()).isEqualTo(submitted.getId());
    assertThat(first.getAuthorId()).isEqualTo(authorId);
    assertThat(first.getOccurredDate()).isEqualTo(submitted.getOccurredDate());
    assertThat(first.getRejection()).isNull();
    ForecastStatusChangeDto.Rejection exported = dto.getStatusChanges().get(1).getRejection();
    assertThat(exported.getRejectionReasonIds())
        .isEqualTo(rejectionRecord.getRejectionReasonIds());
    assertThat(exported.getGeneralComments()).isEqualTo(rejectionRecord.getGeneralComments());
  }

  @Test
  public void shouldOrderStatusChangesOfOneSaveByLifecycle() {
    Forecast authorized = new ForecastDataBuilder().withStatus(ForecastStatus.AUTHORIZED).build();
    UUID authorId = UUID.randomUUID();
    // a submit that also authorizes saves both changes in one flush, with one timestamp
    authorized.getStatusChanges().addAll(Arrays.asList(
        statusChange(authorized, ForecastStatus.AUTHORIZED, authorId, 1),
        statusChange(authorized, ForecastStatus.SUBMITTED, authorId, 1)));

    ForecastDto dto = ForecastDto.newInstance(authorized, Collections.emptyMap());

    assertThat(dto.getStatusChanges()).extracting(ForecastStatusChangeDto::getStatus)
        .containsExactly(ForecastStatus.SUBMITTED, ForecastStatus.AUTHORIZED);
  }

  @Test
  public void shouldLeaveLineItemsHistoryAndProductsOutOfSummary() {
    forecast.addStatusChange(UUID.randomUUID());

    ForecastDto dto = ForecastDto.newSummary(forecast);

    assertThat(dto.getId()).isEqualTo(forecast.getId());
    assertThat(dto.getStatus()).isEqualTo(forecast.getStatus());
    assertThat(dto.getSupervisoryNodeId()).isEqualTo(forecast.getSupervisoryNodeId());
    assertThat(dto.getLineItems()).isNull();
    assertThat(dto.getStatusChanges()).isNull();
    assertThat(dto.getProductsWithoutSetting()).isNull();
  }

  private ForecastStatusChange statusChange(Forecast owner, ForecastStatus status, UUID authorId,
      int day) {
    ForecastStatusChange statusChange = ForecastStatusChange.newInstance(owner, authorId, status);
    statusChange.setId(UUID.randomUUID());
    statusChange.setOccurredDate(ZonedDateTime.of(2027, 1, day, 0, 0, 0, 0, ZoneOffset.UTC));
    return statusChange;
  }

}
