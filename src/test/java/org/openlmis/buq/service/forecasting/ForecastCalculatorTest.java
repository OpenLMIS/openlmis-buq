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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.Test;
import org.openlmis.buq.builder.ForecastingSettingDataBuilder;
import org.openlmis.buq.builder.OrderableDtoDataBuilder;
import org.openlmis.buq.builder.PopulationSegmentDataBuilder;
import org.openlmis.buq.builder.SupplyRatioDataBuilder;
import org.openlmis.buq.domain.forecasting.ForecastLineItem;
import org.openlmis.buq.domain.forecasting.ForecastLineItemType;
import org.openlmis.buq.domain.forecasting.ForecastingSetting;
import org.openlmis.buq.domain.forecasting.SupplyRatio;
import org.openlmis.buq.domain.forecasting.SupplyRatioType;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;

@SuppressWarnings("PMD.TooManyMethods")
public class ForecastCalculatorTest {

  // A worked example: Central PHO, EPI, target year 2025, catchment population 2,252,483.
  private static final int CATCHMENT = 2252483;
  private static final BigDecimal CHB1 = new BigDecimal("3.50");
  private static final BigDecimal CHB5 = new BigDecimal("3.40");
  private static final BigDecimal ADULT = new BigDecimal("7.00");
  private static final BigDecimal EXAMPLE_BUFFER_MONTHS = new BigDecimal("0.10");

  private static final BigDecimal DOSE_RATIO = new BigDecimal("1.1000");
  private static final BigDecimal VIAL_RATIO = new BigDecimal("1.0000");
  private static final BigDecimal BOX_RATIO = new BigDecimal("0.0010");

  private final ForecastCalculator calculator = new ForecastCalculator();

  private final UUID syringe = UUID.randomUUID();
  private final UUID reconstitutionSyringe = UUID.randomUUID();
  private final UUID safetyBox = UUID.randomUUID();

  @Test
  public void shouldReproduceWorkedExampleTargetPopulation() {
    for (ExampleRow row : workedExample()) {
      assertThat(calculator.targetPopulation(CATCHMENT, row.segmentPercentage))
          .as(row.product)
          .isEqualTo(row.targetPopulation);
    }
  }

  @Test
  public void shouldReproduceWorkedExampleBcgLine() {
    ForecastLineItem bcg = calculator.vaccineLineItem(
        setting(CHB1, "95", "50", 1, EXAMPLE_BUFFER_MONTHS), CATCHMENT);

    assertThat(bcg.getTargetPopulation()).isEqualTo(78837);
    assertThat(bcg.getAnnualDemand()).isEqualTo(149790);
    assertThat(bcg.getBufferStock()).isEqualTo(1248);
    assertThat(bcg.getForecastedAmount()).isEqualTo(151038);
  }

  @Test
  public void shouldComputeWorkedExampleLinesWithoutTruncatingWastageFactor() {
    for (ExampleRow row : workedExample()) {
      ForecastLineItem lineItem = calculator.vaccineLineItem(
          setting(row.segmentPercentage, row.coverage, row.wastage, row.dosesPerTarget,
              EXAMPLE_BUFFER_MONTHS), CATCHMENT);

      assertThat(lineItem.getType()).isEqualTo(ForecastLineItemType.VACCINE);
      assertThat(lineItem.getTargetPopulation()).as(row.product).isEqualTo(row.targetPopulation);
      assertThat(lineItem.getAnnualDemand()).as(row.product).isEqualTo(row.annualDemand);
      assertThat(lineItem.getBufferStock()).as(row.product).isEqualTo(row.bufferStock);
      assertThat(lineItem.getForecastedAmount()).as(row.product).isEqualTo(row.forecastedAmount);
    }
  }

  @Test
  public void shouldUseBufferMonthsFromSetting() {
    ForecastLineItem oneMonth = calculator.vaccineLineItem(
        setting(CHB1, "95", "50", 1, new BigDecimal("1.00")), CATCHMENT);
    ForecastLineItem noBuffer = calculator.vaccineLineItem(
        setting(CHB1, "95", "50", 1, BigDecimal.ZERO), CATCHMENT);

    assertThat(oneMonth.getBufferStock()).isEqualTo(12483);
    assertThat(oneMonth.getForecastedAmount()).isEqualTo(162273);
    assertThat(oneMonth.getBufferMonths()).isEqualByComparingTo("1");
    assertThat(noBuffer.getBufferStock()).isZero();
    assertThat(noBuffer.getForecastedAmount()).isEqualTo(149790);
  }

  @Test
  public void shouldRoundHalfUp() {
    assertThat(calculator.targetPopulation(10, new BigDecimal("25.00"))).isEqualTo(3);
    assertThat(calculator.bufferStock(6, new BigDecimal("1.00"))).isEqualTo(1);
    assertThat(calculator.annualDemand(1, new BigDecimal("50.00"), BigDecimal.ZERO, 1))
        .isEqualTo(1);
  }

  @Test
  public void shouldRoundVialsUpBeforeApplyingRatio() {
    ForecastLineItem bcg = vaccine(151038);
    BasicOrderableDto bcgOrderable = orderable(bcg.getOrderableId(), 20);

    List<ForecastLineItem> supplies = calculator.supplyLineItems(
        Collections.singletonList(bcg),
        ratios(bcg, ratio(bcg, reconstitutionSyringe, SupplyRatioType.VIAL, VIAL_RATIO)),
        orderables(bcgOrderable));

    assertThat(supplies).hasSize(1);
    assertThat(supplies.get(0).getOrderableId()).isEqualTo(reconstitutionSyringe);
    assertThat(supplies.get(0).getForecastedAmount()).isEqualTo(7552);
  }

  @Test
  public void shouldDeriveSuppliesForOneVaccine() {
    ForecastLineItem bcg = vaccine(151038);

    List<ForecastLineItem> supplies = calculator.supplyLineItems(
        Collections.singletonList(bcg), ratios(bcg, workedExampleRatios(bcg)),
        orderables(orderable(bcg.getOrderableId(), 20)));

    assertThat(amountsBySupply(supplies))
        .containsEntry(syringe, 166142)
        .containsEntry(reconstitutionSyringe, 7552)
        .containsEntry(safetyBox, 174)
        .hasSize(3);
    assertThat(supplies).allSatisfy(supply -> {
      assertThat(supply.getType()).isEqualTo(ForecastLineItemType.SUPPLY);
      assertThat(supply.getTargetPopulation()).isNull();
    });
  }

  @Test
  public void shouldSumSuppliesAcrossVaccines() {
    ForecastLineItem bcg = vaccine(151038);
    ForecastLineItem measlesRubella = vaccine(154444);
    Map<UUID, List<SupplyRatio>> ratios = ratios(bcg, workedExampleRatios(bcg));
    ratios.putAll(ratios(measlesRubella, workedExampleRatios(measlesRubella)));

    List<ForecastLineItem> supplies = calculator.supplyLineItems(
        Arrays.asList(bcg, measlesRubella), ratios,
        orderables(orderable(bcg.getOrderableId(), 20),
            orderable(measlesRubella.getOrderableId(), 10)));

    assertThat(amountsBySupply(supplies))
        .containsEntry(syringe, 336031)
        .containsEntry(reconstitutionSyringe, 22997)
        .containsEntry(safetyBox, 360)
        .hasSize(3);
    List<UUID> supplyIds = new ArrayList<>();
    supplies.forEach(supply -> supplyIds.add(supply.getOrderableId()));
    assertThat(supplyIds).isSorted();
  }

  @Test
  public void shouldComputeBoxFromThatVaccinesDoseAndVialQuantities() {
    ForecastLineItem first = vaccine(1000);
    ForecastLineItem second = vaccine(500);
    Map<UUID, List<SupplyRatio>> ratios = ratios(first,
        ratio(first, syringe, SupplyRatioType.DOSE, BigDecimal.ONE),
        ratio(first, safetyBox, SupplyRatioType.BOX, new BigDecimal("0.0100")));
    ratios.putAll(ratios(second,
        ratio(second, syringe, SupplyRatioType.DOSE, BigDecimal.ONE),
        ratio(second, safetyBox, SupplyRatioType.BOX, new BigDecimal("0.1000"))));

    List<ForecastLineItem> supplies = calculator.supplyLineItems(
        Arrays.asList(first, second), ratios,
        orderables(orderable(first.getOrderableId(), 10),
            orderable(second.getOrderableId(), 10)));

    // first: ceil(1000 × 0.01) = 10; second: ceil(500 × 0.1) = 50
    assertThat(amountsBySupply(supplies))
        .containsEntry(syringe, 1500)
        .containsEntry(safetyBox, 60);
  }

  @Test
  public void shouldReturnNoSupplyLineItemsWhenNoRatios() {
    ForecastLineItem bcg = vaccine(151038);

    List<ForecastLineItem> supplies = calculator.supplyLineItems(
        Collections.singletonList(bcg), new HashMap<>(),
        orderables(orderable(bcg.getOrderableId(), 20)));

    assertThat(supplies).isEmpty();
  }

  @Test
  public void shouldThrowWhenNetContentIsZeroForVialRatio() {
    ForecastLineItem bcg = vaccine(151038);

    assertThatThrownBy(() -> calculator.supplyLineItems(
        Collections.singletonList(bcg),
        ratios(bcg, ratio(bcg, reconstitutionSyringe, SupplyRatioType.VIAL, VIAL_RATIO)),
        orderables(orderable(bcg.getOrderableId(), 0))))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_FORECAST_NET_CONTENT_INVALID);
  }

  @Test
  public void shouldIgnoreNetContentWhenVaccineHasNoVialRatio() {
    ForecastLineItem bcg = vaccine(151038);

    List<ForecastLineItem> supplies = calculator.supplyLineItems(
        Collections.singletonList(bcg),
        ratios(bcg, ratio(bcg, syringe, SupplyRatioType.DOSE, DOSE_RATIO)),
        orderables(orderable(bcg.getOrderableId(), 0)));

    assertThat(amountsBySupply(supplies)).containsEntry(syringe, 166142);
  }

  @Test
  public void shouldRefuseSupplyThatIsAlsoAForecastVaccine() {
    ForecastLineItem bcg = vaccine(151038);
    ForecastLineItem diluent = vaccine(1000);

    assertThatThrownBy(() -> calculator.supplyLineItems(
        Arrays.asList(bcg, diluent),
        ratios(bcg, ratio(bcg, diluent.getOrderableId(), SupplyRatioType.VIAL, VIAL_RATIO)),
        orderables(orderable(bcg.getOrderableId(), 20),
            new OrderableDtoDataBuilder().withId(diluent.getOrderableId())
                .withProductCode("DIL-20").withNetContent(20).buildAsDto())))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_FORECAST_SUPPLY_HAS_SETTING);
  }

  @Test
  public void shouldThrowWhenAmountExceedsInteger() {
    ForecastingSetting setting = setting(new BigDecimal("100.00"), "100", "99.99", 1,
        BigDecimal.ONE);

    assertThatThrownBy(() -> calculator.vaccineLineItem(setting, Integer.MAX_VALUE))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_FORECAST_AMOUNT_TOO_LARGE);
  }

  private List<ExampleRow> workedExample() {
    // Expected amounts use the exact wastage factor 100 / (100 - wastage %). A factor truncated to
    // two decimals would give different amounts for every row except BCG (wastage 50 %, factor 2).
    return Arrays.asList(
        new ExampleRow("MR-5", CHB5, "95", "5", 2, 76584, 153168, 1276, 154444),
        new ExampleRow("BCG", CHB1, "95", "50", 1, 78837, 149790, 1248, 151038),
        new ExampleRow("Covid-19 Adults", ADULT, "90", "25", 3, 157674, 567626, 4730, 572356),
        new ExampleRow("bOPV", CHB5, "100", "25", 2, 76584, 204224, 1702, 205926),
        new ExampleRow("DTP-HepB-Hib-1", CHB1, "20", "25", 1, 78837, 21023, 175, 21198),
        new ExampleRow("HPV4-1", CHB1, "80", "5", 1, 78837, 66389, 553, 66942),
        new ExampleRow("IPV-5", CHB1, "85", "5", 2, 78837, 141077, 1176, 142253),
        new ExampleRow("Malaria-2", CHB5, "85", "5", 4, 76584, 274090, 2284, 276374),
        new ExampleRow("PCV10-4", CHB1, "90", "10", 3, 78837, 236511, 1971, 238482),
        new ExampleRow("RV1-5D", CHB1, "90", "5", 3, 78837, 224063, 1867, 225930));
  }

  private ForecastingSetting setting(BigDecimal segmentPercentage, String coverage,
      String wastage, int dosesPerTarget, BigDecimal bufferMonths) {
    return new ForecastingSettingDataBuilder()
        .withPopulationSegment(new PopulationSegmentDataBuilder()
            .withPopulationPercentage(segmentPercentage)
            .build())
        .withCoveragePercentage(new BigDecimal(coverage))
        .withWastagePercentage(new BigDecimal(wastage))
        .withDosesPerTarget(dosesPerTarget)
        .withBufferMonths(bufferMonths)
        .build();
  }

  private ForecastLineItem vaccine(int forecastedAmount) {
    ForecastLineItem lineItem = new ForecastLineItem();
    lineItem.setType(ForecastLineItemType.VACCINE);
    lineItem.setOrderableId(UUID.randomUUID());
    lineItem.setForecastedAmount(forecastedAmount);
    return lineItem;
  }

  private SupplyRatio[] workedExampleRatios(ForecastLineItem vaccine) {
    return new SupplyRatio[] {
        ratio(vaccine, syringe, SupplyRatioType.DOSE, DOSE_RATIO),
        ratio(vaccine, reconstitutionSyringe, SupplyRatioType.VIAL, VIAL_RATIO),
        ratio(vaccine, safetyBox, SupplyRatioType.BOX, BOX_RATIO)};
  }

  private SupplyRatio ratio(ForecastLineItem vaccine, UUID supply, SupplyRatioType type,
      BigDecimal value) {
    return new SupplyRatioDataBuilder()
        .withVaccineOrderableId(vaccine.getOrderableId())
        .withSupplyOrderableId(supply)
        .withType(type)
        .withRatio(value)
        .build();
  }

  private Map<UUID, List<SupplyRatio>> ratios(ForecastLineItem vaccine, SupplyRatio... ratios) {
    Map<UUID, List<SupplyRatio>> map = new HashMap<>();
    map.put(vaccine.getOrderableId(), Arrays.asList(ratios));
    return map;
  }

  private BasicOrderableDto orderable(UUID id, long netContent) {
    return new OrderableDtoDataBuilder().withId(id).withNetContent(netContent).buildAsDto();
  }

  private Map<UUID, BasicOrderableDto> orderables(BasicOrderableDto... orderables) {
    Map<UUID, BasicOrderableDto> map = new HashMap<>();
    for (BasicOrderableDto orderable : orderables) {
      map.put(orderable.getId(), orderable);
    }
    return map;
  }

  private Map<UUID, Integer> amountsBySupply(List<ForecastLineItem> supplies) {
    Map<UUID, Integer> amounts = new HashMap<>();
    supplies.forEach(supply -> amounts.put(supply.getOrderableId(),
        supply.getForecastedAmount()));
    return amounts;
  }

  private static final class ExampleRow {
    private final String product;
    private final BigDecimal segmentPercentage;
    private final String coverage;
    private final String wastage;
    private final int dosesPerTarget;
    private final int targetPopulation;
    private final int annualDemand;
    private final int bufferStock;
    private final int forecastedAmount;

    ExampleRow(String product, BigDecimal segmentPercentage, String coverage, String wastage,
        int dosesPerTarget, int targetPopulation, int annualDemand, int bufferStock,
        int forecastedAmount) {
      this.product = product;
      this.segmentPercentage = segmentPercentage;
      this.coverage = coverage;
      this.wastage = wastage;
      this.dosesPerTarget = dosesPerTarget;
      this.targetPopulation = targetPopulation;
      this.annualDemand = annualDemand;
      this.bufferStock = bufferStock;
      this.forecastedAmount = forecastedAmount;
    }
  }

}
