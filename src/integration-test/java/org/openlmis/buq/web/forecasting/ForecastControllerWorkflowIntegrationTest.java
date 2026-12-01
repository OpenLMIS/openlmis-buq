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

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.jayway.restassured.response.ValidatableResponse;
import com.jayway.restassured.specification.RequestSpecification;
import guru.nidi.ramltester.junit.RamlMatchers;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.http.HttpStatus;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.openlmis.buq.builder.ForecastDataBuilder;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.dto.forecasting.ForecastRejectionRequest;
import org.openlmis.buq.exception.ContentNotFoundMessageException;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.service.role.ForecastingRights;
import org.openlmis.buq.util.Message;
import org.openlmis.buq.web.BaseWebIntegrationTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

@SuppressWarnings("PMD.TooManyMethods")
public class ForecastControllerWorkflowIntegrationTest extends BaseWebIntegrationTest {

  private static final String ID_URL = ForecastController.RESOURCE_PATH + "/{id}";
  private static final String SUBMIT = "submit";
  private static final String AUTHORIZE = "authorize";
  private static final String APPROVE = "approve";
  private static final String REJECT = "reject";
  private static final String STATUS = "status";

  private final UUID facilityId = UUID.randomUUID();
  private final UUID programId = UUID.randomUUID();
  private final UUID nodeId = UUID.randomUUID();

  @Before
  public void setUp() {
    mockUserHasNoRights();
  }

  @Test
  public void shouldSubmitForecast() {
    Forecast forecast = givenForecast(ForecastStatus.DRAFT, null);
    mockUserHasRight(ForecastingRights.SUBMIT, programId, facilityId);
    given(forecastService.submit(forecast)).willReturn(withStatus(forecast,
        ForecastStatus.SUBMITTED));

    post(SUBMIT, forecast.getId(), null)
        .statusCode(HttpStatus.SC_OK)
        .body("id", is(forecast.getId().toString()))
        .body(STATUS, is("SUBMITTED"))
        .body("statusChanges", hasSize(1))
        .body("statusChanges[0].status", is("SUBMITTED"))
        .body("statusChanges[0].rejection", is(nullValue()));

    verify(forecastService, never()).findForecast(any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldAuthorizeForecast() {
    Forecast forecast = givenForecast(ForecastStatus.SUBMITTED, null);
    mockUserHasRight(ForecastingRights.AUTHORIZE, programId, facilityId);
    Forecast authorized = withStatus(forecast, ForecastStatus.AUTHORIZED);
    authorized.setSupervisoryNodeId(nodeId);
    given(forecastService.authorize(forecast)).willReturn(authorized);

    post(AUTHORIZE, forecast.getId(), null)
        .statusCode(HttpStatus.SC_OK)
        .body(STATUS, is("AUTHORIZED"))
        .body("supervisoryNodeId", is(nodeId.toString()));

    verify(forecastService, never()).findForecast(any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldApproveForecast() {
    Forecast forecast = givenForecast(ForecastStatus.AUTHORIZED, nodeId);
    givenApprover();
    given(forecastService.approve(forecast)).willReturn(withStatus(forecast,
        ForecastStatus.APPROVED));

    post(APPROVE, forecast.getId(), null)
        .statusCode(HttpStatus.SC_OK)
        .body(STATUS, is("APPROVED"));

    verify(forecastService, never()).findForecast(any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldRejectForecastWithReasons() {
    Forecast forecast = givenForecast(ForecastStatus.IN_APPROVAL, nodeId);
    givenApprover();
    given(forecastService.reject(any(), any())).willReturn(withStatus(forecast,
        ForecastStatus.REJECTED));
    UUID reasonId = UUID.randomUUID();

    post(REJECT, forecast.getId(), rejectionBody(Collections.singletonList(reasonId)))
        .statusCode(HttpStatus.SC_OK)
        .body(STATUS, is("REJECTED"));

    ArgumentCaptor<ForecastRejectionRequest> captor =
        ArgumentCaptor.forClass(ForecastRejectionRequest.class);
    verify(forecastService).reject(same(forecast), captor.capture());
    assertEquals(Collections.singletonList(reasonId), captor.getValue().getRejectionReasonIds());
    assertEquals("coverage too high", captor.getValue().getGeneralComments());
    verify(forecastService, never()).findForecast(any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnBadRequestWhenRejectingWithoutReason() {
    Forecast forecast = givenForecast(ForecastStatus.AUTHORIZED, nodeId);
    givenApprover();
    given(forecastService.reject(any(), any())).willThrow(new ValidationMessageException(
        MessageKeys.ERROR_FORECAST_REJECTION_REASON_REQUIRED));

    post(REJECT, forecast.getId(), rejectionBody(Collections.emptyList()))
        .statusCode(HttpStatus.SC_BAD_REQUEST)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_FORECAST_REJECTION_REASON_REQUIRED));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnBadRequestWhenApprovingDraft() {
    Forecast forecast = givenForecast(ForecastStatus.DRAFT, null);
    mockUserHasRight(ForecastingRights.APPROVE, programId, facilityId);

    post(APPROVE, forecast.getId(), null)
        .statusCode(HttpStatus.SC_BAD_REQUEST)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_FORECAST_STATUS_INVALID));

    verify(permissionService, never()).hasPermissionForSupervisoryNode(any(), any(), any());
    verify(forecastService, never()).approve(any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnForbiddenWhenApproverIsNotAtForecastNodeForApprove() {
    assertForbiddenWhenApproverIsNotAtForecastNode(APPROVE);
    verify(forecastService, never()).approve(any());
  }

  @Test
  public void shouldReturnForbiddenWhenApproverIsNotAtForecastNodeForReject() {
    assertForbiddenWhenApproverIsNotAtForecastNode(REJECT);
    verify(forecastService, never()).reject(any(), any());
  }

  @Test
  public void shouldReturnBadRequestWhenSubmittingApproved() {
    assertBadRequestFromWrongStatus(SUBMIT, ForecastStatus.APPROVED);
  }

  @Test
  public void shouldReturnBadRequestWhenAuthorizingDraft() {
    assertBadRequestFromWrongStatus(AUTHORIZE, ForecastStatus.DRAFT);
  }

  @Test
  public void shouldReturnBadRequestWhenRejectingApproved() {
    assertBadRequestFromWrongStatus(REJECT, ForecastStatus.APPROVED);
  }

  @Test
  public void shouldCheckSubmitRightBeforeStatus() {
    assertRightCheckedBeforeStatus(SUBMIT, ForecastingRights.SUBMIT);
  }

  @Test
  public void shouldCheckAuthorizeRightBeforeStatus() {
    assertRightCheckedBeforeStatus(AUTHORIZE, ForecastingRights.AUTHORIZE);
  }

  @Test
  public void shouldCheckApproveRightBeforeStatus() {
    assertRightCheckedBeforeStatus(APPROVE, ForecastingRights.APPROVE);
  }

  @Test
  public void shouldCheckRejectRightBeforeStatus() {
    assertRightCheckedBeforeStatus(REJECT, ForecastingRights.APPROVE);
  }

  @Test
  public void shouldReturnNotFoundForUnknownForecastOnSubmit() {
    assertNotFoundForUnknownForecast(SUBMIT);
  }

  @Test
  public void shouldReturnNotFoundForUnknownForecastOnAuthorize() {
    assertNotFoundForUnknownForecast(AUTHORIZE);
  }

  @Test
  public void shouldReturnNotFoundForUnknownForecastOnApprove() {
    assertNotFoundForUnknownForecast(APPROVE);
  }

  @Test
  public void shouldReturnNotFoundForUnknownForecastOnReject() {
    assertNotFoundForUnknownForecast(REJECT);
  }

  @Test
  public void shouldReturnUnauthorizedWithoutToken() {
    restAssured.given()
        .pathParam("id", UUID.randomUUID())
        .when()
        .post(ID_URL + "/" + SUBMIT)
        .then()
        .statusCode(HttpStatus.SC_UNAUTHORIZED);

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  private void assertForbiddenWhenApproverIsNotAtForecastNode(String action) {
    Forecast forecast = givenForecast(ForecastStatus.AUTHORIZED, nodeId);
    mockUserHasRight(ForecastingRights.APPROVE, programId, facilityId);

    post(action, forecast.getId(), anyRejectionBody())
        .statusCode(HttpStatus.SC_FORBIDDEN);

    verify(permissionService).hasPermissionForSupervisoryNode(
        Collections.singletonList(ForecastingRights.APPROVE), programId, nodeId);
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  private void assertBadRequestFromWrongStatus(String action, ForecastStatus status) {
    Forecast forecast = givenForecast(status, null);
    mockUserHasRight(rightsByAction().get(action), programId, facilityId);

    post(action, forecast.getId(), anyRejectionBody())
        .statusCode(HttpStatus.SC_BAD_REQUEST)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_FORECAST_STATUS_INVALID));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  private void assertRightCheckedBeforeStatus(String action, String rightName) {
    Forecast forecast = givenForecast(ForecastStatus.APPROVED, null);

    post(action, forecast.getId(), anyRejectionBody())
        .statusCode(HttpStatus.SC_FORBIDDEN);

    verify(permissionService).hasPermission(rightName, programId, facilityId);
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  private void assertNotFoundForUnknownForecast(String action) {
    UUID id = UUID.randomUUID();
    given(forecastService.findForecastForUpdate(id)).willThrow(
        new ContentNotFoundMessageException(new Message(MessageKeys.ERROR_FORECAST_NOT_FOUND, id)));

    post(action, id, anyRejectionBody())
        .statusCode(HttpStatus.SC_NOT_FOUND)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_FORECAST_NOT_FOUND));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  private Forecast givenForecast(ForecastStatus status, UUID supervisoryNodeId) {
    Forecast forecast = new ForecastDataBuilder()
        .withFacilityId(facilityId)
        .withProgramId(programId)
        .withStatus(status)
        .withSupervisoryNodeId(supervisoryNodeId)
        .build();
    given(forecastService.findForecastForUpdate(forecast.getId())).willReturn(forecast);
    return forecast;
  }

  // what the service returns: a separate object, so the request still sees the stored status
  private Forecast withStatus(Forecast forecast, ForecastStatus status) {
    Forecast changed = new ForecastDataBuilder()
        .withFacilityId(facilityId)
        .withProgramId(programId)
        .withStatus(status)
        .withSupervisoryNodeId(forecast.getSupervisoryNodeId())
        .build();
    changed.setId(forecast.getId());
    changed.addStatusChange(UUID.randomUUID()).setId(UUID.randomUUID());
    return changed;
  }

  private Map<String, Object> anyRejectionBody() {
    return rejectionBody(Collections.singletonList(UUID.randomUUID()));
  }

  private void givenApprover() {
    mockUserHasRight(ForecastingRights.APPROVE, programId, facilityId);
    mockUserHasRightAtSupervisoryNode(Collections.singletonList(ForecastingRights.APPROVE),
        programId, nodeId);
  }

  private Map<String, String> rightsByAction() {
    Map<String, String> rights = new HashMap<>();
    rights.put(SUBMIT, ForecastingRights.SUBMIT);
    rights.put(AUTHORIZE, ForecastingRights.AUTHORIZE);
    rights.put(APPROVE, ForecastingRights.APPROVE);
    rights.put(REJECT, ForecastingRights.APPROVE);
    return rights;
  }

  private Map<String, Object> rejectionBody(List<UUID> reasonIds) {
    Map<String, Object> body = new HashMap<>();
    body.put("rejectionReasonIds", reasonIds);
    body.put("generalComments", "coverage too high");
    return body;
  }

  private ValidatableResponse post(String action, UUID id, Map<String, Object> body) {
    RequestSpecification request = restAssured.given()
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .pathParam("id", id);
    if (REJECT.equals(action) && null != body) {
      request = request.body(body);
    }
    return request.when().post(ID_URL + "/" + action).then();
  }

}
