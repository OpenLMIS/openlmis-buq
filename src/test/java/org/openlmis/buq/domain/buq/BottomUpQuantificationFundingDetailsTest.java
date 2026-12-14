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

package org.openlmis.buq.domain.buq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openlmis.buq.CurrencyConfig.currencyCode;

import java.util.ArrayList;
import java.util.List;
import nl.jqno.equalsverifier.EqualsVerifier;
import nl.jqno.equalsverifier.Warning;
import org.joda.money.CurrencyUnit;
import org.joda.money.Money;
import org.junit.Test;
import org.openlmis.buq.ToStringTestUtils;
import org.openlmis.buq.builder.BottomUpQuantificationDataBuilder;
import org.openlmis.buq.builder.BottomUpQuantificationFundingDetailsDataBuilder;
import org.openlmis.buq.builder.BottomUpQuantificationLineItemDataBuilder;
import org.openlmis.buq.builder.BottomUpQuantificationSourceOfFundDataBuilder;
import org.openlmis.buq.dto.buq.BottomUpQuantificationFundingDetailsDto;

@SuppressWarnings("PMD.TooManyMethods")
public class BottomUpQuantificationFundingDetailsTest {

  @Test
  public void equalsContract() {
    BottomUpQuantification buq1 = new BottomUpQuantificationDataBuilder().build();
    BottomUpQuantification buq2 = new BottomUpQuantification();

    BottomUpQuantificationSourceOfFund bs1 =
        new BottomUpQuantificationSourceOfFundDataBuilder().build();
    BottomUpQuantificationSourceOfFund bs2 = new BottomUpQuantificationSourceOfFund();

    EqualsVerifier
        .forClass(BottomUpQuantificationFundingDetails.class)
        .withRedefinedSuperclass()
        .withPrefabValues(BottomUpQuantification.class, buq1, buq2)
        .withPrefabValues(BottomUpQuantificationSourceOfFund.class, bs1, bs2)
        .suppress(Warning.NONFINAL_FIELDS)
        .verify();
  }

  @Test
  public void shouldImplementToString() {
    BottomUpQuantificationFundingDetails fundingDetails =
        new BottomUpQuantificationFundingDetailsDataBuilder().build();
    ToStringTestUtils.verify(BottomUpQuantificationFundingDetails.class, fundingDetails, "TEXT");
  }

  @Test
  public void shouldRecalculateTotalsFromSourcesOfFundsAndLineItems() {
    BottomUpQuantificationFundingDetails fundingDetails = fundingDetailsWith(money(30), money(20));

    fundingDetails.recalculateTotals(lineItemsWith(money(15), money(25)));

    assertThat(fundingDetails.getTotalProjectedFund()).isEqualTo(money(50));
    assertThat(fundingDetails.getTotalForecastedCost()).isEqualTo(money(40));
    assertThat(fundingDetails.getGap()).isEqualTo(money(10));
  }

  @Test
  public void shouldGiveNegativeGapOnShortfall() {
    BottomUpQuantificationFundingDetails fundingDetails = fundingDetailsWith(money(10));

    fundingDetails.recalculateTotals(lineItemsWith(money(25)));

    assertThat(fundingDetails.getTotalProjectedFund()).isEqualTo(money(10));
    assertThat(fundingDetails.getTotalForecastedCost()).isEqualTo(money(25));
    assertThat(fundingDetails.getGap()).isEqualTo(money(-15));
  }

  @Test
  public void shouldTreatMissingAmountsAsZero() {
    BottomUpQuantificationFundingDetails fundingDetails = fundingDetailsWith((Money) null);

    fundingDetails.recalculateTotals(lineItemsWith((Money) null));

    assertThat(fundingDetails.getTotalProjectedFund()).isEqualTo(money(0));
    assertThat(fundingDetails.getTotalForecastedCost()).isEqualTo(money(0));
    assertThat(fundingDetails.getGap()).isEqualTo(money(0));
  }

  @Test
  public void shouldOverwriteExistingTotals() {
    BottomUpQuantificationFundingDetails fundingDetails =
        new BottomUpQuantificationFundingDetailsDataBuilder()
            .withSourcesOfFunds(sourcesOfFundsWith(money(50)))
            .build();

    fundingDetails.recalculateTotals(lineItemsWith(money(40)));

    assertThat(fundingDetails.getTotalProjectedFund()).isEqualTo(money(50));
    assertThat(fundingDetails.getTotalForecastedCost()).isEqualTo(money(40));
    assertThat(fundingDetails.getGap()).isEqualTo(money(10));
  }

  @Test
  public void shouldExportData() {
    BottomUpQuantificationFundingDetails fundingDetails =
        new BottomUpQuantificationFundingDetailsDataBuilder().build();
    BottomUpQuantificationFundingDetailsDto dto = new BottomUpQuantificationFundingDetailsDto();

    fundingDetails.export(dto);

    assertThat(dto.getBottomUpQuantificationId())
        .isEqualTo(fundingDetails.getBottomUpQuantification().getId());
    assertThat(dto.getTotalProjectedFund()).isEqualTo(fundingDetails.getTotalProjectedFund());
    assertThat(dto.getTotalForecastedCost()).isEqualTo(fundingDetails.getTotalForecastedCost());
    assertThat(dto.getGap()).isEqualTo(fundingDetails.getGap());
  }

  private BottomUpQuantificationFundingDetails fundingDetailsWith(Money... projectedFunds) {
    return new BottomUpQuantificationFundingDetailsDataBuilder()
        .withTotalProjectedFund(null)
        .withTotalForecastedCost(null)
        .withGap(null)
        .withSourcesOfFunds(sourcesOfFundsWith(projectedFunds))
        .build();
  }

  private List<BottomUpQuantificationSourceOfFund> sourcesOfFundsWith(Money... projectedFunds) {
    List<BottomUpQuantificationSourceOfFund> sourcesOfFunds = new ArrayList<>();
    for (Money projectedFund : projectedFunds) {
      sourcesOfFunds.add(new BottomUpQuantificationSourceOfFundDataBuilder()
          .withProjectedFund(projectedFund)
          .build());
    }
    return sourcesOfFunds;
  }

  private List<BottomUpQuantificationLineItem> lineItemsWith(Money... totalCosts) {
    List<BottomUpQuantificationLineItem> lineItems = new ArrayList<>();
    for (Money totalCost : totalCosts) {
      lineItems.add(new BottomUpQuantificationLineItemDataBuilder()
          .withTotalCost(totalCost)
          .build());
    }
    return lineItems;
  }

  private Money money(Number value) {
    return Money.of(CurrencyUnit.of(currencyCode), value.doubleValue());
  }

}
