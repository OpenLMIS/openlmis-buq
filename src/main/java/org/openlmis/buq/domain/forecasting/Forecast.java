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

package org.openlmis.buq.domain.forecasting;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.persistence.CascadeType;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.OneToMany;
import javax.persistence.Table;
import javax.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.javers.core.metamodel.annotation.TypeName;
import org.openlmis.buq.domain.BaseTimestampedEntity;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.util.Message;

@Entity
@TypeName("Forecast")
@Table(name = "forecasts")
@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class Forecast extends BaseTimestampedEntity {

  @NotNull
  private UUID facilityId;

  @NotNull
  private UUID programId;

  @NotNull
  private Integer targetYear;

  @NotNull
  @Enumerated(EnumType.STRING)
  private ForecastStatus status;

  @NotNull
  private Integer catchmentPopulation;

  private UUID supervisoryNodeId;

  @OneToMany(mappedBy = "forecast", cascade = CascadeType.ALL, orphanRemoval = true)
  @Setter(AccessLevel.NONE)
  @EqualsAndHashCode.Exclude
  @ToString.Exclude
  private List<ForecastLineItem> lineItems = new ArrayList<>();

  @OneToMany(mappedBy = "forecast", cascade = CascadeType.ALL, orphanRemoval = true)
  @Setter(AccessLevel.NONE)
  @EqualsAndHashCode.Exclude
  @ToString.Exclude
  private List<ForecastStatusChange> statusChanges = new ArrayList<>();

  /**
   * Creates a new forecast for the facility, program and year.
   */
  public Forecast(UUID facilityId, UUID programId, Integer targetYear,
      Integer catchmentPopulation) {
    this.facilityId = facilityId;
    this.programId = programId;
    this.targetYear = targetYear;
    this.catchmentPopulation = catchmentPopulation;
    this.status = ForecastStatus.DRAFT;
  }

  public void addLineItem(ForecastLineItem lineItem) {
    lineItem.setForecast(this);
    lineItems.add(lineItem);
  }

  /**
   * Replaces all line items. Re-adding an orderable the forecast already had needs a flush
   * between clearing (an empty list) and adding, because Hibernate flushes the new rows before
   * the orphan deletes and the (forecast, orderable) pair is unique.
   */
  public void replaceLineItems(List<ForecastLineItem> newLineItems) {
    lineItems.clear();
    newLineItems.forEach(this::addLineItem);
  }

  /**
   * Records the current status as a status change made by the given user.
   */
  public ForecastStatusChange addStatusChange(UUID authorId) {
    ForecastStatusChange statusChange = ForecastStatusChange.newInstance(this, authorId, status);
    statusChanges.add(statusChange);
    return statusChange;
  }

  /**
   * Checks that the action may start from the current status.
   *
   * @throws ValidationMessageException naming the action and the current status
   */
  public void checkCan(ForecastAction action) {
    if (!action.isAllowedFrom(status)) {
      throw new ValidationMessageException(new Message(MessageKeys.ERROR_FORECAST_STATUS_INVALID,
          action.name().toLowerCase(Locale.ENGLISH), status));
    }
  }

  /**
   * Moves a DRAFT or REJECTED forecast to SUBMITTED.
   */
  public ForecastStatusChange submit(UUID authorId) {
    return changeStatus(ForecastAction.SUBMIT, ForecastStatus.SUBMITTED, authorId);
  }

  /**
   * Moves a SUBMITTED forecast to AUTHORIZED, at the supervisory node that approves it.
   */
  public ForecastStatusChange authorize(UUID authorId, UUID supervisoryNodeId) {
    checkCan(ForecastAction.AUTHORIZE);
    this.supervisoryNodeId = supervisoryNodeId;
    return changeStatus(ForecastAction.AUTHORIZE, ForecastStatus.AUTHORIZED, authorId);
  }

  /**
   * Approves the forecast at its current supervisory node. Approval ends at a node with a supply
   * line for the program or without a parent; otherwise the forecast moves on to the parent node.
   */
  public ForecastStatusChange approve(UUID authorId, UUID parentNodeId,
      boolean nodeHasSupplyLine) {
    checkCan(ForecastAction.APPROVE);
    if (!nodeHasSupplyLine && parentNodeId != null) {
      this.supervisoryNodeId = parentNodeId;
      return changeStatus(ForecastAction.APPROVE, ForecastStatus.IN_APPROVAL, authorId);
    }
    return changeStatus(ForecastAction.APPROVE, ForecastStatus.APPROVED, authorId);
  }

  /**
   * Moves an AUTHORIZED or IN_APPROVAL forecast to REJECTED and takes it off the approval chain.
   */
  public ForecastStatusChange reject(UUID authorId) {
    checkCan(ForecastAction.REJECT);
    this.supervisoryNodeId = null;
    return changeStatus(ForecastAction.REJECT, ForecastStatus.REJECTED, authorId);
  }

  /**
   * Moves a REJECTED forecast back to DRAFT, so it can be prepared again.
   */
  public ForecastStatusChange reopen(UUID authorId) {
    if (ForecastStatus.REJECTED != status) {
      throw new ValidationMessageException(
          new Message(MessageKeys.ERROR_FORECAST_NOT_DRAFT, status));
    }
    status = ForecastStatus.DRAFT;
    return addStatusChange(authorId);
  }

  private ForecastStatusChange changeStatus(ForecastAction action, ForecastStatus newStatus,
      UUID authorId) {
    checkCan(action);
    status = newStatus;
    return addStatusChange(authorId);
  }

}
