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

import static org.openlmis.buq.CurrencyConfig.currencyCode;

import java.util.List;
import java.util.UUID;
import javax.persistence.CascadeType;
import javax.persistence.Entity;
import javax.persistence.JoinColumn;
import javax.persistence.OneToMany;
import javax.persistence.OneToOne;
import javax.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Type;
import org.joda.money.CurrencyUnit;
import org.joda.money.Money;
import org.openlmis.buq.domain.BaseEntity;
import org.openlmis.buq.dto.buq.BottomUpQuantificationSourceOfFundDto;

@Getter
@Entity
@Table(name = "bottom_up_quantification_funding_details", schema = "buq")
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class BottomUpQuantificationFundingDetails extends BaseEntity {

  @OneToOne(cascade = {CascadeType.REFRESH})
  @JoinColumn(name = "bottomUpQuantificationId")
  @Setter
  private BottomUpQuantification bottomUpQuantification;

  @Setter
  @Type(type = "org.openlmis.buq.domain.type.CustomSingleColumnMoneyUserType")
  private Money totalProjectedFund;

  @Setter
  @Type(type = "org.openlmis.buq.domain.type.CustomSingleColumnMoneyUserType")
  private Money totalForecastedCost;

  @Setter
  @Type(type = "org.openlmis.buq.domain.type.CustomSingleColumnMoneyUserType")
  private Money gap;

  @OneToMany(
      mappedBy = "fundingDetails",
      cascade = CascadeType.ALL,
      orphanRemoval = true)
  @Getter
  @Setter
  private List<BottomUpQuantificationSourceOfFund> sourcesOfFunds;

  public BottomUpQuantificationFundingDetails(BottomUpQuantification bottomUpQuantification) {
    this.bottomUpQuantification = bottomUpQuantification;
  }

  /**
   * Sets the totals from the sources of funds and the given line items: the total projected fund
   * is the sum of the projected funds, the total forecasted cost the sum of the line items' total
   * costs, and the gap the first minus the second. A missing amount counts as zero.
   *
   * @param lineItems the line items of the bottom-up quantification.
   */
  public void recalculateTotals(List<BottomUpQuantificationLineItem> lineItems) {
    Money projectedFund = Money.zero(CurrencyUnit.of(currencyCode));
    if (sourcesOfFunds != null) {
      for (BottomUpQuantificationSourceOfFund sourceOfFunds : sourcesOfFunds) {
        if (sourceOfFunds.getProjectedFund() != null) {
          projectedFund = projectedFund.plus(sourceOfFunds.getProjectedFund());
        }
      }
    }
    Money forecastedCost = Money.zero(CurrencyUnit.of(currencyCode));
    if (lineItems != null) {
      for (BottomUpQuantificationLineItem lineItem : lineItems) {
        if (lineItem.getTotalCost() != null) {
          forecastedCost = forecastedCost.plus(lineItem.getTotalCost());
        }
      }
    }
    this.totalProjectedFund = projectedFund;
    this.totalForecastedCost = forecastedCost;
    this.gap = projectedFund.minus(forecastedCost);
  }

  /**
   * Export this object to the specified exporter (DTO).
   *
   * @param exporter exporter to export to
   */
  public void export(Exporter exporter) {
    exporter.setId(getId());
    exporter.setBottomUpQuantificationId(bottomUpQuantification.getId());
    exporter.setTotalProjectedFund(totalProjectedFund);
    exporter.setTotalForecastedCost(totalForecastedCost);
    exporter.setGap(gap);
  }

  public interface Exporter extends BaseExporter {

    void setId(UUID id);

    void setBottomUpQuantificationId(UUID bottomUpQuantificationId);

    void setTotalProjectedFund(Money totalProjectedFund);

    void setTotalForecastedCost(Money totalForecastedCost);

    void setGap(Money gap);

  }

  public interface Importer extends BaseImporter {

    UUID getId();

    UUID getBottomUpQuantificationId();

    Money getTotalProjectedFund();

    Money getTotalForecastedCost();

    Money getGap();

    List<BottomUpQuantificationSourceOfFundDto> getSourcesOfFunds();

  }

}

