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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.APPROVED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.AUTHORIZED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.DRAFT;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.IN_APPROVAL;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.REJECTED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.SUBMITTED;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.Test;
import org.openlmis.buq.builder.ForecastDataBuilder;
import org.openlmis.buq.builder.ForecastLineItemDataBuilder;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;

@SuppressWarnings("PMD.TooManyMethods")
public class ForecastTest {

  @Test
  public void shouldStartInDraft() {
    Forecast forecast = new Forecast(UUID.randomUUID(), UUID.randomUUID(), 2027, 1000);

    assertThat(forecast.getStatus()).isEqualTo(ForecastStatus.DRAFT);
    assertThat(forecast.getLineItems()).isEmpty();
    assertThat(forecast.getStatusChanges()).isEmpty();
  }

  @Test
  public void shouldSetBackReferenceWhenAddingLineItem() {
    Forecast forecast = new ForecastDataBuilder().buildAsNew();
    ForecastLineItem lineItem = new ForecastLineItemDataBuilder().buildAsNew();

    forecast.addLineItem(lineItem);

    assertThat(forecast.getLineItems()).containsExactly(lineItem);
    assertThat(lineItem.getForecast()).isSameAs(forecast);
  }

  @Test
  public void shouldReplaceLineItems() {
    Forecast forecast = new ForecastDataBuilder()
        .withLineItem(new ForecastLineItemDataBuilder().asSupply().buildAsNew())
        .withLineItem(new ForecastLineItemDataBuilder().asSupply().buildAsNew())
        .buildAsNew();
    ForecastLineItem replacement = new ForecastLineItemDataBuilder().asSupply().buildAsNew();

    forecast.replaceLineItems(Collections.singletonList(replacement));

    assertThat(forecast.getLineItems()).containsExactly(replacement);
    assertThat(replacement.getForecast()).isSameAs(forecast);
  }

  @Test
  public void shouldRecordCurrentStatusInStatusChange() {
    Forecast forecast = new ForecastDataBuilder()
        .withStatus(ForecastStatus.SUBMITTED)
        .buildAsNew();
    UUID authorId = UUID.randomUUID();

    ForecastStatusChange statusChange = forecast.addStatusChange(authorId);

    assertThat(statusChange.getStatus()).isEqualTo(ForecastStatus.SUBMITTED);
    assertThat(statusChange.getAuthorId()).isEqualTo(authorId);
    assertThat(statusChange.getForecast()).isSameAs(forecast);
    assertThat(forecast.getStatusChanges()).containsExactly(statusChange);
  }

  @Test
  public void shouldNotExposeCollectionSetters() {
    List<String> methodNames = Arrays.stream(Forecast.class.getMethods())
        .map(Method::getName)
        .collect(Collectors.toList());

    assertThat(methodNames).doesNotContain("setLineItems", "setStatusChanges");
  }

  @Test
  public void shouldNotRecurseInHashCodeAndToString() {
    Forecast forecast = new ForecastDataBuilder()
        .withLineItem(new ForecastLineItemDataBuilder().build())
        .build();
    forecast.addStatusChange(UUID.randomUUID());

    assertThat(forecast.hashCode()).isEqualTo(forecast.hashCode());
    assertThat(forecast.toString()).contains(forecast.getId().toString());
  }

  private static final UUID AUTHOR_ID = UUID.randomUUID();
  private static final UUID NODE_ID = UUID.randomUUID();
  private static final UUID PARENT_NODE_ID = UUID.randomUUID();

  @Test
  public void shouldSubmitDraft() {
    Forecast forecast = forecastIn(DRAFT);

    ForecastStatusChange statusChange = forecast.submit(AUTHOR_ID);

    assertTransition(forecast, statusChange, SUBMITTED);
  }

  @Test
  public void shouldSubmitRejected() {
    Forecast forecast = forecastIn(REJECTED);

    ForecastStatusChange statusChange = forecast.submit(AUTHOR_ID);

    assertTransition(forecast, statusChange, SUBMITTED);
  }

  @Test
  public void shouldAuthorizeSubmittedAndSetNode() {
    Forecast forecast = new ForecastDataBuilder()
        .withStatus(SUBMITTED)
        .withSupervisoryNodeId(null)
        .build();

    ForecastStatusChange statusChange = forecast.authorize(AUTHOR_ID, NODE_ID);

    assertTransition(forecast, statusChange, AUTHORIZED);
    assertThat(forecast.getSupervisoryNodeId()).isEqualTo(NODE_ID);
  }

  @Test
  public void shouldApproveToApprovedWhenNodeHasSupplyLine() {
    Forecast forecast = forecastAtNode(AUTHORIZED);

    ForecastStatusChange statusChange = forecast.approve(AUTHOR_ID, PARENT_NODE_ID, true);

    assertTransition(forecast, statusChange, APPROVED);
    assertThat(forecast.getSupervisoryNodeId()).isEqualTo(NODE_ID);
  }

  @Test
  public void shouldApproveToApprovedWhenNodeHasNoParent() {
    Forecast forecast = forecastAtNode(AUTHORIZED);

    ForecastStatusChange statusChange = forecast.approve(AUTHOR_ID, null, false);

    assertTransition(forecast, statusChange, APPROVED);
    assertThat(forecast.getSupervisoryNodeId()).isEqualTo(NODE_ID);
  }

  @Test
  public void shouldMoveToParentNodeWhenNoSupplyLine() {
    Forecast forecast = forecastAtNode(AUTHORIZED);

    ForecastStatusChange statusChange = forecast.approve(AUTHOR_ID, PARENT_NODE_ID, false);

    assertTransition(forecast, statusChange, IN_APPROVAL);
    assertThat(forecast.getSupervisoryNodeId()).isEqualTo(PARENT_NODE_ID);
  }

  @Test
  public void shouldApproveInApproval() {
    Forecast forecast = forecastAtNode(IN_APPROVAL);

    ForecastStatusChange statusChange = forecast.approve(AUTHOR_ID, null, false);

    assertTransition(forecast, statusChange, APPROVED);
  }

  @Test
  public void shouldRejectAndClearNode() {
    for (ForecastStatus status : EnumSet.of(AUTHORIZED, IN_APPROVAL)) {
      Forecast forecast = forecastAtNode(status);

      ForecastStatusChange statusChange = forecast.reject(AUTHOR_ID);

      assertTransition(forecast, statusChange, REJECTED);
      assertThat(forecast.getSupervisoryNodeId()).as(status.name()).isNull();
    }
  }

  @Test
  public void shouldReopenRejected() {
    Forecast forecast = forecastIn(REJECTED);

    ForecastStatusChange statusChange = forecast.reopen(AUTHOR_ID);

    assertTransition(forecast, statusChange, DRAFT);
  }

  @Test
  public void shouldRefuseReopenUnlessRejected() {
    for (ForecastStatus status : EnumSet.complementOf(EnumSet.of(REJECTED))) {
      Forecast forecast = forecastIn(status);

      assertThatThrownBy(() -> forecast.reopen(AUTHOR_ID))
          .as(status.name())
          .isInstanceOf(ValidationMessageException.class)
          .hasMessage(MessageKeys.ERROR_FORECAST_NOT_DRAFT + ": " + status);
      assertThat(forecast.getStatus()).isEqualTo(status);
      assertThat(forecast.getStatusChanges()).isEmpty();
    }
  }

  @Test
  public void shouldAllowDeletingDraftOnly() {
    forecastIn(DRAFT).checkCan(ForecastAction.DELETE);

    for (ForecastStatus status : EnumSet.complementOf(EnumSet.of(DRAFT))) {
      assertThatThrownBy(() -> forecastIn(status).checkCan(ForecastAction.DELETE))
          .as(status.name())
          .hasMessage(statusInvalid("delete", status));
    }
  }

  @Test
  public void shouldRefuseTransitionsFromOtherStatuses() {
    Map<ForecastAction, Set<ForecastStatus>> allowed = new EnumMap<>(ForecastAction.class);
    allowed.put(ForecastAction.SUBMIT, EnumSet.of(DRAFT, REJECTED));
    allowed.put(ForecastAction.AUTHORIZE, EnumSet.of(SUBMITTED));
    allowed.put(ForecastAction.APPROVE, EnumSet.of(AUTHORIZED, IN_APPROVAL));
    allowed.put(ForecastAction.REJECT, EnumSet.of(AUTHORIZED, IN_APPROVAL));

    Map<ForecastAction, Consumer<Forecast>> transitions = new EnumMap<>(ForecastAction.class);
    transitions.put(ForecastAction.SUBMIT, forecast -> forecast.submit(AUTHOR_ID));
    transitions.put(ForecastAction.AUTHORIZE, forecast -> forecast.authorize(AUTHOR_ID, NODE_ID));
    transitions.put(ForecastAction.APPROVE, forecast -> forecast.approve(AUTHOR_ID, null, true));
    transitions.put(ForecastAction.REJECT, forecast -> forecast.reject(AUTHOR_ID));

    for (Map.Entry<ForecastAction, Consumer<Forecast>> transition : transitions.entrySet()) {
      ForecastAction action = transition.getKey();
      for (ForecastStatus status : EnumSet.complementOf(EnumSet.copyOf(allowed.get(action)))) {
        Forecast forecast = forecastAtNode(status);

        assertThatThrownBy(() -> transition.getValue().accept(forecast))
            .as(action + " from " + status)
            .isInstanceOf(ValidationMessageException.class)
            .hasMessage(statusInvalid(action.name().toLowerCase(Locale.ENGLISH), status));
        assertThat(forecast.getStatus()).isEqualTo(status);
        assertThat(forecast.getSupervisoryNodeId()).isEqualTo(NODE_ID);
        assertThat(forecast.getStatusChanges()).isEmpty();
      }
    }
  }

  private Forecast forecastIn(ForecastStatus status) {
    return new ForecastDataBuilder().withStatus(status).build();
  }

  private Forecast forecastAtNode(ForecastStatus status) {
    return new ForecastDataBuilder()
        .withStatus(status)
        .withSupervisoryNodeId(NODE_ID)
        .build();
  }

  private void assertTransition(Forecast forecast, ForecastStatusChange statusChange,
      ForecastStatus expected) {
    assertThat(forecast.getStatus()).isEqualTo(expected);
    assertThat(statusChange.getStatus()).isEqualTo(expected);
    assertThat(statusChange.getAuthorId()).isEqualTo(AUTHOR_ID);
    assertThat(forecast.getStatusChanges()).containsExactly(statusChange);
  }

  private String statusInvalid(String action, ForecastStatus status) {
    return MessageKeys.ERROR_FORECAST_STATUS_INVALID + ": " + action + ", " + status;
  }

}
