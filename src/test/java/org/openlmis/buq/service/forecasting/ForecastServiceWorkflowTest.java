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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.APPROVED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.AUTHORIZED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.DRAFT;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.IN_APPROVAL;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.REJECTED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.SUBMITTED;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.openlmis.buq.builder.ForecastDataBuilder;
import org.openlmis.buq.builder.ForecastRejectionDataBuilder;
import org.openlmis.buq.builder.ProgramDtoDataBuilder;
import org.openlmis.buq.builder.UserDtoDataBuilder;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastRejection;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.domain.forecasting.ForecastStatusChange;
import org.openlmis.buq.dto.forecasting.ForecastRejectionRequest;
import org.openlmis.buq.dto.referencedata.ObjectReferenceDto;
import org.openlmis.buq.dto.referencedata.ProgramDto;
import org.openlmis.buq.dto.referencedata.SupervisoryNodeDto;
import org.openlmis.buq.dto.referencedata.SupplyLineDto;
import org.openlmis.buq.dto.referencedata.UserDto;
import org.openlmis.buq.exception.ContentNotFoundMessageException;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.repository.forecasting.ForecastRejectionRepository;
import org.openlmis.buq.repository.forecasting.ForecastRepository;
import org.openlmis.buq.repository.forecasting.ForecastStatusChangeRepository;
import org.openlmis.buq.service.referencedata.ProgramReferenceDataService;
import org.openlmis.buq.service.referencedata.SupervisoryNodeReferenceDataService;
import org.openlmis.buq.service.referencedata.SupplyLineReferenceDataService;
import org.openlmis.buq.util.AuthenticationHelper;

@SuppressWarnings({"PMD.TooManyMethods", "PMD.ExcessiveImports"})
@RunWith(MockitoJUnitRunner.class)
public class ForecastServiceWorkflowTest {

  @Mock
  private ForecastRepository forecastRepository;

  @Mock
  private ForecastStatusChangeRepository forecastStatusChangeRepository;

  @Mock
  private ForecastRejectionRepository forecastRejectionRepository;

  @Mock
  private ProgramReferenceDataService programReferenceDataService;

  @Mock
  private SupervisoryNodeReferenceDataService supervisoryNodeReferenceDataService;

  @Mock
  private SupplyLineReferenceDataService supplyLineReferenceDataService;

  @Mock
  private AuthenticationHelper authenticationHelper;

  @InjectMocks
  private ForecastService forecastService;

  private final UserDto user = new UserDtoDataBuilder().buildAsDto();
  private final UUID nodeId = UUID.randomUUID();
  private final UUID parentNodeId = UUID.randomUUID();

  @Before
  public void setUp() {
    // the author is read only by the transitions that get far enough to record a change
    lenient().when(authenticationHelper.getCurrentUser()).thenReturn(user);
  }

  @Test
  public void shouldFindForecast() {
    Forecast forecast = new ForecastDataBuilder().build();
    when(forecastRepository.findById(forecast.getId())).thenReturn(Optional.of(forecast));

    assertThat(forecastService.findForecast(forecast.getId())).isSameAs(forecast);
    verify(forecastRepository, never()).findLockedById(any());
  }

  @Test
  public void shouldFindForecastForUpdateThroughLockingFinder() {
    Forecast forecast = new ForecastDataBuilder().build();
    when(forecastRepository.findLockedById(forecast.getId())).thenReturn(Optional.of(forecast));

    assertThat(forecastService.findForecastForUpdate(forecast.getId())).isSameAs(forecast);
    verify(forecastRepository, never()).findById(any());
  }

  @Test
  public void shouldThrowNotFoundForUnknownForecast() {
    UUID id = UUID.randomUUID();
    when(forecastRepository.findById(id)).thenReturn(Optional.empty());
    when(forecastRepository.findLockedById(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> forecastService.findForecast(id))
        .isInstanceOf(ContentNotFoundMessageException.class)
        .hasMessage(MessageKeys.ERROR_FORECAST_NOT_FOUND + ": " + id);
    assertThatThrownBy(() -> forecastService.findForecastForUpdate(id))
        .isInstanceOf(ContentNotFoundMessageException.class)
        .hasMessage(MessageKeys.ERROR_FORECAST_NOT_FOUND + ": " + id);
  }

  @Test
  public void shouldOnlySubmitWhenProgramDoesNotSkipAuthorization() {
    Forecast forecast = forecastIn(DRAFT);
    givenProgram(forecast, false);
    givenSaveReturnsArgument();

    Forecast submitted = forecastService.submit(forecast);

    assertThat(submitted.getStatus()).isEqualTo(SUBMITTED);
    assertThat(statuses(submitted)).containsExactly(SUBMITTED);
    assertThat(submitted.getStatusChanges().get(0).getAuthorId()).isEqualTo(user.getId());
    verify(forecastRepository).save(forecast);
    verify(forecastRepository, never()).saveAndFlush(any());
    verifyNoInteractions(supervisoryNodeReferenceDataService);
  }

  @Test
  public void shouldSubmitAndAuthorizeWhenProgramSkipsAuthorization() {
    Forecast forecast = forecastIn(REJECTED);
    givenProgram(forecast, true);
    givenFacilityNode(forecast, nodeId);
    givenSaveReturnsArgument();

    Forecast submitted = forecastService.submit(forecast);

    assertThat(submitted.getStatus()).isEqualTo(AUTHORIZED);
    assertThat(submitted.getSupervisoryNodeId()).isEqualTo(nodeId);
    assertThat(statuses(submitted)).containsExactly(SUBMITTED, AUTHORIZED);
    verify(forecastRepository).save(forecast);
  }

  @Test
  public void shouldRefuseSubmitSkippingAuthorizationWithoutSupervisoryNode() {
    Forecast forecast = forecastIn(DRAFT);
    givenProgram(forecast, true);
    givenFacilityNode(forecast, null);

    assertThatThrownBy(() -> forecastService.submit(forecast))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessage(MessageKeys.ERROR_FORECAST_SUPERVISORY_NODE_NOT_FOUND + ": "
            + forecast.getProgramId() + ", " + forecast.getFacilityId());
    verify(forecastRepository, never()).save(any());
  }

  @Test
  public void shouldNotLookUpProgramWhenSubmittingFromWrongStatus() {
    Forecast forecast = forecastIn(SUBMITTED);

    assertThatThrownBy(() -> forecastService.submit(forecast))
        .hasMessage(MessageKeys.ERROR_FORECAST_STATUS_INVALID + ": submit, SUBMITTED");
    verifyNoInteractions(programReferenceDataService);
    verify(forecastRepository, never()).save(any());
  }

  @Test
  public void shouldAuthorizeAtFacilityNode() {
    Forecast forecast = new ForecastDataBuilder()
        .withStatus(SUBMITTED)
        .withSupervisoryNodeId(null)
        .build();
    givenFacilityNode(forecast, nodeId);
    givenSaveReturnsArgument();

    Forecast authorized = forecastService.authorize(forecast);

    assertThat(authorized.getStatus()).isEqualTo(AUTHORIZED);
    assertThat(authorized.getSupervisoryNodeId()).isEqualTo(nodeId);
    assertThat(statuses(authorized)).containsExactly(AUTHORIZED);
    verify(forecastRepository).save(forecast);
  }

  @Test
  public void shouldRefuseAuthorizeWithoutSupervisoryNode() {
    Forecast forecast = forecastIn(SUBMITTED);
    givenFacilityNode(forecast, null);

    assertThatThrownBy(() -> forecastService.authorize(forecast))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessage(MessageKeys.ERROR_FORECAST_SUPERVISORY_NODE_NOT_FOUND + ": "
            + forecast.getProgramId() + ", " + forecast.getFacilityId());
    assertThat(forecast.getStatus()).isEqualTo(SUBMITTED);
    assertThat(forecast.getStatusChanges()).isEmpty();
    verify(forecastRepository, never()).save(any());
  }

  @Test
  public void shouldNotLookUpNodeWhenAuthorizingFromWrongStatus() {
    Forecast forecast = forecastIn(DRAFT);

    assertThatThrownBy(() -> forecastService.authorize(forecast))
        .hasMessage(MessageKeys.ERROR_FORECAST_STATUS_INVALID + ": authorize, DRAFT");
    verifyNoInteractions(supervisoryNodeReferenceDataService);
  }

  @Test
  public void shouldApproveAtNodeWithSupplyLine() {
    Forecast forecast = forecastAtNode(AUTHORIZED);
    givenNode(parentNodeId);
    givenSupplyLines(forecast, Collections.singletonList(new SupplyLineDto()));
    givenSaveReturnsArgument();

    Forecast approved = forecastService.approve(forecast);

    assertThat(approved.getStatus()).isEqualTo(APPROVED);
    assertThat(approved.getSupervisoryNodeId()).isEqualTo(nodeId);
    assertThat(statuses(approved)).containsExactly(APPROVED);
    verify(forecastRepository).save(forecast);
  }

  @Test
  public void shouldMoveToParentNodeWhenNodeHasNoSupplyLine() {
    Forecast forecast = forecastAtNode(AUTHORIZED);
    givenNode(parentNodeId);
    givenSupplyLines(forecast, Collections.emptyList());
    givenSaveReturnsArgument();

    Forecast approved = forecastService.approve(forecast);

    assertThat(approved.getStatus()).isEqualTo(IN_APPROVAL);
    assertThat(approved.getSupervisoryNodeId()).isEqualTo(parentNodeId);
  }

  @Test
  public void shouldApproveAtNodeWithoutParent() {
    Forecast forecast = forecastAtNode(IN_APPROVAL);
    givenNode(null);
    givenSupplyLines(forecast, Collections.emptyList());
    givenSaveReturnsArgument();

    Forecast approved = forecastService.approve(forecast);

    assertThat(approved.getStatus()).isEqualTo(APPROVED);
    assertThat(approved.getSupervisoryNodeId()).isEqualTo(nodeId);
  }

  @Test
  public void shouldRefuseApproveWhenNodeNoLongerExists() {
    Forecast forecast = forecastAtNode(AUTHORIZED);
    when(supervisoryNodeReferenceDataService.findOne(nodeId)).thenReturn(null);

    assertThatThrownBy(() -> forecastService.approve(forecast))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessage(MessageKeys.ERROR_FORECAST_SUPERVISORY_NODE_MISSING + ": " + nodeId);
    assertThat(forecast.getStatus()).isEqualTo(AUTHORIZED);
    assertThat(forecast.getStatusChanges()).isEmpty();
    verify(forecastRepository, never()).save(any());
  }

  @Test
  public void shouldNotLookUpNodeWhenApprovingFromWrongStatus() {
    Forecast forecast = forecastAtNode(DRAFT);

    assertThatThrownBy(() -> forecastService.approve(forecast))
        .hasMessage(MessageKeys.ERROR_FORECAST_STATUS_INVALID + ": approve, DRAFT");
    verifyNoInteractions(supervisoryNodeReferenceDataService, supplyLineReferenceDataService);
  }

  @Test
  public void shouldRejectWithReasons() {
    Forecast forecast = forecastAtNode(AUTHORIZED);
    List<UUID> reasonIds = Arrays.asList(UUID.randomUUID(), UUID.randomUUID());
    givenSaveReturnsArgument();

    Forecast rejected = forecastService.reject(forecast,
        new ForecastRejectionRequest(reasonIds, "coverage too high"));

    assertThat(rejected.getStatus()).isEqualTo(REJECTED);
    assertThat(rejected.getSupervisoryNodeId()).isNull();
    ForecastStatusChange statusChange = rejected.getStatusChanges().get(0);
    assertThat(statusChange.getStatus()).isEqualTo(REJECTED);
    ArgumentCaptor<ForecastRejection> captor = ArgumentCaptor.forClass(ForecastRejection.class);
    InOrder order = inOrder(forecastStatusChangeRepository, forecastRepository,
        forecastRejectionRepository);
    order.verify(forecastStatusChangeRepository).save(statusChange);
    order.verify(forecastRepository).save(forecast);
    order.verify(forecastRejectionRepository).save(captor.capture());
    assertThat(captor.getValue().getStatusChange()).isSameAs(statusChange);
    assertThat(captor.getValue().getRejectionReasonIds()).isEqualTo(reasonIds);
    assertThat(captor.getValue().getGeneralComments()).isEqualTo("coverage too high");
  }

  @Test
  public void shouldStoreEachRejectionReasonOnce() {
    Forecast forecast = forecastAtNode(AUTHORIZED);
    UUID reasonId = UUID.randomUUID();
    givenSaveReturnsArgument();

    forecastService.reject(forecast,
        new ForecastRejectionRequest(Arrays.asList(reasonId, reasonId), null));

    ArgumentCaptor<ForecastRejection> captor = ArgumentCaptor.forClass(ForecastRejection.class);
    verify(forecastRejectionRepository).save(captor.capture());
    assertThat(captor.getValue().getRejectionReasonIds()).containsExactly(reasonId);
  }

  @Test
  public void shouldRefuseRejectWithoutReason() {
    for (List<UUID> reasonIds : Arrays.asList(null, Collections.<UUID>emptyList(),
        Collections.<UUID>singletonList(null), Arrays.asList(UUID.randomUUID(), null))) {
      Forecast forecast = forecastAtNode(AUTHORIZED);

      assertThatThrownBy(() -> forecastService.reject(forecast,
          new ForecastRejectionRequest(reasonIds, "comment only")))
          .as(String.valueOf(reasonIds))
          .isInstanceOf(ValidationMessageException.class)
          .hasMessageContaining(MessageKeys.ERROR_FORECAST_REJECTION_REASON_REQUIRED);
      assertThat(forecast.getStatus()).isEqualTo(AUTHORIZED);
    }
    verify(forecastRepository, never()).save(any());
    verifyNoInteractions(forecastRejectionRepository);
  }

  @Test
  public void shouldDeleteDraft() {
    Forecast forecast = forecastIn(DRAFT);

    forecastService.delete(forecast);

    verify(forecastRepository).delete(forecast);
  }

  @Test
  public void shouldRefuseDeletingSubmitted() {
    Forecast forecast = forecastIn(SUBMITTED);

    assertThatThrownBy(() -> forecastService.delete(forecast))
        .hasMessage(MessageKeys.ERROR_FORECAST_STATUS_INVALID + ": delete, SUBMITTED");
    verify(forecastRepository, never()).delete(any());
  }

  @Test
  public void shouldFindRejectionsByStatusChange() {
    Forecast forecast = forecastIn(REJECTED);
    ForecastStatusChange submitted = withId(ForecastStatusChange.newInstance(
        forecast, user.getId(), SUBMITTED));
    ForecastStatusChange rejected = withId(ForecastStatusChange.newInstance(
        forecast, user.getId(), REJECTED));
    forecast.getStatusChanges().addAll(Arrays.asList(submitted, rejected));
    ForecastRejection rejection = new ForecastRejectionDataBuilder()
        .withStatusChange(rejected)
        .build();
    when(forecastRejectionRepository.findByStatusChangeIdIn(
        Collections.singleton(rejected.getId())))
        .thenReturn(Collections.singletonList(rejection));

    Map<UUID, ForecastRejection> rejections = forecastService.findRejections(forecast);

    assertThat(rejections).containsOnlyKeys(rejected.getId());
    assertThat(rejections.get(rejected.getId())).isSameAs(rejection);
  }

  @Test
  public void shouldNotQueryRejectionsOfForecastNeverRejected() {
    Forecast forecast = forecastIn(DRAFT);
    forecast.addStatusChange(user.getId());

    assertThat(forecastService.findRejections(forecast)).isEmpty();
    verify(forecastRejectionRepository, never()).findByStatusChangeIdIn(anyCollection());
  }

  private Forecast forecastIn(ForecastStatus status) {
    return new ForecastDataBuilder().withStatus(status).build();
  }

  private Forecast forecastAtNode(ForecastStatus status) {
    return new ForecastDataBuilder().withStatus(status).withSupervisoryNodeId(nodeId).build();
  }

  private void givenProgram(Forecast forecast, boolean skipAuthorization) {
    ProgramDto program = new ProgramDtoDataBuilder()
        .withId(forecast.getProgramId())
        .withSkipAuthorization(skipAuthorization)
        .buildAsDto();
    when(programReferenceDataService.findOne(forecast.getProgramId())).thenReturn(program);
  }

  private void givenFacilityNode(Forecast forecast, UUID facilityNodeId) {
    SupervisoryNodeDto node = null;
    if (null != facilityNodeId) {
      node = new SupervisoryNodeDto();
      node.setId(facilityNodeId);
    }
    when(supervisoryNodeReferenceDataService.findSupervisoryNode(
        forecast.getProgramId(), forecast.getFacilityId())).thenReturn(node);
  }

  private void givenNode(UUID parentId) {
    SupervisoryNodeDto node = new SupervisoryNodeDto();
    node.setId(nodeId);
    if (null != parentId) {
      node.setParentNode(new ObjectReferenceDto(parentId));
    }
    when(supervisoryNodeReferenceDataService.findOne(nodeId)).thenReturn(node);
  }

  private void givenSupplyLines(Forecast forecast, List<SupplyLineDto> supplyLines) {
    when(supplyLineReferenceDataService.search(forecast.getProgramId(), nodeId))
        .thenReturn(supplyLines);
  }

  private void givenSaveReturnsArgument() {
    when(forecastRepository.save(any(Forecast.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  private List<ForecastStatus> statuses(Forecast forecast) {
    return forecast.getStatusChanges().stream()
        .map(ForecastStatusChange::getStatus)
        .collect(Collectors.toList());
  }

  private ForecastStatusChange withId(ForecastStatusChange statusChange) {
    statusChange.setId(UUID.randomUUID());
    return statusChange;
  }

}
