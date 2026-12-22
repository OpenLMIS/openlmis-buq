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

package org.openlmis.buq.web.forecasting;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.google.common.collect.Lists;
import com.jayway.restassured.response.ValidatableResponse;
import com.jayway.restassured.specification.RequestSpecification;
import guru.nidi.ramltester.junit.RamlMatchers;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.apache.commons.lang3.tuple.Pair;
import org.apache.http.HttpStatus;
import org.javers.core.commit.CommitId;
import org.javers.core.commit.CommitMetadata;
import org.javers.core.diff.changetype.ValueChange;
import org.javers.core.metamodel.object.GlobalId;
import org.javers.core.metamodel.object.UnboundedValueObjectId;
import org.javers.repository.jql.JqlQuery;
import org.joda.time.LocalDateTime;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.openlmis.buq.builder.ForecastDataBuilder;
import org.openlmis.buq.builder.ForecastLineItemDataBuilder;
import org.openlmis.buq.builder.ForecastRejectionDataBuilder;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastRejection;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.domain.forecasting.ForecastStatusChange;
import org.openlmis.buq.exception.ContentNotFoundMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.repository.forecasting.ForecastSearchParams;
import org.openlmis.buq.service.role.ForecastingRights;
import org.openlmis.buq.util.Message;
import org.openlmis.buq.web.BaseWebIntegrationTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;

@SuppressWarnings({"PMD.TooManyMethods", "PMD.ExcessiveImports"})
public class ForecastControllerQueryIntegrationTest extends BaseWebIntegrationTest {

  private static final String RESOURCE_URL = ForecastController.RESOURCE_PATH;
  private static final String ID_URL = RESOURCE_URL + "/{id}";
  private static final String FOR_APPROVAL_URL = RESOURCE_URL + "/forApproval";
  private static final String AUDIT_LOG_URL = ID_URL + "/auditLog";
  private static final String ID = "id";
  private static final String PROGRAM_ID = "programId";
  private static final String STATUS = "status";

  private final UUID facilityId = UUID.randomUUID();
  private final UUID programId = UUID.randomUUID();
  private final UUID nodeId = UUID.randomUUID();
  private final Forecast forecast = new ForecastDataBuilder()
      .withFacilityId(facilityId)
      .withProgramId(programId)
      .withSupervisoryNodeId(nodeId)
      .withStatus(ForecastStatus.AUTHORIZED)
      .withLineItem(new ForecastLineItemDataBuilder().asSupply().build())
      .build();

  private final GlobalId globalId = new UnboundedValueObjectId(Forecast.class.getSimpleName());
  private final ValueChange change = new ValueChange(globalId, STATUS, "DRAFT", "SUBMITTED");
  private final CommitId commitId = new CommitId(1, 0);
  private final CommitMetadata commitMetadata = new CommitMetadata(
      "admin", Collections.emptyMap(), LocalDateTime.now(), commitId);

  @Before
  public void setUp() {
    mockUserHasNoRights();
    change.bindToCommit(commitMetadata);
  }

  @Test
  public void shouldSearchForecastsVisibleToUser() {
    mockUserHasAtLeastOneOfFollowingRights(ForecastingRights.ALL);
    Set<Pair<UUID, UUID>> pairs = Collections.singleton(new ImmutablePair<>(programId,
        facilityId));
    doReturn(Optional.of(pairs)).when(permissionService)
        .getViewableProgramFacilityPairs(ForecastingRights.SUPERVISION, ForecastingRights.MANAGE);
    given(forecastRepository.search(any(ForecastSearchParams.class), eq(pairs),
        any(Pageable.class)))
        .willReturn(new PageImpl<>(Collections.singletonList(forecast)));

    restAssured.given()
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .queryParam("facilityId", facilityId)
        .queryParam(PROGRAM_ID, programId)
        .queryParam("targetYear", 2027)
        .queryParam(STATUS, "AUTHORIZED")
        .queryParam("page", 0)
        .queryParam("size", 10)
        .when()
        .get(RESOURCE_URL)
        .then()
        .statusCode(HttpStatus.SC_OK)
        .body("content", hasSize(1))
        .body("content[0].id", is(forecast.getId().toString()))
        .body("content[0].supervisoryNodeId", is(nodeId.toString()))
        .body("content[0].lineItems", is(nullValue()))
        .body("content[0].statusChanges", is(nullValue()))
        .body("totalElements", is(1));

    ArgumentCaptor<ForecastSearchParams> captor =
        ArgumentCaptor.forClass(ForecastSearchParams.class);
    verify(forecastRepository).search(captor.capture(), eq(pairs), any(Pageable.class));
    assertEquals(facilityId, captor.getValue().getFacilityId());
    assertEquals(programId, captor.getValue().getProgramId());
    assertEquals(Integer.valueOf(2027), captor.getValue().getTargetYear());
    assertEquals(EnumSet.of(ForecastStatus.AUTHORIZED), captor.getValue().getStatuses());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldSearchAllForecastsWhenViewingIsNotRestricted() {
    mockUserHasAtLeastOneOfFollowingRights(ForecastingRights.ALL);
    doReturn(Optional.empty()).when(permissionService)
        .getViewableProgramFacilityPairs(ForecastingRights.SUPERVISION, ForecastingRights.MANAGE);
    given(forecastRepository.search(any(ForecastSearchParams.class), any(Pageable.class)))
        .willReturn(new PageImpl<>(Collections.singletonList(forecast)));

    get(RESOURCE_URL, null)
        .statusCode(HttpStatus.SC_OK)
        .body("content", hasSize(1));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnBadRequestForUnknownStatusInSearch() {
    mockUserHasAtLeastOneOfFollowingRights(ForecastingRights.ALL);

    restAssured.given()
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .queryParam(STATUS, "FINAL")
        .when()
        .get(RESOURCE_URL)
        .then()
        .statusCode(HttpStatus.SC_BAD_REQUEST)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_FORECAST_SEARCH_PARAMETER_INVALID));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnForbiddenForSearchWithoutForecastRight() {
    get(RESOURCE_URL, null).statusCode(HttpStatus.SC_FORBIDDEN);

    verify(forecastRepository, never()).search(any(), any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldListForecastsWaitingAtUsersNodesForProgram() {
    doNothing().when(permissionService).hasPermissionForProgram(
        Collections.singletonList(ForecastingRights.APPROVE), programId);
    Set<Pair<UUID, UUID>> assignments = new HashSet<>();
    assignments.add(new ImmutablePair<>(programId, nodeId));
    assignments.add(new ImmutablePair<>(UUID.randomUUID(), nodeId));
    doReturn(assignments).when(permissionService)
        .getProgramNodePairs(Collections.singletonList(ForecastingRights.APPROVE));
    Set<Pair<UUID, UUID>> expected = Collections.singleton(new ImmutablePair<>(programId,
        nodeId));
    given(forecastRepository.searchApprovable(eq(expected), any(Pageable.class)))
        .willReturn(new PageImpl<>(Collections.singletonList(forecast)));

    restAssured.given()
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .queryParam(PROGRAM_ID, programId)
        .when()
        .get(FOR_APPROVAL_URL)
        .then()
        .statusCode(HttpStatus.SC_OK)
        .body("content", hasSize(1))
        .body("content[0].id", is(forecast.getId().toString()))
        .body("content[0].lineItems", is(nullValue()));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnForbiddenForApprovalListWithoutApproveRightForProgram() {
    restAssured.given()
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .queryParam(PROGRAM_ID, programId)
        .when()
        .get(FOR_APPROVAL_URL)
        .then()
        .statusCode(HttpStatus.SC_FORBIDDEN);

    verify(forecastRepository, never()).searchApprovable(any(), any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldGetForecastWithLineItemsAndStatusHistory() {
    ForecastStatusChange rejected = forecast.addStatusChange(UUID.randomUUID());
    rejected.setId(UUID.randomUUID());
    rejected.setStatus(ForecastStatus.REJECTED);
    ForecastRejection rejection = new ForecastRejectionDataBuilder()
        .withStatusChange(rejected)
        .build();
    given(forecastService.findForecast(forecast.getId())).willReturn(forecast);
    given(forecastService.findRejections(forecast))
        .willReturn(Collections.singletonMap(rejected.getId(), rejection));
    doNothing().when(permissionService).canView(ForecastingRights.SUPERVISION,
        ForecastingRights.MANAGE, programId, facilityId);

    get(ID_URL, forecast.getId())
        .statusCode(HttpStatus.SC_OK)
        .body(ID, is(forecast.getId().toString()))
        .body("lineItems", hasSize(1))
        .body("statusChanges", hasSize(1))
        .body("statusChanges[0].status", is("REJECTED"))
        .body("statusChanges[0].rejection.generalComments",
            is(rejection.getGeneralComments()))
        .body("statusChanges[0].rejection.rejectionReasonIds", hasSize(2))
        .body("productsWithoutSetting", is(nullValue()));

    verify(forecastService, never()).findForecastForUpdate(any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnForbiddenForGetWithoutViewRight() {
    given(forecastService.findForecast(forecast.getId())).willReturn(forecast);

    get(ID_URL, forecast.getId()).statusCode(HttpStatus.SC_FORBIDDEN);

    verify(permissionService).canView(ForecastingRights.SUPERVISION, ForecastingRights.MANAGE,
        programId, facilityId);
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnNotFoundForUnknownForecast() {
    UUID id = UUID.randomUUID();
    given(forecastService.findForecast(id)).willThrow(new ContentNotFoundMessageException(
        new Message(MessageKeys.ERROR_FORECAST_NOT_FOUND, id)));

    get(ID_URL, id)
        .statusCode(HttpStatus.SC_NOT_FOUND)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_FORECAST_NOT_FOUND));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldDeleteDraftForecast() {
    forecast.setStatus(ForecastStatus.DRAFT);
    given(forecastService.findForecastForUpdate(forecast.getId())).willReturn(forecast);
    mockUserHasRight(ForecastingRights.PREPARE, programId, facilityId);

    delete(forecast.getId()).statusCode(HttpStatus.SC_NO_CONTENT);

    verify(forecastService).delete(forecast);
    verify(forecastService, never()).findForecast(any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnBadRequestWhenDeletingSubmittedForecast() {
    forecast.setStatus(ForecastStatus.SUBMITTED);
    given(forecastService.findForecastForUpdate(forecast.getId())).willReturn(forecast);
    mockUserHasRight(ForecastingRights.PREPARE, programId, facilityId);

    delete(forecast.getId())
        .statusCode(HttpStatus.SC_BAD_REQUEST)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_FORECAST_STATUS_INVALID));

    verify(forecastService, never()).delete(any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnForbiddenForDeleteWithoutPrepareRight() {
    forecast.setStatus(ForecastStatus.DRAFT);
    given(forecastService.findForecastForUpdate(forecast.getId())).willReturn(forecast);

    delete(forecast.getId()).statusCode(HttpStatus.SC_FORBIDDEN);

    verify(permissionService).hasPermission(ForecastingRights.PREPARE, programId, facilityId);
    verify(forecastService, never()).delete(any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldRetrieveAuditLog() {
    mockUserHasRight(ForecastingRights.MANAGE);
    given(forecastService.findForecast(forecast.getId())).willReturn(forecast);
    willReturn(Lists.newArrayList(change)).given(javers).findChanges(any(JqlQuery.class));

    get(AUDIT_LOG_URL, forecast.getId())
        .statusCode(HttpStatus.SC_OK)
        .body("", hasSize(1))
        .body("changeType", hasItem(change.getClass().getSimpleName()))
        .body("property", hasItem(STATUS))
        .body("right", hasItem("SUBMITTED"));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnForbiddenForAuditLogWithoutManageRight() {
    given(forecastService.findForecast(forecast.getId())).willReturn(forecast);

    get(AUDIT_LOG_URL, forecast.getId()).statusCode(HttpStatus.SC_FORBIDDEN);

    verify(permissionService).hasPermission(ForecastingRights.MANAGE);
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldCheckManageRightBeforeLookingUpForecastForAuditLog() {
    UUID id = UUID.randomUUID();
    given(forecastService.findForecast(id)).willThrow(new ContentNotFoundMessageException(
        new Message(MessageKeys.ERROR_FORECAST_NOT_FOUND, id)));

    get(AUDIT_LOG_URL, id).statusCode(HttpStatus.SC_FORBIDDEN);

    verify(forecastService, never()).findForecast(id);
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnNotFoundForAuditLogOfUnknownForecast() {
    UUID id = UUID.randomUUID();
    mockUserHasRight(ForecastingRights.MANAGE);
    given(forecastService.findForecast(id)).willThrow(new ContentNotFoundMessageException(
        new Message(MessageKeys.ERROR_FORECAST_NOT_FOUND, id)));

    get(AUDIT_LOG_URL, id).statusCode(HttpStatus.SC_NOT_FOUND);

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  private ValidatableResponse get(String url, UUID id) {
    RequestSpecification request = restAssured.given()
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader());
    if (null != id) {
      request = request.pathParam(ID, id);
    }
    return request.when().get(url).then();
  }

  private ValidatableResponse delete(UUID id) {
    return restAssured.given()
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .pathParam(ID, id)
        .when()
        .delete(ID_URL)
        .then();
  }

}
